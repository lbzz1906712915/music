package com.lbzz.music.ui.music

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lbzz.music.R
import com.lbzz.music.data.AppState
import com.lbzz.music.ui.common.GlassBackdrop
import com.lbzz.music.ui.theme.AppColor

/**
 * 榜单页：网易榜（官方四榜＋中国趋势）＋国际榜（一个国家一个权威榜，前面挂国旗），
 * 按分组整行一条。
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
                    .padding(start = 16.dp, end = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("榜单", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
            if (state.rankings.isEmpty()) {
                Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) {
                    Text("榜单加载中…", fontSize = 13.sp, color = Color.White.copy(alpha = 0.4f))
                }
                return@Column
            }
            val grouped = remember(state.rankings) { groupRankings(state.rankings) }
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                grouped.forEach { (title, items) ->
                    item(key = "h-$title") { ChartSection(title) }
                    items(items, key = { it.id }, contentType = { "chart" }) { item ->
                        OfficialRankRow(
                            id = item.id,
                            name = item.name,
                            note = item.note,
                            flag = item.flag,
                            onClick = { state.openRanking(item) }
                        )
                    }
                }
            }
        }
    }
}

/** 榜单按 group 分组展示（网易榜 / 国际榜），保持接口给定的顺序。 */
internal fun groupRankings(ranks: List<com.lbzz.music.data.RankItem>): List<Pair<String, List<com.lbzz.music.data.RankItem>>> {
    if (ranks.isEmpty()) return emptyList()
    return ranks.groupBy { it.group }.toList()
}

/** 分组标题。 */
@Composable
internal fun ChartSection(title: String) {
    Text(
        title,
        fontSize = 15.sp,
        fontWeight = FontWeight.Bold,
        color = Color.White,
        modifier = Modifier.padding(top = 10.dp, bottom = 2.dp)
    )
}

/**
 * 国家标识 → 本地国旗图片资源。
 * 数据层一般已带 flag；flag 为空时按榜单 id 再兜一次，
 * 避免整行退回红色竖条。
 */
internal fun flagDrawable(code: String): Int = when (code) {
    "us" -> R.drawable.flag_us
    "jp" -> R.drawable.flag_jp
    "gb" -> R.drawable.flag_gb
    "fr" -> R.drawable.flag_fr
    "kr" -> R.drawable.flag_kr
    "es" -> R.drawable.flag_es
    "ru" -> R.drawable.flag_ru
    "vn" -> R.drawable.flag_vn
    "th" -> R.drawable.flag_th
    else -> R.drawable.flag_us
}

/** 国际榜 id → 国家标识（兜底用）。 */
private fun flagByRankId(id: String): String = when (id) {
    "60198" -> "us"
    "60131" -> "jp"
    "180106" -> "gb"
    "27135204" -> "fr"
    "ext:circle" -> "kr"
    "ext:apple_es" -> "es"
    "6732051320" -> "ru"
    "6732014811" -> "vn"
    "7095271308" -> "th"
    else -> ""
}

/** 榜单名称 → 国家标识（最后一道兜底，防止又退回红色竖条）。 */
private fun flagByName(name: String): String = when {
    name.contains("Oricon", true) -> "jp"
    name.contains("Circle", true) -> "kr"
    name.contains("西班牙", true) -> "es"
    name.contains("俄语", true) -> "ru"
    name.contains("越南语", true) -> "vn"
    name.contains("泰语", true) -> "th"
    name.contains("NRJ", true) -> "fr"
    name.contains("英国", true) || name.contains("UK", true) -> "gb"
    name.contains("Billboard", true) -> "us"
    name.contains("美国", true) -> "us"
    else -> ""
}

/** 榜单要用的国家标识：数据自带的 flag 优先，再按 id、名称兜底。 */
internal fun rankFlagCode(id: String, name: String, flag: String = ""): String =
    flag.ifBlank { flagByRankId(id) }.ifBlank { flagByName(name) }

/** 官方榜：整行一条；国际榜用国旗当标记，网易榜用竖色条。 */
@Composable
internal fun OfficialRankRow(id: String = "", name: String, note: String, flag: String = "", onClick: () -> Unit) {
    val code = rankFlagCode(id, name, flag)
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
        if (code.isNotBlank()) {
            Box(
                Modifier
                    .width(28.dp)
                    .height(17.dp)
                    .clip(RoundedCornerShape(2.dp))
            ) {
                Image(
                    painter = painterResource(flagDrawable(code)),
                    contentDescription = "$name 国旗",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Spacer(Modifier.width(8.dp))
        } else {
            Box(
                Modifier
                    .width(4.dp)
                    .height(24.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(AppColor.Accent)
            )
            Spacer(Modifier.width(10.dp))
        }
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
    }
}
