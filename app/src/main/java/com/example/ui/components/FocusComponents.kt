package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.ui.theme.FocusWhite
import com.example.ui.theme.FocusYellowLight

/**
 * Returns the crisp high-contrast TV focus ring color (Color.White in dark charcoal theme).
 */
@Composable
fun tvFocusYellow(): Color {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    return if (isDark) FocusWhite else FocusYellowLight
}

/**
 * Zero-jitter TV focus ring: draws a crisp 2.dp Color.White outer ring via drawWithContent
 * and applies a smooth GPU-only graphicsLayer scale (1.0f -> 1.05f) without ever mutating
 * padding or layout border width so rows never shift or jitter during D-pad navigation.
 */
fun Modifier.tvSelectionOutline(
    selected: Boolean = false,
    shape: Shape = RoundedCornerShape(12.dp),
    focusedStrokeWidth: Dp = 2.dp,
    selectedStrokeWidth: Dp = 2.dp,
    observeChildFocus: Boolean = true,
    focusScale: Float = 1.05f
): Modifier = composed {
    var isFocused by remember { mutableStateOf(false) }
    val focusRingColor = tvFocusYellow()
    val targetColor = if (isFocused) focusRingColor else Color.Transparent
    val animatedColor by animateColorAsState(
        targetValue = targetColor,
        animationSpec = tween(durationMillis = 120),
        label = "tvSelectionOutlineColor"
    )
    val animatedScale by animateFloatAsState(
        targetValue = if (isFocused) focusScale else 1.0f,
        animationSpec = tween(durationMillis = 140),
        label = "tvSelectionOutlineScale"
    )

    this
        .zIndex(if (isFocused) 1f else 0f)
        .graphicsLayer {
            scaleX = animatedScale
            scaleY = animatedScale
        }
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
 * Zero-jitter explicit TV focus ring for cards using a shared MutableInteractionSource.
 * Uses a crisp 2.dp Color.White ring and smooth 1.0f -> 1.05f graphicsLayer scale.
 */
fun Modifier.tvFocusBorderOverlay(
    focused: Boolean,
    selected: Boolean = false,
    shape: Shape = RoundedCornerShape(14.dp),
    focusedStrokeWidth: Dp = 2.dp,
    selectedStrokeWidth: Dp = 2.dp,
    focusScale: Float = 1.05f
): Modifier = composed {
    val focusRingColor = tvFocusYellow()
    val targetColor = if (focused) focusRingColor else Color.Transparent
    val animatedColor by animateColorAsState(
        targetValue = targetColor,
        animationSpec = tween(durationMillis = 120),
        label = "tvFocusBorderOverlayColor"
    )
    val animatedScale by animateFloatAsState(
        targetValue = if (focused) focusScale else 1.0f,
        animationSpec = tween(durationMillis = 140),
        label = "tvFocusBorderOverlayScale"
    )

    this
        .zIndex(if (focused) 1f else 0f)
        .graphicsLayer {
            scaleX = animatedScale
            scaleY = animatedScale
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
