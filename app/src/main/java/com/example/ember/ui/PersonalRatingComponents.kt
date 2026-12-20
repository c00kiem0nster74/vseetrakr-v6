package com.example.ember.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ember.PersonalRatingLevel
import com.example.ui.components.tvFocusBorderOverlay
import com.example.ui.components.tvSelectionOutline
import com.example.ui.theme.TrakrIconToken
import com.example.ui.theme.TrakrStyle
import com.example.ui.theme.TrakrStyleIcon

/**
 * Interactive 0–4 personal rating chip for Movie and TV Show overview/detail screens
 * (never shown on individual episodes).
 *
 * Displays the parenthetical help note when focused via D-pad, hovered, or when the inline info
 * affordance is toggled, and opens [PersonalRatingPickerDialog] to update or clear the rating.
 */
@Composable
fun PersonalRatingChip(
    currentScore: Int?,
    title: String,
    onSelectRating: (Int?) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    testTag: String = "personal_rating_chip"
) {
    var showPicker by remember(title) { mutableStateOf(false) }
    var showRatingDescription by remember(title) { mutableStateOf(false) }

    val activeLevel = PersonalRatingLevel.fromScore(currentScore)
    val chipInteraction = remember { MutableInteractionSource() }
    val chipFocused by chipInteraction.collectIsFocusedAsState()
    val showHelpNote = showRatingDescription

    LaunchedEffect(chipFocused, showPicker) {
        if (!chipFocused && !showPicker && showRatingDescription) {
            showRatingDescription = false
        }
    }

    BackHandler(enabled = showRatingDescription && !showPicker) {
        showRatingDescription = false
    }

    val pillShape = TrakrStyle.PillShape
    val accentColor = when (activeLevel) {
        PersonalRatingLevel.LOVED_IT -> Color(0xFF34D399)
        PersonalRatingLevel.LIKED_IT -> MaterialTheme.colorScheme.primary
        PersonalRatingLevel.IT_WAS_OKAY -> TitleImdbGold
        PersonalRatingLevel.DISLIKED_IT -> Color(0xFFF97316)
        PersonalRatingLevel.HATED_IT -> TitleRtCoral
        null -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier
    ) {
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    onClick = {
                        showRatingDescription = !showRatingDescription
                        showPicker = true
                    },
                    interactionSource = chipInteraction,
                    shape = pillShape,
                    color = if (activeLevel != null) {
                        accentColor.copy(alpha = 0.20f)
                    } else {
                        MaterialTheme.colorScheme.surface
                    },
                    border = BorderStroke(
                        width = 1.dp,
                        color = when {
                            chipFocused -> Color.Transparent
                            activeLevel != null -> accentColor.copy(alpha = 0.80f)
                            else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)
                        }
                    ),
                    modifier = Modifier
                        .heightIn(min = if (compact) 38.dp else 46.dp)
                        .tvFocusBorderOverlay(focused = chipFocused, shape = pillShape, focusScale = 1.0f)
                        .testTag(testTag)
                ) {
                    Row(
                        modifier = Modifier.padding(
                            horizontal = if (compact) 11.dp else 14.dp,
                            vertical = if (compact) 7.dp else 10.dp
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (activeLevel != null) Icons.Filled.Star else Icons.Outlined.StarOutline,
                            contentDescription = "Personal rating",
                            tint = if (activeLevel != null) accentColor else TitleImdbGold,
                            modifier = Modifier.size(if (compact) 15.dp else 17.dp)
                        )
                        Text(
                            text = if (activeLevel != null) {
                                "${activeLevel.score}/4 • ${activeLevel.label}"
                            } else {
                                "Rate (0–4)"
                            },
                            style = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            softWrap = false
                        )
                        TrakrStyleIcon(
                            token = TrakrIconToken.INFO,
                            contentDescription = "Rating scale help note",
                            tint = if (showHelpNote) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }

                if (showHelpNote) {
                val helpText = if (activeLevel != null) {
                    "(${activeLevel.helpNote})"
                } else {
                    "(0: Hated it — 4: Loved it • Click to rate)"
                }
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                    modifier = Modifier.testTag("${testTag}_help_note")
                ) {
                    Text(
                        text = helpText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                    )
                }
            }
        }
        }
    }

    if (showPicker) {
        PersonalRatingPickerDialog(
            title = title,
            currentScore = currentScore,
            onSelectRating = { chosen ->
                onSelectRating(chosen)
                showPicker = false
                showRatingDescription = false
            },
            onDismiss = {
                showPicker = false
                showRatingDescription = false
            }
        )
    }
}

/**
 * D-pad-friendly 0–4 Personal Rating Picker Dialog displaying all 5 rating levels with a live
 * focused/hovered parenthetical help note banner and info affordance.
 */
@Composable
fun PersonalRatingPickerDialog(
    title: String,
    currentScore: Int?,
    onSelectRating: (Int?) -> Unit,
    onDismiss: () -> Unit
) {
    var highlightedLevel by remember(currentScore) {
        mutableStateOf(PersonalRatingLevel.fromScore(currentScore) ?: PersonalRatingLevel.LIKED_IT)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.testTag("personal_rating_picker_dialog"),
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = "My Rating (0–4)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (title.isNotBlank()) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusGroup()
            ) {
                // Live parenthetical help note banner reacting to D-pad focus & pointer hover
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("personal_rating_dialog_help_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        TrakrStyleIcon(
                            token = TrakrIconToken.INFO,
                            contentDescription = "Rating description",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "${highlightedLevel.score}: ${highlightedLevel.label} (${highlightedLevel.helpNote})",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                PersonalRatingLevel.ORDERED.forEach { level ->
                    val isSelected = currentScore == level.score
                    val interaction = remember { MutableInteractionSource() }
                    val focused by interaction.collectIsFocusedAsState()
                    val hovered by interaction.collectIsHoveredAsState()
                    val rowShape = RoundedCornerShape(10.dp)

                    LaunchedEffect(focused, hovered) {
                        if (focused || hovered) {
                            highlightedLevel = level
                        }
                    }

                    Surface(
                        onClick = { onSelectRating(level.score) },
                        interactionSource = interaction,
                        shape = rowShape,
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 44.dp)
                            .tvFocusBorderOverlay(focused = focused, shape = rowShape, focusScale = 1.0f)
                            .testTag("personal_rating_option_${level.score}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${level.score}: ${level.label}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                                if (focused || hovered || isSelected) {
                                    Text(
                                        text = "(${level.helpNote})",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.testTag("personal_rating_option_note_${level.score}")
                                    )
                                }
                            }
                            if (isSelected) {
                                Spacer(Modifier.width(8.dp))
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Current rating",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        },
        dismissButton = {
            if (currentScore != null) {
                CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                    TextButton(
                        onClick = { onSelectRating(null) },
                        shape = TrakrStyle.ChipShape,
                        modifier = Modifier
                            .heightIn(min = 40.dp)
                            .tvSelectionOutline(shape = TrakrStyle.ChipShape, focusScale = 1.0f)
                            .testTag("personal_rating_clear_button")
                    ) {
                        Text("Clear Rating")
                    }
                }
            }
        },
        confirmButton = {
            CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                TextButton(
                    onClick = onDismiss,
                    shape = TrakrStyle.ChipShape,
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .tvSelectionOutline(shape = TrakrStyle.ChipShape, focusScale = 1.0f)
                        .testTag("personal_rating_cancel_button")
                ) {
                    Text("Cancel")
                }
            }
        }
    )
}
