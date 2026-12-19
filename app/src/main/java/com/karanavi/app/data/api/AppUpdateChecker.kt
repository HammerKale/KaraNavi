package com.karanavi.app.data.api

import com.karanavi.app.domain.model.AppReleaseInfo
import com.karanavi.app.domain.model.AppUpdateCheckResult
import com.karanavi.app.domain.model.AppUpdateGateway
import com.karanavi.app.domain.model.AppVersionComparator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

@Serializable
private data class GitHubReleaseAssetDto(
    val name: String = "",
    @SerialName("browser_download_url") val browserDownloadUrl: String = ""
)

@Serializable
private data class GitHubLatestReleaseDto(
    @SerialName("tag_name") val tagName: String = "",
    val name: String = "",
    val body: String = "",
    @SerialName("html_url") val htmlUrl: String = "",
    val assets: List<GitHubReleaseAssetDto> = emptyList()
)

class AppUpdateChecker(
    baseOkHttpClient: OkHttpClient = ApiClient.baseOkHttpClient,
    private val json: Json = ApiClient.sharedJson,
    private val latestReleaseApiUrl: String = GITHUB_LATEST_RELEASE_API
) : AppUpdateGateway {

    private val httpClient: OkHttpClient by lazy {
        baseOkHttpClient.newBuilder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    override suspend fun checkLatestRelease(currentVersion: String): Result<AppUpdateCheckResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val request = Request.Builder()
                    .url(latestReleaseApiUrl)
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "KaraNavi-Android")
                    .get()
                    .build()

                httpClient.newCall(request).execute().use { response ->
                    val bodyText = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        val hint = when (response.code) {
                            404 -> "尚未发布正式版本"
                            403 -> "GitHub API 访问频次受限，请稍后再试"
                            else -> "检查更新失败 (HTTP ${response.code})"
                        }
                        error(hint)
                    }
                    val dto = json.decodeFromString(GitHubLatestReleaseDto.serializer(), bodyText)
                    val tag = dto.tagName.trim()
                    if (tag.isEmpty()) error("未解析到远端版本号")
                    val apkAsset = dto.assets.firstOrNull {
                        it.name.endsWith(".apk", ignoreCase = true) && it.browserDownloadUrl.isNotBlank()
                    }
                    val release = AppReleaseInfo(
                        tagName = tag,
                        title = dto.name.trim().ifBlank { "KaraNavi $tag" },
                        releaseNotes = dto.body.trim(),
                        htmlUrl = dto.htmlUrl.trim().ifBlank { PROJECT_RELEASES_URL },
                        apkDownloadUrl = apkAsset?.browserDownloadUrl?.trim()
                    )
                    AppUpdateCheckResult(
                        currentVersion = currentVersion,
                        latestRelease = release,
                        hasUpdate = AppVersionComparator.isNewer(tag, currentVersion)
                    )
                }
            }
        }

    companion object {
        const val PROJECT_HOME_URL = "https://github.com/HammerKale/KaraNavi"
        const val PROJECT_RELEASES_URL = "https://github.com/HammerKale/KaraNavi/releases"
        const val GITHUB_LATEST_RELEASE_API = "https://api.github.com/repos/HammerKale/KaraNavi/releases/latest"
    }
}
