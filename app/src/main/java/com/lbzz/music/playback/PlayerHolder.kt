package com.lbzz.music.playback

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer

/**
 * 全进程唯一的播放器实例：前台服务（MediaSessionService）和界面共用同一个 ExoPlayer，
 * 这样锁屏/通知栏和 App 内的播放状态天然一致，不需要两套。
 */
object PlayerHolder {

    private var instance: ExoPlayer? = null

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
        val player = ExoPlayer.Builder(context.applicationContext).build().apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                true
            )
            setHandleAudioBecomingNoisy(true)
        }
        instance = player
        return player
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
