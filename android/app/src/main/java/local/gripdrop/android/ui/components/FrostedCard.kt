package local.gripdrop.android.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import local.gripdrop.android.ui.theme.LocalGripDropTokens

@Composable
fun FrostedGlassBox(
    modifier: Modifier = Modifier,
    shape: Shape? = null,
    backgroundColor: Color? = null,
    borderColor: Color? = null,
    borderWidth: Dp = 1.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val tokens = LocalGripDropTokens.current
    val resolvedShape = shape ?: RoundedCornerShape(tokens.cardRadius)
    val resolvedBg = backgroundColor ?: tokens.surface
    val resolvedBorder = borderColor ?: tokens.border

    Box(
        modifier = modifier
            .clip(resolvedShape)
            .background(resolvedBg)
            .border(BorderStroke(borderWidth, resolvedBorder), shape = resolvedShape)
            .padding(16.dp),
        content = content
    )
}
