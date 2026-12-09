package com.lbzz.music.source

import org.json.JSONObject

/**
 * 一份音源脚本。内置脚本走 assets，音源库导入的脚本走 filesDir 下的绝对路径。
 *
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
)

/** 一个脚本自报的能力：支持的平台与音质。 */
data class Caps(val sources: List<String>, val qualities: List<String>)

/**
 * 音源脚本运行时的统一契约。
 *
 * 现在只有一套实现：[QuickJsEngine]（嵌入式 QuickJS，一个脚本一个 JS 上下文，
 * 毫秒级起、不吃 WebView 的内存和线程）。WebView + iframe 的旧实现已下线：
 * 它冷启动要一两秒，快捷方式后台起播等不起，而且实测脚本兼容性和 QuickJS 一致。
 */
interface SourceEngine {
    val scripts: List<ScriptSpec>
    var onCaps: ((Map<String, Caps>) -> Unit)?
    var onLog: ((String) -> Unit)?
    /** 某份脚本没跑起来（语法不兼容、文件只下了一半）：id 到原因，给音源页提示用。 */
    var onScriptError: ((String, String) -> Unit)?
    /** 还有几份脚本没加载完（代码跑完且 init 回过 inited）。冷启动起播前要等它归零。 */
    val loadingCount: Int
    val isStarted: Boolean

    fun start()
    fun addScripts(specs: List<ScriptSpec>): Int
    fun removeScript(id: String)
    suspend fun awaitLoaded(timeoutMs: Long = 25_000L): Boolean
    /** 这家脚本是不是已经 init（回过 inited）。没有就别用它的 2 秒预算。 */
    fun isInited(scriptId: String): Boolean

    /**
     * 这家脚本最近一次解析为什么没成功（脚本自己报的错，或 "TIMEOUT"）。
     * 用来区分「这家没有这首歌」和「网络抖了」：后者不该把它在排序里踢到最后。
     */
    fun lastFailure(scriptId: String): String?

    suspend fun resolve(
        scriptId: String,
        platform: String,
        songId: String,
        info: JSONObject,
        quality: String = "320k",
        /** 这次解析最多等多久。调用方按“每家 2 秒”的剩余预算传进来，到点就换下一家。 */
        budgetMs: Long = 10_000L,
    ): String?

    fun release()
}
