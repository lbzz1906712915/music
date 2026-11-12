package com.lbzz.music.playback

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.IBinder
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.core.app.NotificationCompat
import androidx.media.app.NotificationCompat.MediaStyle
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.lbzz.music.MainActivity
import com.lbzz.music.R
import com.lbzz.music.ui.common.loadCoverBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * 前台播放服务：常驻通知 + MediaSessionCompat。
 * 系统的媒体卡（下拉通知栏那张）按 PlaybackState 的 actions 决定按钮，
 * 所以这里显式声明上一首/下一首/播放暂停/拖动进度，三个控件才会同时出现。
 */
class PlaybackService : Service() {

    private lateinit var player: ExoPlayer
    private lateinit var mediaSession: MediaSessionCompat
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var artwork: Bitmap? = null
    private var artworkUrl: String? = null
    private var artworkJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        player = PlayerHolder.ensure(this)
        mediaSession = MediaSessionCompat(this, "lbzz-music").apply {
            setCallback(object : MediaSessionCompat.Callback() {
                override fun onPlay() {
                    if (!player.isPlaying) PlayerHolder.onToggle?.invoke()
                }

                override fun onPause() {
                    if (player.isPlaying) player.pause()
                }

                override fun onSkipToNext() {
                    PlayerHolder.onNext?.invoke()
                }

                override fun onSkipToPrevious() {
                    PlayerHolder.onPrev?.invoke()
                }

                override fun onCustomAction(action: String?, extras: android.os.Bundle?) {
                    if (action == CMD_LIKE) {
                        PlayerHolder.onToggleLike?.invoke()
                        updateSession()
                    }
                }

                override fun onSeekTo(pos: Long) {
                    player.seekTo(pos.coerceAtLeast(0L))
                    updateSession()
                }
            })
            isActive = true
        }
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) = updateSession()
            override fun onPlaybackStateChanged(playbackState: Int) = updateSession()
            override fun onMediaMetadataChanged(mediaMetadata: androidx.media3.common.MediaMetadata) {
                loadArtwork(mediaMetadata.artworkUri?.toString().orEmpty())
                updateSession()
            }
        })
        scope.launch {
            while (isActive) {
                if (player.isPlaying) updateSession()
                delay(1000)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            CMD_PREV -> PlayerHolder.onPrev?.invoke()
            CMD_NEXT -> PlayerHolder.onNext?.invoke()
            CMD_TOGGLE -> PlayerHolder.onToggle?.invoke()
            CMD_STOP -> {
                player.pause()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
        }
        startForegroundCompat(buildNotification())
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        scope.cancel()
        mediaSession.isActive = false
        mediaSession.release()
        super.onDestroy()
    }

    /** 同步会话状态（按钮、进度、元数据），再刷新通知。 */
    private fun updateSession() {
        val playing = player.isPlaying
        val actions = PlaybackStateCompat.ACTION_PLAY or
            PlaybackStateCompat.ACTION_PAUSE or
            PlaybackStateCompat.ACTION_PLAY_PAUSE or
            PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS or
            PlaybackStateCompat.ACTION_SKIP_TO_NEXT or
            PlaybackStateCompat.ACTION_SEEK_TO
        val state = when {
            player.playbackState == Player.STATE_BUFFERING -> PlaybackStateCompat.STATE_BUFFERING
            playing -> PlaybackStateCompat.STATE_PLAYING
            player.playbackState == Player.STATE_ENDED -> PlaybackStateCompat.STATE_STOPPED
            else -> PlaybackStateCompat.STATE_PAUSED
        }
        val liked = PlayerHolder.isLiked?.invoke() == true
        mediaSession.setPlaybackState(
            PlaybackStateCompat.Builder()
                .setActions(actions)
                .setState(state, player.currentPosition.coerceAtLeast(0L), if (playing) 1f else 0f)
                .addCustomAction(
                    PlaybackStateCompat.CustomAction.Builder(
                        CMD_LIKE,
                        if (liked) "取消收藏" else "收藏",
                        if (liked) R.drawable.ic_heart_filled else R.drawable.ic_heart_outline
                    ).build()
                )
                .build()
        )
        mediaSession.setMetadata(
            MediaMetadataCompat.Builder()
                .putString(MediaMetadataCompat.METADATA_KEY_TITLE, player.mediaMetadata.title?.toString().orEmpty())
                .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, player.mediaMetadata.artist?.toString().orEmpty())
                .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, player.duration.coerceAtLeast(0L))
                .apply {
                    val artUri = player.mediaMetadata.artworkUri?.toString().orEmpty()
                    if (artUri.isNotBlank()) {
                        putString(MediaMetadataCompat.METADATA_KEY_ALBUM_ART_URI, artUri)
                        putString(MediaMetadataCompat.METADATA_KEY_ART_URI, artUri)
                    }
                    artwork?.let {
                        putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, it)
                        putBitmap(MediaMetadataCompat.METADATA_KEY_ART, it)
                    }
                }
                .build()
        )
        if (player.mediaItemCount > 0 || player.playbackState != Player.STATE_IDLE) {
            startForegroundCompat(buildNotification())
        }
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(): Notification {
        val meta = player.mediaMetadata
        val title = meta.title?.toString().orEmpty().ifBlank { "未在播放" }
        val artist = meta.artist?.toString().orEmpty()
        val duration = player.duration.coerceAtLeast(0L)
        val position = player.currentPosition.coerceAtLeast(0L)
        val percent = if (duration > 0) (position * 1000 / duration).toInt().coerceIn(0, 1000) else 0
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(artist)
            .setContentIntent(openApp())
            .setDeleteIntent(actionIntent(CMD_STOP))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setSubText(if (duration > 0) "${mmss(position)} / ${mmss(duration)}" else null)
            .setProgress(1000, percent, false)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(R.drawable.ic_flat_prev, "上一首", actionIntent(CMD_PREV))
            .addAction(
                if (player.isPlaying) R.drawable.ic_flat_pause else R.drawable.ic_flat_play,
                if (player.isPlaying) "暂停" else "播放",
                actionIntent(CMD_TOGGLE)
            )
            .addAction(R.drawable.ic_flat_next, "下一首", actionIntent(CMD_NEXT))
            .setStyle(
                MediaStyle()
                    .setMediaSession(mediaSession.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2)
            )
        artwork?.let { builder.setLargeIcon(it) }
        return builder.build()
    }

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        this, 0, Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun actionIntent(action: String): PendingIntent = PendingIntent.getService(
        this, action.hashCode(), Intent(this, PlaybackService::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    /** 封面异步载入，拿到后更新一次会话与通知，锁屏/媒体卡才有大图。 */
    private fun loadArtwork(url: String) {
        if (url.isBlank() || url == artworkUrl) return
        artworkUrl = url
        artworkJob?.cancel()
        artworkJob = scope.launch {
            val bmp = loadCoverBitmap(url, 320)
            if (bmp != null && artworkUrl == url) {
                artwork = bmp
                updateSession()
            }
        }
    }

    private fun mmss(ms: Long): String {
        val total = (ms / 1000L).coerceAtLeast(0L)
        return "%d:%02d".format(total / 60, total % 60)
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            setShowBadge(false)
            description = "播放控制"
        }
        manager.createNotificationChannel(channel)
    }

    private companion object {
        const val CHANNEL_ID = "music_playback"
        const val NOTIFICATION_ID = 0x4D55
        const val CMD_PREV = "lbzz.music.prev"
        const val CMD_NEXT = "lbzz.music.next"
        const val CMD_TOGGLE = "lbzz.music.toggle"
        const val CMD_STOP = "lbzz.music.stop"
        const val CMD_LIKE = "lbzz.music.like"
    }
}
