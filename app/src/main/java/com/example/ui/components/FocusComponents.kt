package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.FocusYellowDark
import com.example.ui.theme.FocusYellowLight

/**
 * Returns the high-visibility yellow outline color appropriate for the active theme.
 */
@Composable
fun tvFocusYellow(): Color {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    return if (isDark) FocusYellowDark else FocusYellowLight
}

/**
 * Draws a crisp, zero-layout-shift high-visibility yellow outline ONLY when this composable
 * holds active D-pad/keyboard focus (unfocused selected items rely on Material 3's native
 * selected container/indicator so the yellow outline uniquely pinpoints the live focus cursor).
 */
fun Modifier.tvSelectionOutline(
    selected: Boolean = false,
    shape: Shape = RoundedCornerShape(12.dp),
    focusedStrokeWidth: Dp = 3.dp,
    selectedStrokeWidth: Dp = 2.dp,
    observeChildFocus: Boolean = true
): Modifier = composed {
    var isFocused by remember { mutableStateOf(false) }
    val focusYellow = tvFocusYellow()
    val targetColor = if (isFocused) focusYellow else Color.Transparent
    val animatedColor by animateColorAsState(
        targetValue = targetColor,
        animationSpec = tween(durationMillis = 110),
        label = "tvSelectionOutlineColor"
    )

    this
        .onFocusChanged { state ->
            isFocused = if (observeChildFocus) state.hasFocus else state.isFocused
        }
        .drawWithContent {
            drawContent()
            if (animatedColor.alpha > 0.01f) {
                val strokePx = focusedStrokeWidth.toPx()
                val halfStroke = strokePx / 2f
                inset(halfStroke) {
                    val outline = shape.createOutline(size, layoutDirection, this)
                    drawOutline(
                        outline = outline,
                        color = animatedColor,
                        style = Stroke(width = strokePx)
                    )
                }
            }
        }
}

/**
 * Draws a crisp yellow outline ONLY when explicitly focused (for cards using a shared
 * MutableInteractionSource so parent card focus never collides with inner action buttons).
 */
fun Modifier.tvFocusBorderOverlay(
    focused: Boolean,
    selected: Boolean = false,
    shape: Shape = RoundedCornerShape(16.dp),
    focusedStrokeWidth: Dp = 3.dp,
    selectedStrokeWidth: Dp = 2.dp
): Modifier = composed {
    val focusYellow = tvFocusYellow()
    val targetColor = if (focused) focusYellow else Color.Transparent
    val animatedColor by animateColorAsState(
        targetValue = targetColor,
        animationSpec = tween(durationMillis = 110),
        label = "tvFocusBorderOverlayColor"
    )

    this.drawWithContent {
        drawContent()
        if (animatedColor.alpha > 0.01f) {
            val strokePx = focusedStrokeWidth.toPx()
            val halfStroke = strokePx / 2f
            inset(halfStroke) {
                val outline = shape.createOutline(size, layoutDirection, this)
                drawOutline(
                    outline = outline,
                    color = animatedColor,
                    style = Stroke(width = strokePx)
                )
            }
        }
    }
}
