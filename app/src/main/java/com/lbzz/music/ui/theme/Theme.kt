package com.lbzz.music.ui.theme

import androidx.compose.foundation.LocalIndication
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.lbzz.music.ui.common.NoRippleIndication

/**
 * 设计令牌。整 App 只有一套：深色底 + 红色强调（原来是浅色底，2026-11 起统一到深色/透明）。
 * 底色写成近黑，是因为真正的页面背景由封面光晕在后面画，这里只是兜底。
 */
object AppColor {
    val Bg = Color(0xFF0B0B0F)
    val Surface = Color(0xFF16161A)
    val Surface2 = Color(0xFF1E1E24)
    val TextPrimary = Color(0xFFEAF0F6)
    val TextSecondary = Color(0xFF9AA6B2)
    val TextTertiary = Color(0xFF6D7883)
    val Accent = Color(0xFFEC4141)
    val Ok = Color(0xFF1F9E76)
    val Warn = Color(0xFFF08C00)
    val Divider = Color(0xFF2A2A31)
    val SwitchOff = Color(0xFF3A3A42)
    val Dashed = Color(0xFF3A3A42)
    val PlayerBg = Color(0xFF141416)
}

private val DarkColors = darkColorScheme(
    primary = AppColor.Accent,
    onPrimary = Color.White,
    background = Color.Transparent,
    onBackground = AppColor.TextPrimary,
    surface = Color.Transparent,
    onSurface = AppColor.TextPrimary,
    surfaceVariant = AppColor.Surface2,
    onSurfaceVariant = AppColor.TextSecondary,
    outline = AppColor.Divider,
)

val AppTypography = Typography(
    headlineMedium = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold),
    // 组件库的 FathomRow / FathomChip 读这两个样式，缺了会落到 Material 默认（24sp/16sp），行高直接撑开
    headlineSmall = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold),
    titleSmall = TextStyle(fontSize = 15.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 15.sp),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicTheme(content: @Composable () -> Unit) {
    // 全 App 关掉涟漪：点按反馈只由元素自身动画承担。
    // 两条都要：LocalIndication 管原生 clickable，LocalRippleConfiguration 管 Material3 组件内部（开关、菜单项）。
    CompositionLocalProvider(
        LocalIndication provides NoRippleIndication,
        LocalRippleConfiguration provides null,
    ) {
        // 透明档：背景/表面留空，页面自己画的光晕透上来；字色与强调仍然用深色档那一套
        MaterialTheme(colorScheme = DarkColors, typography = AppTypography, content = content)
    }
}
