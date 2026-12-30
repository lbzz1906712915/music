package com.lbzz.music.ui.music

import com.lbzz.guard.components.FathomColors
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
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
import com.lbzz.guard.components.BarsLoading
import com.lbzz.music.ui.common.TrackMenuButton
import com.lbzz.music.ui.common.pressClick
import com.lbzz.guard.components.fathomScrollEdgeFade
import com.lbzz.music.ui.theme.AppColor

/** 每日推荐列表：按当天算好的顺序展示，点任意一首就从这里开始播。 */
@Composable
fun DailyScreen(state: AppState, onClose: () -> Unit) {
    Box {
    val tracks = state.dailyTracks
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
                "每日推荐",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = FathomColors.White,
                modifier = Modifier.weight(1f)
            )
            if (tracks.isNotEmpty()) {
                Text(
                    "${tracks.size} 首",
                    style = MaterialTheme.typography.bodySmall,
                    color = FathomColors.White.copy(alpha = 0.62f)
                )
            }
        }
        if (state.dailyLoading) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(240.dp),
                contentAlignment = Alignment.Center
            ) {
                BarsLoading(startColor = AppColor.BarStart, endColor = AppColor.BarEnd)
            }
            return@Column
        }
        if (tracks.isEmpty()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .height(220.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    state.dailyError ?: "还没拿到推荐",
                    style = MaterialTheme.typography.bodyMedium,
                    color = FathomColors.White.copy(alpha = 0.4f)
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    "重新获取",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppColor.Accent,
                    modifier = Modifier
                        .pressClick { state.retryDaily() }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
            return@Column
        }
        // 跟播放列表同一口径：内容滚出上/下边缘那一侧渐隐，不硬切在面板边上
        val listState = rememberLazyListState()
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().fathomScrollEdgeFade(listState)
        ) {
            itemsIndexed(tracks, key = { _, t -> t.id }, contentType = { _, _ -> "track" }) { index, track ->
                val active = track.id == state.current.id
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { state.playFromList(tracks, track, "今日推荐") }
                        .padding(horizontal = 16.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "${index + 1}",
                        style = MaterialTheme.typography.labelSmall,
                        color = FathomColors.White.copy(alpha = 0.4f),
                        modifier = Modifier.width(26.dp)
                    )
                    Column(Modifier.weight(1f)) {
                        Text(
                            track.title,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (active) AppColor.Accent else FathomColors.White,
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
