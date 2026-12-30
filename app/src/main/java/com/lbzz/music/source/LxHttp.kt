package com.lbzz.music.source

import android.util.Log
import org.json.JSONObject
import java.io.BufferedInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.GZIPInputStream

/**
 * 脚本发起的网络请求：两套引擎共用一份（WebView 版已下线，实现仍只此一处），
 * 免得 UA、超时、gzip、编码处理各写一遍走样。
 */
object LxHttp {

    fun request(
        tag: String,
        method: String,
        url: String,
        headersJson: String,
        body: String,
        timeoutMs: Int = 0,
    ): String {
        val started = System.currentTimeMillis()
        // 解析阶段要把“每家音源 2 秒”落到实处：脚本里的同步 HTTP 会卡住整条 JS 线程，
        // 光靠协程超时取消不动它，所以把剩余预算压到 socket 超时上。
        val budget = timeoutMs.coerceAtLeast(0)
        return try {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = if (budget in 1..15_000) budget else 15_000
                readTimeout = if (budget in 1..25_000) budget else 25_000
                instanceFollowRedirects = true
                useCaches = false
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13) Mobile Safari/537.36")
                setRequestProperty("Accept", "*/*")
                runCatching {
                    val headers = JSONObject(headersJson)
                    headers.keys().forEach { key ->
                        val value = headers.optString(key)
                        if (value.isNotEmpty()) runCatching { setRequestProperty(key, value) }
                    }
                }
                if (body.isNotEmpty() && method != "GET" && method != "HEAD") {
                    doOutput = true
                    outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val raw = stream?.let { BufferedInputStream(it).use { s -> s.readBytes() } } ?: ByteArray(0)
            val bytes = if (conn.contentEncoding?.contains("gzip", true) == true) {
                runCatching { GZIPInputStream(raw.inputStream()).use { it.readBytes() } }.getOrDefault(raw)
            } else raw
            val charset = conn.contentType?.substringAfter("charset=", "")?.trim()?.takeIf { it.isNotEmpty() }
                ?: "utf-8"
            val text = runCatching { String(bytes, resolveCharset(charset)) }.getOrDefault(String(bytes, Charsets.UTF_8))
            val headerObj = JSONObject()
            conn.headerFields.forEach { (key, values) ->
                if (!key.isNullOrEmpty() && values.isNotEmpty()) {
                    val first = values.first()
                    headerObj.put(key, first)
                    // 脚本按小写取头（res.headers["content-type"]），Android 回来的键大小写不定
                    headerObj.put(key.lowercase(), first)
                }
            }
            conn.disconnect()
            Log.d(tag, "$method $code ${System.currentTimeMillis() - started}ms ${url.take(80)}")
            JSONObject().apply {
                put("statusCode", code)
                put("headers", headerObj)
                put("body", text)
            }.toString()
        } catch (e: Exception) {
            Log.w(tag, "http fail ${e.javaClass.simpleName} ${e.message} $url")
            JSONObject().apply {
                put("statusCode", 0)
                put("headers", JSONObject())
                put("body", "")
                put("error", e.message ?: e.javaClass.simpleName)
            }.toString()
        }
    }

    private fun resolveCharset(name: String): java.nio.charset.Charset =
        runCatching { java.nio.charset.Charset.forName(name) }.getOrDefault(Charsets.UTF_8)
}
