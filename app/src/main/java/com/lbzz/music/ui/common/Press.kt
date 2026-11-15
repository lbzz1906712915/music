package com.lbzz.music.ui.common

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer

/**
 * 空指示器：点按不在元素底下铺一层高亮。
 *
 * App 的点按反馈统一交给元素自己动（见 [pressClick]），涟漪只会在深色底上糊一块浅色，
 * 看起来像"背景被点亮了"。挂在主题层一次，所有 clickable 都跟着生效。
 */
object NoRippleIndication : IndicationNodeFactory {
    private class NoopNode : Modifier.Node()

    override fun create(interactionSource: InteractionSource): DelegatableNode = NoopNode()

    override fun equals(other: Any?): Boolean = other === this

    override fun hashCode(): Int = 0
}

/**
 * 按钮式点按：按下时自己缩一下，松开弹回，不产生涟漪。
 *
 * 缩放写在 `graphicsLayer` 里并在绘制阶段读值，按下/松开不触发重组；
 * 要连背景一起缩，就把本修饰符放在 `background` / `clip` 之前。
 */
fun Modifier.pressClick(
    enabled: Boolean = true,
    pressedScale: Float = 0.9f,
    onClick: () -> Unit,
): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium),
        label = "pressScale"
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = source,
            indication = null,
            enabled = enabled,
            onClick = onClick
        )
}
