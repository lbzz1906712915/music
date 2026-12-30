package com.lbzz.music.data

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.lbzz.music.playback.PlayerHolder
import com.lbzz.music.playback.TuningController
import com.lbzz.music.ui.theme.AppThemeChoice
import com.lbzz.music.ui.theme.AppThemeStore
import com.lbzz.guard.components.configureCoverCache
import com.lbzz.guard.components.deleteCoverCache
import com.lbzz.guard.components.preloadCovers
import com.lbzz.music.source.QuickJsEngine
import com.lbzz.music.source.ScriptSpec
import com.lbzz.music.source.SourceEngine
import com.lbzz.music.source.SourceLibrary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.lang.ref.WeakReference

/**
 * 应用状态：搜索结果、音源列表、真实播放器与 LX 解析都在这里。
 * 播放链路 = 喜欢的歌有整首离线文件就本地播，否则 LX 脚本按 320k/128k 降级解析 -> ExoPlayer 播放。
 * 喜欢即后台下载整首，只有下完的文件才会被当作缓存；上限 3GB，超了淘汰最久没听的。
 */
class AppState(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    // 列表渲染前预加载封面的尺寸：跟各列表行里 CoverImage 的取值落在同一档（见 CoverStore.bucket）
    private val coverRowPx = 110
    private val coverTilePx = 400
    private val coverAvatarPx = 64
    private val coverHeaderPx = 240
    /** 音源库：浏览远端监测清单、按需导入单个 .js。 */
    val library = SourceLibrary(context)
    private val prefs = context.getSharedPreferences("music_state", Context.MODE_PRIVATE)
    /** 引擎跑不起来的脚本：id 到原因，音源页顶部提示（多半是文件只下了一半）。 */
    var scriptIssues by mutableStateOf<Map<String, String>>(emptyMap())
        private set
    /** 音源脚本运行时只有 QuickJS 一套（WebView 版已下线，见 QuickJsEngine 的说明）。 */
    private var engine: SourceEngine = QuickJsEngine(context)
    private val known = linkedMapOf<String, Track>()
    /** 收藏歌曲的完整信息，重启后不用等联网也能认出歌名和封面。 */
    private val likedLibrary = linkedMapOf<String, Track>()

    /** 每首收藏歌的收藏时间（毫秒），列表按它倒序排，新收藏永远在前。 */
    private val likedAt = mutableMapOf<String, Long>()

    /** 喜欢的歌整首下载后落在这里，播放只认完整文件。 */
    private val offline = OfflineStore(context)
    private val plainSourceFactory = DefaultMediaSourceFactory(context)

    private val player = PlayerHolder.ensure(context)

    /** 本实例在进程里驱动播放器的身份；界面重建时旧实例要交还，不能再改播放器/落盘。 */
    private val ownerToken = Any()
    private var active = true
    private var tickerJob: Job? = null
    private var bootstrapJob: Job? = null
    /** 开机登录态校验；每日推荐、自动同步先等它出结果，免得拿失效 flag 误判。 */
    private var loginCheckJob: Job? = null
    @Volatile private var bootstrapReady = false
    private var autoStartQueued = false

    private data class BootData(
        val liked: Map<String, Track>,
        val likedAt: Map<String, Long>,
        val legacyOrder: List<String>,
        val recent: List<Track>,
        val catalog: SourceLibrary.Catalog?,
        val installed: Set<String>,
    )

    /** 播放器是全进程唯一的，监听器只在实例存活期间挂着，销毁/被接管时必须摘掉。 */
    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(state: Int) {
            if (state == Player.STATE_READY) {
                val d = player.duration
                val track = currentTrack
                // 拉到的流时长对不上（尤其是几十秒的试听/错歌片段）：判这次音源失败，走换源逻辑
                if (track != null && isDurationMismatch(d, track.durationMs)) {
                    Log.i(
                        TAG,
                        "source duration mismatch ${track.id} got=${d}ms expect=${track.durationMs}ms " +
                            "source=${lastSourceName ?: "-"} local=${playingLocalId == track.id}"
                    )
                    if (playingLocalId == track.id) {
                        playingLocalId = null
                        resolvedUrls.remove(track.id)
                        player.stop()
                        scope.launch {
                            withContext(Dispatchers.IO) { offline.delete(track.id) }
                            refreshCacheStats()
                            showToast("缓存音源时长不对，正在重新拉取")
                            playJob?.cancel()
                            playJob = scope.launch { resolveAndPlay(track) }
                        }
                        return
                    }
                    // 解析/换源还在跑：交给 awaitPlaybackStart 判失败并换下一家
                    if (playJob?.isActive == true) return
                    lastSourceId?.let { failedSources += it }
                    showToast("${lastSourceName ?: "音源"} 时长不对，换下一个音源")
                    resolvedUrls.remove(track.id)
                    player.stop()
                    playJob = scope.launch { resolveAndPlay(track) }
                    return
                }
                if (pendingSeekMs > 0L) {
                    val target = pendingSeekMs
                    pendingSeekMs = 0L
                    player.seekTo(target)
                    positionMs = target
                }
                if (d > 0) {
                    playerDurationMs = d
                    currentTrack?.let { t ->
                        if (t.durationMs <= 0L) updateKnown(t.copy(durationMs = d))
                    }
                }
            } else if (state == Player.STATE_ENDED) {
                onTrackEnded()
            } else if (state == Player.STATE_IDLE) {
                flushCleanup()
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                playing = true
                setPlayIntent(true)
                scheduleNextPrefetch()
            } else if (playJob?.isActive != true) {
                // 加载还没结束时不把“等待起播”的意图清掉，按钮保持暂停态
                playing = false
                // 暂停/切歌时落一次进度，替代原来暂停时也每 3 秒写盘的循环
                if (active && currentTrack != null) saveSession()
            }
        }

        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            attachTuning(audioSessionId)
        }

        override fun onPlayerError(error: PlaybackException) {
            val track = currentTrack ?: return
            // 本地文件放不出来：多半是残留的坏文件，删掉重下，别一直卡在这首。
            if (playingLocalId != null && playingLocalId == track.id) {
                playingLocalId = null
                scope.launch {
                    withContext(Dispatchers.IO) { offline.delete(track.id) }
                    refreshCacheStats()
                    showToast("本地缓存坏了，正在重新下载")
                    playJob?.cancel()
                    playJob = scope.launch { resolveAndPlay(track) }
                }
                return
            }
            // 解析/换源还在跑（resolveAndPlay 正在等这首歌出声）：换源由它的循环接着走。
            // 这里既不能 cancel 也不能标 failed——此刻 lastSourceName 可能已经换成下一家，
            // 立刻再 cancel 会把正在试的那家掐掉，表现就是“试到一半不再换源、直接停住”。
            if (playJob?.isActive == true) {
                Log.i(TAG, "player error during attempt, loop will switch: ${error.errorCodeName}")
                return
            }
            val src = lastSourceName ?: return
            val srcId = lastSourceId ?: sources.firstOrNull { it.name == src }?.id
            // 只在这一轮里跳过这家：一首歌放不出来不代表这条音源不可用
            if (srcId != null && srcId !in failedSources) failedSources += srcId
            showToast("${src} 播放失败，换下一个音源")
            playJob = scope.launch { resolveAndPlay(track) }
        }
    }

    var tracks by mutableStateOf<List<Track>>(emptyList())

    var albums by mutableStateOf<List<AlbumItem>>(emptyList())

    var showCharts by mutableStateOf(false)
        private set

    /** 网易云账号登录态（手机号验证码登录）。 */
    var loginNickname by mutableStateOf(prefs.getString("ne_nick", "").orEmpty())
        private set
    var loginAvatar by mutableStateOf(prefs.getString("ne_avatar", "").orEmpty())
        private set
    var accountUid by mutableStateOf(prefs.getString("ne_uid", "").orEmpty())
        private set

    /** 当天是否已经尝试过用账号换推荐，避免每次打开都打接口。 */
    private var remoteTriedFor = ""

    /** 歌词翻译开关：默认开，切换后记住。 */
    var lyricTranslation by mutableStateOf(prefs.getBoolean("lyric_translation", true))
        private set

    /** 打开 App 时自动播放：默认开；关掉后只恢复上次曲目和进度，不自己出声。 */
    var autoPlayOnOpen by mutableStateOf(prefs.getBoolean("auto_play_on_open", true))
        private set

    fun changeAutoPlayOnOpen(value: Boolean) {
        autoPlayOnOpen = value
        prefs.edit().putBoolean("auto_play_on_open", value).apply()
    }

    /** 主题三档：跟随 / 深色 / 浅色。跟随档按系统深浅实时落档。 */
    var themeChoice by mutableStateOf(AppThemeStore.choice(context))

    fun chooseTheme(value: AppThemeChoice) {
        themeChoice = value
        AppThemeStore.setChoice(context, value)
        // 组件库取色是全局状态，改完立刻生效，不用重建 Activity
        AppThemeStore.apply(context, value)
    }

    /** 全 App 字号倍率（设置里调，存缓存）。 */
    var fontScale by mutableStateOf(
        prefs.getFloat("font_scale", 1f).coerceIn(0.8f, 1.4f)
    )
        private set

    fun chooseFontScale(value: Float) {
        fontScale = value.coerceIn(0.8f, 1.4f)
        prefs.edit().putFloat("font_scale", fontScale).apply()
    }

    /** 歌词字号倍率，叠加在全局字号之上（设置里调，存缓存）。 */
    var lyricFontScale by mutableStateOf(
        prefs.getFloat("lyric_font_scale", 1f).coerceIn(0.8f, 1.6f)
    )
        private set

    fun chooseLyricFontScale(value: Float) {
        lyricFontScale = value.coerceIn(0.8f, 1.6f)
        prefs.edit().putFloat("lyric_font_scale", lyricFontScale).apply()
    }

    fun toggleLyricTranslation() {
        lyricTranslation = !lyricTranslation
        prefs.edit().putBoolean("lyric_translation", lyricTranslation).apply()
    }

    /** 上次崩溃的栈，启动时读出来给用户看，方便定位。 */
    var crashReport by mutableStateOf<String?>(null)
        private set

    fun clearCrashReport() {
        crashReport = null
    }

    /** 每日推荐没拿到时的说明文案，空列表时显示。 */
    var dailyError by mutableStateOf<String?>(null)
        private set

    /** 当前每日推荐是不是网易云账号给的（而不是本地算法）。 */
    var dailyFromAccount by mutableStateOf(prefs.getBoolean("daily_from_account", false))
        private set

    /** 收藏同步中的标记与上次结果，抽屉里直接显示，不用只看 toast。 */
    var syncingLikes by mutableStateOf(false)
        private set
    var syncSummary by mutableStateOf("")
        private set

    /** 上一次同步是否真的成功（自动同步失败时补一次用）。 */
    private var lastSyncOk = false

    /** 账号里“我喜欢的音乐”歌单 id，取消收藏同步时要用。 */
    private var accountLikedPlaylistId: String? = prefs.getString("ne_liked_pid", null)
    var showLogin by mutableStateOf(false)
        private set
    var loginSending by mutableStateOf(false)
        private set
    var loginBusy by mutableStateOf(false)
        private set
    var loginError by mutableStateOf<String?>(null)
        private set

    val loggedIn: Boolean get() = loginNickname.isNotBlank()

    /** 扫码登录状态。 */
    var qrKey by mutableStateOf<String?>(null)
        private set
    var qrStatus by mutableStateOf("")
        private set

    /** 轮询诊断：把最近一次返回码和次数显示出来，卡住时能看出来断在哪一环。 */
    var qrTrace by mutableStateOf("")
        private set

    private var qrJob: Job? = null

    /** 每日推荐：每天第一次打开后台算一次，当天复用缓存。 */
    var dailyTracks by mutableStateOf<List<Track>>(emptyList())
        private set
    var dailyLoading by mutableStateOf(false)
        private set
    var showDaily by mutableStateOf(false)
        private set
    var showAlbum by mutableStateOf(false)
        private set
    /** 关注的歌手：跟网易云账号同一份，取消关注会同步回去。 */
    var followedArtists by mutableStateOf<List<ArtistItem>>(emptyList())
        private set
    /** 当前搜索词搜到的歌手：结果页第一条展示，右侧带关注按钮。 */
    var searchedArtists by mutableStateOf<List<ArtistItem>>(emptyList())
        private set
    private var artistsFor = ""
    private var artistsJob: Job? = null
    var artistsLoading by mutableStateOf(false)
        private set
    /** 关注歌手没取到时的原因：界面据此区分「真没关注」和「接口没回来」。 */
    var artistsError by mutableStateOf<String?>(null)
        private set
    /** 网易云把我们的 cookie 判成未登录：登录失效，界面要提示重新登录。 */
    var loginExpired by mutableStateOf(false)
        private set
    private var artistsLoadedFor: String? = null
    var albumDetail by mutableStateOf<AlbumDetail?>(null)
        private set
    var albumLoading by mutableStateOf(false)
        private set
    var sources by mutableStateOf(ordered(sourceEntries(engine.scripts)))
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

    /** 用户想不想放：加载中点了暂停就记成 false，等地址解析完也不自动出声。 */
    private var playIntent = prefs.getBoolean("play_intent", true)

    private fun setPlayIntent(value: Boolean) {
        playIntent = value
        prefs.edit().putBoolean("play_intent", value).apply()
    }

    /** 恢复会话时只准备不出声：运行态改成暂停，但不动上次存下的播放意图。 */
    private fun holdPaused(savedIntent: Boolean) {
        playIntent = false
        playing = false
        prefs.edit().putBoolean("play_intent", savedIntent).apply()
        runCatching { PlayerHolder.fadeOutPause(player) }
    }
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
    /** 收藏抽屉正在备封面，备齐才把列表交给界面。 */
    var likedLoading by mutableStateOf(false)
        private set

    /** 打开收藏抽屉：列表立即出，封面后台异步补（缓存命中的封面本来就会立即显示）。 */
    fun openLiked() {
        showLiked = true
        likedLoading = false
        prefetchCovers(likedTracks.map { it.coverUrl }, coverRowPx)
    }

    /** 封面预取只做后台增强，不阻塞列表/搜索/榜单的正文展示。 */
    private fun prefetchCovers(urls: List<String>, px: Int) {
        val clean = urls.filter { it.isNotBlank() }.distinct()
        if (clean.isEmpty()) return
        scope.launch { preloadCovers(clean, px) }
    }
    var showQueue by mutableStateOf(false)
        private set

    /** 评论（只读）：热评 + 分页加载的普通评论，跟着当前歌曲走。 */
    var showComments by mutableStateOf(false)
        private set
    var commentsLoading by mutableStateOf(false)
        private set
    var comments by mutableStateOf<List<CommentItem>>(emptyList())
        private set
    var hotComments by mutableStateOf<List<CommentItem>>(emptyList())
        private set
    var commentTotal by mutableStateOf(0)
        private set

    /** 播放页评论图标上的数量（万+/亿+ 由界面格式化）。 */
    /** 当前歌曲的红心（收藏）数，登录后才有，拿不到就是 0。 */
    var songLikeCount by mutableStateOf(0)
        private set

    var commentBadge by mutableStateOf(0)
        private set

    /** 封面页轮播用的热评（播放时预取）。 */
    var coverComments by mutableStateOf<List<CommentItem>>(emptyList())
        private set
    var commentsError by mutableStateOf<String?>(null)
        private set
    private var commentSongId = ""
    private var commentOffset = 0
    private var commentsHasMore = false
    private var commentJob: Job? = null
    var showSettings by mutableStateOf(false)
    /** 音源库（全屏，含已导入音源折叠栏与全量清单）。 */
    var showLibrary by mutableStateOf(false)
    var showRanking by mutableStateOf(false)
        private set
    var toast by mutableStateOf<String?>(null)

    /**
     * 有抽屉/浮层展开时，底下那两页不能再左右翻。
     * 否则在抽屉上滑一下就把页面翻走，抽屉还留着，接着上下滑又像被卡死。
     */
    val panelOpen: Boolean
        get() = showQueue || showSettings || showLogin || showRanking || showDaily ||
            showCharts || showAlbum || showLiked || showComments || showLibrary

    var rankings by mutableStateOf<List<RankItem>>(emptyList())
        private set
    var rankingLoading by mutableStateOf(false)
        private set
    var rankTitle by mutableStateOf("")
        private set
    var rankCover by mutableStateOf("")
        private set
    var rankTracks by mutableStateOf<List<Track>>(emptyList())
        private set
    var rankLoading by mutableStateOf(false)
        private set

    var fixedCacheSongs by mutableIntStateOf(0)
        private set
    var fixedCacheBytes by mutableLongStateOf(0L)
        private set
    var clearableCacheSongs by mutableIntStateOf(0)
        private set
    var clearableCacheBytes by mutableLongStateOf(0L)
        private set
    var cacheSongs by mutableIntStateOf(0)
        private set
    var cacheBytes by mutableLongStateOf(0L)
        private set
    var cacheScanning by mutableStateOf(false)
        private set

    var importing by mutableStateOf(false)
        private set

    val cacheLimitBytes: Long get() = 3L * 1024L * 1024L * 1024L

    var checkingUpdate by mutableStateOf(false)
    var updateLabel by mutableStateOf<String?>(null)

    var engineReady by mutableStateOf(false)
        private set

    var likedIds by mutableStateOf(prefs.getStringSet("liked", emptySet())?.toSet() ?: emptySet())
        private set

    /** 播放模式跟网易云一致：列表循环 / 随机播放 / 单曲循环，记忆在本地。 */
    var playMode by mutableStateOf(PlayMode.fromKey(prefs.getString("play_mode", null)))
        private set

    private var recentTracks: List<Track> = emptyList()
    private var searchJob: Job? = null
    private var playJob: Job? = null
    private var failedSources = mutableSetOf<String>()
    /** 取消收藏时正在播放的歌不能立刻删缓存，等切歌或播完再清理。 */
    private val pendingCleanup = mutableSetOf<String>()
    /** 最近一次解析出的播放地址，改成下载整首时复用，不用再问音源。 */
    private val resolvedUrls = mutableMapOf<String, String>()
    private val downloadJobs = mutableMapOf<String, Job>()
    /** 批量导入时别把几十个下载同时甩出去，两条并发慢慢来。 */
    private val downloadSlots = Semaphore(2)
    /** 正在跑本地文件的歌，播放失败时要删掉重下。 */
    private var playingLocalId: String? = null
    /** 冷启动恢复上次进度：等播放器 ready 再 seek。 */
    private var pendingSeekMs = 0L

    /** 本次播放已经报过一次（play 或 playend），避免暂停/切歌时重复上报。 */
    private var reportDone = false
    /** 本次播放已经报过 playend。 */
    private var reportComplete = false
    /** 本首实际在响的累计时长（不含拖动跳过的进度），用来判断是否够 30 秒。 */
    private var listenedMs = 0L
    /** 刚才那条流是不是被播放器明确报错（不是单纯缓冲慢）：报错的地址不值得再宽限重试。 */
    private var lastAttemptErrored = false
    /** 刚才那条流是不是因为时长对不上被判失败：这家音源本轮不再重试。 */
    private var lastAttemptBadDuration = false
    /** 最近一次尝试的音源 id（含网易云直连），时长不对/报错时把它记进本轮跳过名单。 */
    private var lastSourceId: String? = null

    val current: Track get() = currentTrack ?: EMPTY

    val durationMs: Long
        get() = playerDurationMs.takeIf { it > 0L } ?: currentTrack?.durationMs ?: 0L

    val likedTracks: List<Track>
        get() = likedIds
            .mapNotNull { likedLibrary[it] ?: known[it] }
            .sortedWith(compareByDescending<Track> { likedAt[it.id] ?: 0L }.thenBy { it.id })

    val visibleTracks: List<Track> get() = tracks

    val activeSource: AudioSource?
        get() = sources.firstOrNull { it.enabled && it.available && it.failCount < 3 }

    val enabledCount: Int get() = sources.count { it.enabled }
    val availableCount: Int get() = sources.count { it.available }

    // ---- 音源库：远端监测清单 + 按需导入 ----

    /** 清单快照：优先落盘的联网结果，没有就用随包内置的那份；冷启动异步载入。 */
    var libraryCatalog by mutableStateOf<SourceLibrary.Catalog?>(null)
        private set
    var libraryRefreshing by mutableStateOf(false)
        private set

    /** 正在下载的条目 id；同一时间只放一个，避免把站点打爆。 */
    var libraryBusy by mutableStateOf<String?>(null)
        private set
    var libraryError by mutableStateOf<String?>(null)
        private set

    /** 子页面里的筛选：null 表示全部渠道。 */
    var libraryChannel by mutableStateOf<String?>(null)
    var libraryQuery by mutableStateOf("")

    /** 已导入脚本的条目 id，界面据此画「移除 / 使用中」。 */
    var libraryInstalled by mutableStateOf<Set<String>>(emptySet())
        private set

    val libraryEntries: List<SourceLibrary.Entry>
        get() {
            val q = libraryQuery.trim()
            return libraryCatalog?.entries.orEmpty().filter { entry ->
                val ch = libraryChannel
                val byChannel = ch == null || entry.platforms.any { it.key == ch && it.ok }
                val byQuery = q.isBlank() || entry.title.contains(q, true) ||
                    entry.name.contains(q, true) || entry.description.contains(q, true) ||
                    (entry.author?.contains(q, true) == true)
                byChannel && byQuery
            }
        }

    /** 从 GitHub 拉最新音源库并整份落盘；失败保留旧快照。announce = 按钮点的，给结果提示。 */
    suspend fun updateLibrary(announce: Boolean = false) {
        if (libraryRefreshing) return
        libraryRefreshing = true
        libraryError = null
        val fresh = withContext(Dispatchers.IO) { library.update() }
        libraryRefreshing = false
        if (fresh != null) {
            libraryCatalog = fresh
            if (announce) showToast("音源库已更新，共 ${fresh.entries.size} 条")
        } else {
            libraryError = "更新失败，仍在用上次的数据"
            if (announce) showToast(libraryError ?: "更新失败")
        }
    }

    /** 导入：下载脚本 → 登记 → 直接把新源挂进引擎，不用重启。 */
    suspend fun installLibrarySource(entry: SourceLibrary.Entry) {
        if (libraryBusy != null) return
        libraryBusy = entry.id
        val ok = withContext(Dispatchers.IO) {
            runCatching { library.install(entry) }.onFailure {
                libraryError = it.message ?: "导入失败"
            }.isSuccess
        }
        libraryBusy = null
        if (!ok) {
            showToast(libraryError ?: "导入失败")
            return
        }
        libraryInstalled = library.installed().map { it.id }.toSet()
        engine.addScripts(library.engineScripts())
        syncSources()
        showToast("已导入「${entry.title}」，正在加载")
    }

    fun removeLibrarySource(entryId: String) {
        val title = library.installed().firstOrNull { it.id == entryId }?.title
            ?: libraryCatalog?.entries?.firstOrNull { it.id == entryId }?.title
            ?: entryId
        runCatching { library.uninstall(entryId) }
        libraryInstalled = library.installed().map { it.id }.toSet()
        // 引擎里的 iframe 就地摘掉，脚本清单、能力缓存一起清，不用等重启
        engine.removeScript("lib_$entryId")
        syncSources()
        showToast("已移除「$title」")
    }

    private fun sourceEntries(specs: List<ScriptSpec>): List<AudioSource> {
        val disabled = prefs.getStringSet("disabled_sources", emptySet()).orEmpty()
        return specs.map { spec ->
            AudioSource(
                id = spec.id,
                name = spec.name,
                version = spec.version,
                note = spec.note,
                // 关掉的音源记在本地，下次打开还是关的
                enabled = spec.id !in disabled,
                available = false,
                platforms = emptyList(),
                qualities = emptyList(),
            )
        }
    }

    /** 导入/移除后把音源列表对齐引擎清单，已测过的结果尽量留着。 */
    private fun syncSources() {
        val existing = sources.associateBy { it.id }
        sources = ordered(
            engine.scripts.map { spec ->
                existing[spec.id] ?: sourceEntries(listOf(spec)).first()
            }
        )
    }

    init {
        // 先把本地存着的收藏曲目铺进 known，“我喜欢的音乐”才有名字和封面。
        configureCoverCache(context)
        prefs.getString("last_crash", null)?.takeIf { it.isNotBlank() }?.let {
            crashReport = it
            prefs.edit().remove("last_crash").apply()
        }
        prefs.getString("ne_cookie", null)?.takeIf { it.isNotBlank() }?.let { SearchApi.cookie = it }
        // 真机上要一眼看出这台设备到底登录没登录：cookie 长度、昵称、uid
        android.util.Log.i(
            "AppState",
            "init cookieLen=${SearchApi.cookie.length} nick=$loginNickname uid=$accountUid"
        )
        // 存着的 cookie 可能已经失效：开机就验一次账号，失效直接弹登录并提示
        if (SearchApi.cookie.isBlank()) {
            // 只剩昵称没有 cookie 的脏状态不能显示成已登录
            if (loginNickname.isNotBlank()) clearLoginState()
        } else {
            loginCheckJob = scope.launch { verifyLoginOnLaunch() }
        }
        val deviceId = prefs.getString("ne_device", null) ?: java.util.UUID.randomUUID().toString().also {
            prefs.edit().putString("ne_device", it).apply()
        }
        SearchApi.deviceId = deviceId
        startEngine()
        // 收藏库、最近播放、音源目录、已安装清单都在 IO 解析，解析完回主线程落状态；
        // 冷启动首帧不再卡在 JSON/磁盘 I/O 上。
        bootstrapJob = scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                BootData(
                    liked = loadLikedLibrary(),
                    likedAt = loadLikedAt(),
                    legacyOrder = prefs.getString("liked_order", null)
                        ?.split("|")
                        ?.filter { it.isNotBlank() }
                        .orEmpty(),
                    recent = loadRecent(),
                    catalog = library.catalog(),
                    installed = library.installed().map { it.id }.toSet(),
                )
            }
            likedLibrary.putAll(loaded.liked)
            likedLibrary.forEach { (id, track) -> known[id] = track }
            likedAt.clear()
            likedAt.putAll(loaded.likedAt.filterKeys { it in likedIds })
            if (likedAt.isEmpty()) {
                // 老版本没存收藏时间：原来保存的顺序就是新→旧，按位置补出时间保持顺序不乱跳；
                // 没有顺序记录时，收藏库里的先后是旧→新，倒过来即新→旧。
                fillMissingLikedAt(
                    loaded.legacyOrder.ifEmpty { likedLibrary.keys.filter { it in likedIds }.reversed() }
                )
                prefs.edit().remove("liked_order").apply()
            }
            fillMissingLikedAt(likedIds.toList())
            saveLikedAt()
            // 清掉没有歌曲信息的收藏 id，避免角标数量比列表多
            val ghostIds = likedIds.filter { it !in likedLibrary && it !in known }
            if (ghostIds.isNotEmpty()) {
                likedIds = likedIds - ghostIds.toSet()
                prefs.edit().putStringSet("liked", likedIds).apply()
            }
            recentTracks = loaded.recent
            recentTracks.forEach { known[it.id] = it }
            libraryCatalog = loaded.catalog
            libraryInstalled = loaded.installed
            bootstrapReady = true
            if (engineReady && tracks.isEmpty() && searchQuery.isBlank()) tracks = recentTracks
        }
        runCatching { attachTuning(player.audioSessionId) }
        // 同一进程里已经有界面实例在驱动播放器：先让它交还控制权并停掉落盘循环。
        // 否则两份状态各自监听同一个播放器、各自写 last_track，通知栏点回来就会显示成另一首。
        activeState?.get()?.deactivate()
        activeState = WeakReference(this)
        PlayerHolder.claim(ownerToken)
        PlayerHolder.onPrev = { playPrev() }
        PlayerHolder.onNext = { playNext() }
        PlayerHolder.onToggle = { togglePlayOrResume() }
        PlayerHolder.isLiked = { currentTrack?.let { it.id in likedIds } ?: false }
        PlayerHolder.onToggleLike = { toggleLike() }
        player.addListener(playerListener)
        tickerJob = scope.launch {
            var tick = 0
            var lastTickAt = SystemClock.elapsedRealtime()
            while (true) {
                val now = SystemClock.elapsedRealtime()
                val dt = (now - lastTickAt).coerceIn(0L, 1_000L)
                lastTickAt = now
                if (player.isPlaying && active) {
                    positionMs = player.currentPosition
                    listenedMs += dt
                    // 听到 30 秒就先报一次 play：中途暂停、杀进程也不会白听
                    if (listenedMs >= 30_000L) {
                        reportPlayback(currentTrack, positionMs, completed = false)
                    }
                }
                tick++
                if (tick % 6 == 0 && active && player.isPlaying) saveSession()
                delay(500)
            }
        }
        // 旧版歌词缓存没有翻译字段，升级后清一次让它们重新拉带翻译的版本
        if (!prefs.getBoolean("lyric_trans_v1", false)) {
            scope.launch(Dispatchers.IO) {
                runCatching {
                    File(context.filesDir, "lyrics").listFiles()?.forEach { it.delete() }
                }
                prefs.edit().putBoolean("lyric_trans_v1", true).apply()
            }
        }
        // 清掉非收藏歌曲的歌词/评论缓存，缓存只留“我喜欢的音乐”
        scope.launch(Dispatchers.IO) {
            val keep = likedTracks.map { it.songId }.filter { it.isNotBlank() }.toSet()
            runCatching {
                File(context.filesDir, "lyrics").listFiles()?.forEach { f ->
                    if (f.nameWithoutExtension !in keep) f.delete()
                }
            }
            runCatching {
                File(context.filesDir, "comments").listFiles()?.forEach { f ->
                    if (f.nameWithoutExtension !in keep) f.delete()
                }
            }
        }
        // 旧版本用的是 ExoPlayer 边播边写缓存，目录里都是半截文件；启动清一次回收空间。
        scope.launch(Dispatchers.IO) {
            runCatching { File(context.cacheDir, "audio_lx").deleteRecursively() }
            runCatching {
                offline.ensureDir().listFiles()
                    ?.filter { it.name.endsWith(".part") }
                    ?.forEach { it.delete() }
            }
        }
        scope.launch {
            engine.awaitLoaded()
            bootstrapJob?.join()
            engineReady = true
            initList()
            // 上次留下的最近播放和收藏没有封面，启动后补一次并写回本地。
            val need = (recentTracks + likedTracks).filter { it.coverUrl.isBlank() }.map { it.songId }
            if (need.isNotEmpty()) {
                fillCovers(need)
                saveRecent()
            }
        }
    }

    /**
     * 挂上回调并启动引擎。
     */
    private fun startEngine() {
        engine.onScriptError = { id, msg ->
            scriptIssues = scriptIssues + (id to msg)
            repairScript(id)
        }
        engine.onCaps = { caps ->
            engineReady = true
            // 能上报能力的脚本就是跑起来了：把它的失败提示撤掉
            if (scriptIssues.isNotEmpty()) scriptIssues = scriptIssues.filterKeys { it !in caps.keys }
            // 能力是逐个脚本回上来的：导入的脚本晚于内置脚本加载，
            // 所以每次都要按 engine.scripts 对齐一遍，不能只 map 已有的那几条。
            val known = sources.associateBy { it.id }
            sources = ordered(
                engine.scripts.map { spec ->
                    val src = known[spec.id] ?: sourceEntries(listOf(spec)).first()
                    val cap = caps[spec.id] ?: return@map src
                    src.copy(
                        available = cap.sources.isNotEmpty(),
                        platforms = cap.sources.map { it.uppercase() },
                        qualities = cap.qualities.map { it.replace("k", "K") },
                    )
                }
            )
        }
        engine.start()
        // 音源库导入过的脚本随引擎一起加载（清单里带 lib_ 前缀，和内置脚本并存）；
        // sources 是在属性初始化时按（当时为空的）engine.scripts 生成的，这里必须重新对齐一次，
        // 否则冷启动后音源管理页永远是空列表，导入过的音源要等下次导入才看得见。
        runCatching { engine.addScripts(library.engineScripts()) }
        syncSources()
    }

    /** 本次会话已自动重下过的脚本，避免解析失败时反复下载。 */
    private val repairedScripts = mutableSetOf<String>()

    /**
     * 引擎跑不起来某份脚本时自动重下一次。
     *
     * 监测站经常在传脚本时断流，[SourceLibrary] 现在会按 Content-Length 校验，
     * 但用户机器上已有的旧文件可能只下了半截：这里补一次重下，成功后立刻换进引擎。
     */
    private fun repairScript(engineId: String) {
        if (!engineId.startsWith("lib_")) return
        val raw = engineId.removePrefix("lib_")
        if (!repairedScripts.add(raw)) return
        val entry = library.catalog()?.entries?.firstOrNull { it.id == raw } ?: return
        scope.launch {
            val spec = withContext(Dispatchers.IO) {
                runCatching {
                    library.install(entry)
                    library.engineScripts().firstOrNull { it.id == engineId }
                }.onFailure {
                    Log.w("AppState", "repair $raw failed: ${it.message}")
                }.getOrNull()
            } ?: return@launch
            engine.removeScript(engineId)
            engine.addScripts(listOf(spec))
            scriptIssues = scriptIssues - engineId
        }
    }

    fun openPlayer() {
        if (currentTrack != null) showPlayer = true
    }

    fun closePlayer() {
        showPlayer = false
    }

    /** 输入只更新关键词，不发起请求；真正搜索由回车/搜索按钮触发。 */
    fun onQueryChange(value: String) {
        searchQuery = value
        searchError = null
        if (value.isBlank()) {
            searchJob?.cancel()
            albumsJob?.cancel()
            artistsJob?.cancel()
            searching = false
            albumsLoading = false
            tracks = recentTracks
            albums = emptyList()
            albumsFor = ""
            searchedArtists = emptyList()
            artistsFor = ""
        }
    }

    /** 系统返回用：有搜索内容时先退回首页推荐，别把这一步当成退出 App。 */
    fun cancelSearch() {
        searchJob?.cancel()
        searching = false
        onQueryChange("")
    }

    fun submitSearch() {
        val value = searchQuery.trim()
        if (value.isBlank()) return
        closeAllSheets()
        searchJob?.cancel()
        albumsJob?.cancel()
        artistsJob?.cancel()
        albumsLoading = false
        tracks = emptyList()
        albums = emptyList()
        albumsFor = ""
        searchedArtists = emptyList()
        artistsFor = value
        searchError = null
        artistsJob = scope.launch {
            val list = withContext(Dispatchers.IO) {
                runCatching { SearchApi.artists(value) }.getOrDefault(emptyList())
            }
            prefetchCovers(list.map { it.avatarUrl }, 200)
            if (searchQuery == value) searchedArtists = list
        }
        searchJob = scope.launch {
            searching = true
            val result = withContext(Dispatchers.IO) {
                runCatching { SearchApi.search(value) }
            }
            if (searchQuery != value) {
                searching = false
                return@launch
            }
            if (SearchApi.coolingDown) {
                searching = false
                searchError = "请求太频繁，等 3 分钟再试"
                return@launch
            }
            result.onSuccess { list ->
                // 封面先补齐、再一次性交给界面：列表出来时不再一张张慢慢冒
                val patched = withDetails(list)
                prefetchCovers(patched.map { it.coverUrl }, coverRowPx)
                if (searchQuery != value) {
                    searching = false
                    return@launch
                }
                patched.forEach { known[it.id] = it }
                tracks = patched
                searching = false
                if (patched.isEmpty()) searchError = "没有找到“$value”"
            }.onFailure {
                searching = false
                searchError = if (SearchApi.coolingDown) "请求太频繁，等 3 分钟再试" else "搜索失败，检查网络后重试"
            }
        }
    }

    private var coverCommentsFor = ""

    /** 下一首预取的评论总数：切过去时先显示角标，不等评论接口回来。 */
    private val prefetchedCommentCounts = mutableMapOf<String, Int>()

    /** 封面页/评论面板需要时才拉热评；拿到后连总数一起落盘，之后直接读缓存。 */
    fun ensureCoverComments() {
        val track = currentTrack ?: return
        if (track.songId.isBlank()) return
        val prefetched = prefetchedCommentCounts[track.songId]
        if (prefetched != null && prefetched > 0 && commentBadge <= 0) commentBadge = prefetched
        if (track.songId == coverCommentsFor && (coverComments.isNotEmpty() || commentBadge > 0)) return
        coverCommentsFor = track.songId
        scope.launch {
            val cached = withContext(Dispatchers.IO) { readCommentCache(track.songId) }
            if (currentTrack?.songId != track.songId) return@launch
            if (cached != null) {
                commentBadge = cached.first
                coverComments = cached.second
                if (cached.first > 0) prefetchedCommentCounts[track.songId] = cached.first
                return@launch
            }
            if (SearchApi.coolingDown) return@launch
            val page = withContext(Dispatchers.IO) {
                runCatching { SearchApi.comments(track.songId, limit = 20, offset = 0) }.getOrNull()
            } ?: return@launch
            if (currentTrack?.songId != track.songId) return@launch
            val hot = page.hot.ifEmpty { page.items }
            commentBadge = page.total
            coverComments = hot
            if (page.total > 0) prefetchedCommentCounts[track.songId] = page.total
            if (track.id in likedIds) {
                withContext(Dispatchers.IO) { writeCommentCache(track.songId, page.total, hot) }
            }
        }
    }

    private fun commentCacheFile(songId: String): File {
        val dir = File(context.filesDir, "comments")
        if (!dir.exists()) dir.mkdirs()
        return File(dir, songId + ".json")
    }

    private fun readCommentCache(songId: String): Pair<Int, List<CommentItem>>? {
        return runCatching {
            val file = commentCacheFile(songId)
            if (!file.isFile) return null
            val root = JSONObject(file.readText())
            val arr = root.optJSONArray("hot") ?: JSONArray()
            val hot = (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                CommentItem(
                    id = o.optLong("id"),
                    nickname = o.optString("nick"),
                    avatarUrl = o.optString("avatar"),
                    content = o.optString("content"),
                    likedCount = o.optInt("liked"),
                    timeMs = o.optLong("time"),
                )
            }
            if (hot.isEmpty()) return null
            root.optInt("total") to hot
        }.getOrNull()
    }

    private fun writeCommentCache(songId: String, total: Int, hot: List<CommentItem>) {
        runCatching {
            val arr = JSONArray()
            hot.forEach { c ->
                arr.put(
                    JSONObject()
                        .put("id", c.id)
                        .put("nick", c.nickname)
                        .put("avatar", c.avatarUrl)
                        .put("content", c.content)
                        .put("liked", c.likedCount)
                        .put("time", c.timeMs)
                )
            }
            commentCacheFile(songId).writeText(
                JSONObject().put("total", total).put("hot", arr).toString()
            )
        }
    }

    fun openLogin() {
        showLogin = true
        loginError = null
    }

    fun closeLogin() {
        showLogin = false
        loginError = null
        stopQrLogin()
    }

    private fun applyAccountInfo(info: SearchApi.AccountInfo) {
        // 账号信息能取到，说明 cookie 是活的：清掉「登录失效」标记
        SearchApi.authFailed = false
        loginExpired = false
        if (info.nickname.isNotBlank()) loginNickname = info.nickname
        if (info.avatar.isNotBlank()) loginAvatar = info.avatar
        if (info.uid.isNotBlank()) accountUid = info.uid
        prefs.edit()
            .putString("ne_nick", loginNickname)
            .putString("ne_avatar", loginAvatar)
            .putString("ne_uid", accountUid)
            .apply()
    }

    /** 开机登录态校验：有效就补账号信息，明确失效就标记并提示，网络不通不误判。 */
    private suspend fun verifyLoginOnLaunch() {
        val cookieAtStart = SearchApi.cookie
        val check = withContext(Dispatchers.IO) {
            runCatching { SearchApi.checkAccount() }.getOrElse { SearchApi.AccountCheck.Unreachable }
        }
        // 校验途中用户已经重新登录/退出：旧 cookie 的结果作废，不能反手把新登录判失效
        if (cookieAtStart != SearchApi.cookie) return
        Log.i(TAG, "startup login check=$check")
        when (check) {
            is SearchApi.AccountCheck.LoggedIn -> applyAccountInfo(check.info)
            SearchApi.AccountCheck.NotLoggedIn -> markLoginExpired(prompt = true)
            SearchApi.AccountCheck.Unreachable -> Unit
        }
    }

    /** 登录失效：落标记，必要时弹登录框并提示重新登录。 */
    private fun markLoginExpired(prompt: Boolean) {
        SearchApi.authFailed = true
        loginExpired = true
        syncSummary = "同步失败：网易云登录已失效，重新登录"
        lastSyncOk = false
        Log.i(TAG, "login expired prompt=$prompt headless=$headless")
        if (prompt) {
            showToast("网易云登录已失效，请重新登录")
            if (!headless) openLogin()
        }
    }

    /** 清掉本地登录态（不动 WebView cookie）。 */
    private fun clearLoginState() {
        SearchApi.cookie = ""
        SearchApi.authFailed = false
        loginNickname = ""
        loginAvatar = ""
        accountUid = ""
        loginExpired = false
        prefs.edit()
            .remove("ne_cookie")
            .remove("ne_nick")
            .remove("ne_avatar")
            .remove("ne_uid")
            .apply()
    }

    /**
     * 跟网易云账号“我喜欢的音乐”对账，双向同步，两边设备才对得齐：
     * - 云端有、本地没有 → 加进本地；
     * - 本地有、云端没有，且这台设备从没传上去过（新收藏、导入的歌单）→ 补传云端；
     * - 本地有、云端没有，但之前确认传上去过（另一台设备取消了）→ 本地也删掉。
     * 只有账号列表真的拉到内容才做删除，网络失败不会误删本地收藏。
     */
    fun syncLikedFromAccount(silent: Boolean = false): Job? {
        if (SearchApi.cookie.isBlank()) {
            syncSummary = "同步失败：没登录网易云"
            lastSyncOk = false
            if (!silent) showToast("先登录网易云")
            return null
        }
        if (loginExpired || SearchApi.authFailed) {
            // 失效的 cookie 不能再去同步：不动本地收藏，只提示重新登录
            loginExpired = true
            syncSummary = "同步失败：网易云登录已失效，重新登录"
            lastSyncOk = false
            if (!silent) showToast("网易云登录已失效，重新登录")
            return null
        }
        if (syncingLikes) return null
        syncingLikes = true
        lastSyncOk = false
        if (!silent) showToast("正在同步网易云收藏…")
        return scope.launch {
            // 收藏列表匿名也可能读得到公开歌单，凭它判断不了 cookie 死活；
            // 先用账号接口验一次登录，顺便补上老版本没存的 uid。
            val check = withContext(Dispatchers.IO) {
                runCatching { SearchApi.checkAccount() }.getOrElse { SearchApi.AccountCheck.Unreachable }
            }
            if (check !is SearchApi.AccountCheck.LoggedIn) {
                syncingLikes = false
                if (check is SearchApi.AccountCheck.NotLoggedIn) {
                    markLoginExpired(prompt = !silent)
                } else {
                    syncSummary = "同步失败：没连上网易云，稍后再试"
                    if (!silent) showToast(syncSummary)
                }
                return@launch
            }
            applyAccountInfo(check.info)
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val pid = SearchApi.likedPlaylistId(accountUid)
                    if (pid != null) {
                        accountLikedPlaylistId = pid
                        prefs.edit().putString("ne_liked_pid", pid).apply()
                    }
                    SearchApi.likedSongs(accountUid)
                }.getOrDefault(emptyList())
            }
            syncingLikes = false
            if (SearchApi.authFailed) {
                loginExpired = true
                syncSummary = "同步失败：网易云登录已失效，重新登录"
                if (!silent) showToast(syncSummary)
                return@launch
            }
            if (result.isEmpty()) {
                if (!silent) {
                    syncSummary = "同步失败：没拉到网易云收藏，稍后再试"
                    showToast(syncSummary)
                }
                return@launch
            }
            val ids = likedIds.toMutableSet()
            result.forEach { entry ->
                val track = entry.track
                known[track.id] = track
                ids.add(track.id)
                likedLibrary[track.id] = track
                // 收藏时间以云端加歌时间为准，跨设备/重装后顺序才对；云端没给时间才保留本地的
                if (entry.addedAt > 0L) likedAt[track.id] = entry.addedAt
            }
            val accountIds = result.map { it.track.id }.toSet()
            // 上次同步时确认在云端的 id；用它区分“别处删了”和“本地新加的”。
            val cloudKnown = prefs.getStringSet("liked_synced", emptySet())?.toSet() ?: emptySet()
            val localOnly = ids.filter { it !in accountIds }
            val goneElsewhere = localOnly.filter { it in cloudKnown }
            val toUpload = localOnly.filter { it !in cloudKnown }
                .mapNotNull { likedLibrary[it] ?: known[it] }
                .filter { it.songId.isNotBlank() }

            goneElsewhere.forEach { id ->
                if (ids.remove(id)) {
                    likedLibrary.remove(id)
                    likedAt.remove(id)
                    forgetLikedFiles(id)
                }
            }
            val uploadedIds = mutableSetOf<String>()
            var uploadFailed = 0
            toUpload.forEach { track ->
                val error = withContext(Dispatchers.IO) {
                    runCatching { SearchApi.setSongLike(track.songId, true, accountLikedPlaylistId) }
                        .getOrElse { "异常" }
                }
                if (error == null) uploadedIds.add(track.id) else uploadFailed++
            }
            likedIds = ids
            // 云端没给加歌时间的，按云端列表顺序（新→旧）补时间，排在已有时间之后
            fillMissingLikedAt(result.map { it.track.id })
            prefs.edit().putStringSet("liked", likedIds).apply()
            saveLikedAt()
            saveLikedLibrary()
            prefs.edit().putStringSet("liked_synced", accountIds + uploadedIds).apply()
            // 收藏能不能写上网易云是同步成没成的判据：写全被拒时不能报“已同步完成”
            when {
                SearchApi.authFailed -> {
                    loginExpired = true
                    lastSyncOk = false
                    syncSummary = "同步失败：网易云登录已失效，重新登录"
                }
                uploadFailed > 0 -> {
                    lastSyncOk = false
                    syncSummary = "同步失败：$uploadFailed 首收藏没传上网易云"
                }
                else -> {
                    lastSyncOk = true
                    syncSummary = "已同步完成"
                }
            }
            if (lastSyncOk) prefs.edit().putString("ne_sync_summary", syncSummary).apply()
            if (!silent) showToast(syncSummary)
        }
    }

    /**
     * 每次打开软件自动对账一次：网络刚起来时可能打不通，隔几秒补一次；
     * 补完还失败就等下回打开，不打扰用户。
     */
    fun autoSyncOnLaunch() {
        if (!loggedIn) return
        scope.launch {
            delay(1_500)
            loginCheckJob?.join()
            if (!loggedIn || loginExpired) return@launch
            val first = syncLikedFromAccount(silent = true) ?: return@launch
            first.join()
            if (!lastSyncOk) {
                delay(6_000)
                loginCheckJob?.join()
                if (loginExpired) return@launch
                syncLikedFromAccount(silent = true)?.join()
            }
        }
    }

    /** 网页登录：WebView 里登好之后，从 CookieManager 抓 MUSIC_U。 */
    fun adoptWebCookie(): Boolean {
        // 失效重登时 loginNickname 还在，不能因为 loggedIn=true 就跳过抓新 cookie
        val raw = runCatching {
            android.webkit.CookieManager.getInstance().getCookie("https://music.163.com")
        }.getOrNull().orEmpty()
        val musicU = Regex("MUSIC_U=([^;]+)").find(raw)?.groupValues?.get(1).orEmpty()
        if (musicU.isBlank()) return false
        val csrf = Regex("__csrf=([^;]+)").find(raw)?.groupValues?.get(1).orEmpty()
        SearchApi.cookie = buildString {
            append("MUSIC_U=").append(musicU)
            if (csrf.isNotBlank()) append("; __csrf=").append(csrf)
        }
        prefs.edit().putString("ne_cookie", SearchApi.cookie).apply()
        // 换了新 cookie：之前记下的失效标记不能留着，否则同步会被自己挡住
        SearchApi.authFailed = false
        loginExpired = false
        loginNickname = prefs.getString("ne_nick", "").orEmpty().ifBlank { "网易云用户" }
        loginAvatar = prefs.getString("ne_avatar", "").orEmpty()
        runCatching { android.webkit.CookieManager.getInstance().flush() }
        closeLogin()
        scope.launch {
            val check = withContext(Dispatchers.IO) {
                runCatching { SearchApi.checkAccount() }.getOrElse { SearchApi.AccountCheck.Unreachable }
            }
            Log.i(TAG, "web login check=$check")
            when (check) {
                is SearchApi.AccountCheck.LoggedIn -> {
                    applyAccountInfo(check.info)
                    showToast("已登录：${loginNickname}")
                    refreshDailyFromAccount()
                    syncLikedFromAccount(silent = true)
                }
                SearchApi.AccountCheck.NotLoggedIn -> {
                    // 拿到的 cookie 不被账号接口认可：不能留在“已登录”的假象里
                    clearLoginState()
                    markLoginExpired(prompt = true)
                }
                SearchApi.AccountCheck.Unreachable -> {
                    // 网络没通时先按已登录用，后续接口请求会再核验
                    showToast("已登录")
                    refreshDailyFromAccount()
                    syncLikedFromAccount(silent = true)
                }
            }
        }
        return true
    }

    /** 生成二维码并开始轮询，App 扫码确认后自动登录。 */
    fun startQrLogin() {
        qrJob?.cancel()
        qrStatus = "正在获取二维码…"
        qrJob = scope.launch {
            val key = withContext(Dispatchers.IO) { runCatching { SearchApi.qrKey() }.getOrNull() }
            if (key.isNullOrBlank()) {
                qrStatus = "二维码获取失败，点击刷新"
                return@launch
            }
            qrKey = key
            qrStatus = "请用网易云音乐 App 扫码登录"
            qrTrace = "key ${key.take(8)} 已生成"
            var attempt = 0
            while (true) {
                delay(1_500)
                attempt++
                val (code, message, _) = withContext(Dispatchers.IO) {
                    runCatching { SearchApi.qrCheck(key) }.getOrDefault(Triple(0, "", null))
                }
                qrTrace = "第 $attempt 次 · 码 $code · key ${key.take(8)}" +
                    if (message.isNotBlank()) " · $message" else ""
                when (code) {
                    800 -> {
                        qrStatus = "二维码已过期，点击刷新"
                        return@launch
                    }
                    801 -> qrStatus = "等待扫码…"
                    802 -> qrStatus = "已扫码，请在手机上确认"
                    803 -> {
                        if (SearchApi.cookie.isBlank()) {
                            qrStatus = "扫码成功但没拿到登录凭据，点击刷新"
                            return@launch
                        }
                        // 先落地登录态并关掉弹窗，昵称头像后台补，别让界面卡住
                        SearchApi.authFailed = false
                        loginExpired = false
                        loginNickname = prefs.getString("ne_nick", "").orEmpty().ifBlank { "网易云用户" }
                        loginAvatar = prefs.getString("ne_avatar", "").orEmpty()
                        prefs.edit().putString("ne_cookie", SearchApi.cookie).apply()
                        qrStatus = "登录成功"
                        showLogin = false
                        stopQrLogin()
                        showToast("已登录：${loginNickname}")
                        scope.launch {
                            val check = withContext(Dispatchers.IO) {
                                runCatching { SearchApi.checkAccount() }.getOrElse { SearchApi.AccountCheck.Unreachable }
                            }
                            when (check) {
                                is SearchApi.AccountCheck.LoggedIn -> {
                                    applyAccountInfo(check.info)
                                    showToast("已登录：${loginNickname}")
                                    refreshDailyFromAccount()
                                    syncLikedFromAccount(silent = true)
                                }
                                SearchApi.AccountCheck.NotLoggedIn -> {
                                    clearLoginState()
                                    markLoginExpired(prompt = true)
                                }
                                SearchApi.AccountCheck.Unreachable -> {
                                    refreshDailyFromAccount()
                                    syncLikedFromAccount(silent = true)
                                }
                            }
                        }
                        return@launch
                    }
                }
            }
        }
    }

    fun stopQrLogin() {
        qrJob?.cancel()
        qrJob = null
    }

    fun sendLoginCode(phone: String) {
        if (loginSending) return
        if (phone.length < 6) {
            loginError = "手机号不正确"
            return
        }
        loginSending = true
        loginError = null
        scope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching { SearchApi.sendCaptcha(phone) }.getOrDefault(false) }
            loginSending = false
            if (ok) showToast("验证码已发送") else loginError = "验证码发送失败，稍后再试"
        }
    }

    fun doLogin(phone: String, code: String) {
        if (phone.isBlank() || code.isBlank() || loginBusy) return
        loginBusy = true
        loginError = null
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { SearchApi.loginByCaptcha(phone, code) }.getOrNull() }
            loginBusy = false
            if (result == null || !result.ok) {
                loginError = result?.message ?: "登录失败，稍后再试"
                return@launch
            }
            if (SearchApi.cookie.isBlank()) {
                loginError = "登录响应没有返回登录凭据，稍后再试"
                return@launch
            }
            val nick = result.nickname.ifBlank { "网易云用户" }
            loginNickname = nick
            loginAvatar = result.avatar
            if (result.uid.isNotBlank()) accountUid = result.uid
            SearchApi.authFailed = false
            loginExpired = false
            prefs.edit()
                .putString("ne_cookie", SearchApi.cookie)
                .putString("ne_nick", nick)
                .putString("ne_avatar", result.avatar)
                .putString("ne_uid", accountUid)
                .apply()
            showLogin = false
            showToast("已登录：$nick")
            // 登录后立刻换成网易云的每日推荐，并把本地收藏跟账号对账
            refreshDailyFromAccount()
            syncLikedFromAccount(silent = true)
        }
    }

    fun logout() {
        loginCheckJob?.cancel()
        loginCheckJob = null
        clearLoginState()
        syncSummary = ""
        lastSyncOk = false
        artistsLoadedFor = null
        // WebView 里还留着上一个账号的 MUSIC_U：不清掉的话，再点登录会被当成"已登录"直接抓走，
        // 登进来的就是别人（或旧）的账号
        clearWebLoginCookies()
        showToast("已退出登录")
    }

    /** 清掉 WebView 里网易云的 cookie，让网页登录页从真正的未登录状态开始。 */
    fun clearWebLoginCookies() {
        runCatching {
            val cm = android.webkit.CookieManager.getInstance()
            cm.removeAllCookies(null)
            cm.flush()
        }
    }

    /** 登录态下直接取网易云的每日推荐；失败再回退本地算法。 */
    private suspend fun refreshDailyFromAccount() {
        if (SearchApi.cookie.isBlank()) return
        val remote = withContext(Dispatchers.IO) { runCatching { SearchApi.dailyRecommend(30) }.getOrDefault(emptyList()) }
        if (remote.isEmpty()) return
        prefetchCovers(remote.map { it.coverUrl }, coverRowPx)
        remote.forEach { known[it.id] = it }
        dailyTracks = remote
        dailyFromAccount = true
        val arr = JSONArray()
        remote.forEach { arr.put(trackJson(it)) }
        prefs.edit()
            .putString("daily_date", todayKey())
            .putInt("daily_ver", DAILY_VERSION)
            .putString("daily_tracks", arr.toString())
            .putBoolean("daily_from_account", true)
            .apply()
    }

    fun openDaily() {
        showDaily = true
    }

    fun closeDaily() {
        showDaily = false
    }

    private fun todayKey(): String =
        java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.getDefault()).format(java.util.Date())

    /**
     * 每日推荐只来自网易云账号：拿到就展示并缓存，拿不到就空着并说明原因。
     * 本地算法已删除，不再自己凑一份。
     */
    fun ensureDaily() {
        val today = todayKey()
        if (dailyLoading) return
        val todayCacheValid = prefs.getString("daily_date", null) == today &&
            prefs.getInt("daily_ver", 0) == DAILY_VERSION &&
            prefs.getBoolean("daily_from_account", false)
        if (dailyTracks.isNotEmpty() && todayCacheValid) {
            dailyError = null
            return
        }
        if (todayCacheValid && remoteTriedFor != today) {
            val raw = prefs.getString("daily_tracks", null)
            if (!raw.isNullOrBlank()) {
                val restored = runCatching {
                    val arr = JSONArray(raw)
                    (0 until arr.length()).mapNotNull { trackFromJson(arr.getJSONObject(it)) }
                }.getOrDefault(emptyList())
                if (restored.isNotEmpty()) {
                    restored.forEach { known[it.id] = it }
                    dailyTracks = restored
                    dailyFromAccount = true
                    dailyError = null
                    return
                }
            }
        }
        if (SearchApi.cookie.isBlank()) {
            if (dailyTracks.isEmpty()) dailyError = "没登录网易云，登录后才有每日推荐"
            return
        }
        if (remoteTriedFor == today) return
        remoteTriedFor = today
        dailyLoading = true
        scope.launch {
            // 开机校验还没回来时先等它，避免用失效 cookie 请求完又给出“网络失败”的错话
            loginCheckJob?.join()
            if (loginExpired) {
                dailyLoading = false
                dailyTracks = emptyList()
                dailyError = "网易云登录已失效，重新登录后才有每日推荐"
                if (playDailyOnReady) {
                    playDailyOnReady = false
                    showToast(dailyError!!)
                }
                return@launch
            }
            val result = withContext(Dispatchers.IO) {
                runCatching { SearchApi.dailyRecommend(30) }
            }
            val remote = result.getOrDefault(emptyList())
            if (SearchApi.authFailed) loginExpired = true
            android.util.Log.i(
                "AppState",
                "daily n=${remote.size} err=${result.exceptionOrNull()?.javaClass?.simpleName} authFailed=${SearchApi.authFailed}"
            )
            if (remote.isEmpty()) {
                dailyLoading = false
                dailyTracks = emptyList()
                dailyError = if (loginExpired || SearchApi.authFailed) {
                    "网易云登录已失效，重新登录后才有每日推荐"
                } else {
                    "没拿到网易云的每日推荐，稍后再试"
                }
                if (playDailyOnReady) {
                    playDailyOnReady = false
                    showToast(dailyError!!)
                }
                return@launch
            }
            prefetchCovers(remote.map { it.coverUrl }, coverRowPx)
            dailyError = null
            remote.forEach { known[it.id] = it }
            dailyTracks = remote
            dailyFromAccount = true
            dailyLoading = false
            val arr = JSONArray()
            remote.forEach { arr.put(trackJson(it)) }
            prefs.edit()
                .putString("daily_date", today)
                .putInt("daily_ver", DAILY_VERSION)
                .putString("daily_tracks", arr.toString())
                .putBoolean("daily_from_account", true)
                .apply()
            // 桌面快捷方式「每日推荐」等着这单结果：到手就开播
            if (playDailyOnReady) {
                playDailyOnReady = false
                playList(remote, "今日推荐")
            }
        }
    }

    /** 空列表时手动重试一次（清掉当天的尝试记录）。 */
    fun retryDaily() {
        remoteTriedFor = ""
        dailyError = null
        dailyTracks = emptyList()
        ensureDaily()
    }

    // 桌面快捷方式「每日推荐」：推荐还在路上时先记一笔，到手就开播
    private var playDailyOnReady = false

    /**
     * 桌面快捷方式在后台起播时没有界面，提示要改成系统 Toast，
     * 否则 showToast 只写进没人看的界面状态里。
     */
    var headless: Boolean = false

    /**
     * 桌面长按「每日推荐」：歌单已经在手上就马上播；正在请求就等它回来再播；
     * 拿不到（没登录、网络失败）就提示一句，不空等。
     */
    fun playDaily() {
        ensureDaily()
        if (dailyTracks.isNotEmpty()) {
            playDailyOnReady = false
            playList(dailyTracks, "今日推荐")
            return
        }
        if (dailyLoading) {
            playDailyOnReady = true
            return
        }
        playDailyOnReady = false
        showToast(dailyError ?: "每日推荐还没准备好")
    }

    /**
     * 桌面长按「收藏音乐」：本地收藏在就整份开播；
     * 本地还没有但已登录，就同步一次账号收藏，拉到了再播。
     */
    fun playLiked() {
        val list = likedTracks
        if (list.isNotEmpty()) {
            playList(list, "收藏音乐")
            return
        }
        if (syncingLikes) {
            showToast("正在同步收藏…")
            return
        }
        val sync = syncLikedFromAccount(silent = true)
        if (sync == null) {
            showToast(if (SearchApi.cookie.isBlank()) "先登录网易云" else "还没有收藏歌曲")
            return
        }
        scope.launch {
            sync.join()
            val after = likedTracks
            if (after.isNotEmpty()) playList(after, "收藏音乐") else showToast("还没有收藏歌曲")
        }
    }

    fun openCharts() {
        showCharts = true
        if (rankings.isEmpty()) loadRankings()
    }

    fun closeCharts() {
        showCharts = false
    }

    fun openAlbum(album: AlbumItem) {
        showAlbum = true
        albumLoading = true
        albumDetail = null
        scope.launch {
            val detail = withContext(Dispatchers.IO) {
                runCatching { SearchApi.album(album.id) }.getOrDefault(AlbumDetail(album.name, album.artist, album.coverUrl, emptyList()))
            }
            prefetchCovers(listOf(detail.coverUrl) + detail.tracks.map { it.coverUrl }, coverHeaderPx)
            detail.tracks.forEach { known[it.id] = it }
            albumDetail = detail
            albumLoading = false
        }
    }

    fun closeAlbum() {
        showAlbum = false
        albumDetail = null
    }

    private var albumsFor = ""
    private var albumsJob: Job? = null

    /** 专辑页签正在备数据（接口 + 封面），界面这段时间只放加载动画。 */
    var albumsLoading by mutableStateOf(false)
        private set

    /** 专辑只在切到“专辑”页签时才请求，避免每次搜索都多打一次接口。 */
    fun ensureAlbums() {
        val query = searchQuery.trim()
        if (query.isBlank() || query == albumsFor) return
        if (SearchApi.coolingDown) return
        albumsFor = query
        albumsJob?.cancel()
        albumsJob = scope.launch {
            albumsLoading = true
            // 搜的就是歌手名：等歌手结果回来，只列这位歌手的专辑。
            // 按名字搜专辑会把别人用这个名字发的合辑排在前面，不是用户要的。
            if (artistsFor == query) artistsJob?.join()
            val matched = if (artistsFor == query) {
                searchedArtists.firstOrNull { sameName(it.name, query) }
            } else {
                null
            }
            val list = withContext(Dispatchers.IO) {
                runCatching {
                    if (matched != null) SearchApi.artistAlbums(matched.id) else SearchApi.albums(query)
                }.getOrDefault(emptyList())
            }
            prefetchCovers(list.map { it.coverUrl }, coverRowPx)
            if (searchQuery.trim() == query) albums = list
            albumsLoading = false
        }
    }

    /** 歌手名只比字面（去掉空格、不分大小写）：带别的词的查询仍然走关键词搜专辑。 */
    private fun sameName(left: String, right: String): Boolean =
        left.filterNot { it.isWhitespace() }.equals(right.filterNot { it.isWhitespace() }, ignoreCase = true)

    /** 点歌手名：把发现页搜索词换成这个歌手。 */
    fun searchArtist(name: String) {
        if (name.isBlank()) return
        closeAllSheets()
        searchQuery = name
        submitSearch()
    }

    /** 关注歌手列表：登录后拉一次，账号换了（登录/退出）就重拉。 */
    fun ensureFollowedArtists() {
        if (artistsLoading) return
        val cookie = SearchApi.cookie
        if (cookie.isBlank()) {
            followedArtists = emptyList()
            artistsLoadedFor = null
            artistsError = "没登录网易云"
            android.util.Log.i("AppState", "followedArtists skipped: cookie blank")
            return
        }
        if (loginExpired) {
            followedArtists = emptyList()
            artistsError = "网易云登录已失效"
            return
        }
        if (artistsLoadedFor == cookie) return
        artistsLoadedFor = cookie
        artistsLoading = true
        artistsError = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { SearchApi.followedArtists() }
            }
            followedArtists = result.getOrDefault(emptyList())
            artistsLoading = false
            loginExpired = SearchApi.authFailed
            // 没取到人时要能分清是接口挂了还是真没关注：留一行日志，真机上一眼看出
            val err = result.exceptionOrNull()
            artistsError = when {
                SearchApi.authFailed -> "网易云登录已失效"
                err != null -> "没取到关注的歌手，检查网络后重试"
                followedArtists.isEmpty() -> "接口回了空列表"
                else -> null
            }
            android.util.Log.i(
                "AppState",
                "followedArtists n=${followedArtists.size} err=${err?.javaClass?.simpleName}"
            )
        }
    }

    /** 手动重拉关注歌手（界面上点了「重试」）。 */
    fun reloadFollowedArtists() {
        artistsLoadedFor = null
        ensureFollowedArtists()
    }

    fun isArtistFollowed(id: String): Boolean = followedArtists.any { it.id == id }

    /** 关注 / 取消关注：先同步到网易云，成功才改本地列表。 */
    fun toggleArtistFollow(artist: ArtistItem) {
        if (artist.id.isBlank()) return
        if (SearchApi.cookie.isBlank()) {
            showToast("先登录网易云")
            return
        }
        val follow = !isArtistFollowed(artist.id)
        val verb = if (follow) "关注" else "取消关注"
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { SearchApi.setArtistFollow(artist.id, follow) }
            }
            result.fold(
                onSuccess = { error ->
                    if (error == null) {
                        followedArtists = if (follow) {
                            followedArtists + artist
                        } else {
                            followedArtists.filterNot { it.id == artist.id }
                        }
                        showToast("已$verb ${artist.name}")
                    } else {
                        showToast("$verb 失败：$error")
                    }
                },
                onFailure = { showToast("$verb 失败，检查网络后重试") },
            )
        }
    }

    /**
     * 发起搜索前收掉所有浮层：搜索结果要占满整页，
     * 抽屉留着会把列表挡在下面，用户还以为搜索没反应。
     */
    private fun closeAllSheets() {
        if (showRanking) closeRanking()
        if (showDaily) closeDaily()
        if (showCharts) closeCharts()
        if (showAlbum) closeAlbum()
        if (showLiked) showLiked = false
        if (showQueue) closeQueue()
        if (showComments) closeComments()
    }

    fun select(index: Int) {
        val track = tracks.getOrNull(index) ?: return
        playFromList(tracks, track, "搜索结果")
    }

    /**
     * 按 songId 批量补封面和发行时间，返回补好的新列表（不改任何界面状态）。
     * 搜索结果先过这一道再渲染，行里的封面才不会缺。
     */
    private suspend fun withDetails(list: List<Track>): List<Track> {
        val ids = list.map { it.songId }.filter { it.isNotBlank() }.distinct()
        if (ids.isEmpty()) return list
        val map = withContext(Dispatchers.IO) {
            runCatching { SearchApi.details(ids) }.getOrDefault(emptyMap())
        }
        if (map.isEmpty()) return list
        return list.map { t ->
            val extra = map[t.songId] ?: return@map t
            t.copy(
                coverUrl = if (t.coverUrl.isBlank()) extra.coverUrl else t.coverUrl,
                publishTime = if (t.publishTime > 0L) t.publishTime else extra.publishTime,
            )
        }
    }

    /**
     * 网易云搜索接口的封面和发行时间都不全（老歌的发行时间经常是 0），
     * 所以拿到列表后按 songId 批量补一次，一次请求同时补两个字段。
     * 补不到就保留渐变色块、不显示时间，不影响列表和播放。
     */
    private suspend fun fillCovers(songIds: List<String>, keyword: String? = null) {
        val ids = songIds.filter { it.isNotBlank() }.distinct()
        if (ids.isEmpty()) return
        val map = withContext(Dispatchers.IO) {
            runCatching { SearchApi.details(ids) }.getOrDefault(emptyMap())
        }
        if (map.isEmpty()) return
        if (keyword != null && searchQuery != keyword) return
        val patch: (Track) -> Track = { t ->
            val extra = map[t.songId]
            if (extra == null) {
                t
            } else {
                t.copy(
                    coverUrl = if (t.coverUrl.isBlank()) extra.coverUrl else t.coverUrl,
                    publishTime = if (t.publishTime > 0L) t.publishTime else extra.publishTime,
                )
            }
        }
        tracks = tracks.map(patch)
        recentTracks = recentTracks.map(patch)
        currentTrack = currentTrack?.let(patch)
        known.keys.toList().forEach { key -> known[key]?.let { known[key] = patch(it) } }
        if (rankTracks.isNotEmpty()) rankTracks = rankTracks.map(patch)
    }

    fun play(track: Track, startAtMs: Long = 0L) {
        // 站外榜条目只有歌名+艺人，先反查网易云 songId，拿到才交给现有音源解析。
        if (track.songId.isBlank() && track.id.startsWith("ext:")) {
            resolving = true
            scope.launch {
                val hit = withContext(Dispatchers.IO) {
                    runCatching { SearchApi.searchExternal(track.title, track.artist) }.getOrNull()
                }
                resolving = false
                if (hit == null) {
                    showToast("网易云没有这首歌的版权")
                    return@launch
                }
                val merged = hit.copy(
                    id = track.id,
                    sourceName = track.sourceName,
                    coverUrl = hit.coverUrl.ifBlank { track.coverUrl },
                )
                known[merged.id] = merged
                rankTracks = rankTracks.map { if (it.id == merged.id) merged else it }
                queue = queue.map { if (it.id == merged.id) merged else it }
                playOrder = playOrder.map { if (it.id == merged.id) merged else it }
                play(merged, startAtMs)
            }
            return
        }
        known[track.id] = track
        prefs.edit().putString("last_track", track.id).apply()
        if (queue.none { it.id == track.id }) queue = tracks
        val previous = currentTrack
        if (previous != null && previous.id != track.id) {
            reportPlayback(previous, positionMs, completed = false)
        }
        resetPlaybackReport()
        currentTrack = track
        if (playOrder.none { it.id == track.id }) rebuildPlayOrder()
        currentIndex = tracks.indexOfFirst { it.id == track.id }
        // 只有“接着上次播放”才带起点；换了歌一律从头，避免把上一首的续播点套到新歌上
        pendingSeekMs = startAtMs.coerceAtLeast(0L)
        positionMs = startAtMs.coerceAtLeast(0L)
        playerDurationMs = track.durationMs
        lyrics = track.lyrics
        commentBadge = 0
        songLikeCount = 0
        coverComments = emptyList()
        coverCommentsFor = ""
        failedSources = mutableSetOf()
        lastAttemptErrored = false
        lastAttemptBadDuration = false
        // 换歌先把上一首的来源/音质清掉，免得没缓存的新歌顶着“本地缓存”在加载。
        lastSourceName = null
        lastSourceId = null
        lastQuality = null
        player.stop()
        // 上一首要是不再收藏了，切走以后才删本地文件。
        flushCleanup()
        // 上一首如果没下完整，切走后接着把整首下完，下次点开就不用再解析。
        if (previous != null && previous.id != track.id) {
            scope.launch {
                delay(600)
                ensureOffline(previous)
            }
        }
        playing = true
        setPlayIntent(true)
        prefetchJob?.cancel()
        prefetchJob = null
        prefetchFor = ""
        playJob?.cancel()
        playJob = scope.launch {
            loadLyric(track)
            resolveAndPlay(track)
        }
        scope.launch { loadLikeCount(track) }
        addRecent(track)
    }

    private suspend fun loadLikeCount(track: Track) {
        if (track.songId.isBlank() || SearchApi.cookie.isBlank()) return
        val count = withContext(Dispatchers.IO) {
            runCatching { SearchApi.likeCount(track.songId) }.getOrDefault(0)
        }
        if (currentTrack?.id == track.id) songLikeCount = count
    }

    private suspend fun loadLyric(track: Track) {
        if (track.songId.isBlank()) return
        // 歌词优先读本地缓存：重复播放不再打接口，限流时也能看
        val cached = withContext(Dispatchers.IO) { readLyricCache(track) }
        if (cached.isNotEmpty()) {
            if (currentTrack?.id == track.id) {
                lyrics = cached
                updateKnown(track.copy(lyrics = cached))
            }
            return
        }
        // 冷却期也照走：songId 自己那条会被 [SearchApi.lyric] 挡掉，兜底走的是不受冷却影响的通道
        val lines = withContext(Dispatchers.IO) {
            // 先问 songId 自己的版本（并核对歌名归属）；没词再按歌名+艺人兜底
            runCatching { SearchApi.lyricChecked(track.songId, track.title, track.artist) }
                .getOrDefault(emptyList())
                .ifEmpty {
                    runCatching { SearchApi.lyricByKeyword(track.title, track.artist) }
                        .getOrDefault(emptyList())
                }
        }
        if (lines.isNotEmpty()) {
            Log.i(TAG, "lyric ${track.id} lines=${lines.size} first=${lines.firstOrNull()?.text?.take(20)}")
            // 只缓存我喜欢的歌，非收藏的歌词只在内存里用
            if (track.id in likedIds) {
                withContext(Dispatchers.IO) { writeLyricCache(track, lines) }
            }
            if (currentTrack?.id == track.id) {
                lyrics = lines
                updateKnown(track.copy(lyrics = lines))
            }
        }
    }

    private fun lyricFile(songId: String): File {
        val dir = File(context.filesDir, "lyrics")
        if (!dir.exists()) dir.mkdirs()
        return File(dir, songId + ".json")
    }

    /**
     * 读歌词缓存：老格式（纯数组）没有歌名，无法核对归属，直接作废重拉——
     * 历史上串过歌的坏缓存就是这样一直挂着，播放页整首显示别人的词。
     */
    private fun readLyricCache(track: Track): List<LyricLine> {
        return runCatching {
            val file = lyricFile(track.songId)
            if (!file.isFile) return emptyList()
            val root = runCatching { JSONObject(file.readText()) }.getOrNull() ?: return emptyList()
            val want = ExternalChartApi.norm(ExternalChartApi.stripFeat(track.title))
            val got = ExternalChartApi.norm(ExternalChartApi.stripFeat(root.optString("title")))
            if (want.isBlank() || got.isBlank()) return emptyList()
            if (got != want && !got.contains(want) && !want.contains(got)) {
                Log.w(TAG, "lyric cache ${track.songId} 是《${root.optString("title")}》，正在放《${track.title}》，重拉")
                file.delete()
                return emptyList()
            }
            val arr = root.optJSONArray("lines") ?: return emptyList()
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                LyricLine(o.optLong("t"), o.optString("s"), o.optString("tr"))
            }
        }.getOrDefault(emptyList())
    }

    private fun writeLyricCache(track: Track, lines: List<LyricLine>) {
        runCatching {
            val arr = JSONArray()
            lines.forEach { line ->
                arr.put(JSONObject().put("t", line.timeMs).put("s", line.text).put("tr", line.translation))
            }
            lyricFile(track.songId).writeText(
                JSONObject().put("title", track.title).put("lines", arr).toString()
            )
        }
    }

    private suspend fun resolveAndPlay(track: Track) {
        resolving = true
        try {
            // 本地有整首文件就直接播（收藏下载或自动缓存的下一首），不碰音源，秒开且不怕源站挂掉。
            val file = withContext(Dispatchers.IO) {
                if (offline.exists(track.id)) offline.fileFor(track.id) else null
            }
            if (file != null && currentTrack?.id == track.id) {
                lastSourceName = null
                lastSourceId = null
                lastQuality = "缓存"
                playLocal(file, track)
                return
            }
            playingLocalId = null
            lastAttemptErrored = false
            lastAttemptBadDuration = false
            // 音源挑选：只挑已经 init 的脚本，并且把“自报支持这首歌平台”的排在前面。
            // 之前是所有启用的音源一律按顺序试，不支持这个平台的也占掉 2 秒预算，
            // 轮到真能放的那家时整轮已经耗光了。
            val pool = sources.filter { it.enabled && it.failCount < 3 && it.id !in failedSources }
            fun rank(src: AudioSource): Int = platformRank(src, track.platform)
            fun candidatesNow(): List<AudioSource> =
                pool.filter { engine.isInited(it.id) }.sortedBy { rank(it) }

            // 冷启动（桌面快捷方式直接起播）时脚本还在注入：先等能用的脚本就位，
            // 这段等待不算进每家的 2 秒预算，否则等于把启动耗时记在音源头上。
            var warmupTimedOut = false
            if (candidatesNow().isEmpty() && engine.loadingCount > 0) {
                warmupTimedOut = withTimeoutOrNull(ENGINE_WARMUP_MS) {
                    while (candidatesNow().isEmpty() && engine.loadingCount > 0 &&
                        currentTrack?.id == track.id
                    ) delay(100)
                    true
                } == null
            }
            // 等不到能用的脚本时退回“所有启用音源”，至少还有试一次的机会
            val candidates = candidatesNow().ifEmpty { pool.sortedBy { rank(it) } }
            if (candidates.isEmpty()) {
                showToast("没有可用音源，去音源页测试一下")
                playing = false
                return
            }
            Log.i(
                TAG,
                "resolve ${track.id} cache=${file != null} loading=${engine.loadingCount} " +
                    "warmupTimeout=$warmupTimedOut candidates=" +
                    candidates.joinToString { "${it.name}(${rank(it)})" },
            )
            // 每家音源一共只给 2 秒：解析慢、连不上、缓冲卡住都算“没加载出来”，
            // 立刻换下一家，不在一条烂源上干等（用户 2026-11-23 定）。
            //
            // 关键：候选不能开头一次性定死。脚本是逐个 init 的（实测两家差 31ms 就位），
            // 以前在这里取一次快照，后来才就位的音源永远不会被试——第一家一超时，
            // 整轮就结束，表现出来就是“第一次失败以后就停住，再点一次播放才继续”
            // （用户 2026-11-30 报的）。所以每轮重新取“还没试过的音源”。
            var lastUrl: String? = null
            var lastId: String? = null
            var lastName: String? = null
            var lastQual: String? = null
            var errored = false
            val tried = mutableSetOf<String>()
            var round = 0

            // 并行抢：同时问一批音源，谁先回地址就用谁，不等慢的。
            // 串行是之前「音源一直在切换、半天放不出来」的根源：四家各给 2 秒就是 8 秒。
            suspend fun race(racers: List<AudioSource>, budgetMs: Long): Triple<AudioSource, String, String>? {
                if (racers.isEmpty()) return null
                val winner = kotlinx.coroutines.CompletableDeferred<Triple<AudioSource, String, String>>()
                kotlinx.coroutines.coroutineScope {
                    val jobs = racers.map { src ->
                        launch {
                            val deadline = SystemClock.elapsedRealtime() + budgetMs
                            for (quality in qualityChain(src.id)) {
                                if (currentTrack?.id != track.id) return@launch
                                val left = deadline - SystemClock.elapsedRealtime()
                                if (left <= 0L) break
                                val t0 = SystemClock.elapsedRealtime()
                                val url = engine.resolve(
                                    scriptId = src.id,
                                    platform = track.platform,
                                    songId = track.songId.ifBlank { track.id.substringAfter(":") },
                                    info = musicInfo(track),
                                    quality = quality,
                                    budgetMs = left,
                                )
                                Log.i(
                                    TAG,
                                    "race ${src.name} ${track.id} $quality -> ${url?.take(50) ?: "null"} " +
                                        "spent=${SystemClock.elapsedRealtime() - t0}ms",
                                )
                                if (url != null) {
                                    winner.complete(Triple(src, url, quality))
                                    return@launch
                                }
                            }
                            // 这家没把这首歌放出来：只有它自己说「没有这首歌」才踢到最末
                            demoteIfUnsupported(src.id)
                        }
                    }
                    withTimeoutOrNull(budgetMs + 500L) {
                        while (!winner.isCompleted) {
                            if (jobs.all { it.isCompleted }) return@withTimeoutOrNull
                            delay(20)
                        }
                    }
                    // 已经有赢家了：其余的还在等脚本回话，直接不等
                    jobs.forEach { it.cancel() }
                }
                return if (winner.isCompleted) winner.getCompleted() else null
            }

            // 拿到地址就播并等出声；出声算成功并把这家顶到第一顺位。
            suspend fun playFrom(win: Triple<AudioSource, String, String>, graceMs: Long): Boolean {
                val (src, url, quality) = win
                lastUrl = url
                lastId = src.id
                lastName = src.name
                lastQual = quality
                lastSourceName = src.name
                lastSourceId = src.id
                lastQuality = quality
                lastAttemptBadDuration = false
                playUrl(url, track)
                val started = awaitPlaybackStart(track, graceMs)
                if (started) {
                    rankSource(src.id, toFront = true)
                    // 收藏的歌顺手把整首拉到本地，这是唯一会写缓存的地方。
                    scope.launch { ensureOffline(track, url) }
                } else {
                    resolvedUrls.remove(track.id)
                    errored = errored || lastAttemptErrored
                    lastAttemptErrored = false
                    if (lastAttemptBadDuration) {
                        // 时长不对是这家音源自己的问题：本轮跳过，坏地址也不再拿去宽限重试
                        failedSources += src.id
                        lastAttemptBadDuration = false
                        lastUrl = null
                    }
                    player.stop()
                }
                return started
            }

            // 第一轮：所有已就位的音源一起问，2 秒预算，谁先回谁播
            while (currentTrack?.id == track.id) {
                round++
                val racers = candidatesNow().filter { it.id !in tried }
                if (racers.isEmpty()) {
                    // 还没试的脚本可能正在 init：等它一下再取，别急着收工
                    val waiting = pool.any { it.id !in tried && !engine.isInited(it.id) }
                    if (!waiting || round > MAX_SWITCH_ROUNDS) break
                    Log.i(TAG, "wait more sources for ${track.id} (round $round)")
                    delay(SWITCH_RETRY_MS)
                    continue
                }
                val win = race(racers, ATTEMPT_BUDGET_MS)
                if (win == null || currentTrack?.id != track.id) {
                    // 这一批都没回地址：都算试过，下一轮等别的脚本就位
                    racers.forEach { tried += it.id }
                    continue
                }
                // 只记赢家试过；同批被取消的其余音源下一轮还要接着问，否则赢家失败就换不动源
                tried += win.first.id
                if (playFrom(win, ATTEMPT_BUDGET_MS)) return
            }
            // 音源上游集体抽风时，网易云公开的 outer 直链还能放免费歌（固定 128k）。
            // 探一下 content-type 确认是音频（VIP 歌会回网页），是就直接起播，不等第二轮干等。
            suspend fun tryDirectOuter(): Boolean {
                if (track.platform != "wy") return false
                if (DIRECT_SOURCE_ID in failedSources) return false
                val sid = track.songId.ifBlank { track.id.substringAfter(":", "") }
                if (sid.isBlank()) return false
                val direct = "https://music.163.com/song/media/outer/url?id=$sid.mp3"
                val ok = withContext(Dispatchers.IO) {
                    runCatching { SearchApi.probe(direct) }.getOrDefault(false)
                }
                if (!ok || currentTrack?.id != track.id) return false
                Log.i(TAG, "direct outer ${track.id} -> $sid")
                lastUrl = direct
                lastId = null
                lastName = "网易云直连"
                lastQual = "128k"
                lastSourceName = "网易云直连"
                lastSourceId = DIRECT_SOURCE_ID
                lastQuality = "128k"
                lastAttemptBadDuration = false
                playUrl(direct, track)
                if (awaitPlaybackStart(track, FINAL_GRACE_MS)) {
                    scope.launch { ensureOffline(track, direct) }
                    return true
                }
                resolvedUrls.remove(track.id)
                if (lastAttemptBadDuration) {
                    failedSources += DIRECT_SOURCE_ID
                    lastAttemptBadDuration = false
                    lastUrl = null
                }
                player.stop()
                return false
            }
            if (lastUrl == null && currentTrack?.id == track.id) {
                if (tryDirectOuter()) return
            }
            // 第二轮宽预算：冷启动时脚本第一次发 HTTP 要自己建 DNS/TLS，2 秒不够（平板实测整 2 秒被砍）。
            // 连接热了以后同一首歌十几毫秒就回。同样并行问，最慢也就一个宽预算。
            if (lastUrl == null && currentTrack?.id == track.id) {
                val racers = candidatesNow().filter { !isUnsupported(it.id) }
                val win = race(racers, COLD_RETRY_BUDGET_MS)
                if (win != null && currentTrack?.id == track.id && playFrom(win, FINAL_GRACE_MS)) return
            }
            // 全部试完仍没出声，但至少有一条流“地址拿到了、只是起播慢”：给它一次更长的宽限。
            // 不要在正好没起来的时候直接停下、等用户再点一次播放
            // （用户 2026-11-30 报的“失败了就停住，再点一下才正常”）。
            val retry = lastUrl
            if (retry != null && !errored && currentTrack?.id == track.id && playIntent) {
                Log.i(TAG, "final grace for ${lastName ?: ""} ${retry.take(60)}")
                lastSourceName = lastName
                lastSourceId = lastId
                lastQuality = lastQual
                lastAttemptBadDuration = false
                playUrl(retry, track)
                if (awaitPlaybackStart(track, FINAL_GRACE_MS)) {
                    lastId?.let { rankSource(it, toFront = true) }
                    scope.launch { ensureOffline(track, retry) }
                    return
                }
                resolvedUrls.remove(track.id)
                if (lastAttemptBadDuration) {
                    lastId?.let { failedSources += it }
                    lastAttemptBadDuration = false
                }
                player.stop()
            }
            showToast(if (warmupTimedOut) "音源还在加载，等几秒再试" else "所有音源都没加载出来")
            playing = false
        } finally {
            resolving = false
        }
    }

    /**
     * 等这首歌真正出声（流已经起来），最多等 timeoutMs。
     * 只认“正在放 + 当前条目就是这首歌”，避免把上一首的出声当成这一首加载成功。
     */
    private suspend fun awaitPlaybackStart(track: Track, timeoutMs: Long): Boolean {
        if (!playIntent) {
            // 暂停状态解析到地址就算成功，不必等出声；但稍等一下拿到真实时长，好拦截长度不对的音源
            withTimeoutOrNull(minOf(timeoutMs, 2_000L)) {
                while (currentTrack?.id == track.id && player.playbackState != Player.STATE_READY) {
                    if (player.playerError != null) break
                    delay(80)
                }
            }
            if (player.playbackState == Player.STATE_READY &&
                isDurationMismatch(player.duration, track.durationMs)
            ) {
                Log.i(
                    TAG,
                    "paused duration mismatch ${track.id} got=${player.duration}ms " +
                        "expect=${track.durationMs}ms source=${lastSourceName ?: "-"}"
                )
                lastAttemptErrored = true
                lastAttemptBadDuration = true
                showToast("${lastSourceName ?: "音源"} 时长不对，换下一个音源")
                return false
            }
            return true
        }
        if (timeoutMs <= 0L) return false
        return withTimeoutOrNull(timeoutMs) {
            while (currentTrack?.id == track.id) {
                if (player.playbackState == Player.STATE_READY &&
                    isDurationMismatch(player.duration, track.durationMs)
                ) {
                    Log.i(
                        TAG,
                        "attempt duration mismatch ${track.id} got=${player.duration}ms " +
                            "expect=${track.durationMs}ms source=${lastSourceName ?: "-"}"
                    )
                    lastAttemptErrored = true
                    lastAttemptBadDuration = true
                    showToast("${lastSourceName ?: "音源"} 时长不对，换下一个音源")
                    return@withTimeoutOrNull false
                }
                if (!playIntent) return@withTimeoutOrNull true
                if (player.isPlaying && player.currentMediaItem?.mediaId == track.id) {
                    return@withTimeoutOrNull true
                }
                if (player.playerError != null) {
                    // 明确报错的地址重试也没用；卡在缓冲里的才值得再宽限一次
                    lastAttemptErrored = true
                    return@withTimeoutOrNull false
                }
                delay(80)
            }
            false
        } ?: false
    }

    /** 音频会话一变就换挂一个均衡器；预设只是改各频段增益，切歌不重建。 */
    private fun attachTuning(sessionId: Int) {
        if (tuningPreset == TuningPreset.ORIGINAL) {
            TuningController.release()
            return
        }
        TuningController.apply(sessionId, ::tuningGain)
    }

    private fun applyTuning() {
        if (tuningPreset == TuningPreset.ORIGINAL) {
            TuningController.release()
        } else {
            attachTuning(player.audioSessionId)
        }
    }

    /** 各调音档位在某个频点（kHz）上的增益，单位毫贝。 */
    private fun tuningGain(freq: Int): Int = when (tuningPreset) {
        TuningPreset.ORIGINAL -> 0
        TuningPreset.VOCAL -> when {
            freq < 250 -> -500
            freq in 800..4000 -> 400
            else -> 0
        }
        TuningPreset.BASS -> when {
            freq < 250 -> 700
            freq > 6000 -> -200
            else -> 0
        }
    }

    /** 音源排序：明确支持这首歌平台的优先，没报平台的其次，明确不支持的排最后。 */
    private fun platformRank(src: AudioSource, platform: String): Int {
        val p = platform.uppercase()
        return when {
            src.platforms.isEmpty() -> 1
            p in src.platforms -> 0
            else -> 2
        }
    }

    /** 固定按 320k 优先，音源没这个档就自动退到 128k，不需要用户选。 */
    private fun qualityChain(sourceId: String): List<String> {
        val declared = sources.firstOrNull { it.id == sourceId }
            ?.qualities?.map { it.lowercase() }.orEmpty()
        val chain = listOf("320k", "128k").filter { declared.isEmpty() || it in declared }
        return chain.ifEmpty { declared.take(1) }.ifEmpty { listOf("320k") }
    }

    private fun playUrl(url: String, track: Track) {
        resolvedUrls[track.id] = url
        playingLocalId = null
        PlayerHolder.startService(context)
        val item = mediaItem(Uri.parse(url), track)
        player.stop()
        // 先静音，等 prepare 完真正出声的那一帧再淡入，切歌不会"啪"一下
        PlayerHolder.armFadeIn(player)
        // 先落下播放意图再 prepare，避免暂停状态下 prepare 抢先起播一下
        player.playWhenReady = playIntent
        player.setMediaSource(plainSourceFactory.createMediaSource(item), true)
        player.prepare()
        player.playWhenReady = playIntent
        positionMs = 0L
    }

    /** 媒体条目带上标题/歌手/封面，通知栏和锁屏才有的显示。 */
    private fun mediaItem(uri: Uri, track: Track?): MediaItem = MediaItem.Builder()
        .setMediaId(track?.id.orEmpty())
        .setUri(uri)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(track?.title.orEmpty())
                .setArtist(track?.artist.orEmpty())
                .setArtworkUri(track?.coverUrl?.takeIf { it.isNotBlank() }?.let(Uri::parse))
                .build()
        )
        .build()

    /** 通知栏的播放/暂停：没准备好就从当前歌重新解析。 */
    private fun togglePlayOrResume() {
        // 通知栏/锁屏和界面用同一套播放意图，避免一边暂停、另一边又自己起播
        togglePlay()
    }

    private fun playLocal(file: File, track: Track) {
        playingLocalId = track.id
        PlayerHolder.startService(context)
        val item = mediaItem(Uri.fromFile(file), track)
        player.stop()
        PlayerHolder.armFadeIn(player)
        player.playWhenReady = playIntent
        player.setMediaSource(plainSourceFactory.createMediaSource(item), true)
        player.prepare()
        player.playWhenReady = playIntent
        positionMs = 0L
        scope.launch(Dispatchers.IO) { offline.touch(track.id) }
    }

    /**
     * 喜欢的歌下整首到本地。只走这一个入口：有文件或在下载就跳过，
     * 没给地址就先去音源解析一次，下完才改名成正式文件，半截内容永远不算缓存。
     */
    private fun ensureOffline(track: Track, knownUrl: String? = null) {
        if (track.id !in likedIds) return
        ensureCached(track, knownUrl)
    }

    /** 真正落盘的那层：不挑收藏，自动缓存下一曲也走这里。 */
    private fun ensureCached(track: Track, knownUrl: String? = null) {
        if (downloadJobs[track.id]?.isActive == true) return
        if (offline.exists(track.id)) return
        Log.i(TAG, "cache-start ${track.id} liked=${track.id in likedIds} url=${knownUrl == null}")
        downloadJobs[track.id] = scope.launch {
            try {
                val url = knownUrl ?: resolvedUrls[track.id] ?: resolveUrlFor(track) ?: return@launch
                val ok = downloadSlots.withPermit {
                    withContext(Dispatchers.IO) { offline.download(track.id, url, track.durationMs) }
                }
                if (ok) refreshCacheStats()
                Log.i(TAG, "cache-done ${track.id} ok=$ok")
            } finally {
                downloadJobs.remove(track.id)
            }
        }
    }

    private var prefetchJob: Job? = null
    private var prefetchFor = ""

    /**
     * 当前歌播起来后，自动预取下一首：评论总数先拉（轻量 limit=1），
     * 音频缓存隔几秒再下，别和当前这首起播抢带宽。单曲循环没有下一首，跳过。
     */
    private fun scheduleNextPrefetch() {
        val track = currentTrack ?: return
        if (prefetchFor == track.id) return
        prefetchFor = track.id
        prefetchJob?.cancel()
        prefetchJob = scope.launch {
            if (playMode == PlayMode.SINGLE) return@launch
            val next = nextTrackForPrefetch() ?: return@launch
            known[next.id] = next
            launch {
                delay(800)
                if (currentTrack?.id != track.id) return@launch
                prefetchCommentCount(next)
            }
            launch {
                delay(3_000)
                if (currentTrack?.id != track.id) return@launch
                if (next.songId.isNotBlank()) ensureCached(next)
            }
        }
    }

    /** 按当前播放顺序取下一首，和 [playNext] 同一张表。 */
    private fun nextTrackForPrefetch(): Track? {
        val current = currentTrack ?: return null
        val order = playOrder.ifEmpty { queue.ifEmpty { tracks } }
        if (order.size < 2) return null
        val idx = order.indexOfFirst { it.id == current.id }
        val next = order[if (idx < 0) 0 else (idx + 1) % order.size]
        return next.takeIf { it.id != current.id }
    }

    private suspend fun prefetchCommentCount(track: Track) {
        val songId = track.songId
        if (songId.isBlank()) return
        if (prefetchedCommentCounts.containsKey(songId)) return
        val cached = withContext(Dispatchers.IO) { readCommentCache(songId) }
        if (cached != null) {
            prefetchedCommentCounts[songId] = cached.first
            return
        }
        if (SearchApi.coolingDown) return
        val total = withContext(Dispatchers.IO) {
            runCatching { SearchApi.commentTotal(songId) }.getOrDefault(0)
        }
        if (total > 0) prefetchedCommentCounts[songId] = total
    }

    /** 只有拿地址用，不碰播放器。 */
    private suspend fun resolveUrlFor(track: Track): String? {
        val candidates = sources
            .filter { it.enabled && it.failCount < 3 && it.id !in failedSources && engine.isInited(it.id) }
            .sortedBy { platformRank(it, track.platform) }
        for (src in candidates) {
            for (quality in qualityChain(src.id)) {
                val url = engine.resolve(
                    scriptId = src.id,
                    platform = track.platform,
                    songId = track.songId.ifBlank { track.id.substringAfter(":") },
                    info = musicInfo(track),
                    quality = quality,
                )
                if (url != null) {
                    resolvedUrls[track.id] = url
                    return url
                }
            }
        }
        return null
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
        // 已载入的媒体以播放器真实状态为准：通知栏/锁屏的暂停是直接调 player.pause()，
        // 不会回写 playIntent，只看 playIntent 会把“播放”点成“暂停”。
        val prepared = player.mediaItemCount > 0 && player.playbackState != Player.STATE_IDLE
        // 淡出暂停还没落定时 player.isPlaying 仍为 true：这一下点按算恢复，
        // 不能再按播放器真实状态判成暂停，否则连点两下会卡在暂停。
        val wantPause = if (prepared) {
            if (PlayerHolder.isPausing) false else player.isPlaying || player.playWhenReady
        } else {
            playIntent
        }
        if (wantPause) {
            // 想放的时候点一下就是暂停：解析中、缓冲中、已经出声都同一个口径。
            // 解析继续进行，但准备完读到 playIntent=false 就不会自己响。
            setPlayIntent(false)
            playing = false
            PlayerHolder.fadeOutPause(player)
            return
        }
        // 想放：有媒资就直接续播，没有就重新解析
        setPlayIntent(true)
        playing = true
        if (prepared) {
            PlayerHolder.fadeInPlay(player)
        } else {
            playJob?.cancel()
            playJob = scope.launch { resolveAndPlay(track) }
        }
    }

    /** 当前播放队列：搜索列表或榜单列表，next/prev 跟着它走。 */
    private var queue: List<Track> = emptyList()

    /** 排好的播放顺序：播放列表面板、上一首/下一首都读这一张表。 */
    var playOrder by mutableStateOf<List<Track>>(emptyList())
        private set

    /** 进软件接着上次播放：没有记录才退回最近播放/收藏第一首。 */
    fun autoStart() {
        if (currentTrack != null) return
        if (!bootstrapReady) {
            if (!autoStartQueued) {
                autoStartQueued = true
                scope.launch {
                    bootstrapJob?.join()
                    autoStartQueued = false
                    autoStart()
                }
            }
            return
        }
        // 进程没死、播放器还在跑：以播放器里真实的条目接管，不要拿落盘的 last_track 去猜。
        if (adoptLivePlayer()) return
        if (restoreLastSession()) return
        if (!autoPlayOnOpen) return
        val seed = tracks.ifEmpty { likedTracks }
        if (seed.isNotEmpty()) playList(seed, queueTitle)
    }

    /**
     * 界面重新进场（系统媒体卡点回来、旋转重建等）时同步成播放器真实状态。
     * 已经在播另一首就换过去，同一首则只刷新进度/播放态。
     */
    fun syncFromPlayer() {
        adoptLivePlayer()
    }

    /**
     * 接管正在跑的播放器：曲目以 mediaId 为准，其次才用落盘记录。
     * 只同步状态，不 stop/重新解析——重起播会把正在放的歌打断，还会把界面和声音弄成两首。
     */
    private fun adoptLivePlayer(): Boolean {
        val live = PlayerHolder.peek() ?: return false
        if (live.mediaItemCount == 0) return false
        val meta = live.mediaMetadata
        val title = meta.title?.toString().orEmpty()
        val liveId = live.currentMediaItem?.mediaId?.takeIf { it.isNotBlank() }
        val savedId = prefs.getString("last_track", null)?.takeIf { it.isNotBlank() }
        val byLiveId = liveId?.let { trackFor(it) }
        // 老版本媒体条没有 mediaId，落盘记录只有歌名对得上才算当前这首
        val bySaved = savedId?.let { trackFor(it) }
            ?.takeIf { title.isBlank() || it.title.equals(title, ignoreCase = true) }
        val track = byLiveId ?: bySaved ?: run {
            if (title.isBlank()) return false
            Track(
                id = liveId ?: savedId ?: "live:$title",
                title = title,
                artist = meta.artist?.toString().orEmpty(),
                album = meta.albumTitle?.toString().orEmpty(),
                durationMs = live.duration.coerceAtLeast(0L),
                coverStart = 0xFFE8EAED,
                coverEnd = 0xFFD5D8DD,
                sourceName = "",
                coverUrl = meta.artworkUri?.toString().orEmpty(),
            )
        }
        val same = currentTrack?.id == track.id
        if (same) {
            playing = live.isPlaying
            positionMs = live.currentPosition.coerceAtLeast(0L)
            if (live.duration > 0L) playerDurationMs = live.duration
            if (live.isPlaying) scheduleNextPrefetch()
            return true
        }
        known[track.id] = track
        currentTrack = track
        lyrics = track.lyrics
        playing = live.isPlaying
        setPlayIntent(live.isPlaying)
        prefetchJob?.cancel()
        prefetchJob = null
        prefetchFor = ""
        positionMs = live.currentPosition.coerceAtLeast(0L)
        playerDurationMs = if (live.duration > 0L) live.duration else track.durationMs
        // 换曲目重来：上一首的来源/音质/评论/收藏数都不能带过来
        lastQuality = null
        lastSourceName = null
        lastSourceId = null
        lastAttemptErrored = false
        lastAttemptBadDuration = false
        failedSources = mutableSetOf()
        pendingSeekMs = 0L
        commentBadge = 0
        songLikeCount = 0
        coverComments = emptyList()
        coverCommentsFor = ""
        playingLocalId = if (live.currentMediaItem?.localConfiguration?.uri?.scheme == "file") track.id else null
        val order = restorePlayOrder()
        if (order.isNotEmpty()) {
            playOrder = order
            queue = order
        }
        queueTitle = prefs.getString("queue_title", "").orEmpty()
        currentIndex = tracks.indexOfFirst { it.id == track.id }
        if (live.isPlaying) scheduleNextPrefetch()
        scope.launch {
            loadLyric(track)
            ensureCoverComments()
            loadLikeCount(track)
        }
        return true
    }

    /** 按 id 找回完整曲目：内存里的、收藏库里的、上次播放列表里的都算。 */
    private fun trackFor(id: String): Track? =
        known[id] ?: likedLibrary[id] ?: restorePlayOrder().firstOrNull { it.id == id }

    /** 播放列表整份落盘：只存 id 会丢掉本地认不出的歌，列表就变了。 */
    private fun savePlayOrderState(editor: android.content.SharedPreferences.Editor? = null) {
        val e = editor ?: prefs.edit()
        e.putString("play_order", playOrder.joinToString("|") { it.id })
        val arr = JSONArray()
        playOrder.forEach { arr.put(trackJson(it)) }
        e.putString("play_order_json", arr.toString())
        if (editor == null) e.apply()
    }

    private fun restorePlayOrder(): List<Track> {
        val raw = prefs.getString("play_order_json", null)
        if (!raw.isNullOrBlank()) {
            val full = runCatching {
                val arr = JSONArray(raw)
                (0 until arr.length()).mapNotNull { i ->
                    trackFromJson(arr.getJSONObject(i)).also { known[it.id] = it }
                }
            }.getOrDefault(emptyList())
            if (full.isNotEmpty()) return full
        }
        val ids = prefs.getString("play_order", null)
            ?.split('|')?.filter { it.isNotBlank() }.orEmpty()
        return ids.mapNotNull { known[it] ?: likedLibrary[it] }
    }

    /** 记下当前歌曲、进度和播放顺序，退出后下次接着放。 */
    private fun saveSession() {
        val editor = prefs.edit()
        currentTrack?.let { editor.putString("last_track", it.id) }
        editor.putLong("last_pos", positionMs)
        if (playOrder.isNotEmpty()) savePlayOrderState(editor)
        if (queueTitle.isNotBlank()) editor.putString("queue_title", queueTitle)
        editor.apply()
    }

    private fun restoreLastSession(): Boolean {
        val id = prefs.getString("last_track", null)?.takeIf { it.isNotBlank() } ?: return false
        val savedOrder = restorePlayOrder()
        val track = known[id] ?: likedLibrary[id] ?: savedOrder.firstOrNull { it.id == id } ?: return false
        val lastPos = prefs.getLong("last_pos", 0L).coerceAtLeast(0L)
        queueTitle = prefs.getString("queue_title", "").orEmpty()
        // 开关说了算：开着就自动出声，关着就只恢复曲目和进度、不出声。
        // 上次是不是暂停不再干扰，免得开关形同虚设。
        val wantPlay = autoPlayOnOpen
        val savedIntent = playIntent
        playIn(savedOrder.ifEmpty { listOf(track) }, track, lastPos)
        if (savedOrder.isNotEmpty()) playOrder = savedOrder
        if (!wantPlay) holdPaused(savedIntent)
        return true
    }

    /** 调音方案：对齐各家音效里最常用的三个预设。 */
    enum class TuningPreset(val key: String, val label: String, val note: String) {
        ORIGINAL("original", "原声", "不染色"),
        VOCAL("vocal", "人声", "突出中频"),
        BASS("bass", "低音", "加强低频"),
    }

    var tuningPreset by mutableStateOf(
        TuningPreset.entries.firstOrNull { it.key == prefs.getString("tuning_preset", null) }
            ?: TuningPreset.ORIGINAL
    )
        private set

    fun chooseTuning(preset: TuningPreset) {
        tuningPreset = preset
        prefs.edit().putString("tuning_preset", preset.key).apply()
        applyTuning()
    }

    /** 当前播放列表来自哪份列表（播放列表抽屉会把它显示出来）。 */
    var queueTitle by mutableStateOf("")
        private set

    /**
     * 从某个列表里点歌：整份列表直接成为当前播放列表。
     * 每日推荐就换今日推荐，专辑就换这张专辑，不会再沿用上一个列表。
     */
    fun playFromList(list: List<Track>, track: Track, title: String, startAtMs: Long = 0L) {
        if (list.isEmpty()) return
        queue = list
        queueTitle = title
        // 换了新列表就换掉整张顺序表，上一份列表的歌不能跟过来
        playOrder = emptyList()
        rebuildPlayOrder(anchor = track)
        play(track, startAtMs)
    }

    fun playIn(list: List<Track>, track: Track, startAtMs: Long = 0L) {
        playFromList(list, track, queueTitle, startAtMs)
    }

    /**
     * 「播放」按钮播整份列表：随机模式下第一首也随机，
     * 否则用户点了随机再去点播放，永远还是从列表第一首开始。
     */
    fun playList(list: List<Track>, title: String, startAtMs: Long = 0L) {
        if (list.isEmpty()) return
        val first = if (playMode == PlayMode.SHUFFLE) list.random() else list.first()
        playFromList(list, first, title, startAtMs)
    }

    fun cyclePlayMode() {
        val mode = playMode.next()
        playMode = mode
        prefs.edit().putString("play_mode", mode.key).apply()
        rebuildPlayOrder(reshuffle = mode == PlayMode.SHUFFLE)
        showToast(mode.label)
    }

    /**
     * 播放顺序：列表循环按队列原序；随机播放在切到该模式时把整张表打乱并固定，
     * 之后上一首/下一首都在同一张顺序表里走，不会每次重新抽。
     * 进随机时以「当前这张顺序表」为基准重洗，用户刚排好的顺序一进去就能看出被重新组合过。
     */
    private fun rebuildPlayOrder(reshuffle: Boolean = false, anchor: Track? = currentTrack) {
        val ordered = queue.ifEmpty { tracks }
        if (ordered.isEmpty() && playOrder.isEmpty()) {
            playOrder = emptyList()
            return
        }
        val anchorTrack = anchor?.takeIf { a -> ordered.any { it.id == a.id } || playOrder.any { it.id == a.id } }
        playOrder = when (playMode) {
            PlayMode.SHUFFLE -> {
                // 切模式时以当前这张顺序表为基准（含“插到下一首”加进来的歌）；
                // 换了新列表就按新列表来，不把上一张表的顺序带进来
                val base = if (reshuffle) {
                    playOrder + ordered.filter { o -> playOrder.none { it.id == o.id } }
                } else {
                    ordered
                }
                if (base.isEmpty()) {
                    ordered
                } else {
                    // 正在播的这首留在最前，不打断；其余整段重新洗
                    listOfNotNull(anchorTrack) + shuffledTail(base.filter { it.id != anchorTrack?.id })
                }
            }
            // 切回列表循环：回到队列原序，但“插到下一首”加进来的歌不能丢
            else -> ordered + playOrder.filter { p -> ordered.none { it.id == p.id } }
        }
    }

    /** 小列表随机有可能洗出原样，最多再洗几次，保证切换那一刻看得见变化。 */
    private fun shuffledTail(tail: List<Track>): List<Track> {
        if (tail.size <= 2) return tail.shuffled()
        val ids = tail.map { it.id }
        var out = tail.shuffled()
        repeat(3) {
            if (out.map { it.id } != ids) return out
            out = tail.shuffled()
        }
        return out
    }

    /** 把某首歌插到“当前这首”的后面，马上下一首就播它。 */
    fun playNextTrack(track: Track) {
        known[track.id] = track
        val current = currentTrack
        if (current == null) {
            play(track)
            return
        }
        val order = playOrder.ifEmpty { queue.ifEmpty { tracks } }.toMutableList()
        order.removeAll { it.id == track.id }
        val idx = order.indexOfFirst { it.id == current.id }
        val insertAt = if (idx < 0) 0 else idx + 1
        order.add(insertAt.coerceIn(0, order.size), track)
        playOrder = order
        savePlayOrderState()
        showToast("已放到下一首")
    }

    fun playNext() {
        val order = playOrder.ifEmpty { queue.ifEmpty { tracks } }
        if (order.isEmpty()) return
        val idx = order.indexOfFirst { it.id == currentTrack?.id }
        play(order[if (idx < 0) 0 else (idx + 1) % order.size])
    }

    fun playPrev() {
        val order = playOrder.ifEmpty { queue.ifEmpty { tracks } }
        if (order.isEmpty()) return
        val idx = order.indexOfFirst { it.id == currentTrack?.id }
        play(order[if (idx <= 0) order.size - 1 else idx - 1])
    }

    /** 一首播完：单曲循环重放本首，其余模式按已排好的顺序往下走。 */
    private fun onTrackEnded() {
        currentTrack?.let { track ->
            val total = if (playerDurationMs > 0L) playerDurationMs else track.durationMs
            reportPlayback(track, total, completed = true)
        }
        if (playMode == PlayMode.SINGLE) currentTrack?.let { play(it) } else playNext()
    }

    /** 切歌/重播时重置本首的上报状态：单曲循环每遍都能重新上报。 */
    private fun resetPlaybackReport() {
        reportDone = false
        reportComplete = false
        listenedMs = 0L
    }

    /**
     * 听歌上报：只有登录后才发，实际听满 30 秒先报一次 play，播完再补一次 playend；
     * 同一首同一阶段只报一次，失败最多重试一次，不刷量。
     */
    private fun reportPlayback(track: Track?, playedMs: Long, completed: Boolean) {
        if (track == null || track.songId.isBlank()) return
        if (SearchApi.cookie.isBlank() || loginExpired) return
        if (completed) {
            if (reportComplete) return
        } else {
            if (listenedMs < 30_000L || reportDone) return
        }
        reportDone = true
        if (completed) reportComplete = true
        val total = ((if (track.durationMs > 0L) track.durationMs else playedMs) / 1000L).toInt().coerceAtLeast(1)
        val played = (playedMs / 1000L).toInt().coerceIn(1, total)
        val songId = track.songId
        scope.launch {
            var ok = false
            withContext(Dispatchers.IO) {
                for (attempt in 0 until 2) {
                    ok = runCatching { SearchApi.scrobble(songId, played, total, completed) }
                        .getOrDefault(false)
                    if (ok) break
                    if (attempt == 0) Thread.sleep(1_500L)
                }
            }
            Log.i(
                TAG,
                "scrobble ${if (completed) "playend" else "play"} id=$songId progress=$played/$total ok=$ok"
            )
        }
    }

    fun openQueue() {
        showQueue = true
    }

    fun openComments() {
        val track = currentTrack ?: return
        showComments = true
        if (commentSongId == track.songId && (comments.isNotEmpty() || commentsError != null)) return
        commentSongId = track.songId
        comments = emptyList()
        hotComments = emptyList()
        commentTotal = 0
        commentsError = null
        commentOffset = 0
        commentsHasMore = true
        loadComments(reset = true)
    }

    fun closeComments() {
        showComments = false
        commentJob?.cancel()
        commentsLoading = false
    }

    /** 滚到底继续翻页；匿名额度用完时接口回 -601，就当没有更多。 */
    fun loadMoreComments() {
        if (!commentsLoading && commentsHasMore) loadComments(reset = false)
    }

    private fun loadComments(reset: Boolean) {
        val songId = commentSongId
        if (songId.isBlank()) return
        commentJob?.cancel()
        commentsLoading = true
        commentJob = scope.launch {
            val page = withContext(Dispatchers.IO) {
                runCatching { SearchApi.comments(songId, limit = 30, offset = commentOffset) }
                    .getOrNull()
            }
            if (page == null) {
                commentsLoading = false
                commentsError = "评论加载失败，稍后再试"
                if (reset) {
                    comments = emptyList()
                    hotComments = emptyList()
                }
                return@launch
            }
            // 首次进面板：头像备齐再整批渲染；翻页是往下续，不拦
            if (reset) prefetchCovers((page.hot + page.items).map { it.avatarUrl }, coverAvatarPx)
            if (page.total > 0) commentTotal = page.total
            if (reset) hotComments = page.hot
            val merged = if (reset) page.items else comments + page.items
            // 翻页偶尔会回同一批，按 id 去重，别让列表越长越乱。
            comments = merged.distinctBy { it.id }
            commentOffset = comments.size
            commentsHasMore = page.hasMore && page.items.isNotEmpty()
            if (comments.isEmpty() && hotComments.isEmpty() && reset) commentsError = "还没有评论"
            commentsLoading = false
        }
    }

    fun closeQueue() {
        showQueue = false
    }

    fun seekTo(ms: Long) {
        val d = durationMs
        val target = if (d > 0) ms.coerceIn(0L, d) else ms.coerceAtLeast(0L)
        player.seekTo(target)
        positionMs = target
    }

    /**
     * 重置某首歌的音源：清掉本地整首缓存、已记住的解析地址和本轮失败名单，重新问音源。
     * 正在播的那首会立刻重新拉取并起播；其它歌删掉缓存，下次播放时重新拉。
     */
    fun resetTrackSource(track: Track) {
        known[track.id] = track
        resolvedUrls.remove(track.id)
        downloadJobs.remove(track.id)?.cancel()
        if (currentTrack?.id == track.id) {
            failedSources = mutableSetOf()
            lastAttemptErrored = false
            lastAttemptBadDuration = false
            lastSourceName = null
            lastSourceId = null
            lastQuality = null
            playingLocalId = null
            playerDurationMs = track.durationMs
            positionMs = 0L
            pendingSeekMs = 0L
            playJob?.cancel()
            player.stop()
            playing = true
            setPlayIntent(true)
            playJob = scope.launch {
                withContext(Dispatchers.IO) { offline.delete(track.id) }
                refreshCacheStats()
                resolveAndPlay(track)
            }
            showToast("已重置音源，重新拉取")
        } else {
            scope.launch {
                withContext(Dispatchers.IO) { offline.delete(track.id) }
                refreshCacheStats()
            }
            showToast("已重置，下次播放重新拉取音源")
        }
    }

    /** 从列表里直接收藏/取消收藏：先把这首歌登记进 known，取消收藏后才留得住它的资料。 */
    fun toggleLikeTrack(track: Track) {
        known[track.id] = track
        toggleLike(track.id)
    }

    fun toggleLike(id: String = current.id) {
        if (id == EMPTY.id) return
        val removing = id in likedIds
        val syncTrack = known[id] ?: likedLibrary[id]
        likedIds = if (removing) likedIds - id else likedIds + id
        if (removing) {
            likedLibrary.remove(id)
            likedAt.remove(id)
        } else {
            known[id]?.let { likedLibrary[id] = it }
            likedAt[id] = nextLikedAt()
        }
        prefs.edit().putStringSet("liked", likedIds).apply()
        saveLikedAt()
        saveLikedLibrary()
        // 取消收藏就把离线文件和封面缓存一起删掉，别留着占额度。
        if (removing) {
            forgetLikedFiles(id)
        } else {
            known[id]?.let { track -> scope.launch { ensureOffline(track) } }
        }
        // 登录了就跟网易云账号对齐：收藏同步加，取消收藏同步删
        if (loggedIn && syncTrack != null && syncTrack.songId.isNotBlank()) {
            val songId = syncTrack.songId
            scope.launch {
                val error = withContext(Dispatchers.IO) {
                    runCatching {
                        SearchApi.setSongLike(songId, !removing, accountLikedPlaylistId)
                    }.getOrElse { "网络异常" }
                }
                if (error != null) {
                    showToast(if (removing) "本机已取消，网易云同步失败：$error" else "本机已收藏，网易云同步失败：$error")
                } else {
                    // 记下这台设备已经在云端的收藏，下次同步才分得清“别处删了”和“本地新加的”。
                    val cloud = prefs.getStringSet("liked_synced", emptySet())?.toMutableSet() ?: mutableSetOf()
                    if (removing) cloud.remove(id) else cloud.add(id)
                    prefs.edit().putStringSet("liked_synced", cloud).apply()
                }
            }
        }
    }

    /** 本机取消收藏的连带清理：封面、歌词、评论缓存和离线文件，正在播的那首延后删。 */
    private fun forgetLikedFiles(id: String) {
        known[id]?.coverUrl?.takeIf { it.isNotBlank() }?.let { deleteCoverCache(it) }
        known[id]?.songId?.takeIf { it.isNotBlank() }?.let { songId ->
            scope.launch(Dispatchers.IO) {
                runCatching { lyricFile(songId).delete() }
                runCatching { commentCacheFile(songId).delete() }
            }
        }
        dropCache(id)
    }

    /**
     * 整张歌单导入“我喜欢的音乐”。链接或纯数字 ID 都认，只解析歌单 id。
     * 导入完按两条并发慢慢下整首，没下到的等播放时再补。
     */
    fun importPlaylist(raw: String) {
        if (importing) return
        val id = Regex("""[?&]id=(\d+)""").find(raw)?.groupValues?.get(1)
            ?: Regex("""^\s*(\d{4,})\s*$""").find(raw)?.groupValues?.get(1)
        if (id == null) {
            showToast("没认出歌单 ID，粘链接或数字都行")
            return
        }
        importing = true
        scope.launch {
            val (name, list) = withContext(Dispatchers.IO) {
                runCatching { SearchApi.playlist(id) }.getOrDefault("" to emptyList())
            }
            importing = false
            if (list.isEmpty()) {
                showToast("歌单拉不下来，检查网络或换个链接")
                return@launch
            }
            val merged = likedIds.toMutableSet()
            var added = 0
            // 刚导入的按歌单顺序当作一次收藏，时间从新到旧排在最前
            var t = maxOf(System.currentTimeMillis(), (likedAt.values.maxOrNull() ?: 0L) + list.size + 1L)
            list.forEach { track ->
                known[track.id] = track
                if (merged.add(track.id)) {
                    added++
                    likedLibrary[track.id] = track
                    likedAt[track.id] = t
                    t -= 1L
                }
            }
            likedIds = merged
            prefs.edit().putStringSet("liked", likedIds).apply()
            saveLikedAt()
            saveLikedLibrary()
            val label = name.ifBlank { "歌单" }
            showToast(if (added > 0) "《$label》导入 $added 首，开始下载" else "《$label》里的歌都在收藏里了")
            list.forEach { ensureOffline(it) }
            refreshCacheStats()
        }
    }

    private fun dropCache(id: String) {
        downloadJobs.remove(id)?.cancel()
        resolvedUrls.remove(id)
        if (currentTrack?.id == id) {
            pendingCleanup += id
            return
        }
        scope.launch {
            withContext(Dispatchers.IO) { offline.delete(id) }
            refreshCacheStats()
        }
    }

    /** 切歌/播完后清掉攒下的删除，正在播的那首留着不动。 */
    private fun flushCleanup() {
        if (pendingCleanup.isEmpty()) return
        val ids = pendingCleanup.filter { it != currentTrack?.id }
        if (ids.isEmpty()) return
        pendingCleanup.removeAll(ids.toSet())
        scope.launch {
            withContext(Dispatchers.IO) { ids.forEach { offline.delete(it) } }
            refreshCacheStats()
        }
    }

    fun loadRankings() {
        if (rankings.isNotEmpty() || rankingLoading) return
        rankingLoading = true
        scope.launch {
            val list = withContext(Dispatchers.IO) { runCatching { SearchApi.rankings() }.getOrDefault(emptyList()) }
            prefetchCovers(list.map { it.coverUrl }, coverTilePx)
            rankings = list
            rankingLoading = false
        }
    }

    fun openRanking(item: RankItem) {
        showRanking = true
        rankTitle = item.name
        rankCover = item.coverUrl
        rankTracks = emptyList()
        rankLoading = true
        if (ExternalChartApi.isExternal(item.id)) {
            openExternalRanking(item)
            return
        }
        scope.launch {
            val (name, list) = withContext(Dispatchers.IO) {
                runCatching { SearchApi.playlist(item.id) }.getOrDefault("" to emptyList())
            }
            if (!showRanking || rankTitle != item.name) return@launch
            prefetchCovers(listOf(item.coverUrl) + list.map { it.coverUrl }, coverRowPx)
            if (!showRanking || rankTitle != item.name) return@launch
            if (name.isNotBlank()) rankTitle = name
            rankTracks = list
            list.forEach { known[it.id] = it }
            rankLoading = false
        }
    }

    /**
     * 站外榜：官网只给「歌名 + 艺人」，没有网易云 songId。
     * 这里先按榜位把条目摆出来（可点），播放时再按歌名艺人反查网易云 songId，
     * 反查不到就如实提示，不静默跳过。
     */
    private fun openExternalRanking(item: RankItem) {
        scope.launch {
            val entries = withContext(Dispatchers.IO) {
                runCatching { ExternalChartApi.fetch(item.id, 50) }.getOrDefault(emptyList())
            }
            if (!showRanking || rankTitle != item.name) return@launch
            val tracks = entries.map { e ->
                val id = "${item.id}:${e.rank}"
                Track(
                    id = id,
                    title = e.title,
                    artist = e.artist,
                    album = "",
                    durationMs = 0L,
                    coverStart = Art.gradient(id).first,
                    coverEnd = Art.gradient(id).second,
                    sourceName = item.name,
                    songId = "",
                    platform = "wy",
                    coverUrl = e.coverUrl,
                )
            }
            prefetchCovers(listOf(item.coverUrl) + tracks.map { it.coverUrl }, coverRowPx)
            if (!showRanking || rankTitle != item.name) return@launch
            rankTracks = tracks
            rankLoading = false
        }
    }

    fun closeRanking() {
        showRanking = false
    }

    fun toggleSource(id: String) {
        sources = sources.map { if (it.id == id) it.copy(enabled = !it.enabled) else it }
        val disabled = sources.filter { !it.enabled }.map { it.id }.toSet()
        prefs.edit().putStringSet("disabled_sources", disabled).apply()
    }

    /** 拖动排序落地：按给定 id 顺序重排并落盘，冷启动按存下的顺序还原。 */
    fun reorderSources(ids: List<String>) {
        if (ids.isEmpty()) return
        val byId = sources.associateBy { it.id }
        val next = ids.mapNotNull { byId[it] } + sources.filter { it.id !in ids }
        if (next.map { it.id } == sources.map { it.id }) return
        sources = next
        prefs.edit().putString("source_order", next.joinToString(",") { it.id }).apply()
    }

    /**
     * 音源自适应排序：某家把这首歌放出来了就顶到第一位（下次先问它），
     * 某家没放出来就踢到最末（下次最后才轮到它）。顺序落盘，冷启动沿用。
     * 换源循环里同一平台档位内按这个顺序取，所以下一首立刻受益。
     */
    private fun rankSource(id: String, toFront: Boolean) {
        val cur = sources.map { it.id }
        if (id !in cur) return
        val next = if (toFront) listOf(id) + cur.filter { it != id } else cur.filter { it != id } + listOf(id)
        if (next == cur) return
        val byId = sources.associateBy { it.id }
        sources = next.mapNotNull { byId[it] }
        prefs.edit().putString("source_order", next.joinToString(",")).apply()
        Log.i(TAG, "source order ${if (toFront) "front" else "last"}: $id -> ${next.joinToString()}")
    }

    /**
     * 只有这家自己说「没有这首歌 / 所有源均失败」才把它踢到最末。
     * 超时、SSL 握手失败这些是网络在抖，不是它的错——照样踢的话，
     * 网络一抖所有音源都被洗牌，排第一的好源反而被挤下去。
     */
    /** 这家脚本是不是明确说了「没有这首歌」。超时、握手失败这些网络抖动不算。 */
    private fun isUnsupported(id: String): Boolean {
        val reason = engine.lastFailure(id).orEmpty()
        return reason.contains("NOT_FOUND", true) || reason.contains("所有源均失败")
    }

    private fun demoteIfUnsupported(id: String) {
        if (isUnsupported(id)) rankSource(id, toFront = false)
    }

    /** 本地存的音源顺序；没拖过就是空，保持引擎给的原始顺序。 */
    private fun savedOrder(): List<String> =
        prefs.getString("source_order", "").orEmpty().split(',').filter { it.isNotBlank() }

    /** 按用户排过的顺序铺开，没登记的新音源接在末尾（stable sort 保留原相对顺序）。 */
    private fun ordered(list: List<AudioSource>): List<AudioSource> {
        if (list.size < 2) return list
        val order = savedOrder()
        if (order.isEmpty()) return list
        val rank = order.withIndex().associate { (index, id) -> id to index }
        return list.sortedBy { rank[it.id] ?: Int.MAX_VALUE }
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
            // 脚本还没 inited 时问它只会立刻回“脚本未就绪”，先等它起来（冷启动刚开 App 时很常见）
            if (!engine.isInited(id)) {
                withTimeoutOrNull(ENGINE_WARMUP_MS) {
                    while (!engine.isInited(id)) delay(100)
                }
            }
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

    /** 扫一遍离线目录：多少首能整首播、一共占了多少字节。 */
    suspend fun refreshCacheStats() {
        cacheScanning = true
        val keep = likedIds
        val (fixed, clearable) = withContext(Dispatchers.IO) { offline.statsSplit(keep) }
        fixedCacheSongs = fixed.first
        fixedCacheBytes = fixed.second
        clearableCacheSongs = clearable.first
        clearableCacheBytes = clearable.second
        cacheSongs = fixed.first + clearable.first
        cacheBytes = fixed.second + clearable.second
        cacheScanning = false
    }

    /** 只清无关缓存：收藏歌曲的整首文件不动，避免点了清理还得重新下载。 */
    fun clearCache() {
        scope.launch {
            cacheScanning = true
            // 先复制一份再取消，任务自己 remove 会改 map，边遍历边改会崩。
            downloadJobs.values.toList().forEach { job ->
                if (job.isActive && downloadJobs.entries.none { it.value === job && it.key in likedIds }) {
                    job.cancel()
                }
            }
            val keep = likedIds
            withContext(Dispatchers.IO) { offline.clearExcept(keep) }
            refreshCacheStats()
            showToast("已清理无关缓存，收藏歌曲保留")
        }
    }

    fun openSettings() {
        showSettings = true
        scope.launch { refreshCacheStats() }
    }

    fun closeSettings() {
        showSettings = false
    }

    /** 打开音源库（含已导入音源与管理）：先用落盘/内置快照立刻铺出来，再静默拉一次最新清单。 */
    fun openLibrary() {
        if (libraryCatalog == null) libraryCatalog = library.catalog()
        libraryInstalled = library.installed().map { it.id }.toSet()
        showLibrary = true
        scope.launch { updateLibrary() }
    }

    fun closeLibrary() {
        showLibrary = false
    }

    /** 从设置抽屉点进音源库：先关抽屉，否则两层浮层叠着。 */
    fun openSettingsAndLibrary() {
        showSettings = false
        openLibrary()
    }

    /** 提示条到点自动退场；页面侧也给一个显式清空的口子。 */
    fun clearToast() {
        toast = null
    }

    fun showToast(message: String) {
        if (headless) {
            runCatching {
                Toast.makeText(context.applicationContext, message, Toast.LENGTH_SHORT).show()
            }
            return
        }
        toast = message
        scope.launch {
            delay(2_600)
            if (toast == message) toast = null
        }
    }

    private fun updateKnown(track: Track) {
        known[track.id] = track
        if (track.id in likedIds && likedLibrary[track.id] != track) {
            likedLibrary[track.id] = track
            saveLikedLibrary()
        }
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
        recentTracks.forEach { arr.put(trackJson(it)) }
        prefs.edit().putString("recent", arr.toString()).apply()
    }

    private fun loadRecent(): List<Track> {
        val raw = prefs.getString("recent", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                trackFromJson(o)
            }
        }.getOrDefault(emptyList())
    }

    private fun trackJson(t: Track): JSONObject = JSONObject().apply {
        put("id", t.id)
        put("title", t.title)
        put("artist", t.artist)
        put("album", t.album)
        put("duration", t.durationMs)
        put("songId", t.songId)
        put("platform", t.platform)
        put("cover", t.coverUrl)
        put("s", t.coverStart)
        put("e", t.coverEnd)
        put("src", t.sourceName)
    }

    private fun trackFromJson(o: JSONObject): Track = Track(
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
        coverUrl = o.optString("cover"),
    )

    /** 收藏曲目（名字/歌手/封面）按时间倒序落本地，冷启动后列表照样有内容。 */
    private fun saveLikedLibrary() {
        val arr = JSONArray()
        val seen = mutableSetOf<String>()
        likedIds.sortedByDescending { likedAt[it] ?: 0L }.forEach { id ->
            if (!seen.add(id)) return@forEach
            (likedLibrary[id] ?: known[id])?.let { arr.put(trackJson(it)) }
        }
        likedLibrary.values.forEach { t ->
            if (t.id in likedIds && seen.add(t.id)) arr.put(trackJson(t))
        }
        prefs.edit().putString("liked_tracks", arr.toString()).apply()
    }

    /** 收藏时间落本地，按时间倒序展示靠它。 */
    private fun saveLikedAt() {
        val o = JSONObject()
        likedAt.forEach { (id, ts) -> if (id in likedIds) o.put(id, ts) }
        prefs.edit().putString("liked_at", o.toString()).apply()
    }

    private fun loadLikedAt(): Map<String, Long> {
        val raw = prefs.getString("liked_at", null) ?: return emptyMap()
        return runCatching {
            val o = JSONObject(raw)
            o.keys().asSequence().mapNotNull { k ->
                o.optLong(k).takeIf { it > 0L }?.let { k to it }
            }.toMap()
        }.getOrDefault(emptyMap())
    }

    /** 下一次收藏用的时间：严格比已有收藏新，排到最前。 */
    private fun nextLikedAt(): Long =
        maxOf(System.currentTimeMillis(), (likedAt.values.maxOrNull() ?: 0L) + 1L)

    /** 按给定顺序（新→旧）给缺少收藏时间的歌补上时间，补出来的比已有时间都早。 */
    private fun fillMissingLikedAt(orderedIds: List<String>) {
        val missing = orderedIds.filter { it in likedIds && (likedAt[it] ?: 0L) <= 0L }.distinct()
        if (missing.isEmpty()) return
        var t = (likedAt.values.filter { it > 0L }.minOrNull() ?: (System.currentTimeMillis() + 1L)) - 1L
        missing.forEach { id ->
            likedAt[id] = t
            t -= 1L
        }
    }

    private fun loadLikedLibrary(): Map<String, Track> {
        val raw = prefs.getString("liked_tracks", null) ?: return emptyMap()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                trackFromJson(o).takeIf { it.id.isNotBlank() }
            }.associateBy { it.id }
        }.getOrDefault(emptyMap())
    }

    fun initList() {
        if (tracks.isEmpty() && searchQuery.isBlank()) tracks = recentTracks
    }

    /**
     * 界面实例被替换/销毁：停掉落盘循环、摘掉播放器监听、交还通知栏回调。
     * 播放器是进程级的，监听器不摘会一直跟着下一个界面实例一起改状态。
     */
    private fun deactivate() {
        if (!active) return
        active = false
        tickerJob?.cancel()
        tickerJob = null
        runCatching { player.removeListener(playerListener) }
        PlayerHolder.releaseOwner(ownerToken)
    }

    fun release() {
        // 已被新界面接管的旧实例不能再写 last_track/进度，否则回 App 会显示成上一首
        if (active && PlayerHolder.owns(ownerToken)) saveSession()
        deactivate()
        if (activeState?.get() === this) activeState = null
        scope.cancel()
        // 均衡器是进程级的，绑定在播放器 audio session 上；界面销毁不释放，
        // 否则重建时重新挂载会让声音跳一下。
        engine.release()
    }

    companion object {
        /** 播放/换源过程日志。默认 INFO：这台机器上 D 级会被系统吞掉，看不到换源过程。 */
        private const val TAG = "AppState"
        /** 兜底直连在 failedSources 里的占位 id（不是真实脚本）。 */
        private const val DIRECT_SOURCE_ID = "wy-direct"
        /** 进程内当前驱动播放器的界面实例；新的接管时让旧的停手。 */
        private var activeState: WeakReference<AppState>? = null

        /** 桌面快捷方式用：还活着的那份界面状态，有就直接指挥它播，别另起一份。 */
        fun activeOrNull(): AppState? = activeState?.get()
        /** 推荐算法版本，改了算法就 +1，强制当天重算。 */
        private const val DAILY_VERSION = 5
        /** 每家音源从开始解析到必须出声的预算；超时直接换下一家（用户 2026-11-23 定 2 秒）。 */
        private const val ATTEMPT_BUDGET_MS = 2_000L
        /** 冷启动时最多等音源脚本注入多久（这段时间不算进解析预算）。 */
        private const val ENGINE_WARMUP_MS = 10_000L
        /** 所有音源都试完后，对“地址已拿到、只是没出声”的那条流再宽限多久。 */
        private const val FINAL_GRACE_MS = 6_000L
        /** 还有脚本在 init 时，等多久再取一次“还没试过的音源”。 */
        private const val SWITCH_RETRY_MS = 400L
        /** 换源轮次上限：防止脚本一直 init 不了时无限等（每轮至少试一家）。 */
        private const val MAX_SWITCH_ROUNDS = 40
        /** 冷启动重试的宽预算：第一轮全被 2 秒砍掉时，用它再问一遍被砍掉的音源。 */
        private const val COLD_RETRY_BUDGET_MS = 6_000L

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
