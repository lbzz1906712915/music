package com.lbzz.music.ui.source

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lbzz.guard.components.EmptyHint
import com.lbzz.guard.components.FathomBreakpoint
import com.lbzz.guard.components.FathomButton
import com.lbzz.guard.components.FathomButtonSize
import com.lbzz.guard.components.FathomButtonTone
import com.lbzz.guard.components.FathomCard
import com.lbzz.guard.components.FathomChip
import com.lbzz.guard.components.FathomChipShape
import com.lbzz.guard.components.FathomChipTone
import com.lbzz.guard.components.FathomColors
import com.lbzz.guard.components.FathomGridSlot
import com.lbzz.guard.components.FathomReorderGrid
import com.lbzz.guard.components.FathomSpace
import com.lbzz.guard.components.FathomToggleSwitch
import com.lbzz.music.data.AppState
import com.lbzz.music.data.AudioSource
import com.lbzz.music.source.SourceLibrary
import com.lbzz.music.ui.common.pressClick
import com.lbzz.music.ui.theme.AppColor
import kotlinx.coroutines.launch

/**
 * 音源库（含音源管理，2026-11-21 合并）：已导入的音源收在上方折叠栏里，
 * 展开即可长按拖动排序、开关、移除；下方是全量清单，点「导入」才下载脚本。
 *
 * 本页不放任何说明性文字：只留标题、状态胶囊与按钮。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SourceLibraryPage(state: AppState) {
    val scope = rememberCoroutineScope()
    val catalog = state.libraryCatalog
    val entries = state.libraryEntries
    var installedOpen by remember { mutableStateOf(true) }
    var editing by remember { mutableStateOf(false) }
    // 可选/部分可用/失效三组的开合：默认展开「可用」，另两组默认收起
    var openGroups by remember { mutableStateOf(mapOf("available" to true)) }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = FathomSpace.pageEdge)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(FathomSpace.huge + FathomSpace.xl),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(FathomSpace.huge)
                    .pressClick(pressedScale = 0.9f) { state.closeLibrary() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Filled.Close,
                    "关闭",
                    Modifier.size(FathomSpace.xxl),
                    tint = FathomColors.Muted
                )
            }
            Spacer(Modifier.width(FathomSpace.sm))
            Text(
                "音源库",
                style = MaterialTheme.typography.headlineSmall,
                color = FathomColors.White,
                modifier = Modifier.weight(1f)
            )
            FathomButton(
                text = if (state.libraryRefreshing) "刷新中" else "刷新检测",
                onClick = { scope.launch { state.refreshLibrary() } },
                size = FathomButtonSize.Small,
                tone = FathomButtonTone.Transparent,
                enabled = !state.libraryRefreshing
            )
        }

        // 引擎跑不起来的脚本（多半是下载只拿到半个文件，解析就报语法错）。
        // 不静默：用户能自己卸载重装解决。
        if (state.scriptIssues.isNotEmpty()) {
            Column(Modifier.fillMaxWidth().padding(bottom = FathomSpace.sm)) {
                state.scriptIssues.entries.take(3).forEach { (id, msg) ->
                    val raw = id.removePrefix("lib_")
                    val name = entries.firstOrNull { it.id == raw }?.title
                        ?: state.sources.firstOrNull { it.id == id }?.name
                        ?: raw
                    Text(
                        "$name 跑不起来：$msg",
                        style = MaterialTheme.typography.labelSmall,
                        color = AppColor.Warn,
                        modifier = Modifier.padding(bottom = 2.dp)
                    )
                }
                Text(
                    "卸载后重新安装这个音源即可（上次下载只拿到半个脚本）",
                    style = MaterialTheme.typography.labelSmall,
                    color = FathomColors.Muted
                )
            }
        }

        if (entries.isEmpty() && state.sources.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                EmptyHint(if (catalog == null) "清单还没载入" else "没有音源")
            }
            return
        }

        val groups = listOf(
            Triple("available", "可用", entries.filter { it.status == "available" }),
            Triple("partial", "部分可用", entries.filter { it.status == "partial" }),
            Triple("broken", "失效", entries.filter { it.status != "available" && it.status != "partial" })
        ).filter { it.third.isNotEmpty() }

        BoxWithConstraints(Modifier.fillMaxSize()) {
            val columns = when {
                maxWidth >= FathomBreakpoint.threeColumn -> 3
                maxWidth >= FathomBreakpoint.tablet -> 2
                else -> 1
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = FathomSpace.sm, bottom = FathomSpace.xxl),
                horizontalArrangement = Arrangement.spacedBy(FathomSpace.md),
                // 折叠栏和它展开的卡片、卡片与卡片都是同一组的上下相邻元素，
                // 统一取组内间距，避免折叠栏和第一条贴在一起
                verticalArrangement = Arrangement.spacedBy(FathomSpace.groupGap)
            ) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "installed") {
                    InstalledFold(
                        state = state,
                        expanded = installedOpen,
                        editing = editing,
                        onToggle = {
                            installedOpen = !installedOpen
                            if (!installedOpen) editing = false
                        },
                        onEditingChange = { editing = it },
                    )
                }
                groups.forEach { (key, label, group) ->
                    val open = openGroups[key] == true
                    item(span = { GridItemSpan(maxLineSpan) }, key = "fold_$key") {
                        GroupFold(
                            label = label,
                            count = group.size,
                            expanded = open,
                            onToggle = { openGroups = openGroups + (key to !open) }
                        )
                    }
                    if (open) {
                        items(group, key = { it.id }) { entry ->
                            LibraryCard(
                                entry = entry,
                                installed = entry.id in state.libraryInstalled,
                                busy = state.libraryBusy == entry.id,
                                actionsEnabled = !editing,
                                onInstall = { scope.launch { state.installLibrarySource(entry) } },
                                onRemove = { state.removeLibrarySource(entry.id) }
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 分组折叠栏：标题行写「可用 N」，点一下展开或收起这一组。
 * 用组件库的 FathomCard + 箭头旋转，形状与已导入那条折叠栏保持一致。
 */
@Composable
private fun GroupFold(
    label: String,
    count: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    FathomCard(onClick = onToggle) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = FathomSpace.lg, vertical = FathomSpace.sm + FathomSpace.xxs),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                label,
                style = MaterialTheme.typography.titleSmall,
                color = FathomColors.White,
                modifier = Modifier.weight(1f)
            )
            FathomChip(
                text = "$count",
                tone = FathomChipTone.Neutral,
                shape = FathomChipShape.Row,
                padH = 6.dp,
                padV = 0.dp
            )
            Spacer(Modifier.width(FathomSpace.xs))
            Icon(
                Icons.Filled.KeyboardArrowDown,
                if (expanded) "收起" else "展开",
                Modifier
                    .size(FathomSpace.lg)
                    .rotate(if (expanded) 180f else 0f),
                tint = FathomColors.Muted
            )
        }
    }
}

/**
 * 已导入音源折叠栏：标题行只写「已导入音源 N」，展开后是单个列表，
 * 长按任意一行进编辑态，随后拖动即换序（顺序落盘，重启照旧）。
 */
@Composable
private fun InstalledFold(
    state: AppState,
    expanded: Boolean,
    editing: Boolean,
    onToggle: () -> Unit,
    onEditingChange: (Boolean) -> Unit,
) {
    val installed = state.sources
    Column(Modifier.fillMaxWidth().animateContentSize()) {
        // 标题行与下面三组折叠栏同形（同一张卡、同一种标题档位与箭头），
        // 只是编辑态多一个「完成」按钮
        FathomCard(onClick = onToggle) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = FathomSpace.lg, vertical = FathomSpace.sm + FathomSpace.xxs),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "已导入音源",
                    style = MaterialTheme.typography.titleSmall,
                    color = FathomColors.White,
                    modifier = Modifier.weight(1f)
                )
                FathomChip(
                    text = "${installed.size}",
                    tone = FathomChipTone.Neutral,
                    shape = FathomChipShape.Row,
                    padH = 6.dp,
                    padV = 0.dp
                )
                Spacer(Modifier.width(FathomSpace.xs))
                if (editing) {
                    FathomButton(
                        text = "完成",
                        onClick = { onEditingChange(false) },
                        size = FathomButtonSize.Small,
                        tone = FathomButtonTone.Transparent
                    )
                }
                Icon(
                    Icons.Filled.KeyboardArrowDown,
                    if (expanded) "收起" else "展开",
                    Modifier
                        .size(FathomSpace.lg)
                        .rotate(if (expanded) 180f else 0f),
                    tint = FathomColors.Muted
                )
            }
        }

        if (expanded) {
            if (installed.isEmpty()) {
                EmptyHint(
                    "还没有导入音源",
                    Modifier.padding(top = FathomSpace.groupGap, bottom = FathomSpace.sm)
                )
            } else {
                // 折叠栏和它展开的列表是一组的上下两截：顶部留组内间距，
                // 不收在标题卡里，避免列表第一条贴着卡的下边框
                FathomReorderGrid(
                    slots = installed.map { FathomGridSlot(it.id) },
                    editing = editing,
                    onEditingChange = onEditingChange,
                    onSlotsChange = { slots -> state.reorderSources(slots.map { it.id }) },
                    columns = 1,
                    modifier = Modifier.padding(top = FathomSpace.groupGap, bottom = FathomSpace.md),
                ) { id ->
                    val source = state.sources.firstOrNull { it.id == id }
                    if (source != null) {
                        InstalledCard(
                            state = state,
                            source = source,
                            actionsEnabled = !editing,
                        )
                    }
                }
            }
        }
    }
}

/** 一条已导入音源：名称 + 实测胶囊 + 开关 + 移除，动作全贴右。 */
@Composable
private fun InstalledCard(
    state: AppState,
    source: AudioSource,
    actionsEnabled: Boolean,
) {
    val scope = rememberCoroutineScope()
    val entryId = source.id.removePrefix("lib_")
    FathomCard {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = FathomSpace.lg, vertical = FathomSpace.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                source.name,
                style = MaterialTheme.typography.bodyMedium,
                color = FathomColors.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(FathomSpace.sm))
            FathomChip(
                text = when {
                    source.testing -> "测试中"
                    source.testResult == true -> "可用"
                    source.testResult == false -> "失败"
                    else -> "测试"
                },
                tone = when {
                    source.testing -> FathomChipTone.Neutral
                    source.testResult == true -> FathomChipTone.Green
                    source.testResult == false -> FathomChipTone.Red
                    else -> FathomChipTone.Neutral
                },
                shape = FathomChipShape.Row,
                onClick = if (actionsEnabled) {
                    { scope.launch { state.testSource(source.id) } }
                } else {
                    null
                }
            )
            Spacer(Modifier.width(FathomSpace.sm))
            FathomToggleSwitch(
                checked = source.enabled,
                onCheckedChange = if (actionsEnabled) {
                    { state.toggleSource(source.id) }
                } else {
                    null
                }
            )
            FathomButton(
                text = "移除",
                onClick = { state.removeLibrarySource(entryId) },
                size = FathomButtonSize.Small,
                tone = FathomButtonTone.Transparent,
                enabled = actionsEnabled
            )
        }
    }
}

/**
 * 清单里的一条：名称（weight 撑开）+ 右端「已导入 / 移除 / 导入」，
 * 第二行只放渠道实测胶囊。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LibraryCard(
    entry: SourceLibrary.Entry,
    installed: Boolean,
    busy: Boolean,
    actionsEnabled: Boolean,
    onInstall: () -> Unit,
    onRemove: () -> Unit,
) {
    val platforms = entry.platforms.filter { it.declared }
    FathomCard {
        Column(Modifier.padding(horizontal = FathomSpace.lg, vertical = FathomSpace.sm)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    entry.title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = FathomColors.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(FathomSpace.sm))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (installed) {
                        FathomChip(
                            text = "已导入",
                            tone = FathomChipTone.Green,
                            shape = FathomChipShape.Row,
                            padH = 6.dp,
                            padV = 0.dp
                        )
                        Spacer(Modifier.width(FathomSpace.xs))
                        FathomButton(
                            text = "移除",
                            onClick = onRemove,
                            size = FathomButtonSize.Small,
                            tone = FathomButtonTone.Transparent,
                            enabled = actionsEnabled
                        )
                    }
                    FathomButton(
                        text = when {
                            busy -> "导入中"
                            installed -> "重新导入"
                            else -> "导入"
                        },
                        onClick = onInstall,
                        size = FathomButtonSize.Small,
                        tone = if (installed) FathomButtonTone.Transparent else FathomButtonTone.Secondary,
                        enabled = !busy && actionsEnabled
                    )
                }
            }

            if (platforms.isNotEmpty()) {
                FlowRow(
                    Modifier.padding(top = FathomSpace.xxs),
                    horizontalArrangement = Arrangement.spacedBy(FathomSpace.xxs),
                    verticalArrangement = Arrangement.spacedBy(FathomSpace.xxs)
                ) {
                    platforms.forEach { platform ->
                        FathomChip(
                            text = platform.name,
                            tone = if (platform.ok) FathomChipTone.Green else FathomChipTone.Red,
                            shape = FathomChipShape.Row,
                            padH = 5.dp,
                            padV = 0.dp
                        )
                    }
                }
            }
        }
    }
}
