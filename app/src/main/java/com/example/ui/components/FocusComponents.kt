package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import com.example.ui.theme.FocusBrightGreen
import com.example.ui.theme.FocusGreenLight

/**
 * Returns the high-contrast bright green TV focus ring color (`#00E676` on dark surfaces)
 * aligned with the `@vseetrakr` style kit.
 */
@Composable
fun tvFocusYellow(): Color {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    return if (isDark) FocusBrightGreen else FocusGreenLight
}

/**
 * Exact-shape, zero-shift TV focus outline: draws a crisp high-contrast bright green (`#00E676`)
 * outline strictly matching the focused item's exact shape, corner radius, and bounds without
 * scaling overflow, clipping, or layout shift during D-pad navigation.
 */
fun Modifier.tvSelectionOutline(
    selected: Boolean = false,
    shape: Shape = RoundedCornerShape(12.dp),
    focusedStrokeWidth: Dp = 2.5.dp,
    selectedStrokeWidth: Dp = 2.dp,
    observeChildFocus: Boolean = true,
    focusScale: Float = 1.0f
): Modifier = composed {
    var isFocused by remember { mutableStateOf(false) }
    val focusRingColor = tvFocusYellow()
    val targetColor = if (isFocused) focusRingColor else Color.Transparent
    val animatedColor by animateColorAsState(
        targetValue = targetColor,
        animationSpec = tween(durationMillis = 110),
        label = "tvSelectionOutlineColor"
    )
    val animatedScale by animateFloatAsState(
        targetValue = if (isFocused) focusScale else 1.0f,
        animationSpec = tween(durationMillis = 110),
        label = "tvSelectionOutlineScale"
    )

    this
        .zIndex(if (isFocused) 2f else 0f)
        .onFocusChanged { state ->
            isFocused = if (observeChildFocus) state.hasFocus else state.isFocused
        }
        .then(
            if (focusScale != 1.0f || animatedScale != 1.0f) {
                Modifier.graphicsLayer {
                    scaleX = animatedScale
                    scaleY = animatedScale
                }
            } else {
                Modifier
            }
        )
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
 * Exact-shape explicit TV focus outline for cards and chips using a shared MutableInteractionSource.
 * Draws a crisp bright green (`#00E676`) outline matching the item's exact shape, corner radius,
 * and size with zero layout shift or clipping. Any `focusScale` animation is applied uniformly
 * to both the control and its focus outline.
 */
fun Modifier.tvFocusBorderOverlay(
    focused: Boolean,
    selected: Boolean = false,
    shape: Shape = RoundedCornerShape(14.dp),
    focusedStrokeWidth: Dp = 2.5.dp,
    selectedStrokeWidth: Dp = 2.dp,
    focusScale: Float = 1.0f
): Modifier = composed {
    val focusRingColor = tvFocusYellow()
    val targetColor = if (focused) focusRingColor else Color.Transparent
    val animatedColor by animateColorAsState(
        targetValue = targetColor,
        animationSpec = tween(durationMillis = 110),
        label = "tvFocusBorderOverlayColor"
    )
    val animatedScale by animateFloatAsState(
        targetValue = if (focused) focusScale else 1.0f,
        animationSpec = tween(durationMillis = 110),
        label = "tvFocusBorderOverlayScale"
    )

    this
        .zIndex(if (focused) 2f else 0f)
        .then(
            if (focusScale != 1.0f || animatedScale != 1.0f) {
                Modifier.graphicsLayer {
                    scaleX = animatedScale
                    scaleY = animatedScale
                }
            } else {
                Modifier
            }
        )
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
 * Exact-shape TV pill chip built directly on Material 3 [Surface] without FilterChip's invisible
 * 48dp touch-target padding wrapper, ensuring focus highlights always match the chip's visible
 * size and shape 1:1 with zero label clipping or seepage.
 */
@Composable
fun TvSelectableChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = RoundedCornerShape(18.dp),
    minHeight: Dp = 36.dp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
    selectedContainerColor: Color = MaterialTheme.colorScheme.primary,
    selectedContentColor: Color = MaterialTheme.colorScheme.onPrimary,
    unselectedContainerColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    unselectedContentColor: Color = MaterialTheme.colorScheme.onSurface,
    selectedBorderColor: Color = selectedContainerColor,
    unselectedBorderColor: Color = MaterialTheme.colorScheme.outline.copy(alpha = 0.7f),
    leadingIcon: (@Composable RowScope.() -> Unit)? = null,
    trailingContent: (@Composable RowScope.() -> Unit)? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val containerColor = when {
        !enabled -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        selected -> selectedContainerColor
        else -> unselectedContainerColor
    }
    val contentColor = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
        selected -> selectedContentColor
        else -> unselectedContentColor
    }
    val borderColor = when {
        isFocused -> Color.Transparent // Focus overlay draws crisp 2dp white ring on exact bounds
        !enabled -> MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
        selected -> selectedBorderColor
        else -> unselectedBorderColor
    }

    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        Surface(
            onClick = onClick,
            enabled = enabled,
            interactionSource = interactionSource,
            shape = shape,
            color = containerColor,
            contentColor = contentColor,
            border = BorderStroke(1.dp, borderColor),
            modifier = modifier
                .defaultMinSize(minHeight = minHeight)
                .tvFocusBorderOverlay(
                    focused = isFocused,
                    selected = selected,
                    shape = shape,
                    focusScale = 1.0f
                )
        ) {
            Row(
                modifier = Modifier.padding(contentPadding),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (leadingIcon != null) {
                    leadingIcon()
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (selected || isFocused) FontWeight.Bold else FontWeight.SemiBold,
                    color = contentColor,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
                if (trailingContent != null) {
                    trailingContent()
                }
            }
        }
    }
}

