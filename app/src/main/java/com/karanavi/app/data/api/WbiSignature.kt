package com.karanavi.app.data.api

import java.net.URLEncoder
import java.security.MessageDigest

object WbiSignature {
    private val mixinKeyEncTab = intArrayOf(
        46, 47, 18, 2, 53, 8, 23, 32, 15, 50, 10, 31, 58, 3, 45, 35,
        27, 43, 5, 49, 33, 9, 42, 19, 29, 28, 14, 39, 12, 38, 41, 13,
        37, 48, 7, 16, 24, 55, 40, 61, 26, 17, 0, 1, 60, 51, 30, 4,
        22, 25, 54, 21, 56, 59, 6, 63, 57, 62, 11, 36, 20, 34, 44, 52
    )

    fun getMixinKey(rawKey: String): String {
        val sb = StringBuilder()
        for (i in 0 until 32) {
            val idx = mixinKeyEncTab[i]
            if (idx < rawKey.length) {
                sb.append(rawKey[idx])
            }
        }
        return sb.toString()
    }

    fun extractKeys(imgUrl: String, subUrl: String): Pair<String, String> {
        val imgKey = imgUrl.substringAfterLast("/").substringBefore(".")
        val subKey = subUrl.substringAfterLast("/").substringBefore(".")
        return Pair(imgKey, subKey)
    }

    fun signParams(params: MutableMap<String, String>, mixinKey: String): Map<String, String> {
        val currTime = System.currentTimeMillis() / 1000
        params["wts"] = currTime.toString()

        val sorted = params.toSortedMap()
        val queryList = mutableListOf<String>()

        for ((key, value) in sorted) {
            val cleanValue = value.filter { it !in "!'()*" }
            val encodedValue = URLEncoder.encode(cleanValue, "UTF-8").replace("+", "%20")
            queryList.add("$key=$encodedValue")
        }

        val queryString = queryList.joinToString("&")
        val md5String = md5(queryString + mixinKey)
        params["w_rid"] = md5String
        return params
    }

    private val HEX_CHARS = "0123456789abcdef".toCharArray()

    private fun md5(input: String): String {
        val md = MessageDigest.getInstance("MD5")
        val bytes = md.digest(input.toByteArray())
        val hex = CharArray(bytes.size * 2)
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            hex[i * 2] = HEX_CHARS[v ushr 4]
            hex[i * 2 + 1] = HEX_CHARS[v and 0x0F]
        }
        return String(hex)
    }
}
