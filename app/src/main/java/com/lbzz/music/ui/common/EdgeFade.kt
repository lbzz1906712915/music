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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/**
 * 滚动列表的边缘渐隐。
 *
 * 判据跟组件库 `Modifier.fathomOverflowFade` 同一口径：量首/末一项真的越出视口多少
 * （留 1dp 余量），不用 `canScrollForward/canScrollBackward`——它们把内容内边距和动画
 * 余量也算成「还有」，滚到头那一侧还会一直糊着（设计规范「正文溢出与边缘渐隐」）。
 *
 * 这里用 DstIn 把内容淡成透明，而不是盖一层容器底色：音乐页背景是封面光晕，
 * 没有单一底色可填，盖实色会在画面上留一条色带。
 *
 * 注意：列表里的玻璃卡片要关掉原生 backdrop 模糊（`blurBackground = false`）。
 * 那种模糊由合成器直接取真实背景，不是普通画布内容；它会跑出列表裁切和这里的渐隐图层，
 * 滚动时溢到列表上边界之外。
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

    val slackPx = with(LocalDensity.current) { 1.dp.roundToPx() }
    val canScrollUp by remember(state, slackPx) {
        derivedStateOf {
            val info = state.layoutInfo
            val first = info.visibleItemsInfo.firstOrNull() ?: return@derivedStateOf false
            first.offset < info.viewportStartOffset - slackPx
        }
    }
    val canScrollDown by remember(state, slackPx) {
        derivedStateOf {
            val info = state.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull() ?: return@derivedStateOf false
            last.offset + last.size > info.viewportEndOffset + slackPx
        }
    }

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
