package com.karanavi.app.cast

import android.content.Context
import android.net.wifi.WifiManager
import androidx.compose.runtime.Immutable
import com.karanavi.app.data.api.ApiClient
import com.karanavi.app.data.api.BiliPlayUrlResolver
import com.karanavi.app.data.db.model.SongItem
import com.karanavi.app.data.repository.UserPreferencesRepository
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
import javax.xml.XMLConstants
import javax.xml.parsers.SAXParserFactory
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

@Immutable
data class DlnaDevice(
    val udn: String,
    val friendlyName: String,
    val locationUrl: String,
    val avTransportControlUrl: String
)

enum class PlayTargetMode(val label: String) {
    DLNA_CAST("DLNA投屏"),
    BILIBILI_CLIENT("跳转Bilibili")
}

enum class CastQualityPreference(val label: String, val targetQn: Int) {
    AUTO("自动", 80),
    Q_720P("720P", 64),
    Q_360P("360P", 16);

    companion object {
        fun fromStoredName(raw: String?): CastQualityPreference = when (raw) {
            "Q_1080P" -> AUTO
            "Q_480P" -> Q_360P
            else -> entries.firstOrNull { it.name == raw } ?: AUTO
        }
    }
}

@Immutable
data class CastUiState(
    val isScanning: Boolean = false,
    val devices: List<DlnaDevice> = emptyList(),
    val selectedDevice: DlnaDevice? = null,
    val showDevicePicker: Boolean = false,
    val isCasting: Boolean = false,
    val isPaused: Boolean = false,
    val castingSong: SongItem? = null,
    val castingPageNum: Int? = null,
    val pendingSong: SongItem? = null,
    val pendingPageNum: Int? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

/**
 * 纯协议层解析与 SOAP / DIDL-Lite 报文构建工具，便于单元测试。
 */
object DlnaProtocolHelper {
    private const val AV_TRANSPORT_SERVICE = "urn:schemas-upnp-org:service:AVTransport:1"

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
        var avControlUrl: String? = null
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
                private var captureTarget = 0 // 0=none, 1=urlBase, 2=docOrDevFriendly, 3=docOrDevUdn, 4=devType, 5=sType, 6=sId, 7=cUrl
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
                        if (topDevice != null &&
                            topDevice.avControlUrl == null &&
                            curControlUrl.isNotBlank() &&
                            (curServiceType.contains("AVTransport", ignoreCase = true) ||
                                curServiceId.contains("AVTransport", ignoreCase = true))
                        ) {
                            topDevice.avControlUrl = curControlUrl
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
                val rawControlUrl: String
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
                    rawControlUrl = avControlUrl
                )
                if (isRenderer && rendererCandidate == null) {
                    rendererCandidate = candidate
                } else if (avCandidate == null) {
                    avCandidate = candidate
                }
            }

            val chosen = rendererCandidate ?: avCandidate ?: return null
            val normalizedControl = normalizeLegacyControlUrl(chosen.rawControlUrl)
            val resolvedControlUrl = if (
                normalizedControl.startsWith("http://", ignoreCase = true) ||
                normalizedControl.startsWith("https://", ignoreCase = true)
            ) {
                normalizedControl
            } else {
                val baseWithSlash = if (urlBase.endsWith("/")) urlBase else "$urlBase/"
                URI.create(baseWithSlash).resolve(normalizedControl).toString()
            }

            DlnaDevice(
                udn = chosen.udn.ifBlank { resolvedControlUrl },
                friendlyName = chosen.friendlyName.ifBlank { URI.create(locationUrl).host ?: "DLNA电视设备" },
                locationUrl = locationUrl,
                avTransportControlUrl = resolvedControlUrl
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
        return "<DIDL-Lite xmlns=\"urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/\" " +
            "xmlns:dc=\"http://purl.org/dc/elements/1.1/\" " +
            "xmlns:upnp=\"urn:schemas-upnp-org:metadata-1-0/upnp/\" " +
            "xmlns:dlna=\"urn:schemas-dlna-org:metadata-1-0/\">" +
            "<item id=\"id\" parentID=\"0\" restricted=\"0\">" +
            "<dc:title>$safeTitle</dc:title>" +
            "<upnp:artist>$safeArtist</upnp:artist>" +
            "<dc:date>$dateIso</dc:date>" +
            "<upnp:class>object.item.videoItem</upnp:class>" +
            "<res protocolInfo=\"http-get:*:*:*\">$safeUrl</res>" +
            "</item></DIDL-Lite>"
    }

    fun buildSoapEnvelope(action: String, bodyXml: String = ""): String {
        val trimmedBody = bodyXml.trim()
        val normalizedBody = if (trimmedBody.contains("<InstanceID>", ignoreCase = true)) {
            trimmedBody
        } else {
            "<InstanceID>0</InstanceID>$trimmedBody"
        }
        return "<?xml version=\"1.0\" encoding=\"utf-8\" standalone=\"yes\"?>" +
            "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\">" +
            "<s:Body>" +
            "<u:$action xmlns:u=\"$AV_TRANSPORT_SERVICE\">$normalizedBody</u:$action>" +
            "</s:Body></s:Envelope>"
    }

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
    private val preferencesRepository: UserPreferencesRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var scanJob: Job? = null
    private var castJob: Job? = null

    @Volatile
    private var lastActiveDevice: DlnaDevice? = null

    private val controlHttpClient: OkHttpClient by lazy {
        ApiClient.baseOkHttpClient.newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .build()
    }

    private val _castState = MutableStateFlow(
        CastUiState(selectedDevice = preferencesRepository.savedDlnaDevice.value)
    )
    val castState: StateFlow<CastUiState> = _castState.asStateFlow()

    val playTargetMode: StateFlow<PlayTargetMode> = preferencesRepository.playTargetMode
    val castQualityPreference: StateFlow<CastQualityPreference> = preferencesRepository.castQualityPreference

    fun setPlayTargetMode(mode: PlayTargetMode) {
        preferencesRepository.setPlayTargetMode(mode)
    }

    fun setCastQualityPreference(pref: CastQualityPreference) {
        preferencesRepository.setCastQualityPreference(pref)
    }

    fun openDevicePicker(autoScan: Boolean = true) {
        _castState.update { it.copy(showDevicePicker = true, errorMessage = null) }
        if (autoScan && !_castState.value.isScanning) {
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
                pendingPageNum = null
            )
        }
    }

    fun clearFeedback() {
        _castState.update { it.copy(errorMessage = null, statusMessage = null) }
    }

    fun selectDevice(device: DlnaDevice?) {
        preferencesRepository.setSavedDlnaDevice(device)
        val pendingSong = _castState.value.pendingSong
        val pendingPage = _castState.value.pendingPageNum
        _castState.update {
            it.copy(
                selectedDevice = device,
                showDevicePicker = false,
                pendingSong = null,
                pendingPageNum = null,
                errorMessage = null
            )
        }
        if (device != null && pendingSong != null) {
            castSongToDevice(device, pendingSong, pendingPage)
        }
    }

    fun addManualDevice(name: String, inputUrl: String) {
        val trimmedUrl = inputUrl.trim()
        if (trimmedUrl.isEmpty()) return
        scope.launch {
            _castState.update { it.copy(isScanning = true, errorMessage = null) }
            val resolvedDevice = withContext(Dispatchers.IO) {
                val normalizedUrl = if (trimmedUrl.startsWith("http://") || trimmedUrl.startsWith("https://")) {
                    trimmedUrl
                } else {
                    "http://$trimmedUrl"
                }
                val fetched = runCatching {
                    val req = Request.Builder().url(normalizedUrl).build()
                    controlHttpClient.newCall(req).execute().use { resp ->
                        val body = resp.body?.string().orEmpty()
                        if (resp.isSuccessful && body.contains("<serviceType>", ignoreCase = true)) {
                            DlnaProtocolHelper.parseDeviceDescriptionXml(body, normalizedUrl)
                        } else null
                    }
                }.getOrNull()

                fetched ?: DlnaDevice(
                    udn = normalizedUrl,
                    friendlyName = name.trim().ifBlank { URI.create(normalizedUrl).host ?: "自定义电视" },
                    locationUrl = normalizedUrl,
                    avTransportControlUrl = normalizedUrl
                )
            }
            val updatedDevices = (_castState.value.devices + resolvedDevice).distinctBy { it.avTransportControlUrl }
            _castState.update {
                it.copy(
                    isScanning = false,
                    devices = updatedDevices
                )
            }
            selectDevice(resolvedDevice)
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
        val currentDevice = _castState.value.selectedDevice ?: preferencesRepository.savedDlnaDevice.value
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

    private fun castSongToDevice(device: DlnaDevice, song: SongItem, pageNum: Int?) {
        val targetPage = pageNum ?: song.pageNum.coerceAtLeast(1)
        val matchedCid = if (targetPage == song.pageNum && song.cid > 0L) song.cid else 0L

        castJob?.cancel()
        castJob = scope.launch {
            _castState.update {
                it.copy(
                    isCasting = true,
                    isPaused = false,
                    castingSong = song,
                    castingPageNum = targetPage,
                    statusMessage = "正在解析音视频流并推送到「${device.friendlyName}」...",
                    errorMessage = null
                )
            }

            val qualityPref = preferencesRepository.castQualityPreference.value
            val streamResult = BiliPlayUrlResolver.resolvePlayableStream(
                api = ApiClient.bilibiliApi,
                bvid = song.bvid,
                pageNum = targetPage,
                knownCid = matchedCid,
                preferredQn = qualityPref.targetQn
            )
            if (streamResult.isFailure) {
                val errMsg = streamResult.exceptionOrNull()?.message ?: "解析Bilibili播放地址失败"
                _castState.update {
                    it.copy(
                        isCasting = false,
                        statusMessage = null,
                        errorMessage = "解析失败：$errMsg"
                    )
                }
                return@launch
            }

            val resolvedStream = streamResult.getOrThrow()

            // 若用户已登录且偏好自动/720P，但实际降级到 360P 及以下低画质，后台静默复检登录态是否过期
            if (preferencesRepository.biliCookie.value.isNotBlank() &&
                qualityPref.targetQn >= 64 &&
                resolvedStream.quality in 1..16
            ) {
                scope.launch {
                    preferencesRepository.verifyBiliLoginSilently(force = true)
                }
            }

            val castOutcome = withContext(Dispatchers.IO) {
                runCatching {
                    val mediaUrl = BiliPlayUrlResolver.toTvDirectHttpUrl(resolvedStream.primaryUrl)
                    val trackLabel = when {
                        song.hasVocalVariants && targetPage == song.offVocalPageNum -> " (伴奏)"
                        song.hasVocalVariants && targetPage == song.onVocalPageNum -> " (原唱)"
                        else -> ""
                    }
                    val displayTitle = "${song.cleanSongName}$trackLabel"
                    val setUriEnvelope = DlnaProtocolHelper.buildSetAvTransportUriSoap(
                        streamUrl = mediaUrl,
                        title = displayTitle,
                        artist = song.cleanArtist,
                        durationMs = resolvedStream.durationMs
                    )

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

                    // 仿 PiliNara：直接 SetAVTransportURI 后紧跟 Play，避免提前 Stop 或重复 Play 打断播放器状态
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
            }

            castOutcome.fold(
                onSuccess = {
                    val qualityLabel = when {
                        resolvedStream.quality >= 80 -> "1080P"
                        resolvedStream.quality >= 64 -> "720P"
                        resolvedStream.quality >= 32 -> "480P"
                        else -> "360P"
                    }
                    _castState.update {
                        it.copy(
                            isCasting = true,
                            isPaused = false,
                            statusMessage = "已投屏至「${device.friendlyName}」($qualityLabel)：${song.cleanSongName}",
                            errorMessage = null
                        )
                    }
                },
                onFailure = { err ->
                    _castState.update {
                        it.copy(
                            isCasting = false,
                            statusMessage = null,
                            errorMessage = "投屏到「${device.friendlyName}」失败：${err.message ?: "请检查电视是否与手机在同一Wi-Fi"}"
                        )
                    }
                }
            )
        }
    }

    fun togglePauseResume() {
        val device = _castState.value.selectedDevice ?: return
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
                        statusMessage = if (shouldResume) "继续播放：${it.castingSong?.cleanSongName.orEmpty()}" else "已暂停投屏"
                    )
                }
            }.onFailure { err ->
                _castState.update {
                    it.copy(errorMessage = "控制失败：${err.message ?: "设备无响应"}")
                }
            }
        }
    }

    fun stopCast() {
        val device = _castState.value.selectedDevice
        scope.launch {
            if (device != null) {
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
            _castState.update {
                it.copy(
                    isCasting = false,
                    isPaused = false,
                    castingSong = null,
                    castingPageNum = null,
                    statusMessage = null
                )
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
                                // 收到 LOCATION 后立即并发拉取设备描述 XML 并增量回传，无需苦等 2.6s 窗口结束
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

    private fun sendRawSoapCommand(controlUrl: String, action: String, envelope: String) {
        val request = Request.Builder()
            .url(controlUrl)
            .header("Content-Type", "text/xml; charset=\"utf-8\"")
            .header("SOAPAction", "\"urn:schemas-upnp-org:service:AVTransport:1#$action\"")
            .post(envelope.toRequestBody("text/xml; charset=utf-8".toMediaType()))
            .build()
        controlHttpClient.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) {
                val errBody = resp.body?.string().orEmpty().take(180)
                error("HTTP ${resp.code} ($action) $errBody")
            }
        }
    }
}
