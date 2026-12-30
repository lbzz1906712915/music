package com.lbzz.music.ui.player

import com.lbzz.guard.components.coverPalette
import com.lbzz.guard.components.PaletteBackground
import androidx.compose.runtime.produceState
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import kotlinx.coroutines.delay
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import com.lbzz.music.R
import com.lbzz.music.data.AppState
import com.lbzz.music.data.PlayMode
import com.lbzz.music.data.LyricLine
import com.lbzz.music.data.asClock
import com.lbzz.music.ui.CollapseButton
import com.lbzz.music.data.CommentItem
import com.lbzz.guard.components.CoverBlurBackground
import com.lbzz.guard.components.CoverImage
import com.lbzz.music.ui.common.SlowCommentFader
import com.lbzz.guard.components.AvatarImage
import com.lbzz.guard.components.BarsLoading
import com.lbzz.music.ui.common.CommentGlyph
import com.lbzz.music.ui.common.NextGlyph
import com.lbzz.music.ui.common.PlayGlyph
import com.lbzz.music.ui.common.TrackMenuButton
import com.lbzz.music.ui.common.PlayPauseGlyph
import com.lbzz.music.ui.common.PrevGlyph
import com.lbzz.music.ui.common.renderCommentEmoji
import com.lbzz.music.ui.common.pressClick
import com.lbzz.guard.components.fathomScrollEdgeFade
import com.lbzz.music.ui.theme.AppColor
import com.lbzz.guard.components.FathomChip
import com.lbzz.guard.components.FathomChipPadding
import com.lbzz.guard.components.FathomColors
import com.lbzz.guard.components.FathomRow
import com.lbzz.guard.components.FathomSeekBar
import com.lbzz.guard.components.FathomSpace
import com.lbzz.guard.components.EmptyHint
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.PaddingValues

/**
 * 播放页：现在是首页主页面，不再做下拉关闭，上方只留设置入口。
 */
@Composable
fun PlayerScreen(
    state: AppState,
    onOpenSettings: () -> Unit,
    onOpenArtist: (String) -> Unit,
    isActive: Boolean = true,
) {
    val isTablet = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 600
    val track = state.current
    val lyrics = if (state.lyrics.isNotEmpty()) state.lyrics else track.lyrics
    // 只在跨行时才让整页重组，进度本身交给 SeekBar / 时间文本各自读取。
    val currentLine by remember(lyrics) {
        derivedStateOf { lyrics.indexOfLast { it.timeMs <= state.positionMs }.coerceAtLeast(0) }
    }
    val listState = rememberLazyListState()
    var showCover by remember { mutableStateOf(true) }
    var markerLine by remember { mutableIntStateOf(-1) }
    var browsing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var hintJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    LaunchedEffect(track.id, isActive) {
        if (isActive) state.ensureCoverComments()
    }
    // 页面不可见（切到发现页或 App 退后台）时，评论轮播停止计时
    val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    var foreground by remember { mutableStateOf(true) }
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> foreground = true
                androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> foreground = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Box(
        Modifier
            .fillMaxSize()
    ) {
        // 背景由外层统一画一次（两个页面共用），这里只放内容，切换页面不再重画背景

        if (isTablet) {
            TabletPlayerBody(
                state = state,
                lyrics = lyrics,
                currentLine = currentLine,
                listState = listState,
                running = isActive && foreground,
                active = isActive,
                onOpenArtist = onOpenArtist,
            )
        } else {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                // 播放页自己吃底部安全区：控制条的位置不受底部迷你条是否显示影响
                .navigationBarsPadding()
        ) {
            // 歌词区：吃掉中间剩余高度，当前行靠视口一半的留白精确居中，不再顶着“歌词”标签往下掉。
            BoxWithConstraints(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                val areaWidth = maxWidth
                val hasTranslation = lyrics.any { it.translation.isNotBlank() }
                Box(Modifier.fillMaxSize()) {
                    Crossfade(targetState = showCover, animationSpec = tween(220), label = "playerMode") { coverMode ->
                        if (coverMode) {
                            CoverCommentPage(
                                state = state,
                                onBack = { showCover = false },
                                coverSize = (areaWidth * 0.26f).coerceIn(80.dp, 140.dp),
                                running = isActive && foreground,
                            )
                        } else {
                            LyricsPane(
                                state = state,
                                lyrics = lyrics,
                                currentLine = currentLine,
                                listState = listState,
                                onTap = { showCover = true },
                                active = isActive,
                                // 手机和平板同一套：上下边缘渐隐，滚到没有内容的那一侧就不糊
                                fadeEdges = true,
                            )
                        }
                    }
                    PlayerVisibility(
                        visible = !showCover && hasTranslation,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 22.dp, bottom = 6.dp),
                        enter = EnterFade,
                        exit = ExitFade,
                        label = "translationToggle"
                    ) {
                        TranslationToggle(state = state)
                    }
                }
            }

            PlayerControls(
                state = state,
                onOpenArtist = onOpenArtist,
                // 手机底部控制条离手势条太近，再往上抬一点
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 24.dp)
            )
        }
        }

        // 评论抽屉不在本页里画：它是玻璃面板，统一由 AppOverlays 画在页面画面之上。
    }
}

/**
 * 平板模式：左边封面 + 热评 + 全部控制器，右边只放歌词，左右两栏铺满全屏。
 */
@Composable
private fun TabletPlayerBody(
    state: AppState,
    lyrics: List<LyricLine>,
    currentLine: Int,
    listState: LazyListState,
    running: Boolean,
    active: Boolean,
    onOpenArtist: (String) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
    val lift = maxHeight * 0.09f
    Row(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp)
    ) {
        Column(
            Modifier
                .weight(0.46f)
                .fillMaxHeight()
        ) {
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(top = 6.dp)
            ) {
                TabletCoverComments(state = state, running = running)
            }
            PlayerControls(
                state = state,
                onOpenArtist = onOpenArtist,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp + lift)
            )
        }
        Box(
            Modifier
                .weight(0.54f)
                .fillMaxHeight()
                .padding(start = 10.dp)
        ) {
            // 歌词占中间大部分高度，上下渐隐，不把整屏铺满
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                LyricsPane(
                    state = state,
                    lyrics = lyrics,
                    currentLine = currentLine,
                    listState = listState,
                    onTap = null,
                    active = active,
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(0.78f),
                    fadeEdges = true,
                )
            }
            PlayerVisibility(
                visible = lyrics.any { it.translation.isNotBlank() },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 4.dp, bottom = 10.dp),
                enter = EnterFade,
                exit = ExitFade,
                label = "translationToggle"
            ) {
                TranslationToggle(state = state)
            }
        }
    }
    }
}

/** 平板左栏：大封面 + 热门评论轮播（和手机点开封面看到的是同一份内容）。 */
@Composable
private fun TabletCoverComments(state: AppState, running: Boolean) {
    val track = state.current
    val comments = state.coverComments
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // 封面放左上角，评论紧贴图片下面，主角留给文字
        val cover = (maxWidth * 0.23f).coerceIn(84.dp, 124.dp)
        Column(
            Modifier
                .fillMaxSize()
                .padding(top = maxHeight * 0.1f, start = 6.dp, end = 6.dp)
        ) {
            CoverImage(
                url = track.coverUrl,
                size = cover,
                radius = 8.dp,
                startColor = track.coverStart,
                endColor = track.coverEnd,
            )
            Spacer(Modifier.height(14.dp))
            // 占位和评论各占一块、位置重叠：换内容时占位先淡出，评论晚 120ms 再淡入
            Box(Modifier.fillMaxWidth()) {
                PlayerVisibility(
                    visible = comments.isEmpty(),
                    exit = ExitFade,
                    label = "noComment"
                ) {
                    Text(
                        "还没有评论",
                        fontSize = 12.sp,
                        color = FathomColors.White.copy(alpha = 0.45f)
                    )
                }
                PlayerVisibility(
                    visible = comments.isNotEmpty(),
                    enter = EnterAfterExit,
                    exit = ExitFade,
                    label = "tabletComments"
                ) {
                    SlowCommentFader(
                        items = comments,
                        running = running,
                        lengthOf = { it.content.length }
                    ) { item ->
                        Column(Modifier.fillMaxWidth()) {
                            Text(
                                buildAnnotatedString {
                                    withStyle(SpanStyle(fontSize = 30.sp)) { append("“") }
                                    append(renderCommentEmoji(item.content))
                                    withStyle(SpanStyle(fontSize = 30.sp)) { append("”") }
                                },
                                fontSize = 18.sp,
                                lineHeight = 31.sp,
                                color = FathomColors.White.copy(alpha = 0.94f),
                                maxLines = 7,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(
                                "来自${item.nickname}的评论",
                                fontSize = 11.sp,
                                color = FathomColors.White.copy(alpha = 0.55f)
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 音频控制器：歌名歌手、收藏/评论数、进度条、播放控制，手机和平板共用。 */
@Composable
private fun PlayerControls(
    state: AppState,
    onOpenArtist: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val track = state.current
    Column(modifier) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
        ) {
            Spacer(Modifier.height(10.dp))
            // 歌名压在进度条上方，收藏在歌名右边、评论再往右（对齐网易云播放页）。
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    // 切歌时歌名和歌手交叉淡入：Track 是 data class，旧值会在淡出期间保留
                    Crossfade(
                        targetState = track,
                        animationSpec = tween(220),
                        label = "trackInfo",
                    ) { shown ->
                        Column {
                            Text(
                                shown.title,
                                fontSize = 18.sp,
                                lineHeight = 24.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = FathomColors.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(4.dp))
                            // 多歌手按分隔符拆开，点谁搜谁
                            Row(Modifier.fillMaxWidth()) {
                                shown.artist
                                    .split(';', '/', '、', '，')
                                    .map { it.trim() }
                                    .filter { it.isNotEmpty() }
                                    .forEachIndexed { index, name ->
                                        if (index > 0) {
                                            Text(
                                                " / ",
                                                fontSize = 12.sp,
                                                color = FathomColors.White.copy(alpha = 0.45f)
                                            )
                                        }
                                        Text(
                                            name,
                                            fontSize = 12.sp,
                                            lineHeight = 17.sp,
                                            color = FathomColors.White.copy(alpha = 0.7f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.clickable { onOpenArtist(name) }
                                        )
                                    }
                            }
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    // 两颗图标同一套框：56dp 高的点击区里放 32dp 图标（爱心和气泡的视觉大小才一样），
                    // 上面留出的 12dp 正好装得下收藏数，不会被框裁掉；
                    // 数字按 dp 定字号（不吃系统字体缩放，手机平板落点一致），
                    // 位置按图标几何算出来，不靠试出来的魔法数。
                    val actionEdge = 56.dp
                    val iconEdge = 32.dp
                    val iconInset = (actionEdge - iconEdge) / 2
                    val density = androidx.compose.ui.platform.LocalDensity.current
                    // 收藏：颜色渐变 + 点上时的弹跳，切换曲目时重置不弹
                    val liked = track.id in state.likedIds
                    val heartScale = remember { Animatable(1f) }
                    var wasLiked by remember(track.id) { mutableStateOf(liked) }
                    LaunchedEffect(liked) {
                        if (wasLiked != liked) {
                            wasLiked = liked
                            heartScale.snapTo(0.7f)
                            heartScale.animateTo(
                                1f,
                                spring(dampingRatio = 0.34f, stiffness = Spring.StiffnessLow)
                            )
                        }
                    }
                    val heartTint by animateColorAsState(
                        if (liked) AppColor.Accent else FathomColors.White.copy(alpha = 0.85f),
                        tween(200),
                        label = "heartTint"
                    )
                    Box(
                        Modifier
                            .size(actionEdge)
                            .clip(RoundedCornerShape(10.dp))
                            .pressClick { state.toggleLike() }
                    ) {
                        Icon(
                            if (liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                            "喜欢",
                            Modifier
                                .size(iconEdge)
                                .align(Alignment.Center)
                                .graphicsLayer {
                                    scaleX = heartScale.value
                                    scaleY = heartScale.value
                                },
                            tint = heartTint
                        )
                        // 收藏：数字立在图标正上方，底边离图标顶 1.5dp；数是后到的，淡入不硬跳
                        PlayerVisibility(
                            visible = state.songLikeCount > 0,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .offset(y = iconInset - 1.5.dp - actionEdge),
                            enter = EnterPop,
                            exit = ExitFade,
                            label = "likeCount"
                        ) {
                            Text(
                                formatCount(state.songLikeCount),
                                fontSize = with(density) { 9.dp.toSp() },
                                color = FathomColors.White.copy(alpha = 0.7f),
                                maxLines = 1
                            )
                        }
                    }
                    // 评论：纯实心气泡，评论数做成小胶囊角标、圆心压在气泡右上角偏下偏左一点
                    // （位置按图标几何算，20.6/24 与 5.0/24 是气泡在 24 单元视口里的右缘和顶，
                    // 纵向往下挪 2.5 个单元、横向往左挪 2.1 个单元）。字号与收藏数一致，内边距收紧到 2.5/1；
                    // 字色取 AccentInk，三档主题下都跟白底反着来。
                    Box(
                        Modifier
                            .size(actionEdge)
                            .clip(RoundedCornerShape(10.dp))
                            .pressClick { state.openComments() }
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_comment),
                            contentDescription = "评论",
                            modifier = Modifier.size(iconEdge).align(Alignment.Center),
                            tint = FathomColors.White.copy(alpha = 0.85f)
                        )
                        PlayerVisibility(
                            visible = state.commentBadge > 0,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .offset(
                                    x = iconInset + iconEdge * 18.5f / 24f,
                                    y = iconInset + iconEdge * 7.5f / 24f
                                )
                                .graphicsLayer {
                                    translationX = -size.width / 2f
                                    translationY = -size.height / 2f
                                },
                            enter = EnterPop,
                            exit = ExitFade,
                            label = "commentBadge"
                        ) {
                            Box(
                                Modifier
                                    .shadow(1.dp, RoundedCornerShape(6.dp))
                                    .background(FathomColors.White, RoundedCornerShape(6.dp))
                                    .padding(horizontal = 2.5.dp, vertical = 1.dp)
                            ) {
                                Text(
                                    formatCount(state.commentBadge),
                                    fontSize = with(density) { 9.dp.toSp() },
                                    lineHeight = with(density) { 9.dp.toSp() },
                                    fontWeight = FontWeight.Bold,
                                    color = FathomColors.AccentInk,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            FathomSeekBar(
                progress = { state.positionMs.toFloat() / state.durationMs.coerceAtLeast(1L) },
                onSeek = { state.seekTo((it * state.durationMs.coerceAtLeast(1L)).toLong()) },
                color = FathomColors.White.copy(alpha = 0.92f),
                trackColor = FathomColors.White.copy(alpha = 0.22f),
            )
            TimeRow(state, showLoading = state.resolving)
        }

        Row(
            Modifier
                .fillMaxWidth()
                .height(72.dp)
                .padding(horizontal = 26.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                Modifier
                    .size(48.dp)
                    .pressClick { state.cyclePlayMode() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(
                        when (state.playMode) {
                            PlayMode.LIST -> R.drawable.ic_flat_repeat
                            PlayMode.SHUFFLE -> R.drawable.ic_flat_shuffle
                            PlayMode.SINGLE -> R.drawable.ic_flat_repeat_one
                        }
                    ),
                    contentDescription = state.playMode.label,
                    modifier = Modifier.size(23.dp),
                    tint = FathomColors.White.copy(alpha = 0.85f)
                )
            }
            Box(
                Modifier
                    .size(48.dp)
                    .pressClick { state.playPrev() },
                contentAlignment = Alignment.Center
            ) {
                PrevGlyph(Modifier.size(32.dp), FathomColors.White)
            }
            Box(
                Modifier
                    .size(84.dp)
                    .pressClick { state.togglePlay() },
                contentAlignment = Alignment.Center
            ) {
                PlayPauseGlyph(state.playing, Modifier.size(54.dp), FathomColors.White)
            }
            Box(
                Modifier
                    .size(48.dp)
                    .pressClick { state.playNext() },
                contentAlignment = Alignment.Center
            ) {
                NextGlyph(Modifier.size(32.dp), FathomColors.White)
            }
            Box(
                Modifier
                    .size(48.dp)
                    .pressClick { state.openQueue() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_flat_queue),
                    contentDescription = "播放列表",
                    modifier = Modifier.size(23.dp),
                    tint = FathomColors.White.copy(alpha = 0.85f)
                )
            }
        }
    }
}

/** 「译」开关：歌词有翻译时才显示。 */
@Composable
private fun TranslationToggle(state: AppState, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(24.dp)
            .pressClick(pressedScale = 0.86f) { state.toggleLyricTranslation() }
            .clip(CircleShape)
            .background(FathomColors.White.copy(alpha = if (state.lyricTranslation) 0.1f else 0.05f)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            "译",
            fontSize = 10.sp,
            fontWeight = FontWeight.Normal,
            color = if (state.lyricTranslation) FathomColors.White.copy(alpha = 0.5f) else FathomColors.White.copy(alpha = 0.28f)
        )
    }
}

/** 歌词滚轮本身：自动跟随当前行，拖动后 3 秒回到跟随。 */
@Composable
private fun LyricsPane(
    state: AppState,
    lyrics: List<LyricLine>,
    currentLine: Int,
    listState: LazyListState,
    onTap: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    fadeEdges: Boolean = false,
    active: Boolean = true,
) {
    var browsing by remember { mutableStateOf(false) }
    var markerLine by remember { mutableIntStateOf(-1) }
    val scope = rememberCoroutineScope()
    var hintJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    // 歌词字号在全局字号之上再乘一层倍率，设置里单独调
    val baseDensity = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(
            density = baseDensity.density,
            fontScale = baseDensity.fontScale * state.lyricFontScale
        )
    ) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val areaHeight = maxHeight
        // 一行含上下留白约 38dp；算出半屏能放几行，当前行从顶部往下走到中线后就停住。
        val centerLines = ((areaHeight / 2) / (38.dp * state.lyricFontScale)).toInt().coerceAtLeast(0)
        // 自动跟随：不在浏览状态时，当前行始终停在中线上方一行
        LaunchedEffect(currentLine, lyrics.size, browsing, active) {
            // 页面不在前台时不驱动歌词滚动动画，避免另一页滑动时抢帧
            if (active && lyrics.isNotEmpty() && !browsing) {
                listState.animateScrollToItem((currentLine - centerLines + 1).coerceAtLeast(0))
            }
        }
        // 浏览态：任何一次新拖动都取消旧计时，重新从松手 0.5s 开始算
        LaunchedEffect(listState) {
            launch {
                listState.interactionSource.interactions.collect { interaction ->
                    if (interaction is DragInteraction.Start) {
                        hintJob?.cancel()
                        browsing = true
                        markerLine = -1
                    }
                }
            }
            snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
                if (scrolling) {
                    hintJob?.cancel()
                    markerLine = -1
                } else if (browsing) {
                    hintJob?.cancel()
                    hintJob = scope.launch {
                        delay(500)
                        if (listState.isScrollInProgress) return@launch
                        val line = lineAtAnchor(listState)
                        if (line >= 0 && line != currentLine) markerLine = line
                        delay(3_000)
                        if (listState.isScrollInProgress) return@launch
                        // 到点一定收回标记并恢复跟随，不会再被新拖动卡住
                        markerLine = -1
                        browsing = false
                    }
                }
            }
        }
        var cutIndex by remember { mutableIntStateOf(-1) }
        LaunchedEffect(listState) {
            snapshotFlow {
                val info = listState.layoutInfo
                info.visibleItemsInfo
                    .firstOrNull { it.offset + it.size > info.viewportEndOffset + 2 }
                    ?.index ?: -1
            }.collect { cutIndex = it }
        }
        val clickModifier = if (onTap != null) {
            Modifier.clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onTap() }
        } else {
            Modifier
        }
        // 上下边缘渐隐走组件库的通用实现：滚到顶/底那一侧没有内容了就不再糊
        val fadeModifier = Modifier.fathomScrollEdgeFade(
            state = listState,
            enabled = fadeEdges,
            topFraction = 0.16f,
            bottomFraction = 0.16f,
        )
        // 歌词是后到的：整列淡入，不硬跳；「纯音乐」占位反过来先淡出，两段字不叠在一起
        val lyricsFade by animateFloatAsState(
            targetValue = if (lyrics.isEmpty()) 0f else 1f,
            animationSpec = tween(220, delayMillis = 120, easing = LinearOutSlowInEasing),
            label = "lyricsFade",
        )
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                // 歌词左右内边距取页面统一档：当前句会放大 4%（约等于两侧各多出 8dp），
                // 边距小于这个值就会被放大后的字顶到屏幕边缘
                .padding(horizontal = FathomSpace.pageEdge)
                .then(clickModifier)
                .then(fadeModifier),
            userScrollEnabled = true
        ) {
            if (lyrics.isEmpty()) {
                item {
                    PlayerVisibility(
                        visible = lyrics.isEmpty(),
                        enter = EnterFade,
                        exit = ExitFade,
                        label = "noLyrics"
                    ) {
                        Text(
                            "纯音乐，请欣赏",
                            fontSize = 18.sp,
                            color = FathomColors.White.copy(alpha = 0.9f),
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                // key 用「时间戳 + 文本」：按 index 当 key 时，向前补歌词会让整列错位复用，
                // 表现为文字突然换成上一句；contentType 固定后 LazyColumn 复用更稳定。
                itemsIndexed(
                    items = lyrics,
                    key = { _, line -> "${line.timeMs}:${line.text.hashCode()}" },
                    contentType = { _, _ -> "lyric" },
                ) { index, line ->
                    val active = index == currentLine
                    // 当前句高亮：颜色和缩放都走 220ms 过渡，不再是瞬间跳一下
                    val emphasis by animateFloatAsState(
                        targetValue = if (active) 1f else 0f,
                        animationSpec = tween(220),
                        label = "lyricEmphasis",
                    )
                    val showTrans = state.lyricTranslation && line.translation.isNotBlank()
                    Box(Modifier.fillMaxWidth()) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    // 放大系数必须留在左右内边距里：1.06 那一档会让长句溢出到屏幕边
                                    val scale = 1f + 0.04f * emphasis
                                    scaleX = scale
                                    scaleY = scale
                                    alpha = if (index == cutIndex) 0f else lyricsFade
                                }
                                .padding(vertical = 7.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                line.text,
                                // 字号/字重对所有行完全一致：高亮只改颜色和缩放，
                                // 不参与测量，当前句再长也不会换行重排、把下面的歌词顶下去。
                                fontSize = 16.sp,
                                lineHeight = 24.sp,
                                fontWeight = FontWeight.Normal,
                                color = FathomColors.White.copy(alpha = 0.42f + 0.58f * emphasis),
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (showTrans) {
                                Text(
                                    line.translation,
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp,
                                    color = FathomColors.White.copy(alpha = 0.3f + 0.48f * emphasis),
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 2.dp)
                                )
                            }
                        }
                        if (index == markerLine) {
                            Box(
                                Modifier
                                    .align(Alignment.CenterEnd)
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .pressClick {
                                        state.seekTo(line.timeMs)
                                        markerLine = -1
                                        browsing = false
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                PlayGlyph(Modifier.size(16.dp), FathomColors.White)
                            }
                        }
                    }
                }
            }
        }
    }
    }
}

/**
 * 播放列表：展示当前排好的播放顺序（随机模式就是打乱后的顺序），点哪首播哪首。
 *
 * 面板本身已经是玻璃（组件库 FathomBottomDrawer），这里不再铺底、不再画卡片：
 * 标题行只留标题 + 一枚统计胶囊，列表行走组件库的 FathomRow（序号并入副标题），
 * 空列表用 EmptyHint。行内只放一颗三点菜单（收藏 / 插入播放 / 分享），整行点击照旧播放。
 */
@Composable
fun QueueSheet(state: AppState) {
    val order = state.playOrder
    val currentId = state.current.id
    Column(
        Modifier
            .fillMaxSize()
            .padding(bottom = FathomSpace.xl)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(FathomSpace.huge + FathomSpace.xl)
                .padding(horizontal = FathomSpace.pageEdge),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                state.queueTitle.ifBlank { "播放列表" },
                style = MaterialTheme.typography.titleMedium,
                color = FathomColors.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(FathomSpace.md))
            // 一个胶囊说清"多少首 + 什么模式"，不再并排两段小字
            FathomChip(
                text = if (order.isEmpty()) state.playMode.label
                else "${order.size} 首 · ${state.playMode.label}",
                padding = FathomChipPadding.Normal
            )
        }
        if (order.isEmpty()) {
            Box(
                Modifier.fillMaxWidth().weight(1f),
                contentAlignment = Alignment.Center
            ) {
                EmptyHint("播放列表是空的，去首页点一首歌")
            }
            return@Column
        }
        // 打开时先把"当前这首"上面一首放在顶部，当前歌落在第二行，不会贴着头看不见
        val listState = rememberLazyListState(
            initialFirstVisibleItemIndex = (order.indexOfFirst { it.id == currentId } - 1)
                .coerceAtLeast(0)
        )
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fathomScrollEdgeFade(listState),
            contentPadding = PaddingValues(
                start = FathomSpace.md,
                end = FathomSpace.md,
                bottom = FathomSpace.md
            )
        ) {
            itemsIndexed(
                items = order,
                key = { _, t -> t.id },
                contentType = { _, _ -> "queue" },
            ) { index, item ->
                val active = item.id == currentId
                FathomRow(
                    title = item.title,
                    // 序号并进副标题：行组件不带前置位，单独再拼一格会把行高与左边距撑歪
                    subtitle = "${index + 1} · ${item.artist}",
                    status = if (active) "播放中" else null,
                    // 用 App 自己的强调色：组件库的 FathomColors.Accent 是守护那套浅蓝，这里是红色
                    statusColor = AppColor.Accent,
                    onClick = {
                        state.play(item)
                        state.closeQueue()
                    },
                    // 单曲循环/随机重排、加歌删歌时整行平滑移动
                    modifier = Modifier.animateItem(),
                    trailing = {
                        TrackMenuButton(
                            onInsertNext = { state.playNextTrack(item) },
                            liked = item.id in state.likedIds,
                            onToggleLike = { state.toggleLikeTrack(item) },
                            onReset = { state.resetTrackSource(item) },
                            track = item,
                        )
                    },
                )
            }
        }
    }
}


/** 评论面板：热评 + 最新评论，滚动到底自动翻页（匿名只读，带点赞数）。 */
@Composable
internal fun CommentsSheet(state: AppState) {
    val listState = rememberLazyListState()
    val all = state.hotComments + state.comments
    LaunchedEffect(listState, all.size) {
        val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
        if (all.isNotEmpty() && last >= all.size - 3) state.loadMoreComments()
    }
    Column(
        Modifier
            .fillMaxWidth()
            // 面板高度由抽屉统一给（55%），内容要铺满，不能再按比例缩一次——缩完底下就留一条空白
            .fillMaxSize()
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("评论", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = FathomColors.White)
            Spacer(Modifier.width(8.dp))
            if (state.commentTotal > 0) {
                Text("${state.commentTotal}", fontSize = 11.sp, color = FathomColors.White.copy(alpha = 0.5f))
            }
        }
        if (state.commentsError != null && all.isEmpty()) {
            Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) {
                Text(state.commentsError ?: "", fontSize = 12.sp, color = FathomColors.White.copy(alpha = 0.45f))
            }
            return@Column
        }
        if (state.commentsLoading && all.isEmpty()) {
            Box(Modifier.fillMaxWidth().height(240.dp), contentAlignment = Alignment.Center) {
                BarsLoading(startColor = AppColor.BarStart, endColor = AppColor.BarEnd)
            }
            return@Column
        }
        // 跟播放列表同一口径：内容滚出上/下边缘那一侧渐隐，不硬切在面板边上
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fathomScrollEdgeFade(listState)
        ) {
            if (state.hotComments.isNotEmpty()) {
                item { SectionLabel("热评") }
                items(state.hotComments, key = { "hot-${it.id}" }, contentType = { "comment" }) { CommentRow(it) }
            }
            if (state.comments.isNotEmpty()) {
                if (state.hotComments.isNotEmpty()) item { SectionLabel("最新评论") }
                items(state.comments, key = { "c-${it.id}" }, contentType = { "comment" }) { CommentRow(it) }
            }
            if (state.commentsLoading) {
                item {
                    Box(Modifier.fillMaxWidth().padding(vertical = 14.dp), contentAlignment = Alignment.Center) {
                        Text("加载中…", fontSize = 11.sp, color = FathomColors.White.copy(alpha = 0.4f))
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        fontSize = 11.sp,
        color = FathomColors.White.copy(alpha = 0.45f),
        modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp)
    )
}

@Composable
private fun CommentRow(item: CommentItem) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 8.dp)
    ) {
        AvatarImage(item.avatarUrl, 32.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(item.nickname, fontSize = 12.sp, color = FathomColors.White.copy(alpha = 0.6f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(3.dp))
            Text(renderCommentEmoji(item.content), fontSize = 14.sp, lineHeight = 20.sp, color = FathomColors.White.copy(alpha = 0.92f))
            Spacer(Modifier.height(5.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(relativeTime(item.timeMs), fontSize = 10.sp, color = FathomColors.White.copy(alpha = 0.35f))
                Spacer(Modifier.weight(1f))
                Text("♡ ${item.likedCount}", fontSize = 10.sp, color = FathomColors.White.copy(alpha = 0.45f))
            }
        }
    }
}

/** 评论时间：刚发/分钟/小时/天，超过一个月直接给日期。 */
private fun relativeTime(ms: Long): String {
    if (ms <= 0L) return ""
    val delta = System.currentTimeMillis() - ms
    val minutes = delta / 60_000L
    return when {
        minutes < 1 -> "刚刚"
        minutes < 60 -> "${minutes}分钟前"
        minutes < 60 * 24 -> "${minutes / 60}小时前"
        minutes < 60 * 24 * 30 -> "${minutes / (60 * 24)}天前"
        else -> java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault()).format(java.util.Date(ms))
    }
}


/** 数量按网易云的习惯四舍五入：1万+、10万+、1亿+。 */
private fun formatCount(n: Int): String = when {
    n >= 100_000_000 -> "${(n + 50_000_000) / 100_000_000}亿+"
    n >= 10_000 -> "${(n + 5_000) / 10_000}万+"
    n >= 1_000 -> "999+"
    n > 0 -> "$n"
    else -> ""
}

// 后到的内容进出场统一口径：进场淡入 200ms 缓出，角标这类小件再带一点放大（从 0.92 起）；
// 退场只淡出 120ms，比进场快。系统里关掉动画时 Compose 整体跳过。
private val EnterFade = fadeIn(tween(200, easing = LinearOutSlowInEasing))
private val ExitFade = fadeOut(tween(120))
private val EnterPop = fadeIn(tween(200, easing = LinearOutSlowInEasing)) +
    scaleIn(initialScale = 0.92f, animationSpec = tween(200, easing = LinearOutSlowInEasing))

// 换内容时先让位再进场：旧的一段先淡出，新内容晚 120ms 才淡入，两段字不会叠在一起。
private val EnterAfterExit = fadeIn(tween(220, delayMillis = 120, easing = LinearOutSlowInEasing))

/** Box/列表项里调不到带作用域的 AnimatedVisibility：转给顶层实现。 */
@Composable
private fun PlayerVisibility(
    visible: Boolean,
    modifier: Modifier = Modifier,
    enter: EnterTransition = EnterFade,
    exit: ExitTransition = ExitFade,
    label: String = "AnimatedVisibility",
    content: @Composable AnimatedVisibilityScope.() -> Unit,
) {
    androidx.compose.animation.AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = enter,
        exit = exit,
        label = label,
        content = content,
    )
}



/** 进度时间单独成组件：只有这一小块随进度重组，播放页主体不跟着动。 */
@Composable
private fun TimeRow(state: AppState, showLoading: Boolean) {
    // 加载提示贴进度条正下方居中，叠在时间行里，不额外占一排
    Box(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(state.positionMs.asClock(), fontSize = 10.sp, color = FathomColors.White.copy(alpha = 0.62f))
            Spacer(Modifier.weight(1f))
            Text(state.durationMs.asClock(), fontSize = 10.sp, color = FathomColors.White.copy(alpha = 0.62f))
        }
        PlayerVisibility(
            visible = showLoading,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = (-2).dp),
            enter = EnterFade,
            exit = ExitFade,
            label = "loadingHint"
        ) {
            Text(
                "正在从音源加载…",
                fontSize = 9.sp,
                color = FathomColors.White.copy(alpha = 0.55f)
            )
        }
    }
}


/** 封面视图：左上角小封面 + 热门评论轮播（每 5 秒换一条）。 */
@Composable
private fun CoverCommentPage(
    state: AppState,
    onBack: () -> Unit,
    coverSize: androidx.compose.ui.unit.Dp,
    running: Boolean,
) {
    val track = state.current
    val comments = state.coverComments
    Column(
        Modifier
            .fillMaxSize()
            .clickable(onClick = onBack)
    ) {
        Box(Modifier.padding(start = 24.dp, top = 10.dp)) {
            CoverImage(
                url = track.coverUrl,
                size = coverSize,
                radius = 4.dp,
                startColor = track.coverStart,
                endColor = track.coverEnd,
            )
        }
        Spacer(Modifier.height(34.dp))
        // 占位和评论各占一块、位置重叠：换内容时占位先淡出，评论晚 120ms 再淡入
        Box(Modifier.fillMaxWidth()) {
            PlayerVisibility(
                visible = comments.isEmpty(),
                exit = ExitFade,
                label = "noComment"
            ) {
                Text(
                    "还没有评论",
                    fontSize = 13.sp,
                    color = FathomColors.White.copy(alpha = 0.45f),
                    modifier = Modifier.padding(horizontal = 28.dp)
                )
            }
            PlayerVisibility(
                visible = comments.isNotEmpty(),
                enter = EnterAfterExit,
                exit = ExitFade,
                label = "coverComments"
            ) {
                SlowCommentFader(
                    items = comments,
                    running = running,
                    lengthOf = { it.content.length }
                ) { item ->
                    Column(Modifier.padding(horizontal = 28.dp)) {
                        Text(
                            buildAnnotatedString {
                                withStyle(SpanStyle(fontSize = 30.sp)) { append("“") }
                                append(renderCommentEmoji(item.content))
                                withStyle(SpanStyle(fontSize = 30.sp)) { append("”") }
                            },
                            fontSize = 17.sp,
                            lineHeight = 28.sp,
                            color = FathomColors.White
                        )
                        Spacer(Modifier.height(16.dp))
                        Text(
                            "来自${item.nickname}的评论",
                            fontSize = 11.sp,
                            color = FathomColors.White.copy(alpha = 0.6f)
                        )
                    }
                }
            }
        }
    }
}


/** 按自动跟随停靠的锚点（中线再往上约一行）判断用户停在哪一句。 */
private fun lineAtAnchor(state: LazyListState): Int {
    val info = state.layoutInfo
    if (info.visibleItemsInfo.isEmpty()) return -1
    val avg = info.visibleItemsInfo.map { it.size }.average().toInt().coerceAtLeast(1)
    val anchor = (info.viewportStartOffset + info.viewportEndOffset) / 2 - avg
    return info.visibleItemsInfo
        .minByOrNull { kotlin.math.abs((it.offset + it.size / 2) - anchor) }
        ?.index ?: -1
}
