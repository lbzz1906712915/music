package com.lbzz.music.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.Density
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import com.lbzz.music.ui.common.AvatarImage
import com.lbzz.music.ui.common.GlassBackdrop
import com.lbzz.music.ui.common.GlassBottomSheet
import com.lbzz.music.ui.common.TrackMenuButton
import com.lbzz.music.ui.common.CoverAuraBackground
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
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
import com.lbzz.music.ui.common.CoverImage
import com.lbzz.music.ui.common.PlayPauseGlyph
import com.lbzz.music.ui.music.AlbumScreen
import com.lbzz.music.ui.music.ChartsScreen
import com.lbzz.music.ui.music.DailyScreen
import com.lbzz.music.ui.music.MusicPage
import com.lbzz.music.ui.music.RankingScreen
import com.lbzz.music.ui.player.QueueSheet
import com.lbzz.music.ui.player.PlayerScreen
import com.lbzz.music.ui.source.SourcePage
import com.lbzz.music.update.UpdateCenter
import com.lbzz.music.update.UpdateState
import com.lbzz.music.ui.common.pressClick
import com.lbzz.music.ui.theme.AppColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * @param openRequest 从系统媒体卡/通知栏点回 App 的次数。变化时切回播放页，
 * 并按播放器真实状态同步曲目——不能拿落盘的 last_track 当准。
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun MusicApp(openRequest: Int = 0) {
    val context = LocalContext.current
    val state = remember { AppState(context) }
    // 平板（宽 ≥ 600dp）不显示底栏，直接左右滑动切换播放页和发现页
    val isTablet = LocalConfiguration.current.screenWidthDp >= 600
    val pagerState = rememberPagerState(pageCount = { 2 })
    // 页面"当前是否可见"用 settledPage（滑动停下后才翻），拖拽过程中不会触发子页面重组
    val settledPage by remember { derivedStateOf { pagerState.settledPage } }
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current

    DisposableEffect(Unit) {
        onDispose { state.release() }
    }

    // 进软件就自动播上一首/收藏里的第一首
    LaunchedEffect(Unit) {
        state.autoStart()
        // 每日推荐：当天第一次打开后台算一次，之后用缓存
        state.ensureDaily()
        // 收藏每次打开软件自动跟网易云对账一次，手机和平板自己就齐了
        state.autoSyncOnLaunch()
    }

    // 从系统媒体卡点回来：切到播放页，并把界面同步成播放器正在放的那首
    LaunchedEffect(openRequest) {
        if (openRequest <= 0) return@LaunchedEffect
        state.syncFromPlayer()
        pagerState.animateScrollToPage(0)
    }

    // 状态栏/导航栏文字跟随页面深浅：播放页是深色底，图标就用浅色。
    // 单独成组件：翻页时只有它自己重组，不会带着背景和整页重画。
    SystemBarTint(state = state, pagerState = pagerState)

    BackHandler(
        enabled = state.searchQuery.isNotBlank() &&
            pagerState.currentPage == 1 &&
            !state.panelOpen
    ) {
        state.cancelSearch()
        focusManager.clearFocus()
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
        CoverAuraBackground(
            url = state.current.coverUrl,
            colors = pagePalette.ifEmpty {
                listOf(state.current.coverStart, state.current.coverEnd)
            },
            modifier = Modifier
                .fillMaxSize()
                // 翻页视差：背景按滑动进度反向挪 6%，在绘制阶段读偏移，不参与重组
                .graphicsLayer {
                    translationX = -pagerState.currentPageOffsetFraction * size.width * 0.06f
                    scaleX = 1.06f
                    scaleY = 1.06f
                }
        )
        Scaffold(
            containerColor = Color.Transparent,
            bottomBar = {
                // 有歌就常驻这一块：高度恒定，翻页过程中不出现"底栏长出来/缩回去"，
                // 否则 Scaffold 会在拖到一半时重排整页（顿一下）。
                // 显示与否只改绘制层：透明度/位移直接跟翻页偏移走，拖拽全程零重组。
                if (!isTablet && state.currentTrack != null) {
                    Column(
                        Modifier
                            .navigationBarsPadding()
                            .graphicsLayer {
                                val f = (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                                    .coerceIn(0f, 1f)
                                alpha = f
                                translationY = size.height * (1f - f) * 0.5f
                            }
                    ) {
                        MiniPlayer(state, onOpen = { scope.launch { pagerState.animateScrollToPage(0) } })
                    }
                }
            }
        ) { padding ->
            HorizontalPager(
                state = pagerState,
                // 抽屉展开时禁止翻页：抽屉上的左右滑不该把底下页面带走
                userScrollEnabled = !state.panelOpen,
                // 两个页面都常驻组合：背景在外层共用，切页只搬内容，不重建、不重算背景
                beyondViewportPageCount = 1,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                when (page) {
                    // 播放页自己吃安全区（见 PlayerScreen），不吃 Scaffold 的底栏高度，
                    // 否则迷你播放条出现/消失会顺带把播放控制区顶上去又掉下来。
                    0 -> Box(Modifier.fillMaxSize()) {
                        PlayerScreen(
                            state = state,
                            onOpenSettings = { state.openSettings() },
                            onOpenArtist = { name ->
                                state.searchArtist(name)
                                scope.launch { pagerState.animateScrollToPage(1) }
                            },
                            isActive = settledPage == 0
                        )
                    }
                    else -> Box(
                        Modifier
                            .fillMaxSize()
                            .padding(bottom = padding.calculateBottomPadding())
                    ) {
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

        AppOverlays(state = state)

    }
    }
}


/**
 * 状态栏 / 导航栏图标深浅跟随当前页面。
 * 单独成组件：翻页时只有这一小块重组，不会把根层的背景和两个页面一起带进重组。
 */
@Composable
private fun SystemBarTint(state: AppState, pagerState: PagerState) {
    val view = LocalView.current
    // 播放页和发现页主界面都是深色底，图标用浅色；只有叠在上面的浅色子页才要深色图标。
    // 用 derivedStateOf 收口：只有"深浅"这个布尔结果真翻转才触发重组。
    val darkPage by remember {
        derivedStateOf {
            pagerState.currentPage == 0 ||
                !(state.showDaily || state.showCharts || state.showAlbum || state.showRanking || state.showLiked)
        }
    }
    SideEffect {
        val window = (view.context as? android.app.Activity)?.window ?: return@SideEffect
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = !darkPage
        controller.isAppearanceLightNavigationBars = !darkPage
    }
}


/**
 * 根层浮层：播放列表、设置抽屉、登录、崩溃报告、吐司。
 * 单独成组件，这些状态变化时只重组这一块，不会带着两个页面和背景一起重组。
 */
@Composable
private fun BoxScope.AppOverlays(state: AppState) {
    // 播放列表挂在根层：播放页、发现页（迷你条）点开都是同一个抽屉
    GlassBottomSheet(
        visible = state.showQueue,
        onDismiss = { state.closeQueue() }
    ) {
        QueueSheet(state)
    }

    // 设置和其他抽屉统一：从下往上滑出的玻璃卡；设置内容多，给更高的面板
    GlassBottomSheet(
        visible = state.showSettings,
        onDismiss = { state.closeSettings() },
        heightFraction = 0.92f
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
                        .pressClick { state.clearCrashReport() }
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

@Composable
private fun MiniPlayer(state: AppState, onOpen: () -> Unit) {
    // 只读歌名/封面这类换歌才变的状态；进度在绘制阶段单独读，见下方进度条
    val track = state.current
    // 卡片宽度收窄靠外边距，不是靠拉大圆角；圆角只是常规圆角
    Box(
        Modifier
            .padding(horizontal = 20.dp)
            .padding(bottom = 10.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            // 深色底只跟着卡片走：以前是整条底栏铺满全宽，两侧会漏出一条"老底栏"
            .background(Color(0xFF0B0B0F).copy(alpha = 0.55f))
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
                .height(64.dp)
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
                .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CoverArt(track, 40.dp, 8.dp)
            Spacer(Modifier.width(10.dp))
            Column(
                Modifier.weight(1f)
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
                    .pressClick { state.togglePlay() },
                contentAlignment = Alignment.Center
            ) {
                PlayPauseGlyph(state.playing, Modifier.size(24.dp), Color.White)
            }
            Box(
                Modifier
                    .size(40.dp)
                    .pressClick { state.openQueue() },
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
        // 进度条只在绘制阶段读位置：每 500ms 的进度更新只重画这一根线，不重组整条迷你播放器。
        // 用 align 叠在卡片底部，不参与布局，所以上面那行控件始终是垂直居中的。
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 4.dp)
                .height(2.dp)
                .drawBehind {
                    val total = state.durationMs
                    val fraction = if (total > 0) (state.positionMs.toFloat() / total).coerceIn(0f, 1f) else 0f
                    drawRect(AppColor.Accent, size = Size(size.width * fraction, size.height))
                }
        )
    }
}

@Composable
fun CoverArt(track: Track, size: androidx.compose.ui.unit.Dp, radius: androidx.compose.ui.unit.Dp) {
    CoverImage(track.coverUrl, size, radius, track.coverStart, track.coverEnd)
}

@Composable
private fun LikedSheetContent(state: AppState) {
    var showImport by remember { mutableStateOf(false) }
    // 收藏列表每次读都会重新拼一遍（filter + map），这里只读一次给下面复用
    val liked = state.likedTracks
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
            Text("${liked.size} 首", fontSize = 12.sp, color = Color.White.copy(alpha = 0.62f))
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
        if (liked.isEmpty()) {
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
                items(liked, key = { it.id }, contentType = { "track" }) { track ->
                    Row(
                        Modifier
                            // 取消收藏 / 补歌进来时整行平滑让位
                            .animateItem()
                            .fillMaxWidth()
                            .clickable {
                                state.playFromList(liked, track, "我喜欢的音乐")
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
                                .pressClick { state.toggleLike(track.id) },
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
            .pressClick(onClick = onClick),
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


/**
 * 设置抽屉：账号在最上，下面按「声音 / 显示 / 播放 / 音源 / 缓存 / 关于」分成几张卡片。
 * 卡片内一行一件事，标题在左、控件在右，行高压到 42–46dp，一屏能看完。
 */
@Composable
private fun SettingsDrawer(state: AppState, modifier: Modifier = Modifier) {
    GlassBackdrop(state = state, modifier = modifier) {
        Column(
            Modifier
                .fillMaxSize()
                .navigationBarsPadding()
        ) {
            // 只有标题固定，其余跟着列表一起滚
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("设置", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)
            ) {
                item {
                    AccountHeader(state)
                    Spacer(Modifier.height(2.dp))
                }
                item { SettingsSectionLabel("声音") }
                item { TuningSelector(state) }
                item { SettingsSectionLabel("显示") }
                item {
                    SettingsCard {
                        SettingsSliderRow(
                            label = "字体大小",
                            value = state.fontScale,
                            range = 0.8f..1.4f,
                            onChange = { state.chooseFontScale(it) }
                        )
                        SettingsDivider()
                        SettingsSliderRow(
                            label = "歌词字号",
                            value = state.lyricFontScale,
                            range = 0.8f..1.6f,
                            onChange = { state.chooseLyricFontScale(it) }
                        )
                    }
                }
                item { SettingsSectionLabel("播放") }
                item { SettingsCard { DrawerAutoPlayRow(state) } }
                item { SettingsSectionLabel("音源") }
                item {
                    SettingsCard {
                        state.sources.forEachIndexed { index, source ->
                            if (index > 0) SettingsDivider()
                            DrawerSourceRow(state, source)
                        }
                    }
                }
                item { SettingsSectionLabel("缓存") }
                item { SettingsCard { DrawerCache(state) } }
                item { SettingsSectionLabel("关于") }
                item { DrawerUpdate(state) }
            }
        }
    }
}

/** 设置卡片：一个分区一个圆角容器，行之间用细分隔线；给了 onClick 就整张卡都是按钮。 */
@Composable
private fun SettingsCard(
    onClick: (() -> Unit)? = null,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
) {
    Column(
        Modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) {
                    Modifier.pressClick(pressedScale = 0.985f, onClick = onClick)
                } else {
                    Modifier
                }
            )
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.055f)),
        content = content
    )
}

@Composable
private fun SettingsDivider() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(start = 14.dp)
            .height(0.7.dp)
            .background(Color.White.copy(alpha = 0.055f))
    )
}

/** 分区标题：比正文小一号、低一档亮度，靠留白分组而不是靠大面积卡片。 */
@Composable
private fun SettingsSectionLabel(text: String) {
    Text(
        text,
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
        color = Color.White.copy(alpha = 0.42f),
        modifier = Modifier.padding(start = 4.dp, top = 14.dp, bottom = 6.dp)
    )
}

/** 卡片里的一行滑条：标题与当前百分比同一行，滑条铺满下一行。 */
@Composable
private fun SettingsSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 2.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                fontSize = 13.sp,
                color = Color.White.copy(alpha = 0.88f),
                modifier = Modifier.weight(1f)
            )
            Text(
                "${(value * 100).roundToInt()}%",
                fontSize = 12.sp,
                color = Color.White.copy(alpha = 0.55f)
            )
        }
        Slider(
            value = value,
            onValueChange = { onChange(quantizeScale(it, range)) },
            valueRange = range,
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp),
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = AppColor.Accent,
                inactiveTrackColor = Color.White.copy(alpha = 0.18f)
            )
        )
    }
}

/** 字号滑条按 5% 取整：拖到哪算哪，但不留 113% 这种没意义的刻度。 */
private fun quantizeScale(value: Float, range: ClosedFloatingPointRange<Float>): Float {
    val step = 0.05f
    return ((value / step).roundToInt() * step).coerceIn(range.start, range.endInclusive)
}

@Composable
private fun TuningSelector(state: AppState) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.055f))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        AppState.TuningPreset.entries.forEach { preset ->
            val selected = state.tuningPreset == preset
            Column(
                Modifier
                    .weight(1f)
                    .pressClick(pressedScale = 0.94f) { state.chooseTuning(preset) }
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (selected) AppColor.Accent else Color.Transparent)
                    .padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    preset.label,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (selected) Color.White else Color.White.copy(alpha = 0.7f),
                    maxLines = 1
                )
                Text(
                    preset.note,
                    fontSize = 8.5.sp,
                    color = if (selected) Color.White.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.35f),
                    maxLines = 1,
                    modifier = Modifier.padding(top = 1.dp)
                )
            }
        }
    }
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
            .heightIn(min = 42.dp)
            .padding(horizontal = 14.dp, vertical = 2.dp),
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
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text("打开软件自动播放", fontSize = 13.sp, color = Color.White)
            Text(
                "关掉后进软件只恢复上次曲目，不自己出声",
                fontSize = 10.sp,
                color = Color.White.copy(alpha = 0.4f),
                modifier = Modifier.padding(top = 1.dp)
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
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 左：固定缓存
        Column(Modifier.weight(1f)) {
            Text("已缓存", fontSize = 10.sp, color = Color.White.copy(alpha = 0.42f))
            Text(
                "${state.fixedCacheSongs} 首 · ${formatBytes(state.fixedCacheBytes)}",
                fontSize = 12.5.sp,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
        // 中：可清理
        Column(Modifier.weight(1f)) {
            Text("可清理", fontSize = 10.sp, color = Color.White.copy(alpha = 0.42f))
            Text(
                if (empty) "无" else "${state.clearableCacheSongs} 首 · ${formatBytes(state.clearableCacheBytes)}",
                fontSize = 12.5.sp,
                color = if (empty) Color.White.copy(alpha = 0.45f) else Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
        // 右：清理按钮
        Text(
            "清理",
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = if (empty) Color.White.copy(alpha = 0.28f) else AppColor.Accent,
            modifier = Modifier
                .pressClick(enabled = !empty) { state.clearCache() }
                .clip(RoundedCornerShape(8.dp))
                .background(if (empty) Color.White.copy(alpha = 0.04f) else Color.White.copy(alpha = 0.09f))
                .padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

/**
 * 「版本 + 检查更新」：一行「版本 — 版本号」，整张卡点一下就检查。
 *
 * 口径（用户 2026-11-15 定）：卡片不写状态、不摆按钮；结果用屏幕下侧的提示条弹一句
 * （已是最新 / 失败原因 / 已下载），下载进度看通知栏。进页面时的旧状态不重复弹。
 * 已下载好再点卡片就交给系统安装器（后台时只能点通知，Android 10 起不许后台启动 Activity）。
 */
@Composable
private fun DrawerUpdate(app: AppState) {
    val context = LocalContext.current
    val state = UpdateCenter.state
    // 装机版本只取一次：装新包会整个进程重启，没必要每帧读 PackageManager
    val versionName = remember { runCatching { UpdateCenter.installed(context).second }.getOrNull() ?: "-" }

    // 通知栏进度要 POST_NOTIFICATIONS（Android 13+，启动时已申请过）。
    // 这里兜底：当初拒了，第一次点检查时再问一次，拒了也照下——只是看不到进度。
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { UpdateCenter.check(context) }
    fun onCheck() {
        val needPermission = Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        if (needPermission) permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        else UpdateCenter.check(context)
    }

    fun activate() {
        val message = when (state) {
            is UpdateState.Checking -> "正在检查更新…"
            is UpdateState.Downloading -> "正在下载，进度看通知栏"
            else -> null
        }
        if (message != null) {
            app.showToast(message)
            return
        }
        if (state is UpdateState.Ready && UpdateCenter.installReady(context)) return
        onCheck()
    }

    // 检查结果统一走底部提示条（AppState 那套）；进页面时已经是这个状态就不再弹一遍
    var lastHandled by remember { mutableStateOf<UpdateState>(state) }
    LaunchedEffect(state) {
        if (state === lastHandled) return@LaunchedEffect
        lastHandled = state
        val message = when (state) {
            is UpdateState.Latest -> "已是最新版本 ${state.versionName}"
            is UpdateState.Failed -> state.message
            is UpdateState.Ready ->
                if (UpdateCenter.foreground) "已下载，正在安装" else "已下载，点通知栏安装"
            else -> null
        }
        if (message != null) app.showToast(message)
    }

    SettingsCard(onClick = ::activate) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("版本", fontSize = 13.sp, color = Color.White.copy(alpha = 0.88f))
            Spacer(Modifier.weight(1f))
            Text(
                versionName,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = Color.White.copy(alpha = 0.55f)
            )
        }
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024L * 1024L -> "%.1f GB".format(bytes / (1024.0 * 1024.0 * 1024.0))
    bytes >= 1024L * 1024L -> "%.0f MB".format(bytes / (1024.0 * 1024.0))
    bytes >= 1024L -> "%.0f KB".format(bytes / 1024.0)
    else -> "${bytes} B"
}


/** 设置抽屉顶部的账号区：头像/昵称/一行状态，右侧同步和退出。 */
@Composable
private fun AccountHeader(state: AppState) {
    // 同步状态就写在昵称下面这一行，不再单独占一块
    val status = when {
        !state.loggedIn -> "登录后使用网易云每日推荐，并同步收藏"
        state.syncingLikes -> "正在同步收藏…"
        state.syncSummary.startsWith("同步失败") -> state.syncSummary
        state.syncSummary.isNotBlank() -> "已同步完成"
        else -> "网易云已登录"
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.055f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (state.loggedIn) {
            AvatarImage(state.loginAvatar, 38.dp)
        } else {
            Box(
                Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.08f)),
                contentAlignment = Alignment.Center
            ) {
                Text("云", fontSize = 14.sp, color = Color.White.copy(alpha = 0.6f))
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                if (state.loggedIn) state.loginNickname else "未登录",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                status,
                fontSize = 10.5.sp,
                color = Color.White.copy(alpha = 0.45f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 1.dp)
            )
        }
        if (state.loggedIn) {
            Text(
                if (state.syncingLikes) "同步中" else "同步",
                fontSize = 12.sp,
                color = if (state.syncingLikes) Color.White.copy(alpha = 0.4f) else AppColor.Accent,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .pressClick(enabled = !state.syncingLikes) { state.syncLikedFromAccount() }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
            Text(
                "退出",
                fontSize = 12.sp,
                color = Color.White.copy(alpha = 0.5f),
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .pressClick { state.logout() }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        } else {
            Text(
                "登录",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                color = Color.White,
                modifier = Modifier
                    .pressClick(pressedScale = 0.94f) { state.openLogin() }
                    .clip(RoundedCornerShape(10.dp))
                    .background(AppColor.Accent)
                    .padding(horizontal = 14.dp, vertical = 6.dp)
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
                    modifier = Modifier.pressClick { tab = 0 }
                )
                Text(
                    "手机号登录",
                    fontSize = 13.sp,
                    fontWeight = if (tab == 1) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (tab == 1) Color.White else Color.White.copy(alpha = 0.45f),
                    modifier = Modifier.pressClick { tab = 1 }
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
                            .pressClick(enabled = !state.loginSending) { state.sendLoginCode(phone) }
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
                        .pressClick(pressedScale = 0.94f, enabled = !state.loginBusy) { state.doLogin(phone, code) }
                        .clip(RoundedCornerShape(10.dp))
                        .background(AppColor.Accent)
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
                    .pressClick { state.closeLogin() }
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
