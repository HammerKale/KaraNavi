package com.karanavi.app.data.api

import com.karanavi.app.data.api.model.BiliBaseResponse
import com.karanavi.app.data.api.model.NavData
import com.karanavi.app.data.api.model.PlayDurlItem
import com.karanavi.app.data.api.model.PlayUrlData
import com.karanavi.app.data.api.model.QrCodeGenerateData
import com.karanavi.app.data.api.model.QrCodePollData
import com.karanavi.app.domain.model.QrPollOutcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.serializer
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.TreeMap
import java.util.concurrent.TimeUnit

data class ResolvedVideoStream(
    val bvid: String,
    val cid: Long,
    val pageNum: Int,
    val primaryUrl: String,
    val backupUrls: List<String>,
    val quality: Int,
    val format: String,
    val durationMs: Long
)

data class BiliAccountInfo(
    val isLogin: Boolean,
    val mid: Long,
    val uname: String,
    val isVip: Boolean,
    val face: String = ""
) {
    fun formatSummary(): String {
        if (!isLogin) return ""
        return uname.ifBlank { "UID $mid" }
    }
}

class BiliPassportClient(
    baseOkHttpClient: OkHttpClient = ApiClient.baseOkHttpClient,
    private val json: kotlinx.serialization.json.Json = ApiClient.sharedJson
) {
    private val passportHttpClient: OkHttpClient by lazy {
        baseOkHttpClient.newBuilder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    suspend fun generateQrCode(): Result<QrCodeGenerateData> = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url("https://passport.bilibili.com/x/passport-login/web/qrcode/generate")
                .header("User-Agent", USER_AGENT)
                .header("Referer", "https://passport.bilibili.com/login")
                .build()
            passportHttpClient.newCall(request).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val parsed = json.decodeFromString(
                    BiliBaseResponse.serializer(QrCodeGenerateData.serializer()),
                    body
                )
                if (parsed.code != 0 || parsed.data == null || parsed.data.url.isBlank()) {
                    error(parsed.message.ifBlank { "获取二维码失败 (code=${parsed.code})" })
                }
                parsed.data
            }
        }
    }

    suspend fun pollQrCode(qrcodeKey: String): Result<QrPollOutcome> = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url("https://passport.bilibili.com/x/passport-login/web/qrcode/poll?qrcode_key=$qrcodeKey")
                .header("User-Agent", USER_AGENT)
                .header("Referer", "https://passport.bilibili.com/login")
                .build()
            passportHttpClient.newCall(request).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val parsed = json.decodeFromString(
                    BiliBaseResponse.serializer(QrCodePollData.serializer()),
                    body
                )
                if (parsed.code != 0 || parsed.data == null) {
                    return@runCatching QrPollOutcome.Failed(
                        parsed.message.ifBlank { "轮询状态异常 (code=${parsed.code})" }
                    )
                }
                val data = parsed.data
                when (data.code) {
                    0 -> {
                        val cookieHeader = extractCookies(
                            setCookieHeaders = resp.headers("Set-Cookie"),
                            crossDomainUrl = data.url
                        )
                        if (cookieHeader.isBlank()) {
                            QrPollOutcome.Failed("登录已确认但未提取到有效Cookie")
                        } else {
                            QrPollOutcome.Success(cookieHeader, data.refreshToken)
                        }
                    }
                    86101 -> QrPollOutcome.WaitingScan
                    86090 -> QrPollOutcome.WaitingConfirm
                    86038 -> QrPollOutcome.Expired
                    else -> QrPollOutcome.Failed(data.message.ifBlank { "扫码失败 (code=${data.code})" })
                }
            }
        }
    }

    suspend fun verifyAccount(api: BilibiliApi): Result<BiliAccountInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val resp = api.getNavInfo()
            val data: NavData? = resp.data
            if (resp.code != 0 || data == null || !data.isLogin) {
                BiliAccountInfo(isLogin = false, mid = 0L, uname = "", isVip = false, face = "")
            } else {
                BiliAccountInfo(
                    isLogin = true,
                    mid = data.mid,
                    uname = data.uname.ifBlank { "UID ${data.mid}" },
                    isVip = data.vipStatus == 1,
                    face = data.face.trim()
                )
            }
        }
    }

    companion object {
        private const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
        private val cookiePrefixRegex = Regex("(?i)^cookie\\s*:\\s*")
        private val preferredCookieKeys = setOf("SESSDATA", "bili_jct", "DedeUserID", "DedeUserID__ckMd5", "sid")

        fun normalizeCookieInput(raw: String): String {
        val trimmed = raw.trim()
            .replaceFirst(cookiePrefixRegex, "")
            .replace("\r", "")
            .replace("\n", "; ")
            .trim()
        if (trimmed.isEmpty()) return ""
        return if ('=' in trimmed) trimmed else "SESSDATA=$trimmed"
    }

    fun extractCookieValue(cookieHeader: String, key: String): String? {
        if (cookieHeader.isBlank() || key.isBlank()) return null
        val segments = cookieHeader.split(';')
        for (segment in segments) {
            val pair = segment.trim()
            val eqIdx = pair.indexOf('=')
            if (eqIdx <= 0) continue
            val k = pair.substring(0, eqIdx).trim()
            if (k.equals(key, ignoreCase = true)) {
                val v = pair.substring(eqIdx + 1).trim()
                if (v.isNotEmpty()) return v
            }
        }
        return null
    }

    fun extractCsrfToken(cookieHeader: String): String? =
        extractCookieValue(cookieHeader, "bili_jct")

    fun extractCookies(setCookieHeaders: List<String>, crossDomainUrl: String): String {
        val cookieMap = LinkedHashMap<String, String>()
        val preferredKeys = preferredCookieKeys

        for (header in setCookieHeaders) {
            val pair = header.substringBefore(';').trim()
            val eqIdx = pair.indexOf('=')
            if (eqIdx > 0) {
                val k = pair.substring(0, eqIdx).trim()
                val v = pair.substring(eqIdx + 1).trim()
                if (k.isNotEmpty() && v.isNotEmpty()) {
                    cookieMap[k] = v
                }
            }
        }

        if (crossDomainUrl.isNotBlank()) {
            runCatching {
                val query = URI(crossDomainUrl).rawQuery.orEmpty()
                for (segment in query.split('&')) {
                    val eqIdx = segment.indexOf('=')
                    if (eqIdx > 0) {
                        val key = URLDecoder.decode(segment.substring(0, eqIdx), "UTF-8")
                        val valStr = URLDecoder.decode(segment.substring(eqIdx + 1), "UTF-8")
                        if (preferredKeys.contains(key) && valStr.isNotEmpty() && !cookieMap.containsKey(key)) {
                            cookieMap[key] = valStr
                        }
                    }
                }
            }
        }

        return cookieMap.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }
    }
}

class BiliPlayUrlResolver(
    private val sessionStore: BiliSessionStore = BiliSessionStore()
) {
    @Volatile
    private var cachedMixinKey: Pair<Long, String>? = null
    private val mixinKeyMutex = Mutex()
    private val buvidMutex = Mutex()

    fun invalidateWbiCache() {
        cachedMixinKey = null
    }

    suspend fun ensureBuvid3(api: BilibiliApi): String {
        val existingCookieBuvid = BiliPassportClient.extractCookieValue(sessionStore.cookieHeader, "buvid3")
        if (!existingCookieBuvid.isNullOrBlank()) {
            sessionStore.updateBuvid3(existingCookieBuvid)
            return existingCookieBuvid
        }
        val cached = sessionStore.buvid3Header
        if (cached.isNotBlank()) return cached
        return buvidMutex.withLock {
            val rechecked = sessionStore.buvid3Header
            if (rechecked.isNotBlank()) return@withLock rechecked
            val fetched = runCatching { api.getBuvidSpi().data?.b3?.trim().orEmpty() }.getOrDefault("")
            if (fetched.isNotBlank()) {
                sessionStore.updateBuvid3(fetched)
            }
            fetched
        }
    }

    suspend fun resolvePlayableStream(
        api: BilibiliApi,
        bvid: String,
        pageNum: Int,
        knownCid: Long = 0L,
        preferredQn: Int = 80
    ): Result<ResolvedVideoStream> = withContext(Dispatchers.IO) {
        runCatching {
            val safePage = if (pageNum > 0) pageNum else 1
            val targetQn = preferredQn.takeIf { it > 0 } ?: 80
            var resolvedAid = bv2av(bvid) ?: 0L
            val resolvedCid = if (knownCid > 0L && resolvedAid > 0L) {
                knownCid
            } else {
                val viewResp = api.getVideoDetail(bvid)
                val viewData = viewResp.data
                if (resolvedAid <= 0L && viewData != null) {
                    resolvedAid = viewData.aid
                }
                val pages = viewData?.pages.orEmpty()
                knownCid.takeIf { it > 0L }
                    ?: pages.firstOrNull { it.page == safePage }?.cid
                    ?: pages.firstOrNull()?.cid
                    ?: error(viewResp.message.ifBlank { "未获取到视频分P信息 ($bvid P$safePage)" })
            }

            // 1. 首选 PiliNara 同款 `/x/tv/playurl` (is_proj=1)，直出 `ua=tvproj` 的全兼容 MP4 流
            var playData = if (resolvedAid > 0L) {
                fetchTvProjPlayData(api, aid = resolvedAid, cid = resolvedCid, qn = targetQn)
            } else null

            // 2. 回退到 HTML5/PC PlayURL
            if (extractDurlPrimary(playData) == null) {
                playData = fetchWbiPlayData(api, bvid, resolvedCid, platform = "html5", qn = targetQn)
            }
            if (extractDurlPrimary(playData) == null) {
                val fallbackResp = api.getLegacyPlayUrl(
                    bvid = bvid,
                    cid = resolvedCid,
                    qn = targetQn,
                    fnval = 1,
                    platform = "html5",
                    type = "mp4",
                    highQuality = if (targetQn >= 64) 1 else 0
                )
                if (fallbackResp.code == 0 && extractDurlPrimary(fallbackResp.data) != null) {
                    playData = fallbackResp.data
                } else {
                    val pcData = fetchWbiPlayData(api, bvid, resolvedCid, platform = "pc", qn = targetQn)
                    if (extractDurlPrimary(pcData) != null) {
                        playData = pcData
                    } else if (playData == null && fallbackResp.code != 0) {
                        error(fallbackResp.message.ifBlank { "获取播放流失败 (code=${fallbackResp.code})" })
                    }
                }
            }

            val durlItem = extractDurlPrimary(playData)
                ?: error("该视频暂未返回可直投的MP4播放地址")
            val nonNullPlayData = playData!!
            val (bestRawPrimary, rankedRawBackups) = selectBestMp4Urls(durlItem)
            val allRaw = buildList {
                if (bestRawPrimary.isNotBlank()) add(bestRawPrimary)
                addAll(rankedRawBackups)
            }
            val tvOptimizedUrl = getPiliNaraCdnUrl(allRaw).ifBlank { bestRawPrimary }
            val backups = (listOf(bestRawPrimary) + rankedRawBackups)
                .map { it.trim() }
                .filter { it.isNotBlank() && it != tvOptimizedUrl }
                .distinct()

            ResolvedVideoStream(
                bvid = bvid,
                cid = resolvedCid,
                pageNum = safePage,
                primaryUrl = tvOptimizedUrl,
                backupUrls = backups,
                quality = nonNullPlayData.quality,
                format = nonNullPlayData.format,
                durationMs = durlItem.length.takeIf { it > 0L } ?: nonNullPlayData.timelength
            )
        }
    }

    private suspend fun fetchTvProjPlayData(
        api: BilibiliApi,
        aid: Long,
        cid: Long,
        qn: Int = 80
    ): PlayUrlData? {
        val rawParams = mapOf(
            "actionKey" to "appkey",
            "cid" to cid.toString(),
            "fourk" to "1",
            "is_proj" to "1",
            "mobi_app" to "android",
            "object_id" to aid.toString(),
            "platform" to "android",
            "playurl_type" to "1",
            "protocol" to "0",
            "qn" to qn.toString()
        )
        val signedParams = appSign(rawParams)
        val resp = runCatching { api.getTvPlayUrl(signedParams) }.getOrNull() ?: return null
        return if (resp.code == 0) resp.data else null
    }

    private suspend fun fetchWbiPlayData(
        api: BilibiliApi,
        bvid: String,
        cid: Long,
        platform: String = "html5",
        qn: Int = 80,
        allowRetryOn403: Boolean = true
    ): PlayUrlData? {
        val mixinKey = getOrFetchMixinKey(api) ?: return null
        val params = mutableMapOf(
            "bvid" to bvid,
            "cid" to cid.toString(),
            "qn" to qn.toString(),
            "fnval" to "1",
            "fnver" to "0",
            "fourk" to if (qn >= 80) "1" else "0",
            "platform" to platform
        )
        if (platform == "html5") {
            params["type"] = "mp4"
            if (qn >= 64) {
                params["high_quality"] = "1"
            }
        }
        val signed = WbiSignature.signParams(params, mixinKey)
        val resp = runCatching { api.getWbiPlayUrl(signed) }.getOrNull() ?: return null
        if (resp.code == -403) {
            cachedMixinKey = null
            if (allowRetryOn403) {
                return fetchWbiPlayData(api, bvid, cid, platform, qn, allowRetryOn403 = false)
            }
        }
        return if (resp.code == 0) resp.data else null
    }

    suspend fun getOrFetchMixinKey(api: BilibiliApi): String? {
        val now = System.currentTimeMillis()
        val cached = cachedMixinKey
        if (cached != null && now - cached.first < CACHE_TTL_MS && cached.second.isNotBlank()) {
            return cached.second
        }
        return mixinKeyMutex.withLock {
            val freshNow = System.currentTimeMillis()
            val rechecked = cachedMixinKey
            if (rechecked != null && freshNow - rechecked.first < CACHE_TTL_MS && rechecked.second.isNotBlank()) {
                return@withLock rechecked.second
            }
            val nav = runCatching { api.getNavInfo() }.getOrNull()?.data?.wbiImg ?: return@withLock null
            if (nav.imgUrl.isBlank() || nav.subUrl.isBlank()) return@withLock null
            val (imgKey, subKey) = WbiSignature.extractKeys(nav.imgUrl, nav.subUrl)
            val mixin = WbiSignature.getMixinKey(imgKey + subKey)
            if (mixin.isNotBlank()) {
                cachedMixinKey = freshNow to mixin
            }
            mixin.ifBlank { null }
        }
    }

    private fun extractDurlPrimary(data: PlayUrlData?) =
        data?.durl?.firstOrNull { it.url.isNotBlank() }

    companion object {
        private const val CACHE_TTL_MS = 30 * 60 * 1000L
        private const val TV_APP_KEY = "dfca71928277209b"
        private const val TV_APP_SEC = "b5475a8825547a4fc26c7d518eaaa02e"
        const val DEFAULT_TV_MIRROR_HOST = "upos-sz-mirrorali.bilivideo.com"
        private const val PROXY_TF_HOST = "proxy-tf-all-ws.bilivideo.com"

        private const val BV_XOR_CODE = 23442827791579L
        private const val BV_MASK_CODE = 2251799813685247L
        private const val BV_BASE = 58L
        private const val BV_ALPHABET = "FcwAPNKTMug3GV5Lj7EJnHpWsx4tb8haYeviqBz6rkCy12mUSDQX9RdoZf"
        private val bvInv = BV_ALPHABET.withIndex().associate { (i, c) -> c to i }

        private val mirrorRegex = Regex(
            """^https?://(?:upos-\w+-(?!302)\w+|(?:upos|proxy)-tf-[^/]+)\.(?:bilivideo|akamaized)\.(?:com|net)/upgcxcode"""
        )
        private val mCdnTfRegex = Regex(
            """^https?://(?:(?:\d{1,3}\.){3}\d{1,3}|[^/]+\.mcdn\.bilivideo\.(?:com|cn|net))(?::\d{1,5})?/v\d/resource"""
        )
        private val hexChars = "0123456789abcdef".toCharArray()

    /**
     * 移植 PiliNara `IdUtils.bv2av`：将 12 位 BV 号解码为 av/aid。
     */
    fun bv2av(bvid: String): Long? {
        val trimmed = bvid.trim()
        if (trimmed.length != 12 || !trimmed.startsWith("BV1")) return null
        val arr = trimmed.substring(3).toCharArray()
        val t0 = arr[0]; arr[0] = arr[6]; arr[6] = t0
        val t1 = arr[1]; arr[1] = arr[4]; arr[4] = t1
        var tmp = 0L
        for (c in arr) {
            val idx = bvInv[c] ?: return null
            tmp = tmp * BV_BASE + idx
        }
        return (tmp and BV_MASK_CODE) xor BV_XOR_CODE
    }

    /**
     * 移植 PiliNara `AppSign.appSign`：为 `/x/tv/playurl` 生成 appkey + ts + md5(sign) 参数。
     */
    fun appSign(
        params: Map<String, String>,
        appKey: String = TV_APP_KEY,
        appSec: String = TV_APP_SEC,
        tsSeconds: Long = System.currentTimeMillis() / 1000L
    ): Map<String, String> {
        val sorted = TreeMap<String, String>(params)
        sorted["appkey"] = appKey
        sorted["ts"] = tsSeconds.toString()
        val query = sorted.entries.joinToString("&") { (k, v) ->
            "${encodePercent(k)}=${encodePercent(v)}"
        }
        val sign = md5Hex(query + appSec)
        return LinkedHashMap(sorted).apply {
            put("sign", sign)
        }
    }

    /**
     * 移植 PiliNara `VideoUtils.getCdnUrl`：将 bcache 裸 IP / mcdn 的 `/upgcxcode/` 链接统一替换为稳定的阿里 CDN 镜像域名。
     */
    fun getPiliNaraCdnUrl(
        urls: List<String>,
        defaultMirrorHost: String = DEFAULT_TV_MIRROR_HOST
    ): String {
        val cleanUrls = urls.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleanUrls.isEmpty()) return ""

        var mcdnTf: String? = null
        var mcdnUpgcxcode: String? = null
        var last = cleanUrls.first()

        for (url in cleanUrls) {
            last = url
            if (mirrorRegex.containsMatchIn(url)) {
                val query = runCatching { URI.create(url).rawQuery }.getOrNull().orEmpty()
                val isMcdnOs = query.split('&').any { it == "os=mcdn" }
                if (isMcdnOs) {
                    mcdnUpgcxcode = url
                } else {
                    return replaceUrlHost(url, defaultMirrorHost)
                }
            }
            if (mCdnTfRegex.containsMatchIn(url)) {
                mcdnTf = url
                continue
            }
            if (url.contains("/upgcxcode/")) {
                mcdnUpgcxcode = url
                continue
            }
        }

        if (mcdnUpgcxcode != null) {
            return replaceUrlHost(mcdnUpgcxcode, defaultMirrorHost)
        }
        return if (mcdnTf != null) {
            "https://$PROXY_TF_HOST?url=${encodePercent(mcdnTf)}"
        } else {
            last
        }
    }

    private fun replaceUrlHost(rawUrl: String, newHost: String): String {
        val schemeEnd = rawUrl.indexOf("://")
        if (schemeEnd < 0) return rawUrl
        val authorityStart = schemeEnd + 3
        val pathStart = rawUrl.indexOf('/', authorityStart)
        return if (pathStart < 0) {
            rawUrl.substring(0, authorityStart) + newHost
        } else {
            rawUrl.substring(0, authorityStart) + newHost + rawUrl.substring(pathStart)
        }
    }

    private fun encodePercent(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    private fun md5Hex(input: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(input.toByteArray(Charsets.UTF_8))
        val out = CharArray(digest.size * 2)
        for (i in digest.indices) {
            val v = digest[i].toInt() and 0xFF
            out[i * 2] = hexChars[v ushr 4]
            out[i * 2 + 1] = hexChars[v and 0x0F]
        }
        return String(out)
    }

    /**
     * 对 durl 主备地址进行排序：优先选择官方 upos/非 mcdn 节点的 MP4 链接，提升电视直接拉流成功率。
     */
    fun selectBestMp4Urls(durlItem: PlayDurlItem): Pair<String, List<String>> {
        val rawCandidates = buildList {
            if (durlItem.url.isNotBlank()) add(durlItem.url.trim())
            durlItem.backupUrl.orEmpty()
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .forEach { add(it) }
        }.distinct()

        if (rawCandidates.isEmpty()) return "" to emptyList()

        val sorted = rawCandidates.sortedBy { url ->
            val lower = url.lowercase()
            val isMcdn = lower.contains("mcdn.bilivideo") || lower.contains("os=mcdn")
            val isUpos = lower.contains("upos-")
            val isMp4Path = lower.substringBefore('?').endsWith(".mp4")
            when {
                !isMcdn && isMp4Path && isUpos -> 0
                !isMcdn && isMp4Path -> 1
                !isMcdn -> 2
                else -> 3
            }
        }
        return sorted.first() to sorted.drop(1)
    }

    /**
     * 电视端直连播放流优先走 HTTP 明文，避免部分老旧电视/KTV 机顶盒 CA 证书过期导致 TLS 握手黑屏。
     */
    fun toTvDirectHttpUrl(url: String): String {
        val trimmed = url.trim()
        return if (trimmed.startsWith("https://", ignoreCase = true)) {
            "http://" + trimmed.substring(8)
        } else {
            trimmed
        }
    }
    }
}
