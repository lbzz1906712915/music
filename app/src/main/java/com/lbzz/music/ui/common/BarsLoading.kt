package com.lbzz.music.ui.common

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.EaseInOutSine
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lbzz.music.ui.theme.AppColor

/**
 * 加载动画：图标那三根竖条按各自的节奏伸缩。
 *
 * 三根周期不同、相位错开，看起来像在打拍子而不是齐步走；
 * 都以中线为轴上下同时长，形状始终是图标里那三根圆头竖条。
 */
@Composable
fun BarsLoading(modifier: Modifier = Modifier, boxSize: Dp = 56.dp) {
    val transition = rememberInfiniteTransition(label = "bars")
    val scales: List<State<Float>> = listOf(620, 840, 700).mapIndexed { index, ms ->
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = ms, easing = EaseInOutSine),
                repeatMode = RepeatMode.Reverse,
                // 错开起跑：进页面时三根就不在同一高度
                initialStartOffset = StartOffset(ms / 3 * index),
            ),
            label = "bar$index",
        )
    }
    Canvas(modifier.size(boxSize)) {
        val w = size.width
        val h = size.height
        // 图标里的比例：条宽 76、间距 112（1024 画布）
        val barW = w * 0.074f
        val gap = w * 0.109f
        val maxH = h * 0.47f
        val minH = h * 0.15f
        // 两端颜色就是图标那三根渐变竖条（ic_launcher_foreground.xml）
        val brush = Brush.linearGradient(
            colors = listOf(AppColor.BarStart, AppColor.BarEnd),
            start = Offset(w * 0.30f, h * 0.28f),
            end = Offset(w * 0.66f, h * 0.72f),
        )
        val left = (w - (barW * 3 + gap * 2)) / 2f
        scales.forEachIndexed { index, scale ->
            val barH = minH + (maxH - minH) * scale.value
            drawRoundRect(
                brush = brush,
                topLeft = Offset(left + index * (barW + gap), (h - barH) / 2f),
                size = Size(barW, barH),
                cornerRadius = CornerRadius(barW / 2f),
            )
        }
    }
}

/**
 * 列表加载闸门：加载中只画三根律动竖线，全部到位后整块换成内容。
 *
 * [loading] 由数据层控制——数据和封面都备齐才置 false，
 * 界面这边不做"先出列表再补图"的折中。
 */
@Composable
fun ListGate(
    loading: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Crossfade(targetState = loading, animationSpec = tween(220), label = "listGate") { busy ->
        if (busy) {
            Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                BarsLoading()
            }
        } else {
            content()
        }
    }
}
