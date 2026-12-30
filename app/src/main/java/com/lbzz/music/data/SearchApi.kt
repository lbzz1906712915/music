package com.lbzz.music.data

import android.util.Log
import org.json.JSONArray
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
        // cloudsearch 比老的 search/get/web 稳（后者连打会 405），并且自带热度 pop 和封面地址；
        // 万一它回的不是歌单结构，再退到老接口。
        val urls = listOf(
            "https://music.163.com/api/cloudsearch/pc?s=$q&type=1&limit=$limit&offset=0",
            "https://music.163.com/api/search/get/web?s=$q&type=1&limit=$limit&offset=0",
        )
        for (url in urls) {
            val body = get(url) ?: continue
            val songs = runCatching {
                JSONObject(body).optJSONObject("result")?.optJSONArray("songs")
            }.getOrNull() ?: continue
            val list = ArrayList<Track>(songs.length())
            for (i in 0 until songs.length()) {
                val s = songs.optJSONObject(i) ?: continue
                toTrack(s)?.let { list.add(it) }
            }
            if (list.isNotEmpty()) return list
        }
        return emptyList()
    }

    /**
     * 站外榜条目反查：按「歌名 + 艺人」搜网易云，挑最贴的那首。
     * 用 cloudsearch 而不是 search/get/web：web 端点连打会回 405 限流，
     * cloudsearch 实测连续 25 次请求全部正常返回。
     */
    fun searchExternal(title: String, artist: String): Track? {
        val clean = ExternalChartApi.stripFeat(title).ifBlank { title }
        val keyword = listOf(clean, artist).filter { it.isNotBlank() }.joinToString(" ")
        if (keyword.isBlank()) return null
        val q = URLEncoder.encode(keyword, "UTF-8")
        val body = getForMatch("https://music.163.com/api/cloudsearch/pc?s=$q&type=1&limit=10&offset=0")
            ?: return null
        val root = runCatching { JSONObject(body) }.getOrNull() ?: return null
        val songs = root.optJSONObject("result")?.optJSONArray("songs") ?: return null
        val list = ArrayList<Track>(songs.length())
        for (i in 0 until songs.length()) {
            val s = songs.optJSONObject(i) ?: continue
            toTrack(s)?.let { list.add(it) }
        }
        return ExternalChartApi.matchTrack(title, artist, list)
    }

    /**
     * 搜索接口的封面和发行时间都不全（老歌常常是 0），用 song/detail 批量补一次。
     * 50 首共用一次请求，和原来补封面是同一个调用，不额外多打。
     */
    fun details(ids: List<String>): Map<String, SongExtra> {
        val clean = ids.filter { it.isNotBlank() }.distinct()
        if (clean.isEmpty()) return emptyMap()
        val out = HashMap<String, SongExtra>()
        clean.chunked(50).forEach { chunk ->
            val arr = chunk.joinToString(",", "[", "]")
            val url = "https://music.163.com/api/song/detail?ids=" + URLEncoder.encode(arr, "UTF-8")
            val body = get(url) ?: return@forEach
            val songs = runCatching { JSONObject(body).optJSONArray("songs") }.getOrNull() ?: return@forEach
            for (i in 0 until songs.length()) {
                val s = songs.optJSONObject(i) ?: continue
                val id = s.optLong("id").toString()
                val pic = s.optJSONObject("album")?.optString("picUrl").orEmpty()
                val published = s.optLong("publishTime", 0L)
                    .takeIf { it > 0L }
                    ?: s.optJSONObject("album")?.optLong("publishTime", 0L).orZero()
                val cover = if (pic.isBlank()) "" else coverUrl(pic, 240)
                if (cover.isNotBlank() || published > 0L) {
                    out[id] = SongExtra(coverUrl = cover, publishTime = published)
                }
            }
        }
        return out
    }

    private fun Long?.orZero(): Long = this ?: 0L

    /** 只要评论总数：limit=1 的轻量请求。 */
    fun commentTotal(songId: String): Int {
        val url = "https://music.163.com/api/v1/resource/comments/R_SO_4_$songId?limit=1&offset=0"
        val body = get(url) ?: return 0
        return runCatching { JSONObject(body).optInt("total") }.getOrDefault(0)
    }

    /** 搜索专辑（点歌手名进来时一起展示）。 */
    fun albums(keyword: String, limit: Int = 12): List<AlbumItem> {
        val q = URLEncoder.encode(keyword, "UTF-8")
        val body = get("https://music.163.com/api/search/get/web?s=$q&type=10&limit=$limit&offset=0") ?: return emptyList()
        val root = runCatching { JSONObject(body) }.getOrNull() ?: return emptyList()
        val arr = root.optJSONObject("result")?.optJSONArray("albums") ?: return emptyList()
        val out = ArrayList<AlbumItem>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out.add(
                AlbumItem(
                    id = o.optString("id"),
                    name = o.optString("name").ifBlank { "未知专辑" },
                    artist = o.optJSONObject("artist")?.optString("name").orEmpty(),
                    coverUrl = coverUrl(o.optString("picUrl"), 200),
                    publishTime = o.optLong("publishTime"),
                )
            )
        }
        // 最新发行的排前面；拿不到时间的排最后
        return out.sortedWith(compareByDescending<AlbumItem> { it.publishTime > 0 }.thenByDescending { it.publishTime })
    }

    /**
     * 某位歌手的全部专辑（不含同名合辑、翻唱集）。
     * 关键词搜专辑只会按名字匹配，搜歌手名时会把别人拿这个名字发的专辑也带出来。
     */
    fun artistAlbums(artistId: String, limit: Int = 100): List<AlbumItem> {
        if (artistId.isBlank()) return emptyList()
        val body = get("https://music.163.com/api/artist/albums/$artistId?limit=$limit&offset=0")
            ?: return emptyList()
        val root = runCatching { JSONObject(body) }.getOrNull() ?: return emptyList()
        val arr = root.optJSONArray("hotAlbums") ?: return emptyList()
        val out = ArrayList<AlbumItem>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out.add(
                AlbumItem(
                    id = o.optString("id"),
                    name = o.optString("name").ifBlank { "未知专辑" },
                    artist = o.optJSONObject("artist")?.optString("name").orEmpty(),
                    coverUrl = coverUrl(o.optString("picUrl"), 200),
                    publishTime = o.optLong("publishTime"),
                )
            )
        }
        // 接口按发行时间倒序给，这里不重排，避免把“热门”顺序打乱
        return out
    }

    /** 搜歌手：结果页第一条用它。cloudsearch 比老接口稳，老接口连打会 405。 */
    fun artists(keyword: String, limit: Int = 5): List<ArtistItem> {
        val q = URLEncoder.encode(keyword, "UTF-8")
        val urls = listOf(
            "https://music.163.com/api/cloudsearch/pc?s=$q&type=100&limit=$limit&offset=0",
            "https://music.163.com/api/search/get/web?s=$q&type=100&limit=$limit&offset=0",
        )
        for (url in urls) {
            val body = get(url) ?: continue
            val arr = runCatching {
                JSONObject(body).optJSONObject("result")?.optJSONArray("artists")
            }.getOrNull() ?: continue
            val out = ArrayList<ArtistItem>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optLong("id").takeIf { it > 0L }?.toString() ?: o.optString("id")
                if (id.isBlank()) continue
                out.add(
                    ArtistItem(
                        id = id,
                        name = o.optString("name").ifBlank { "未知歌手" },
                        avatarUrl = coverUrl(o.optString("picUrl").ifBlank { o.optString("img1v1Url") }, 200),
                        albumSize = o.optInt("albumSize"),
                        musicSize = o.optInt("musicSize"),
                    )
                )
            }
            if (out.isNotEmpty()) return out
        }
        return emptyList()
    }

    /** 专辑详情：封面、歌手和整张曲目。 */
    fun album(id: String, limit: Int = 200): AlbumDetail {
        val body = get("https://music.163.com/api/v1/album/$id?limit=$limit") ?: return AlbumDetail("", "", "", emptyList())
        val root = runCatching { JSONObject(body) }.getOrNull() ?: return AlbumDetail("", "", "", emptyList())
        val album = root.optJSONObject("album") ?: return AlbumDetail("", "", "", emptyList())
        val arr = root.optJSONArray("songs") ?: album.optJSONArray("songs")
        val tracks = ArrayList<Track>(arr?.length() ?: 0)
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val s = arr.optJSONObject(i) ?: continue
                toTrack(s)?.let { tracks.add(it) }
            }
        }
        return AlbumDetail(
            name = album.optString("name"),
            artist = album.optJSONObject("artist")?.optString("name").orEmpty(),
            coverUrl = coverUrl(album.optString("picUrl"), 300),
            tracks = tracks,
        )
    }

    /**
     * 歌曲评论（只读）：匿名公开接口就能拿到热评 + 最新一页，带点赞数和总数。
     * 往下翻到匿名额度用完时接口会回 -601，这里按“没有更多”处理。
     */
    fun comments(songId: String, limit: Int = 30, offset: Int = 0): CommentPage {
        val url = "https://music.163.com/api/v1/resource/comments/R_SO_4_$songId?limit=$limit&offset=$offset"
        val body = get(url) ?: return CommentPage(0, emptyList(), emptyList(), false)
        val root = runCatching { JSONObject(body) }.getOrNull()
            ?: return CommentPage(0, emptyList(), emptyList(), false)
        if (root.optInt("code", 200) != 200) return CommentPage(0, emptyList(), emptyList(), false)
        fun parse(arr: org.json.JSONArray?): List<CommentItem> {
            if (arr == null) return emptyList()
            val out = ArrayList<CommentItem>(arr.length())
            for (i in 0 until arr.length()) {
                val c = arr.optJSONObject(i) ?: continue
                val user = c.optJSONObject("user")
                out.add(
                    CommentItem(
                        id = c.optLong("commentId"),
                        nickname = user?.optString("nickname").orEmpty().ifBlank { "网易云用户" },
                        avatarUrl = user?.optString("avatarUrl").orEmpty(),
                        content = c.optString("content").orEmpty(),
                        likedCount = c.optInt("likedCount"),
                        timeMs = c.optLong("time"),
                    )
                )
            }
            return out
        }
        return CommentPage(
            total = root.optInt("total"),
            hot = if (offset == 0) parse(root.optJSONArray("hotComments")) else emptyList(),
            items = parse(root.optJSONArray("comments")),
            hasMore = root.optBoolean("more", false),
        )
    }

    /**
     * 榜单白名单：网易榜（官方四榜＋中国趋势两榜）＋国际榜（一个国家只留一个最权威的榜）。
     * toplist 接口会返回几十个分组榜（精选/曲风/全球/语种/特色、车友榜等），
     * 权威性差且噪音大，一律不取，只按白名单 id 取。
     *
     * 国际榜里同一国家不重复挂榜：日本已有 Oricon 就不挂 Billboard Japan/日语榜，
     * 美国已有 Billboard 就不挂 Apple 美国，韩国有 Circle 就不挂韩语榜；
     * 俄/越/泰没有对应国家榜，才用网易云官方语种榜补位。语种榜不再单列一组。
     */
    private val officialRankIds = listOf("19723756", "3779629", "2884035", "3778678")
    private val rankFallback = listOf(
        Triple("19723756", "飙升榜", "每天更新"),
        Triple("3779629", "新歌榜", "每天更新"),
        Triple("2884035", "原创榜", "每周更新"),
        Triple("3778678", "热歌榜", "每周更新"),
    )
    private val intlRankIds = listOf("60198", "60131", "180106", "27135204")
    private val intlRankFallback = listOf(
        Triple("60198", "美国 Billboard 榜", "每周更新"),
        Triple("60131", "日本 Oricon 榜", "每天更新"),
        Triple("180106", "英国官方排行榜", "每周更新"),
        Triple("27135204", "法国 NRJ 周榜", "每周更新"),
    )

    /**
     * 中国趋势：网易云官方按小时/按天更新的站内热度榜，曲目直接带 songId，能直接播。
     * 放在「网易榜」组里，排在官方四榜后面。
     */
    private val cnTrendRankIds = listOf("8246775932", "13372522766")
    private val cnTrendFallback = listOf(
        Triple("8246775932", "实时热度榜", "每小时更新"),
        Triple("13372522766", "潮流风向榜", "每天更新"),
    )

    /**
     * 站外榜：网易云没有官方歌单，只能直连官网/官方 RSS。
     * 白名单只有这两个 id，接口层放行，其余一律不出现。
     * 一个国家只留一个榜：日本已有 Oricon、美国已有 Billboard，所以不再挂
     * Billboard Japan / Billboard Global 200 / Apple 美国，避免同批歌反复出现。
     */
    private val extRankIds = listOf("ext:circle", "ext:apple_es")
    private val extRankFallback = listOf(
        Triple("ext:circle", "韩国 Circle 榜", "每周更新"),
        Triple("ext:apple_es", "Apple Music 西班牙榜", "每天更新"),
    )

    /** 补位语种榜：俄/越/泰在网易云没有对应国家榜，用官方语种榜顶上。日/韩已有国家榜，不重复挂。 */
    private val langRankIds = listOf("6732051320", "6732014811", "7095271308")
    private val langRankFallback = listOf(
        Triple("6732051320", "网易云俄语榜", "每周四更新"),
        Triple("6732014811", "网易云越南语榜", "每周四更新"),
        Triple("7095271308", "网易云泰语榜", "每周四更新"),
    )

    /** 国家/地区榜对应标识，渲染在条目前的标记位（一个国家只出现一个榜）。 */
    private val intlFlags = mapOf(
        "60198" to "us",
        "60131" to "jp",
        "180106" to "gb",
        "27135204" to "fr",
        "ext:circle" to "kr",
        "ext:apple_es" to "es",
        "6732051320" to "ru",
        "6732014811" to "vn",
        "7095271308" to "th",
    )

    fun rankings(): List<RankItem> {
        val body = get("https://music.163.com/api/toplist")
        val list = runCatching { body?.let { JSONObject(it).optJSONArray("list") } }.getOrNull()
        val remote = HashMap<String, JSONObject>()
        if (list != null) {
            for (i in 0 until list.length()) {
                val o = list.optJSONObject(i) ?: continue
                val id = o.optString("id")
                if (id.isNotBlank()) remote[id] = o
            }
        }
        fun build(ids: List<String>, fallback: List<Triple<String, String, String>>, group: String) =
            ids.map { id ->
                val o = remote[id]
                val fb = fallback.first { it.first == id }
                RankItem(
                    id = id,
                    name = fb.second,
                    coverUrl = coverUrl(o?.optString("coverImgUrl").orEmpty(), 300),
                    note = fb.third,
                    group = group,
                    flag = intlFlags[id].orEmpty(),
                )
            }
        // 国际榜一组承载所有国家/语种：一个国家只留一个最权威的榜，前面用国旗区分。
        return build(officialRankIds + cnTrendRankIds, rankFallback + cnTrendFallback, "网易榜") +
            build(intlRankIds, intlRankFallback, "国际榜") +
            extRankIds.map { id ->
                val fb = extRankFallback.first { it.first == id }
                RankItem(
                    id = id,
                    name = fb.second,
                    coverUrl = "",
                    note = fb.third,
                    group = "国际榜",
                    flag = intlFlags[id].orEmpty(),
                )
            } +
            build(langRankIds, langRankFallback, "国际榜")
    }

    /**
     * 歌单曲目，返回 (歌单名, 歌曲)。
     * v6 详情的 tracks 只给前 10 首（用户歌单实测：241 首的歌单也只回 10 首），
     * 全量曲目在 trackIds 里，得按 id 再批量取一次 song/detail；trackIds 拿不到才退回 tracks。
     */
    fun playlist(id: String, limit: Int = 1000): Pair<String, List<Track>> {
        val (name, entries) = playlistEntries(id, limit)
        return name to entries.map { it.track }
    }

    /** 歌单曲目连同加入时间；trackIds 里的 at 就是加歌时间，按歌单顺序返回（多数歌单新→旧）。 */
    fun playlistEntries(id: String, limit: Int = 1000): Pair<String, List<PlaylistEntry>> {
        val body = get("https://music.163.com/api/v6/playlist/detail?id=$id&n=$limit")
        val playlist = runCatching { body?.let { JSONObject(it).optJSONObject("playlist") } }.getOrNull()
        if (playlist != null) {
            val name = playlist.optString("name")
            val ids = ArrayList<Long>()
            val addedAt = HashMap<Long, Long>()
            playlist.optJSONArray("trackIds")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val sid = o.optLong("id")
                    if (sid > 0L) {
                        ids.add(sid)
                        o.optLong("at").takeIf { it > 0L }?.let { addedAt[sid] = it }
                    }
                }
            }
            val byId = if (ids.isEmpty()) emptyMap() else songsById(ids)
            val out = ArrayList<PlaylistEntry>(ids.size)
            ids.forEach { sid -> byId[sid]?.let { out.add(PlaylistEntry(it, addedAt[sid] ?: 0L)) } }
            if (out.isNotEmpty()) return name to out
            // 补详情失败时退回详情自带的 tracks（只有前几首），总比完全导入不了强。
            val tracks = playlist.optJSONArray("tracks")
            if (tracks != null) {
                for (i in 0 until tracks.length()) {
                    val s = tracks.optJSONObject(i) ?: continue
                    toTrack(s)?.let { out.add(PlaylistEntry(it)) }
                }
            }
            if (out.isNotEmpty()) return name to out
        }
        // 老接口兜底，返回字段是 artists/album/duration。
        val legacy = get("https://music.163.com/api/playlist/detail?id=$id&n=$limit&s=0") ?: return "" to emptyList()
        val result = runCatching { JSONObject(legacy).optJSONObject("result") }.getOrNull()
            ?: return "" to emptyList()
        val name = result.optString("name")
        val tracks = result.optJSONArray("tracks") ?: return name to emptyList()
        val out = ArrayList<PlaylistEntry>(tracks.length())
        for (i in 0 until tracks.length()) {
            val s = tracks.optJSONObject(i) ?: continue
            toTrack(s)?.let { out.add(PlaylistEntry(it)) }
        }
        return name to out
    }

    /** 按 id 批量取歌曲完整信息：v3 song/detail 一次能带几百个 id，分块防止 URL 过长。 */
    private fun songsById(ids: List<Long>): Map<Long, Track> {
        val out = HashMap<Long, Track>(ids.size)
        ids.chunked(200).forEach { chunk ->
            val c = chunk.joinToString(",", "[", "]") { "{\"id\":$it}" }
            val url = "https://music.163.com/api/v3/song/detail?c=" + URLEncoder.encode(c, "UTF-8")
            val body = get(url) ?: return@forEach
            val songs = runCatching { JSONObject(body).optJSONArray("songs") }.getOrNull() ?: return@forEach
            for (i in 0 until songs.length()) {
                val s = songs.optJSONObject(i) ?: continue
                val track = toTrack(s) ?: continue
                out[s.optLong("id")] = track
            }
        }
        return out
    }

    private fun toTrack(s: JSONObject): Track? {
        val id = s.optLong("id")
        if (id <= 0L) return null
        // 搜索/老接口用 artists/album/duration，v6 用 ar/al/dt，两种都认。
        val artists = s.optJSONArray("artists") ?: s.optJSONArray("ar")
        val artist = buildString {
            if (artists != null) {
                for (k in 0 until artists.length()) {
                    if (k > 0) append("/")
                    append(artists.optJSONObject(k)?.optString("name").orEmpty())
                }
            }
        }.ifBlank { "未知歌手" }
        val albumObj = s.optJSONObject("album") ?: s.optJSONObject("al")
        val album = albumObj?.optString("name").orEmpty().ifBlank { "未知专辑" }
        val pic = albumObj?.optString("picUrl").orEmpty()
        val (start, end) = Art.gradient(id.toString())
        return Track(
            id = "wy:$id",
            title = s.optString("name").ifBlank { "未知歌曲" },
            artist = artist,
            album = album,
            durationMs = s.optLong("duration").takeIf { it > 0L } ?: s.optLong("dt"),
            coverStart = start,
            coverEnd = end,
            sourceName = "网易云",
            songId = id.toString(),
            platform = "wy",
            coverUrl = if (pic.isBlank()) "" else coverUrl(pic, 240),
            popularity = runCatching {
                s.optDouble("pop", s.optDouble("popularity", 0.0)).toInt().coerceIn(0, 100)
            }.getOrDefault(0),
            publishTime = s.optLong("publishTime", 0L).takeIf { it > 0L } ?: 0L,
        )
    }

    /** 统一转 https 并加尺寸参数，省流量也省内存。 */
    private fun coverUrl(raw: String, px: Int): String {
        if (raw.isBlank()) return ""
        val https = raw.replaceFirst("http://", "https://")
        return https.substringBefore("?") + "?param=${px}y$px"
    }

    fun lyric(songId: String): List<LyricLine> {
        val body = get(lyricUrl(songId)) ?: return emptyList()
        return parseLyricBody(body)
    }

    /**
     * 带核对地取歌词：songId 指向的歌名跟正在放的这首对不上，说明 id 指错了（站外榜反查、
     * 榜单位号复用都会这样），改用按歌名 + 艺人搜到的版本，别整首放着别人的词。
     */
    fun lyricChecked(songId: String, title: String, artist: String): List<LyricLine> {
        val lines = lyric(songId)
        if (lines.isEmpty()) return emptyList()
        val meta = songTitle(songId) ?: return lines
        val want = ExternalChartApi.norm(ExternalChartApi.stripFeat(title))
        val got = ExternalChartApi.norm(ExternalChartApi.stripFeat(meta.first))
        if (want.isBlank() || got.isBlank()) return lines
        if (got == want || got.contains(want) || want.contains(got)) return lines
        Log.w("SearchApi", "lyric id=$songId 指向《${meta.first}》，正在放《$title》，改按歌名找")
        return lyricByKeyword(title, artist)
    }

    /** songId 指向的「歌名 to 艺人」，用来核对歌词归属；查不到返回 null。 */
    private fun songTitle(songId: String): Pair<String, String>? {
        val url = "https://music.163.com/api/song/detail?ids=" + URLEncoder.encode("[$songId]", "UTF-8")
        val body = get(url) ?: return null
        val songs = runCatching { JSONObject(body).optJSONArray("songs") }.getOrNull() ?: return null
        val s = songs.optJSONObject(0) ?: return null
        val names = (s.optJSONArray("artists") ?: s.optJSONArray("ar"))?.let { arr ->
            (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.optString("name") }.joinToString("/")
        }.orEmpty()
        return s.optString("name") to names
    }

    private fun lyricUrl(songId: String) =
        "https://music.163.com/api/song/lyric?id=$songId&lv=-1&kv=-1&tv=-1"

    private fun parseLyricBody(body: String?): List<LyricLine> {
        val root = body?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return emptyList()
        val lrc = root.optJSONObject("lrc")?.optString("lyric").orEmpty()
        if (lrc.isBlank()) return emptyList()
        val lines = parseLrc(lrc)
        if (lines.isEmpty()) return emptyList()
        val tlyric = root.optJSONObject("tlyric")?.optString("lyric").orEmpty()
        if (tlyric.isBlank()) return lines
        val trans = parseLrc(tlyric)
        if (trans.isEmpty()) return lines
        // 翻译和原文的时间戳常有几十毫秒偏差，按 300ms 内最接近的一条对齐
        return lines.map { line ->
            val hit = trans.minByOrNull { kotlin.math.abs(it.timeMs - line.timeMs) }
            val text = if (hit != null && kotlin.math.abs(hit.timeMs - line.timeMs) <= 300L) hit.text else ""
            line.copy(translation = text)
        }
    }

    /**
     * 按歌名 + 艺人兜底找歌词：songId 指向的版本没歌词（网易云只给了纯文本或空），
     * 或者站外榜反查挑错了版本时用。歌名必须对得上，艺人只影响先后；试到有歌词为止。
     *
     * 走 [getForMatch] 那条不受 405 冷却影响的通道，否则一次限流会让后面所有歌都没词。
     */
    fun lyricByKeyword(title: String, artist: String, limit: Int = 4): List<LyricLine> {
        val clean = ExternalChartApi.stripFeat(title).ifBlank { title }
        val keyword = listOf(clean, artist).filter { it.isNotBlank() }.joinToString(" ")
        val target = ExternalChartApi.norm(clean)
        if (keyword.isBlank() || target.isBlank()) return emptyList()
        val q = URLEncoder.encode(keyword, "UTF-8")
        val body = getForMatch("https://music.163.com/api/cloudsearch/pc?s=$q&type=1&limit=10&offset=0")
            ?: return emptyList()
        val songs = runCatching {
            JSONObject(body).optJSONObject("result")?.optJSONArray("songs")
        }.getOrNull() ?: return emptyList()
        val artistKey = ExternalChartApi.norm(artist)
        val candidates = (0 until songs.length()).mapNotNull { i ->
            val s = songs.optJSONObject(i) ?: return@mapNotNull null
            val nt = ExternalChartApi.norm(ExternalChartApi.stripFeat(s.optString("name")))
            if (nt.isBlank() || (nt != target && !nt.contains(target) && !target.contains(nt))) {
                return@mapNotNull null
            }
            val names = (s.optJSONArray("ar") ?: s.optJSONArray("artists"))?.let { arr ->
                (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.optString("name") }.joinToString("/")
            }.orEmpty()
            val score = (if (nt == target) 2 else 1) +
                if (artistKey.isNotBlank() && ExternalChartApi.norm(names).contains(artistKey)) 1 else 0
            s.optLong("id").toString() to score
        }
        candidates.sortedByDescending { it.second }.take(limit).forEach { (id, _) ->
            val lines = lyricUnthrottled(id)
            if (lines.isNotEmpty()) return lines
        }
        return emptyList()
    }

    /** 兜底链专用：只走最小间隔，不吃全局 405 冷却。 */
    private fun lyricUnthrottled(songId: String): List<LyricLine> {
        synchronized(matchLock) {
            val wait = 120L - (System.currentTimeMillis() - lastMatchAt)
            if (wait > 0) Thread.sleep(wait)
            lastMatchAt = System.currentTimeMillis()
        }
        return parseLyricBody(requestOnce(lyricUrl(songId)))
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

    private val throttleLock = Any()
    private var lastRequestAt = 0L

    /** 触发限流后全局冷却，避免继续撞接口把封禁时间拖长。 */
    @Volatile
    private var cooldownUntil = 0L

    val coolingDown: Boolean
        get() = System.currentTimeMillis() < cooldownUntil

    /**
     * 网易云对匿名请求有频率限制（回 code 405 操作频繁）。
     * 这里全局串行 + 最小间隔 400ms，遇到 405 退避重试。
     */
    private fun get(url: String): String? {
        if (coolingDown) return null
        repeat(2) { attempt ->
            throttle()
            val body = requestOnce(url)
            if (body != null && !body.contains("\"code\":405")) return body
            if (body != null) {
                cooldownUntil = System.currentTimeMillis() + 180_000L
                return null
            }
            if (attempt < 1) Thread.sleep(1_500L)
        }
        return null
    }

    /**
     * 站外榜反查专用请求：不走 [get] 的 405 冷却。
     * cloudsearch 端点不返回 code 字段，连打正常（实测 25/25），限流压力也比 web 端点低。
     */
    private fun getForMatch(url: String): String? {
        synchronized(matchLock) {
            val wait = 120L - (System.currentTimeMillis() - lastMatchAt)
            if (wait > 0) Thread.sleep(wait)
            lastMatchAt = System.currentTimeMillis()
        }
        return requestOnce(url)
    }

    private val matchLock = Any()
    private var lastMatchAt = 0L

    private fun throttle() {
        synchronized(throttleLock) {
            val wait = 400L - (System.currentTimeMillis() - lastRequestAt)
            if (wait > 0) Thread.sleep(wait)
            lastRequestAt = System.currentTimeMillis()
        }
    }

    /** 登录后带上 Cookie，才能拿到个人推荐、账号信息等接口。 */
    @Volatile
    var cookie: String = ""

    /** 最近一次带 Cookie 的请求被网易云判成未登录（code 301）：cookie 失效了，要重新登录。 */
    @Volatile
    var authFailed: Boolean = false

    /** 登录风控会看设备标识，安装后固定一个随机 UUID。 */
    @Volatile
    var deviceId: String = ""

    data class LoginResult(
        val ok: Boolean,
        val message: String,
        val nickname: String,
        val avatar: String,
        val uid: String = "",
    )

    fun sendCaptcha(phone: String): Boolean {
        val body = get("https://music.163.com/api/sms/captcha/sent?cellphone=$phone&ctcode=86") ?: return false
        return body.contains("\"code\":200")
    }

    /** 手机号 + 短信验证码登录；成功后把 MUSIC_U/__csrf 记进 cookie。 */
    fun loginByCaptcha(phone: String, code: String): LoginResult {
        val (status, body, setCookie) = postForm(
            "https://music.163.com/api/login/cellphone",
            "phone=$phone&captcha=$code&countrycode=86&rememberLogin=true" +
                (if (deviceId.isNotBlank()) "&deviceId=$deviceId" else "")
        )
        if (status !in 200..299 || body.isNullOrBlank()) {
            return LoginResult(false, "登录失败，检查网络后重试", "", "")
        }
        val root = runCatching { JSONObject(body) }.getOrNull()
        val codeValue = root?.optInt("code", 0) ?: 0
        if (codeValue != 200) {
            return LoginResult(false, root?.optString("message").orEmpty().ifBlank { "验证码错误或已过期" }, "", "")
        }
        val musicU = Regex("MUSIC_U=([^;]+)").find(setCookie ?: "")?.groupValues?.get(1).orEmpty()
        val csrf = Regex("__csrf=([^;]+)").find(setCookie ?: "")?.groupValues?.get(1).orEmpty()
        // 接口说登录成功却没给 MUSIC_U：继续当成功会把空 cookie 存下来，界面显示已登录但所有账号接口都不通
        if (musicU.isBlank()) {
            return LoginResult(false, "登录响应没有返回登录凭据，稍后再试", "", "")
        }
        cookie = buildString {
            append("MUSIC_U=").append(musicU)
            if (csrf.isNotBlank()) append("; __csrf=").append(csrf)
        }
        val profile = root?.optJSONObject("profile")
        val uid = root?.optJSONObject("account")?.optString("id").orEmpty()
            .ifBlank { profile?.optString("userId").orEmpty() }
        return LoginResult(
            ok = true,
            message = "登录成功",
            nickname = profile?.optString("nickname").orEmpty(),
            avatar = profile?.optString("avatarUrl").orEmpty(),
            uid = uid,
        )
    }

    /** 二维码登录：拿一个 unikey，生成二维码给 App 扫。 */
    fun qrKey(): String? {
        val body = get("https://music.163.com/api/login/qrcode/unikey?type=1") ?: return null
        return runCatching { JSONObject(body).optString("unikey") }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    /** 轮询扫码状态：800 过期 / 801 待扫码 / 802 待确认 / 803 成功（带 Cookie）。 */
    fun qrCheck(key: String): Triple<Int, String, String?> {
        val (body, setCookie) = getWithCookie(
            "https://music.163.com/api/login/qrcode/client/login?key=$key&type=1"
        )
        val root = body?.let { runCatching { JSONObject(it) }.getOrNull() }
        val code = root?.optInt("code", 0) ?: 0
        val message = root?.optString("message").orEmpty()
        if (code == 803) {
            val musicU = Regex("MUSIC_U=([^;]+)").find(setCookie ?: "")?.groupValues?.get(1).orEmpty()
            val csrf = Regex("__csrf=([^;]+)").find(setCookie ?: "")?.groupValues?.get(1).orEmpty()
            if (musicU.isNotBlank()) {
                cookie = buildString {
                    append("MUSIC_U=").append(musicU)
                    if (csrf.isNotBlank()) append("; __csrf=").append(csrf)
                }
            }
        }
        return Triple(code, message, setCookie)
    }

    data class AccountInfo(val nickname: String, val avatar: String, val uid: String)

    /**
     * 登录态检查结果。失效 cookie 调账号接口回的是 code 200 + profile=null，
     * 不是 301，所以必须按 profile 是否有值区分「未登录」和「网络失败」。
     */
    sealed interface AccountCheck {
        data class LoggedIn(val info: AccountInfo) : AccountCheck
        data object NotLoggedIn : AccountCheck
        data object Unreachable : AccountCheck
    }

    /** 验证当前 cookie 是否还有效，顺便取账号信息。 */
    fun checkAccount(): AccountCheck {
        val body = get("https://music.163.com/api/nuser/account/get") ?: return AccountCheck.Unreachable
        val root = runCatching { JSONObject(body) }.getOrNull() ?: return AccountCheck.Unreachable
        val profile = root.optJSONObject("profile")
        if (profile == null) {
            val code = root.optInt("code", 0)
            return if (code == 200 || code == 301) AccountCheck.NotLoggedIn else AccountCheck.Unreachable
        }
        val uid = root.optJSONObject("account")?.optString("id").orEmpty()
            .ifBlank { profile.optString("userId") }
        return AccountCheck.LoggedIn(
            AccountInfo(
                nickname = profile.optString("nickname"),
                avatar = profile.optString("avatarUrl"),
                uid = uid,
            )
        )
    }

    /** 账号里“我喜欢的音乐”那个歌单（specialType=5）的 id。 */
    fun likedPlaylistId(uid: String): String? {
        if (uid.isBlank()) return null
        val body = get("https://music.163.com/api/user/playlist?uid=$uid&limit=1000&offset=0") ?: return null
        val arr = runCatching { JSONObject(body).optJSONArray("playlist") }.getOrNull() ?: return null
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optInt("specialType") == 5) return o.optString("id")
        }
        return null
    }

    /** 账号里收藏的整份列表，带每首歌的收藏时间。 */
    fun likedSongs(uid: String): List<PlaylistEntry> {
        val pid = likedPlaylistId(uid) ?: return emptyList()
        return playlistEntries(pid, 2000).second
    }

    /** 关注的歌手列表（需要登录 Cookie）；跟网易云账号同一份。 */
    fun followedArtists(limit: Int = 100, offset: Int = 0): List<ArtistItem> {
        if (cookie.isBlank()) return emptyList()
        val body = get("https://music.163.com/api/artist/sublist?offset=$offset&limit=$limit")
        if (body == null) {
            android.util.Log.i("SearchApi", "followedArtists: no body (限流或网络失败)")
            return emptyList()
        }
        val root = runCatching { JSONObject(body) }.getOrNull() ?: return emptyList()
        val arr = root.optJSONArray("data") ?: root.optJSONArray("artists")
        if (arr == null) {
            android.util.Log.i("SearchApi", "followedArtists body=${body.take(200)}")
            return emptyList()
        }
        val out = ArrayList<ArtistItem>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optLong("id").takeIf { it > 0L }?.toString() ?: o.optString("id")
            if (id.isBlank()) continue
            out.add(
                ArtistItem(
                    id = id,
                    name = o.optString("name").ifBlank { "未知歌手" },
                    avatarUrl = coverUrl(o.optString("picUrl").ifBlank { o.optString("img1v1Url") }, 200),
                    albumSize = o.optInt("albumSize"),
                    musicSize = o.optInt("musicSize"),
                )
            )
        }
        return out
    }

    /** 关注/取消关注歌手，同步到网易云账号；返回 null 表示成功，否则是失败描述。 */
    fun setArtistFollow(artistId: String, follow: Boolean): String? {
        if (cookie.isBlank()) return "未登录"
        if (artistId.isBlank()) return "没有歌手 id"
        val csrf = Regex("__csrf=([^;]+)").find(cookie)?.groupValues?.get(1).orEmpty()
        val ids = URLEncoder.encode("[$artistId]", "UTF-8")
        val (status, body, _) = postForm(
            "https://music.163.com/api/artist/${if (follow) "sub" else "unsub"}",
            "artistId=$artistId&artistIds=$ids&csrf_token=$csrf"
        )
        if (status in 200..299 && body != null && body.contains("\"code\":200")) return null
        val failCode = body?.let { Regex("\"code\":(\\d+)").find(it)?.groupValues?.get(1) } ?: "网络"
        return "码 $failCode"
    }

    /** 收藏/取消收藏同步到网易云；返回 null 表示成功，否则是失败描述。 */
    fun setSongLike(songId: String, like: Boolean, likedPlaylistId: String?): String? {
        if (cookie.isBlank()) return "未登录"
        if (songId.isBlank()) return "没有歌曲 id"
        val csrf = Regex("__csrf=([^;]+)").find(cookie)?.groupValues?.get(1).orEmpty()
        val body = get("https://music.163.com/api/song/like?trackId=$songId&like=$like&csrf_token=$csrf")
        if (body != null && body.contains("\"code\":200")) return null
        val failCode = body?.let { Regex("\"code\":(\\d+)").find(it)?.groupValues?.get(1) } ?: "网络"
        // 兜底：直接增删“我喜欢的音乐”歌单里的曲目
        val pid = likedPlaylistId
        if (pid.isNullOrBlank()) return "码 $failCode"
        val op = if (like) "add" else "del"
        val ids = URLEncoder.encode("[$songId]", "UTF-8")
        val body2 = get("https://music.163.com/api/playlist/manipulate/tracks?op=$op&pid=$pid&trackIds=$ids&csrf_token=$csrf")
        if (body2 != null && body2.contains("\"code\":200")) return null
        return "码 $failCode"
    }

    private fun getWithCookie(url: String): Pair<String?, String?> {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 15_000
                setRequestProperty("User-Agent", UA)
                setRequestProperty("Referer", "https://music.163.com/")
                if (cookie.isNotBlank()) setRequestProperty("Cookie", cookie)
            }
            val status = conn.responseCode
            val stream = if (status in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.let { BufferedInputStream(it).use { s -> s.readBytes() } }?.let { String(it, Charsets.UTF_8) }
            val cookies = conn.headerFields
                ?.filterKeys { it?.equals("Set-Cookie", ignoreCase = true) == true }
                ?.values?.flatten()?.joinToString("; ").orEmpty()
            body to cookies
        } catch (e: Exception) {
            null to null
        } finally {
            conn?.disconnect()
        }
    }

    /**
     * 上报一次播放：只发“播放”这一种事件，进度按真实值填。
     * completed 表示播完（end=playend），否则是听到一半切走（end=play）。
     */
    fun scrobble(songId: String, playedSec: Int, totalSec: Int, completed: Boolean): Boolean {
        if (cookie.isBlank()) return false
        val id = songId.toLongOrNull() ?: return false
        val total = totalSec.coerceAtLeast(1)
        val progress = if (completed) total else playedSec.coerceIn(1, total)
        val entry = JSONObject()
            .put("action", "play")
            .put(
                "json",
                JSONObject()
                    .put("download", 0)
                    .put("end", if (completed) "playend" else "play")
                    .put("id", id)
                    .put("sourceId", id)
                    .put("time", total)
                    .put("type", "song")
                    .put("wifi", 0)
                    .put("source", "list")
                    .put("bitrate", 320)
                    .put("success", 1)
                    .put("progress", progress)
            )
        val logs = JSONArray().put(entry)
        val form = "logs=" + URLEncoder.encode(logs.toString(), "UTF-8")
        val (status, body, _) = postForm("https://music.163.com/api/feedback/weblog", form)
        return status in 200..299 && body?.contains("\"code\":200") == true
    }

    /**
     * 歌曲红心数（收藏数）：走 eapi 接口，需要登录 Cookie，AES 加密参数。
     * 拿不到就返回 0，界面上不显示，不影响其它信息。
     */
    fun likeCount(songId: String): Int {
        if (cookie.isBlank() || songId.isBlank()) return 0
        val csrfValue = Regex("__csrf=([^;]+)").find(cookie)?.groupValues?.get(1).orEmpty()
        val header = JSONObject()
            .put("osver", "12")
            .put("deviceId", deviceId.ifBlank { "0" })
            .put("appver", "9.1.20")
            .put("versioncode", "140")
            .put("mobilename", "music")
            .put("buildver", "1")
            .put("resolution", "1920x1080")
            .put("__csrf", csrfValue)
            .put("os", "android")
            .put("channel", "netease")
            .put("requestId", "")
        val payload = JSONObject()
            .put("songid", songId.toLongOrNull() ?: return 0)
            .put("header", header)
            .toString()
        val params = eapiEncrypt(payload)
        val (status, body, _) = postForm(
            "https://interface3.music.163.com/eapi/song/red/count",
            "params=$params"
        )
        if (status !in 200..299 || body.isNullOrBlank()) return 0
        val root = runCatching { JSONObject(body) }.getOrNull() ?: return 0
        return root.optJSONObject("data")?.optInt("count", 0) ?: root.optInt("count", 0)
    }

    /** eapi 加密：AES-128-ECB + 固定密钥，输出大写十六进制。 */
    private fun eapiEncrypt(text: String): String = runCatching {
        val cipher = javax.crypto.Cipher.getInstance("AES/ECB/PKCS5Padding")
        val key = javax.crypto.spec.SecretKeySpec("e82ckenh8dichen8".toByteArray(), "AES")
        cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, key)
        cipher.doFinal(text.toByteArray()).joinToString("") { "%02X".format(it) }
    }.getOrDefault("")

    /** 我的每日推荐（需要登录 Cookie）。 */
    fun dailyRecommend(limit: Int = 30): List<Track> {
        if (cookie.isBlank()) return emptyList()
        val body = get("https://music.163.com/api/v1/discovery/recommend/songs?limit=$limit")
        if (body == null) {
            android.util.Log.i("SearchApi", "dailyRecommend: no body (限流或网络失败)")
            return emptyList()
        }
        val root = runCatching { JSONObject(body) }.getOrNull() ?: return emptyList()
        val arr = root.optJSONArray("recommend")
        if (arr == null) {
            android.util.Log.i("SearchApi", "dailyRecommend body=${body.take(200)}")
            return emptyList()
        }
        val out = ArrayList<Track>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            toTrack(o)?.let { out.add(it) }
        }
        if (out.isEmpty()) {
            android.util.Log.i("SearchApi", "dailyRecommend arrLen=${arr.length()} body=${body.take(200)}")
        }
        return out
    }

    private fun postForm(url: String, form: String): Triple<Int, String?, String?> {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 12_000
                readTimeout = 18_000
                setRequestProperty("User-Agent", "NeteaseMusic/9.1.20.231215173437(8009001);Dalvik/2.1.0 (Linux; U; Android 12)")
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                setRequestProperty(
                    "Cookie",
                    "os=android; appver=9.1.20; channel=netease" + if (cookie.isNotBlank()) "; $cookie" else ""
                )
                setRequestProperty("Referer", "https://music.163.com/")
            }
            conn.outputStream.use { it.write(form.toByteArray()) }
            val status = conn.responseCode
            val stream = if (status in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.let { BufferedInputStream(it).use { s -> s.readBytes() } }?.let { String(it, Charsets.UTF_8) }
            val cookies = conn.headerFields
                ?.filterKeys { it?.equals("Set-Cookie", ignoreCase = true) == true }
                ?.values?.flatten()?.joinToString("; ").orEmpty()
            Triple(status, body, cookies)
        } catch (e: Exception) {
            Triple(0, null, null)
        } finally {
            conn?.disconnect()
        }
    }

    private fun requestOnce(url: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 12_000
                readTimeout = 18_000
                setRequestProperty("User-Agent", UA)
                setRequestProperty("Referer", "https://music.163.com/")
                setRequestProperty("Accept", "*/*")
            if (cookie.isNotBlank()) setRequestProperty("Cookie", cookie)
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val bytes = stream?.let { BufferedInputStream(it).use { s -> s.readBytes() } } ?: return null
            if (code !in 200..299) return null
            val text = String(bytes, Charsets.UTF_8)
            // 301 = 网易云认为没登录：cookie 过期或被顶掉，界面要提示重新登录
            if (text.contains("\"code\":301")) authFailed = true
            text
        } catch (e: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }
}
