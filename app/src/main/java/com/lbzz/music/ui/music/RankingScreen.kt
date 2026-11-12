package com.lbzz.music.ui.music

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowLeft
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
import com.lbzz.music.ui.CoverArt
import com.lbzz.music.ui.common.CoverImage
import com.lbzz.music.ui.common.GlassBackdrop
import com.lbzz.music.ui.theme.AppColor

/** 榜单详情：网易云官方榜单整张拉下来，点哪首播哪首。 */
@Composable
fun RankingScreen(state: AppState, onClose: () -> Unit) {
    GlassBackdrop(state = state) {
    Column(
        Modifier
            .fillMaxSize()
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(52.dp)
                .padding(start = 8.dp, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(40.dp)
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Filled.KeyboardArrowLeft,
                    "返回",
                    Modifier.size(26.dp),
                    tint = Color.White
                )
            }
            Text(
                state.rankTitle.ifBlank { "排行榜" },
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (state.rankTracks.isNotEmpty()) {
                Spacer(Modifier.width(8.dp))
                Text(
                    "${state.rankTracks.size} 首",
                    fontSize = 10.sp,
                    color = Color.White.copy(alpha = 0.42f)
                )
            }
            Spacer(Modifier.weight(1f))
            if (state.rankTracks.isNotEmpty()) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(AppColor.Accent)
                        .clickable {
                            state.playFromList(state.rankTracks, state.rankTracks.first(), state.rankTitle)
                        }
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text("播放全部", fontSize = 11.sp, color = Color.White)
                }
            }
        }

        if (state.rankLoading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("正在拉取榜单…", fontSize = 13.sp, color = Color.White.copy(alpha = 0.4f))
            }
        } else if (state.rankTracks.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("榜单为空，检查网络后重进", fontSize = 13.sp, color = Color.White.copy(alpha = 0.4f))
            }
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                itemsIndexed(state.rankTracks, key = { _, t -> t.id }) { index, track ->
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
                            fontSize = 12.sp,
                            color = if (index < 3) AppColor.Accent else Color.White.copy(alpha = 0.4f),
                            modifier = Modifier.width(24.dp)
                        )
                        CoverArt(track, 40.dp, 6.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                track.title,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (state.currentTrack?.id == track.id) AppColor.Accent else Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                track.artist,
                                fontSize = 11.sp,
                                color = Color.White.copy(alpha = 0.62f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(track.durationMs.asClock(), fontSize = 11.sp, color = Color.White.copy(alpha = 0.4f))
                    }
                }
            }
        }
    }

    }
}
