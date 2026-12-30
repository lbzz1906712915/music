package com.lbzz.music.ui.music

import com.lbzz.guard.components.FathomColors
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lbzz.music.data.AppState
import com.lbzz.music.data.asClock
import com.lbzz.guard.components.BarsLoading
import com.lbzz.guard.components.CoverImage
import com.lbzz.music.ui.common.TrackMenuButton
import com.lbzz.guard.components.fathomScrollEdgeFade
import com.lbzz.music.ui.theme.AppColor

/** 专辑详情页：封面信息 + 整张曲目，点任意一首就从这张专辑开始播。 */
@Composable
fun AlbumScreen(state: AppState, onClose: () -> Unit) {
    Box {
    val detail = state.albumDetail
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
                "专辑",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = FathomColors.White
            )
        }

        if (state.albumLoading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                BarsLoading(startColor = AppColor.BarStart, endColor = AppColor.BarEnd)
            }
            return@Column
        }

        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CoverImage(detail?.coverUrl.orEmpty(), 96.dp, 10.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    detail?.name ?: "专辑",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = FathomColors.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    detail?.artist.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = FathomColors.White.copy(alpha = 0.62f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (detail != null) {
                    Text(
                        "${detail.tracks.size} 首",
                        style = MaterialTheme.typography.labelSmall,
                        color = FathomColors.White.copy(alpha = 0.4f)
                    )
                }
            }
        }

        val tracks = detail?.tracks.orEmpty()
        val albumName = detail?.name.orEmpty().ifBlank { "专辑" }
        if (tracks.isEmpty()) {
            Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) {
                Text("这张专辑没有可播放的曲目", style = MaterialTheme.typography.bodyMedium, color = FathomColors.White.copy(alpha = 0.4f))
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
                        .clickable { state.playFromList(tracks, track, albumName) }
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
