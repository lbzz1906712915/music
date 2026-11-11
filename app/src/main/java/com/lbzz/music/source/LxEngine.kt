package com.lbzz.music.source

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.BufferedInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.GZIPInputStream

/**
 * LX 音源脚本运行时：一个不可见 WebView 里跑官方 lx 脚本，脚本的网络请求经
 * @JavascriptInterface 回到 Kotlin 用 HttpURLConnection 执行，避免在 JS 里做跨域请求。
 * 每个脚本独立注入一份 globalThis.lx，互不覆盖事件处理。
 */
class LxEngine(private val context: Context) {

    data class ScriptSpec(val id: String, val name: String, val version: String, val asset: String, val note: String)

    data class Caps(val sources: List<String>, val qualities: List<String>)

    var onCaps: ((Map<String, Caps>) -> Unit)? = null
    var onLog: ((String) -> Unit)? = null

    private val main = Handler(Looper.getMainLooper())
    private var webView: WebView? = null
    private val caps = linkedMapOf<String, Caps>()
    private val pending = mutableMapOf<Long, CompletableDeferred<JSONObject>>()
    private val loads = mutableMapOf<String, CompletableDeferred<Boolean>>()
    private var seq = 0L
    private var started = false

    val scripts = listOf(
        ScriptSpec("fish", "fish_music", "1.9.0", "fish.js", "酷我·网易·QQ·酷狗·咪咕"),
        ScriptSpec("changqing", "长青SVIP音源", "1.3.0", "changqing.js", "网易·QQ·酷狗·酷我·咪咕"),
        ScriptSpec("feichangdao", "非常道音源", "5", "feichangdao.js", "多平台聚合"),
    )

    @SuppressLint("SetJavaScriptEnabled")
    fun start() {
        if (started) return
        started = true
        main.post {
            val wv = WebView(context)
            webView = wv
            wv.settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                allowFileAccess = true
                allowContentAccess = true
                @Suppress("DEPRECATION")
                allowFileAccessFromFileURLs = true
                @Suppress("DEPRECATION")
                allowUniversalAccessFromFileURLs = true
                mediaPlaybackRequiresUserGesture = false
                userAgentString = "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36"
            }
            wv.setBackgroundColor(0x00000000)
            wv.addJavascriptInterface(Bridge(), "Native")
            wv.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String?) {
                    if (loads.isEmpty()) loadNext(0)
                }
            }
            wv.loadUrl("file:///android_asset/lx/harness.html")
        }
    }

    /** 必须跑在主线程：evaluateJavascript 只能在 WebView 所属线程调用。 */
    private fun loadNext(index: Int) {
        val spec = scripts.getOrNull(index) ?: return
        val wv = webView ?: return
        val waiter = CompletableDeferred<Boolean>()
        loads[spec.id] = waiter
        val js = "__lxLoad(${JSONObject.quote(spec.id)}, ${JSONObject.quote(spec.asset)})"
        wv.evaluateJavascript(js, null)
        waiter.invokeOnCompletion {
            val ok = runCatching { waiter.getCompleted() }.getOrDefault(false)
            Log.d("LxEngine", "script ${spec.id} loaded=$ok")
            main.post { loadNext(index + 1) }
        }
    }

    /** 等三个脚本都注入完成（不保证 inited 里的网络预检也都回来了）。 */
    suspend fun awaitLoaded(timeoutMs: Long = 25_000L): Boolean = withContext(Dispatchers.Main) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (loads.size >= scripts.size && loads.values.all { it.isCompleted }) {
                return@withContext true
            }
            delay(200)
        }
        false
    }

    suspend fun resolve(
        scriptId: String,
        platform: String,
        songId: String,
        info: JSONObject,
        quality: String = "320k",
    ): String? = withContext(Dispatchers.Main) {
        val wv = webView ?: return@withContext null
        val reqId = ++seq
        val deferred = CompletableDeferred<JSONObject>()
        pending[reqId] = deferred
        val js = "window.__lxResolve($reqId, ${JSONObject.quote(scriptId)}, " +
            "${JSONObject.quote(platform)}, ${JSONObject.quote(quality)}, ${JSONObject.quote(info.toString())})"
        wv.evaluateJavascript(js, null)
        val result = withTimeoutOrNull(30_000L) { deferred.await() }
        pending.remove(reqId)
        if (result?.optBoolean("ok") == true) result.optString("url").takeIf { it.startsWith("http") } else null
    }

    val isStarted: Boolean get() = webView != null

    fun release() {
        main.post {
            val wv = webView
            webView = null
            wv?.removeJavascriptInterface("Native")
            wv?.destroy()
        }
        pending.values.forEach { it.cancel() }
        pending.clear()
    }

    private fun publishCaps() {
        val snapshot = caps.toMap()
        main.post { onCaps?.invoke(snapshot) }
    }

    private inner class Bridge {

        @JavascriptInterface
        fun post(channel: String, payload: String) {
            if (channel == "harness" || channel == "loaded" || channel == "send" || channel == "resolve") {
                main.post { handlePost(channel, payload) }
            }
        }

        private fun handlePost(channel: String, payload: String) {
            try {
                when (channel) {
                    "harness" -> Log.d("LxEngine", "harness ready")
                    "loaded" -> {
                        val obj = JSONObject(payload)
                        val id = obj.optString("id")
                        loads[id]?.complete(obj.optBoolean("ok"))
                    }
                    "send" -> {
                        val obj = JSONObject(payload)
                        val id = obj.optString("id")
                        if (obj.optString("name") == "inited") {
                            val data = obj.optJSONObject("data") ?: JSONObject()
                            val sources = data.optJSONObject("sources") ?: JSONObject()
                            val platforms = sources.keys().asSequence().toList()
                            val qualities = linkedSetOf<String>()
                            platforms.forEach { p ->
                                sources.optJSONObject(p)?.optJSONArray("qualitys")?.let { arr ->
                                    for (i in 0 until arr.length()) qualities.add(arr.optString(i))
                                }
                            }
                            caps[id] = Caps(platforms, qualities.toList())
                            Log.d("LxEngine", "inited $id platforms=$platforms qualities=$qualities")
                            publishCaps()
                        }
                    }
                    "resolve" -> {
                        val obj = JSONObject(payload)
                        pending[obj.optLong("reqId")]?.complete(obj)
                    }
                }
            } catch (e: Exception) {
                Log.w("LxEngine", "bridge $channel: ${e.message}")
            }
        }

        @JavascriptInterface
        fun httpRequest(method: String, url: String, headersJson: String, body: String): String {
            val started = System.currentTimeMillis()
            return try {
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = method
                    connectTimeout = 15_000
                    readTimeout = 25_000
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
                    if (!key.isNullOrEmpty() && values.isNotEmpty()) headerObj.put(key, values.first())
                }
                conn.disconnect()
                Log.d("LxEngine", "$method ${conn.responseCode} ${System.currentTimeMillis() - started}ms ${url.take(80)}")
                JSONObject().apply {
                    put("statusCode", code)
                    put("headers", headerObj)
                    put("body", text)
                }.toString()
            } catch (e: Exception) {
                Log.w("LxEngine", "http fail ${e.javaClass.simpleName} ${e.message} $url")
                JSONObject().apply {
                    put("statusCode", 0)
                    put("headers", JSONObject())
                    put("body", "")
                    put("error", e.message ?: e.javaClass.simpleName)
                }.toString()
            }
        }
    }

    private fun resolveCharset(name: String): java.nio.charset.Charset =
        runCatching { java.nio.charset.Charset.forName(name) }.getOrDefault(Charsets.UTF_8)
}
