package com.example.ember.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import com.example.ui.components.TvClickOnlyOutlinedTextField as OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ember.EmberFilters
import com.example.ember.TraktGenreGridSpec
import com.example.ui.components.tvFocusBorderOverlay
import com.example.ui.components.safeRequestFocusAfterFrame
import com.example.ui.components.tvSelectionOutline
import com.example.ui.theme.TrakrStyle
import java.util.Locale

internal val GENRE_CHIP_UNIFORM_HEIGHT = 34.dp

/**
 * Exact 2-column by 10-row NON-SCROLLING Android TV Genre Selection Dialog.
 * All 20 slots (19 genres + Row 10 Col 2 empty spacer) fit cleanly on a 720dp TV screen
 * with zero vertical scrolling.
 */
@Composable
fun GenreSelection2x10Dialog(
    selectedGenres: List<String>,
    onToggleGenre: (String) -> Unit,
    onSelectAll: () -> Unit,
    onDismiss: () -> Unit
) {
    val firstFocusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        firstFocusRequester.safeRequestFocusAfterFrame()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = true
        )
    ) {
        BackHandler { onDismiss() }
        Surface(
            shape = TrakrStyle.DialogShape,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
            shadowElevation = 16.dp,
            modifier = Modifier
                .widthIn(min = 520.dp, max = 640.dp)
                .padding(horizontal = 24.dp, vertical = 12.dp)
                .testTag("genre_selection_2x10_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 12.dp)
                    .focusGroup(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Compact Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.FilterList,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Column {
                            Text(
                                text = "Select Genres",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (selectedGenres.isEmpty()) {
                                    "Showing all genres • Choose one or more"
                                } else {
                                    "Selected (${selectedGenres.size}): ${selectedGenres.joinToString(", ")}"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = onSelectAll,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier
                                .heightIn(min = 32.dp)
                                .tvSelectionOutline(shape = TrakrStyle.PillShape, focusScale = 1.0f)
                                .testTag("genre_dialog_reset_all")
                        ) {
                            Text("Reset", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
                        }
                        Button(
                            onClick = onDismiss,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            modifier = Modifier
                                .heightIn(min = 32.dp)
                                .tvSelectionOutline(shape = TrakrStyle.PillShape, focusScale = 1.0f)
                                .testTag("genre_dialog_done")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close genre dialog",
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("Done", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }

                // Balanced NON-SCROLLING Genre Grid:
                // Row 1: Full-width "All" spanning across both columns
                // Rows 2..10: 9 balanced 2-column rows (18 genres, uniform 34dp height, zero empty spacer)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("genre_2x10_grid_container"),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    // Full-width "All" row spanning both columns
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("genre_grid_row_all")
                    ) {
                        GenreGridTileButton(
                            label = TraktGenreGridSpec.ALL_GENRE_LABEL,
                            selected = selectedGenres.isEmpty(),
                            onClick = onSelectAll,
                            centerContent = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(firstFocusRequester)
                        )
                    }

                    // 9 balanced 2-column rows for all 18 genres
                    TraktGenreGridSpec.BALANCED_GENRE_ROWS.forEachIndexed { rowIndex, (leftGenre, rightGenre) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("genre_grid_row_${rowIndex + 1}"),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val leftSelected = selectedGenres.any { it.equals(leftGenre, ignoreCase = true) }
                            GenreGridTileButton(
                                label = leftGenre,
                                selected = leftSelected,
                                onClick = { onToggleGenre(leftGenre) },
                                modifier = Modifier.weight(1f)
                            )

                            val rightSelected = selectedGenres.any { it.equals(rightGenre, ignoreCase = true) }
                            GenreGridTileButton(
                                label = rightGenre,
                                selected = rightSelected,
                                onClick = { onToggleGenre(rightGenre) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GenreGridTileButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    centerContent: Boolean = false,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = TrakrStyle.ChipShape
    val tagSlug = TraktGenreGridSpec.tagSlugFor(label)

    Surface(
        onClick = onClick,
        interactionSource = interaction,
        shape = shape,
        color = when {
            selected -> MaterialTheme.colorScheme.primary
            focused -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
            else -> MaterialTheme.colorScheme.surfaceVariant
        },
        border = BorderStroke(
            width = if (selected || focused) 1.5.dp else 1.dp,
            color = when {
                focused -> Color.Transparent
                selected -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)
            }
        ),
        modifier = modifier
            .height(GENRE_CHIP_UNIFORM_HEIGHT)
            .tvFocusBorderOverlay(focused = focused, shape = shape, focusScale = 1.0f)
            .testTag("genre_grid_btn_$tagSlug")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (centerContent) Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally) else Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.5.sp),
                fontWeight = if (selected || focused) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (selected) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = "$label selected",
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

/**
 * TV-friendly modal prompting the user for a Smart List name before saving active filters.
 */
@Composable
fun SaveSmartListDialog(
    filters: EmberFilters,
    onConfirmSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val suggestedName = remember(filters) {
        val parts = buildList {
            if (filters.genres.isNotEmpty()) add(filters.genres.take(2).joinToString(" & "))
            filters.decade?.let { add(it) }
            when (filters.type) {
                "show" -> add("Shows")
                "movie" -> add("Movies")
                else -> add("Smart List")
            }
        }
        parts.joinToString(" ").ifBlank { "My Smart List" }
    }
    var nameText by remember(suggestedName) { mutableStateOf(suggestedName) }
    val summary = remember(filters) { filters.summaryTags().joinToString(" • ") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = TrakrStyle.DialogShape,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testTag("save_smart_list_dialog"),
        icon = {
            Icon(
                imageVector = Icons.Default.BookmarkAdd,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(
                text = "Save as Smart List",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Saved Smart Lists appear automatically under the main Lists menu and update dynamically whenever catalog titles match.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = nameText,
                    onValueChange = { nameText = it },
                    singleLine = true,
                    label = { Text("Smart List Name") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("smart_list_name_input")
                )
                if (summary.isNotBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = summary,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        )
                    }
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .tvSelectionOutline(shape = RoundedCornerShape(18.dp))
                    .testTag("cancel_save_smart_list")
            ) {
                Text("Cancel")
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val clean = nameText.trim().ifBlank { suggestedName }
                    onConfirmSave(clean)
                },
                modifier = Modifier
                    .tvSelectionOutline(shape = RoundedCornerShape(20.dp))
                    .testTag("confirm_save_smart_list")
            ) {
                Text("Save Smart List")
            }
        }
    )
}
