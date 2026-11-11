package com.lbzz.music.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lbzz.music.data.AppState
import com.lbzz.music.data.Track
import com.lbzz.music.data.asClock
import com.lbzz.music.ui.common.MusicNoteGlyph
import com.lbzz.music.ui.common.PauseGlyph
import com.lbzz.music.ui.common.PlayGlyph
import com.lbzz.music.ui.music.MusicPage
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
    val pagerState = rememberPagerState(pageCount = { 2 })
    val scope = rememberCoroutineScope()

    DisposableEffect(Unit) {
        onDispose { state.release() }
    }

    BackHandler(enabled = state.showSettings) { state.closeSettings() }
    BackHandler(enabled = state.showPlayer && !state.showSettings) { state.closePlayer() }

    Box(
        Modifier
            .fillMaxSize()
            .background(AppColor.Bg)
    ) {
        Scaffold(
            containerColor = AppColor.Bg,
            bottomBar = {
                Column(Modifier.navigationBarsPadding()) {
                    if (state.currentTrack != null) MiniPlayer(state)
                    TabBar(
                        selected = pagerState.currentPage,
                        onSelect = { page -> scope.launch { pagerState.animateScrollToPage(page) } }
                    )
                }
            }
        ) { padding ->
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = padding.calculateBottomPadding())
            ) { page ->
                when (page) {
                    0 -> MusicPage(
                        state = state,
                        onOpenSource = { scope.launch { pagerState.animateScrollToPage(1) } },
                        onOpenSettings = { state.openSettings() }
                    )
                    else -> SourcePage(state = state)
                }
            }
        }

        AnimatedVisibility(
            visible = state.showSettings,
            enter = slideInHorizontally(initialOffsetX = { it }, animationSpec = spring(stiffness = 420f)) + fadeIn(),
            exit = slideOutHorizontally(targetOffsetX = { it }, animationSpec = spring(stiffness = 420f)) + fadeOut()
        ) {
            SettingsScreen(state = state, onClose = { state.closeSettings() })
        }

        AnimatedVisibility(
            visible = state.showPlayer,
            enter = slideInVertically(initialOffsetY = { it }, animationSpec = spring(stiffness = 380f)) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }, animationSpec = spring(stiffness = 380f)) + fadeOut()
        ) {
            PlayerScreen(state = state, onClose = { state.closePlayer() })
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

        if (state.showLiked) {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { state.showLiked = false },
                sheetState = sheetState,
                containerColor = AppColor.Surface,
                dragHandle = null
            ) {
                LikedSheetContent(state)
            }
        }
    }
}

@Composable
private fun MiniPlayer(state: AppState) {
    val track = state.current
    val duration = state.durationMs
    val progress = if (duration > 0) (state.positionMs.toFloat() / duration) else 0f
    Column(
        Modifier
            .padding(horizontal = 8.dp)
            .padding(bottom = 4.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(AppColor.Surface)
            .clickable { state.openPlayer() }
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(54.dp)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CoverArt(track, 40.dp, 8.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    track.title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = AppColor.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "${track.artist} · ${track.sourceName}",
                    fontSize = 11.sp,
                    color = AppColor.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box(
                Modifier
                    .size(32.dp)
                    .clickable { state.togglePlay() },
                contentAlignment = Alignment.Center
            ) {
                if (state.playing) {
                    PauseGlyph(Modifier.size(17.dp), AppColor.TextPrimary)
                } else {
                    PlayGlyph(Modifier.size(17.dp), AppColor.TextPrimary)
                }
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
private fun TabBar(selected: Int, onSelect: (Int) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(56.dp)
            .background(AppColor.Bg)
    ) {
        TabItem("音乐", selected == 0, Modifier.weight(1f)) { onSelect(0) }
        TabItem("音源", selected == 1, Modifier.weight(1f)) { onSelect(1) }
    }
}

@Composable
private fun TabItem(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val tint = if (selected) AppColor.Accent else AppColor.TextTertiary
    Column(
        modifier
            .fillMaxSize()
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        if (label == "音乐") {
            MusicNoteGlyph(Modifier.size(22.dp), tint)
        } else {
            Icon(Icons.Filled.Settings, null, Modifier.size(21.dp), tint = tint)
        }
        Spacer(Modifier.height(3.dp))
        Text(
            label,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            color = tint
        )
    }
}

@Composable
fun CoverArt(track: Track, size: androidx.compose.ui.unit.Dp, radius: androidx.compose.ui.unit.Dp) {
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(radius))
            .background(Brush.linearGradient(listOf(Color(track.coverStart), Color(track.coverEnd))))
    )
}

@Composable
private fun LikedSheetContent(state: AppState) {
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
            Text("我喜欢的音乐", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = AppColor.TextPrimary)
            Spacer(Modifier.width(8.dp))
            Text("${state.likedTracks.size} 首", fontSize = 12.sp, color = AppColor.TextSecondary)
        }
        if (state.likedTracks.isEmpty()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(160.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("还没有收藏歌曲", fontSize = 13.sp, color = AppColor.TextTertiary)
            }
        } else {
            LazyColumn(Modifier.fillMaxWidth()) {
                items(state.likedTracks, key = { it.id }) { track ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                state.play(track)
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
                                color = AppColor.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "${track.artist} · ${track.album}",
                                fontSize = 11.sp,
                                color = AppColor.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(track.durationMs.asClock(), fontSize = 11.sp, color = AppColor.TextTertiary)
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
