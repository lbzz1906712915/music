package com.lbzz.music.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 歌曲行右侧的竖排三点菜单：点一下在按钮左边弹出紧凑小菜单，目前只有「插入播放」。
 * 菜单右边缘贴住按钮左边缘、纵向和按钮居中对齐，不会掉到下一行。
 */
@Composable
fun TrackMenuButton(
    onInsertNext: () -> Unit,
    tint: Color = Color.White.copy(alpha = 0.4f),
    modifier: Modifier = Modifier,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Box(modifier) {
        Box(
            Modifier
                .size(28.dp)
                .clip(CircleShape)
                .pressClick { menuOpen = true },
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.MoreVert, "更多", Modifier.size(18.dp), tint = tint)
        }
        // 菜单右边缘对齐按钮左边缘（往左展开），纵向和按钮居中对齐，不再掉到行下面。
        DropdownMenu(
            expanded = menuOpen,
            onDismissRequest = { menuOpen = false },
            modifier = Modifier.width(104.dp),
            offset = DpOffset((-104).dp, (-40).dp),
            shape = RoundedCornerShape(10.dp),
            containerColor = Color(0xFF1E1E24),
            tonalElevation = 0.dp,
            shadowElevation = 6.dp
        ) {
            Text(
                "插入播放",
                fontSize = 13.sp,
                color = Color.White,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        menuOpen = false
                        onInsertNext()
                    }
                    .padding(horizontal = 14.dp, vertical = 9.dp)
            )
        }
    }
}
