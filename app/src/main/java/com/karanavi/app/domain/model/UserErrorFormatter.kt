package com.karanavi.app.domain.model

import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/**
 * 将底层网络/HTTP/SOAP 异常收敛为面向用户的可读中文提示，避免原始 HTML/XML 栈信息直接泄漏至 UI。
 */
object UserErrorFormatter {

    fun format(error: Throwable?, fallback: String = "操作失败，请稍后重试"): String =
        formatThrowable(error, fallback)

    fun formatMessage(raw: String?, fallback: String = "操作失败，请稍后重试"): String =
        sanitizeMessage(raw, fallback)

    fun formatThrowable(error: Throwable?, fallback: String = "操作失败，请稍后重试"): String {
        if (error == null) return fallback
        return when (error) {
            is SocketTimeoutException -> "请求超时，请检查网络连接后重试"
            is UnknownHostException -> "无法解析服务器地址，请检查网络或接口域名"
            is ConnectException -> "无法连接到目标设备或服务，请确认网络畅通"
            is SSLException -> "安全连接（SSL/TLS）校验失败，请检查系统时间或网络环境"
            else -> sanitizeMessage(error.message, fallback)
        }
    }

    fun formatHttpError(statusCode: Int, rawBody: String?, contextLabel: String = "请求"): String {
        val hint = when (statusCode) {
            401 -> "认证失败（401），请检查密钥或重新登录"
            403 -> "访问被拒绝（403），可能缺少权限或触发风控"
            404 -> "目标接口不存在（404），请检查地址配置"
            412 -> "触发平台风控限制（412），建议登录账号或稍后重试"
            429 -> "请求过于频繁（429），请稍后重试"
            in 500..599 -> "远端服务暂不可用（HTTP $statusCode），请稍后重试"
            else -> "${contextLabel}失败（HTTP $statusCode）"
        }
        val snippet = extractReadableSnippet(rawBody)
        return if (snippet.isNotBlank() && statusCode !in setOf(401, 412, 429) && statusCode !in 500..599) {
            "$hint：$snippet"
        } else {
            hint
        }
    }

    fun formatDlnaError(error: Throwable?, deviceName: String): String {
        if (error == null) return "投屏到「$deviceName」失败，请检查电视与手机是否在同一 Wi-Fi"
        return when (error) {
            is SocketTimeoutException -> "连接「$deviceName」超时，请确认电视处于开机且同一 Wi-Fi 下"
            is ConnectException, is UnknownHostException -> "无法连接「$deviceName」，设备可能已离线或 IP 已变更"
            else -> {
                val msg = error.message.orEmpty()
                when {
                    msg.contains("HTTP 500", ignoreCase = true) || msg.contains("UPnPError", ignoreCase = true) ->
                        "「$deviceName」拒绝播放该地址，可尝试切换画质或改用 B 站客户端打开"
                    msg.contains("HTTP 404", ignoreCase = true) ->
                        "「$deviceName」控制地址已失效，请重新扫描设备"
                    else -> sanitizeMessage(msg, "投屏到「$deviceName」失败，请检查网络连接")
                }
            }
        }
    }

    fun sanitizeMessage(raw: String?, fallback: String): String {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return fallback
        if (MARKUP_PREFIXES.any { trimmed.startsWith(it, ignoreCase = true) }) {
            return fallback
        }
        val singleLine = trimmed.replace(Regex("""\s+"""), " ")
        return if (singleLine.length > 120) singleLine.take(120) + "…" else singleLine
    }

    private val MARKUP_PREFIXES = listOf("<!DOCTYPE", "<html", "<?xml", "<s:Envelope")

    private fun extractReadableSnippet(rawBody: String?): String {
        val trimmed = rawBody?.trim().orEmpty()
        if (trimmed.isEmpty()) return ""
        if (trimmed.startsWith("<!DOCTYPE", ignoreCase = true) ||
            trimmed.startsWith("<html", ignoreCase = true) ||
            trimmed.startsWith("<")
        ) {
            return ""
        }
        // 提取 OpenAI 风格 {"error":{"message":"..."}} 中的核心错误描述
        val msgMatch = Regex(""""message"\s*:\s*"([^"]{1,120})"""").find(trimmed)
        if (msgMatch != null) {
            return msgMatch.groupValues[1].trim()
        }
        val singleLine = trimmed.replace(Regex("""\s+"""), " ")
        return if (singleLine.length > 80) singleLine.take(80) + "…" else singleLine
    }
}
