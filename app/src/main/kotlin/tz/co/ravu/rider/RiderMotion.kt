package tz.co.ravu.rider

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import tz.co.ravu.rider.designsystem.RavuColors as C

/** Fast interruptible press feedback; Compose respects Android's animator duration scale. */
@Composable
internal fun MotionSurface(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape,
    color: Color = C.White,
    border: BorderStroke? = null,
    content: @Composable () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (enabled && pressed) 0.98f else 1f,
        animationSpec = spring(dampingRatio = 0.9f, stiffness = 700f),
        label = "card press"
    )
    Surface(
        onClick = onClick, enabled = enabled, interactionSource = interaction,
        modifier = modifier.graphicsLayer { scaleX = scale; scaleY = scale },
        shape = shape, color = color, border = border, content = content
    )
}

/** Move only the current page, so outgoing booking and account effects cannot run twice. */
@Composable
internal fun Modifier.riderPageMotion(page: Any): Modifier {
    val offset = remember { Animatable(0f) }
    var previous by remember { mutableStateOf(page) }
    LaunchedEffect(page) {
        if (previous != page) {
            previous = page
            offset.snapTo(8f)
            offset.animateTo(0f, spring(dampingRatio = 1f, stiffness = 500f))
        }
    }
    return graphicsLayer { translationY = offset.value.dp.toPx() }
}
