package com.lbzz.music.ui.music

import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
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
import com.lbzz.music.data.RankItem
import com.lbzz.music.data.Track
import com.lbzz.music.data.asClock
import com.lbzz.music.ui.CoverArt
import com.lbzz.music.ui.common.CoverImage
import com.lbzz.music.ui.common.TrackMenuButton
import com.lbzz.music.ui.theme.AppColor

@Composable
fun MusicPage(state: AppState, onOpenSource: () -> Unit, onOpenSettings: () -> Unit) {
    LaunchedEffect(Unit) { state.loadRankings() }
    val isTablet = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 600
    var searchTab by remember { mutableIntStateOf(0) }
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
            Text("音乐", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Spacer(Modifier.weight(1f))
            Box(
                Modifier
                    .size(40.dp)
                    .clickable(onClick = onOpenSettings),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.Settings, "设置", Modifier.size(22.dp), tint = Color.White.copy(alpha = 0.62f))
            }
        }

        SearchBar(
            query = state.searchQuery,
            onQueryChange = { state.onQueryChange(it) },
            onSearch = { state.submitSearch() },
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp)
        )

        if (state.searchQuery.isBlank()) {
            HomeFeed(state = state, isTablet = isTablet)
        } else {
            // 搜索：单曲 / 专辑 两个页签，结果直接顶到搜索框下面
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(26.dp)
            ) {
                SearchTab("单曲", searchTab == 0) { searchTab = 0 }
                SearchTab("专辑", searchTab == 1) { searchTab = 1 }
            }
            Spacer(Modifier.height(8.dp))
            LaunchedEffect(searchTab, state.searchQuery) {
                if (searchTab == 1) state.ensureAlbums()
            }
            if (searchTab == 0) {
                SongsResult(state)
            } else {
                AlbumsResult(state)
            }
        }
    }
}

/**
 * 发现页主内容：整页可滚动，排行榜只列网易云官方四榜，整行一条。
 * 手机和平板共用同一套结构，只是入口卡排布不同。
 */
@Composable
private fun HomeFeed(state: AppState, isTablet: Boolean) {
    val side = if (isTablet) 24.dp else 16.dp
    val grouped = remember(state.rankings) { groupRankings(state.rankings) }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = side, end = side, top = 4.dp, bottom = 28.dp)
    ) {
        item {
            if (isTablet) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Box(Modifier.weight(1f)) { LikedCard(state = state) }
                    Box(Modifier.weight(1f)) { DailyCard(state = state) }
                }
            } else {
                Column {
                    LikedCard(state = state)
                    Spacer(Modifier.height(12.dp))
                    DailyCard(state = state)
                }
            }
        }
        item {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 24.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "榜单",
                    fontSize = if (isTablet) 18.sp else 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        }
        if (state.rankings.isEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    repeat(4) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White.copy(alpha = 0.12f))
                        )
                    }
                }
            }
        } else {
            grouped.forEach { (title, ranks) ->
                item(key = "h-$title") { ChartSection(title) }
                ranks.forEach { item ->
                    item(key = "rank-${item.id}") {
                        OfficialRankRow(
                            id = item.id,
                            name = item.name,
                            note = item.note,
                            flag = item.flag,
                            onClick = { state.openRanking(item) }
                        )
                        Spacer(Modifier.height(10.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchTab(label: String, selected: Boolean, onClick: () -> Unit) {
    Column(
        Modifier
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            label,
            fontSize = 15.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) Color.White else Color.White.copy(alpha = 0.4f)
        )
        Spacer(Modifier.height(4.dp))
        Box(
            Modifier
                .width(18.dp)
                .height(2.dp)
                .clip(RoundedCornerShape(1.dp))
                .background(if (selected) AppColor.Accent else Color.Transparent)
        )
    }
}

@Composable
private fun SongsResult(state: AppState) {
    if (state.visibleTracks.isEmpty()) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(180.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                if (state.searching) "正在搜索…" else state.searchError ?: "没有匹配的歌曲",
                fontSize = 13.sp,
                color = Color.White.copy(alpha = 0.4f)
            )
        }
        return
    }
    LazyColumn(Modifier.fillMaxWidth()) {
        items(state.visibleTracks, key = { it.id }) { track ->
            val index = state.tracks.indexOfFirst { it.id == track.id }
            TrackRow(
                track = track,
                duration = track.durationMs.asClock(),
                active = state.currentTrack?.id == track.id && state.playing,
                onClick = { state.select(index) },
                onPlayNext = { state.playNextTrack(track) }
            )
        }
        item {
            Text(
                "搜索来自网易云，播放地址由音源脚本解析。点歌后若没声音，去设置里点一次“测试”。",
                fontSize = 11.sp,
                lineHeight = 17.sp,
                color = Color.White.copy(alpha = 0.4f),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
            )
        }
    }
}

@Composable
private fun AlbumsResult(state: AppState) {
    if (state.albums.isEmpty()) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(160.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                if (state.searching) "正在搜索…" else "没有匹配的专辑",
                fontSize = 13.sp,
                color = Color.White.copy(alpha = 0.4f)
            )
        }
        return
    }
    LazyColumn(Modifier.fillMaxWidth()) {
        items(state.albums, key = { it.id }) { album ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { state.openAlbum(album) }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CoverImage(album.coverUrl, 52.dp, 8.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        album.name,
                        fontSize = 14.sp,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        album.artist,
                        fontSize = 11.sp,
                        color = Color.White.copy(alpha = 0.62f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (album.publishTime > 0L) {
                    Text(
                        java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault())
                            .format(java.util.Date(album.publishTime)),
                        fontSize = 11.sp,
                        color = Color.White.copy(alpha = 0.4f)
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .fillMaxWidth()
            .height(38.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White.copy(alpha = 0.08f))
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.Search, null, Modifier.size(17.dp), tint = Color.White.copy(alpha = 0.4f))
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) {
                Text("搜索歌曲、歌手", fontSize = 14.sp, color = Color.White.copy(alpha = 0.4f))
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(fontSize = 14.sp, color = Color.White),
                cursorBrush = SolidColor(AppColor.Accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch() }),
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
                Text("×", fontSize = 17.sp, color = Color.White.copy(alpha = 0.4f))
            }
            Spacer(Modifier.width(6.dp))
            Text(
                "搜索",
                fontSize = 13.sp,
                color = AppColor.Accent,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onSearch)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
    }
}

/** 封面右下角的小播放标：点了直接播这份列表。 */
@Composable
private fun PlayBadge(modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .size(24.dp)
            .clip(CircleShape)
            .background(Color.White)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            Icons.Filled.PlayArrow,
            contentDescription = "播放",
            modifier = Modifier.size(16.dp),
            tint = Color(0xFF16181C)
        )
    }
}

@Composable
private fun LikedCard(state: AppState, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .height(96.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.08f))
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
            Icon(Icons.Filled.Favorite, null, Modifier.size(26.dp), tint = Color.White)
            Text(
                "${state.likedTracks.size}",
                fontSize = 9.sp,
                color = Color.White.copy(alpha = 0.85f),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 6.dp, top = 5.dp)
            )
            PlayBadge(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 5.dp, bottom = 5.dp),
                onClick = {
                    val list = state.likedTracks
                    if (list.isNotEmpty()) {
                        state.playFromList(list, list.first(), "我喜欢的音乐")
                    }
                }
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text("我喜欢的音乐", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            Spacer(Modifier.height(3.dp))
            val sub = "${state.likedTracks.size} 首"
            Text(
                sub,
                fontSize = 12.sp,
                color = Color.White.copy(alpha = 0.62f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(Icons.Filled.KeyboardArrowRight, null, Modifier.size(20.dp), tint = Color.White.copy(alpha = 0.4f))
    }
}

@Composable
private fun TrackRow(
    track: Track,
    duration: String,
    active: Boolean,
    onClick: () -> Unit,
    onPlayNext: () -> Unit = {},
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(64.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CoverArt(track, 44.dp, 6.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
            Text(
                track.title,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = if (active) AppColor.Accent else Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                "${track.artist} · ${track.sourceName}",
                fontSize = 11.sp,
                color = Color.White.copy(alpha = 0.62f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(duration, fontSize = 11.sp, color = Color.White.copy(alpha = 0.4f))
        Spacer(Modifier.width(6.dp))
        TrackMenuButton(onInsertNext = onPlayNext)
    }
}

/** 排行榜卡片：封面 + 名称 + 更新频率，点一下拉整张榜单。 */
@Composable
private fun RankCard(item: RankItem, cardWidth: androidx.compose.ui.unit.Dp, onClick: () -> Unit) {
    Column(
        Modifier
            .width(cardWidth)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
    ) {
        CoverImage(item.coverUrl, cardWidth, 10.dp)
        Spacer(Modifier.height(6.dp))
        Text(
            item.name,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            item.note,
            fontSize = 10.sp,
            color = Color.White.copy(alpha = 0.4f),
            maxLines = 1
        )
    }
}


/** 每日推荐入口卡。 */
@Composable
private fun DailyCard(state: AppState, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .height(96.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.08f))
            .clickable { state.openDaily() }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(72.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Brush.linearGradient(listOf(Color(0xFF8E6CEF), Color(0xFF3F51B5)))),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Filled.DateRange,
                contentDescription = null,
                modifier = Modifier.size(28.dp),
                tint = Color.White.copy(alpha = 0.6f)
            )
            PlayBadge(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 4.dp, bottom = 4.dp),
                onClick = {
                    val list = state.dailyTracks
                    if (list.isEmpty()) {
                        state.openDaily()
                    } else {
                        state.playFromList(list, list.first(), "今日推荐")
                    }
                }
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text("每日推荐", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            Spacer(Modifier.height(3.dp))
            Text(
                when {
                    state.dailyLoading -> "正在按你的口味生成…"
                    state.dailyTracks.isEmpty() -> "每天更新一次"
                    else -> "${state.dailyTracks.size} 首 · 每天更新"
                },
                fontSize = 12.sp,
                color = Color.White.copy(alpha = 0.62f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(Icons.Filled.KeyboardArrowRight, null, Modifier.size(20.dp), tint = Color.White.copy(alpha = 0.4f))
    }
}
