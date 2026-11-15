@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.lbzz.music.ui.source

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lbzz.music.data.AppState
import com.lbzz.music.data.AudioSource
import com.lbzz.music.ui.common.pressClick
import com.lbzz.music.ui.theme.AppColor
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SourcePage(state: AppState) {
    val scope = rememberCoroutineScope()

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 16.dp)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(48.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("音源", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = AppColor.TextPrimary)
            Spacer(Modifier.weight(1f))
            val label = state.updateLabel ?: "检查更新"
            Box(
                Modifier
                    .height(30.dp)
                    .pressClick(pressedScale = 0.94f) { scope.launch { state.checkUpdates() } }
                    .clip(RoundedCornerShape(15.dp))
                    .border(1.dp, AppColor.Divider, RoundedCornerShape(15.dp))
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    label,
                    fontSize = 12.sp,
                    color = if (state.updateLabel == null) AppColor.TextSecondary else AppColor.Ok
                )
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .height(20.dp)
                .padding(bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(if (state.availableCount > 0) AppColor.Ok else AppColor.TextTertiary)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                if (!state.engineReady) "音源脚本加载中…"
                else "${state.sources.size} 个音源 · ${state.enabledCount} 个启用 · ${state.availableCount} 个可用",
                fontSize = 12.sp,
                color = AppColor.TextSecondary
            )
        }

        Spacer(Modifier.height(10.dp))

        LazyColumn(
            Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 16.dp)
        ) {
            itemsIndexedSources(state) { index, source ->
                SourceCard(
                    source = source,
                    priority = index + 1,
                    canUp = index > 0,
                    canDown = index < state.sources.lastIndex,
                    onToggle = { state.toggleSource(source.id) },
                    onUp = { state.moveSource(index, -1) },
                    onDown = { state.moveSource(index, 1) },
                    onTest = { scope.launch { state.testSource(source.id) } }
                )
            }

            item {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                        .height(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .drawBehind {
                            drawRoundRect(
                                color = AppColor.Dashed,
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(12.dp.toPx()),
                                style = Stroke(
                                    width = 1.dp.toPx(),
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx()))
                                )
                            )
                        }
                        .clickable { state.toast = "订阅与脚本粘贴在 M2 接入" },
                    contentAlignment = Alignment.Center
                ) {
                    Text("+ 添加音源（粘贴脚本或订阅地址）", fontSize = 13.sp, color = AppColor.TextSecondary)
                }
            }

            item {
                Text(
                    "音源脚本只实现 musicUrl 解析，不提供搜索、歌单和榜单。顺序决定降级优先级，连续失败 3 次自动跳过。",
                    fontSize = 11.sp,
                    lineHeight = 17.sp,
                    color = AppColor.TextTertiary,
                    modifier = Modifier.padding(top = 14.dp, bottom = 16.dp)
                )
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.itemsIndexedSources(
    state: AppState,
    content: @Composable (Int, AudioSource) -> Unit,
) {
    items(state.sources.size) { index ->
        content(index, state.sources[index])
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SourceCard(
    source: AudioSource,
    priority: Int,
    canUp: Boolean,
    canDown: Boolean,
    onToggle: () -> Unit,
    onUp: () -> Unit,
    onDown: () -> Unit,
    onTest: () -> Unit,
) {
    val testLabel = when {
        source.testing -> "测试中"
        source.testResult == true -> "可用"
        source.testResult == false -> "失败"
        else -> "测试"
    }
    val testColor = when {
        source.testing -> AppColor.TextTertiary
        source.testResult == true -> AppColor.Ok
        source.testResult == false -> AppColor.Accent
        else -> AppColor.TextSecondary
    }

    Column(
        Modifier
            .fillMaxWidth()
            .alpha(if (source.enabled) 1f else 0.55f)
            .clip(RoundedCornerShape(12.dp))
            .background(AppColor.Surface)
            .padding(14.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                source.name,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = AppColor.TextPrimary,
                modifier = Modifier.weight(1f, fill = false)
            )
            Spacer(Modifier.width(8.dp))
            val badgeColor = when {
                source.available -> AppColor.Ok
                source.testResult == false -> AppColor.Accent
                else -> AppColor.TextTertiary
            }
            Box(
                Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(badgeColor.copy(alpha = 0.1f))
                    .padding(horizontal = 5.dp, vertical = 1.dp)
            ) {
                Text(
                    when {
                        source.available -> "可用"
                        source.testResult == false -> "失效"
                        else -> "待测"
                    },
                    fontSize = 10.sp,
                    color = badgeColor
                )
            }
            Spacer(Modifier.weight(1f))
            Switch(
                checked = source.enabled,
                onCheckedChange = { onToggle() },
                modifier = Modifier.scale(0.82f),
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = AppColor.Accent,
                    checkedBorderColor = Color.Transparent,
                    uncheckedThumbColor = Color.White,
                    uncheckedTrackColor = AppColor.SwitchOff,
                    uncheckedBorderColor = Color.Transparent
                )
            )
        }

        Text(
            "${source.version} · ${source.note}",
            fontSize = 11.sp,
            color = AppColor.TextSecondary,
            modifier = Modifier.padding(top = 2.dp)
        )

        FlowRow(
            Modifier
                .fillMaxWidth()
                .padding(top = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            source.platforms.forEach { platform ->
                Box(
                    Modifier
                        .height(18.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(AppColor.Accent.copy(alpha = 0.08f))
                        .padding(horizontal = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(platform, fontSize = 10.sp, color = AppColor.Accent)
                }
            }
            source.qualities.forEach { quality ->
                Box(
                    Modifier
                        .height(18.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(AppColor.Surface2)
                        .padding(horizontal = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(quality, fontSize = 10.sp, color = AppColor.TextSecondary)
                }
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("优先级 $priority", fontSize = 11.sp, color = AppColor.TextTertiary)
            Spacer(Modifier.width(6.dp))
            MoveButton(enabled = canUp, up = true, onClick = onUp)
            Spacer(Modifier.width(4.dp))
            MoveButton(enabled = canDown, up = false, onClick = onDown)
            Spacer(Modifier.weight(1f))
            Box(
                Modifier
                    .height(26.dp)
                    .pressClick(pressedScale = 0.92f, enabled = !source.testing, onClick = onTest)
                    .clip(RoundedCornerShape(14.dp))
                    .border(1.dp, if (source.testing) AppColor.Divider else testColor, RoundedCornerShape(14.dp))
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(testLabel, fontSize = 11.sp, color = testColor)
            }
        }
    }
}

@Composable
private fun MoveButton(enabled: Boolean, up: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(26.dp)
            .clip(CircleShape)
            .border(1.dp, AppColor.Divider, CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            if (up) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
            null,
            Modifier.size(15.dp),
            tint = if (enabled) AppColor.TextSecondary else AppColor.Divider
        )
    }
}
