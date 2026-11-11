package com.lbzz.music.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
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
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.3f, h * 0.18f)
            lineTo(w * 0.82f, h * 0.5f)
            lineTo(w * 0.3f, h * 0.82f)
            close()
        }
        drawPath(path, color)
    }
}

@Composable
fun PauseGlyph(modifier: Modifier = Modifier, color: Color) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val barW = w * 0.16f
        val top = h * 0.2f
        val barH = h * 0.6f
        drawRoundRect(color, Offset(w * 0.28f, top), Size(barW, barH), cornerRadius = androidx.compose.ui.geometry.CornerRadius(barW * 0.45f))
        drawRoundRect(color, Offset(w * 0.56f, top), Size(barW, barH), cornerRadius = androidx.compose.ui.geometry.CornerRadius(barW * 0.45f))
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

