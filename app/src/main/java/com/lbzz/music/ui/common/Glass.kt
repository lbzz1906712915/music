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
import com.lbzz.music.data.AppState

/**
 * 抽屉统一底：近乎不透明的黑，留一点点透明度透出底下一点光。
 * 不再做调色板背景和模糊——滑出时只画一块纯色，开销可以忽略。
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
            .background(Color(0xFF0A0A0D).copy(alpha = scrimAlpha))
    ) {
        content()
    }
}

/**
 * 统一的底部抽屉：整屏压暗 + 从下往上滑出的圆角面板。
 * 面板背景由内容自己决定（GlassBackdrop 就是近乎纯黑的底），不再叠背景图和模糊。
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
                    .background(Color(0xFF0B0B0F).copy(alpha = 0.45f))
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
                Box(
                    Modifier
                        .then(
                            if (isTablet) Modifier.fillMaxWidth(0.5f)
                            else Modifier.fillMaxWidth()
                        )
                        .fillMaxHeight(heightFraction)
                        .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
                        // 手势挡板：面板里没放控件的地方（标题、留白）不再把手势漏给下层，
                        // 否则在抽屉上左右滑会把底下的页面翻走，接着上下滑就像被卡住
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) { awaitPointerEvent() }
                            }
                        },
                    content = content
                )
            }
        }
    }
}
