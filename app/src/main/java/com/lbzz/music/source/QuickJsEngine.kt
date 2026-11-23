package com.lbzz.music.source

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.dokar.quickjs.QuickJs
import com.dokar.quickjs.binding.FunctionBinding
import com.dokar.quickjs.binding.define
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.File
import java.util.Collections
import java.util.concurrent.Executors

/**
 * 嵌入式 QuickJS 版的音源运行时：代替 WebView 跑洛雪 LX 脚本。
 *
 * 一个脚本一个 QuickJs 上下文（等价于 WebView 版每个脚本一个 iframe），脚本之间不撞全局变量；
 * 所有 JS 调用都在同一条后台线程上（QuickJs 非线程安全）。
 * 网络仍走 [LxHttp]；脚本自己的定时器由 [pumpLoop] 周期性调 `__lxTick()` 驱动。
 *
 * 用 quickjs-kt 而不是 app.cash.quickjs 的原因：LX 脚本全是 Promise 链（init 里
 * `lx.request(...).then(...)`、解析里 async/await），quickjs-kt 的 evaluate 会把微任务排空，
 * 而 app.cash 那版不跑作业队列，脚本的 inited 永远回不来。
 */
class QuickJsEngine(private val context: Context) : SourceEngine {

    private companion object {
        const val TAG = "QuickJsEngine"
        const val PUMP_IDLE_MS = 120L
        const val PUMP_BUSY_MS = 15L
        /** 一家音源解析的总预算，和 [com.lbzz.music.data.AppState] 里的 2 秒对齐。 */
        const val RESOLVE_BUDGET_MS = 2_000L
    }

    private inner class Runtime(val spec: ScriptSpec, val js: QuickJs) {
        val pending = Collections.synchronizedMap(mutableMapOf<Long, CompletableDeferred<String?>>())
        @Volatile var timers = 0
        /** 本次解析的截止时刻（elapsedRealtime）；0 表示不在解析，脚本请求用默认超时。 */
        @Volatile var deadlineMs = 0L
    }

    private val thread = Executors.newSingleThreadExecutor { r ->
        Thread(r, "lx-quickjs").apply { priority = Thread.NORM_PRIORITY }
    }
    private val dispatcher = thread.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val main = Handler(Looper.getMainLooper())

    private val specs = mutableListOf<ScriptSpec>()
    override val scripts: List<ScriptSpec> get() = synchronized(specs) { specs.toList() }

    override var onCaps: ((Map<String, Caps>) -> Unit)? = null
    override var onLog: ((String) -> Unit)? = null
    override var onScriptError: ((String, String) -> Unit)? = null

    private val caps = Collections.synchronizedMap(linkedMapOf<String, Caps>())
    private val runtimes = Collections.synchronizedMap(mutableMapOf<String, Runtime>())
    private val ready = Collections.synchronizedSet(mutableSetOf<String>())
    private var seq = 0L
    @Volatile private var started = false

    override val isStarted: Boolean get() = started
    override val loadingCount: Int get() = scripts.count { it.id !in ready }

    private val shim: String by lazy {
        runCatching {
            context.assets.open("lx/quickjs.js").bufferedReader().use { it.readText() }
        }.getOrDefault("")
    }

    override fun start() {
        if (started) return
        started = true
        scope.launch { pumpLoop() }
    }

    override fun addScripts(specs: List<ScriptSpec>): Int {
        val fresh = synchronized(this.specs) {
            val add = specs.filter { spec -> this.specs.none { it.id == spec.id } }
            this.specs.addAll(add)
            add
        }
        fresh.forEach { load(it) }
        return fresh.size
    }

    override fun removeScript(id: String) {
        scope.launch {
            runtimes.remove(id)?.let { runCatching { it.js.close() } }
            caps.remove(id)
            ready.remove(id)
            synchronized(specs) { specs.removeAll { it.id == id } }
            publishCaps()
        }
    }

    override suspend fun awaitLoaded(timeoutMs: Long): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (loadingCount == 0) return true
            delay(100)
        }
        return false
    }

    override suspend fun resolve(
        scriptId: String,
        platform: String,
        songId: String,
        info: JSONObject,
        quality: String,
    ): String? = withContext(dispatcher) {
        val rt = runtimes[scriptId] ?: return@withContext null
        val reqId = ++seq
        val deferred = CompletableDeferred<String?>()
        rt.pending[reqId] = deferred
        try {
            // 参数顺序必须和 shim 的 __lxResolve(reqId, platform, quality, infoJson) 严格一致：
            // 少一个、多一个都会整体错位——platform 收到脚本 id、infoJson 收到品质串，
            // 表现就是每份脚本都“秒失败”（不支持的音源 / 无法获取歌曲ID）。
            val js = "typeof __lxResolve === 'function' && __lxResolve($reqId, " +
                "${JSONObject.quote(platform)}, " +
                "${JSONObject.quote(quality)}, ${JSONObject.quote(info.toString())})"
            Log.i(TAG, "resolve $scriptId platform=$platform quality=$quality song=$songId")
            rt.deadlineMs = SystemClock.elapsedRealtime() + RESOLVE_BUDGET_MS
            runCatching { rt.js.evaluate<Any?>(js, "resolve.js") }
                .onFailure { Log.w(TAG, "resolve eval ${scriptId}: ${it.message}") }
            withTimeoutOrNull(30_000L) {
                while (!deferred.isCompleted) {
                    tick(rt)
                    delay(10)
                }
                deferred.await()
            }
        } finally {
            rt.deadlineMs = 0L
            rt.pending.remove(reqId)
        }
    }

    override fun release() {
        started = false
        scope.cancel()
        runCatching {
            thread.execute {
                runtimes.values.forEach { runCatching { it.js.close() } }
                runtimes.clear()
            }
        }
        runCatching { thread.shutdown() }
    }

    // ---------------- 内部 ----------------

    private fun load(spec: ScriptSpec) {
        scope.launch {
            val code = runCatching {
                val path = spec.codePath
                if (!path.isNullOrBlank()) File(path).readText()
                else spec.asset?.let { asset ->
                    context.assets.open("lx/$asset").bufferedReader().use { it.readText() }
                }
            }.getOrNull()
            if (code.isNullOrBlank()) {
                Log.w(TAG, "script ${spec.id} has no code (${spec.codePath ?: spec.asset})")
                ready += spec.id
                return@launch
            }
            val js = runCatching { QuickJs.create(jobDispatcher = dispatcher) }.getOrElse {
                Log.w(TAG, "create context failed: ${it.message}")
                ready += spec.id
                return@launch
            }
            val rt = Runtime(spec, js)
            runtimes[spec.id] = rt
            val startedAt = System.currentTimeMillis()
            var step = "bind"
            try {
                js.define("Native") {
                    function("post", FunctionBinding { args ->
                        handlePost(
                            spec.id,
                            args.getOrNull(0) as? String ?: "",
                            args.getOrNull(1) as? String ?: "",
                        )
                        null
                    })
                    function("httpRequest", FunctionBinding { args ->
                        // 解析阶段按剩余预算压超时，避免一条烂源把整条 JS 线程钉住 25 秒
                        val left = rt.deadlineMs.let { d ->
                            if (d <= 0L) 0 else (d - SystemClock.elapsedRealtime()).toInt().coerceAtLeast(800)
                        }
                        LxHttp.request(
                            TAG,
                            args.getOrNull(0) as? String ?: "GET",
                            args.getOrNull(1) as? String ?: "",
                            args.getOrNull(2) as? String ?: "{}",
                            args.getOrNull(3) as? String ?: "",
                            left,
                        )
                    })
                }
                step = "shim(${shim.length}b)"
                js.evaluate<Any?>(shim, "lx-shim.js")
                step = "init"
                js.evaluate<Any?>("__lxInit(${JSONObject.quote(spec.id)})", "lx-init.js")
                step = "code(${code.length}b)"
                // evaluate 会把脚本里的 Promise 微任务排空，init 里的 inited 就是在这步回来的
                js.evaluate<Any?>(code, "${spec.id}.js")
                step = "tick"
                rt.timers = tick(rt)
                Log.i(TAG, "script ${spec.id} loaded in ${System.currentTimeMillis() - startedAt}ms timers=${rt.timers}")
            } catch (e: Throwable) {
                Log.w(TAG, "script ${spec.id} failed at $step: ${e.javaClass.simpleName} ${e.message}")
                val reason = "脚本跑不起来（$step）：${e.message ?: e.javaClass.simpleName}"
                main.post { onScriptError?.invoke(spec.id, reason) }
            } finally {
                ready += spec.id
            }
        }
    }

    /** 定时器驱动：QuickJS 没有事件循环，setTimeout/setInterval 只能由外面反复戳。 */
    private suspend fun pumpLoop() {
        while (true) {
            val busy = runtimes.values.any { it.pending.isNotEmpty() }
            runtimes.values.toList().forEach { rt -> runCatching { tick(rt) } }
            delay(if (busy) PUMP_BUSY_MS else PUMP_IDLE_MS)
        }
    }

    private suspend fun tick(rt: Runtime): Int {
        val n = runCatching { rt.js.evaluate<Any?>("__lxTick()") }.getOrNull()
        rt.timers = (n as? Number)?.toInt() ?: 0
        return rt.timers
    }

    private fun handlePost(id: String, channel: String, payload: String) {
        try {
            when (channel) {
                "send" -> {
                    val obj = JSONObject(payload)
                    if (obj.optString("name") != "inited") return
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
                    Log.i(TAG, "inited $id platforms=$platforms qualities=$qualities")
                    publishCaps()
                }
                "resolve" -> {
                    val obj = JSONObject(payload)
                    val rt = runtimes[id] ?: return
                    val url = if (obj.optBoolean("ok")) {
                        obj.optString("url").takeIf { it.startsWith("http") }
                    } else {
                        Log.i(TAG, "resolve $id failed: ${obj.optString("error")}")
                        null
                    }
                    rt.pending[obj.optLong("reqId")]?.complete(url)
                }
                "log" -> {
                    val obj = JSONObject(payload)
                    val text = obj.optString("text")
                    Log.d(TAG, "[$id] $text")
                    onLog?.invoke(text)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "bridge $channel: ${e.message}")
        }
    }

    private fun publishCaps() {
        val snapshot = caps.toMap()
        main.post { onCaps?.invoke(snapshot) }
    }
}
