package com.karanavi.app.domain.model

data class AppReleaseInfo(
    val tagName: String,
    val title: String,
    val releaseNotes: String,
    val htmlUrl: String,
    val apkDownloadUrl: String? = null
)

data class AppUpdateCheckResult(
    val currentVersion: String,
    val latestRelease: AppReleaseInfo,
    val hasUpdate: Boolean
)

/**
 * 检查应用更新网关（领域层端口，由 data.api.AppUpdateChecker 实现）
 */
interface AppUpdateGateway {
    suspend fun checkLatestRelease(currentVersion: String): Result<AppUpdateCheckResult>
}

object AppVersionComparator {
    private val versionSegmentRegex = Regex("\\d+")

    fun parseNumericSegments(rawVersion: String): List<Int> {
        val cleaned = rawVersion.trim()
            .removePrefix("v")
            .removePrefix("V")
            .substringBefore('-')
            .substringBefore('+')
        if (cleaned.isBlank()) return emptyList()
        return versionSegmentRegex.findAll(cleaned)
            .mapNotNull { it.value.toIntOrNull() }
            .toList()
    }

    fun isNewer(remoteVersion: String, currentVersion: String): Boolean {
        val remote = parseNumericSegments(remoteVersion)
        val current = parseNumericSegments(currentVersion)
        if (remote.isEmpty() || current.isEmpty()) return false
        val maxLen = maxOf(remote.size, current.size)
        for (i in 0 until maxLen) {
            val r = remote.getOrElse(i) { 0 }
            val c = current.getOrElse(i) { 0 }
            if (r != c) return r > c
        }
        return false
    }
}
