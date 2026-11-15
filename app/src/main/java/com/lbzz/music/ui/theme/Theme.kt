package com.lbzz.music.ui.theme

import androidx.compose.foundation.LocalIndication
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.lbzz.music.ui.common.NoRippleIndication

/** 设计令牌：与 .tmp/music-app-android-spec.md 的 colors.xml 一一对应。 */
object AppColor {
    val Bg = Color(0xFFF7F7F9)
    val Surface = Color(0xFFFFFFFF)
    val Surface2 = Color(0xFFF1F2F4)
    val TextPrimary = Color(0xFF16181C)
    val TextSecondary = Color(0xFF8B8F99)
    val TextTertiary = Color(0xFFB4B8C1)
    val Accent = Color(0xFFEC4141)
    val Ok = Color(0xFF1F9E76)
    val Warn = Color(0xFFF08C00)
    val Divider = Color(0xFFEDEEF1)
    val SwitchOff = Color(0xFFD9DBE1)
    val Dashed = Color(0xFFD3D6DD)
    val PlayerBg = Color(0xFF141416)
}

private val LightColors = lightColorScheme(
    primary = AppColor.Accent,
    onPrimary = Color.White,
    background = AppColor.Bg,
    onBackground = AppColor.TextPrimary,
    surface = AppColor.Surface,
    onSurface = AppColor.TextPrimary,
    surfaceVariant = AppColor.Surface2,
    onSurfaceVariant = AppColor.TextSecondary,
    outline = AppColor.Divider,
)

val AppTypography = Typography(
    headlineMedium = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold),
    titleSmall = TextStyle(fontSize = 15.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold),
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
        MaterialTheme(colorScheme = LightColors, typography = AppTypography, content = content)
    }
}
