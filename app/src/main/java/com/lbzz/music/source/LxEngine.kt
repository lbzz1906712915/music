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
 *
 * 脚本来源两种：随包内置的 assets/lx 下脚本（asset 名），以及「音源库」导入到
 * filesDir/lx_sources/&lt;id&gt;.js 的整条路径（codePath）。后者导入后可直接加载，不用重启。
 */
class LxEngine(private val context: Context) {

    /**
     * @param asset assets/lx 下的文件名；导入脚本为 null
     * @param codePath 导入脚本在 filesDir 里的绝对路径；内置脚本为 null
     */
    data class ScriptSpec(
        val id: String,
        val name: String,
        val version: String,
        val asset: String?,
        val note: String,
        val codePath: String? = null,
    ) {
        /**
         * 交给 frame.html 的 payload。内置脚本传文件名走 android_asset；
         * 导入脚本传 "b:"，源码由 [LxEngine] 另外读出来推给 iframe 内联执行。
         * 源码不塞 URL：导入脚本动辄几百 KB，hash 太长会被截断。
         */
        val framePayload: String
            get() = if (codePath.isNullOrBlank()) "a:$asset" else "b:"
    }

    data class Caps(val sources: List<String>, val qualities: List<String>)

    var onCaps: ((Map<String, Caps>) -> Unit)? = null
    var onLog: ((String) -> Unit)? = null

    private val main = Handler(Looper.getMainLooper())
    private var webView: WebView? = null
    private val caps = linkedMapOf<String, Caps>()
    private val pending = mutableMapOf<Long, CompletableDeferred<JSONObject>>()
    private val loads = mutableMapOf<String, CompletableDeferred<Boolean>>()
    private val loaded = mutableSetOf<String>()
    private var seq = 0L
    private var started = false

    /**
     * 随包内置音源（已清空）。
     *
     * 2026-11-21 用户定：fish / 长青 / 非常刀 三个不再常驻，音源一律从音源库按需导入——
     * 它们都在监测站清单里（648d5f515a / remote-changqing / 2ddb3474ec），导入后由
     * [addScripts] 追加，行为与其它导入脚本完全一致。
     */
    val scripts = mutableListOf<ScriptSpec>()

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
                    if (loads.isEmpty()) loadNext()
                }
            }
            wv.loadUrl("file:///android_asset/lx/harness.html")
        }
    }

    /**
     * 追加/替换导入脚本：同 id 的旧 iframe 已加载过就不再重跑（脚本更新走重启生效）。
     * 返回真正排队加载的个数。
     */
    fun addScripts(specs: List<ScriptSpec>): Int {
        val fresh = specs.filter { spec -> scripts.none { it.id == spec.id } }
        if (fresh.isEmpty()) return 0
        scripts.addAll(fresh)
        if (webView != null) main.post { loadNext() }
        return fresh.size
    }

    /** 串行加载：一次只 evaluate 一个脚本，上一份加载回调后再下一个。 */
    private fun loadNext() {
        val spec = scripts.firstOrNull { it.id !in loaded && it.id !in loads } ?: return
        val wv = webView ?: return
        val waiter = CompletableDeferred<Boolean>()
        loads[spec.id] = waiter
        // 导入脚本的正文直接作为第三个参数传给 __lxLoad，由 iframe 内联执行；
        // 内置脚本走 android_asset，不需要正文
        val code = spec.codePath?.takeIf { it.isNotBlank() }?.let { path ->
            runCatching { java.io.File(path).readText() }.getOrNull()
        }
        val js = "__lxLoad(${JSONObject.quote(spec.id)}, ${JSONObject.quote(spec.framePayload)}" +
            (code?.let { ", ${JSONObject.quote(it)}" } ?: "") + ")"
        wv.evaluateJavascript(js, null)
        waiter.invokeOnCompletion {
            val ok = runCatching { waiter.getCompleted() }.getOrDefault(false)
            Log.d("LxEngine", "script ${spec.id} loaded=$ok")
            loaded += spec.id
            main.post { loadNext() }
        }
    }

    /** 等所有脚本都注入完成（不保证 inited 里的网络预检也都回来了）。 */
    suspend fun awaitLoaded(timeoutMs: Long = 25_000L): Boolean = withContext(Dispatchers.Main) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val pendingCount = scripts.count { it.id !in loaded }
            if (pendingCount == 0 && (loads.isEmpty() || loads.values.all { it.isCompleted })) {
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
