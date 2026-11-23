package com.lbzz.music.ui.common

import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.lbzz.guard.components.FathomGlass
import com.lbzz.guard.components.FathomGlassMist
import com.lbzz.guard.components.FathomGlassSurface
import com.lbzz.guard.components.FathomRadius
import com.lbzz.guard.components.FathomThemeMode
import com.lbzz.guard.components.FathomThemeState

/**
 * 统一的底部抽屉：整屏压暗 + 从下往上滑出的玻璃面板。
 * 面板本体就是一块真玻璃（系统原生 backdrop 模糊 + 着色 + 边光），内容不要再铺自己的底。
 */
@Composable
fun GlassBottomSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    heightFraction: Float = 0.55f,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        // 关闭时整层不参与组合，避免一层看不见的压暗挡住手势
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(durationMillis = 320, easing = FastOutSlowInEasing)),
            exit = fadeOut(tween(durationMillis = 240, easing = FastOutSlowInEasing)),
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    // 压暗层：只做"缩一层"的暗示，不能把底下画面压死——玻璃要采得到颜色，
                    // 压到 0.28 时透过抽屉看出去是一片暗，观感就是"黑板、不是玻璃"
                    .background(Color(0xFF000000).copy(alpha = 0.12f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss
                    )
            )
        }
        AnimatedVisibility(
            visible = visible,
            enter = slideInVertically(
                initialOffsetY = { it },
                animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing)
            ),
            exit = slideOutVertically(
                targetOffsetY = { it },
                animationSpec = tween(durationMillis = 190, easing = FastOutSlowInEasing)
            ),
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                // 平板上面板只占一半宽度并居中，不再整屏宽向上滑
                val isTablet =
                    androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 600
                // 面板本体是一块玻璃：形状、模糊、边光都交给组件库，
                // 内容自己那层暗纱（GlassBackdrop）已经很薄，光学全靠这里
                FathomGlassSurface(
                    modifier = Modifier
                        .then(
                            if (isTablet) Modifier.fillMaxWidth(0.5f)
                            else Modifier.fillMaxWidth()
                        )
                        .fillMaxHeight(heightFraction)
                        // 手势挡板：面板里没放控件的地方（标题、留白）不再把手势漏给下层，
                        // 否则在抽屉上左右滑会把底下的页面翻走，接着上下滑就像被卡住
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) { awaitPointerEvent() }
                            }
                        },
                    // 抽屉的玻璃要比卡片"厚"：模糊 40dp，底下的歌名/封面糊成一片色块。
                    // 大面板必须点名白雾，不能跟主题自动：聆的深色档是透明档（页面底是近黑的
                    // 封面光晕），Auto 的黑雾压在纯黑上跟没做玻璃一样，整块面板成了黑板
                    // ——2026-11-23 用户报「所有抽屉透明效果都没了」就是这个。
                    shape = RoundedCornerShape(topStart = FathomRadius.sheet, topEnd = FathomRadius.sheet),
                    blurRadius = 40.dp,
                    mist = FathomGlassMist.White,
                    // 深色/透明档用组件库的大面板浓度（0.10）：只提一层薄磨砂，底下画面照样透。
                    // 浅色档要多盖一点，深色字压在封面的深色画面上才站得住；但仍留一半以上透光，
                    // 不要盖成实心白板。
                    mistAlpha = if (FathomThemeState.mode == FathomThemeMode.Light) {
                        FathomGlass.defaultMistAlpha(FathomGlassMist.White)
                    } else {
                        FathomGlass.drawerMistAlpha
                    },
                    // 玻璃背板：面板里的卡片、幽灵按钮自动切玻璃，雾沿用面板这一档白雾
                    // （组件库 LocalFathomGlassPanel / LocalFathomGlassMist）。
                    panel = true,
                ) {
                    content()
                }
            }
        }
    }
}
