package com.lbzz.music.ui.music

import androidx.compose.foundation.background
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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
import com.lbzz.music.ui.common.CoverImage
import com.lbzz.music.ui.common.GlassBackdrop
import com.lbzz.music.ui.theme.AppColor

/**
 * 全部榜单：照网易云的分组来做——官方榜、精选榜、曲风榜、全球榜、语种榜、特色榜。
 * 官方榜用整行列表，其余用三列色卡。
 */
@Composable
fun ChartsScreen(state: AppState, onClose: () -> Unit) {
    GlassBackdrop(state = state) {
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
                Text("全部榜单", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
            if (state.rankings.isEmpty()) {
                Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) {
                    Text("榜单加载中…", fontSize = 13.sp, color = Color.White.copy(alpha = 0.4f))
                }
                return@Column
            }
            val grouped = remember(state.rankings) { groupRankings(state.rankings) }
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                grouped.forEach { (title, items) ->
                    item(key = "h-$title", span = { GridItemSpan(3) }) { ChartSection(title) }
                    if (title == "官方榜") {
                        items(items, key = { it.id }, span = { GridItemSpan(3) }) { item ->
                            OfficialRankRow(
                                name = item.name,
                                note = item.note,
                                onClick = { state.openRanking(item) }
                            )
                        }
                    } else {
                        items(items, key = { it.id }) { item ->
                            RankTile(
                                name = item.name,
                                palette = items.indexOf(item),
                                onClick = { state.openRanking(item) }
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 按网易云的分类把榜单分到六组，识别不了的一律归官方榜。 */
private fun groupRankings(ranks: List<com.lbzz.music.data.RankItem>): List<Pair<String, List<com.lbzz.music.data.RankItem>>> {
    val buckets = linkedMapOf(
        "官方榜" to mutableListOf<com.lbzz.music.data.RankItem>(),
        "精选榜" to mutableListOf<com.lbzz.music.data.RankItem>(),
        "曲风榜" to mutableListOf<com.lbzz.music.data.RankItem>(),
        "全球榜" to mutableListOf<com.lbzz.music.data.RankItem>(),
        "语种榜" to mutableListOf<com.lbzz.music.data.RankItem>(),
        "特色榜" to mutableListOf<com.lbzz.music.data.RankItem>(),
    )
    fun bucketOf(name: String): String = when {
        // 车型/品牌/游戏/ACG 这类活动榜归特色
        listOf("车友", "蛋仔", "派对", "ACG", "动画", "游戏", "VOCALOID", "LOOK", "潜力", "识曲", "BEAT", "AI歌曲")
            .any { name.contains(it, true) } -> "特色榜"
        // 会员、合作方、实时热度这类归精选
        listOf("黑胶", "合伙人", "荣耀", "小天才", "网络热歌", "实时", "潮流", "KTV", "赏音", "星云", "乐夏", "星电音")
            .any { name.contains(it, true) } -> "精选榜"
        // 曲风
        listOf("R&B", "说唱", "摇滚", "民谣", "国风", "电音", "古典", "DJ", "慢摇")
            .any { name.contains(it, true) } -> "曲风榜"
        // 海外榜
        listOf("Billboard", "UK", "Oricon", "NRJ", "top hit", "Beatport")
            .any { name.contains(it, true) } -> "全球榜"
        // 语种
        listOf("韩语", "日语", "欧美", "俄语", "越南语", "泰语", "华语", "粤语")
            .any { name.contains(it, true) } -> "语种榜"
        name in setOf("飙升榜", "新歌榜", "热歌榜", "原创榜", "畅销榜") -> "官方榜"
        else -> "官方榜"
    }
    ranks.forEach { buckets[bucketOf(it.name)]?.add(it) }
    return buckets.filterValues { it.isNotEmpty() }.map { it.key to it.value }
}

@Composable
private fun ChartSection(title: String) {
    Text(
        title,
        fontSize = 14.sp,
        fontWeight = FontWeight.Bold,
        color = Color.White,
        modifier = Modifier.padding(top = 10.dp, bottom = 2.dp)
    )
}

/** 官方榜：整行一条，左边竖色条，右边播放标。 */
@Composable
private fun OfficialRankRow(name: String, note: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.07f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .width(4.dp)
                .height(24.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(AppColor.Accent)
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(name, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Color.White, maxLines = 1)
            if (note.isNotBlank()) {
                Text(
                    note,
                    fontSize = 10.sp,
                    color = Color.White.copy(alpha = 0.42f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Box(
            Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.9f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.PlayArrow, null, Modifier.size(15.dp), tint = Color(0xFF16181C))
        }
    }
}

/** 分类色卡：名称 + 右下角播放标。 */
@Composable
private fun RankTile(name: String, palette: Int, onClick: () -> Unit) {
    val gradients = listOf(
        listOf(Color(0xFF8E6CEF), Color(0xFF5B4BC4)),
        listOf(Color(0xFFFF7A7A), Color(0xFFD63C3C)),
        listOf(Color(0xFF4FC3D9), Color(0xFF2C7FA8)),
        listOf(Color(0xFFFFB25B), Color(0xFFE07B29)),
        listOf(Color(0xFFF06BAE), Color(0xFFB93A78)),
        listOf(Color(0xFF6FA8FF), Color(0xFF3A63C8)),
        listOf(Color(0xFF57C98B), Color(0xFF2E8B5C)),
        listOf(Color(0xFFB48CFF), Color(0xFF6D46C9)),
    )
    val colors = gradients[(palette.coerceAtLeast(0)) % gradients.size]
    Box(
        Modifier
            .fillMaxWidth()
            .height(62.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Brush.linearGradient(colors))
            .clickable(onClick = onClick)
            .padding(10.dp)
    ) {
        Text(
            name,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .size(18.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.9f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.PlayArrow, null, Modifier.size(13.dp), tint = Color(0xFF16181C))
        }
    }
}
