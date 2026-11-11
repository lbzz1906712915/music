package com.lbzz.music.data

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.lbzz.music.source.LxEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 应用状态：搜索结果、音源列表、真实播放器与 LX 解析都在这里。
 * 播放链路 = 网易云搜索拿 songId -> 缓存命中就直接播本地 -> 否则 LX 脚本按 320k/128k 降级解析 -> ExoPlayer 播放。
 * 只有“我喜欢的音乐”里的歌会写缓存，缓存上限 500MB，key 固定用 track.id 而不是带时效的播放地址。
 */
class AppState(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val engine = LxEngine(context)
    private val prefs = context.getSharedPreferences("music_state", Context.MODE_PRIVATE)
    private val known = linkedMapOf<String, Track>()

    /** 读缓存 + 网络；喜欢的歌额外把下载内容写进缓存。 */
    private val mediaCache = sharedCache(context)
    private val upstreamFactory = DefaultHttpDataSource.Factory()
        .setUserAgent("Mozilla/5.0 (Linux; Android 13) Mobile Safari/537.36")
        .setAllowCrossProtocolRedirects(true)
        .setConnectTimeoutMs(15_000)
        .setReadTimeoutMs(25_000)
    private val readCacheFactory = CacheDataSource.Factory()
        .setCache(mediaCache)
        .setUpstreamDataSourceFactory(upstreamFactory)
        .setCacheWriteDataSinkFactory(null)
    private val writeCacheFactory = CacheDataSource.Factory()
        .setCache(mediaCache)
        .setUpstreamDataSourceFactory(upstreamFactory)
    private val plainSourceFactory = DefaultMediaSourceFactory(context)
    private val readSourceFactory = DefaultMediaSourceFactory(context).setDataSourceFactory(readCacheFactory)
    private val writeSourceFactory = DefaultMediaSourceFactory(context).setDataSourceFactory(writeCacheFactory)

    private val player = ExoPlayer.Builder(context).build().apply {
        setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build(),
            true
        )
    }

    var tracks by mutableStateOf<List<Track>>(emptyList())
        private set
    var sources by mutableStateOf(
        engine.scripts.map { spec ->
            AudioSource(
                id = spec.id,
                name = spec.name,
                version = spec.version,
                note = spec.note,
                enabled = true,
                available = false,
                platforms = emptyList(),
                qualities = emptyList(),
            )
        }
    )
        private set

    var searchQuery by mutableStateOf("")
    var searching by mutableStateOf(false)
        private set
    var searchError by mutableStateOf<String?>(null)
        private set

    var currentTrack by mutableStateOf<Track?>(null)
        private set
    var currentIndex by mutableIntStateOf(-1)
        private set
    var playing by mutableStateOf(false)
        private set
    var positionMs by mutableLongStateOf(0L)
        private set
    var playerDurationMs by mutableLongStateOf(0L)
        private set
    var lyrics by mutableStateOf<List<LyricLine>>(emptyList())
        private set
    var lastSourceName by mutableStateOf<String?>(null)
        private set
    var lastQuality by mutableStateOf<String?>(null)
        private set
    var resolving by mutableStateOf(false)
        private set

    var showPlayer by mutableStateOf(false)
    var showLiked by mutableStateOf(false)
    var showSettings by mutableStateOf(false)
    var toast by mutableStateOf<String?>(null)

    var cacheSongs by mutableIntStateOf(0)
        private set
    var cacheBytes by mutableLongStateOf(0L)
        private set
    var cacheScanning by mutableStateOf(false)
        private set

    val cacheLimitBytes: Long get() = 3L * 1024L * 1024L * 1024L

    var checkingUpdate by mutableStateOf(false)
    var updateLabel by mutableStateOf<String?>(null)

    var engineReady by mutableStateOf(false)
        private set

    var likedIds by mutableStateOf(prefs.getStringSet("liked", emptySet())?.toSet() ?: emptySet())
        private set

    private var recentTracks: List<Track> = loadRecent()
    private var searchJob: Job? = null
    private var playJob: Job? = null
    private var failedSources = mutableSetOf<String>()

    val current: Track get() = currentTrack ?: EMPTY

    val durationMs: Long
        get() = playerDurationMs.takeIf { it > 0L } ?: currentTrack?.durationMs ?: 0L

    val likedTracks: List<Track>
        get() = likedIds.mapNotNull { known[it] }

    val visibleTracks: List<Track> get() = tracks

    val activeSource: AudioSource?
        get() = sources.firstOrNull { it.enabled && it.available && it.failCount < 3 }

    val enabledCount: Int get() = sources.count { it.enabled }
    val availableCount: Int get() = sources.count { it.available }

    init {
        engine.onCaps = { caps ->
            engineReady = true
            sources = sources.map { src ->
                val cap = caps[src.id] ?: return@map src
                src.copy(
                    available = cap.sources.isNotEmpty(),
                    platforms = cap.sources.map { it.uppercase() },
                    qualities = cap.qualities.map { it.replace("k", "K") },
                )
            }
        }
        engine.start()
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY) {
                    val d = player.duration
                    if (d > 0) {
                        playerDurationMs = d
                        currentTrack?.let { t ->
                            if (t.durationMs <= 0L) updateKnown(t.copy(durationMs = d))
                        }
                    }
                } else if (state == Player.STATE_ENDED) {
                    playNext()
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playing = isPlaying
            }

            override fun onPlayerError(error: PlaybackException) {
                val src = lastSourceName ?: return
                val srcId = sources.firstOrNull { it.name == src }?.id
                if (srcId != null) failedSources += srcId
                markFail(srcId)
                showToast("${src} 播放失败，换下一个音源")
                val track = currentTrack ?: return
                playJob?.cancel()
                playJob = scope.launch { resolveAndPlay(track) }
            }
        })
        scope.launch {
            while (true) {
                if (player.isPlaying) {
                    positionMs = player.currentPosition
                }
                delay(250)
            }
        }
        scope.launch {
            engine.awaitLoaded()
            engineReady = true
            initList()
        }
    }

    fun openPlayer() {
        if (currentTrack != null) showPlayer = true
    }

    fun closePlayer() {
        showPlayer = false
    }

    fun onQueryChange(value: String) {
        searchQuery = value
        searchJob?.cancel()
        if (value.isBlank()) {
            searching = false
            searchError = null
            tracks = recentTracks
            return
        }
        searchJob = scope.launch {
            delay(400)
            searching = true
            searchError = null
            val result = withContext(Dispatchers.IO) {
                runCatching { SearchApi.search(value) }
            }
            searching = false
            if (searchQuery != value) return@launch
            result.onSuccess { list ->
                list.forEach { known[it.id] = it }
                tracks = list
                if (list.isEmpty()) searchError = "没有找到“$value”"
            }.onFailure {
                searchError = "搜索失败，检查网络后重试"
            }
        }
    }

    fun select(index: Int) {
        val track = tracks.getOrNull(index) ?: return
        play(track)
    }

    fun play(track: Track) {
        known[track.id] = track
        currentTrack = track
        currentIndex = tracks.indexOfFirst { it.id == track.id }
        positionMs = 0L
        playerDurationMs = track.durationMs
        lyrics = track.lyrics
        failedSources = mutableSetOf()
        player.stop()
        playing = true
        playJob?.cancel()
        playJob = scope.launch {
            loadLyric(track)
            resolveAndPlay(track)
        }
        addRecent(track)
    }

    private suspend fun loadLyric(track: Track) {
        if (track.songId.isBlank()) return
        val lines = withContext(Dispatchers.IO) { runCatching { SearchApi.lyric(track.songId) }.getOrDefault(emptyList()) }
        if (lines.isNotEmpty() && currentTrack?.id == track.id) {
            lyrics = lines
            updateKnown(track.copy(lyrics = lines))
        }
    }

    private suspend fun resolveAndPlay(track: Track) {
        resolving = true
        try {
            // 喜欢的歌只要本地有完整缓存就直接播，不碰音源，秒开且不怕源站挂掉。
            if (track.id in likedIds) {
                val cached = withContext(Dispatchers.IO) { playableCache(track) }
                if (cached != null && currentTrack?.id == track.id) {
                    lastSourceName = null
                    lastQuality = "缓存"
                    playLocal(cached)
                    return
                }
            }
            val candidates = sources.filter { it.enabled && it.failCount < 3 && it.id !in failedSources }
            if (candidates.isEmpty()) {
                showToast("没有可用音源，去音源页测试一下")
                playing = false
                return
            }
            for (src in candidates) {
                if (currentTrack?.id != track.id) return
                for (quality in qualityChain(src.id)) {
                    if (currentTrack?.id != track.id) return
                    val url = engine.resolve(
                        scriptId = src.id,
                        platform = track.platform,
                        songId = track.songId.ifBlank { track.id.substringAfter(":") },
                        info = musicInfo(track),
                        quality = quality,
                    )
                    if (url != null) {
                        lastSourceName = src.name
                        lastQuality = quality
                        playUrl(url, track)
                        return
                    }
                }
                markFail(src.id)
            }
            showToast("所有音源解析失败")
            playing = false
        } finally {
            resolving = false
        }
    }

    /** 320k 优先，源码没声明就退 128k，都不声明就用脚本给的第一个。 */
    private fun qualityChain(sourceId: String): List<String> {
        val declared = sources.firstOrNull { it.id == sourceId }
            ?.qualities?.map { it.lowercase() }.orEmpty()
        val chain = listOf("320k", "128k").filter { declared.isEmpty() || it in declared }
        return chain.ifEmpty { declared.take(1) }.ifEmpty { listOf("320k") }
    }

    private fun playUrl(url: String, track: Track) {
        val mine = track.id in likedIds
        val factory = if (mine) writeSourceFactory else readSourceFactory
        // 缓存 key 固定用 track.id，播放地址每次带不同签名也不会写出一堆废缓存。
        val item = MediaItem.Builder()
            .setUri(url)
            .setCustomCacheKey(track.id)
            .build()
        player.stop()
        player.setMediaSource(factory.createMediaSource(item), true)
        player.prepare()
        player.playWhenReady = true
        positionMs = 0L
    }

    private fun playLocal(file: File) {
        val item = MediaItem.fromUri(Uri.fromFile(file))
        player.stop()
        player.setMediaSource(plainSourceFactory.createMediaSource(item), true)
        player.prepare()
        player.playWhenReady = true
        positionMs = 0L
    }

    /** 缓存里有没有一段从 0 开始、长度接近整首的完整数据。 */
    private fun playableCache(track: Track): File? {
        val spans = runCatching { mediaCache.getCachedSpans(track.id) }.getOrNull() ?: return null
        val span = spans.filter { it.position == 0L && it.isCached }.maxByOrNull { it.length } ?: return null
        val expected = track.durationMs / 1000 * 40_000L
        if (expected > 0 && span.length < expected * 6 / 10) return null
        if (span.length < 200_000L) return null
        return span.file?.takeIf { it.exists() }
    }

    private fun musicInfo(track: Track): JSONObject = JSONObject().apply {
        put("songmid", track.songId)
        put("songId", track.songId)
        put("id", track.songId)
        put("name", track.title)
        put("singer", track.artist)
        put("albumName", track.album)
        put("albumId", "")
        put("interval", track.durationMs / 1000)
        put("duration", track.durationMs)
        put("img", "")
        put("source", track.platform)
    }

    fun togglePlay() {
        val track = currentTrack
        if (track == null) {
            tracks.firstOrNull()?.let { play(it) }
            return
        }
        if (player.playbackState == Player.STATE_IDLE || player.mediaItemCount == 0) {
            playJob?.cancel()
            playJob = scope.launch { resolveAndPlay(track) }
            return
        }
        if (player.isPlaying) player.pause() else player.play()
    }

    fun playNext() {
        val size = tracks.size
        if (size == 0) return
        val next = if (currentIndex < 0) 0 else (currentIndex + 1) % size
        play(tracks[next])
    }

    fun playPrev() {
        if (positionMs > 3_000L) {
            seekTo(0L)
            return
        }
        val size = tracks.size
        if (size == 0) return
        val prev = if (currentIndex <= 0) size - 1 else currentIndex - 1
        play(tracks[prev])
    }

    fun seekTo(ms: Long) {
        val d = durationMs
        val target = if (d > 0) ms.coerceIn(0L, d) else ms.coerceAtLeast(0L)
        player.seekTo(target)
        positionMs = target
    }

    fun toggleLike(id: String = current.id) {
        if (id == EMPTY.id) return
        likedIds = if (id in likedIds) likedIds - id else likedIds + id
        prefs.edit().putStringSet("liked", likedIds).apply()
    }

    fun toggleSource(id: String) {
        sources = sources.map { if (it.id == id) it.copy(enabled = !it.enabled) else it }
    }

    fun moveSource(index: Int, delta: Int) {
        val target = index + delta
        if (index !in sources.indices || target !in sources.indices) return
        val list = sources.toMutableList()
        val item = list.removeAt(index)
        list.add(target, item)
        sources = list
    }

    suspend fun testSource(id: String) {
        sources = sources.map { if (it.id == id) it.copy(testing = true, testResult = null) else it }
        val source = sources.firstOrNull { it.id == id }
        val info = JSONObject().apply {
            put("songmid", "186016")
            put("songId", "186016")
            put("id", "186016")
            put("name", "晴天")
            put("singer", "周杰伦")
            put("albumName", "叶惠美")
            put("interval", 269)
            put("duration", 269000)
        }
        var url: String? = null
        if (source != null) {
            for (quality in qualityChain(id)) {
                url = engine.resolve(
                    scriptId = id,
                    platform = "wy",
                    songId = "186016",
                    info = info,
                    quality = quality,
                )
                if (url != null) break
            }
        }
        val ok = url != null && withContext(Dispatchers.IO) { runCatching { SearchApi.probe(url) }.getOrDefault(false) }
        sources = sources.map {
            if (it.id == id) {
                it.copy(
                    testing = false,
                    available = ok,
                    testResult = ok,
                    failCount = if (ok) 0 else it.failCount + 1,
                )
            } else it
        }
        showToast(if (ok) "${source?.name ?: "音源"} 可用" else "${source?.name ?: "音源"} 解析失败")
        delay(2_500)
        sources = sources.map { if (it.id == id) it.copy(testResult = null) else it }
    }

    suspend fun checkUpdates() {
        if (checkingUpdate) return
        checkingUpdate = true
        updateLabel = "检查中"
        delay(900)
        checkingUpdate = false
        updateLabel = if (engineReady) "运行中" else "加载中"
        delay(2_000)
        updateLabel = null
    }

    suspend fun awaitEngine() {
        engine.awaitLoaded()
    }

    /** 扫一遍缓存：多少首有了可播的完整数据、一共占了多少字节。 */
    suspend fun refreshCacheStats() {
        cacheScanning = true
        val result = withContext(Dispatchers.IO) {
            val keys = runCatching { mediaCache.keys }.getOrDefault(emptySet())
            var songs = 0
            keys.forEach { key ->
                val spans = runCatching { mediaCache.getCachedSpans(key) }.getOrNull() ?: return@forEach
                if (spans.any { it.position == 0L && it.isCached }) songs++
            }
            songs to runCatching { mediaCache.cacheSpace }.getOrDefault(0L)
        }
        cacheSongs = result.first
        cacheBytes = result.second
        cacheScanning = false
    }

    fun clearCache() {
        scope.launch {
            cacheScanning = true
            withContext(Dispatchers.IO) {
                val keys = runCatching { mediaCache.keys.toList() }.getOrDefault(emptyList())
                keys.forEach { runCatching { mediaCache.removeResource(it) } }
            }
            refreshCacheStats()
            showToast("缓存已清空")
        }
    }

    fun openSettings() {
        showSettings = true
        scope.launch { refreshCacheStats() }
    }

    fun closeSettings() {
        showSettings = false
    }

    fun showToast(message: String) {
        toast = message
        scope.launch {
            delay(2_600)
            if (toast == message) toast = null
        }
    }

    private fun markFail(id: String?) {
        if (id == null) return
        sources = sources.map { if (it.id == id) it.copy(failCount = it.failCount + 1, available = it.failCount + 1 < 3 && it.available) else it }
    }

    private fun updateKnown(track: Track) {
        known[track.id] = track
        if (currentTrack?.id == track.id) currentTrack = track
        tracks = tracks.map { if (it.id == track.id) track else it }
    }

    private fun addRecent(track: Track) {
        recentTracks = (listOf(track) + recentTracks.filter { it.id != track.id }).take(30)
        tracks = tracks.map { if (it.id == track.id) track else it }
        saveRecent()
    }

    private fun saveRecent() {
        val arr = JSONArray()
        recentTracks.forEach { t ->
            arr.put(
                JSONObject().apply {
                    put("id", t.id)
                    put("title", t.title)
                    put("artist", t.artist)
                    put("album", t.album)
                    put("duration", t.durationMs)
                    put("songId", t.songId)
                    put("platform", t.platform)
                    put("s", t.coverStart)
                    put("e", t.coverEnd)
                    put("src", t.sourceName)
                }
            )
        }
        prefs.edit().putString("recent", arr.toString()).apply()
    }

    private fun loadRecent(): List<Track> {
        val raw = prefs.getString("recent", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                Track(
                    id = o.optString("id"),
                    title = o.optString("title"),
                    artist = o.optString("artist"),
                    album = o.optString("album"),
                    durationMs = o.optLong("duration"),
                    coverStart = o.optLong("s"),
                    coverEnd = o.optLong("e"),
                    sourceName = o.optString("src"),
                    songId = o.optString("songId"),
                    platform = o.optString("platform", "wy"),
                ).also { known[it.id] = it }
            }
        }.getOrDefault(emptyList())
    }

    fun initList() {
        if (tracks.isEmpty() && searchQuery.isBlank()) tracks = recentTracks
    }
    fun release() {
        scope.cancel()
        runCatching { player.release() }
        engine.release()
    }

    companion object {
        private const val CACHE_BYTES = 3L * 1024L * 1024L * 1024L
        @Volatile
        private var cacheInstance: SimpleCache? = null

        /** 同目录只能有一个 SimpleCache 实例，Activity 重建时复用，不随页面销毁释放。 */
        private fun sharedCache(context: Context): SimpleCache = synchronized(this) {
            cacheInstance ?: SimpleCache(
                File(context.cacheDir, "audio_lx"),
                LeastRecentlyUsedCacheEvictor(CACHE_BYTES)
            ).also { cacheInstance = it }
        }

        val EMPTY = Track(
            id = "empty",
            title = "未在播放",
            artist = "",
            album = "",
            durationMs = 0L,
            coverStart = 0xFFE8EAED,
            coverEnd = 0xFFD5D8DD,
            sourceName = "",
        )
    }
}

fun Long.asClock(): String {
    val total = (this / 1000).toInt().coerceAtLeast(0)
    return "%02d:%02d".format(total / 60, total % 60)
}
