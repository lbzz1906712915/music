package com.lbzz.music.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import com.lbzz.music.data.AppState
import com.lbzz.music.data.asClock
import com.lbzz.music.ui.CollapseButton
import com.lbzz.music.ui.common.PauseGlyph
import com.lbzz.music.ui.common.PlayGlyph
import com.lbzz.music.ui.common.QueueGlyph
import com.lbzz.music.ui.common.SkipGlyph
import com.lbzz.music.ui.theme.AppColor

/**
 * 播放页：不做唱片和唱臂，直接上方信息 + 中段歌词 + 底部控制。
 * 下拉超过 120dp 关闭，未过阈值回弹。
 */
@Composable
fun PlayerScreen(state: AppState, onClose: () -> Unit) {
    val track = state.current
    val lyrics = if (state.lyrics.isNotEmpty()) state.lyrics else track.lyrics
    val currentLine = lyrics.indexOfLast { it.timeMs <= state.positionMs }.coerceAtLeast(0)
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    var dragY by remember { mutableFloatStateOf(0f) }
    val threshold = with(density) { 120.dp.toPx() }

    LaunchedEffect(currentLine, track.id) {
        if (lyrics.isNotEmpty()) {
            listState.animateScrollToItem(currentLine)
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { translationY = dragY }
            .pointerInput(track.id) {
                detectVerticalDragGestures(
                    onDragEnd = {
                        if (dragY > threshold) onClose() else dragY = 0f
                    },
                    onDragCancel = { dragY = 0f },
                    onVerticalDrag = { change, delta ->
                        change.consume()
                        dragY = (dragY + delta).coerceAtLeast(0f)
                    }
                )
            }
    ) {
        // 底：模糊封面氛围 + 黑 36→62% 渐变（M1 用同色径向渐变代替真实模糊）
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color(track.coverEnd).copy(alpha = 0.55f),
                            AppColor.PlayerBg,
                            AppColor.PlayerBg
                        )
                    )
                )
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        listOf(Color(track.coverStart).copy(alpha = 0.22f), Color.Transparent),
                        center = Offset.Unspecified
                    )
                )
        )

        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CollapseButton(onClick = onClose)
                Column(
                    Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        track.title,
                        fontSize = 16.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        track.artist,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        color = Color.White.copy(alpha = 0.7f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Box(
                    Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable { state.showToast("分享还没做") },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.Share, "分享", Modifier.size(19.dp), tint = Color.White.copy(alpha = 0.85f))
                }
            }

            Spacer(Modifier.height(8.dp))
            Text(
                "歌词",
                fontSize = 11.sp,
                color = Color.White.copy(alpha = 0.42f),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                textAlign = TextAlign.Center
            )

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 28.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 96.dp),
                userScrollEnabled = false
            ) {
                if (lyrics.isEmpty()) {
                    item {
                        Text(
                            "纯音乐，请欣赏",
                            fontSize = 18.sp,
                            color = Color.White.copy(alpha = 0.9f),
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.Center
                        )
                    }
                } else {
                    items(lyrics.size) { index ->
                        val line = lyrics[index]
                        val active = index == currentLine
                        Text(
                            line.text,
                            fontSize = if (active) 18.sp else 15.sp,
                            lineHeight = if (active) 26.sp else 24.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (active) Color.White else Color.White.copy(alpha = 0.42f),
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    val scale = if (active) 1.04f else 1f
                                    scaleX = scale
                                    scaleY = scale
                                }
                                .padding(vertical = 7.dp)
                        )
                    }
                }
            }

            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
            ) {
                val duration = state.durationMs.coerceAtLeast(1L)
                Slider(
                    value = state.positionMs.toFloat().coerceIn(0f, duration.toFloat()),
                    onValueChange = { state.seekTo(it.toLong()) },
                    valueRange = 0f..duration.toFloat(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(26.dp),
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = Color.White.copy(alpha = 0.92f),
                        inactiveTrackColor = Color.White.copy(alpha = 0.22f),
                        activeTickColor = Color.Transparent,
                        inactiveTickColor = Color.Transparent
                    )
                )
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(state.positionMs.asClock(), fontSize = 10.sp, color = Color.White.copy(alpha = 0.62f))
                    Spacer(Modifier.weight(1f))
                    Text(state.durationMs.asClock(), fontSize = 10.sp, color = Color.White.copy(alpha = 0.62f))
                }
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .height(72.dp)
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    Modifier
                        .size(48.dp)
                        .clickable { state.toggleLike() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        if (track.id in state.likedIds) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        "喜欢",
                        Modifier.size(23.dp),
                        tint = if (track.id in state.likedIds) AppColor.Accent else Color.White.copy(alpha = 0.85f)
                    )
                }
                Box(
                    Modifier
                        .size(48.dp)
                        .clickable { state.playPrev() },
                    contentAlignment = Alignment.Center
                ) {
                    SkipGlyph(Modifier.size(26.dp), Color.White, next = false)
                }
                Box(
                    Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                        .clickable { state.togglePlay() },
                    contentAlignment = Alignment.Center
                ) {
                    if (state.playing) {
                        PauseGlyph(Modifier.size(24.dp), AppColor.PlayerBg)
                    } else {
                        PlayGlyph(Modifier.size(24.dp), AppColor.PlayerBg)
                    }
                }
                Box(
                    Modifier
                        .size(48.dp)
                        .clickable { state.playNext() },
                    contentAlignment = Alignment.Center
                ) {
                    SkipGlyph(Modifier.size(26.dp), Color.White, next = true)
                }
                Box(
                    Modifier
                        .size(48.dp)
                        .clickable { state.showToast("播放队列还没做") },
                    contentAlignment = Alignment.Center
                ) {
                    QueueGlyph(Modifier.size(23.dp), Color.White.copy(alpha = 0.85f))
                }
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 24.dp, end = 24.dp, bottom = 18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    buildString {
                        append(state.lastQuality ?: "320K")
                        append(" · ")
                        append(state.lastSourceName ?: if (state.lastQuality == "缓存") "本地缓存" else (state.activeSource?.name ?: "等待音源"))
                        if (state.resolving) append(" · 解析中")
                    },
                    fontSize = 11.sp,
                    color = Color.White.copy(alpha = 0.7f)
                )
                Spacer(Modifier.weight(1f))
                Text(
                    "${state.positionMs.asClock()} / ${state.durationMs.asClock()}",
                    fontSize = 11.sp,
                    color = Color.White.copy(alpha = 0.7f)
                )
            }
        }
    }
}
