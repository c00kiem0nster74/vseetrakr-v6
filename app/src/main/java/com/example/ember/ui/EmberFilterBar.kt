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
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ember.EmberFacets
import com.example.ember.EmberFilters
import com.example.ember.EmberSorts
import com.example.ui.components.tvFocusBorderOverlay
import com.example.ui.components.tvSelectionOutline

/**
 * Reusable 36.dp-aligned [All | Shows | Movies] segmented interactive pill group.
 * Styled with Metallic Silver Pill, brushed silver border, and Trakt Violet active pill.
 */
@Composable
fun MediaTypeSegmentedPills(
    selectedType: String?,
    onSelectType: (String?) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier
            .height(34.dp)
            .testTag("basic_filter_pills")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 3.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            BasicFilterSegmentPill(
                label = "All",
                selected = selectedType == null,
                onClick = { onSelectType(null) },
                testTag = "filter_pill_all"
            )
            BasicFilterSegmentPill(
                label = "Shows",
                selected = selectedType == "show",
                onClick = { onSelectType("show") },
                testTag = "filter_pill_shows"
            )
            BasicFilterSegmentPill(
                label = "Movies",
                selected = selectedType == "movie",
                onClick = { onSelectType("movie") },
                testTag = "filter_pill_movies"
            )
        }
    }
}

/**
 * Shared Basic Filter segmented pills (`All`, `Shows`, `Movies`) paired with a consistent
 * white-tinted Filter Slider icon button right beside the pills, plus an expandable
 * Advanced Filters bar (Genre, Year, Rating, Sort Order, Availability, CAM Releases).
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
    val yearChoices = remember {
        listOf(
            Triple("Any Year", null, null),
            Triple("2025+", 2025, null),
            Triple("2023+", 2023, null),
            Triple("2020+", 2020, null),
            Triple("2010–2019", 2010, 2019),
            Triple("Classic (<2010)", null, 2009)
        )
    }
    val ratingChoices = remember {
        listOf(
            null to "Any Rating",
            6.0 to "IMDb 6.0+",
            7.0 to "IMDb 7.0+",
            8.0 to "IMDb 8.0+"
        )
    }
    val availabilityChoices = remember {
        listOf(
            null to "Show All",
            "streaming_now" to "Streaming Now",
            "coming_soon" to "Coming Soon"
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

            if (showSliderButton) {
                val sliderInteraction = remember { MutableInteractionSource() }
                val sliderFocused by sliderInteraction.collectIsFocusedAsState()
                val activeAdvCount = filters.advancedFilterCount
                val sliderActive = isAdvancedExpanded || activeAdvCount > 0
                Surface(
                    onClick = onToggleAdvanced,
                    interactionSource = sliderInteraction,
                    shape = RoundedCornerShape(50),
                    color = if (sliderActive) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (sliderActive) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outline
                        }
                    ),
                    modifier = Modifier
                        .height(34.dp)
                        .tvFocusBorderOverlay(focused = sliderFocused, shape = RoundedCornerShape(50))
                        .testTag("filter_slider_toggle_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = if (isAdvancedExpanded) "Hide filters" else "Show filters",
                            tint = Color.White,
                            modifier = Modifier.size(15.dp)
                        )
                        if (activeAdvCount > 0) {
                            Surface(
                                color = MaterialTheme.colorScheme.primary,
                                shape = CircleShape
                            ) {
                                Text(
                                    text = activeAdvCount.toString(),
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 0.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (showResetAction) {
                TextButton(
                    onClick = onResetFilters,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                    modifier = Modifier
                        .heightIn(min = 30.dp)
                        .tvSelectionOutline(shape = RoundedCornerShape(18.dp))
                        .testTag("reset_filters_button")
                ) {
                    Text(
                        text = "Reset",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White
                    )
                }
            }

            Spacer(Modifier.weight(1f))
            trailingActions()
        }

        // Expandable Filters Bar (Sort, Genre, Year, Rating, Availability & CAM Releases — no third-party streaming service lists)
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
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(EmberSorts.all, key = { it.first }) { (key, label) ->
                                val selected = (filters.sort ?: "popular") == key
                                FilterChip(
                                    selected = selected,
                                    onClick = { onUpdateFilters { it.copy(sort = key) } },
                                    label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                                    modifier = Modifier
                                        .heightIn(min = 40.dp)
                                        .tvSelectionOutline(shape = RoundedCornerShape(10.dp))
                                        .testTag("adv_sort_$key")
                                )
                            }
                        }
                    }

                    // Row 2: Genre
                    AdvancedFilterSectionRow(title = "Genre") {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            item {
                                FilterChip(
                                    selected = filters.genres.isEmpty(),
                                    onClick = { onUpdateFilters { it.copy(genres = emptyList()) } },
                                    label = { Text("All Genres", style = MaterialTheme.typography.labelMedium) },
                                    modifier = Modifier
                                        .heightIn(min = 40.dp)
                                        .tvSelectionOutline(shape = RoundedCornerShape(10.dp))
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
                                    label = { Text(genre, style = MaterialTheme.typography.labelMedium) },
                                    modifier = Modifier
                                        .heightIn(min = 40.dp)
                                        .tvSelectionOutline(shape = RoundedCornerShape(10.dp))
                                )
                            }
                        }
                    }

                    // Row 3: Year + Rating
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
                                text = "Year:",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            yearChoices.forEach { (label, minY, maxY) ->
                                val selected = filters.yearMin == minY && filters.yearMax == maxY
                                FilterChip(
                                    selected = selected,
                                    onClick = { onUpdateFilters { it.copy(yearMin = minY, yearMax = maxY) } },
                                    label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                                    modifier = Modifier
                                        .heightIn(min = 40.dp)
                                        .tvSelectionOutline(shape = RoundedCornerShape(10.dp))
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Rating:",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            ratingChoices.forEach { (minScore, label) ->
                                FilterChip(
                                    selected = filters.imdbMin == minScore,
                                    onClick = { onUpdateFilters { it.copy(imdbMin = minScore) } },
                                    label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                                    modifier = Modifier
                                        .heightIn(min = 40.dp)
                                        .tvSelectionOutline(shape = RoundedCornerShape(10.dp))
                                )
                            }
                        }
                    }

                    // Row 4: Availability + CAM Releases + 4K
                    AdvancedFilterSectionRow(title = "Availability") {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(availabilityChoices, key = { "avail_${it.first ?: "all"}" }) { (mode, label) ->
                                FilterChip(
                                    selected = filters.availability == mode,
                                    onClick = { onUpdateFilters { it.copy(availability = mode) } },
                                    label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                                    modifier = Modifier
                                        .heightIn(min = 40.dp)
                                        .tvSelectionOutline(shape = RoundedCornerShape(10.dp))
                                        .testTag("filter_avail_${mode ?: "all"}")
                                )
                            }
                            item {
                                FilterChip(
                                    selected = filters.hideCam,
                                    onClick = { onUpdateFilters { it.copy(hideCam = !it.hideCam) } },
                                    label = {
                                        Text(
                                            if (filters.hideCam) "Hiding CAM" else "Hide CAM",
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    },
                                    modifier = Modifier
                                        .heightIn(min = 40.dp)
                                        .tvSelectionOutline(shape = RoundedCornerShape(10.dp))
                                        .testTag("filter_hide_cam")
                                )
                            }
                            item {
                                FilterChip(
                                    selected = filters.fourK,
                                    onClick = { onUpdateFilters { it.copy(fourK = !it.fourK) } },
                                    label = { Text("4K Ultra HD", style = MaterialTheme.typography.labelMedium) },
                                    modifier = Modifier
                                        .heightIn(min = 40.dp)
                                        .tvSelectionOutline(shape = RoundedCornerShape(10.dp))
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

@Composable
private fun BasicFilterSegmentPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(50)

    Surface(
        onClick = onClick,
        interactionSource = interaction,
        shape = shape,
        color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        border = if (selected) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
        } else {
            BorderStroke(1.dp, Color.Transparent)
        },
        modifier = Modifier
            .height(28.dp)
            .tvFocusBorderOverlay(focused = focused, shape = shape, focusScale = 1.0f)
            .testTag(testTag)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 3.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false
            )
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
            modifier = Modifier.width(78.dp)
        )
        Box(modifier = Modifier.weight(1f)) {
            content()
        }
    }
}
