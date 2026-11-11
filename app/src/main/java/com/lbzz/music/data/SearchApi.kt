package com.lbzz.music.data

import org.json.JSONObject
import java.io.BufferedInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * 自建搜索与歌词接口。LX 音源脚本只声明 musicUrl，不提供搜索/歌词，
 * 所以搜索走网易云公开检索接口，歌词走官方 lyric 接口，播放地址再交给脚本解析。
 */
object SearchApi {

    private const val UA = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/122.0 Safari/537.36"

    fun search(keyword: String, limit: Int = 30): List<Track> {
        val q = URLEncoder.encode(keyword, "UTF-8")
        val url = "https://music.163.com/api/search/get/web?s=$q&type=1&limit=$limit&offset=0"
        val body = get(url) ?: return emptyList()
        val root = runCatching { JSONObject(body) }.getOrNull() ?: return emptyList()
        val songs = root.optJSONObject("result")?.optJSONArray("songs") ?: return emptyList()
        val list = ArrayList<Track>(songs.length())
        for (i in 0 until songs.length()) {
            val s = songs.optJSONObject(i) ?: continue
            val id = s.optLong("id")
            if (id <= 0L) continue
            val artists = s.optJSONArray("artists")
            val artist = buildString {
                if (artists != null) {
                    for (k in 0 until artists.length()) {
                        if (k > 0) append("/")
                        append(artists.optJSONObject(k)?.optString("name").orEmpty())
                    }
                }
            }.ifBlank { "未知歌手" }
            val album = s.optJSONObject("album")?.optString("name").orEmpty().ifBlank { "未知专辑" }
            val (start, end) = Art.gradient(id.toString())
            list.add(
                Track(
                    id = "wy:$id",
                    title = s.optString("name").ifBlank { "未知歌曲" },
                    artist = artist,
                    album = album,
                    durationMs = s.optLong("duration"),
                    coverStart = start,
                    coverEnd = end,
                    sourceName = "网易云",
                    songId = id.toString(),
                    platform = "wy",
                )
            )
        }
        return list
    }

    fun lyric(songId: String): List<LyricLine> {
        val url = "https://music.163.com/api/song/lyric?id=$songId&lv=-1&kv=-1&tv=-1"
        val body = get(url) ?: return emptyList()
        val lrc = runCatching { JSONObject(body).optJSONObject("lrc")?.optString("lyric") }.getOrNull()
            ?: return emptyList()
        return parseLrc(lrc)
    }

    private val timeTag = Regex("\\[(\\d{1,2}):(\\d{2})(?:[.:](\\d{1,3}))?]")
    private val metaLine = Regex("^(作词|作曲|编曲|制作人|混音|母带|录音|吉他|贝斯|鼓|键盘|和声|监制|出品|发行|词|曲|OP|SP)\\s*[:：]")

    fun parseLrc(raw: String): List<LyricLine> {
        val out = ArrayList<LyricLine>()
        raw.lineSequence().forEach { line ->
            val matches = timeTag.findAll(line).toList()
            if (matches.isEmpty()) return@forEach
            val text = line.replace(timeTag, "").trim()
            if (text.isEmpty()) return@forEach
            if (metaLine.containsMatchIn(text)) return@forEach
            matches.forEach { m ->
                val min = m.groupValues[1].toLongOrNull() ?: 0L
                val sec = m.groupValues[2].toLongOrNull() ?: 0L
                val fracRaw = m.groupValues[3]
                val frac = when (fracRaw.length) {
                    1 -> fracRaw.toLongOrNull()?.times(100) ?: 0L
                    2 -> fracRaw.toLongOrNull()?.times(10) ?: 0L
                    3 -> fracRaw.toLongOrNull() ?: 0L
                    else -> 0L
                }
                out.add(LyricLine(min * 60_000 + sec * 1_000 + frac, text))
            }
        }
        return out.sortedBy { it.timeMs }
    }

    /** 只读一小段，确认拿到的地址真能出声，而不是脚本刚返回就 404。 */
    fun probe(url: String): Boolean {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8_000
                readTimeout = 10_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", UA)
                setRequestProperty("Range", "bytes=0-2048")
            }
            val code = conn.responseCode
            val type = conn.contentType.orEmpty()
            (code in 200..299) && (type.contains("audio", true) || type.contains("mpeg", true) || type.contains("octet", true))
        } catch (e: Exception) {
            false
        } finally {
            conn?.disconnect()
        }
    }

    private fun get(url: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 12_000
                readTimeout = 18_000
                setRequestProperty("User-Agent", UA)
                setRequestProperty("Referer", "https://music.163.com/")
                setRequestProperty("Accept", "*/*")
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val bytes = stream?.let { BufferedInputStream(it).use { s -> s.readBytes() } } ?: return null
            if (code !in 200..299) return null
            String(bytes, Charsets.UTF_8)
        } catch (e: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }
}
