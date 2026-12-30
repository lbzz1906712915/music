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
import kotlinx.coroutines.Dispatchers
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
import java.util.concurrent.atomic.AtomicLong

/**
 * 嵌入式 QuickJS 版的音源运行时：代替 WebView 跑洛雪 LX 脚本。
 *
 * 一个脚本一个 QuickJs 上下文（等价于 WebView 版每个脚本一个 iframe），脚本之间不撞全局变量；
 * 每个上下文再独占一条后台线程（QuickJs 非线程安全，不能跨线程调用）。
 *
 * 为什么必须一源一线程：脚本的网络请求是同步阻塞在 JS 线程上的，共用一条线程时
 * 第一家卡在请求里，后面所有音源都得排队——外层 2 秒预算一到，它们连一次都没跑就被判失败，
 * 表现就是「第一次音源加载失败后就停住不再换源」。分开以后烂源只拖累它自己。
 *
 * 网络仍走 [LxHttp]；脚本自己的定时器由各自的 [pumpLoop] 周期性调 `__lxTick()` 驱动。
 */
class QuickJsEngine(private val context: Context) : SourceEngine {

    private companion object {
        const val TAG = "QuickJsEngine"
        const val PUMP_IDLE_MS = 120L
        const val PUMP_BUSY_MS = 15L
        /** 脚本代码跑完后再宽限多久等它 send(inited)；过期就判它这轮用不了。 */
        const val INIT_GRACE_MS = 8_000L
        /** 一家音源解析的总预算，和 [com.lbzz.music.data.AppState] 里的 2 秒对齐。 */
        const val RESOLVE_BUDGET_MS = 2_000L
    }

    /** 一份脚本的全部运行态：JS 上下文 + 独占线程 + 定时器泵。 */
    private inner class Runtime(
        val spec: ScriptSpec,
        val js: QuickJs,
        val thread: java.util.concurrent.ExecutorService,
        val dispatcher: kotlinx.coroutines.CoroutineDispatcher,
    ) {
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        val pending = Collections.synchronizedMap(mutableMapOf<Long, CompletableDeferred<String?>>())
        @Volatile var timers = 0
        /** 本次解析的截止时刻（elapsedRealtime）；0 表示不在解析，脚本请求用默认超时。 */
        @Volatile var deadlineMs = 0L
        /** 脚本已经 send 过 inited：只有 inited 之后 handlers.request 才真的可用。 */
        @Volatile var inited = false

        fun shutdown() {
            scope.cancel()
            pending.values.forEach { it.complete(null) }
            pending.clear()
            // js.close 必须在自己的线程上跑；线程正卡在同步请求里时要等它出来，所以只排队不阻塞。
            runCatching { thread.execute { runCatching { js.close() } } }
            runCatching { thread.shutdown() }
        }
    }

    /** 只做编排（不碰 JS）的调度线程，JS 调用全部下发到各脚本自己的线程。 */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val main = Handler(Looper.getMainLooper())

    private val specs = mutableListOf<ScriptSpec>()
    override val scripts: List<ScriptSpec> get() = synchronized(specs) { specs.toList() }

    override var onCaps: ((Map<String, Caps>) -> Unit)? = null
    override var onLog: ((String) -> Unit)? = null
    override var onScriptError: ((String, String) -> Unit)? = null

    private val caps = Collections.synchronizedMap(linkedMapOf<String, Caps>())
    private val runtimes = Collections.synchronizedMap(mutableMapOf<String, Runtime>())
    private val ready = Collections.synchronizedSet(mutableSetOf<String>())
    /** 跑不起来或始终没 init 的脚本：别再算进“等脚本就位”，否则每次起播都要干等满 10 秒。 */
    private val broken = Collections.synchronizedSet(mutableSetOf<String>())
    private val seq = AtomicLong(0L)
    @Volatile private var started = false

    override val isStarted: Boolean get() = started

    /**
     * 还没就位（代码跑完且 init 回了 inited）的脚本数。冷启动起播前要等它归零；
     * 只按“代码跑完”判定会让起播早于 inited，拿到一片“脚本未就绪”的秒失败。
     */
    override val loadingCount: Int
        get() = scripts.count {
            it.id !in broken && (it.id !in ready || runtimes[it.id]?.inited != true)
        }

    /** 这家脚本能不能解析了：init 已经回过 inited。 */
    override fun isInited(scriptId: String): Boolean = runtimes[scriptId]?.inited == true

    /** 每家脚本最近一次解析失败的原因：脚本自己报的错，或外层等超时记的 "TIMEOUT"。 */
    private val lastFail = Collections.synchronizedMap(mutableMapOf<String, String>())

    override fun lastFailure(scriptId: String): String? = lastFail[scriptId]

    private val shim: String by lazy {
        runCatching {
            context.assets.open("lx/quickjs.js").bufferedReader().use { it.readText() }
        }.getOrDefault("")
    }

    override fun start() {
        if (started) return
        started = true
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
        synchronized(specs) { specs.removeAll { it.id == id } }
        runtimes.remove(id)?.shutdown()
        caps.remove(id)
        ready.remove(id)
        broken.remove(id)
        publishCaps()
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
        budgetMs: Long,
    ): String? {
        val rt = runtimes[scriptId] ?: return null
        // 没 inited 就别问了：shim 只会立刻回“脚本未就绪”，白占一家的 2 秒预算
        if (!rt.inited) {
            Log.i(TAG, "resolve $scriptId skipped: 脚本未就绪")
            return null
        }
        val reqId = seq.incrementAndGet()
        val deferred = CompletableDeferred<String?>()
        rt.pending[reqId] = deferred
        // 参数顺序必须和 shim 的 __lxResolve(reqId, platform, quality, infoJson) 严格一致：
        // 少一个、多一个都会整体错位——platform 收到脚本 id、infoJson 收到品质串，
        // 表现就是每份脚本都“秒失败”（不支持的音源 / 无法获取歌曲ID）。
        val js = "typeof __lxResolve === 'function' && __lxResolve($reqId, " +
            "${JSONObject.quote(platform)}, " +
            "${JSONObject.quote(quality)}, ${JSONObject.quote(info.toString())})"
        Log.i(TAG, "resolve $scriptId platform=$platform quality=$quality song=$songId")
        // 关键：eval 丢到脚本自己那条线程上跑，这里只等结果，不把调用方一起钉住。
        // 脚本的 HTTP 是同步阻塞的，以前用 withContext(rt.dispatcher) 把 eval 和等待放在一起，
        // 一家卡住就同时钉死了换源循环——超时到了也取消不掉，循环再也走不到下一家，
        // 表现就是“第一次音源失败后停住，再点一次播放才从下一家开始”（用户 2026-11-30 报的）。
        //
        // 预算也必须留在 eval 内部管：外层超时后我们就不再管这条请求了，
        // 但脚本线程还在里面跑，此时把 deadlineMs 清成 0 会让它后面的 HTTP 掉回默认 15 秒，
        // 于是放弃掉的烂源还能继续占着这条线程十几秒（实测日志里出现过 after 15000ms）。
        rt.scope.launch {
            val prevDeadline = rt.deadlineMs
            rt.deadlineMs = SystemClock.elapsedRealtime() + budgetMs
            try {
                runCatching { rt.js.evaluate<Any?>(js, "resolve.js") }
                    .onFailure { Log.w(TAG, "resolve eval $scriptId: ${it.message}") }
            } finally {
                rt.deadlineMs = prevDeadline
            }
        }
        return try {
            withTimeoutOrNull(budgetMs) { deferred.await() }
        } finally {
            rt.pending.remove(reqId)
            // 外层等不到回话：记成超时，调用方据此知道是网络/脚本卡住，不是这家没有这首歌
            if (!deferred.isCompleted) lastFail[scriptId] = "TIMEOUT"
        }
    }

    override fun release() {
        started = false
        scope.cancel()
        val all = runtimes.values.toList()
        runtimes.clear()
        all.forEach { it.shutdown() }
    }

    // ---------------- 内部 ----------------

    private fun load(spec: ScriptSpec) {
        val rt = runtimes[spec.id] ?: createRuntime(spec) ?: return
        rt.scope.launch {
            val code = runCatching {
                val path = spec.codePath
                if (!path.isNullOrBlank()) File(path).readText()
                else spec.asset?.let { asset ->
                    context.assets.open("lx/$asset").bufferedReader().use { it.readText() }
                }
            }.getOrNull()
            if (code.isNullOrBlank()) {
                Log.w(TAG, "script ${spec.id} has no code (${spec.codePath ?: spec.asset})")
                broken += spec.id
                ready += spec.id
                return@launch
            }
            val startedAt = System.currentTimeMillis()
            var step = "bind"
            try {
                rt.js.define("Native") {
                    function("post", FunctionBinding { args ->
                        handlePost(
                            rt,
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
                rt.js.evaluate<Any?>(shim, "lx-shim.js")
                step = "init"
                rt.js.evaluate<Any?>("__lxInit(${JSONObject.quote(spec.id)})", "lx-init.js")
                step = "code(${code.length}b)"
                // evaluate 会把脚本里的 Promise 微任务排空，init 里的 inited 就是在这步回来的
                rt.js.evaluate<Any?>(code, "${spec.id}.js")
                step = "tick"
                rt.timers = tick(rt)
                Log.i(TAG, "script ${spec.id} loaded in ${System.currentTimeMillis() - startedAt}ms timers=${rt.timers}")
            } catch (e: Throwable) {
                Log.w(TAG, "script ${spec.id} failed at $step: ${e.javaClass.simpleName} ${e.message}")
                broken += spec.id
                val reason = "脚本跑不起来（$step）：${e.message ?: e.javaClass.simpleName}"
                main.post { onScriptError?.invoke(spec.id, reason) }
            } finally {
                ready += spec.id
            }
            // 代码跑完却始终没 send(inited)（平台全不支持、初始化请求挂了）：宽限一下再判死，
            // 否则每次起播都要白等满 10 秒等一个永远不会来的 inited。
            delay(INIT_GRACE_MS)
            if (!rt.inited) {
                Log.w(TAG, "script ${spec.id} never inited in ${INIT_GRACE_MS}ms")
                broken += spec.id
            }
        }
    }

    /** 建上下文 + 起自己的定时器泵；失败也算“就位”，否则起播会一直等它。 */
    private fun createRuntime(spec: ScriptSpec): Runtime? {
        // QuickJs 非线程安全：上下文必须绑在它自己那条线程上，所以先起线程再建上下文。
        val thread = Executors.newSingleThreadExecutor { r ->
            Thread(r, "lx-js-${spec.id}").apply { priority = Thread.NORM_PRIORITY }
        }
        val dispatcher = thread.asCoroutineDispatcher()
        val js = runCatching { QuickJs.create(jobDispatcher = dispatcher) }.getOrElse {
            Log.w(TAG, "create context failed: ${it.message}")
            runCatching { thread.shutdown() }
            ready += spec.id
            return null
        }
        val rt = Runtime(spec, js, thread, dispatcher)
        runtimes[spec.id] = rt
        rt.scope.launch { pumpLoop(rt) }
        return rt
    }

    /** 定时器驱动：QuickJS 没有事件循环，setTimeout/setInterval 只能由外面反复戳。 */
    private suspend fun pumpLoop(rt: Runtime) {
        // 没有待解析请求、也没有挂起定时器时逐级退避，避免每个音源线程 8 次/秒空转。
        var idleLevel = 0
        while (true) {
            val busy = rt.pending.isNotEmpty()
            runCatching { tick(rt) }
            idleLevel = if (busy || rt.timers > 0) 0 else (idleLevel + 1).coerceAtMost(2)
            val wait = if (busy) PUMP_BUSY_MS else PUMP_IDLE_MS shl idleLevel
            delay(wait)
        }
    }

    private suspend fun tick(rt: Runtime): Int {
        val n = runCatching { rt.js.evaluate<Any?>("__lxTick()") }.getOrNull()
        rt.timers = (n as? Number)?.toInt() ?: 0
        return rt.timers
    }

    private fun handlePost(rt: Runtime, channel: String, payload: String) {
        val id = rt.spec.id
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
                    rt.inited = true
                    broken.remove(id)
                    caps[id] = Caps(platforms, qualities.toList())
                    Log.i(TAG, "inited $id platforms=$platforms qualities=$qualities")
                    publishCaps()
                }
                "resolve" -> {
                    val obj = JSONObject(payload)
                    val url = if (obj.optBoolean("ok")) {
                        obj.optString("url").takeIf { it.startsWith("http") }
                    } else {
                        Log.i(TAG, "resolve $id failed: ${obj.optString("error")}")
                        null
                    }
                    if (url != null) {
                        lastFail.remove(id)
                    } else {
                        lastFail[id] = obj.optString("error").ifBlank { "UNKNOWN" }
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
