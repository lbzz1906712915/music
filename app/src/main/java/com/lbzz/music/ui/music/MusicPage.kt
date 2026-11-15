package com.lbzz.music.ui.music

import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.Image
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lbzz.music.data.AlbumItem
import com.lbzz.music.data.AppState
import com.lbzz.music.data.RankItem
import com.lbzz.music.data.Track
import com.lbzz.music.ui.CoverArt
import com.lbzz.music.ui.common.CoverImage
import com.lbzz.music.ui.common.HeatFlame
import com.lbzz.music.ui.common.TrackMenuButton
import com.lbzz.music.ui.common.pressClick
import com.lbzz.music.ui.common.scrollingEdgeFade
import androidx.compose.foundation.lazy.rememberLazyListState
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
            Text("聆", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Spacer(Modifier.weight(1f))
            Box(
                Modifier
                    .size(40.dp)
                    .pressClick(onClick = onOpenSettings),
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
                SongsResult(state, isTablet)
            } else {
                AlbumsResult(state, isTablet)
            }
        }
    }
}

/**
 * 发现页主内容：整页可滚动。
 * 手机上一行一个榜单；平板上按封面卡片铺成多列网格（默认 3 列，宽屏 4 列），
 * 不再把手机的单列布局直接放大。
 */
@Composable
private fun HomeFeed(state: AppState, isTablet: Boolean) {
    val side = if (isTablet) 24.dp else 16.dp
    val gap = if (isTablet) 16.dp else 10.dp
    val screenWidth = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp
    // 平板按“卡片约 155dp 宽”自动算列数：屏越宽排得越多，卡片不会被拉成大方块。
    val columns = if (isTablet) {
        ((screenWidth - side.value * 2 + gap.value) / (155f + gap.value))
            .toInt().coerceIn(3, 8)
    } else {
        1
    }
    val tileSize = if (isTablet) {
        (screenWidth.dp - side * 2 - gap * (columns - 1)) / columns
    } else {
        0.dp
    }
    val grouped = remember(state.rankings) { groupRankings(state.rankings) }
    val listState = rememberLazyListState()
    LazyColumn(
        // 榜单还能上下滚的时候边缘轻微渐隐；滚到头就恢复清晰
        Modifier
            .fillMaxSize()
            .scrollingEdgeFade(listState),
        state = listState,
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
            // 分组标题自带上下间距，这里只补卡片与首个标题之间的空隙
            Spacer(Modifier.height(24.dp))
        }
        if (state.rankings.isEmpty()) {
            item {
                if (isTablet) {
                    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                        repeat(2) {
                            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                                repeat(columns) {
                                    Box(
                                        Modifier
                                            .size(tileSize)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(Color.White.copy(alpha = 0.12f))
                                    )
                                }
                            }
                        }
                    }
                } else {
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
            }
        } else if (isTablet) {
            grouped.forEach { (title, ranks) ->
                item(key = "h-$title") { ChartSection(title) }
                ranks.chunked(columns).forEachIndexed { rowIndex, row ->
                    item(key = "row-$title-$rowIndex") {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(bottom = gap),
                            horizontalArrangement = Arrangement.spacedBy(gap)
                        ) {
                            row.forEach { item ->
                                ChartTile(
                                    item = item,
                                    size = tileSize,
                                    onClick = { state.openRanking(item) }
                                )
                            }
                            repeat(columns - row.size) {
                                Spacer(Modifier.width(tileSize))
                            }
                        }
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
            .pressClick(onClick = onClick)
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

/** 单曲搜索结果：手机一行一首；平板两列并排，一屏多看一倍。 */
@Composable
private fun SongsResult(state: AppState, isTablet: Boolean) {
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
        if (isTablet) {
            items(
                items = state.visibleTracks.chunked(2),
                key = { row -> row.joinToString("/") { it.id } },
                contentType = { "song-pair" }
            ) { row ->
                Row(Modifier.fillMaxWidth().animateItem()) {
                    row.forEach { track ->
                        val index = state.tracks.indexOfFirst { it.id == track.id }
                        TrackRow(
                            track = track,
                            active = state.currentTrack?.id == track.id && state.playing,
                            onClick = { state.select(index) },
                            onPlayNext = { state.playNextTrack(track) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    // 奇数条时补一格空位，最后一行不会把单曲拉成整行宽
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        } else {
            items(state.visibleTracks, key = { it.id }, contentType = { "song" }) { track ->
                val index = state.tracks.indexOfFirst { it.id == track.id }
                TrackRow(
                    track = track,
                    active = state.currentTrack?.id == track.id && state.playing,
                    onClick = { state.select(index) },
                    onPlayNext = { state.playNextTrack(track) },
                    modifier = Modifier.animateItem()
                )
            }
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

/** 专辑搜索结果：手机一行一张；平板两列并排。 */
@Composable
private fun AlbumsResult(state: AppState, isTablet: Boolean) {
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
        if (isTablet) {
            items(
                items = state.albums.chunked(2),
                key = { row -> row.joinToString("/") { it.id } },
                contentType = { "album-pair" }
            ) { row ->
                Row(Modifier.fillMaxWidth().animateItem()) {
                    row.forEach { album ->
                        AlbumRow(
                            album = album,
                            onClick = { state.openAlbum(album) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        } else {
            items(state.albums, key = { it.id }, contentType = { "album" }) { album ->
                AlbumRow(
                    album = album,
                    onClick = { state.openAlbum(album) },
                    modifier = Modifier.animateItem()
                )
            }
        }
    }
}

/** 一张专辑：封面 + 名称/歌手 + 发行日期，手机整行、平板半行共用。 */
@Composable
private fun AlbumRow(
    album: AlbumItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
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
                    .pressClick { onQueryChange("") },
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
                    .pressClick(onClick = onSearch)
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
            .pressClick(pressedScale = 0.86f, onClick = onClick)
            .clip(CircleShape)
            .background(Color.White),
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
            .pressClick(pressedScale = 0.97f) { state.showLiked = true }
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.08f))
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
                        state.playList(list, "我喜欢的音乐")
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

/** 搜索结果里的发行时间：接口给毫秒时间戳，按本机时区显示成年月日。 */
private val publishDateFormat = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault())

@Composable
private fun TrackRow(
    track: Track,
    active: Boolean,
    onClick: () -> Unit,
    onPlayNext: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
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
                if (track.publishTime > 0L) {
                    "${track.artist} · ${publishDateFormat.format(java.util.Date(track.publishTime))}"
                } else {
                    track.artist
                },
                fontSize = 11.sp,
                color = Color.White.copy(alpha = 0.62f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (track.popularity > 0) {
            HeatFlame(track.popularity)
            Spacer(Modifier.width(8.dp))
        }
        TrackMenuButton(onInsertNext = onPlayNext)
    }
}

/** 平板榜单卡片：封面 + 国旗角标 + 名称/更新频率，铺在多列网格里。 */
@Composable
private fun ChartTile(item: RankItem, size: androidx.compose.ui.unit.Dp, onClick: () -> Unit) {
    val code = rankFlagCode(item.id, item.name, item.flag)
    Column(
        Modifier
            .width(size)
            .pressClick(pressedScale = 0.96f, onClick = onClick)
    ) {
        Box {
            CoverImage(item.coverUrl, size, 12.dp)
            if (code.isNotBlank()) {
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .width(28.dp)
                        .height(17.dp)
                        .clip(RoundedCornerShape(2.dp))
                ) {
                    Image(
                        painter = painterResource(flagDrawable(code)),
                        contentDescription = "${item.name} 国旗",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            item.name,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(2.dp))
        Text(
            item.note,
            fontSize = 10.sp,
            color = Color.White.copy(alpha = 0.42f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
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
            .pressClick(pressedScale = 0.97f) { state.openDaily() }
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.08f))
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
                        state.playList(list, "今日推荐")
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
