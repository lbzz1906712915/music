package com.lbzz.music.ui.common

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke

/** 音乐页 Tab 图标：两个符头 + 连线，避免引入 material-icons-extended。 */
@Composable
fun MusicNoteGlyph(modifier: Modifier = Modifier, color: Color) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.085f
        val leftHead = Offset(w * 0.26f, h * 0.76f)
        val rightHead = Offset(w * 0.66f, h * 0.66f)
        val r = w * 0.14f
        drawCircle(color, r, leftHead)
        drawCircle(color, r, rightHead)
        drawLine(color, Offset(w * 0.38f, h * 0.72f), Offset(w * 0.38f, h * 0.2f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.78f, h * 0.62f), Offset(w * 0.78f, h * 0.12f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.38f, h * 0.2f), Offset(w * 0.78f, h * 0.12f), stroke, StrokeCap.Round)
    }
}

@Composable
fun PlayGlyph(modifier: Modifier = Modifier, color: Color) {
    // 主键暂停时露出来的就是这枚三角：圆角给足，尖角看着生硬（用户 2026-12-09 定）
    TransportTriangle(modifier, color, left = false, inset = 0.16f, radiusRatio = 0.24f)
}

/** 上一首/下一首：圆角实心三角，和播放键同一套几何，不带竖条。 */
@Composable
fun PrevGlyph(modifier: Modifier = Modifier, color: Color) {
    TransportTriangle(modifier, color, left = true, inset = 0.13f, radiusRatio = 0.32f)
}

@Composable
fun NextGlyph(modifier: Modifier = Modifier, color: Color) {
    TransportTriangle(modifier, color, left = false, inset = 0.13f, radiusRatio = 0.32f)
}

/** 统一画圆角三角，避免之前那种尖角；圆角半径跟图标尺寸走。 */
@Composable
private fun TransportTriangle(
    modifier: Modifier,
    color: Color,
    left: Boolean,
    inset: Float,
    radiusRatio: Float = 0.12f,
) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val radius = minOf(w, h) * radiusRatio
        val tip = if (left) inset * w else (1f - inset) * w
        val base = if (left) (1f - inset) * w else inset * w
        val points = listOf(
            Offset(base, inset * h),
            Offset(base, (1f - inset) * h),
            Offset(tip, h * 0.5f),
        )
        drawPath(roundedPolygon(points, radius), color)
    }
}

/** 多边形转圆角路径：每个顶点沿两边各切一段，再用二次曲线把角包圆。 */
private fun roundedPolygon(points: List<Offset>, radius: Float): Path {
    val path = Path()
    val n = points.size
    for (i in 0 until n) {
        val cur = points[i]
        val prev = points[(i - 1 + n) % n]
        val next = points[(i + 1) % n]
        val p1 = moveToward(cur, prev, radius)
        val p2 = moveToward(cur, next, radius)
        if (i == 0) path.moveTo(p1.x, p1.y) else path.lineTo(p1.x, p1.y)
        path.quadraticBezierTo(cur.x, cur.y, p2.x, p2.y)
    }
    path.close()
    return path
}

private fun moveToward(from: Offset, to: Offset, dist: Float): Offset {
    val d = to - from
    val len = d.getDistance()
    if (len <= 0.0001f) return from
    return from + d * (minOf(dist, len / 2f) / len)
}

@Composable
fun PauseGlyph(modifier: Modifier = Modifier, color: Color) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val barW = w * 0.16f
        val top = h * 0.2f
        val barH = h * 0.6f
        val corner = androidx.compose.ui.geometry.CornerRadius(barW * 0.5f)
        drawRoundRect(color, Offset(w * 0.28f, top), Size(barW, barH), cornerRadius = corner)
        drawRoundRect(color, Offset(w * 0.56f, top), Size(barW, barH), cornerRadius = corner)
    }
}

/** 播放页上一首/下一首：三角 + 竖条。 */
@Composable
fun SkipGlyph(modifier: Modifier = Modifier, color: Color, next: Boolean) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            if (next) {
                moveTo(w * 0.24f, h * 0.2f)
                lineTo(w * 0.7f, h * 0.5f)
                lineTo(w * 0.24f, h * 0.8f)
            } else {
                moveTo(w * 0.76f, h * 0.2f)
                lineTo(w * 0.3f, h * 0.5f)
                lineTo(w * 0.76f, h * 0.8f)
            }
            close()
        }
        drawPath(path, color)
        val barX = if (next) w * 0.74f else w * 0.2f
        drawLine(color, Offset(barX, h * 0.22f), Offset(barX, h * 0.78f), w * 0.08f, StrokeCap.Round)
    }
}

/** 队列图标：三条横线 + 播放三角。 */
@Composable
fun QueueGlyph(modifier: Modifier = Modifier, color: Color) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.07f
        drawLine(color, Offset(w * 0.16f, h * 0.3f), Offset(w * 0.68f, h * 0.3f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.16f, h * 0.5f), Offset(w * 0.68f, h * 0.5f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.16f, h * 0.7f), Offset(w * 0.46f, h * 0.7f), stroke, StrokeCap.Round)
        val path = Path().apply {
            moveTo(w * 0.62f, h * 0.6f)
            lineTo(w * 0.86f, h * 0.72f)
            lineTo(w * 0.62f, h * 0.84f)
            close()
        }
        drawPath(path, color)
    }
}

/** 评论：气泡 + 三个点。 */
@Composable
fun CommentGlyph(modifier: Modifier = Modifier, color: Color) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.075f
        val bubble = Path().apply {
            moveTo(w * 0.2f, h * 0.26f)
            lineTo(w * 0.8f, h * 0.26f)
            cubicTo(w * 0.88f, h * 0.26f, w * 0.88f, h * 0.6f, w * 0.8f, h * 0.6f)
            lineTo(w * 0.44f, h * 0.6f)
            lineTo(w * 0.28f, h * 0.76f)
            lineTo(w * 0.3f, h * 0.6f)
            cubicTo(w * 0.16f, h * 0.6f, w * 0.16f, h * 0.26f, w * 0.2f, h * 0.26f)
            close()
        }
        drawPath(bubble, color, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        val r = w * 0.045f
        drawCircle(color, r, Offset(w * 0.38f, h * 0.43f))
        drawCircle(color, r, Offset(w * 0.5f, h * 0.43f))
        drawCircle(color, r, Offset(w * 0.62f, h * 0.43f))
    }
}


/**
 * 播放/暂停主键：两枚图形交叉淡入，按下时先缩一下再用弹簧回到原尺寸。
 *
 * 主键在播放页（54dp）和迷你条（24dp）共用，尺寸交给调用方的 modifier 决定。
 * 直接用 if/else 换图标会在一帧内硬切，看得出"跳"。
 */
@Composable
fun PlayPauseGlyph(
    playing: Boolean,
    modifier: Modifier = Modifier,
    color: Color,
) {
    val pop = remember { Animatable(1f) }
    var first by remember { mutableStateOf(true) }
    LaunchedEffect(playing) {
        // 首次进入不弹，只在用户切播放/暂停时弹
        if (first) {
            first = false
            return@LaunchedEffect
        }
        pop.snapTo(0.84f)
        pop.animateTo(1f, spring(dampingRatio = 0.36f, stiffness = Spring.StiffnessMedium))
    }
    Crossfade(
        targetState = playing,
        animationSpec = tween(160),
        label = "playPause",
        modifier = modifier.graphicsLayer {
            scaleX = pop.value
            scaleY = pop.value
        },
    ) { isPlaying ->
        if (isPlaying) {
            PauseGlyph(Modifier.fillMaxSize(), color)
        } else {
            PlayGlyph(Modifier.fillMaxSize(), color)
        }
    }
}
