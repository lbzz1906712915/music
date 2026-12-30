package com.lbzz.music.ui.music

import com.lbzz.guard.components.FathomColors
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lbzz.music.data.AppState
import com.lbzz.music.data.asClock
import com.lbzz.music.ui.CoverArt
import com.lbzz.guard.components.BarsLoading
import com.lbzz.guard.components.CoverImage
import com.lbzz.music.ui.common.TrackMenuButton
import com.lbzz.guard.components.fathomScrollEdgeFade
import com.lbzz.music.ui.theme.AppColor

/** 榜单详情：网易云官方榜单整张拉下来，点哪首播哪首。 */
@Composable
fun RankingScreen(state: AppState, onClose: () -> Unit) {
    Box {
    Column(
        Modifier
            .fillMaxSize()
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(52.dp)
                .padding(start = 16.dp, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                state.rankTitle.ifBlank { "排行榜" },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = FathomColors.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (state.rankTracks.isNotEmpty()) {
                Spacer(Modifier.width(8.dp))
                Text(
                    "${state.rankTracks.size} 首",
                    style = MaterialTheme.typography.labelSmall,
                    color = FathomColors.White.copy(alpha = 0.42f)
                )
            }
            Spacer(Modifier.weight(1f))
        }

        if (state.rankLoading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                BarsLoading(startColor = AppColor.BarStart, endColor = AppColor.BarEnd)
            }
        } else if (state.rankTracks.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("榜单为空，检查网络后重进", style = MaterialTheme.typography.bodyMedium, color = FathomColors.White.copy(alpha = 0.4f))
            }
        } else {
            // 跟播放列表同一口径：内容滚出上/下边缘那一侧渐隐，不硬切在面板边上
            val listState = rememberLazyListState()
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().fathomScrollEdgeFade(listState)
            ) {
                itemsIndexed(state.rankTracks, key = { _, t -> t.id }, contentType = { _, _ -> "track" }) { index, track ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .height(60.dp)
                            .clickable { state.playFromList(state.rankTracks, track, state.rankTitle) }
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "${index + 1}",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (index < 3) AppColor.Accent else FathomColors.White.copy(alpha = 0.4f),
                            modifier = Modifier.width(24.dp)
                        )
                        CoverArt(track, 40.dp, 6.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                track.title,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Medium,
                                color = if (state.currentTrack?.id == track.id) AppColor.Accent else FathomColors.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                track.artist,
                                style = MaterialTheme.typography.labelSmall,
                                color = FathomColors.White.copy(alpha = 0.62f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        TrackMenuButton(
                            onInsertNext = { state.playNextTrack(track) },
                            liked = track.id in state.likedIds,
                            onToggleLike = { state.toggleLikeTrack(track) },
                            track = track,
                        )
                    }
                }
            }
        }
    }

    }
}
