package com.lbzz.music.ui.common

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.dp

/**
 * 热度火苗：只画火，不带文字和数字。
 * 热度越高火越大越红；过了 90 变成大火；满 100 的火会跳，还带一圈闪动的火光。
 * 全部用 Canvas 画，列表里滚动不额外解码图片，也不占内存。
 */
@Composable
fun HeatFlame(popularity: Int, modifier: Modifier = Modifier) {
    if (popularity <= 0) return
    val level = popularity.coerceIn(0, 100)
    val burning = level >= 100
    val flameSize = when {
        burning -> 22.dp
        level >= 90 -> 18.dp
        level >= 60 -> 15.dp
        else -> 13.dp
    }
    // 只有满热度的火才动：列表里每行都挂常驻动画太浪费，其他档位是静止的
    val pulse: State<Float>
    val glow: State<Float>
    if (burning) {
        val transition = rememberInfiniteTransition(label = "heatBurst")
        pulse = transition.animateFloat(
            initialValue = 1f,
            targetValue = 1.08f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 760, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "heatPulse"
        )
        glow = transition.animateFloat(
            initialValue = 0.22f,
            targetValue = 0.72f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 760, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "heatGlow"
        )
    } else {
        pulse = remember { mutableStateOf(1f) }
        glow = remember { mutableStateOf(0f) }
    }
    val top = heatColor(level)
    val bottom = if (level >= 60) lerp(top, Color(0xFFFFD98A), 0.5f) else top.copy(alpha = 0.85f)
    Canvas(
        modifier
            .size(flameSize)
            .graphicsLayer {
                scaleX = pulse.value
                scaleY = pulse.value
            }
    ) {
        val w = size.width
        val h = size.height
        if (burning) {
            // 火光：从火苗根部往外散的一团红光，随跳动一明一暗
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFFF6A1F).copy(alpha = glow.value),
                        Color(0xFFFF3B30).copy(alpha = glow.value * 0.35f),
                        Color.Transparent
                    ),
                    center = Offset(w / 2f, h * 0.62f),
                    radius = w * 0.95f
                ),
                radius = w * 0.95f,
                center = Offset(w / 2f, h * 0.62f)
            )
        }
        scale(w / 24f, h / 24f, pivot = Offset.Zero) {
            drawPath(
                FLAME_PATH,
                brush = Brush.verticalGradient(
                    colors = listOf(top, bottom),
                    startY = 0f,
                    endY = 24f
                )
            )
            if (level >= 90) {
                drawPath(CORE_PATH, Color(0xFFFFF3C4).copy(alpha = if (burning) 0.95f else 0.7f))
            }
        }
    }
}

/** 热度配色：0～100 从灰走到橙、再走到红，越接近 100 越红。 */
private fun heatColor(level: Int): Color {
    val t = level.coerceIn(0, 100) / 100f
    val cold = Color(0xFF8A8F98)
    val warm = Color(0xFFFFA53D)
    val hot = Color(0xFFFF3B30)
    return if (t < 0.6f) lerp(cold, warm, t / 0.6f) else lerp(warm, hot, (t - 0.6f) / 0.4f)
}

/** 24×24 的火苗外形：尖头、底部收圆，左上留一个内凹让火有层次。 */
private val FLAME_PATH = Path().apply {
    moveTo(12f, 2.2f)
    cubicTo(12.6f, 5.4f, 16.6f, 7.6f, 16.6f, 12.4f)
    cubicTo(16.6f, 16.5f, 14.6f, 19.4f, 12f, 19.4f)
    cubicTo(9.4f, 19.4f, 7.4f, 16.5f, 7.4f, 12.4f)
    cubicTo(7.4f, 9.8f, 9.1f, 7.8f, 10.1f, 5.2f)
    cubicTo(10.3f, 7.6f, 11.4f, 8.8f, 12.2f, 8.8f)
    cubicTo(13.1f, 8.8f, 13.2f, 6.6f, 12f, 2.2f)
    close()
}

/** 火心：高热度时套在火苗里的一层亮黄，看着像烧透了。 */
private val CORE_PATH = Path().apply {
    moveTo(12f, 10f)
    cubicTo(12.3f, 11.8f, 14.2f, 13f, 14.2f, 15.2f)
    cubicTo(14.2f, 17.1f, 13.2f, 18.4f, 12f, 18.4f)
    cubicTo(10.8f, 18.4f, 9.8f, 17.1f, 9.8f, 15.2f)
    cubicTo(9.8f, 13.8f, 10.6f, 12.8f, 11.2f, 11.6f)
    cubicTo(11.4f, 13f, 12f, 13.6f, 12.4f, 13.6f)
    cubicTo(12.8f, 13.6f, 12.8f, 12.2f, 12f, 10f)
    close()
}
