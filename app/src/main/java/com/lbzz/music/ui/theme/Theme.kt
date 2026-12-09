package com.lbzz.music.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import androidx.compose.foundation.LocalIndication
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.lbzz.guard.components.FathomTheme
import com.lbzz.guard.components.FathomThemeMode
import com.lbzz.guard.components.FathomThemeState
import com.lbzz.music.ui.common.NoRippleIndication

/**
 * 设计令牌。强调色仍用聆自己的红；底与字色跟组件库主题档走：
 * 深色档 = 封面光晕透上来的透明底，浅色档 = 组件库的米灰纸面。
 */
object AppColor {
    val Accent = Color(0xFFEC4141)
    val Ok = Color(0xFF1F9E76)
    val Warn = Color(0xFFF08C00)

    /** 图标那三根渐变竖条的两端颜色（ic_launcher_foreground.xml），加载动画按它取色。 */
    val BarStart = Color(0xFF8B6BFF)
    val BarEnd = Color(0xFF22C7D6)
}

/**
 * 主题三档，文案与组件库的分段选择一致：跟随 / 深色 / 浅色。
 * 聆的「深色」就是透明档（黑雾玻璃压在封面光晕上），不是组件库的实心深色面板。
 */
enum class AppThemeChoice(val label: String) {
    Follow("跟随"),
    Dark("深色"),
    Light("浅色"),
}

/**
 * 主题档持久化。主题要在 setContent 之前就定下来（原生 View 取的是创建时的颜色），
 * 所以单独放一个读写口，Activity 启动与设置里的分段选择共用同一份键。
 */
object AppThemeStore {
    private const val PREFS = "music_state"
    private const val KEY_CHOICE = "theme_choice"
    /** 旧版布尔键，只用来迁移已装用户的选择。 */
    private const val KEY_LIGHT = "light_theme"

    fun choice(context: Context): AppThemeChoice {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val saved = prefs.getString(KEY_CHOICE, null)
        if (saved != null) {
            return runCatching { AppThemeChoice.valueOf(saved) }.getOrDefault(AppThemeChoice.Follow)
        }
        // 迁移：以前只有"浅色模式"一个开关，开着就是浅色，关着就是深色
        return if (prefs.getBoolean(KEY_LIGHT, false)) AppThemeChoice.Light else AppThemeChoice.Dark
    }

    fun setChoice(context: Context, value: AppThemeChoice) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_CHOICE, value.name).apply()
    }

    /** 系统当前是不是深色（跟随档用）。 */
    fun isSystemDark(context: Context): Boolean =
        (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

    /** 这个档位最终落不落浅色。 */
    fun isLight(context: Context, choice: AppThemeChoice = choice(context)): Boolean = when (choice) {
        AppThemeChoice.Light -> true
        AppThemeChoice.Dark -> false
        AppThemeChoice.Follow -> !isSystemDark(context)
    }

    /**
     * 把档位写进组件库，必须在 setContent 之前调用；返回最终是不是浅色，供系统栏图标用。
     */
    fun apply(context: Context, choice: AppThemeChoice = choice(context)): Boolean {
        val light = isLight(context, choice)
        if (light) FathomThemeState.applyDark(false) else FathomThemeState.applyTransparent()
        return light
    }
}

private val DarkColors = darkColorScheme(
    primary = AppColor.Accent,
    onPrimary = Color.White,
    background = Color.Transparent,
    onBackground = Color(0xFFEAF0F6),
    surface = Color.Transparent,
    onSurface = Color(0xFFEAF0F6),
    surfaceVariant = Color(0xFF1E1E24),
    onSurfaceVariant = Color(0xFF9AA6B2),
    outline = Color(0xFF2A2A31),
)

/** 浅色档：米灰纸面 + 墨色字，和组件库浅色档对齐；页面底仍由光晕画，这里只是兜底。 */
private val LightColors = lightColorScheme(
    primary = AppColor.Accent,
    onPrimary = Color.White,
    background = Color.Transparent,
    onBackground = Color(0xFF121719),
    surface = Color.Transparent,
    onSurface = Color(0xFF121719),
    surfaceVariant = Color(0xFFEFEDE8),
    onSurfaceVariant = Color(0xFF3C4753),
    outline = Color(0xFFDAD6CE),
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
        // 字体与字距直接用组件库这套（Inter + FathomText 刻度），页面只管语义层级。
        FathomTheme {
            // 外层只改调色板：强调色用聆的红，页面底透明让封面光晕透上来。
            MaterialTheme(
                colorScheme = if (FathomThemeState.mode == FathomThemeMode.Light) LightColors else DarkColors,
                typography = MaterialTheme.typography,
                content = content,
            )
        }
    }

    // 系统栏图标跟着主题档走：浅色档用深色图标，深色/透明档用浅色。
    val view = LocalView.current
    val light = FathomThemeState.mode == FathomThemeMode.Light
    SideEffect {
        val activity = view.context.findActivity() ?: return@SideEffect
        WindowCompat.getInsetsController(activity.window, view).apply {
            isAppearanceLightStatusBars = light
            isAppearanceLightNavigationBars = light
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
