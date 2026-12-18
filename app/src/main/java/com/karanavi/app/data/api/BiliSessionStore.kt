package com.karanavi.app.data.api

/**
 * 可注入的 B 站会话凭证存储，替代 ApiClient 上的全局可变静态字段，
 * 由 AppContainer 统一创建并按需注入到网络拦截器、仓储与鉴权流程中。
 */
class BiliSessionStore(
    initialCookie: String = "",
    initialBuvid3: String = ""
) {
    @Volatile
    private var _cookieHeader: String = initialCookie.trim()

    @Volatile
    private var _buvid3Header: String = initialBuvid3.trim()

    val cookieHeader: String
        get() = _cookieHeader

    val buvid3Header: String
        get() = _buvid3Header

    val isLoggedIn: Boolean
        get() = _cookieHeader.isNotBlank()

    fun updateCookie(cookie: String) {
        _cookieHeader = cookie.trim()
    }

    fun updateBuvid3(buvid3: String) {
        _buvid3Header = buvid3.trim()
    }

    fun effectiveCookieHeader(): String {
        val cookie = _cookieHeader
        val buvid3 = _buvid3Header
        return when {
            cookie.isNotEmpty() && buvid3.isNotEmpty() && !cookie.contains("buvid3=", ignoreCase = true) ->
                "$cookie; buvid3=$buvid3"
            cookie.isNotEmpty() -> cookie
            buvid3.isNotEmpty() -> "buvid3=$buvid3"
            else -> ""
        }
    }
}
