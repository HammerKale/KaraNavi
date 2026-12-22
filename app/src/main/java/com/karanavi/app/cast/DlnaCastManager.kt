package com.karanavi.app.cast

import android.content.Context
import android.net.wifi.WifiManager
import androidx.compose.runtime.Immutable
import com.karanavi.app.data.api.ApiClient
import com.karanavi.app.data.api.BilibiliApi
import com.karanavi.app.data.api.BiliPlayUrlResolver
import com.karanavi.app.data.db.model.SongItem
import com.karanavi.app.domain.model.CastPreferencesStore
import com.karanavi.app.domain.model.CastQualityPreference
import com.karanavi.app.domain.model.DlnaDevice
import com.karanavi.app.domain.model.PlayTargetMode
import com.karanavi.app.domain.model.UserErrorFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import java.io.StringReader
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.net.URI
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import javax.xml.XMLConstants
import javax.xml.parsers.SAXParserFactory

@Immutable
data class CastQueueItem(
    val id: Long,
    val song: SongItem,
    val pageNum: Int?
)

@Immutable
data class CastUiState(
    val isScanning: Boolean = false,
    val devices: List<DlnaDevice> = emptyList(),
    val selectedDevice: DlnaDevice? = null,
    val activeDevice: DlnaDevice? = null,
    val showDevicePicker: Boolean = false,
    val isResolving: Boolean = false,
    val isCasting: Boolean = false,
    val isPaused: Boolean = false,
    val castingSong: SongItem? = null,
    val castingPageNum: Int? = null,
    val positionSec: Int = 0,
    val durationSec: Int = 0,
    val volume: Int? = null,
    val isMuted: Boolean = false,
    val queue: List<CastQueueItem> = emptyList(),
    val pendingSong: SongItem? = null,
    val pendingPageNum: Int? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val manualEntryError: String? = null
)

/**
 * 纯协议层解析与 SOAP / DIDL-Lite 报文构建工具，便于单元测试。
 */
object DlnaProtocolHelper {
    private const val AV_TRANSPORT_SERVICE = "urn:schemas-upnp-org:service:AVTransport:1"
    private const val RENDERING_CONTROL_SERVICE = "urn:schemas-upnp-org:service:RenderingControl:1"

    fun parseSsdpHeaders(rawPacket: String): Map<String, String> {
        val headers = LinkedHashMap<String, String>()
        val lines = rawPacket.split("\r\n", "\n")
        for (line in lines.drop(1)) {
            if (line.isBlank()) continue
            val colonIdx = line.indexOf(':')
            if (colonIdx > 0) {
                val key = line.substring(0, colonIdx).trim().uppercase()
                val value = line.substring(colonIdx + 1).trim()
                headers[key] = value
            }
        }
        return headers
    }

    /**
     * 移植 PiliNara `normalizeLegacyDlnaControlUrls`：乐播等旧版接收端常返回 `_urn:schemas-upnp-org:service:...`，
     * 若不补前缀 `./`，会被 `URI.resolve` 误认作 URI scheme 导致解析失败。
     */
    fun normalizeLegacyControlUrl(controlUrl: String): String {
        val trimmed = controlUrl.trim()
        return if (trimmed.startsWith("_urn:schemas-upnp-org:service:")) {
            "./$trimmed"
        } else {
            trimmed
        }
    }

    private fun resolveServiceUrl(rawUrl: String, urlBase: String): String {
        val normalized = normalizeLegacyControlUrl(rawUrl)
        return if (
            normalized.startsWith("http://", ignoreCase = true) ||
            normalized.startsWith("https://", ignoreCase = true)
        ) {
            normalized
        } else {
            val baseWithSlash = if (urlBase.endsWith("/")) urlBase else "$urlBase/"
            URI.create(baseWithSlash).resolve(normalized).toString()
        }
    }

    private fun urlBaseFromLocation(locationUrl: String): String {
        val uri = URI.create(locationUrl)
        val rawPath = uri.rawPath.orEmpty()
        val basePath = when {
            rawPath.isEmpty() || rawPath == "/" -> "/"
            rawPath.endsWith("/") -> rawPath
            else -> {
                val idx = rawPath.lastIndexOf('/')
                if (idx <= 0) "/" else rawPath.substring(0, idx + 1)
            }
        }
        val portPart = if (uri.port > 0) ":${uri.port}" else ""
        return "${uri.scheme}://${uri.host}$portPart$basePath"
    }

    private val saxParserFactory = object : ThreadLocal<SAXParserFactory>() {
        override fun initialValue(): SAXParserFactory = SAXParserFactory.newInstance().apply {
            isNamespaceAware = false
            runCatching { setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        }
    }

    private class DeviceParseFrame(
        val depth: Int,
        var deviceType: String = "",
        var friendlyName: String = "",
        var udn: String = "",
        var avControlUrl: String? = null,
        var renderingControlUrl: String? = null
    )

    fun parseDeviceDescriptionXml(xml: String, locationUrl: String): DlnaDevice? {
        return runCatching {
            var urlBase = ""
            var docFriendlyName = ""
            var docUdn = ""
            val devicesInOrder = ArrayList<DeviceParseFrame>(4)
            val deviceStack = ArrayDeque<DeviceParseFrame>(4)

            val handler = object : DefaultHandler() {
                private var depth = 0
                private var activeServiceListDepth = -1
                private var activeServiceDepth = -1
                private var curServiceType = ""
                private var curServiceId = ""
                private var curControlUrl = ""
                private var captureTarget = 0
                private val textBuf = StringBuilder(64)

                override fun startElement(uri: String?, localName: String?, qName: String, attributes: Attributes?) {
                    depth++
                    val tag = qName.substringAfter(':').lowercase()
                    captureTarget = 0

                    val topDevice = deviceStack.lastOrNull()
                    if (tag == "device") {
                        val frame = DeviceParseFrame(depth)
                        devicesInOrder.add(frame)
                        deviceStack.addLast(frame)
                        return
                    }

                    if (topDevice != null) {
                        if (depth == topDevice.depth + 1 && tag == "servicelist") {
                            activeServiceListDepth = depth
                            return
                        }
                        if (activeServiceListDepth == topDevice.depth + 1 && depth == activeServiceListDepth + 1 && tag == "service") {
                            activeServiceDepth = depth
                            curServiceType = ""
                            curServiceId = ""
                            curControlUrl = ""
                            return
                        }
                        if (activeServiceDepth > 0 && depth == activeServiceDepth + 1) {
                            when (tag) {
                                "servicetype" -> {
                                    captureTarget = 5
                                    textBuf.setLength(0)
                                    return
                                }
                                "serviceid" -> {
                                    captureTarget = 6
                                    textBuf.setLength(0)
                                    return
                                }
                                "controlurl" -> {
                                    captureTarget = 7
                                    textBuf.setLength(0)
                                    return
                                }
                            }
                        }
                        if (depth == topDevice.depth + 1 && tag == "devicetype") {
                            captureTarget = 4
                            textBuf.setLength(0)
                            return
                        }
                    }

                    when (tag) {
                        "urlbase" -> if (urlBase.isEmpty()) {
                            captureTarget = 1
                            textBuf.setLength(0)
                        }
                        "friendlyname" -> {
                            val needsDoc = docFriendlyName.isEmpty()
                            val needsDev = topDevice != null && depth == topDevice.depth + 1 && topDevice.friendlyName.isEmpty()
                            if (needsDoc || needsDev) {
                                captureTarget = 2
                                textBuf.setLength(0)
                            }
                        }
                        "udn" -> {
                            val needsDoc = docUdn.isEmpty()
                            val needsDev = topDevice != null && depth == topDevice.depth + 1 && topDevice.udn.isEmpty()
                            if (needsDoc || needsDev) {
                                captureTarget = 3
                                textBuf.setLength(0)
                            }
                        }
                    }
                }

                override fun characters(ch: CharArray, start: Int, length: Int) {
                    if (captureTarget != 0) {
                        textBuf.append(ch, start, length)
                    }
                }

                override fun endElement(uri: String?, localName: String?, qName: String) {
                    val topDevice = deviceStack.lastOrNull()
                    if (captureTarget != 0) {
                        val value = textBuf.toString().trim()
                        when (captureTarget) {
                            1 -> if (urlBase.isEmpty()) urlBase = value
                            2 -> {
                                if (docFriendlyName.isEmpty()) docFriendlyName = value
                                if (topDevice != null && depth == topDevice.depth + 1 && topDevice.friendlyName.isEmpty()) {
                                    topDevice.friendlyName = value
                                }
                            }
                            3 -> {
                                if (docUdn.isEmpty()) docUdn = value
                                if (topDevice != null && depth == topDevice.depth + 1 && topDevice.udn.isEmpty()) {
                                    topDevice.udn = value
                                }
                            }
                            4 -> if (topDevice != null && topDevice.deviceType.isEmpty()) topDevice.deviceType = value
                            5 -> if (curServiceType.isEmpty()) curServiceType = value
                            6 -> if (curServiceId.isEmpty()) curServiceId = value
                            7 -> if (curControlUrl.isEmpty()) curControlUrl = value
                        }
                        captureTarget = 0
                    }

                    if (depth == activeServiceDepth) {
                        if (topDevice != null && curControlUrl.isNotBlank()) {
                            if (topDevice.avControlUrl == null &&
                                (curServiceType.contains("AVTransport", ignoreCase = true) ||
                                    curServiceId.contains("AVTransport", ignoreCase = true))
                            ) {
                                topDevice.avControlUrl = curControlUrl
                            } else if (topDevice.renderingControlUrl == null &&
                                (curServiceType.contains("RenderingControl", ignoreCase = true) ||
                                    curServiceId.contains("RenderingControl", ignoreCase = true))
                            ) {
                                topDevice.renderingControlUrl = curControlUrl
                            }
                        }
                        activeServiceDepth = -1
                    }
                    if (depth == activeServiceListDepth) {
                        activeServiceListDepth = -1
                    }
                    if (topDevice != null && depth == topDevice.depth) {
                        deviceStack.removeLast()
                    }
                    depth--
                }
            }

            saxParserFactory.get()!!.newSAXParser().parse(InputSource(StringReader(xml)), handler)

            if (urlBase.isBlank()) {
                urlBase = urlBaseFromLocation(locationUrl)
            }

            data class Candidate(
                val isRenderer: Boolean,
                val friendlyName: String,
                val udn: String,
                val rawControlUrl: String,
                val rawRenderingUrl: String?
            )

            var rendererCandidate: Candidate? = null
            var avCandidate: Candidate? = null

            for (device in devicesInOrder) {
                val avControlUrl = device.avControlUrl ?: continue
                val isRenderer = device.deviceType.contains("MediaRenderer", ignoreCase = true)
                val candidate = Candidate(
                    isRenderer = isRenderer,
                    friendlyName = device.friendlyName.ifBlank { docFriendlyName },
                    udn = device.udn.ifBlank { docUdn },
                    rawControlUrl = avControlUrl,
                    rawRenderingUrl = device.renderingControlUrl
                )
                if (isRenderer && rendererCandidate == null) {
                    rendererCandidate = candidate
                } else if (avCandidate == null) {
                    avCandidate = candidate
                }
            }

            val chosen = rendererCandidate ?: avCandidate ?: return null
            val resolvedControlUrl = resolveServiceUrl(chosen.rawControlUrl, urlBase)
            val resolvedRenderingUrl = chosen.rawRenderingUrl
                ?.takeIf { it.isNotBlank() }
                ?.let { runCatching { resolveServiceUrl(it, urlBase) }.getOrNull() }
                .orEmpty()

            DlnaDevice(
                udn = chosen.udn.ifBlank { resolvedControlUrl },
                friendlyName = chosen.friendlyName.ifBlank { URI.create(locationUrl).host ?: "DLNA电视设备" },
                locationUrl = locationUrl,
                avTransportControlUrl = resolvedControlUrl,
                renderingControlUrl = resolvedRenderingUrl
            )
        }.getOrNull()
    }

    fun xmlEscape(text: String): String = buildString(text.length + 16) {
        for (ch in text) {
            when (ch) {
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '&' -> append("&amp;")
                '"' -> append("&quot;")
                '\'' -> append("&#39;")
                else -> append(ch)
            }
        }
    }

    private val isoUtcFormat = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat =
            SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
    }

    private fun currentIsoUtcTimestamp(): String {
        return isoUtcFormat.get()!!.format(Date())
    }

    fun formatDlnaTime(totalSeconds: Int): String {
        val clamped = totalSeconds.coerceAtLeast(0)
        val hours = clamped / 3600
        val minutes = (clamped % 3600) / 60
        val seconds = clamped % 60
        return String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    }

    fun parseDlnaTimeToSeconds(raw: String?): Int? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty() || trimmed.equals("NOT_IMPLEMENTED", ignoreCase = true)) return null
        val mainPart = trimmed.substringBefore('.')
        val parts = mainPart.split(':')
        if (parts.size != 3) return null
        val h = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        val s = parts[2].toIntOrNull() ?: return null
        if (h < 0 || m < 0 || s < 0) return null
        return h * 3600 + m * 60 + s
    }

    fun extractXmlTagValue(xml: String, tagName: String): String? {
        val regex = Regex("""<(?:[a-zA-Z0-9_-]+:)?$tagName\b[^>]*>([^<]*)</(?:[a-zA-Z0-9_-]+:)?$tagName>""", RegexOption.IGNORE_CASE)
        return regex.find(xml)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
    }

    fun buildDidlLiteMetadata(
        title: String,
        artist: String? = null,
        streamUrl: String,
        durationMs: Long = 0L,
        dateIso: String = currentIsoUtcTimestamp()
    ): String {
        val safeTitle = xmlEscape(title.ifBlank { streamUrl })
        val safeArtist = xmlEscape(artist?.trim().orEmpty().ifBlank { "unknow" })
        val safeUrl = xmlEscape(streamUrl)
        val durationAttr = if (durationMs > 0L) {
            " duration=\"${formatDlnaTime((durationMs / 1000L).toInt())}\""
        } else {
            ""
        }
        return "<DIDL-Lite xmlns=\"urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/\" " +
            "xmlns:dc=\"http://purl.org/dc/elements/1.1/\" " +
            "xmlns:upnp=\"urn:schemas-upnp-org:metadata-1-0/upnp/\" " +
            "xmlns:dlna=\"urn:schemas-dlna-org:metadata-1-0/\">" +
            "<item id=\"id\" parentID=\"0\" restricted=\"0\">" +
            "<dc:title>$safeTitle</dc:title>" +
            "<upnp:artist>$safeArtist</upnp:artist>" +
            "<dc:date>$dateIso</dc:date>" +
            "<upnp:class>object.item.videoItem</upnp:class>" +
            "<res protocolInfo=\"http-get:*:*:*\"$durationAttr>$safeUrl</res>" +
            "</item></DIDL-Lite>"
    }

    fun buildSoapEnvelope(
        action: String,
        bodyXml: String = "",
        serviceType: String = AV_TRANSPORT_SERVICE
    ): String {
        val trimmedBody = bodyXml.trim()
        val normalizedBody = if (trimmedBody.contains("<InstanceID>", ignoreCase = true)) {
            trimmedBody
        } else {
            "<InstanceID>0</InstanceID>$trimmedBody"
        }
        return "<?xml version=\"1.0\" encoding=\"utf-8\" standalone=\"yes\"?>" +
            "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\">" +
            "<s:Body>" +
            "<u:$action xmlns:u=\"$serviceType\">$normalizedBody</u:$action>" +
            "</s:Body></s:Envelope>"
    }

    fun buildRenderingControlSoap(action: String, bodyXml: String): String =
        buildSoapEnvelope(action = action, bodyXml = bodyXml, serviceType = RENDERING_CONTROL_SERVICE)

    fun buildSetAvTransportUriSoap(
        streamUrl: String,
        title: String,
        artist: String? = null,
        durationMs: Long = 0L,
        dateIso: String = currentIsoUtcTimestamp()
    ): String {
        val encodedUrl = xmlEscape(streamUrl)
        val didl = buildDidlLiteMetadata(
            title = title,
            artist = artist,
            streamUrl = streamUrl,
            durationMs = durationMs,
            dateIso = dateIso
        )
        return buildSoapEnvelope(
            action = "SetAVTransportURI",
            bodyXml = "<InstanceID>0</InstanceID><CurrentURI>$encodedUrl</CurrentURI><CurrentURIMetaData>${xmlEscape(didl)}</CurrentURIMetaData>"
        )
    }
}

class DlnaCastManager(
    private val context: Context,
    private val preferencesStore: CastPreferencesStore,
    private val bilibiliApi: BilibiliApi,
    private val playUrlResolver: BiliPlayUrlResolver,
    private val isLoggedInProvider: () -> Boolean = { false },
    private val onPossibleAuthDowngrade: (suspend () -> Unit)? = null
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var scanJob: Job? = null
    private var castJob: Job? = null
    private var pollJob: Job? = null
    private val queueIdGen = AtomicLong(1L)

    @Volatile
    private var lastActiveDevice: DlnaDevice? = null

    private val controlHttpClient: OkHttpClient by lazy {
        ApiClient.baseOkHttpClient.newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .build()
    }

    private val _castState = MutableStateFlow(
        CastUiState(selectedDevice = preferencesStore.savedDlnaDevice.value)
    )
    val castState: StateFlow<CastUiState> = _castState.asStateFlow()

    val playTargetMode: StateFlow<PlayTargetMode> = preferencesStore.playTargetMode
    val castQualityPreference: StateFlow<CastQualityPreference> = preferencesStore.castQualityPreference

    fun setPlayTargetMode(mode: PlayTargetMode) {
        preferencesStore.setPlayTargetMode(mode)
        if (mode == PlayTargetMode.BILIBILI_CLIENT) {
            scanJob?.cancel()
            scanJob = null
            _castState.update { it.copy(isScanning = false) }
        }
    }

    fun setCastQualityPreference(pref: CastQualityPreference) {
        preferencesStore.setCastQualityPreference(pref)
    }

    fun openDevicePicker(autoScan: Boolean = true, carryFailedSong: Boolean = false) {
        _castState.update { current ->
            val shouldCarry = carryFailedSong && current.castingSong != null
            current.copy(
                showDevicePicker = true,
                errorMessage = null,
                manualEntryError = null,
                pendingSong = if (shouldCarry) current.castingSong else current.pendingSong,
                pendingPageNum = if (shouldCarry) current.castingPageNum else current.pendingPageNum
            )
        }
        val shouldScan = autoScan &&
            playTargetMode.value == PlayTargetMode.DLNA_CAST &&
            !_castState.value.isScanning
        if (shouldScan) {
            scanDevices()
        }
    }

    fun dismissDevicePicker() {
        scanJob?.cancel()
        scanJob = null
        _castState.update {
            it.copy(
                showDevicePicker = false,
                isScanning = false,
                pendingSong = null,
                pendingPageNum = null,
                manualEntryError = null
            )
        }
    }

    fun clearManualEntryError() {
        if (_castState.value.manualEntryError != null) {
            _castState.update { it.copy(manualEntryError = null) }
        }
    }

    fun clearFeedback() {
        _castState.update {
            it.copy(
                errorMessage = null,
                statusMessage = if (it.isCasting || it.isResolving) it.statusMessage else null
            )
        }
    }

    fun selectDevice(device: DlnaDevice?) {
        preferencesStore.setSavedDlnaDevice(device)
        if (device == null) {
            // 清除默认设备时不关闭面板，也不破坏正在播放的 activeDevice 控制句柄
            _castState.update {
                it.copy(
                    selectedDevice = null,
                    errorMessage = null
                )
            }
            return
        }
        val pendingSong = _castState.value.pendingSong
        val pendingPage = _castState.value.pendingPageNum
        _castState.update {
            it.copy(
                selectedDevice = device,
                showDevicePicker = false,
                pendingSong = null,
                pendingPageNum = null,
                errorMessage = null,
                manualEntryError = null
            )
        }
        if (pendingSong != null) {
            castSongToDevice(device, pendingSong, pendingPage)
        }
    }

    fun addManualDevice(name: String, inputUrl: String, onResult: (Boolean) -> Unit = {}) {
        val trimmedUrl = inputUrl.trim()
        if (trimmedUrl.isEmpty()) {
            _castState.update { it.copy(manualEntryError = "请输入电视设备描述页或控制地址") }
            onResult(false)
            return
        }
        val normalizedUrl = if (
            trimmedUrl.startsWith("http://", ignoreCase = true) ||
            trimmedUrl.startsWith("https://", ignoreCase = true)
        ) {
            trimmedUrl
        } else {
            "http://$trimmedUrl"
        }
        val parsedUri = runCatching { URI.create(normalizedUrl) }.getOrNull()
        val host = parsedUri?.host?.trim().orEmpty()
        if (parsedUri == null || host.isEmpty()) {
            _castState.update {
                it.copy(manualEntryError = "地址格式无效，请输入如 http://192.168.1.20:49152/description.xml")
            }
            onResult(false)
            return
        }

        scope.launch {
            _castState.update { it.copy(isScanning = true, manualEntryError = null, errorMessage = null) }
            val resolvedDevice = withContext(Dispatchers.IO) {
                runCatching {
                    val req = Request.Builder().url(normalizedUrl).build()
                    controlHttpClient.newCall(req).execute().use { resp ->
                        val body = resp.body?.string().orEmpty()
                        if (resp.isSuccessful && body.contains("<serviceType>", ignoreCase = true)) {
                            DlnaProtocolHelper.parseDeviceDescriptionXml(body, normalizedUrl)
                        } else null
                    }
                }.getOrNull()
            }

            val finalDevice = resolvedDevice ?: DlnaDevice(
                udn = normalizedUrl,
                friendlyName = name.trim().ifBlank { host },
                locationUrl = normalizedUrl,
                avTransportControlUrl = normalizedUrl
            )
            val updatedDevices = (_castState.value.devices + finalDevice).distinctBy { it.avTransportControlUrl }
            _castState.update {
                it.copy(
                    isScanning = false,
                    devices = updatedDevices,
                    manualEntryError = null
                )
            }
            selectDevice(finalDevice)
            onResult(true)
        }
    }

    fun scanDevices(durationMs: Long = 2600L) {
        if (_castState.value.isScanning) return
        scanJob?.cancel()
        scanJob = scope.launch {
            _castState.update { it.copy(isScanning = true, errorMessage = null) }
            try {
                val found = discoverDlnaDevices(durationMs) { device ->
                    _castState.update { current ->
                        val merged = (current.devices + device)
                            .distinctBy { it.avTransportControlUrl }
                            .sortedBy { it.friendlyName.lowercase() }
                        current.copy(devices = merged)
                    }
                }
                _castState.update { current ->
                    val keptSelected = current.selectedDevice?.let { sel ->
                        found.firstOrNull { it.udn == sel.udn || it.avTransportControlUrl == sel.avTransportControlUrl }
                            ?: sel
                    }
                    if (keptSelected != null && keptSelected != current.selectedDevice) {
                        preferencesStore.setSavedDlnaDevice(keptSelected)
                    }
                    current.copy(
                        isScanning = false,
                        devices = found,
                        selectedDevice = keptSelected
                    )
                }
            } catch (e: CancellationException) {
                _castState.update { it.copy(isScanning = false) }
                throw e
            }
        }
    }

    fun requestCastSong(song: SongItem, pageNum: Int?) {
        val currentDevice = _castState.value.selectedDevice ?: preferencesStore.savedDlnaDevice.value
        if (currentDevice == null) {
            _castState.update {
                it.copy(
                    showDevicePicker = true,
                    pendingSong = song,
                    pendingPageNum = pageNum,
                    errorMessage = null
                )
            }
            if (!_castState.value.isScanning) {
                scanDevices()
            }
            return
        }
        castSongToDevice(currentDevice, song, pageNum)
    }

    fun retryLastCast() {
        val state = _castState.value
        val song = state.castingSong ?: return
        val device = state.selectedDevice ?: state.activeDevice ?: lastActiveDevice ?: preferencesStore.savedDlnaDevice.value
        if (device == null) {
            openDevicePicker(autoScan = true, carryFailedSong = true)
            return
        }
        castSongToDevice(device, song, state.castingPageNum)
    }

    fun switchVocalTrack() {
        val state = _castState.value
        val song = state.castingSong ?: return
        if (!song.hasVocalVariants) return
        val currentPage = state.castingPageNum ?: song.pageNum
        val nextPage = if (currentPage == song.offVocalPageNum) {
            song.onVocalPageNum ?: song.pageNum
        } else {
            song.offVocalPageNum ?: song.pageNum
        }
        if (nextPage == currentPage) return
        val device = state.activeDevice ?: state.selectedDevice ?: lastActiveDevice ?: preferencesStore.savedDlnaDevice.value
            ?: return
        castSongToDevice(device, song, nextPage)
    }

    fun enqueueSong(song: SongItem, pageNum: Int?) {
        val item = CastQueueItem(
            id = queueIdGen.getAndIncrement(),
            song = song,
            pageNum = pageNum
        )
        val shouldStartImmediately = !_castState.value.isCasting &&
            !_castState.value.isResolving &&
            _castState.value.queue.isEmpty() &&
            (_castState.value.selectedDevice != null || preferencesStore.savedDlnaDevice.value != null)
        if (shouldStartImmediately) {
            requestCastSong(song, pageNum)
            return
        }
        _castState.update { it.copy(queue = it.queue + item) }
    }

    fun removeFromQueue(itemId: Long) {
        _castState.update { it.copy(queue = it.queue.filterNot { q -> q.id == itemId }) }
    }

    fun moveQueueItemToTop(itemId: Long) {
        _castState.update { current ->
            val target = current.queue.firstOrNull { it.id == itemId } ?: return@update current
            current.copy(queue = listOf(target) + current.queue.filterNot { it.id == itemId })
        }
    }

    fun clearQueue() {
        _castState.update { it.copy(queue = emptyList()) }
    }

    fun playNextInQueue(): Boolean {
        val current = _castState.value
        val nextItem = current.queue.firstOrNull() ?: return false
        val device = current.activeDevice ?: current.selectedDevice ?: lastActiveDevice ?: preferencesStore.savedDlnaDevice.value
        _castState.update { it.copy(queue = it.queue.drop(1)) }
        if (device != null) {
            castSongToDevice(device, nextItem.song, nextItem.pageNum)
        } else {
            requestCastSong(nextItem.song, nextItem.pageNum)
        }
        return true
    }

    private fun resolveTrackLabel(song: SongItem, targetPage: Int): String = when {
        song.hasVocalVariants && targetPage == song.offVocalPageNum -> "伴奏"
        song.hasVocalVariants && targetPage == song.onVocalPageNum -> "原唱"
        else -> ""
    }

    private fun castSongToDevice(device: DlnaDevice, song: SongItem, pageNum: Int?) {
        val targetPage = pageNum ?: song.pageNum.coerceAtLeast(1)
        val matchedCid = if (targetPage == song.pageNum && song.cid > 0L) song.cid else 0L
        val trackLabel = resolveTrackLabel(song, targetPage)
        val trackSuffix = if (trackLabel.isNotEmpty()) " ($trackLabel)" else ""

        castJob?.cancel()
        pollJob?.cancel()
        castJob = scope.launch {
            _castState.update {
                it.copy(
                    isResolving = true,
                    isCasting = false,
                    isPaused = false,
                    activeDevice = device,
                    castingSong = song,
                    castingPageNum = targetPage,
                    positionSec = 0,
                    durationSec = song.duration.coerceAtLeast(0),
                    statusMessage = "正在解析音视频流并推送到「${device.friendlyName}」...",
                    errorMessage = null
                )
            }

            val qualityPref = preferencesStore.castQualityPreference.value
            val streamResult = playUrlResolver.resolvePlayableStream(
                api = bilibiliApi,
                bvid = song.bvid,
                pageNum = targetPage,
                knownCid = matchedCid,
                preferredQn = qualityPref.targetQn
            )
            if (streamResult.isFailure) {
                val err = streamResult.exceptionOrNull()
                if (isLoggedInProvider()) {
                    scope.launch { runCatching { onPossibleAuthDowngrade?.invoke() } }
                }
                _castState.update {
                    it.copy(
                        isResolving = false,
                        isCasting = false,
                        statusMessage = null,
                        errorMessage = "解析失败：${UserErrorFormatter.formatThrowable(err, "无法获取可投屏播放地址")}"
                    )
                }
                return@launch
            }

            val resolvedStream = streamResult.getOrThrow()

            // 若用户已登录且偏好自动/720P，但实际降级到 480P 及以下低画质，后台静默复检登录态是否过期
            if (isLoggedInProvider() &&
                qualityPref.targetQn >= 64 &&
                resolvedStream.quality in 1..32
            ) {
                scope.launch {
                    runCatching { onPossibleAuthDowngrade?.invoke() }
                }
            }

            val candidateUrls = buildList {
                add(BiliPlayUrlResolver.toTvDirectHttpUrl(resolvedStream.primaryUrl))
                resolvedStream.backupUrls.take(2).forEach { backup ->
                    val tvBackup = BiliPlayUrlResolver.toTvDirectHttpUrl(backup)
                    if (tvBackup !in this) add(tvBackup)
                }
            }

            val castOutcome = withContext(Dispatchers.IO) {
                var lastErr: Throwable? = null
                var succeeded = false

                val prevDevice = lastActiveDevice
                if (prevDevice != null && prevDevice.avTransportControlUrl != device.avTransportControlUrl) {
                    runCatching {
                        sendSoapCommand(
                            controlUrl = prevDevice.avTransportControlUrl,
                            action = "Pause",
                            bodyXml = "<InstanceID>0</InstanceID>"
                        )
                    }
                }
                lastActiveDevice = device

                for (mediaUrl in candidateUrls) {
                    val attempt = runCatching {
                        val displayTitle = "${song.cleanSongName}$trackSuffix"
                        val setUriEnvelope = DlnaProtocolHelper.buildSetAvTransportUriSoap(
                            streamUrl = mediaUrl,
                            title = displayTitle,
                            artist = song.cleanArtist,
                            durationMs = resolvedStream.durationMs
                        )
                        sendRawSoapCommand(
                            controlUrl = device.avTransportControlUrl,
                            action = "SetAVTransportURI",
                            envelope = setUriEnvelope
                        )
                        sendSoapCommand(
                            controlUrl = device.avTransportControlUrl,
                            action = "Play",
                            bodyXml = "<InstanceID>0</InstanceID><Speed>1</Speed>"
                        )
                    }
                    if (attempt.isSuccess) {
                        succeeded = true
                        break
                    } else {
                        lastErr = attempt.exceptionOrNull()
                    }
                }

                if (succeeded) Result.success(Unit) else Result.failure(lastErr ?: IllegalStateException("投屏推送失败"))
            }

            castOutcome.fold(
                onSuccess = {
                    val qualityLabel = when {
                        resolvedStream.quality >= 80 -> "1080P"
                        resolvedStream.quality >= 64 -> "720P"
                        resolvedStream.quality >= 32 -> "480P"
                        else -> "360P"
                    }
                    val totalDurSec = if (resolvedStream.durationMs > 0L) {
                        (resolvedStream.durationMs / 1000L).toInt()
                    } else {
                        song.duration.coerceAtLeast(0)
                    }
                    _castState.update {
                        it.copy(
                            isResolving = false,
                            isCasting = true,
                            isPaused = false,
                            activeDevice = device,
                            positionSec = 0,
                            durationSec = totalDurSec,
                            statusMessage = "已投屏至「${device.friendlyName}」($qualityLabel)：${song.cleanSongName}$trackSuffix",
                            errorMessage = null
                        )
                    }
                    refreshVolume(device)
                    startPlaybackPolling(device)
                },
                onFailure = { err ->
                    _castState.update {
                        it.copy(
                            isResolving = false,
                            isCasting = false,
                            statusMessage = null,
                            errorMessage = UserErrorFormatter.formatDlnaError(err, device.friendlyName)
                        )
                    }
                }
            )
        }
    }

    private fun startPlaybackPolling(device: DlnaDevice) {
        pollJob?.cancel()
        pollJob = scope.launch {
            var sawPlaying = false
            var consecutiveErrors = 0
            delay(2500L)
            while (isActive && _castState.value.isCasting) {
                val transportXml = withContext(Dispatchers.IO) {
                    runCatching {
                        sendSoapCommandForResponse(
                            controlUrl = device.avTransportControlUrl,
                            action = "GetTransportInfo",
                            bodyXml = "<InstanceID>0</InstanceID>"
                        )
                    }.getOrNull()
                }
                val positionXml = withContext(Dispatchers.IO) {
                    runCatching {
                        sendSoapCommandForResponse(
                            controlUrl = device.avTransportControlUrl,
                            action = "GetPositionInfo",
                            bodyXml = "<InstanceID>0</InstanceID>"
                        )
                    }.getOrNull()
                }

                if (transportXml == null && positionXml == null) {
                    consecutiveErrors++
                    if (consecutiveErrors >= 6) break
                } else {
                    consecutiveErrors = 0
                }

                if (positionXml != null) {
                    val relSec = DlnaProtocolHelper.parseDlnaTimeToSeconds(
                        DlnaProtocolHelper.extractXmlTagValue(positionXml, "RelTime")
                    )
                    val durSec = DlnaProtocolHelper.parseDlnaTimeToSeconds(
                        DlnaProtocolHelper.extractXmlTagValue(positionXml, "TrackDuration")
                    )
                    if (relSec != null || durSec != null) {
                        _castState.update { current ->
                            current.copy(
                                positionSec = relSec ?: current.positionSec,
                                durationSec = durSec?.takeIf { it > 0 } ?: current.durationSec
                            )
                        }
                    }
                }

                if (transportXml != null) {
                    val transportState = DlnaProtocolHelper.extractXmlTagValue(transportXml, "CurrentTransportState")
                        ?.uppercase(Locale.US)
                    when (transportState) {
                        "PLAYING" -> {
                            sawPlaying = true
                            if (_castState.value.isPaused) {
                                _castState.update { it.copy(isPaused = false) }
                            }
                        }
                        "PAUSED_PLAYBACK" -> {
                            sawPlaying = true
                            if (!_castState.value.isPaused) {
                                _castState.update { it.copy(isPaused = true) }
                            }
                        }
                        "STOPPED", "NO_MEDIA_PRESENT" -> {
                            if (sawPlaying) {
                                if (!playNextInQueue()) {
                                    _castState.update {
                                        it.copy(
                                            isCasting = false,
                                            isPaused = false,
                                            positionSec = 0,
                                            statusMessage = null
                                        )
                                    }
                                }
                                break
                            }
                        }
                    }
                }

                delay(3000L)
            }
        }
    }

    private fun refreshVolume(device: DlnaDevice) {
        if (device.renderingControlUrl.isBlank()) {
            _castState.update { it.copy(volume = null, isMuted = false) }
            return
        }
        scope.launch {
            val volXml = withContext(Dispatchers.IO) {
                runCatching {
                    sendRenderingControlForResponse(
                        controlUrl = device.renderingControlUrl,
                        action = "GetVolume",
                        bodyXml = "<InstanceID>0</InstanceID><Channel>Master</Channel>"
                    )
                }.getOrNull()
            }
            val parsedVol = volXml?.let { DlnaProtocolHelper.extractXmlTagValue(it, "CurrentVolume")?.toIntOrNull() }
            if (parsedVol != null) {
                _castState.update { it.copy(volume = parsedVol.coerceIn(0, 100)) }
            }
        }
    }

    fun setVolume(targetVolume: Int) {
        val device = _castState.value.activeDevice ?: _castState.value.selectedDevice ?: lastActiveDevice ?: return
        if (device.renderingControlUrl.isBlank()) return
        val clamped = targetVolume.coerceIn(0, 100)
        _castState.update { it.copy(volume = clamped, isMuted = clamped == 0) }
        scope.launch {
            withContext(Dispatchers.IO) {
                runCatching {
                    sendRenderingControlForResponse(
                        controlUrl = device.renderingControlUrl,
                        action = "SetVolume",
                        bodyXml = "<InstanceID>0</InstanceID><Channel>Master</Channel><DesiredVolume>$clamped</DesiredVolume>"
                    )
                }
            }
        }
    }

    fun adjustVolume(delta: Int) {
        val current = _castState.value.volume ?: 50
        setVolume(current + delta)
    }

    fun toggleMute() {
        val device = _castState.value.activeDevice ?: _castState.value.selectedDevice ?: lastActiveDevice ?: return
        if (device.renderingControlUrl.isBlank()) return
        val nextMuted = !_castState.value.isMuted
        _castState.update { it.copy(isMuted = nextMuted) }
        scope.launch {
            withContext(Dispatchers.IO) {
                runCatching {
                    sendRenderingControlForResponse(
                        controlUrl = device.renderingControlUrl,
                        action = "SetMute",
                        bodyXml = "<InstanceID>0</InstanceID><Channel>Master</Channel><DesiredMute>${if (nextMuted) 1 else 0}</DesiredMute>"
                    )
                }
            }
        }
    }

    fun seekTo(targetSeconds: Int) {
        val device = _castState.value.activeDevice ?: _castState.value.selectedDevice ?: lastActiveDevice ?: return
        val maxDur = _castState.value.durationSec
        val clamped = if (maxDur > 0) targetSeconds.coerceIn(0, maxDur) else targetSeconds.coerceAtLeast(0)
        _castState.update { it.copy(positionSec = clamped) }
        scope.launch {
            withContext(Dispatchers.IO) {
                runCatching {
                    val targetStr = DlnaProtocolHelper.formatDlnaTime(clamped)
                    sendSoapCommand(
                        controlUrl = device.avTransportControlUrl,
                        action = "Seek",
                        bodyXml = "<InstanceID>0</InstanceID><Unit>REL_TIME</Unit><Target>$targetStr</Target>"
                    )
                }
            }
        }
    }

    fun togglePauseResume() {
        val device = _castState.value.activeDevice ?: _castState.value.selectedDevice ?: lastActiveDevice ?: return
        val shouldResume = _castState.value.isPaused
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    if (shouldResume) {
                        sendSoapCommand(
                            controlUrl = device.avTransportControlUrl,
                            action = "Play",
                            bodyXml = "<InstanceID>0</InstanceID><Speed>1</Speed>"
                        )
                    } else {
                        sendSoapCommand(
                            controlUrl = device.avTransportControlUrl,
                            action = "Pause",
                            bodyXml = "<InstanceID>0</InstanceID>"
                        )
                    }
                }
            }
            result.onSuccess {
                _castState.update {
                    it.copy(
                        isPaused = !shouldResume,
                        errorMessage = null,
                        statusMessage = if (shouldResume) "继续播放：${it.castingSong?.cleanSongName.orEmpty()}" else "已暂停投屏"
                    )
                }
            }.onFailure { err ->
                _castState.update {
                    it.copy(errorMessage = "控制失败：${UserErrorFormatter.formatThrowable(err, "设备无响应")}")
                }
            }
        }
    }

    fun stopCast() {
        castJob?.cancel()
        castJob = null
        pollJob?.cancel()
        pollJob = null
        val device = _castState.value.activeDevice ?: lastActiveDevice ?: _castState.value.selectedDevice
        _castState.update {
            it.copy(
                isResolving = false,
                isCasting = false,
                isPaused = false,
                activeDevice = null,
                castingSong = null,
                castingPageNum = null,
                positionSec = 0,
                durationSec = 0,
                statusMessage = null,
                errorMessage = null
            )
        }
        if (device != null) {
            scope.launch {
                withContext(Dispatchers.IO) {
                    runCatching {
                        sendSoapCommand(
                            controlUrl = device.avTransportControlUrl,
                            action = "Stop",
                            bodyXml = "<InstanceID>0</InstanceID>"
                        )
                    }
                }
            }
        }
    }

    private suspend fun discoverDlnaDevices(
        durationMs: Long,
        onDeviceDiscovered: (DlnaDevice) -> Unit = {}
    ): List<DlnaDevice> = withContext(Dispatchers.IO) {
        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val multicastLock = wifiManager?.createMulticastLock("karanavi_dlna_lock")?.apply {
            setReferenceCounted(false)
        }
        val locationUrls = LinkedHashSet<String>()

        try {
            runCatching { multicastLock?.acquire() }

            coroutineScope {
                val fetchJobs = mutableListOf<Deferred<DlnaDevice?>>()
                val groupAddr = InetAddress.getByName("239.255.255.250")
                DatagramSocket().use { socket ->
                    socket.reuseAddress = true
                    socket.soTimeout = 250

                    val searchTargets = listOf(
                        "ssdp:all",
                        "urn:schemas-upnp-org:device:MediaRenderer:1",
                        "urn:schemas-upnp-org:service:AVTransport:1"
                    )
                    repeat(2) {
                        if (!currentCoroutineContext().isActive) return@repeat
                        for (st in searchTargets) {
                            val query = buildString {
                                append("M-SEARCH * HTTP/1.1\r\n")
                                append("HOST: 239.255.255.250:1900\r\n")
                                append("MAN: \"ssdp:discover\"\r\n")
                                append("MX: 2\r\n")
                                append("ST: $st\r\n")
                                append("\r\n")
                            }.toByteArray(Charsets.UTF_8)
                            val packet = DatagramPacket(query, query.size, InetSocketAddress(groupAddr, 1900))
                            runCatching { socket.send(packet) }
                        }
                        delay(120L)
                    }

                    val deadline = System.currentTimeMillis() + durationMs
                    val buffer = ByteArray(4096)
                    while (currentCoroutineContext().isActive && System.currentTimeMillis() < deadline) {
                        val receivePacket = DatagramPacket(buffer, buffer.size)
                        try {
                            socket.receive(receivePacket)
                            val text = String(receivePacket.data, 0, receivePacket.length, Charsets.UTF_8)
                            val headers = DlnaProtocolHelper.parseSsdpHeaders(text)
                            val loc = headers["LOCATION"]
                            if (!loc.isNullOrBlank() &&
                                (loc.startsWith("http://") || loc.startsWith("https://")) &&
                                locationUrls.add(loc)
                            ) {
                                fetchJobs.add(
                                    async {
                                        runCatching {
                                            val req = Request.Builder().url(loc).build()
                                            controlHttpClient.newCall(req).execute().use { resp ->
                                                val xml = resp.body?.string().orEmpty()
                                                if (resp.isSuccessful && xml.isNotBlank()) {
                                                    DlnaProtocolHelper.parseDeviceDescriptionXml(xml, loc)?.also { dev ->
                                                        onDeviceDiscovered(dev)
                                                    }
                                                } else null
                                            }
                                        }.getOrNull()
                                    }
                                )
                            }
                        } catch (_: SocketTimeoutException) {
                            // 等待直到扫描窗口结束
                        } catch (_: Exception) {
                            break
                        }
                    }
                }

                if (fetchJobs.isEmpty()) return@coroutineScope emptyList()
                fetchJobs.awaitAll()
                    .filterNotNull()
                    .distinctBy { it.avTransportControlUrl }
                    .sortedBy { it.friendlyName.lowercase() }
            }
        } finally {
            runCatching {
                if (multicastLock?.isHeld == true) {
                    multicastLock.release()
                }
            }
        }
    }

    private fun sendSoapCommand(controlUrl: String, action: String, bodyXml: String) {
        val envelope = DlnaProtocolHelper.buildSoapEnvelope(action, bodyXml)
        sendRawSoapCommand(controlUrl, action, envelope)
    }

    private fun sendSoapCommandForResponse(controlUrl: String, action: String, bodyXml: String): String {
        val envelope = DlnaProtocolHelper.buildSoapEnvelope(action, bodyXml)
        return sendRawSoapCommandForResponse(
            controlUrl = controlUrl,
            serviceType = "urn:schemas-upnp-org:service:AVTransport:1",
            action = action,
            envelope = envelope
        )
    }

    private fun sendRenderingControlForResponse(controlUrl: String, action: String, bodyXml: String): String {
        val envelope = DlnaProtocolHelper.buildRenderingControlSoap(action, bodyXml)
        return sendRawSoapCommandForResponse(
            controlUrl = controlUrl,
            serviceType = "urn:schemas-upnp-org:service:RenderingControl:1",
            action = action,
            envelope = envelope
        )
    }

    private fun sendRawSoapCommand(controlUrl: String, action: String, envelope: String) {
        sendRawSoapCommandForResponse(
            controlUrl = controlUrl,
            serviceType = "urn:schemas-upnp-org:service:AVTransport:1",
            action = action,
            envelope = envelope
        )
    }

    private fun sendRawSoapCommandForResponse(
        controlUrl: String,
        serviceType: String,
        action: String,
        envelope: String
    ): String {
        val request = Request.Builder()
            .url(controlUrl)
            .header("Content-Type", "text/xml; charset=\"utf-8\"")
            .header("SOAPAction", "\"$serviceType#$action\"")
            .post(envelope.toRequestBody("text/xml; charset=utf-8".toMediaType()))
            .build()
        controlHttpClient.newCall(request).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                error("HTTP ${resp.code} ($action) ${body.take(120)}")
            }
            return body
        }
    }
}
