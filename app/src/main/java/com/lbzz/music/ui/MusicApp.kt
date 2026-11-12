package com.lbzz.music.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import com.lbzz.music.ui.common.AvatarImage
import com.lbzz.music.ui.common.GlassBackdrop
import com.lbzz.music.ui.common.GlassBottomSheet
import com.lbzz.music.ui.common.TrackMenuButton
import com.lbzz.music.ui.common.PaletteBackground
import com.lbzz.music.ui.common.coverPalette
import androidx.compose.runtime.produceState
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.viewinterop.AndroidView
import android.webkit.WebViewClient
import android.webkit.WebView
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.Image
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.compose.ui.platform.LocalView
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.lbzz.music.data.AppState
import com.lbzz.music.data.AudioSource
import com.lbzz.music.data.Track
import com.lbzz.music.data.asClock
import com.lbzz.music.ui.common.MusicNoteGlyph
import com.lbzz.music.ui.common.CoverImage
import com.lbzz.music.ui.common.PauseGlyph
import com.lbzz.music.ui.common.PlayGlyph
import com.lbzz.music.ui.music.AlbumScreen
import com.lbzz.music.ui.music.ChartsScreen
import com.lbzz.music.ui.music.DailyScreen
import com.lbzz.music.ui.music.MusicPage
import com.lbzz.music.ui.music.RankingScreen
import com.lbzz.music.ui.player.QueueSheet
import com.lbzz.music.ui.player.PlayerScreen
import com.lbzz.music.ui.settings.SettingsScreen
import com.lbzz.music.ui.source.SourcePage
import com.lbzz.music.ui.theme.AppColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun MusicApp() {
    val context = LocalContext.current
    val state = remember { AppState(context) }
    // 平板（宽 ≥ 600dp）不显示底栏，直接左右滑动切换播放页和发现页
    val isTablet = LocalConfiguration.current.screenWidthDp >= 600
    val pagerState = rememberPagerState(pageCount = { 2 })
    val scope = rememberCoroutineScope()

    DisposableEffect(Unit) {
        onDispose { state.release() }
    }

    // 进软件就自动播上一首/收藏里的第一首
    LaunchedEffect(Unit) {
        state.autoStart()
        // 每日推荐：当天第一次打开后台算一次，之后用缓存
        state.ensureDaily()
    }

    // 状态栏/导航栏文字跟随页面深浅：播放页是深色底，图标就用浅色
    val view = LocalView.current
    // 播放页和发现页主界面都是深色底；只有叠在上面的浅色子页要深色图标
    val darkPage = pagerState.currentPage == 0 ||
        !(state.showDaily || state.showCharts || state.showAlbum || state.showRanking || state.showLiked)
    SideEffect {
        val window = (view.context as? android.app.Activity)?.window ?: return@SideEffect
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = !darkPage
        controller.isAppearanceLightNavigationBars = !darkPage
    }

    BackHandler(enabled = state.showDaily) { state.closeDaily() }
    BackHandler(enabled = state.showAlbum) { state.closeAlbum() }
    BackHandler(enabled = state.showCharts && !state.showAlbum && !state.showRanking) { state.closeCharts() }
    BackHandler(enabled = state.showRanking && !state.showAlbum) { state.closeRanking() }
    BackHandler(enabled = state.showSettings && !state.showRanking) { state.closeSettings() }
    BackHandler(enabled = state.showPlayer && !state.showSettings && !state.showRanking) { state.closePlayer() }
    BackHandler(enabled = state.showQueue) { state.closeQueue() }

    // 全 App 字号：用字体倍率缩放所有 sp 文本，设置里可调
    val baseDensity = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(
            density = baseDensity.density,
            fontScale = baseDensity.fontScale * state.fontScale
        )
    ) {
    Box(
        Modifier
            .fillMaxSize()
    ) {
        // 两个页面共用同一份背景：切页只换内容，不重算也不重画背景
        val pagePalette by produceState<List<Long>>(
            initialValue = emptyList(),
            state.current.coverUrl
        ) { value = coverPalette(state.current.coverUrl) }
        PaletteBackground(
            colors = pagePalette.ifEmpty {
                listOf(state.current.coverStart, state.current.coverEnd)
            },
            modifier = Modifier.fillMaxSize(),
            animated = false
        )
        Scaffold(
            containerColor = Color.Transparent,
            bottomBar = {
                if (!isTablet) Column(
                    Modifier
                        .navigationBarsPadding()
                        .background(Color(0xFF0B0B0F).copy(alpha = 0.72f))
                ) {
                    // 发现页底部留迷你条，播放页本身就是完整播放界面
                    if (pagerState.currentPage == 1 && state.currentTrack != null) MiniPlayer(state, onOpen = { scope.launch { pagerState.animateScrollToPage(0) } })
                    TabBar(
                        selected = pagerState.currentPage,
                        dark = true,
                        onSelect = { page -> scope.launch { pagerState.animateScrollToPage(page) } }
                    )
                }
            }
        ) { padding ->
            HorizontalPager(
                state = pagerState,
                // 两个页面都常驻组合：背景在外层共用，切页只搬内容，不重建、不重算背景
                beyondViewportPageCount = 1,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = padding.calculateBottomPadding())
            ) { page ->
                when (page) {
                    0 -> PlayerScreen(
                        state = state,
                        onOpenSettings = { state.openSettings() },
                        onOpenArtist = { name ->
                            state.searchArtist(name)
                            scope.launch { pagerState.animateScrollToPage(1) }
                        },
                        isActive = pagerState.currentPage == 0
                    )
                    else -> Box(Modifier.fillMaxSize()) {
                        MusicPage(
                            state = state,
                            onOpenSource = { scope.launch { pagerState.animateScrollToPage(0) } },
                            onOpenSettings = { state.openSettings() }
                        )
                        // 榜单在发现页内部展开，底栏与迷你播放条保持可见
                        GlassBottomSheet(
                            visible = state.showRanking,
                            onDismiss = { state.closeRanking() }
                        ) {
                            RankingScreen(state = state, onClose = { state.closeRanking() })
                        }
                        GlassBottomSheet(
                            visible = state.showDaily,
                            onDismiss = { state.closeDaily() }
                        ) {
                            DailyScreen(state = state, onClose = { state.closeDaily() })
                        }
                        GlassBottomSheet(
                            visible = state.showCharts,
                            onDismiss = { state.closeCharts() }
                        ) {
                            ChartsScreen(state = state, onClose = { state.closeCharts() })
                        }
                        GlassBottomSheet(
                            visible = state.showAlbum,
                            onDismiss = { state.closeAlbum() }
                        ) {
                            AlbumScreen(state = state, onClose = { state.closeAlbum() })
                        }
                        GlassBottomSheet(
                            visible = state.showLiked,
                            onDismiss = { state.showLiked = false }
                        ) {
                            GlassBackdrop(state = state, modifier = Modifier.fillMaxSize()) {
                                LikedSheetContent(state)
                            }
                        }
                    }
                }
            }
        }

        // 播放列表挂在根层：播放页、发现页（迷你条）点开都是同一个抽屉
        GlassBottomSheet(
            visible = state.showQueue,
            onDismiss = { state.closeQueue() }
        ) {
            QueueSheet(state)
        }

        // 设置和其他抽屉统一：从下往上滑出的半屏玻璃卡
        GlassBottomSheet(
            visible = state.showSettings,
            onDismiss = { state.closeSettings() }
        ) {
            SettingsDrawer(
                state = state,
                modifier = Modifier.fillMaxSize()
            )
        }

        if (state.showLogin) {
            LoginDialog(state)
        }

        state.crashReport?.let { report ->
            Dialog(onDismissRequest = { state.clearCrashReport() }) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF1B1B20))
                        .padding(16.dp)
                ) {
                    Text("上次崩溃", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        report.lineSequence().take(12).joinToString("\n"),
                        fontSize = 10.sp,
                        lineHeight = 14.sp,
                        color = Color.White.copy(alpha = 0.62f)
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "关闭",
                        fontSize = 13.sp,
                        color = AppColor.Accent,
                        modifier = Modifier
                            .align(Alignment.End)
                            .clickable { state.clearCrashReport() }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }

        state.toast?.let { message ->
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = if (state.currentTrack != null) 128.dp else 72.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xF01F2124))
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Text(message, fontSize = 12.sp, color = Color.White)
            }
        }

    }
    }
}

@Composable
private fun MiniPlayer(state: AppState, onOpen: () -> Unit) {
    val track = state.current
    val duration = state.durationMs
    val progress = if (duration > 0) (state.positionMs.toFloat() / duration) else 0f
    Column(
        Modifier
            .padding(horizontal = 8.dp)
            .padding(bottom = 4.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.10f))
            .clickable(onClick = onOpen)
    ) {
        val density = androidx.compose.ui.platform.LocalDensity.current
        val swipeThreshold = with(density) { 48.dp.toPx() }
        val swipe = remember { androidx.compose.animation.core.Animatable(0f) }
        val swipeScope = rememberCoroutineScope()
        var rowWidth by remember { mutableFloatStateOf(1f) }
        Row(
            Modifier
                .fillMaxWidth()
                .height(54.dp)
                .onSizeChanged { rowWidth = it.width.toFloat().coerceAtLeast(1f) }
                .graphicsLayer {
                    translationX = swipe.value
                    alpha = 1f - (kotlin.math.abs(swipe.value) / rowWidth) * 0.4f
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { _, amount ->
                            swipeScope.launch { swipe.snapTo(swipe.value + amount * 0.9f) }
                        },
                        onDragEnd = {
                            val moved = swipe.value
                            val out = if (moved < 0f) -rowWidth else rowWidth
                            if (kotlin.math.abs(moved) >= swipeThreshold) {
                                swipeScope.launch {
                                    // 先顺着手指滑出去，换歌后再从另一侧滑回来
                                    swipe.animateTo(out, androidx.compose.animation.core.tween(130))
                                    if (out < 0f) state.playNext() else state.playPrev()
                                    swipe.snapTo(-out)
                                    swipe.animateTo(0f, androidx.compose.animation.core.tween(170))
                                }
                            } else {
                                swipeScope.launch {
                                    swipe.animateTo(
                                        0f,
                                        androidx.compose.animation.core.spring(
                                            dampingRatio = 0.72f,
                                            stiffness = 520f
                                        )
                                    )
                                }
                            }
                        },
                        onDragCancel = { swipeScope.launch { swipe.animateTo(0f) } }
                    )
                }
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CoverArt(track, 40.dp, 8.dp)
            Spacer(Modifier.width(10.dp))
            Column(
                Modifier
                    .weight(1f)
                    .offset(y = 2.dp)
            ) {
                Text(
                    track.title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    track.artist,
                    fontSize = 11.sp,
                    color = Color.White.copy(alpha = 0.6f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box(
                Modifier
                    .size(40.dp)
                    .clickable { state.togglePlay() },
                contentAlignment = Alignment.Center
            ) {
                if (state.playing) {
                    PauseGlyph(Modifier.size(24.dp), Color.White)
                } else {
                    PlayGlyph(Modifier.size(24.dp), Color.White)
                }
            }
            Box(
                Modifier
                    .size(40.dp)
                    .clickable { state.openQueue() },
                contentAlignment = Alignment.Center
            ) {
                androidx.compose.foundation.Image(
                    painter = androidx.compose.ui.res.painterResource(com.lbzz.music.R.drawable.ic_flat_queue),
                    contentDescription = "播放列表",
                    modifier = Modifier.size(21.dp),
                    colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(Color.White)
                )
            }
        }
        Box(
            Modifier
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .height(2.dp)
                .background(AppColor.Accent)
        )
    }
}

@Composable
private fun TabBar(selected: Int, dark: Boolean, onSelect: (Int) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(44.dp)
            .background(if (dark) Color(0xFF0B0B0F) else AppColor.Bg)
    ) {
        TabItem("播放", selected == 0, dark, Modifier.weight(1f)) { onSelect(0) }
        TabItem("发现", selected == 1, dark, Modifier.weight(1f)) { onSelect(1) }
    }
}

@Composable
private fun TabItem(
    label: String,
    selected: Boolean,
    dark: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    // 选中白色、未选中灰色，不再用强调红；浅色底上白色看不见，就用近黑。
    val tint = when {
        selected && dark -> Color.White
        selected -> AppColor.TextPrimary
        dark -> Color.White.copy(alpha = 0.45f)
        else -> AppColor.TextTertiary
    }
    Column(
        modifier
            .fillMaxSize()
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        if (label == "播放") {
            MusicNoteGlyph(Modifier.size(24.dp), tint)
        } else {
            Icon(Icons.Filled.Search, null, Modifier.size(23.dp), tint = tint)
        }
    }
}

@Composable
fun CoverArt(track: Track, size: androidx.compose.ui.unit.Dp, radius: androidx.compose.ui.unit.Dp) {
    CoverImage(track.coverUrl, size, radius, track.coverStart, track.coverEnd)
}

@Composable
private fun LikedSheetContent(state: AppState) {
    var showImport by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 24.dp)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("我喜欢的音乐", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Spacer(Modifier.width(8.dp))
            Text("${state.likedTracks.size} 首", fontSize = 12.sp, color = Color.White.copy(alpha = 0.62f))
            Spacer(Modifier.weight(1f))
            Text(
                if (state.importing) "导入中…" else "导入歌单",
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = AppColor.Accent,
                modifier = Modifier.clickable(enabled = !state.importing) { showImport = true }
            )
        }
        if (showImport) {
            ImportDialog(
                importing = state.importing,
                onDismiss = { showImport = false },
                onImport = { link ->
                    showImport = false
                    state.importPlaylist(link)
                }
            )
        }
        if (state.likedTracks.isEmpty()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(160.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("还没有收藏歌曲", fontSize = 13.sp, color = Color.White.copy(alpha = 0.4f))
            }
        } else {
            LazyColumn(Modifier.fillMaxWidth()) {
                items(state.likedTracks, key = { it.id }) { track ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                state.playFromList(state.likedTracks, track, "我喜欢的音乐")
                                state.showLiked = false
                            }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CoverArt(track, 44.dp, 6.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                track.title,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "${track.artist} · ${track.album}",
                                fontSize = 11.sp,
                                color = Color.White.copy(alpha = 0.62f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        TrackMenuButton(onInsertNext = { state.playNextTrack(track) })
                        Spacer(Modifier.width(8.dp))
                        Box(
                            Modifier
                                .size(28.dp)
                                .clickable { state.toggleLike(track.id) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.Favorite, null, Modifier.size(17.dp), tint = AppColor.Accent)
                        }
                    }
                }
            }
        }
    }
}

/** 播放页下拉时收起用的箭头按钮，复用给 PlayerScreen。 */
@Composable
fun CollapseButton(onClick: () -> Unit) {
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(Icons.Filled.KeyboardArrowDown, "收起", Modifier.size(26.dp), tint = Color.White)
    }
}

/** 导入歌单：粘链接或直接填 ID，导入后整张收藏并开始下载。 */
@Composable
private fun ImportDialog(importing: Boolean, onDismiss: () -> Unit, onImport: (String) -> Unit) {
    var link by remember { mutableStateOf("") }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF1B1B20))
                .padding(20.dp)
        ) {
            Text("导入歌单", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Spacer(Modifier.height(4.dp))
            Text("粘贴网易云歌单链接，或直接填歌单 ID", fontSize = 12.sp, color = Color.White.copy(alpha = 0.62f))
            Spacer(Modifier.height(14.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF232329))
                    .padding(horizontal = 12.dp, vertical = 12.dp)
            ) {
                if (link.isEmpty()) {
                    Text(
                        "https://music.163.com/m/playlist?id=…",
                        fontSize = 13.sp,
                        color = Color.White.copy(alpha = 0.42f)
                    )
                }
                BasicTextField(
                    value = link,
                    onValueChange = { link = it },
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = TextStyle(fontSize = 13.sp, color = Color.White),
                    singleLine = true,
                    cursorBrush = SolidColor(AppColor.Accent)
                )
            }
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Text(
                    "取消",
                    fontSize = 14.sp,
                    color = Color.White.copy(alpha = 0.62f),
                    modifier = Modifier
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    if (importing) "导入中…" else "导入",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (link.isBlank() || importing) Color.White.copy(alpha = 0.42f) else AppColor.Accent,
                    modifier = Modifier
                        .clickable(enabled = link.isNotBlank() && !importing) { onImport(link.trim()) }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }
    }
}


/** 右侧设置抽屉：音源开关 + 缓存占用，就这两块。 */
@Composable
private fun SettingsDrawer(state: AppState, modifier: Modifier = Modifier) {
    GlassBackdrop(state = state, modifier = modifier) {
        Column(
            Modifier
                .fillMaxSize()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp)
        ) {
            // 只有标题固定，账号、音源、缓存都跟着列表一起滚
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("设置", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
            LazyColumn(Modifier.fillMaxSize()) {
                item {
                    AccountHeader(state)
                    Spacer(Modifier.height(6.dp))
                }
                item { DrawerSection("调音") }
                item { TuningSelector(state) }
                item { DrawerSection("字体") }
                item {
                    FontScaleSelector(
                        title = "字体大小",
                        current = state.fontScale,
                        options = FONT_OPTIONS,
                        onPick = { state.chooseFontScale(it) }
                    )
                }
                item {
                    FontScaleSelector(
                        title = "歌词字体大小",
                        current = state.lyricFontScale,
                        options = LYRIC_FONT_OPTIONS,
                        onPick = { state.chooseLyricFontScale(it) }
                    )
                }
                item { DrawerSection("播放") }
                item { DrawerAutoPlayRow(state) }
                item { DrawerSection("音源") }
                items(state.sources) { source -> DrawerSourceRow(state, source) }
                item { Spacer(Modifier.height(12.dp)) }
                item { DrawerSection("缓存") }
                item { DrawerCache(state) }
                item { Spacer(Modifier.height(26.dp)) }
            }
        }
    }
}

@Composable
private fun TuningSelector(state: AppState) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        AppState.TuningPreset.entries.forEach { preset ->
            val selected = state.tuningPreset == preset
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (selected) AppColor.Accent else Color.Transparent)
                    .clickable { state.chooseTuning(preset) }
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    preset.label,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (selected) Color.White else Color.White.copy(alpha = 0.7f)
                )
                Text(
                    preset.note,
                    fontSize = 9.sp,
                    color = if (selected) Color.White.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.35f),
                    modifier = Modifier.padding(top = 1.dp)
                )
            }
        }
    }
}


private val FONT_OPTIONS = listOf("小" to 0.9f, "标准" to 1f, "大" to 1.12f, "特大" to 1.25f)
private val LYRIC_FONT_OPTIONS = listOf("小" to 0.85f, "标准" to 1f, "大" to 1.2f, "特大" to 1.4f)

/** 字号选择：四档，和调音选择器同一套样式，选中即存。 */
@Composable
private fun FontScaleSelector(
    title: String,
    current: Float,
    options: List<Pair<String, Float>>,
    onPick: (Float) -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp)
    ) {
        Text(
            title,
            fontSize = 12.sp,
            color = Color.White.copy(alpha = 0.72f),
            modifier = Modifier.padding(bottom = 6.dp)
        )
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color.White.copy(alpha = 0.06f))
                .padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            options.forEach { (label, value) ->
                val selected = kotlin.math.abs(current - value) < 0.001f
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) AppColor.Accent else Color.Transparent)
                        .clickable { onPick(value) }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        label,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (selected) Color.White else Color.White.copy(alpha = 0.7f)
                    )
                }
            }
        }
    }
}

@Composable
private fun DrawerSection(text: String) {
    Text(
        text,
        fontSize = 12.sp,
        color = Color.White.copy(alpha = 0.5f),
        modifier = Modifier.padding(top = 12.dp, bottom = 6.dp)
    )
}

@Composable
private fun DrawerSourceRow(state: AppState, source: AudioSource) {
    val scope = rememberCoroutineScope()
    val status = when {
        source.testing -> "测试中"
        source.testResult == true -> "可用"
        source.testResult == false -> "不可用"
        else -> "未测试"
    }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 名称 + 测试状态同一行，不再有第二行说明，字号放大也不会被截断
        Row(
            Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                source.name,
                fontSize = 13.sp,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                status,
                fontSize = 10.sp,
                color = if (source.testing) AppColor.Accent else Color.White.copy(alpha = 0.42f),
                maxLines = 1
            )
        }
        Text(
            "测试",
            fontSize = 11.sp,
            color = AppColor.Accent,
            modifier = Modifier
                .clip(RoundedCornerShape(7.dp))
                .clickable(enabled = !source.testing) {
                    scope.launch { state.testSource(source.id) }
                }
                .padding(horizontal = 7.dp, vertical = 3.dp)
        )
        Spacer(Modifier.width(2.dp))
        Box(
            Modifier.graphicsLayer {
                scaleX = 0.8f
                scaleY = 0.8f
            }
        ) {
            Switch(
                checked = source.enabled,
                onCheckedChange = { state.toggleSource(source.id) },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = AppColor.Accent,
                    uncheckedThumbColor = Color.White.copy(alpha = 0.7f),
                    uncheckedTrackColor = Color.White.copy(alpha = 0.15f)
                )
            )
        }
    }
}

@Composable
private fun DrawerAutoPlayRow(state: AppState) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text("打开软件自动播放", fontSize = 13.sp, color = Color.White)
            Text(
                "关掉后进软件只恢复上次曲目，不自己出声",
                fontSize = 10.sp,
                color = Color.White.copy(alpha = 0.4f),
                modifier = Modifier.padding(top = 2.dp)
            )
        }
        Box(
            Modifier.graphicsLayer {
                scaleX = 0.8f
                scaleY = 0.8f
            }
        ) {
            Switch(
                checked = state.autoPlayOnOpen,
                onCheckedChange = { state.changeAutoPlayOnOpen(it) },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = AppColor.Accent,
                    uncheckedThumbColor = Color.White.copy(alpha = 0.7f),
                    uncheckedTrackColor = Color.White.copy(alpha = 0.15f)
                )
            )
        }
    }
}

@Composable
private fun DrawerCache(state: AppState) {
    val empty = state.clearableCacheSongs == 0 && state.clearableCacheBytes == 0L
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 左：固定缓存
        Column(Modifier.weight(1f)) {
            Text("固定缓存", fontSize = 12.sp, color = Color.White.copy(alpha = 0.55f))
            Text(
                "${state.fixedCacheSongs} 首",
                fontSize = 13.sp,
                color = Color.White,
                modifier = Modifier.padding(top = 2.dp)
            )
            Text(
                formatBytes(state.fixedCacheBytes),
                fontSize = 10.sp,
                color = Color.White.copy(alpha = 0.4f)
            )
        }
        // 中：可清理
        Column(Modifier.weight(1f)) {
            Text("可清理", fontSize = 12.sp, color = Color.White.copy(alpha = 0.55f))
            Text(
                "${state.clearableCacheSongs} 首",
                fontSize = 13.sp,
                color = Color.White,
                modifier = Modifier.padding(top = 2.dp)
            )
            Text(
                formatBytes(state.clearableCacheBytes),
                fontSize = 10.sp,
                color = Color.White.copy(alpha = 0.4f)
            )
        }
        // 右：清理按钮，占位最小
        Text(
            "清理",
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = if (empty) Color.White.copy(alpha = 0.28f) else AppColor.Accent,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(if (empty) Color.White.copy(alpha = 0.04f) else Color.White.copy(alpha = 0.09f))
                .clickable(enabled = !empty) { state.clearCache() }
                .padding(horizontal = 9.dp, vertical = 5.dp)
        )
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024L * 1024L -> "%.1f GB".format(bytes / (1024.0 * 1024.0 * 1024.0))
    bytes >= 1024L * 1024L -> "%.0f MB".format(bytes / (1024.0 * 1024.0))
    bytes >= 1024L -> "%.0f KB".format(bytes / 1024.0)
    else -> "${bytes} B"
}


/** 设置抽屉顶部的账号区：已登录显示头像/昵称，未登录给登录入口。 */
@Composable
private fun AccountHeader(state: AppState) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (state.loggedIn) {
                AvatarImage(state.loginAvatar, 44.dp)
            } else {
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.08f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text("云", fontSize = 16.sp, color = Color.White.copy(alpha = 0.6f))
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (state.loggedIn) state.loginNickname else "未登录",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    when {
                        !state.loggedIn -> "登录后使用网易云每日推荐，并同步收藏"
                        state.syncingLikes -> "正在同步收藏…"
                        else -> "网易云已登录"
                    },
                    fontSize = 11.sp,
                    color = Color.White.copy(alpha = 0.45f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (state.loggedIn) {
                Text(
                    if (state.syncingLikes) "同步中…" else "同步",
                    fontSize = 12.sp,
                    color = if (state.syncingLikes) Color.White.copy(alpha = 0.4f) else AppColor.Accent,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = !state.syncingLikes) { state.syncLikedFromAccount() }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
                Text(
                    "退出",
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.5f),
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { state.logout() }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            } else {
                Text(
                    "登录",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(AppColor.Accent)
                        .clickable { state.openLogin() }
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }
        }
        // 只有手动点过同步才显示结果，自动同步不占地方
        if (state.loggedIn && state.syncSummary.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                state.syncSummary,
                fontSize = 11.sp,
                color = Color.White.copy(alpha = 0.42f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** 登录：扫码优先，手机号验证码作为备选。 */
@Composable
private fun LoginDialog(state: AppState) {
    var tab by remember { mutableIntStateOf(0) }
    var phone by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { state.stopQrLogin() }
    Dialog(onDismissRequest = { state.closeLogin() }) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF1B1B20))
                .padding(20.dp)
        ) {
            Text("登录网易云音乐", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Text(
                    "网页登录",
                    fontSize = 13.sp,
                    fontWeight = if (tab == 0) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (tab == 0) Color.White else Color.White.copy(alpha = 0.45f),
                    modifier = Modifier.clickable { tab = 0 }
                )
                Text(
                    "手机号登录",
                    fontSize = 13.sp,
                    fontWeight = if (tab == 1) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (tab == 1) Color.White else Color.White.copy(alpha = 0.45f),
                    modifier = Modifier.clickable { tab = 1 }
                )
            }
            Spacer(Modifier.height(14.dp))
            if (tab == 0) {
                Text(
                    "在下面页面登录网易云（短信/二维码都行），登录成功会自动完成",
                    fontSize = 11.sp,
                    color = Color.White.copy(alpha = 0.45f)
                )
                Spacer(Modifier.height(8.dp))
                WebLoginView(state)
            } else {
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it.filter { c -> c.isDigit() }.take(11) },
                    label = { Text("手机号") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    colors = darkFieldColors()
                )
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = code,
                        onValueChange = { code = it.filter { c -> c.isDigit() }.take(6) },
                        label = { Text("验证码") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = darkFieldColors()
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (state.loginSending) "发送中…" else "获取验证码",
                        fontSize = 12.sp,
                        color = AppColor.Accent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(enabled = !state.loginSending) { state.sendLoginCode(phone) }
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                    )
                }
                state.loginError?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, fontSize = 11.sp, color = Color(0xFFFF6B6B))
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    if (state.loginBusy) "登录中…" else "登录",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.End)
                        .clip(RoundedCornerShape(10.dp))
                        .background(AppColor.Accent)
                        .clickable(enabled = !state.loginBusy) { state.doLogin(phone, code) }
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "取消",
                fontSize = 13.sp,
                color = Color.White.copy(alpha = 0.6f),
                modifier = Modifier
                    .align(Alignment.End)
                    .clickable { state.closeLogin() }
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            )
        }
    }
}

/** 深色底上的输入框配色，保证文字看得清。 */
@Composable
private fun darkFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = Color.White,
    unfocusedTextColor = Color.White,
    focusedContainerColor = Color(0xFF232329),
    unfocusedContainerColor = Color(0xFF232329),
    cursorColor = AppColor.Accent,
    focusedBorderColor = AppColor.Accent,
    unfocusedBorderColor = Color.White.copy(alpha = 0.28f),
    focusedLabelColor = Color.White.copy(alpha = 0.75f),
    unfocusedLabelColor = Color.White.copy(alpha = 0.5f),
)

/** 网易云网页登录：官方页面在 App 内跑，登好之后从 CookieManager 取登录态。 */
@Composable
private fun WebLoginView(state: AppState) {
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_200)
            if (state.adoptWebCookie()) break
        }
    }
    AndroidView(
        modifier = Modifier
            .fillMaxWidth()
            .height(400.dp)
            .clip(RoundedCornerShape(12.dp)),
        factory = { ctx ->
            WebView(ctx).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.userAgentString =
                    "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 " +
                        "(KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36"
                webViewClient = WebViewClient()
                loadUrl("https://music.163.com/login")
            }
        }
    )
}
