package com.lbzz.music.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.lbzz.guard.components.FathomButtonShape
import com.lbzz.guard.components.FathomIconButtonSlot
import com.lbzz.guard.components.FathomMenu
import com.lbzz.guard.components.FathomMenuAlign
import com.lbzz.guard.components.FathomMenuSide
import com.lbzz.guard.components.FathomMenuItem
import com.lbzz.guard.components.LocalFathomGlassMenu
import com.lbzz.music.data.Track

/**
 * 歌曲行右侧的三点选项菜单：点一下在按钮边上弹出紧凑小面板。
 *
 * 面板走组件库的玻璃选项面板（[LocalFathomGlassMenu] + `FathomGlassMenuHost`）：
 * 它画在页面层，玻璃只糊面板底下那一块，不会把正在看的那一行整片模糊
 * （2026-12-11 用户定）。页面根没挂 host 时退回 Popup 版 [FathomMenu]。
 *
 * 行高、宽度、选中样式两种菜单共用组件库那一套，观感一致。
 */
@Composable
fun TrackMenuButton(
    onInsertNext: () -> Unit,
    liked: Boolean = false,
    onToggleLike: (() -> Unit)? = null,
    /** 传了就在菜单里加一条「重置」，清掉缓存重新拉取音源。 */
    onReset: (() -> Unit)? = null,
    /** 传了这首歌就在菜单里加一条「分享」，分享出去的是网易云链接。 */
    track: Track? = null,
    tint: Color = Color.White.copy(alpha = 0.4f),
    modifier: Modifier = Modifier,
) {
    val pane = LocalFathomGlassMenu.current
    val context = LocalContext.current
    val items = listOfNotNull(
        onToggleLike?.let { toggle ->
            FathomMenuItem(
                label = if (liked) "已收藏" else "收藏",
                selected = liked,
            ) { toggle() }
        },
        FathomMenuItem("插入播放") { onInsertNext() },
        onReset?.let { reset ->
            FathomMenuItem("重置") { reset() }
        },
        track?.let { song ->
            FathomMenuItem("分享") { shareNeteaseSong(context, song) }
        },
    )
    var anchor by remember { mutableStateOf(Rect.Zero) }
    var menuOpen by remember { mutableStateOf(false) }
    val openMenu: () -> Unit = {
        if (pane != null) {
            // 触发钮贴着屏幕右侧，面板往左上贴：右沿对齐、向下不长出屏幕（越界由组件自己夹回）
            pane.show(items, anchor, side = FathomMenuSide.Below, align = FathomMenuAlign.End)
        } else {
            menuOpen = !menuOpen
        }
    }

    if (pane != null) {
        Box(
            modifier.onGloballyPositioned { anchor = it.boundsInWindow() },
        ) {
            TrackMenuIcon(tint = tint, onClick = openMenu)
        }
    } else {
        FathomMenu(
            open = menuOpen,
            onDismiss = { menuOpen = false },
            items = items,
            side = FathomMenuSide.Below,
            align = FathomMenuAlign.End,
            modifier = modifier,
        ) {
            TrackMenuIcon(tint = tint, onClick = openMenu)
        }
    }
}

/** 三点钮本体：两种面板共用同一颗，尺寸与按下反馈不各写一份。 */
@Composable
private fun TrackMenuIcon(tint: Color, onClick: () -> Unit) {
    FathomIconButtonSlot(
        contentDescription = "更多",
        onClick = onClick,
        edge = 28.dp,
        shape = FathomButtonShape.Circle,
        background = Color.Transparent,
        tint = tint,
    ) { edgeTint, iconEdge ->
        Box(Modifier.size(iconEdge), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.MoreVert, null, Modifier.size(18.dp), tint = edgeTint)
        }
    }
}
