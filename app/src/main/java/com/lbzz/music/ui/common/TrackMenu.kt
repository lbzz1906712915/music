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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.lbzz.guard.components.FathomButtonShape
import com.lbzz.guard.components.FathomIconButtonSlot
import com.lbzz.guard.components.FathomMenu
import com.lbzz.guard.components.FathomMenuAlign
import com.lbzz.guard.components.FathomMenuSide
import com.lbzz.guard.components.FathomMenuItem

/**
 * 歌曲行右侧的竖排三点菜单：点一下在按钮边上弹出紧凑小菜单。
 *
 * 浮层本身走组件库的 [FathomMenu]（行高、宽度、进出场、越界夹回都在里面），
 * 这里只留触发钮与菜单项；别处再要文字菜单直接调 FathomMenu，不要再手搭 Popup。
 *
 * 菜单**不糊周围**：它只是小小一条，糊掉一整片会让用户看不清自己正在操作哪一行。
 */
@Composable
fun TrackMenuButton(
    onInsertNext: () -> Unit,
    liked: Boolean = false,
    onToggleLike: (() -> Unit)? = null,
    tint: Color = Color.White.copy(alpha = 0.4f),
    modifier: Modifier = Modifier,
) {
    var menuOpen by remember { mutableStateOf(false) }
    FathomMenu(
        open = menuOpen,
        onDismiss = { menuOpen = false },
        items = listOfNotNull(
            onToggleLike?.let { toggle ->
                FathomMenuItem(
                    label = if (liked) "已收藏" else "收藏",
                    selected = liked,
                ) {
                    menuOpen = false
                    toggle()
                }
            },
            FathomMenuItem("插入播放") {
                menuOpen = false
                onInsertNext()
            },
        ),
        // 触发钮贴着屏幕右侧，菜单往左上贴：右沿对齐、向下不长出屏幕（越界由组件自己夹回）
        side = FathomMenuSide.Below,
        align = FathomMenuAlign.End,
        blurBehind = false,
        modifier = modifier,
    ) {
        FathomIconButtonSlot(
            contentDescription = "更多",
            onClick = { menuOpen = !menuOpen },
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
}
