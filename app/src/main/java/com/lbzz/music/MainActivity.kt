package com.lbzz.music

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableIntStateOf
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import com.lbzz.music.ui.MusicApp
import com.lbzz.music.ui.theme.AppThemeStore
import com.lbzz.music.ui.theme.MusicTheme
import com.lbzz.guard.update.FathomUpdateGate
import com.lbzz.guard.update.UpdateCenter
import com.lbzz.guard.components.FathomFonts

class MainActivity : ComponentActivity() {

    /**
     * 从系统媒体卡 / 通知栏点回 App 时 +1。
     * 界面据此切回播放页，并按播放器真实状态刷新曲目，避免显示成落盘缓存里的另一首。
     */
    private val openRequest = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        WindowCompat.getInsetsController(window, window.decorView).apply {
            // 整屏压在封面光晕上，系统栏图标一律浅色（深色图标在光晕上看不清）
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        requestNotificationPermission()
        // 组件库（:gallery:components）取色走 FathomThemeState：聆整屏都压在封面光晕上，
        // 取透明档——卡片、抽屉、浮层只留一层玻璃，背景从下面透上来。
        FathomFonts.init(applicationContext)
        // 主题档存在本地：跟随系统 / 深色（透明档）/ 浅色（白雾玻璃）
        val light = AppThemeStore.apply(this)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            // 浅色档底是白雾，系统栏图标得用深色；深色/透明档仍用浅色
            isAppearanceLightStatusBars = light
            isAppearanceLightNavigationBars = light
        }
        setContent {
            MusicTheme {
                FathomUpdateGate {
                    MusicApp(openRequest = openRequest.intValue)
                }
            }
        }
    }

    /**
     * 已经在同一个任务里时（singleTop）系统媒体卡会走这里，不会另起一份界面。
     * 不处理的话旧实例留在后台，两份界面共用同一个播放器，状态就会互相顶。
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openRequest.intValue++
    }

    /** Android 13 起通知要运行时权限，播放控制的通知栏才有得显示。 */
    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1001)
    }

    override fun onResume() {
        super.onResume()
        // 下载完成时只有前台才能直接拉起安装器（Android 10 起禁止后台启动 Activity）
        UpdateCenter.foreground = true
    }

    override fun onPause() {
        UpdateCenter.foreground = false
        super.onPause()
    }
}
