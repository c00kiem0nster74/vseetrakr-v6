package com.example.ember.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ember.CamFilterMode
import com.example.ember.EmberFacets
import com.example.ember.EmberFilters
import com.example.ember.EmberSortDirection
import com.example.ember.EmberSortOption
import com.example.ember.TraktFilterOptions
import com.example.ui.StyleKitIcon
import com.example.ui.StyleKitIconToken
import com.example.ui.components.tvFocusBorderOverlay
import com.example.ui.components.AttachedFocusRequester
import com.example.ui.components.attachSafeFocusRequester
import com.example.ui.components.tvSelectionOutline
import com.example.ui.theme.TrakrIconOnlyChip
import com.example.ui.theme.TrakrStyle

/**
 * Reusable 34.dp-aligned [Shows | Movies] true binary toggle chip.
 * Focuses the entire chip as a single D-pad target and toggles directly between Shows ("show")
 * and Movies ("movie") on click/OK with zero "All" mode.
 */
@Composable
fun MediaTypeSegmentedPills(
    selectedType: String?,
    onSelectType: (String?) -> Unit,
    modifier: Modifier = Modifier,
    iconOnly: Boolean = false,
    firstPillFocusRequester: AttachedFocusRequester? = null,
    pillDownModifier: Modifier = Modifier
) {
    val isMovieSelected = selectedType.equals("movie", ignoreCase = true) ||
        selectedType.equals("movies", ignoreCase = true)
    val toggleInteraction = remember { MutableInteractionSource() }
    val toggleFocused by toggleInteraction.collectIsFocusedAsState()
    val chipShape = RoundedCornerShape(50)

    UnscaledChipScope {
        Surface(
            onClick = { onSelectType(if (isMovieSelected) "show" else "movie") },
            interactionSource = toggleInteraction,
            shape = chipShape,
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(
                width = 1.dp,
                color = if (toggleFocused) Color.Transparent else MaterialTheme.colorScheme.outline
            ),
            modifier = modifier
                .then(
                    if (firstPillFocusRequester != null) {
                        Modifier.attachSafeFocusRequester(firstPillFocusRequester)
                    } else {
                        Modifier
                    }
                )
                .then(pillDownModifier)
                .width(if (iconOnly) 86.dp else 158.dp)
                .height(34.dp)
                .tvFocusBorderOverlay(focused = toggleFocused, shape = chipShape, focusScale = 1.0f)
                .semantics {
                    contentDescription = if (isMovieSelected) {
                        "Movies selected. Activate to switch to Shows."
                    } else {
                        "Shows selected. Activate to switch to Movies."
                    }
                }
                .testTag("basic_filter_pills")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 3.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally)
            ) {
                BasicFilterSegmentIndicator(
                    label = "Shows",
                    selected = !isMovieSelected,
                    testTag = "filter_pill_shows",
                    iconToken = if (iconOnly) StyleKitIconToken.TV_SHOW else null
                )
                BasicFilterSegmentIndicator(
                    label = "Movies",
                    selected = isMovieSelected,
                    testTag = "filter_pill_movies",
                    iconToken = if (iconOnly) StyleKitIconToken.MOVIE else null
                )
            }
        }
    }
}

/**
 * Compact D-pad-friendly Sort picker button displaying the active sort metric and an
 * ascending/descending arrow (`↑` / `↓`). Clicking opens a clean popup dialog where selecting
 * any sort applies its default direction (ASC for Alphabetical, DESC for others) and clicking
 * the active sort reverses its order immediately.
 */
@Composable
fun EmberSortPickerButton(
    filters: EmberFilters,
    onToggleSort: (EmberSortOption) -> Unit,
    onClearSort: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String = "list_sort_picker_button"
) {
    var showDialog by remember { mutableStateOf(false) }
    val activeOption = filters.activeSortOption
    val activeDir = filters.effectiveSortDirection
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val pillShape = RoundedCornerShape(50)

    UnscaledChipScope {
        Surface(
            onClick = { showDialog = true },
            interactionSource = interaction,
            shape = pillShape,
            color = if (activeOption != null) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            },
            border = BorderStroke(
                width = 1.dp,
                color = if (activeOption != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
            ),
            modifier = modifier
                .width(102.dp)
                .height(34.dp)
                .tvFocusBorderOverlay(focused = focused, shape = pillShape, focusScale = 1.0f)
                .testTag(testTag)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Sort,
                    contentDescription = "Sort list",
                    tint = if (activeOption != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = activeOption?.shortLabel ?: "Sort",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (activeOption != null) {
                    Icon(
                        imageVector = if (activeDir == EmberSortDirection.ASC) {
                            Icons.Default.ArrowUpward
                        } else {
                            Icons.Default.ArrowDownward
                        },
                        contentDescription = activeDir.label,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .size(14.dp)
                            .testTag("${testTag}_direction_${activeDir.key}")
                    )
                }
            }
        }
    }

    if (showDialog) {
        EmberSortPickerDialog(
            activeOption = activeOption,
            activeDirection = activeDir,
            onSelectOption = { opt ->
                onToggleSort(opt)
            },
            onResetDefault = {
                onClearSort()
                showDialog = false
            },
            onDismiss = { showDialog = false }
        )
    }
}

@Composable
fun EmberSortPickerDialog(
    activeOption: EmberSortOption?,
    activeDirection: EmberSortDirection,
    onSelectOption: (EmberSortOption) -> Unit,
    onResetDefault: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Sort Titles",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Click an active sort again to reverse ascending / descending order.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusGroup()
                    .testTag("sort_picker_dialog_list")
            ) {
                EmberSortOption.ORDERED.forEach { option ->
                    val isSelected = activeOption == option
                    val interaction = remember { MutableInteractionSource() }
                    val focused by interaction.collectIsFocusedAsState()
                    val rowShape = RoundedCornerShape(10.dp)
                    val shownDir = if (isSelected) activeDirection else option.defaultDirection
                    Surface(
                        onClick = { onSelectOption(option) },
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
                            .testTag("sort_dialog_option_${option.key}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                Text(
                                    text = option.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = if (isSelected) shownDir.label else "Default: ${shownDir.label}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                                Icon(
                                    imageVector = if (shownDir == EmberSortDirection.ASC) {
                                        Icons.Default.ArrowUpward
                                    } else {
                                        Icons.Default.ArrowDownward
                                    },
                                    contentDescription = shownDir.label,
                                    tint = if (isSelected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                }
            }
        },
        dismissButton = {
            if (activeOption != null) {
                TextButton(
                    onClick = onResetDefault,
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .tvSelectionOutline(shape = RoundedCornerShape(10.dp), focusScale = 1.0f)
                        .testTag("sort_dialog_reset_default")
                ) {
                    Text("Default Order")
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 40.dp)
                    .tvSelectionOutline(shape = RoundedCornerShape(10.dp), focusScale = 1.0f)
                    .testTag("sort_dialog_done")
            ) {
                Text("Done")
            }
        }
    )
}

/**
 * Horizontal chip strip for all 5 sort metrics with ascending/descending indicator arrow that
 * reverses direction on click.
 */
@Composable
fun EmberSortChipRow(
    filters: EmberFilters,
    onToggleSort: (EmberSortOption) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeOpt = filters.activeSortOption
    val activeDir = filters.effectiveSortDirection
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .focusGroup()
            .testTag("ember_sort_chip_row")
    ) {
        items(EmberSortOption.ORDERED, key = { it.key }) { option ->
            val selected = activeOpt == option
            FilterChip(
                selected = selected,
                onClick = { onToggleSort(option) },
                shape = RoundedCornerShape(10.dp),
                label = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = option.label,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            softWrap = false
                        )
                        if (selected) {
                            Icon(
                                imageVector = if (activeDir == EmberSortDirection.ASC) {
                                    Icons.Default.ArrowUpward
                                } else {
                                    Icons.Default.ArrowDownward
                                },
                                contentDescription = activeDir.label,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                ),
                modifier = Modifier
                    .heightIn(min = 38.dp)
                    .tvSelectionOutline(shape = RoundedCornerShape(10.dp), focusScale = 1.0f)
                    .testTag("adv_sort_${option.key}")
            )
        }
    }
    }
}

/**
 * Shared Basic Filter segmented pills (`All`, `Shows`, `Movies`) paired with a Sort picker,
 * Filter button, and expandable inline filters bar (Sort, Genre, Release Date, TMDB Rating, CAM Releases).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EmberBasicAndAdvancedFilterBar(
    filters: EmberFilters,
    facets: EmberFacets = EmberFacets(),
    isAdvancedExpanded: Boolean,
    onToggleAdvanced: () -> Unit,
    onUpdateFilters: ((EmberFilters) -> EmberFilters) -> Unit,
    onResetFilters: () -> Unit,
    showResetAction: Boolean = filters.advancedFilterCount > 0,
    showMediaPills: Boolean = true,
    showSliderButton: Boolean = true,
    showSortButton: Boolean = true,
    modifier: Modifier = Modifier,
    trailingActions: @Composable RowScope.() -> Unit = {}
) {
    val genreChoices = remember(facets) {
        facets.genre.map { it.value }.ifEmpty {
            listOf(
                "Action", "Adventure", "Animation", "Comedy", "Crime",
                "Documentary", "Drama", "Family", "Fantasy", "Horror",
                "Mystery", "Romance", "Sci-Fi", "Thriller"
            )
        }
    }
    val tmdbRatingChoices = remember {
        listOf(
            null to "Any Rating",
            5.0 to "TMDB 5.0+",
            6.0 to "TMDB 6.0+",
            7.0 to "TMDB 7.0+",
            8.0 to "TMDB 8.0+"
        )
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .focusGroup(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            if (showMediaPills) {
                MediaTypeSegmentedPills(
                    selectedType = filters.type,
                    onSelectType = { chosen -> onUpdateFilters { it.copy(type = chosen) } }
                )
            }

            if (showSortButton) {
                EmberSortPickerButton(
                    filters = filters,
                    onToggleSort = { option -> onUpdateFilters { it.toggleSort(option) } },
                    onClearSort = { onUpdateFilters { it.clearSort() } }
                )
            }

            if (showSliderButton) {
                val activeAdvCount = filters.activeFilterCount
                TrakrIconOnlyChip(
                    iconToken = com.example.ui.theme.TrakrIconToken.FILTER,
                    contentDescription = if (isAdvancedExpanded) "Hide filters" else "Show filters",
                    onClick = onToggleAdvanced,
                    badgeCount = activeAdvCount,
                    badgeTestTag = "filter_slider_count_badge",
                    isActive = isAdvancedExpanded || activeAdvCount > 0,
                    testTag = "filter_slider_toggle_button"
                )
            }

            if (showResetAction) {
                val resetShape = com.example.ui.theme.TrakrStyle.PillShape
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.compose.material3.LocalMinimumInteractiveComponentSize provides androidx.compose.ui.unit.Dp.Unspecified
                ) {
                    TextButton(
                        onClick = onResetFilters,
                        shape = resetShape,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                        modifier = Modifier
                            .heightIn(min = 32.dp)
                            .tvSelectionOutline(shape = resetShape, focusScale = 1.0f)
                            .testTag("reset_filters_button")
                    ) {
                        Text(
                            text = "Reset",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White
                        )
                    }
                }
            }

            Spacer(Modifier.weight(1f))
            trailingActions()
        }

        // Expandable Inline Filters Bar (Sort, Genre, Release Date, TMDB Rating, CAM Releases — no Availability provider list)
        AnimatedVisibility(
            visible = isAdvancedExpanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("advanced_filters_bar")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                        .focusGroup(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Row 1: Sort Order
                    AdvancedFilterSectionRow(title = "Sort") {
                        EmberSortChipRow(
                            filters = filters,
                            onToggleSort = { option -> onUpdateFilters { it.toggleSort(option) } }
                        )
                    }

                    // Row 2: Genre
                    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                    AdvancedFilterSectionRow(title = "Genre") {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            item {
                                FilterChip(
                                    selected = filters.genres.isEmpty(),
                                    onClick = { onUpdateFilters { it.copy(genres = emptyList()) } },
                                    shape = RoundedCornerShape(10.dp),
                                    label = { Text("All Genres", style = MaterialTheme.typography.labelMedium) },
                                    modifier = Modifier
                                        .heightIn(min = 38.dp)
                                        .tvSelectionOutline(shape = RoundedCornerShape(10.dp), focusScale = 1.0f)
                                )
                            }
                            items(genreChoices.take(16), key = { it }) { genre ->
                                val selected = genre in filters.genres
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        onUpdateFilters { cur ->
                                            cur.copy(
                                                genres = if (selected) cur.genres - genre else cur.genres + genre
                                            )
                                        }
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    label = { Text(genre, style = MaterialTheme.typography.labelMedium) },
                                    modifier = Modifier
                                        .heightIn(min = 38.dp)
                                        .tvSelectionOutline(shape = RoundedCornerShape(10.dp), focusScale = 1.0f)
                                )
                            }
                        }
                    }

                    // Row 3: Release Date + TMDB Rating (0–10)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Release Date:",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            TraktFilterOptions.RELEASE_DATES.forEach { (key, label, bounds) ->
                                val selected = filters.decade == key &&
                                    (key != null || (filters.yearMin == null && filters.yearMax == null))
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        onUpdateFilters {
                                            it.copy(
                                                decade = key,
                                                yearMin = bounds.first,
                                                yearMax = bounds.second
                                            )
                                        }
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                                    modifier = Modifier
                                        .heightIn(min = 38.dp)
                                        .tvSelectionOutline(shape = RoundedCornerShape(10.dp), focusScale = 1.0f)
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "TMDB Rating:",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            tmdbRatingChoices.forEach { (minScore, label) ->
                                FilterChip(
                                    selected = filters.effectiveTmdbRatingMin == minScore,
                                    onClick = {
                                        onUpdateFilters {
                                            it.copy(tmdbRatingMin = minScore, traktRatingMin = null)
                                        }
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                                    modifier = Modifier
                                        .heightIn(min = 38.dp)
                                        .tvSelectionOutline(shape = RoundedCornerShape(10.dp), focusScale = 1.0f)
                                )
                            }
                        }
                    }

                    // Row 4: CAM Releases + 4K
                    AdvancedFilterSectionRow(title = "Releases") {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(TraktFilterOptions.CAM_OPTIONS, key = { "cam_${it.key}" }) { camOpt ->
                                FilterChip(
                                    selected = filters.effectiveCamFilter == camOpt,
                                    onClick = { onUpdateFilters { it.withCamFilter(camOpt) } },
                                    shape = RoundedCornerShape(10.dp),
                                    label = { Text(camOpt.label, style = MaterialTheme.typography.labelMedium) },
                                    modifier = Modifier
                                        .heightIn(min = 38.dp)
                                        .tvSelectionOutline(shape = RoundedCornerShape(10.dp), focusScale = 1.0f)
                                        .testTag("filter_cam_${camOpt.key}")
                                )
                            }
                            item {
                                FilterChip(
                                    selected = filters.fourK,
                                    onClick = { onUpdateFilters { it.copy(fourK = !it.fourK) } },
                                    shape = RoundedCornerShape(10.dp),
                                    label = { Text("4K Ultra HD", style = MaterialTheme.typography.labelMedium) },
                                    modifier = Modifier
                                        .heightIn(min = 38.dp)
                                        .tvSelectionOutline(shape = RoundedCornerShape(10.dp), focusScale = 1.0f)
                                        .testTag("filter_4k")
                                )
                            }
                        }
                    }
                    }
                }
            }
        }
    }
}

@Composable
private fun BasicFilterSegmentIndicator(
    label: String,
    selected: Boolean,
    testTag: String,
    iconToken: StyleKitIconToken? = null,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(50)

    Surface(
        shape = shape,
        color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        border = if (selected) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
        } else {
            BorderStroke(1.dp, Color.Transparent)
        },
        modifier = modifier
            .width(if (iconToken != null) 38.dp else 74.dp)
            .height(28.dp)
            .testTag(testTag)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 3.dp)
        ) {
            if (iconToken != null) {
                StyleKitIcon(
                    token = iconToken,
                    contentDescription = null,
                    tint = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(16.dp)
                )
            } else {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun AdvancedFilterSectionRow(
    title: String,
    content: @Composable () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(86.dp)
        )
        Box(modifier = Modifier.weight(1f)) {
            content()
        }
    }
}
