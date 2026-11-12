package com.lbzz.music.ui.music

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowLeft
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
import com.lbzz.music.ui.common.GlassBackdrop
import com.lbzz.music.ui.theme.AppColor

/** 每日推荐列表：按当天算好的顺序展示，点任意一首就从这里开始播。 */
@Composable
fun DailyScreen(state: AppState, onClose: () -> Unit) {
    GlassBackdrop(state = state) {
    val tracks = state.dailyTracks
    Column(
        Modifier
            .fillMaxSize()
            .navigationBarsPadding()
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
                Icon(Icons.Filled.KeyboardArrowLeft, "返回", Modifier.size(26.dp), tint = Color.White)
            }
            Text(
                "每日推荐",
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                modifier = Modifier.weight(1f)
            )
            if (tracks.isNotEmpty()) {
                Text(
                    "${tracks.size} 首",
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.62f)
                )
            }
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
                    if (state.dailyLoading) "正在向网易云要推荐…" else state.dailyError ?: "还没拿到推荐",
                    fontSize = 13.sp,
                    color = Color.White.copy(alpha = 0.4f)
                )
                if (!state.dailyLoading) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "重新获取",
                        fontSize = 12.sp,
                        color = AppColor.Accent,
                        modifier = Modifier
                            .clickable { state.retryDaily() }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
            return@Column
        }
        LazyColumn(Modifier.fillMaxSize()) {
            itemsIndexed(tracks, key = { _, t -> t.id }) { index, track ->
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
                        fontSize = 11.sp,
                        color = Color.White.copy(alpha = 0.4f),
                        modifier = Modifier.width(26.dp)
                    )
                    Column(Modifier.weight(1f)) {
                        Text(
                            track.title,
                            fontSize = 14.sp,
                            color = if (active) AppColor.Accent else Color.White,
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
