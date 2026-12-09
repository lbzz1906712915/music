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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import com.lbzz.music.ui.common.AvatarImage
import com.lbzz.music.ui.common.BarsLoading
import com.lbzz.music.ui.common.TrackMenuButton
import com.lbzz.music.ui.common.CoverAuraBackground
import com.lbzz.music.ui.common.PaletteBackground
import com.lbzz.music.ui.common.coverPalette
import androidx.compose.runtime.produceState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.snapshotFlow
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
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.lbzz.music.data.AppState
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
import com.lbzz.music.ui.player.CommentsSheet
import com.lbzz.music.ui.player.PlayerScreen
import com.lbzz.music.ui.source.SourceLibraryPage
import com.lbzz.guard.components.FathomButton
import com.lbzz.guard.components.FathomButtonSize
import com.lbzz.guard.components.FathomButtonTone
import com.lbzz.guard.components.FathomInput
import com.lbzz.guard.components.SectionLabel
import com.lbzz.guard.components.FathomDivider
import com.lbzz.guard.components.FathomRow
import com.lbzz.guard.components.FathomChipTone
import com.lbzz.guard.components.FathomChipShape
import com.lbzz.guard.components.FathomChip
import com.lbzz.guard.components.FathomCard
import com.lbzz.guard.components.FathomRadius
import com.lbzz.guard.components.FathomGlass
import com.lbzz.guard.components.FathomGlassHost
import com.lbzz.guard.components.FathomBottomDrawer
import com.lbzz.guard.components.FathomGlassMist
import com.lbzz.guard.components.FathomGlassSurface
import com.lbzz.guard.components.FathomRim
import com.lbzz.guard.components.FathomThemeState
import com.lbzz.guard.components.FathomThemeMode
import com.lbzz.guard.components.FathomSwitchRow
import com.lbzz.guard.components.LocalFathomBackdrop
import com.lbzz.guard.components.rememberFathomBackdrop
import com.lbzz.guard.components.fathomBackdropSource
import androidx.compose.material3.MaterialTheme
import com.lbzz.guard.components.FathomNoticeHost
import com.lbzz.guard.components.FathomColors
import com.lbzz.guard.components.FathomSegmented
import com.lbzz.guard.components.FathomSlider
import com.lbzz.guard.components.FathomSpace
import com.lbzz.guard.components.FathomToggleSwitch
import com.lbzz.music.ui.theme.AppThemeChoice
import com.lbzz.music.update.UpdateCenter
import com.lbzz.music.update.UpdateState
import com.lbzz.music.ui.common.pressClick
import com.lbzz.guard.components.fathomScrollEdgeFade
import com.lbzz.music.ui.theme.AppColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * @param openRequest 从系统媒体卡/通知栏点回 App 的次数。变化时切回播放页，
 * 并按播放器真实状态同步曲目——不能拿落盘的 last_track 当准。
 */
@OptIn(ExperimentalFoundationApi::class)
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
    BackHandler(enabled = state.showLibrary) { state.closeLibrary() }
    BackHandler(enabled = state.showPlayer && !state.showSettings && !state.showRanking) { state.closePlayer() }
    BackHandler(enabled = state.showQueue) { state.closeQueue() }

    // 全 App 字号：用字体倍率缩放所有 sp 文本，设置里可调
    val baseDensity = LocalDensity.current
    // 根录区只用于往 CompositionLocal 里传一个上下文（原生 backdrop 生效后已不再录任何东西）。
    // 保留它是为了让页面里的玻璃组件不必逐个传参，旧调用点也不用改。
    val backdrop = rememberFathomBackdrop()
    CompositionLocalProvider(
        LocalDensity provides Density(
            density = baseDensity.density,
            fontScale = baseDensity.fontScale * state.fontScale
        ),
        LocalFathomBackdrop provides backdrop,
    ) {
        Box(Modifier.fillMaxSize()) {
            // 录区这一层没变：只是给玻璃组件一个共同上下文，画什么已经不影响取像。
            Box(
                Modifier
                    .fillMaxSize()
                    .fathomBackdropSource(backdrop)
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
                    // 浅色档由底图自己把封面调成浅雾：上薄下厚，封面色相透得出来，
                    // 不再在外面盖一层 0.86 白把封面糊成一片灰白。
                    light = FathomThemeState.mode == FathomThemeMode.Light,
                    modifier = Modifier
                        .fillMaxSize()
                        // 翻页视差：背景按滑动进度反向挪 6%，在绘制阶段读偏移，不参与重组
                        .graphicsLayer {
                            translationX = -pagerState.currentPageOffsetFraction * size.width * 0.06f
                            scaleX = 1.06f
                            scaleY = 1.06f
                        }
                )
                // 迷你播放条不再借 Scaffold 的底栏（组件库里没有 Scaffold）：
                // 整层就是一个 Box，播放条浮在底部，页面按实测高度自己留出等高的空隙。
                var miniBarHeight by remember { mutableIntStateOf(0) }
                // 没有播放时播放条不存在，页面底部不留空
                SideEffect { if (state.currentTrack == null) miniBarHeight = 0 }
                val miniBarGap = with(androidx.compose.ui.platform.LocalDensity.current) {
                    miniBarHeight.toDp()
                }
                Box(Modifier.fillMaxSize()) {
                    HorizontalPager(
                        state = pagerState,
                        // 抽屉展开时禁止翻页：抽屉上的左右滑不该把底下页面带走
                        userScrollEnabled = !state.panelOpen,
                        // 两个页面都常驻组合：背景在外层共用，切页只搬内容，不重建、不重算背景
                        beyondViewportPageCount = 1,
                        modifier = Modifier.fillMaxSize()
                    ) { page ->
                        when (page) {
                            // 播放页自己吃安全区（见 PlayerScreen），不吃底部播放条的高度，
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
                            else -> Box(Modifier.fillMaxSize()) {
                                MusicPage(
                                    state = state,
                                    onOpenSource = { scope.launch { pagerState.animateScrollToPage(0) } },
                                    onOpenSettings = { state.openSettings() },
                                    // 播放条改成玻璃后页面不再整体抬高：列表一直铺到屏幕底，
                                    // 由列表自己留出等高空隙，内容才会滚到玻璃下面被糊住。
                                    bottomInset = miniBarGap
                                )
                            }
                        }
                    }

                    // 迷你播放条浮在同一层：高度恒定，翻页过程中不出现"底栏长出来/缩回去"，
                    // 显示与否只改绘制层（透明度/位移跟翻页偏移走），拖拽全程零重组。
                    if (!isTablet && state.currentTrack != null) {
                        Column(
                            Modifier
                                .align(Alignment.BottomCenter)
                                .onSizeChanged { miniBarHeight = it.height }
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
            }

            // 抽屉/弹窗仍画在内容层之后：玻璃要压在下层画面之上才对，压在自己身上没有意义。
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
    // 整屏都压在封面光晕上（透明主题），没有"浅色子页"了：系统栏图标一律用浅色。
    // 留这个开关只为以后再加浅色页面时能一处改回。
    SideEffect {
        val window = (view.context as? android.app.Activity)?.window ?: return@SideEffect
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = false
        controller.isAppearanceLightNavigationBars = false
    }
}


/**
 * 根层浮层：播放列表、设置抽屉、登录、崩溃报告、吐司。
 * 单独成组件，这些状态变化时只重组这一块，不会带着两个页面和背景一起重组。
 */
/**
 * 聆的抽屉口径（参数只有这一处）：55% 高、封面光晕底（整块白雾 + 40dp 模糊）、
 * 平板半宽居中、整屏压暗 12%、面板吃手势。抽屉本体走组件库 FathomBottomDrawer。
 */
@Composable
private fun MusicSheet(visible: Boolean, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val isTablet = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 600
    FathomBottomDrawer(
        visible = visible,
        onDismiss = onDismiss,
        heightFraction = 0.55f,
        host = FathomGlassHost.Aura,
        blurRadius = FathomGlass.auraSheetBlurRadius,
        widthFraction = if (isTablet) 0.5f else null,
        scrimAlpha = 0.12f,
        edgeShadow = false,
        blockGestures = true,
        content = content,
    )
}

@Composable
private fun BoxScope.AppOverlays(state: AppState) {
    // 播放列表挂在根层：播放页、发现页（迷你条）点开都是同一个抽屉
    MusicSheet(
        visible = state.showQueue,
        onDismiss = { state.closeQueue() }
    ) {
        QueueSheet(state)
    }

    // 所有抽屉同一高度：面板高度只有 55% 一档，不按内容多寡分档。
    MusicSheet(
        visible = state.showSettings,
        onDismiss = { state.closeSettings() }
    ) {
        SettingsDrawer(
            state = state,
            modifier = Modifier.fillMaxSize()
        )
    }

    // 评论、榜单、日推、歌单、每日推荐、我的喜欢：全部是玻璃面板，
    // 统一在 AppOverlays 里画在内容层之后，这样玻璃压在页面画面上，而不是压在自身上。
    MusicSheet(
        visible = state.showComments,
        onDismiss = { state.closeComments() }
    ) {
        CommentsSheet(state)
    }

    MusicSheet(
        visible = state.showRanking,
        onDismiss = { state.closeRanking() }
    ) {
        RankingScreen(state = state, onClose = { state.closeRanking() })
    }

    MusicSheet(
        visible = state.showDaily,
        onDismiss = { state.closeDaily() }
    ) {
        DailyScreen(state = state, onClose = { state.closeDaily() })
    }

    MusicSheet(
        visible = state.showCharts,
        onDismiss = { state.closeCharts() }
    ) {
        ChartsScreen(state = state, onClose = { state.closeCharts() })
    }

    MusicSheet(
        visible = state.showAlbum,
        onDismiss = { state.closeAlbum() }
    ) {
        AlbumScreen(state = state, onClose = { state.closeAlbum() })
    }

    MusicSheet(
        visible = state.showLiked,
        onDismiss = { state.showLiked = false }
    ) {
        Box(Modifier.fillMaxSize()) {
            LikedSheetContent(state)
        }
    }

    if (state.showLogin) {
        LoginDialog(state)
    }

    // 音源库（含音源管理）：整页浮在最上层，从设置抽屉进入，不占底部两页的翻页
    if (state.showLibrary) {
        // 整页也是一块玻璃：系统原生 backdrop 把下面的播放页/发现页糊掉，
        // 页面自己不铺实心底，卡片再在这层玻璃上叠自己的薄玻璃。
        // 底面是封面光晕的深色画面：按宿主口径走（Aura：整块白雾 + 40dp 模糊），
        // 浓度由组件库按宿主算，页面不写死雾色。
        FathomGlassSurface(
            modifier = Modifier.fillMaxSize(),
            shape = RectangleShape,
            // 整页玻璃要压住底下的封面光晕：组件库 40dp 那档是给半屏抽屉的，整屏面积下
            // 底下的色块还是一团团亮光，字压不住（用户 2026-12-09 报「背景的光透进来，看不清」）。
            // 模糊加到 90dp，再叠一层深色压底把光晕压退，白字才站得住。
            blurRadius = 90.dp,
            host = FathomGlassHost.Aura,
            tint = FathomColors.PanelDark,
            tintAlpha = 0.3f,
            // 整页也是玻璃背板：音源库里的卡片、按钮跟着切玻璃
            panel = true,
        ) {
            SourceLibraryPage(state)
        }
    }

    state.crashReport?.let { report ->
        Dialog(onDismissRequest = { state.clearCrashReport() }) {
            FathomCard(solid = true) {
                Column(Modifier.padding(FathomSpace.lg)) {
                    Text(
                        "上次崩溃",
                        style = MaterialTheme.typography.titleSmall,
                        color = FathomColors.White
                    )
                    Spacer(Modifier.height(FathomSpace.sm))
                    Text(
                        report.lineSequence().take(12).joinToString("\n"),
                        style = MaterialTheme.typography.labelSmall,
                        color = FathomColors.Muted
                    )
                    Spacer(Modifier.height(FathomSpace.md))
                    FathomButton(
                        text = "关闭",
                        onClick = { state.clearCrashReport() },
                        size = FathomButtonSize.Small,
                        tone = FathomButtonTone.Transparent,
                        modifier = Modifier.align(Alignment.End)
                    )
                }
            }
        }
    }

    FathomNoticeHost(
        text = state.toast,
        onDismiss = { state.clearToast() },
        modifier = Modifier.align(Alignment.BottomCenter),
        extraBottom = if (state.currentTrack != null) 68.dp else 12.dp
    )
}

/**
 * 播放底栏：通栏贴底，玻璃一直铺进导航栏区域，只在上沿留一道朝正文的断光。
 * 上沿一条细进度线；整条左右滑换歌；点一下进播放页。
 */
@Composable
private fun MiniPlayer(state: AppState, onOpen: () -> Unit) {
    // 只读歌名/封面这类换歌才变的状态；进度在绘制阶段单独读，见下方进度线
    val track = state.current
    FathomGlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen),
        // 通栏直角：上沿的进度线要一路顶到屏幕两边，圆角会让线的两头悬空
        shape = androidx.compose.ui.graphics.RectangleShape,
        host = FathomGlassHost.Aura,
        // 贴屏幕的三边不描线，描了就成了给屏幕加内框
        rim = FathomRim(top = true, right = false, bottom = false, left = false),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
        ) {
            // 进度线只在绘制阶段读位置：每 500ms 的进度更新只重画这一根线，不重组整条底栏。
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .drawBehind {
                        val total = state.durationMs
                        val fraction = if (total > 0) (state.positionMs.toFloat() / total).coerceIn(0f, 1f) else 0f
                        drawRect(AppColor.Accent, size = Size(size.width * fraction, size.height))
                    }
            )
            val density = androidx.compose.ui.platform.LocalDensity.current
            val swipeThreshold = with(density) { 48.dp.toPx() }
            val swipe = remember { androidx.compose.animation.core.Animatable(0f) }
            val swipeScope = rememberCoroutineScope()
            var rowWidth by remember { mutableFloatStateOf(1f) }
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(68.dp)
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
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CoverArt(track, 44.dp, 10.dp)
                Spacer(Modifier.width(12.dp))
                Column(
                    Modifier.weight(1f)
                ) {
                    Text(
                        track.title,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Medium,
                        color = FathomColors.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        track.artist,
                        style = MaterialTheme.typography.labelSmall,
                        color = FathomColors.White.copy(alpha = 0.6f),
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
                    PlayPauseGlyph(state.playing, Modifier.size(24.dp), FathomColors.White)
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
                        colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(FathomColors.White)
                    )
                }
            }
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
            Text("收藏音乐", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = FathomColors.White)
            Spacer(Modifier.width(8.dp))
            Text("${liked.size} 首", style = MaterialTheme.typography.bodySmall, color = FathomColors.White.copy(alpha = 0.62f))
            Spacer(Modifier.weight(1f))
            Text(
                if (state.importing) "导入中…" else "导入歌单",
                style = MaterialTheme.typography.bodySmall,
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
        if (state.likedLoading) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(240.dp),
                contentAlignment = Alignment.Center
            ) {
                BarsLoading()
            }
        } else if (liked.isEmpty()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(160.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("还没有收藏歌曲", style = MaterialTheme.typography.bodyMedium, color = FathomColors.White.copy(alpha = 0.4f))
            }
        } else {
            // 跟播放列表同一口径：内容滚出上/下边缘那一侧渐隐，不硬切在面板边上
            val listState = rememberLazyListState()
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxWidth().fathomScrollEdgeFade(listState)
            ) {
                items(liked, key = { it.id }, contentType = { "track" }) { track ->
                    Row(
                        Modifier
                            // 取消收藏 / 补歌进来时整行平滑让位
                            .animateItem()
                            .fillMaxWidth()
                            .clickable {
                                state.playFromList(liked, track, "收藏音乐")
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
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Medium,
                                color = FathomColors.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "${track.artist} · ${track.album}",
                                style = MaterialTheme.typography.labelSmall,
                                color = FathomColors.White.copy(alpha = 0.62f),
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
        Icon(Icons.Filled.KeyboardArrowDown, "收起", Modifier.size(26.dp), tint = FathomColors.White)
    }
}

/** 导入歌单：粘链接或直接填 ID，导入后整张收藏并开始下载。 */
@Composable
private fun ImportDialog(importing: Boolean, onDismiss: () -> Unit, onImport: (String) -> Unit) {
    val linkState = rememberTextFieldState("")
    val link = linkState.text.toString()
    Dialog(onDismissRequest = onDismiss) {
        FathomCard(solid = true) {
            Column(Modifier.fillMaxWidth().padding(FathomSpace.lg)) {
                Text(
                    "导入歌单",
                    style = MaterialTheme.typography.titleMedium,
                    color = FathomColors.White
                )
                Spacer(Modifier.height(FathomSpace.sm))
                FathomInput(
                    state = linkState,
                    placeholder = "粘贴网易云歌单链接或 ID",
                    maxLines = 1,
                    fade = false,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(FathomSpace.md))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(FathomSpace.sm)
                ) {
                    Spacer(Modifier.weight(1f))
                    FathomButton(
                        text = "取消",
                        onClick = onDismiss,
                        size = FathomButtonSize.Small,
                        tone = FathomButtonTone.Transparent
                    )
                    FathomButton(
                        text = if (importing) "导入中…" else "导入",
                        onClick = { onImport(link.trim()) },
                        size = FathomButtonSize.Small,
                        tone = FathomButtonTone.Primary,
                        enabled = link.isNotBlank() && !importing
                    )
                }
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
    Box(modifier) {
        Column(
            Modifier
                .fillMaxSize()
        ) {
            // 只有标题固定，其余跟着列表一起滚
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("设置", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = FathomColors.White)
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
                        // 主题走组件库的分段选择：跟随 / 深色 / 浅色，三档等宽
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Text(
                                "主题",
                                style = MaterialTheme.typography.bodyMedium,
                                color = FathomColors.White
                            )
                            Spacer(Modifier.height(8.dp))
                            FathomSegmented(
                                items = AppThemeChoice.entries,
                                selected = state.themeChoice,
                                onSelect = { state.chooseTheme(it) },
                                label = { it.label },
                            )
                        }
                        SettingsDivider()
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
                        DrawerLibraryRow(state)
                    }
                }
                item { SettingsSectionLabel("缓存") }
                item {
                    // 缓存是一个设置组：开关和统计是同一件事的两行，走卡内分隔线，
                    // 不再拆成两张卡挨着放（那样两张卡会贴在一起，像渲染错了）
                    SettingsCard {
                        FathomSwitchRow(
                            title = "自动缓存下一曲",
                            checked = state.autoCacheNext,
                            onCheckedChange = { state.chooseAutoCacheNext(it) },
                            subtitle = "提前下好下一首，切歌不用等解析",
                        )
                        SettingsDivider()
                        DrawerCache(state)
                    }
                }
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
    content: @Composable () -> Unit
) {
    FathomCard(modifier = Modifier.fillMaxWidth(), onClick = onClick) { content() }
}

@Composable
private fun SettingsDivider() {
    // 卡内发丝线统一走组件库：1dp、固定 Border 色，页面不再自己定粗细
    FathomDivider(Modifier.padding(start = 14.dp))
}

/** 分区标题：比正文小一号、低一档亮度，靠留白分组而不是靠大面积卡片。 */
@Composable
private fun SettingsSectionLabel(text: String) {
    SectionLabel(text, Modifier.padding(start = 4.dp, top = FathomSpace.sectionGap, bottom = FathomSpace.sm))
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
                style = MaterialTheme.typography.bodyMedium,
                color = FathomColors.White.copy(alpha = 0.88f),
                modifier = Modifier.weight(1f)
            )
            Text(
                "${(value * 100).roundToInt()}%",
                style = MaterialTheme.typography.bodySmall,
                color = FathomColors.White.copy(alpha = 0.55f)
            )
        }
        FathomSlider(
            value = value,
            onValueChange = { onChange(quantizeScale(it, range)) },
            valueRange = range,
            modifier = Modifier.height(34.dp)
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
    // 三选一交给组件库的分段选择：等宽、选中态、点按语义都不在页面里重复一遍
    FathomSegmented(
        items = AppState.TuningPreset.entries,
        selected = state.tuningPreset,
        onSelect = { state.chooseTuning(it) },
        label = { it.label }
    )
}


@Composable
private fun DrawerLibraryRow(state: AppState) {
    // 身份 + 一行补充 + 右端计数：行样式交给组件库，页面不自己排
    FathomRow(
        title = "音源库",
        subtitle = "在线清单 · 已导入音源排序",
        status = "${state.sources.size} 已导入",
        onClick = { state.openSettingsAndLibrary() }
    )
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
            Text("打开软件自动播放", style = MaterialTheme.typography.bodyMedium, color = FathomColors.White)
            Text(
                "关掉后进软件只恢复上次曲目，不自己出声",
                style = MaterialTheme.typography.labelSmall,
                color = FathomColors.White.copy(alpha = 0.4f),
                modifier = Modifier.padding(top = 1.dp)
            )
        }
        FathomToggleSwitch(
            checked = state.autoPlayOnOpen,
            onCheckedChange = { state.changeAutoPlayOnOpen(it) }
        )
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
            Text("已缓存", style = MaterialTheme.typography.labelSmall, color = FathomColors.White.copy(alpha = 0.42f))
            Text(
                "${state.fixedCacheSongs} 首 · ${formatBytes(state.fixedCacheBytes)}",
                style = MaterialTheme.typography.bodySmall,
                color = FathomColors.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
        // 中：可清理
        Column(Modifier.weight(1f)) {
            Text("可清理", style = MaterialTheme.typography.labelSmall, color = FathomColors.White.copy(alpha = 0.42f))
            Text(
                if (empty) "无" else "${state.clearableCacheSongs} 首 · ${formatBytes(state.clearableCacheBytes)}",
                style = MaterialTheme.typography.bodySmall,
                color = if (empty) FathomColors.White.copy(alpha = 0.45f) else FathomColors.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
        FathomButton(
            text = "清理",
            onClick = { state.clearCache() },
            size = FathomButtonSize.Small,
            tone = FathomButtonTone.Secondary,
            enabled = !empty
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
            Text("版本", style = MaterialTheme.typography.bodyMedium, color = FathomColors.White.copy(alpha = 0.88f))
            Spacer(Modifier.weight(1f))
            Text(
                versionName,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = FathomColors.White.copy(alpha = 0.55f)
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
            .background(FathomColors.White.copy(alpha = 0.055f))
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
                    .background(FathomColors.White.copy(alpha = 0.08f)),
                contentAlignment = Alignment.Center
            ) {
                Text("云", style = MaterialTheme.typography.labelLarge, color = FathomColors.White.copy(alpha = 0.6f))
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                if (state.loggedIn) state.loginNickname else "未登录",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = FathomColors.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                status,
                style = MaterialTheme.typography.labelSmall,
                color = FathomColors.White.copy(alpha = 0.45f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 1.dp)
            )
        }
        if (state.loggedIn) {
            Text(
                if (state.syncingLikes) "同步中" else "同步",
                style = MaterialTheme.typography.bodySmall,
                color = if (state.syncingLikes) FathomColors.White.copy(alpha = 0.4f) else AppColor.Accent,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .pressClick(enabled = !state.syncingLikes) { state.syncLikedFromAccount() }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
            Text(
                "退出",
                style = MaterialTheme.typography.bodySmall,
                color = FathomColors.White.copy(alpha = 0.5f),
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .pressClick { state.logout() }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        } else {
            Text(
                "登录",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = FathomColors.White,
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
    val phoneState = rememberTextFieldState("")
    val codeState = rememberTextFieldState("")
    val phone = phoneState.text.toString().filter { it.isDigit() }.take(11)
    val code = codeState.text.toString().filter { it.isDigit() }.take(6)
    // 输入框只收数字：非数字敲进来当帧清掉，光标留在末尾
    LaunchedEffect(phoneState) {
        snapshotFlow { phoneState.text.toString() }.collect { raw ->
            val clean = raw.filter { it.isDigit() }.take(11)
            if (clean != raw) phoneState.setTextAndPlaceCursorAtEnd(clean)
        }
    }
    LaunchedEffect(codeState) {
        snapshotFlow { codeState.text.toString() }.collect { raw ->
            val clean = raw.filter { it.isDigit() }.take(6)
            if (clean != raw) codeState.setTextAndPlaceCursorAtEnd(clean)
        }
    }
    LaunchedEffect(Unit) { state.stopQrLogin() }
    Dialog(onDismissRequest = { state.closeLogin() }) {
        FathomCard(solid = true) {
            Column(Modifier.fillMaxWidth().padding(FathomSpace.lg)) {
                Text(
                    "登录网易云音乐",
                    style = MaterialTheme.typography.titleMedium,
                    color = FathomColors.White
                )
                Spacer(Modifier.height(FathomSpace.md))
                // 两个页签交给组件库的分段选择，不再手写两行 ``Text + pressClick``
                FathomSegmented(
                    items = listOf("网页登录", "手机号登录"),
                    selected = if (tab == 0) "网页登录" else "手机号登录",
                    onSelect = { tab = if (it == "网页登录") 0 else 1 }
                )
                Spacer(Modifier.height(FathomSpace.md))
                if (tab == 0) {
                    WebLoginView(state)
                } else {
                    FathomInput(
                        state = phoneState,
                        placeholder = "手机号",
                        maxLines = 1,
                        fade = false,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(FathomSpace.sm))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FathomInput(
                            state = codeState,
                            placeholder = "验证码",
                            maxLines = 1,
                            fade = false,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(FathomSpace.xs))
                        FathomButton(
                            text = if (state.loginSending) "发送中…" else "获取验证码",
                            onClick = { state.sendLoginCode(phone) },
                            size = FathomButtonSize.Small,
                            tone = FathomButtonTone.Secondary,
                            enabled = !state.loginSending
                        )
                    }
                    state.loginError?.let {
                        Spacer(Modifier.height(FathomSpace.sm))
                        Text(
                            it,
                            style = MaterialTheme.typography.labelSmall,
                            color = FathomColors.Red
                        )
                    }
                    Spacer(Modifier.height(FathomSpace.md))
                    FathomButton(
                        text = if (state.loginBusy) "登录中…" else "登录",
                        onClick = { state.doLogin(phone, code) },
                        size = FathomButtonSize.Medium,
                        tone = FathomButtonTone.Primary,
                        enabled = !state.loginBusy,
                        modifier = Modifier.align(Alignment.End)
                    )
                }
                Spacer(Modifier.height(FathomSpace.sm))
                FathomButton(
                    text = "取消",
                    onClick = { state.closeLogin() },
                    size = FathomButtonSize.Small,
                    tone = FathomButtonTone.Transparent,
                    modifier = Modifier.align(Alignment.End)
                )
            }
        }
    }
}

/** 网易云网页登录：官方页面在 App 内跑，登好之后从 CookieManager 取登录态。 */
@Composable
private fun WebLoginView(state: AppState) {
    LaunchedEffect(Unit) {
        // 进登录页之前先把 WebView 里残留的网易云 cookie 清掉，
        // 否则上一个账号的 MUSIC_U 还在，一进来就被当成"已登录"抓走
        state.clearWebLoginCookies()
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
                // 页面加载前再清一次：残留 cookie 会让官方登录页直接跳过登录
                state.clearWebLoginCookies()
                loadUrl("https://music.163.com/login")
            }
        }
    )
}
