package com.lbzz.music.data

import android.util.Log
import org.json.JSONObject
import java.io.BufferedInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.Normalizer

/**
 * 站外权威榜直连源：Circle（韩国）、Billboard Japan、Apple Music 官方 RSS。
 *
 * 这些源只给「歌名 + 艺人」，没有网易云 songId。播放仍走站内现有 3 个 LX 音源：
 * 拿到歌名艺人后先在网易云搜一次，反查 songId，再交给音源解析地址。
 * 匹配口径见 [matchTrack]，命中不了就在界面上如实标成「无版权」。
 */
object ExternalChartApi {

    private const val UA = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/122.0 Safari/537.36"

    private const val TAG = "ExtChart"

    /** 站外榜单清单（接口层白名单，只有这三个 id 会被放行）。 */
    val chartIds = listOf("ext:circle", "ext:billboard_jp", "ext:apple_us")

    fun isExternal(id: String): Boolean = id.startsWith("ext:")

    /** 榜单条目：只有站外给的原始信息，songId 要靠 [SearchApi.searchChartMatch] 反查。 */
    data class Entry(
        val rank: Int,
        val title: String,
        val artist: String,
        val coverUrl: String = "",
    )

    // ---------------------------------------------------------------- Circle

    /** 韩国 Circle Chart（Digital 综合榜）。官网有隐藏 JSON 接口，参数要从页面里反推。 */
    fun circle(limit: Int = 50): List<Entry> {
        val page = request(
            "https://circlechart.kr/page_chart/onoff.circle?serviceGbn=ALL",
            referer = "",
        ) ?: return emptyList()
        fun varOf(name: String): String =
            Regex("var\\s+$name\\s*=\\s*\"([^\"]*)\"").find(page)?.groupValues?.getOrNull(1).orEmpty()
        val form = mapOf(
            "nationGbn" to varOf("nationGbn").ifBlank { "T" },
            "serviceGbn" to varOf("serviceGbn").ifBlank { "ALL" },
            "termGbn" to varOf("termGbn").ifBlank { "week" },
            "hitYear" to varOf("hitYear").ifBlank { "2026" },
            "targetTime" to varOf("targetTime").ifBlank { "45" },
            "yearTime" to varOf("yearTime").ifBlank { "3" },
            "curUrl" to varOf("curUrl").ifBlank { "circlechart.kr/page_chart/onoff.circle?serviceGbn=ALL" },
        )
        val body = request(
            "https://circlechart.kr/data/api/chart/onoff",
            post = form,
            referer = "https://circlechart.kr/page_chart/onoff.circle?serviceGbn=ALL",
            xmlHttpRequest = true,
        ) ?: return emptyList()
        val root = runCatching { JSONObject(body) }.getOrNull() ?: return emptyList()
        val list = root.optJSONObject("List") ?: return emptyList()
        val rows = (0 until list.length()).mapNotNull { list.optJSONObject(it.toString()) }
            .sortedBy { it.optString("SERVICE_RANKING").toIntOrNull() ?: Int.MAX_VALUE }
        return rows.take(limit).mapNotNull { o ->
            val title = o.optString("SONG_NAME").trim()
            if (title.isBlank()) return@mapNotNull null
            val img = o.optString("ALBUMIMG").trim()
            Entry(
                rank = o.optString("SERVICE_RANKING").toIntOrNull() ?: 0,
                title = title,
                artist = o.optString("ARTIST_NAME").trim(),
                coverUrl = if (img.isBlank()) "" else "https://circlechart.kr$img",
            )
        }
    }

    // ------------------------------------------------------- Billboard Japan

    /** Billboard Japan Hot 100：单个表格，标题 musuc_title、艺人 artist_name。 */
    fun billboardJapan(limit: Int = 50): List<Entry> {
        val html = request("https://www.billboard-japan.com/charts/detail?a=hot100", referer = "")
            ?: return emptyList()
        val titles = tagTexts(html, "musuc_title")
        val artists = tagTexts(html, "artist_name")
        return titles.zip(artists).take(limit).mapIndexed { index, (t, a) ->
            Entry(rank = index + 1, title = t, artist = a)
        }
    }

    // ---------------------------------------------------------- Apple Music

    /** Apple Music 官方 RSS（免 key），字段 name / artistName / artworkUrl100。 */
    fun apple(cc: String = "us", limit: Int = 50): List<Entry> {
        val body = request(
            "https://rss.marketingtools.apple.com/api/v2/$cc/music/most-played/50/songs.json",
            referer = "",
        ) ?: return emptyList()
        val root = runCatching { JSONObject(body) }.getOrNull() ?: return emptyList()
        val results = root.optJSONObject("feed")?.optJSONArray("results") ?: return emptyList()
        return (0 until results.length()).take(limit).mapNotNull { i ->
            val o = results.optJSONObject(i) ?: return@mapNotNull null
            val title = o.optString("name").trim()
            if (title.isBlank()) return@mapNotNull null
            Entry(
                rank = i + 1,
                title = title,
                artist = o.optString("artistName").trim(),
                coverUrl = o.optString("artworkUrl100").trim(),
            )
        }
    }

    /** 按榜单 id 取条目。 */
    fun fetch(chartId: String, limit: Int = 50): List<Entry> {
        val started = System.currentTimeMillis()
        val list = when (chartId) {
            "ext:circle" -> circle(limit)
            "ext:billboard_jp" -> billboardJapan(limit)
            "ext:apple_us" -> apple("us", limit)
            else -> emptyList()
        }
        Log.i(
            TAG,
            "fetch $chartId -> ${list.size} entries in ${System.currentTimeMillis() - started}ms",
        )
        return list
    }

    // ---------------------------------------------------------------- 工具

    private fun tagTexts(html: String, cls: String): List<String> {
        val out = ArrayList<String>()
        val re = Regex("<p\\s+class=\"$cls\"[^>]*>(.*?)</p>", RegexOption.DOT_MATCHES_ALL)
        for (m in re.findAll(html)) {
            val text = m.groupValues[1].replace(Regex("<[^>]+>"), " ")
                .replace(Regex("\\s+"), " ").trim()
            if (text.isNotBlank()) out.add(text)
        }
        return out
    }

    /** 站外歌名常带 (feat. …) 后缀，匹配时先剥掉，命中率高得多。 */
    fun stripFeat(title: String): String =
        title.replace(Regex("\\s*[(（\\[【].*?[)）\\]】]\\s*$"), "").trim()

    /**
     * 归一化：NFKD 分解后去掉组合记号。网易云返回的日文是「た + ゙」分解形式，
     * 不处理就跟官网原字（浊音合成）比不上。
     */
    fun norm(text: String): String {
        val decomposed = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFKD)
        return decomposed.filter { !Character.getType(it).equals(Character.NON_SPACING_MARK) && it.isLetterOrDigit() }
    }

    /**
     * 站外条目 → 网易云歌曲。评分口径：
     * 歌名完全一致 60、包含关系 30；站外艺人拆成多段后全部命中 40、命中一部分每段 20；
     * 总分 ≥ 55 才算命中，避免同名歌被错认。
     */
    fun matchTrack(title: String, artist: String, candidates: List<Track>): Track? {
        val clean = stripFeat(title)
        val targetTitle = norm(clean).ifBlank { norm(title) }
        val parts = artist.split(',', '/', '、', '&').map { norm(it) }.filter { it.isNotBlank() }
        var best: Track? = null
        var bestScore = 0
        for (c in candidates) {
            val ct = norm(c.title)
            val ca = norm(c.artist)
            var score = 0
            if (targetTitle.isNotBlank() && ct == targetTitle) score += 60
            else if (targetTitle.isNotBlank() && ct.isNotBlank() && (ct.contains(targetTitle) || targetTitle.contains(ct))) score += 30
            if (parts.isNotEmpty()) {
                val hit = parts.count { it.isNotEmpty() && ca.contains(it) }
                score += if (hit == parts.size) 40 else 20 * hit
            }
            if (score >= 55 && score > bestScore) {
                bestScore = score
                best = c
            }
        }
        return best
    }

    private fun request(
        url: String,
        post: Map<String, String>? = null,
        referer: String = "https://music.163.com/",
        xmlHttpRequest: Boolean = false,
    ): String? {
        // 官网偶发超时/连接重置，重试两次再放弃。
        repeat(2) { attempt ->
            val body = requestOnce(url, post, referer, xmlHttpRequest)
            if (body != null) return body
            if (attempt < 1) Thread.sleep(800L)
        }
        return null
    }

    private fun requestOnce(
        url: String,
        post: Map<String, String>?,
        referer: String,
        xmlHttpRequest: Boolean,
    ): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = if (post == null) "GET" else "POST"
                if (post != null) doOutput = true
                connectTimeout = 12_000
                readTimeout = 20_000
                setRequestProperty("User-Agent", UA)
                setRequestProperty("Accept-Language", "ko-KR,ko;q=0.9,ja;q=0.8,en-US;q=0.6")
                if (referer.isNotBlank()) setRequestProperty("Referer", referer)
                setRequestProperty("Accept", "*/*")
                if (xmlHttpRequest) setRequestProperty("X-Requested-With", "XMLHttpRequest")
                if (post != null) setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            }
            if (post != null) {
                val form = post.entries.joinToString("&") {
                    "${it.key}=${URLEncoder.encode(it.value, "UTF-8")}"
                }
                conn.outputStream.use { it.write(form.toByteArray()) }
            }
            val code = conn.responseCode
            if (code !in 200..299) return null
            val bytes = conn.inputStream.use { BufferedInputStream(it).readBytes() }
            String(bytes, Charsets.UTF_8)
        } catch (e: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }
}
