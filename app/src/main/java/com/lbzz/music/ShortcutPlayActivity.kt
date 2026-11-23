package com.lbzz.music

import android.app.Activity
import android.content.res.Configuration
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.core.view.WindowInsetsControllerCompat
import com.lbzz.music.data.AppState
import com.lbzz.music.playback.PlayerHolder

/**
 * 桌面快捷方式的落点：不画任何界面，起播后自己结束——声音在后台走，
 * 通知栏/锁屏照常有控制条，不会把 App 的界面拉到前台。
 *
 * - App 本来就在（界面还没销毁）：直接复用那份 AppState，播放状态和回到 App 后完全一致；
 * - App 没在跑：新建一份无界面的 AppState。它自己挂着播放器监听、落盘循环和通知栏回调，
 *   自动切下一首照常；等下次打开 App，界面实例会接管，旧的自动停手。
 *
 * 要等到播放器真正有曲目再结束：Android 12 起，前台播放服务必须趁界面还在前台时拉起，
 * 否则会被系统拒绝，通知栏那张卡就没了。等待期间是透明的，用户看不出区别。
 * 提示一律走系统 Toast（headless），不然没有界面时用户什么都看不到。
 */
class ShortcutPlayActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var state: AppState
    private var waitedMs = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 状态栏/导航栏现在是透明的，压在桌面上；图标明暗必须跟着系统深浅色，
        // 不能还用 App 深色界面那套白图标，否则会看到图标突然翻色。
        val night = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = !night
            isAppearanceLightNavigationBars = !night
        }
        val action = intent?.action ?: return close()
        val live = AppState.activeOrNull()
        state = live ?: AppState(applicationContext).also { it.headless = true }
        when (action) {
            ACTION_DAILY -> state.playDaily()
            ACTION_LIKED -> state.playLiked()
            else -> return close()
        }
        waitForPlayback()
    }

    private fun waitForPlayback() {
        val player = PlayerHolder.peek()
        if ((player?.mediaItemCount ?: 0) > 0) return close()
        // 没登录、没有收藏这类明确没戏的情况：给一点反应时间，别空等
        val pending = state.dailyLoading || state.syncingLikes || state.resolving
        if (waitedMs >= GRACE_MS && !pending) return close()
        if (waitedMs >= MAX_WAIT_MS) return close()
        waitedMs += STEP_MS
        handler.postDelayed(::waitForPlayback, STEP_MS)
    }

    private fun close() {
        handler.removeCallbacksAndMessages(null)
        finish()
        // 透明主题 + 无转场：桌面上看不出发生过什么
        overridePendingTransition(0, 0)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private companion object {
        /** 与 res/xml/shortcuts.xml 里的 action 保持一致。 */
        const val ACTION_DAILY = "com.lbzz.music.action.DAILY"
        const val ACTION_LIKED = "com.lbzz.music.action.LIKED"
        const val STEP_MS = 150L
        const val GRACE_MS = 1_200L
        const val MAX_WAIT_MS = 12_000L
    }
}
