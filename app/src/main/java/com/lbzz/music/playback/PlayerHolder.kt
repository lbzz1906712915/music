package com.lbzz.music.playback

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer

/**
 * 全进程唯一的播放器实例：前台服务（MediaSessionService）和界面共用同一个 ExoPlayer，
 * 这样锁屏/通知栏和 App 内的播放状态天然一致，不需要两套。
 */
object PlayerHolder {

    private var instance: ExoPlayer? = null

    /** 起停时的淡入淡出时长：太短仍像硬切，太长会拖慢手感。 */
    private const val FADE_MS = 200L
    private const val FADE_FRAME_MS = 16L
    private val fadeHandler = Handler(Looper.getMainLooper())
    /** 每次淡变都换号：新的淡变一开始，旧的逐帧回调自己停。 */
    private var fadeToken = 0
    /** prepare 之后才异步出声的路径（切歌、换源）先静音，等真出声再淡入。 */
    private var pendingFadeIn = false

    /**
     * 淡出中：还没真正 pause，播放器的 isPlaying 仍为 true。
     * 界面据此把这一下点按当成"恢复"而不是"再暂停"，连点不会卡在暂停态。
     */
    var isPausing = false
        private set

    /** 通知栏按钮回调：由 AppState 在初始化时挂上。 */
    var onPrev: (() -> Unit)? = null
    var onNext: (() -> Unit)? = null
    var onToggle: (() -> Unit)? = null
    /** 通知栏/锁屏的收藏按钮：查询当前是否已收藏 + 切换。 */
    var isLiked: (() -> Boolean)? = null
    var onToggleLike: (() -> Unit)? = null

    /**
     * 当前驱动播放器的界面状态实例（AppState）。
     * 界面可能因为重建/重复启动出现两个实例，回调只能归最后接管的那个；
     * 旧实例销毁时也不能把新实例刚挂上的回调清掉。
     */
    private var owner: Any? = null

    fun claim(o: Any) {
        owner = o
    }

    fun owns(o: Any): Boolean = owner === o

    fun releaseOwner(o: Any) {
        if (owner !== o) return
        owner = null
        onPrev = null
        onNext = null
        onToggle = null
        isLiked = null
        onToggleLike = null
    }

    fun ensure(context: Context): ExoPlayer {
        instance?.let { return it }
        // 起播门槛调低：默认要攒 2.5 秒缓冲才出声，等它攒够，App 这边 2 秒换源的判据早就触发了。
        // 0.8 秒就开声，之后边放边缓；卡住重新缓冲时攒 2 秒再续，不掉音质也不干等。
        val loadControl = DefaultLoadControl.Builder()
            // 最小/最大缓冲沿用 ExoPlayer 默认的 50 秒，只改“攒多少才开始出声”这两个门槛
            .setBufferDurationsMs(50_000, 50_000, 800, 2_000)
            .build()
        val player = ExoPlayer.Builder(context.applicationContext)
            .setLoadControl(loadControl)
            .build()
        player.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build(),
            true
        )
        player.setHandleAudioBecomingNoisy(true)
        // 先静音起播的路径在这里补上淡入：prepare 完成后真正出声的那一帧才开始爬音量
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying && pendingFadeIn) {
                    pendingFadeIn = false
                    fadeTo(player, 1f)
                }
            }
        })
        instance = player
        return player
    }

    /** 续播：从静音爬到满音量，不"啪"一下出声；连点时旧的淡变自动作废。 */
    fun fadeInPlay(player: ExoPlayer) {
        isPausing = false
        pendingFadeIn = false
        player.volume = 0f
        runCatching { player.play() }
        fadeTo(player, 1f)
    }

    /** 暂停：先把声音压没再暂停，不"啪"一下断掉。没出声时直接停，不用空等 200ms。 */
    fun fadeOutPause(player: ExoPlayer) {
        isPausing = false
        pendingFadeIn = false
        fadeToken++
        if (!player.isPlaying) {
            runCatching { player.pause() }
            return
        }
        isPausing = true
        fadeTo(player, 0f) {
            runCatching { player.pause() }
            isPausing = false
        }
    }

    /** 新媒资 prepare 前先静音：等真正出声那一刻再由监听器淡入（切歌、换源都走这里）。 */
    fun armFadeIn(player: ExoPlayer) {
        // 作废可能还在跑的淡出：它到点会 pause，把刚接上的新歌按死在缓冲里
        fadeToken++
        isPausing = false
        player.volume = 0f
        pendingFadeIn = true
    }

    /**
     * 逐帧改 ExoPlayer 的音量（0..1）。
     *
     * 用主线程 Handler 而不是协程：setVolume 必须在播放器线程上调，这里和界面/服务同在主线程，
     * 不需要再切线程。每次开淡变先换号，旧回调看到号不对就自己停，连点不会叠两层。
     */
    private fun fadeTo(player: ExoPlayer, target: Float, onEnd: () -> Unit = {}) {
        val token = ++fadeToken
        val from = player.volume
        val start = SystemClock.uptimeMillis()
        val step = object : Runnable {
            override fun run() {
                if (token != fadeToken) return
                val t = ((SystemClock.uptimeMillis() - start).toFloat() / FADE_MS).coerceIn(0f, 1f)
                player.volume = from + (target - from) * t
                if (t < 1f) fadeHandler.postDelayed(this, FADE_FRAME_MS) else onEnd()
            }
        }
        step.run()
    }

    fun peek(): ExoPlayer? = instance

    /** 开始播放时把播放服务拉起来，让通知栏/锁屏拿到会话。 */
    fun startService(context: Context) {
        runCatching {
            val intent = Intent(context, PlaybackService::class.java)
            ContextCompat.startForegroundService(context.applicationContext, intent)
        }
    }
}
