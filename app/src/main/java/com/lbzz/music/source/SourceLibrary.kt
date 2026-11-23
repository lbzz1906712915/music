package com.lbzz.music.source

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * 音源库：把 anhe-player 音源监测站的清单（assets/lx/catalog.json）落成 App 内的可浏览目录，
 * 用户点「导入」时才把 .js 拉到 filesDir/lx_sources/，导入后交给 [QuickJsEngine] 跑。
 *
 * 清单只描述「谁、什么版本、在哪些平台能拉到流」，脚本本体不内嵌——体积大且随时更新。
 * 刷新只覆盖检测结果（status / platforms / checkedAt），脚本地址沿用随包快照，
 * 因为线上 JSON 里没有下载路径，路径只在站点页面上才带。
 */
class SourceLibrary(private val context: Context) {

    data class Channel(val key: String, val name: String)

    data class Platform(
        val key: String,
        val name: String,
        val declared: Boolean,
        val ok: Boolean,
        val ms: Long,
        val error: String?,
    )

    data class Entry(
        val id: String,
        val title: String,
        val name: String,
        val version: String,
        val author: String?,
        val category: String,
        val description: String,
        val status: String,
        val checkedAt: String?,
        val okCount: Int,
        val testedCount: Int,
        val platforms: List<Platform>,
        val url: String,
    ) {
        val versionLabel: String
            get() = version.trim().let { if (it.isEmpty()) "" else if (it.startsWith("v")) it else "v$it" }
    }

    data class Catalog(
        val generatedAt: String,
        val sourceUrl: String,
        val channels: List<Channel>,
        val entries: List<Entry>,
    ) {
        /** 整份清单里各渠道通过数，给页面顶部做「本次监测」摘要。 */
        val channelStats: List<Pair<Channel, Int>>
            get() = channels.map { ch -> ch to entries.count { e -> e.platforms.any { it.key == ch.key && it.ok } } }
    }

    data class Installed(val id: String, val title: String, val version: String, val note: String)

    private val dir = File(context.filesDir, "lx_sources")
    private val catalogFile = File(dir, "catalog.json")
    private val manifestFile = File(dir, "installed.json")

    fun scriptFile(id: String) = File(dir, "$id.js")

    // ---- 清单 ----

    /** 内置快照打底；有联网刷新过就用落盘那份（字段结构一致，仍是整份 catalog）。 */
    fun catalog(): Catalog? {
        val assetText = runCatching {
            context.assets.open("lx/catalog.json").use { it.readBytes().toString(Charsets.UTF_8) }
        }.getOrNull() ?: return null
        val freshText = runCatching { catalogFile.takeIf { it.exists() }?.readText() }.getOrNull()
        val catalog = parseCatalog(freshText) ?: parseCatalog(assetText)
        Log.d("SourceLibrary", "catalog entries=${catalog?.entries?.size ?: -1} live=${freshText != null}")
        return catalog
    }

    private fun parseCatalog(text: String?): Catalog? {
        if (text.isNullOrBlank()) return null
        return runCatching { parseCatalog(JSONObject(text)) }.getOrNull()
    }

    /**
     * 拉一次线上监测结果并合并：只改 status / platforms / checkedAt / stats，
     * 保留脚本地址与作者说明。合并结果落盘，下次冷启动直接读。
     */
    fun refresh(catalog: Catalog): Catalog? {
        val status = httpGet(STATUS_URL)?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return null
        val arr = status.optJSONArray("sources") ?: return null
        val byId = HashMap<String, JSONObject>()
        for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { byId[it.optString("id")] = it }

        val generatedAt = status.optString("generatedAt").ifBlank { catalog.generatedAt }
        val sources = JSONArray()
        catalog.entries.forEach { entry ->
            val live = byId[entry.id]
            val platforms = JSONArray()
            val plats = live?.optJSONArray("platforms")
            if (plats != null) {
                for (i in 0 until plats.length()) plats.optJSONObject(i)?.let { p ->
                    platforms.put(JSONObject().apply {
                        put("key", p.optString("key"))
                        put("name", p.optString("name"))
                        put("declared", p.optBoolean("declared"))
                        put("ok", p.optBoolean("ok"))
                        put("ms", p.optLong("ms"))
                        put("error", p.optString("error").takeIf { it.isNotBlank() && it != "null" } ?: JSONObject.NULL)
                    })
                }
            } else {
                entry.platforms.forEach { p ->
                    platforms.put(JSONObject().apply {
                        put("key", p.key); put("name", p.name); put("declared", p.declared)
                        put("ok", p.ok); put("ms", p.ms); put("error", p.error ?: JSONObject.NULL)
                    })
                }
            }
            val liveStats = live?.optJSONObject("stats")
            sources.put(JSONObject().apply {
                put("id", entry.id)
                put("title", entry.title)
                put("name", entry.name)
                put("version", entry.version)
                put("author", entry.author ?: JSONObject.NULL)
                put("category", entry.category)
                put("description", entry.description)
                put("status", live?.optString("status").takeIf { !it.isNullOrBlank() } ?: entry.status)
                put("checkedAt", live?.optString("checkedAt").takeIf { !it.isNullOrBlank() } ?: entry.checkedAt)
                put("stats", JSONObject().apply {
                    put("ok", liveStats?.optInt("ok") ?: platforms.let { a ->
                        (0 until a.length()).count { a.optJSONObject(it)?.optBoolean("ok") == true }
                    })
                    put("tested", liveStats?.optInt("tested") ?: platforms.let { a ->
                        (0 until a.length()).count { a.optJSONObject(it)?.optBoolean("declared") == true }
                    })
                })
                put("url", entry.url)
            })
        }
        val channels = JSONArray()
        catalog.channels.forEach { ch -> channels.put(JSONObject().apply { put("key", ch.key); put("name", ch.name) }) }
        val merged = JSONObject().apply {
            put("generatedAt", generatedAt)
            put("source", STATUS_URL)
            put("channels", channels)
            put("sources", sources)
        }
        runCatching {
            dir.mkdirs()
            catalogFile.writeText(merged.toString())
        }
        return parseCatalog(merged.toString())
    }

    private fun parseCatalog(root: JSONObject): Catalog {
        val channels = root.optJSONArray("channels")?.let { arr ->
            (0 until arr.length()).mapNotNull { i ->
                arr.optJSONObject(i)?.let { o -> Channel(o.optString("key"), o.optString("name")) }
            }
        }.orEmpty()
        val entries = root.optJSONArray("sources")?.let { arr ->
            (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let(::parseEntry) }
        }.orEmpty()
        return Catalog(
            generatedAt = root.optString("generatedAt"),
            sourceUrl = root.optString("source", STATUS_URL),
            channels = channels.ifEmpty { DEFAULT_CHANNELS },
            entries = entries,
        )
    }

    private fun parseEntry(o: JSONObject): Entry {
        val stats = o.optJSONObject("stats")
        val platforms = o.optJSONArray("platforms")?.let { arr ->
            (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { p ->
                Platform(
                    key = p.optString("key"),
                    name = p.optString("name"),
                    declared = p.optBoolean("declared"),
                    ok = p.optBoolean("ok"),
                    ms = p.optLong("ms"),
                    error = p.optString("error").takeIf { it.isNotBlank() && it != "null" },
                )
            } }
        }.orEmpty()
        return Entry(
            id = o.optString("id"),
            title = o.optString("title"),
            name = o.optString("name"),
            version = o.optString("version"),
            author = o.optString("author").takeIf { it.isNotBlank() && it != "null" },
            category = o.optString("category"),
            description = o.optString("description"),
            status = o.optString("status"),
            checkedAt = o.optString("checkedAt").takeIf { it.isNotBlank() && it != "null" },
            okCount = stats?.optInt("ok") ?: platforms.count { it.ok },
            testedCount = stats?.optInt("tested") ?: platforms.count { it.declared },
            platforms = platforms,
            url = o.optString("url"),
        )
    }

    // ---- 已导入 ----

    fun installed(): List<Installed> {
        val text = runCatching { manifestFile.takeIf { it.exists() }?.readText() }.getOrNull() ?: return emptyList()
        val arr = runCatching { JSONArray(text) }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            arr.optJSONObject(i)?.let { o ->
                Installed(
                    id = o.optString("id"),
                    title = o.optString("title"),
                    version = o.optString("version"),
                    note = o.optString("note"),
                )
            }
        }.filter { scriptFile(it.id).exists() }
    }

    fun isInstalled(id: String) = scriptFile(id).exists()

    /** 下载脚本并登记到清单；失败抛异常，交给调用方提示。 */
    fun install(entry: Entry) {
        require(entry.url.isNotBlank()) { "没有下载地址" }
        dir.mkdirs()
        val code = httpGet(entry.url) ?: error("下载失败，检查网络后重试")
        // 站点的下载地址偶尔 404 回 HTML 页面；按体积和常见脚本标记挡掉，别把网页当脚本存下来
        val looksLikeHtml = code.trimStart().startsWith("<")
        if (looksLikeHtml || code.length < 200 || !code.contains("on(")) {
            error("返回的不是音源脚本（可能是站点已下架）")
        }
        scriptFile(entry.id).writeText(code)
        Log.d("SourceLibrary", "install ${entry.id} bytes=${code.length} url=${entry.url}")
        val list = installed().filter { it.id != entry.id } + Installed(
            id = entry.id,
            title = entry.title,
            version = entry.version,
            note = entry.description.take(40),
        )
        saveManifest(list)
    }

    fun uninstall(id: String) {
        runCatching { scriptFile(id).delete() }
        saveManifest(installed().filter { it.id != id })
    }

    /** 库里的脚本交给引擎时的清单：id 带 lib_ 前缀，和内置脚本隔开，避免撞名。 */
    fun engineScripts(): List<ScriptSpec> = installed().mapNotNull { item ->
        val file = scriptFile(item.id)
        if (!file.exists()) return@mapNotNull null
        ScriptSpec(
            id = "lib_${item.id}",
            name = item.title,
            version = item.version,
            asset = null,
            note = item.note.ifBlank { "音源库导入" },
            codePath = file.absolutePath,
        )
    }

    private fun saveManifest(list: List<Installed>) {
        val arr = JSONArray()
        list.forEach { item ->
            arr.put(JSONObject().apply {
                put("id", item.id)
                put("title", item.title)
                put("version", item.version)
                put("note", item.note)
            })
        }
        runCatching {
            dir.mkdirs()
            manifestFile.writeText(arr.toString())
        }
    }

    /**
     * 拉一个 URL，按 Content-Length 校验完整性。
     *
     * 监测站是慢速加速节点，经常发到一半就断（墨澜 731010 字节只给了 730800），
     * 存下来的就是半个脚本，引擎只会报一句“expecting ';'”。短了就整份重来，最多 3 次。
     */
    private fun httpGet(url: String, timeout: Int = 20_000): String? {
        repeat(3) { attempt ->
            val body = httpGetOnce(url, timeout)
            if (body != null) return body
            if (attempt < 2) Thread.sleep(400L * (attempt + 1))
            Log.w("SourceLibrary", "http retry=${attempt + 1} $url")
        }
        return null
    }

    private fun httpGetOnce(url: String, timeout: Int): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = timeout
                readTimeout = timeout * 2
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13) Mobile Safari/537.36")
                setRequestProperty("Accept", "*/*")
            }
            if (conn.responseCode !in 200..299) return null
            val expected = conn.contentLengthLong
            val bytes = conn.inputStream.use { it.readBytes() }
            if (expected > 0 && bytes.size.toLong() < expected) {
                Log.w("SourceLibrary", "short body ${bytes.size}/$expected $url")
                return null
            }
            bytes.toString(Charsets.UTF_8)
        } catch (e: Exception) {
            Log.w("SourceLibrary", "http ${e.javaClass.simpleName} ${e.message} $url")
            null
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    companion object {
        const val STATUS_URL = "https://anhe-player.loc.cc/sources-status.json"
        const val MONITOR_URL = "https://anhe-player.loc.cc/sources/"
        private val DEFAULT_CHANNELS = listOf(
            Channel("tx", "QQ音乐"),
            Channel("wy", "网易云"),
            Channel("kw", "酷我"),
            Channel("kg", "酷狗"),
            Channel("mg", "咪咕"),
        )
    }
}
