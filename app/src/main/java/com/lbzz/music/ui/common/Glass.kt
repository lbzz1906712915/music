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
import com.lbzz.guard.components.FathomColors
import com.lbzz.guard.components.FathomGlassSurface
import com.lbzz.guard.components.FathomRadius
import com.lbzz.music.data.AppState

/**
 * 抽屉统一底：只压一层很淡的暗纱，保证白字站得住。
 * 真正的"磨砂"由外层面板的玻璃负责（[FathomGlassSurface]）：系统原生 backdrop 直接把
 * 下面的页面画面糊掉，这里不铺近不透明的黑，否则玻璃底下是一块实心黑板，看着就跟普通半透明容器一样。
 */
@Composable
fun GlassBackdrop(
    state: AppState,
    modifier: Modifier = Modifier,
    scrimAlpha: Float = 1f,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier
            .background(Color(0xFF000000).copy(alpha = 0.22f * scrimAlpha))
    ) {
        content()
    }
}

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
                    // 压暗比之前更淡：底下内容要能看见，玻璃才有得采
                    .background(Color(0xFF000000).copy(alpha = 0.28f))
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
                    //
                    // 为什么不再用深色染色：抽屉底下是播放页底部的近黑渐隐，纯黑上模糊还是纯黑，
                    // 深色染色叠在纯黑上也还是纯黑——面板看起来就"完全透明"。
                    // 磨砂必须比背后的黑更亮才看得见，所以这里用白霜：10% 白 + 一道上亮下暗的
                    // 竖向高光，就是一块压在暗背景上的玻璃。
                    shape = RoundedCornerShape(topStart = FathomRadius.sheet, topEnd = FathomRadius.sheet),
                    blurRadius = 40.dp,
                    tint = FathomColors.White,
                    tintAlpha = 0.12f,
                ) {
                    content()
                }
            }
        }
    }
}
