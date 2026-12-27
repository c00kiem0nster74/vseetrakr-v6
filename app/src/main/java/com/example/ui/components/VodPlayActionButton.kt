package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ember.PlayTarget
import com.example.ember.ui.UnscaledChipScope

/**
 * Single resolved Play action control shared across episode rows, compact lists, hero/action bars,
 * and detail overlays.
 *
 * - When [playTarget] is [PlayTarget.HEAT_VOD] or [PlayTarget.VOD_ULTRA], renders an actionable,
 *   D-pad focusable Play control with exact-shape [tvFocusBorderOverlay] highlight that routes
 *   clicks through [onPlay].
 * - When [playTarget] is [PlayTarget.UNAVAILABLE], renders a muted, strictly non-focusable
 *   `UNAVAILABLE` state (no Play icon, no focus highlight, skipped cleanly by D-pad traversal).
 */
@Composable
fun VodPlayActionButton(
    playTarget: PlayTarget,
    onPlay: (PlayTarget) -> Unit,
    modifier: Modifier = Modifier,
    label: String = "Play",
    compact: Boolean = false,
    unavailableLabel: String = "UNAVAILABLE",
    testTag: String? = null,
    contentDescriptionOverride: String? = null,
    focusRequester: FocusRequester? = null,
    height: Dp = if (compact) 36.dp else 44.dp
) {
    val taggedModifier = if (!testTag.isNullOrBlank()) {
        modifier.testTag(testTag)
    } else {
        modifier
    }

    if (playTarget == PlayTarget.UNAVAILABLE) {
        val unavailableShape: Shape = RoundedCornerShape(if (compact) 14.dp else 22.dp)
        UnscaledChipScope {
            Surface(
                shape = unavailableShape,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                modifier = taggedModifier
                    .height(height)
                    .focusProperties { canFocus = false }
                    .focusable(enabled = false)
                    .semantics(mergeDescendants = true) {
                        disabled()
                        contentDescription = contentDescriptionOverride ?: unavailableLabel
                    }
            ) {
                Box(
                    modifier = Modifier.padding(
                        horizontal = if (compact) 10.dp else 16.dp,
                        vertical = if (compact) 4.dp else 6.dp
                    ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = unavailableLabel,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = if (compact) 10.sp else 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.6.sp
                        ),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        return
    }

    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val shape: Shape = if (compact) CircleShape else RoundedCornerShape(22.dp)
    val requesterModifier = if (focusRequester != null) {
        Modifier.focusRequester(focusRequester)
    } else {
        Modifier
    }

    UnscaledChipScope {
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
            Surface(
                onClick = { onPlay(playTarget) },
                interactionSource = interactionSource,
                shape = shape,
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isFocused) Color.Transparent else MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
                ),
                modifier = taggedModifier
                    .then(requesterModifier)
                    .then(
                        if (compact) {
                            Modifier.size(height)
                        } else {
                            Modifier.defaultMinSize(minHeight = height)
                        }
                    )
                    .tvFocusBorderOverlay(
                        focused = isFocused,
                        shape = shape,
                        focusScale = 1.0f
                    )
                    .semantics {
                        contentDescription = contentDescriptionOverride ?: label
                    }
            ) {
                if (compact) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.padding(PaddingValues(horizontal = 18.dp, vertical = 8.dp)),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimary,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
