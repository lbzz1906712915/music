package com.lbzz.music.ui.music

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lbzz.music.data.AppState
import com.lbzz.music.data.asClock
import com.lbzz.music.ui.CoverArt
import com.lbzz.music.ui.theme.AppColor

@Composable
fun MusicPage(state: AppState, onOpenSource: () -> Unit, onOpenSettings: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(48.dp)
                .padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("音乐", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = AppColor.TextPrimary)
            Spacer(Modifier.weight(1f))
            Box(
                Modifier
                    .size(40.dp)
                    .clickable(onClick = onOpenSettings),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.Settings, "设置", Modifier.size(22.dp), tint = AppColor.TextSecondary)
            }
        }

        SearchBar(
            query = state.searchQuery,
            onQueryChange = { state.onQueryChange(it) },
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 18.dp)
        )

        LikedCard(state = state, modifier = Modifier.padding(horizontal = 16.dp))

        Spacer(Modifier.height(24.dp))

        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .height(22.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                if (state.searchQuery.isBlank()) "最近播放" else "搜索结果",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = AppColor.TextPrimary
            )
            Spacer(Modifier.weight(1f))
            Text(
                when {
                    state.searching -> "搜索中"
                    state.searchError != null -> "0 首"
                    else -> "${state.visibleTracks.size} 首"
                },
                fontSize = 12.sp,
                color = AppColor.TextSecondary
            )
        }

        Spacer(Modifier.height(6.dp))

        if (state.visibleTracks.isEmpty()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(180.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    when {
                        state.searching -> "正在搜索…"
                        state.searchError != null -> state.searchError ?: "没有结果"
                        state.searchQuery.isBlank() -> "搜索歌曲，点一下就能播"
                        else -> "没有匹配的歌曲"
                    },
                    fontSize = 13.sp,
                    color = AppColor.TextTertiary
                )
            }
        } else {
            LazyColumn(Modifier.fillMaxWidth()) {
                items(state.visibleTracks, key = { it.id }) { track ->
                    val index = state.tracks.indexOfFirst { it.id == track.id }
                    TrackRow(
                        title = track.title,
                        artist = track.artist,
                        sourceName = track.sourceName,
                        duration = track.durationMs.asClock(),
                        coverStart = track.coverStart,
                        coverEnd = track.coverEnd,
                        active = state.currentTrack?.id == track.id && state.playing,
                        onClick = { state.select(index) }
                    )
                }
                item {
                    Text(
                        "搜索来自网易云，播放地址由音源脚本解析。点歌后若没声音，去音源页点一次“测试”。",
                        fontSize = 11.sp,
                        lineHeight = 17.sp,
                        color = AppColor.TextTertiary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchBar(query: String, onQueryChange: (String) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .height(38.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(AppColor.Surface)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.Search, null, Modifier.size(17.dp), tint = AppColor.TextTertiary)
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) {
                Text("搜索歌曲、歌手", fontSize = 14.sp, color = AppColor.TextTertiary)
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(fontSize = 14.sp, color = AppColor.TextPrimary),
                cursorBrush = SolidColor(AppColor.Accent),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (query.isNotEmpty()) {
            Box(
                Modifier
                    .size(24.dp)
                    .clickable { onQueryChange("") },
                contentAlignment = Alignment.Center
            ) {
                Text("×", fontSize = 17.sp, color = AppColor.TextTertiary)
            }
        }
    }
}

@Composable
private fun LikedCard(state: AppState, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .height(96.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(AppColor.Surface)
            .clickable { state.showLiked = true }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(72.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Brush.linearGradient(listOf(Color(0xFFFF8A80), Color(0xFFD32F2F)))),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.Favorite, null, Modifier.size(28.dp), tint = Color.White)
            Text(
                "${state.likedIds.size}",
                fontSize = 9.sp,
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 6.dp, bottom = 5.dp)
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text("我喜欢的音乐", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = AppColor.TextPrimary)
            Spacer(Modifier.height(3.dp))
            val sub = if (state.likedIds.isEmpty()) "还没有收藏歌曲" else "${state.likedIds.size} 首 · 本地收藏，不依赖音源"
            Text(
                sub,
                fontSize = 12.sp,
                color = AppColor.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(Icons.Filled.KeyboardArrowRight, null, Modifier.size(20.dp), tint = AppColor.TextTertiary)
    }
}

@Composable
private fun TrackRow(
    title: String,
    artist: String,
    sourceName: String,
    duration: String,
    coverStart: Long,
    coverEnd: Long,
    active: Boolean,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(64.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Brush.linearGradient(listOf(Color(coverStart), Color(coverEnd))))
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
            Text(
                title,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = if (active) AppColor.Accent else AppColor.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                "$artist · $sourceName",
                fontSize = 11.sp,
                color = AppColor.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(duration, fontSize = 11.sp, color = AppColor.TextTertiary)
        Spacer(Modifier.width(6.dp))
        Box(
            Modifier.size(28.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.MoreVert, "更多", Modifier.size(18.dp), tint = AppColor.TextTertiary)
        }
    }
}
