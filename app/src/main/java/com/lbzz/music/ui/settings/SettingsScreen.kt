package com.lbzz.music.ui.settings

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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lbzz.music.data.AppState
import com.lbzz.music.ui.theme.AppColor

/** 设置页：目前只有缓存管理，显示缓存了多少首、占多少空间。 */
@Composable
fun SettingsScreen(state: AppState, onClose: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .background(AppColor.Bg)
            .statusBarsPadding()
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
                    tint = AppColor.TextPrimary
                )
            }
            Text("设置", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = AppColor.TextPrimary)
        }

        Spacer(Modifier.height(8.dp))

        Column(
            Modifier
                .padding(horizontal = 16.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(AppColor.Surface)
                .padding(16.dp)
        ) {
            Text("播放缓存", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = AppColor.TextPrimary)
            Spacer(Modifier.height(4.dp))
            Text(
                "只缓存“我喜欢的音乐”里的歌，播过一次下次直接读本地。",
                fontSize = 11.sp,
                lineHeight = 17.sp,
                color = AppColor.TextSecondary
            )
            Spacer(Modifier.height(14.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        if (state.cacheScanning) "统计中…" else "${state.cacheSongs} 首",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = AppColor.TextPrimary
                    )
                    Text("已缓存歌曲", fontSize = 11.sp, color = AppColor.TextTertiary)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        if (state.cacheScanning) "—" else formatBytes(state.cacheBytes),
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = AppColor.TextPrimary
                    )
                    Text("占用空间", fontSize = 11.sp, color = AppColor.TextTertiary)
                }
            }

            Spacer(Modifier.height(14.dp))

            val used = if (state.cacheLimitBytes > 0) {
                (state.cacheBytes.toFloat() / state.cacheLimitBytes).coerceIn(0f, 1f)
            } else 0f
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(AppColor.Surface2)
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(used)
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(AppColor.Accent)
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "上限 ${formatBytes(state.cacheLimitBytes)}，满了自动淘汰最久没听的",
                fontSize = 11.sp,
                color = AppColor.TextTertiary
            )

            Spacer(Modifier.height(16.dp))

            Box(
                Modifier
                    .fillMaxWidth()
                    .height(42.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0x14EC4141))
                    .clickable { state.clearCache() },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    if (state.cacheSongs == 0 && state.cacheBytes == 0L) "缓存是空的" else "清空缓存",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = AppColor.Accent
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        Column(
            Modifier
                .padding(horizontal = 16.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(AppColor.Surface)
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("音质", fontSize = 13.sp, color = AppColor.TextPrimary)
                Spacer(Modifier.weight(1f))
                Text("320K · 失败降 128K", fontSize = 12.sp, color = AppColor.TextSecondary)
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("音源脚本", fontSize = 13.sp, color = AppColor.TextPrimary)
                Spacer(Modifier.weight(1f))
                Text(
                    "${state.availableCount}/${state.sources.size} 可用",
                    fontSize = 12.sp,
                    color = AppColor.TextSecondary
                )
            }
        }

        Spacer(Modifier.weight(1f))
        Row(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.Center
        ) {
            Text("缓存放在 App 私有目录，卸载即清空", fontSize = 10.sp, color = AppColor.TextTertiary)
        }
    }
}

/** 1.2 GB / 860 MB / 12 KB，缓存统计只用来给用户看个大概。 */
fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024) "%.2f GB".format(mb / 1024) else "%.0f MB".format(mb)
}
