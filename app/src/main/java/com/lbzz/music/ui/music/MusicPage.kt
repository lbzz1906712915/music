package com.lbzz.music.ui.music

import com.lbzz.guard.components.FathomColors
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lbzz.music.data.AlbumItem
import com.lbzz.guard.components.FathomSegmented
import com.lbzz.guard.components.FathomSpace
import com.lbzz.guard.components.FathomInput
import com.lbzz.guard.components.FathomButtonTone
import com.lbzz.guard.components.FathomButtonSize
import com.lbzz.guard.components.FathomButton
import com.lbzz.guard.components.FathomGlassSurface
import com.lbzz.guard.components.LocalFathomBackdrop
import com.lbzz.guard.components.Motion
import com.lbzz.guard.components.fathomBackdropSource
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.text.input.rememberTextFieldState
import com.lbzz.music.data.AppState
import com.lbzz.music.data.RankItem
import com.lbzz.music.data.Track
import com.lbzz.music.ui.CoverArt
import com.lbzz.guard.components.BarsLoading
import com.lbzz.guard.components.CoverImage
import com.lbzz.guard.components.AvatarImage
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import com.lbzz.music.data.ArtistItem
import com.lbzz.guard.components.HeatFlame
import com.lbzz.music.ui.common.TrackMenuButton
import com.lbzz.music.ui.common.pressClick
import com.lbzz.guard.components.fathomScrollEdgeFade
import androidx.compose.foundation.lazy.rememberLazyListState
import com.lbzz.guard.components.FathomThemeMode
import com.lbzz.guard.components.FathomThemeState
import com.lbzz.music.ui.theme.AppColor

@Composable
fun MusicPage(
    state: AppState,
    onOpenSource: () -> Unit,
    onOpenSettings: () -> Unit,
    bottomInset: androidx.compose.ui.unit.Dp = 0.dp,
) {
    LaunchedEffect(Unit) { state.loadRankings() }
    val isTablet = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 600
    var searchTab by remember { mutableIntStateOf(0) }
    // 搜索态 = 输入法升起来了，或者框里还有内容：
    // 点一下搜索框、键盘弹出就收起标题栏把搜索框顶到页面上沿；
    // 收起键盘时，框里没内容就退出搜索态回发现首页，有内容就留在搜索结果页。
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val searching = imeVisible || state.searchQuery.isNotBlank()
    // 搜索这一块容器的统一底色（搜索框、结果页签共用）：
    // 按主题反着来——浅色档铺浅白、深色档铺浅黑，两档都是半透，不盖成实心
    val fieldFill = if (FathomThemeState.mode == FathomThemeMode.Light) {
        FathomColors.Card.copy(alpha = 0.5f)
    } else {
        FathomColors.White.copy(alpha = 0.07f)
    }
    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        // 顶栏只留内容、不铺玻璃底：这一页的背景是封面光晕，磨砂会把顶部压暗一截。
        // 进入搜索态时整行高度弹簧收起，搜索框跟着平滑上移到页顶。
        AnimatedVisibility(
            visible = !searching,
            enter = expandVertically(
                animationSpec = Motion.spatialSizeStrict,
                expandFrom = Alignment.Top,
            ) + fadeIn(animationSpec = Motion.fade),
            exit = shrinkVertically(
                animationSpec = Motion.spatialSizeStrict,
                shrinkTowards = Alignment.Top,
            ) + fadeOut(animationSpec = Motion.fade),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(
                        start = FathomSpace.pageEdge,
                        top = FathomSpace.sm,
                        end = FathomSpace.pageEdge,
                        bottom = FathomSpace.md,
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 左边只放品牌标记那三根渐变波形条，不带图标白底
                Image(
                    painter = painterResource(com.lbzz.music.R.drawable.ic_brand_bars),
                    contentDescription = "聆",
                    modifier = Modifier.size(width = 10.dp, height = 16.dp)
                )
                Spacer(Modifier.weight(1f))
                Box(
                    Modifier
                        .size(38.dp)
                        .pressClick(onClick = onOpenSettings),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.Settings, "设置", Modifier.size(22.dp), tint = FathomColors.White.copy(alpha = 0.62f))
                }
            }
        }

        SearchBar(
            query = state.searchQuery,
            onQueryChange = { state.onQueryChange(it) },
            onSearch = { state.submitSearch() },
            onClear = { state.cancelSearch() },
            fill = fieldFill,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp)
        )

        if (state.searchQuery.isBlank()) {
            HomeFeed(state = state, isTablet = isTablet, bottomInset = bottomInset)
        } else {
            // 搜索：单曲 / 专辑 两个页签，结果直接顶到搜索框下面
            // 页签跟搜索框用同一种半透底（不做玻璃），这一块容器口径一致
            FathomSegmented(
                items = listOf("单曲", "专辑"),
                selected = if (searchTab == 0) "单曲" else "专辑",
                onSelect = { searchTab = if (it == "单曲") 0 else 1 },
                track = fieldFill,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
            Spacer(Modifier.height(8.dp))
            LaunchedEffect(searchTab, state.searchQuery) {
                if (searchTab == 1) state.ensureAlbums()
            }
            if (searchTab == 0) {
                SongsResult(state, isTablet, bottomInset)
            } else {
                AlbumsResult(state, isTablet, bottomInset)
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
private fun HomeFeed(state: AppState, isTablet: Boolean, bottomInset: androidx.compose.ui.unit.Dp) {
    val pageBackdrop = LocalFathomBackdrop.current
    if (state.rankings.isEmpty() && state.rankingLoading) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            BarsLoading(startColor = AppColor.BarStart, endColor = AppColor.BarEnd)
        }
        return
    }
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
    // 登录态变了（登录/退出）就重拉关注歌手；没登录时列表清空
    LaunchedEffect(state.loggedIn) { state.ensureFollowedArtists() }
    LazyColumn(
        // 榜单还能上下滚的时候边缘轻微渐隐；滚到头就恢复清晰。
        // 列表上边界必须自己裁死：滚动内容、玻璃卡片的底和阴影都不许越出这个矩形。
        Modifier
            .fillMaxSize()
            .clipToBounds()
            .fathomScrollEdgeFade(listState)
            .then(if (pageBackdrop != null) Modifier.fathomBackdropSource(pageBackdrop) else Modifier),
        state = listState,
        // 底部留出播放条的位置：内容能一直滚到玻璃面板下面，被糊底压成雾
        contentPadding = PaddingValues(start = side, end = side, top = 4.dp, bottom = bottomInset + 28.dp)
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
            // 关注的歌手：跟在每日推荐下面（登录后才有）
            FollowedArtistsSection(state)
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
                                            .background(FathomColors.White.copy(alpha = 0.12f))
                                    )
                                }
                            }
                        }
                    }
                } else {
                    // 骨架跟真实布局一致：两栏两行
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        repeat(2) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                repeat(2) {
                                    Box(
                                        Modifier
                                            .weight(1f)
                                            .height(56.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(FathomColors.White.copy(alpha = 0.12f))
                                    )
                                }
                            }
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
                // 手机上榜单两栏并排：一屏能看到一倍数量的榜
                ranks.chunked(2).forEachIndexed { rowIndex, row ->
                    item(key = "row-$title-$rowIndex") {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(bottom = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            row.forEach { item ->
                                OfficialRankRow(
                                    id = item.id,
                                    name = item.name,
                                    note = item.note,
                                    flag = item.flag,
                                    onClick = { state.openRanking(item) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            // 奇数条时补一格空位，最后一行不会把单条拉成整行宽
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

/** 单曲搜索结果：手机一行一首；平板两列并排，一屏多看一倍。 */
@Composable
private fun SongsResult(state: AppState, isTablet: Boolean, bottomInset: androidx.compose.ui.unit.Dp) {
    val pageBackdrop = LocalFathomBackdrop.current
    if (state.searching) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(240.dp),
            contentAlignment = Alignment.Center
        ) {
            BarsLoading(startColor = AppColor.BarStart, endColor = AppColor.BarEnd)
        }
        return
    }
    if (state.visibleTracks.isEmpty() && state.searchedArtists.isEmpty()) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(180.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                if (state.searching) "正在搜索…" else state.searchError ?: "没有匹配的歌曲",
                style = MaterialTheme.typography.bodyMedium,
                color = FathomColors.White.copy(alpha = 0.4f)
            )
        }
        return
    }
    val listState = rememberLazyListState()
    LazyColumn(
        Modifier
            .fillMaxWidth()
            .clipToBounds()
            // 滚到玻璃播放条下面的内容淡成透明，再被面板糊一层
            .fathomScrollEdgeFade(listState)
            .then(if (pageBackdrop != null) Modifier.fathomBackdropSource(pageBackdrop) else Modifier),
        state = listState,
        contentPadding = PaddingValues(bottom = bottomInset + 16.dp)
    ) {
        item {
            // 搜到歌手就把歌手放第一条，右侧直接关注
            state.searchedArtists.firstOrNull()?.let { ArtistResultRow(state, it) }
        }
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
                            liked = track.id in state.likedIds,
                            onToggleLike = { state.toggleLikeTrack(track) },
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
                    liked = track.id in state.likedIds,
                    onToggleLike = { state.toggleLikeTrack(track) },
                    modifier = Modifier.animateItem()
                )
            }
        }
        item {
            Text(
                "搜索来自网易云，播放地址由音源脚本解析。点歌后若没声音，去设置里点一次“测试”。",
                style = MaterialTheme.typography.labelSmall,
                lineHeight = 17.sp,
                color = FathomColors.White.copy(alpha = 0.4f),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
            )
        }
    }
}

/** 搜到的歌手：结果页第一条，右侧直接关注 / 取消关注（同步网易云账号）。 */
@Composable
private fun ArtistResultRow(state: AppState, artist: ArtistItem) {
    val followed = state.followedArtists.any { it.id == artist.id }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AvatarImage(artist.avatarUrl, 52.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                artist.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = FathomColors.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                if (artist.albumSize > 0) "歌手 · ${artist.albumSize} 张专辑" else "歌手",
                style = MaterialTheme.typography.labelSmall,
                color = FathomColors.White.copy(alpha = 0.4f)
            )
        }
        FathomButton(
            text = if (followed) "已关注" else "关注",
            onClick = { state.toggleArtistFollow(artist) },
            size = FathomButtonSize.Small,
            tone = if (followed) FathomButtonTone.Outline else FathomButtonTone.Primary
        )
    }
}

/** 专辑搜索结果：手机一行一张；平板两列并排。 */
@Composable
private fun AlbumsResult(state: AppState, isTablet: Boolean, bottomInset: androidx.compose.ui.unit.Dp) {
    val pageBackdrop = LocalFathomBackdrop.current
    if (state.albumsLoading) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(240.dp),
            contentAlignment = Alignment.Center
        ) {
            BarsLoading(startColor = AppColor.BarStart, endColor = AppColor.BarEnd)
        }
        return
    }
    if (state.albums.isEmpty()) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(160.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                if (state.searching) "正在搜索…" else "没有匹配的专辑",
                style = MaterialTheme.typography.bodyMedium,
                color = FathomColors.White.copy(alpha = 0.4f)
            )
        }
        return
    }
    val listState = rememberLazyListState()
    LazyColumn(
        Modifier
            .fillMaxWidth()
            .clipToBounds()
            .fathomScrollEdgeFade(listState)
            .then(if (pageBackdrop != null) Modifier.fathomBackdropSource(pageBackdrop) else Modifier),
        state = listState,
        contentPadding = PaddingValues(bottom = bottomInset + 16.dp)
    ) {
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
                style = MaterialTheme.typography.labelLarge,
                color = FathomColors.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                album.artist,
                style = MaterialTheme.typography.labelSmall,
                color = FathomColors.White.copy(alpha = 0.62f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (album.publishTime > 0L) {
            Text(
                java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault())
                    .format(java.util.Date(album.publishTime)),
                style = MaterialTheme.typography.labelSmall,
                color = FathomColors.White.copy(alpha = 0.4f)
            )
        }
    }
}

@Composable
private fun SearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onClear: () -> Unit,
    fill: Color,
    modifier: Modifier = Modifier,
) {
    // 搜索结果跟着 state 里的 query 走，这里只把它镜像成 TextFieldState；
    // 输入框的胶囊形、渐隐、限高都由组件库 FathomInput 负责，页面不再手拼 BasicTextField
    val field = rememberTextFieldState(query)
    val focus = LocalFocusManager.current
    LaunchedEffect(query) {
        if (field.text.toString() != query) field.setTextAndPlaceCursorAtEnd(query)
    }
    LaunchedEffect(field) {
        snapshotFlow { field.text.toString() }.collect { if (it != query) onQueryChange(it) }
    }
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            FathomInput(
                state = field,
                placeholder = "搜索歌曲、歌手",
                placeholderColor = FathomColors.White.copy(alpha = 0.6f),
                maxLines = 1,
                // 搜索框不做玻璃：方寸一方的小框叠雾只会像"框自己发亮"，退回调用点给的半透薄底
                glass = false,
                fill = fill,
                onImeSend = onSearch,
                modifier = Modifier.fillMaxWidth()
            )
            // 有内容才出现：点它清空并退回搜索主页
            if (query.isNotEmpty()) {
                ClearFieldButton(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 6.dp),
                    onClick = {
                        focus.clearFocus()
                        onClear()
                    }
                )
            }
        }
        if (query.isNotEmpty()) {
            Spacer(Modifier.width(FathomSpace.xs))
            FathomButton(
                text = "搜索",
                onClick = onSearch,
                size = FathomButtonSize.Small,
                tone = FathomButtonTone.Transparent
            )
        }
    }
}

/**
 * 搜索框里的清空钮：一颗只糊不下雾的小玻璃圆钮，点了清空内容并退回搜索主页。
 */
@Composable
private fun ClearFieldButton(modifier: Modifier = Modifier, onClick: () -> Unit) {
    FathomGlassSurface(
        modifier = modifier
            .size(26.dp)
            .pressClick(pressedScale = 0.88f, onClick = onClick),
        shape = CircleShape,
        // 透明玻璃：只模糊、不下雾，底下的字不会被盖成白块
        mistAlpha = 0f,
        fallback = FathomColors.White.copy(alpha = 0.12f),
    ) {
        Icon(
            Icons.Filled.Close,
            contentDescription = "清空搜索",
            modifier = Modifier
                .align(Alignment.Center)
                .size(14.dp),
            tint = FathomColors.White.copy(alpha = 0.72f)
        )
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
    // 页面底是单色，玻璃的雾面和断光边看不出来：入口卡直接用 7% 白薄底（2026-12-09 用户定）。
    Box(
        modifier
            .fillMaxWidth()
            .height(96.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(FathomColors.White.copy(alpha = 0.07f))
            .pressClick(pressedScale = 0.97f) { state.openLiked() }
    ) {
        Row(
            Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 左边这块大封面直接开播，不进抽屉（点它以外的地方才开抽屉）
            Box(
                Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFFFF8A80), Color(0xFFD32F2F))))
                    .pressClick(pressedScale = 0.94f) { state.playLiked() },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.Favorite, null, Modifier.size(26.dp), tint = Color.White)
                Text(
                    "${state.likedTracks.size}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = 6.dp, top = 5.dp)
                )
                PlayBadge(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 5.dp, bottom = 5.dp),
                    onClick = { state.playLiked() }
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("收藏音乐", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = FathomColors.White)
                Spacer(Modifier.height(3.dp))
                val sub = "${state.likedTracks.size} 首"
                Text(
                    sub,
                    style = MaterialTheme.typography.bodySmall,
                    color = FathomColors.White.copy(alpha = 0.62f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(Icons.Filled.KeyboardArrowRight, null, Modifier.size(20.dp), tint = FathomColors.White.copy(alpha = 0.4f))
        }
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
    liked: Boolean = false,
    onToggleLike: (() -> Unit)? = null,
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
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                color = if (active) AppColor.Accent else FathomColors.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                if (track.publishTime > 0L) {
                    "${track.artist} · ${publishDateFormat.format(java.util.Date(track.publishTime))}"
                } else {
                    track.artist
                },
                style = MaterialTheme.typography.labelSmall,
                color = FathomColors.White.copy(alpha = 0.62f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (track.popularity > 0) {
            HeatFlame(track.popularity)
            Spacer(Modifier.width(8.dp))
        }
        TrackMenuButton(
            onInsertNext = onPlayNext,
            liked = liked,
            onToggleLike = onToggleLike,
            track = track,
        )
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
        // 更新频率压到最短，直接跟在榜名后面：「每周四更新」→「周四」
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                item.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = FathomColors.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            val shortNote = shortRankNote(item.note)
            if (shortNote.isNotBlank()) {
                Spacer(Modifier.width(6.dp))
                Text(
                    shortNote,
                    style = MaterialTheme.typography.labelSmall,
                    color = FathomColors.White.copy(alpha = 0.42f),
                    maxLines = 1
                )
            }
        }
    }
}


/**
 * 关注的歌手：横向一排头像，跟网易云账号同一份。
 * 点一下搜他的歌；长按取消关注（同步回网易云，成功才从列表里拿掉）。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FollowedArtistsSection(state: AppState) {
    val artists = state.followedArtists
    // 没登录时也留一块：让人知道这里同步的是什么、为什么是空的，点一下就去登录
    Column(Modifier.fillMaxWidth().padding(top = 20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "关注的歌手",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = FathomColors.White
            )
        }
        Spacer(Modifier.height(12.dp))
        if (artists.isEmpty()) {
            // 三种空态分开说：没登录 / 正在拉 / 拉回来是空的或失败了
            val hint = when {
                state.loginExpired -> "网易云登录已失效，点这里重新登录"
                !state.loggedIn -> "登录网易云后，这里同步你关注的歌手"
                state.artistsLoading -> "正在同步你关注的歌手…"
                state.artistsError != null -> "${state.artistsError}，点这里重试"
                else -> "还没有关注歌手，搜索歌手后点右边的「关注」"
            }
            Text(
                hint,
                style = MaterialTheme.typography.labelSmall,
                color = FathomColors.White.copy(alpha = 0.42f),
                modifier = Modifier.pressClick {
                    if (state.loginExpired || !state.loggedIn) state.openSettings() else state.reloadFollowedArtists()
                }
            )
            return@Column
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            items(artists, key = { it.id }) { artist ->
                Column(
                    Modifier
                        .width(68.dp)
                        .combinedClickable(
                            onClick = { state.searchArtist(artist.name) },
                            onLongClick = { state.toggleArtistFollow(artist) },
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    AvatarImage(artist.avatarUrl, 64.dp)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        artist.name,
                        style = MaterialTheme.typography.labelSmall,
                        color = FathomColors.White.copy(alpha = 0.82f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/** 每日推荐入口卡。 */
@Composable
private fun DailyCard(state: AppState, modifier: Modifier = Modifier) {
    // 同「收藏音乐」：页面底单色，玻璃看不出来，用 7% 白薄底。
    Box(
        modifier
            .fillMaxWidth()
            .height(96.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(FathomColors.White.copy(alpha = 0.07f))
            .pressClick(pressedScale = 0.97f) { state.openDaily() }
    ) {
        Row(
            Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 左边这块大封面直接开播，不进抽屉（点它以外的地方才开抽屉）
            Box(
                Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF8E6CEF), Color(0xFF3F51B5))))
                    .pressClick(pressedScale = 0.94f) { state.playDaily() },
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
                    onClick = { state.playDaily() }
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("每日推荐", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = FathomColors.White)
                Spacer(Modifier.height(3.dp))
                Text(
                    when {
                        state.dailyLoading -> "正在按你的口味生成…"
                        // 没拿到就直说原因，别让人猜是不是没数据
                        state.dailyTracks.isEmpty() -> when {
                            state.loginExpired -> "网易云登录已失效，重新登录后才有每日推荐"
                            state.dailyError != null -> state.dailyError!!
                            else -> "每天更新一次"
                        }
                        else -> "${state.dailyTracks.size} 首 · 每天更新"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = FathomColors.White.copy(alpha = 0.62f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(Icons.Filled.KeyboardArrowRight, null, Modifier.size(20.dp), tint = FathomColors.White.copy(alpha = 0.4f))
        }
    }
}
