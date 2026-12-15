package com.karanavi.app.data.api

import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException
import java.io.InterruptedIOException

/**
 * 仅在预约发车时间片时短暂加锁，绝不在网络 I/O (`chain.proceed`) 期间持锁，
 * 从而保持上层协程并发与 HTTP Keep-Alive 吞吐；同时按登录态自适应限流并在触发 412/429 时自动退避重试一次。
 */
class RateLimitInterceptor(
    private val loggedInIntervalMs: Long = 165L,
    private val guestIntervalMs: Long = 260L
) : Interceptor {
    private val paceLock = Any()
    private var nextAllowedTimeMs = 0L
    private var adaptivePenaltyMs = 0L
    private var lastPenaltyAppliedMs = 0L

    private fun acquireSlotDelayMs(): Long {
        val baseInterval = if (ApiClient.cookieHeader.isNotBlank()) {
            loggedInIntervalMs
        } else {
            guestIntervalMs
        }
        synchronized(paceLock) {
            val now = System.currentTimeMillis()
            val interval = baseInterval + adaptivePenaltyMs
            val scheduledTime = maxOf(now, nextAllowedTimeMs)
            nextAllowedTimeMs = scheduledTime + interval
            return (scheduledTime - now).coerceAtLeast(0L)
        }
    }

    private fun onRateLimited() {
        synchronized(paceLock) {
            val now = System.currentTimeMillis()
            // 同一冷却窗口内多个并发 412 只叠加一次惩罚，避免一步打满至 360ms
            if (now - lastPenaltyAppliedMs >= 1_000L) {
                adaptivePenaltyMs = (adaptivePenaltyMs + 90L).coerceAtMost(360L)
                lastPenaltyAppliedMs = now
            }
            val cooldownTarget = now + 1_200L
            if (nextAllowedTimeMs < cooldownTarget) {
                nextAllowedTimeMs = cooldownTarget
            }
        }
    }

    private fun onRequestSuccess() {
        synchronized(paceLock) {
            if (adaptivePenaltyMs > 0L) {
                adaptivePenaltyMs = (adaptivePenaltyMs - 20L).coerceAtLeast(0L)
            }
        }
    }

    private fun sleepCancelable(chain: Interceptor.Chain, waitMs: Long) {
        if (waitMs <= 0L) return
        if (chain.call().isCanceled()) throw IOException("Canceled")
        try {
            Thread.sleep(waitMs)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw InterruptedIOException("RateLimit wait interrupted").apply { initCause(e) }
        }
        if (chain.call().isCanceled()) throw IOException("Canceled")
    }

    private fun buildEnrichedRequest(chain: Interceptor.Chain) = chain.request().newBuilder().apply {
        val originalRequest = chain.request()
        if (originalRequest.header("User-Agent").isNullOrBlank()) {
            header(
                "User-Agent",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
            )
        }
        if (originalRequest.header("Referer").isNullOrBlank() &&
            originalRequest.header("app-key").isNullOrBlank()
        ) {
            header("Referer", "https://www.bilibili.com/")
        }
        if (originalRequest.header("Cookie").isNullOrBlank()) {
            val cookie = ApiClient.cookieHeader.trim()
            val buvid3 = ApiClient.buvid3Header.trim()
            val effectiveCookie = when {
                cookie.isNotEmpty() && buvid3.isNotEmpty() && !cookie.contains("buvid3=", ignoreCase = true) ->
                    "$cookie; buvid3=$buvid3"
                cookie.isNotEmpty() -> cookie
                buvid3.isNotEmpty() -> "buvid3=$buvid3"
                else -> ""
            }
            if (effectiveCookie.isNotEmpty()) {
                header("Cookie", effectiveCookie)
            }
        }
    }.build()

    override fun intercept(chain: Interceptor.Chain): Response {
        sleepCancelable(chain, acquireSlotDelayMs())

        val request = buildEnrichedRequest(chain)
        val response = chain.proceed(request)

        if (response.code == 412 || response.code == 429) {
            response.close()
            onRateLimited()
            sleepCancelable(chain, acquireSlotDelayMs())
            val retryResponse = chain.proceed(buildEnrichedRequest(chain))
            if (retryResponse.code == 412 || retryResponse.code == 429) {
                onRateLimited()
            } else if (retryResponse.isSuccessful) {
                onRequestSuccess()
            }
            return retryResponse
        }

        if (response.isSuccessful) {
            onRequestSuccess()
        }
        return response
    }
}
