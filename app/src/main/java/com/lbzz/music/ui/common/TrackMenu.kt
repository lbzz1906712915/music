package com.lbzz.music.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties

/** 菜单底盘色：比播放器底再亮一档，压在深色行上能分出层次。 */
private val MenuContainer = Color(0xFF1E1E24)

/** 菜单与三点钮之间的间距。 */
private val MenuGap = 6.dp

/** 圆角与行高：紧凑档，行高只占按钮高度的一档半。 */
private val MenuCorner = 8.dp
private val MenuItemHeight = 30.dp

/** 行内左右留白：四字标签加两侧 12dp 就是自然宽度，不再写死整块宽度。 */
private val MenuEdge = 12.dp

/** 进出场参数与方寸同档：位移用弹簧、收起只淡出，跑完再摘浮层。 */
private val MenuEnter = spring<Float>(dampingRatio = 0.86f, stiffness = 620f)
private const val MenuExitMs = 140

/**
 * 歌曲行右侧的竖排三点菜单：点一下在按钮**左边**弹出紧凑小菜单，目前只有「插入播放」。
 *
 * 触发钮贴着屏幕右侧，所以菜单往左展开：右边缘贴按钮左边缘、纵向与按钮居中对齐，
 * 越界时贴屏幕边。宽度按最长一条文字自然收窄（约 72dp），不再占一块 104dp 的板。
 * 浮层不进布局，点外面或点任一条收起；按钮周围靠投影分层，不描边。
 */
@Composable
fun TrackMenuButton(
    onInsertNext: () -> Unit,
    tint: Color = Color.White.copy(alpha = 0.4f),
    modifier: Modifier = Modifier,
) {
    var menuOpen by remember { mutableStateOf(false) }
    // 收起要先把动画跑完再摘 Popup，不能瞬间消失
    var mounted by remember { mutableStateOf(false) }
    val reveal = remember { Animatable(0f) }
    val gapPx = with(LocalDensity.current) { MenuGap.roundToPx() }

    LaunchedEffect(menuOpen) {
        if (menuOpen) {
            mounted = true
            reveal.animateTo(1f, MenuEnter)
        } else if (mounted) {
            reveal.animateTo(0f, tween(durationMillis = MenuExitMs))
            mounted = false
        }
    }

    Box(modifier) {
        Box(
            Modifier
                .size(28.dp)
                .clip(CircleShape)
                .pressClick { menuOpen = !menuOpen },
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.MoreVert, "更多", Modifier.size(18.dp), tint = tint)
        }
        if (mounted) {
            Popup(
                popupPositionProvider = remember(gapPx) { LeftOfAnchorPositionProvider(gapPx) },
                onDismissRequest = { menuOpen = false },
                properties = PopupProperties(focusable = true),
            ) {
                // 从按钮那一侧长出来：位移＋缩放＋淡入共用一个进度，收起只淡出
                Column(
                    Modifier
                        .graphicsLayer {
                            alpha = reveal.value
                            val grow = 0.94f + 0.06f * reveal.value
                            scaleX = grow
                            scaleY = grow
                            translationX = (1f - reveal.value) * 6.dp.toPx()
                            transformOrigin = TransformOrigin(1f, 0.5f)
                        }
                        .shadow(4.dp, RoundedCornerShape(MenuCorner))
                        .clip(RoundedCornerShape(MenuCorner))
                        .background(MenuContainer),
                ) {
                    MenuItem("插入播放") {
                        menuOpen = false
                        onInsertNext()
                    }
                }
            }
        }
    }
}

/** 菜单里的一条：行高 30dp、左右留白 12dp，文字 12sp，宽度跟着文字走。 */
@Composable
private fun MenuItem(label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .height(MenuItemHeight)
            .clickable(onClick = onClick)
            .padding(horizontal = MenuEdge),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = Color.White,
            maxLines = 1,
        )
    }
}

/**
 * 摆在锚点左侧：菜单右边缘贴锚点左边缘再留 [gapPx]，纵向与锚点居中对齐。
 *
 * 锚点靠近屏幕右边也照样成立——x 越界会被夹回可视区，菜单不会跑到屏幕外。
 */
private class LeftOfAnchorPositionProvider(private val gapPx: Int) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val x = (anchorBounds.left - popupContentSize.width - gapPx)
            .coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
        val y = (anchorBounds.top + anchorBounds.height / 2 - popupContentSize.height / 2)
            .coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0))
        return IntOffset(x, y)
    }
}
