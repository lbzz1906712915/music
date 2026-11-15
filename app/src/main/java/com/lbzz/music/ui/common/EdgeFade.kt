package com.lbzz.music.ui.common

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer

/**
 * 滚动列表的边缘渐隐（组件库能力）。
 *
 * 设计理念：只有当那一侧确实还有被截断的内容（还能继续滚）时，边缘才轻微糊一下，
 * 用来提示"上面/下面还有东西"；一旦滚到顶或滚到底，那一侧已经没有内容了，
 * 就不要再糊，否则会把真正的第一条/最后一条切掉——能看见的内容必须清晰。
 *
 * 用法：
 * ```
 * val listState = rememberLazyListState()
 * LazyColumn(
 *     state = listState,
 *     modifier = Modifier.scrollingEdgeFade(listState)
 * )
 * ```
 *
 * @param state 列表的 [LazyListState]，用它判断上下两侧是否还有内容
 * @param enabled 关掉就完全不糊（例如整屏不滚动的小面板）
 * @param topFraction 顶部渐隐占列表高度的比例，越小越"轻微"
 * @param bottomFraction 底部渐隐占列表高度的比例
 */
fun Modifier.scrollingEdgeFade(
    state: LazyListState,
    enabled: Boolean = true,
    topFraction: Float = 0.06f,
    bottomFraction: Float = 0.06f,
): Modifier = composed {
    if (!enabled) return@composed this

    val canScrollUp by remember(state) { derivedStateOf { state.canScrollBackward } }
    val canScrollDown by remember(state) { derivedStateOf { state.canScrollForward } }

    val stops: Array<Pair<Float, Color>>? = when {
        canScrollUp && canScrollDown -> arrayOf(
            0f to Color.Transparent,
            topFraction to Color.Black,
            (1f - bottomFraction) to Color.Black,
            1f to Color.Transparent,
        )
        canScrollUp -> arrayOf(
            0f to Color.Transparent,
            topFraction to Color.Black,
            1f to Color.Black,
        )
        canScrollDown -> arrayOf(
            0f to Color.Black,
            (1f - bottomFraction) to Color.Black,
            1f to Color.Transparent,
        )
        // 两侧都没有截断内容：整块清晰，不需要渐隐
        else -> null
    }

    if (stops == null) {
        this
    } else {
        this
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(
                    brush = Brush.verticalGradient(colorStops = stops),
                    blendMode = BlendMode.DstIn,
                )
            }
    }
}
