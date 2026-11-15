package com.lbzz.music.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay

/**
 * 热评轮播：先慢慢淡出，留一小段空档，再慢慢淡入下一条。
 * 不留空档的交叉淡化会让两段字短暂叠在一起，看着像糊了一下；
 * 这里用「淡出 → 换字 → 淡入」的串行节奏，任何时刻屏上只有一条评论。
 * 停留时间按评论长度自适应（5～20 秒），running=false 时停在当前这条不再轮换。
 */
@Composable
fun <T> SlowCommentFader(
    items: List<T>,
    running: Boolean,
    modifier: Modifier = Modifier,
    lengthOf: (T) -> Int = { 0 },
    fadeOutMs: Int = 650,
    gapMs: Long = 140L,
    fadeInMs: Int = 850,
    content: @Composable (T) -> Unit,
) {
    var index by remember(items) { mutableIntStateOf(0) }
    val fade = remember { Animatable(1f) }
    LaunchedEffect(items, running) {
        fade.snapTo(1f)
        if (items.size <= 1) return@LaunchedEffect
        if (!running) return@LaunchedEffect
        while (true) {
            val length = items.getOrNull(index % items.size)?.let(lengthOf) ?: 0
            delay((5_000L + length * 160L).coerceAtMost(20_000L))
            fade.animateTo(0f, tween(fadeOutMs, easing = LinearEasing))
            index = (index + 1) % items.size
            delay(gapMs)
            fade.animateTo(1f, tween(fadeInMs, easing = LinearEasing))
        }
    }
    Box(modifier.graphicsLayer { alpha = fade.value }) {
        if (items.isNotEmpty()) {
            items.getOrNull(index % items.size)?.let { content(it) }
        }
    }
}
