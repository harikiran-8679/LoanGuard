package com.yukthi.loanguard.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/**
 * Day 11 (A): colours of every secondary (non-primary) button, from the existing theme tokens only.
 * Enabled: light teal fill, dark teal text, teal border, so it never looks disabled.
 * Disabled: no fill, faint text and a faint border.
 */
data class SecondaryButtonColors(
    val container: Color,
    val content: Color,
    val border: Color,
    val disabledContainer: Color,
    val disabledContent: Color,
    val disabledBorder: Color
)

fun secondaryButtonColorsFor(scheme: ColorScheme) = SecondaryButtonColors(
    container = scheme.primaryContainer,
    content = scheme.onPrimaryContainer,
    border = scheme.primary,
    disabledContainer = Color.Transparent,
    disabledContent = scheme.onSurface.copy(alpha = DISABLED_CONTENT_ALPHA),
    disabledBorder = scheme.onSurface.copy(alpha = DISABLED_BORDER_ALPHA)
)

const val DISABLED_CONTENT_ALPHA = 0.38f
const val DISABLED_BORDER_ALPHA = 0.12f

/** A secondary action. Same parameters as [OutlinedButton]; at least 48dp tall; text wraps. */
@Composable
fun SecondaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = RoundedCornerShape(14.dp),
    content: @Composable RowScope.() -> Unit
) {
    val c = secondaryButtonColorsFor(MaterialTheme.colorScheme)
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp),
        enabled = enabled,
        shape = shape,
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = c.container,
            contentColor = c.content,
            disabledContainerColor = c.disabledContainer,
            disabledContentColor = c.disabledContent
        ),
        border = BorderStroke(1.dp, if (enabled) c.border else c.disabledBorder),
        content = content
    )
}
