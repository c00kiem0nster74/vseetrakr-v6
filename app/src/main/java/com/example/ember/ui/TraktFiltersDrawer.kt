package com.example.ember.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import com.example.ember.EmberFilters
import com.example.ember.ParentalGuidanceRange
import com.example.ember.TraktFilterOptions
import com.example.ember.WatchedFilterMode
import com.example.ui.components.tvFocusBorderOverlay
import com.example.ui.components.tvSelectionOutline
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Right-hand slide-over Trakt Filters Drawer accessible from Home, Search, Discover, and Lists.
 *
 * Includes:
 * - Top Action Bar: "Clear All", "Save -> [Save as Smart List | Save as Default Filter]",
 *   "Media Type Toggle" [All Media | Shows | Movies], and "Close".
 * - Mode Switcher: "Simple Filters" vs "Advanced Filters".
 * - Simple Filters Rows: Availability, Genre (opens 2x10 non-scrolling dialog), Decade, Runtime,
 *   Certification, Region, Status, Trakt Rating Slider, and DISPLAY Section (Watched, Watchlisted,
 *   CAM Releases toggles).
 * - Advanced Filters Rows: All Simple Filter rows + Released / Runtime / Ratings dual-thumb sliders
 *   + PARENTAL GUIDANCE section with 5 dual-thumb sliders (0..10).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TraktFiltersDrawerOverlay(
    visible: Boolean,
    filters: EmberFilters,
    mode: String, // "simple" or "advanced"
    availableStreamingServices: List<String> = com.example.ember.StreamingServiceCatalog.MAJOR_US_STREAMERS,
    hasDefaultFilterSaved: Boolean = false,
    onModeChange: (String) -> Unit,
    onUpdateFilters: ((EmberFilters) -> EmberFilters) -> Unit,
    onClearAll: () -> Unit,
    onSaveAsSmartList: (String) -> Unit,
    onSaveAsDefaultFilter: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showWatchedMenu by remember { mutableStateOf(false) }
    var showGenreDialog by remember { mutableStateOf(false) }
    var showSaveMenu by remember { mutableStateOf(false) }
    var showSaveSmartListDialog by remember { mutableStateOf(false) }
    var hasRequestedInitialFocus by remember { mutableStateOf(false) }
    val watchedDropdownFocusRequester = remember { FocusRequester() }

    LaunchedEffect(visible) {
        if (!visible) {
            hasRequestedInitialFocus = false
            showWatchedMenu = false
            showGenreDialog = false
            showSaveMenu = false
            showSaveSmartListDialog = false
        }
    }

    if (visible) {
        BackHandler {
            when {
                showWatchedMenu -> showWatchedMenu = false
                showGenreDialog -> showGenreDialog = false
                showSaveSmartListDialog -> showSaveSmartListDialog = false
                showSaveMenu -> showSaveMenu = false
                else -> onClose()
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        // Left dimmed scrim backdrop
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.62f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onClose
                    )
                    .testTag("trakt_filters_scrim")
            )
        }

        // Right-hand slide-over drawer
        AnimatedVisibility(
            visible = visible,
            enter = slideInHorizontally(initialOffsetX = { it }) + fadeIn(),
            exit = slideOutHorizontally(targetOffsetX = { it }) + fadeOut(),
            modifier = Modifier.align(Alignment.CenterEnd)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shadowElevation = 20.dp,
                modifier = Modifier
                    .width(580.dp)
                    .fillMaxHeight()
                    .testTag("trakt_filters_drawer")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 18.dp, vertical = 14.dp)
                        .focusGroup(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Header Title + Active Count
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
                                imageVector = Icons.Default.Tune,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Filters",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            if (filters.activeFilterCount > 0) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primary,
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text(
                                        text = "${filters.activeFilterCount} active",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            if (hasDefaultFilterSaved) {
                                Surface(
                                    color = Color(0xFF059669).copy(alpha = 0.22f),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(
                                        text = "Default Set",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFF34D399),
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }

                    // 1. TOP ACTION BAR: Clear All | Save -> [Save as Smart List | Save as Default Filter] | Media Type Toggle | Close
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("trakt_filters_top_bar")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusGroup(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = onClearAll,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier
                                    .heightIn(min = 36.dp)
                                    .tvSelectionOutline(shape = RoundedCornerShape(18.dp))
                                    .testTag("trakt_filter_clear_all")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DeleteSweep,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(Modifier.width(5.dp))
                                Text("Clear All", style = MaterialTheme.typography.labelSmall, color = Color.White)
                            }

                            // Save dropdown trigger -> [Save as Smart List | Save as Default Filter]
                            Box {
                                Button(
                                    onClick = { showSaveMenu = !showSaveMenu },
                                    contentPadding = PaddingValues(horizontal = 11.dp, vertical = 4.dp),
                                    modifier = Modifier
                                        .heightIn(min = 36.dp)
                                        .tvSelectionOutline(shape = RoundedCornerShape(18.dp))
                                        .testTag("trakt_filter_save_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Save,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text("Save", style = MaterialTheme.typography.labelSmall)
                                }

                                DropdownMenu(
                                    expanded = showSaveMenu,
                                    onDismissRequest = { showSaveMenu = false },
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier.testTag("trakt_filter_save_menu")
                                ) {
                                    DropdownMenuItem(
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Default.BookmarkAdd,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        },
                                        text = {
                                            Text(
                                                "Save as Smart List",
                                                color = Color.White,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        },
                                        onClick = {
                                            showSaveMenu = false
                                            showSaveSmartListDialog = true
                                        },
                                        modifier = Modifier.testTag("trakt_filter_save_smart_list")
                                    )
                                    DropdownMenuItem(
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Default.AutoAwesome,
                                                contentDescription = null,
                                                tint = Color(0xFF34D399)
                                            )
                                        },
                                        text = {
                                            Text(
                                                "Save as Default Filter",
                                                color = Color.White,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        },
                                        onClick = {
                                            showSaveMenu = false
                                            onSaveAsDefaultFilter()
                                        },
                                        modifier = Modifier.testTag("trakt_filter_save_default")
                                    )
                                }
                            }

                            Spacer(Modifier.weight(1f))

                            OutlinedButton(
                                onClick = onClose,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier
                                    .heightIn(min = 36.dp)
                                    .tvSelectionOutline(shape = RoundedCornerShape(18.dp))
                                    .testTag("trakt_filter_close_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Close Filters",
                                    tint = Color.White,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("Close", style = MaterialTheme.typography.labelSmall, color = Color.White)
                            }
                        }

                        // Media Type Toggle: [ All Media | Shows | Movies ]
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("trakt_filter_media_type_toggle")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(3.dp)
                                    .focusGroup(),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                DrawerSegmentButton(
                                    label = "All",
                                    selected = filters.type == null,
                                    onClick = { onUpdateFilters { it.copy(type = null) } },
                                    testTag = "trakt_filter_type_all",
                                    modifier = Modifier.weight(1f)
                                )
                                DrawerSegmentButton(
                                    label = "Shows",
                                    selected = filters.type == "show",
                                    onClick = { onUpdateFilters { it.copy(type = "show") } },
                                    testTag = "trakt_filter_type_shows",
                                    modifier = Modifier.weight(1f)
                                )
                                DrawerSegmentButton(
                                    label = "Movies",
                                    selected = filters.type == "movie",
                                    onClick = { onUpdateFilters { it.copy(type = "movie") } },
                                    testTag = "trakt_filter_type_movies",
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        // 2. MODE SWITCHER: Simple Filters vs Advanced Filters
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("trakt_filter_mode_switcher")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(3.dp)
                                    .focusGroup(),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                DrawerSegmentButton(
                                    label = "Simple Filters",
                                    selected = mode != "advanced",
                                    onClick = { onModeChange("simple") },
                                    testTag = "trakt_filter_mode_simple",
                                    modifier = Modifier.weight(1f)
                                )
                                DrawerSegmentButton(
                                    label = "Advanced Filters",
                                    selected = mode == "advanced",
                                    onClick = { onModeChange("advanced") },
                                    testTag = "trakt_filter_mode_advanced",
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = Color.White.copy(alpha = 0.1f))

                    // 3. SCROLLABLE SIMPLE + ADVANCED FILTER ROWS
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .testTag("trakt_filters_rows_list"),
                        contentPadding = PaddingValues(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Top Filter Row (Very First Row in Both Simple & Advanced): Watched 3-Option Dropdown
                        item(key = "row_watched") {
                            LaunchedEffect(visible, hasRequestedInitialFocus) {
                                if (visible && !hasRequestedInitialFocus) {
                                    hasRequestedInitialFocus = true
                                    val focused = runCatching {
                                        watchedDropdownFocusRequester.requestFocus()
                                        true
                                    }.getOrDefault(false)
                                    if (!focused) {
                                        kotlinx.coroutines.yield()
                                        runCatching { watchedDropdownFocusRequester.requestFocus() }
                                    }
                                }
                            }
                            val selectedWatchedMode = filters.effectiveWatchedFilter
                            val isWatchedFiltered = selectedWatchedMode != WatchedFilterMode.SHOW_WATCHED
                            Column(
                                verticalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("trakt_filter_row_watched")
                            ) {
                                Text(
                                    text = "Watched",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White
                                )
                                Box(modifier = Modifier.fillMaxWidth()) {
                                    val watchedInteraction = remember { MutableInteractionSource() }
                                    val watchedFocused by watchedInteraction.collectIsFocusedAsState()
                                    val watchedShape = RoundedCornerShape(10.dp)
                                    Surface(
                                        onClick = { showWatchedMenu = !showWatchedMenu },
                                        interactionSource = watchedInteraction,
                                        shape = watchedShape,
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        border = BorderStroke(
                                            1.dp,
                                            if (isWatchedFiltered) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.outline
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 42.dp)
                                            .focusRequester(watchedDropdownFocusRequester)
                                            .tvFocusBorderOverlay(focused = watchedFocused, shape = watchedShape)
                                            .testTag("trakt_filter_watched_dropdown_button")
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 9.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = selectedWatchedMode.label,
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.Medium,
                                                color = if (isWatchedFiltered) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    Color.White
                                                },
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Icon(
                                                imageVector = Icons.Default.KeyboardArrowDown,
                                                contentDescription = "Select Watched filter",
                                                tint = Color.White,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }

                                    DropdownMenu(
                                        expanded = showWatchedMenu,
                                        onDismissRequest = { showWatchedMenu = false },
                                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                        modifier = Modifier.testTag("trakt_filter_watched_dropdown_menu")
                                    ) {
                                        TraktFilterOptions.WATCHED_OPTIONS.forEach { option ->
                                            val isSelected = selectedWatchedMode == option
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        text = option.label,
                                                        color = if (isSelected) MaterialTheme.colorScheme.primary else Color.White,
                                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                                    )
                                                },
                                                trailingIcon = if (isSelected) {
                                                    {
                                                        Icon(
                                                            imageVector = Icons.Default.Check,
                                                            contentDescription = null,
                                                            tint = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                    }
                                                } else null,
                                                onClick = {
                                                    showWatchedMenu = false
                                                    onUpdateFilters { it.withWatchedFilter(option) }
                                                },
                                                modifier = Modifier.testTag("trakt_filter_watched_option_${option.key}")
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Simple Row 2: Availability
                        item(key = "row_availability") {
                            DrawerFilterRowChips(
                                title = "Availability",
                                options = TraktFilterOptions.AVAILABILITY,
                                selectedKey = filters.availability,
                                rowTag = "trakt_filter_row_availability",
                                onSelect = { key ->
                                    onUpdateFilters {
                                        it.copy(
                                            availability = key,
                                            fourK = if (key == "4k") true else it.fourK
                                        )
                                    }
                                }
                            )
                        }

                        // Simple Row 3: Global Streaming Services (Multi-Select, Persisted Across Screens)
                        item(key = "row_streaming_services") {
                            val selectedCanonical = remember(filters.services) {
                                filters.services
                                    .map { com.example.ember.StreamingServiceCatalog.canonicalize(it).lowercase(java.util.Locale.US) }
                                    .toSet()
                            }
                            val allServiceOptions = remember(availableStreamingServices, filters.services) {
                                com.example.ember.StreamingServiceCatalog.buildAvailableOptions(
                                    availableStreamingServices + filters.services
                                )
                            }
                            Column(
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("trakt_filter_row_streaming_services")
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (filters.services.isEmpty()) {
                                            "Streaming Services"
                                        } else {
                                            "Streaming Services (${filters.services.size})"
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (filters.services.isEmpty()) Color.White else MaterialTheme.colorScheme.primary
                                    )
                                    if (filters.services.isNotEmpty()) {
                                        TextButton(
                                            onClick = { onUpdateFilters { it.copy(services = emptyList()) } },
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                            modifier = Modifier
                                                .heightIn(min = 30.dp)
                                                .tvSelectionOutline(shape = RoundedCornerShape(10.dp))
                                                .testTag("trakt_filter_services_clear_button")
                                        ) {
                                            Text(
                                                text = "Clear",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                }
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusGroup()
                                ) {
                                    allServiceOptions.forEach { serviceName ->
                                        val canonical = com.example.ember.StreamingServiceCatalog.canonicalize(serviceName)
                                        val isSelected = canonical.lowercase(java.util.Locale.US) in selectedCanonical
                                        val slug = com.example.ember.StreamingServiceCatalog.slugFor(canonical)
                                        FilterChip(
                                            selected = isSelected,
                                            onClick = {
                                                onUpdateFilters { current ->
                                                    val next = current.services
                                                        .map { com.example.ember.StreamingServiceCatalog.canonicalize(it) }
                                                        .filter { it.isNotBlank() }
                                                        .toMutableList()
                                                    val idx = next.indexOfFirst { it.equals(canonical, ignoreCase = true) }
                                                    if (idx >= 0) next.removeAt(idx) else next.add(canonical)
                                                    current.copy(services = next)
                                                }
                                            },
                                            leadingIcon = if (isSelected) {
                                                {
                                                    Icon(
                                                        imageVector = Icons.Default.Check,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(13.dp)
                                                    )
                                                }
                                            } else null,
                                            label = {
                                                Text(
                                                    text = canonical,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f),
                                                selectedLabelColor = Color.White,
                                                selectedLeadingIconColor = MaterialTheme.colorScheme.primary
                                            ),
                                            modifier = Modifier
                                                .heightIn(min = 34.dp)
                                                .tvSelectionOutline(shape = RoundedCornerShape(10.dp))
                                                .testTag("trakt_filter_service_$slug")
                                        )
                                    }
                                }
                            }
                        }

                        // Simple Row 2: Genre (Opens exact 2x10 Non-Scrolling Genre Dialog)
                        item(key = "row_genre") {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("trakt_filter_row_genre")
                            ) {
                                Text(
                                    text = "Genre",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White
                                )
                                val genreInteraction = remember { MutableInteractionSource() }
                                val genreFocused by genreInteraction.collectIsFocusedAsState()
                                val genreShape = RoundedCornerShape(10.dp)
                                Surface(
                                    onClick = { showGenreDialog = true },
                                    interactionSource = genreInteraction,
                                    shape = genreShape,
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    border = BorderStroke(
                                        1.dp,
                                        if (filters.genres.isNotEmpty()) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.outline
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 42.dp)
                                        .tvFocusBorderOverlay(focused = genreFocused, shape = genreShape)
                                        .testTag("trakt_filter_genre_open_button")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = if (filters.genres.isEmpty()) {
                                                "All Genres"
                                            } else {
                                                filters.genres.joinToString(", ")
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Medium,
                                            color = if (filters.genres.isEmpty()) {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            } else {
                                                MaterialTheme.colorScheme.primary
                                            },
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Text(
                                                text = "2×10 Grid",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = Color.White.copy(alpha = 0.7f)
                                            )
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                                contentDescription = "Open Genre Grid",
                                                tint = Color.White,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Simple Row 3: Decade
                        item(key = "row_decade") {
                            DrawerFilterRowChips(
                                title = "Decade",
                                options = TraktFilterOptions.DECADES.map { it.first to it.second },
                                selectedKey = filters.decade,
                                rowTag = "trakt_filter_row_decade",
                                onSelect = { key ->
                                    val (lo, hi) = TraktFilterOptions.decadeBounds(key)
                                    onUpdateFilters {
                                        it.copy(
                                            decade = key,
                                            yearMin = lo,
                                            yearMax = hi
                                        )
                                    }
                                }
                            )
                        }

                        // Simple Row 4: Runtime
                        item(key = "row_runtime") {
                            val selectedRuntimeKey = remember(filters.runtimeMin, filters.runtimeMax) {
                                TraktFilterOptions.RUNTIMES.firstOrNull {
                                    it.third.first == filters.runtimeMin && it.third.second == filters.runtimeMax
                                }?.first
                            }
                            DrawerFilterRowChips(
                                title = "Runtime",
                                options = TraktFilterOptions.RUNTIMES.map { it.first to it.second },
                                selectedKey = selectedRuntimeKey,
                                rowTag = "trakt_filter_row_runtime",
                                onSelect = { key ->
                                    val bounds = TraktFilterOptions.RUNTIMES.firstOrNull { it.first == key }?.third ?: (null to null)
                                    onUpdateFilters {
                                        it.copy(runtimeMin = bounds.first, runtimeMax = bounds.second)
                                    }
                                }
                            )
                        }

                        // Simple Row 5: Certification
                        item(key = "row_certification") {
                            DrawerFilterRowChips(
                                title = "Certification",
                                options = TraktFilterOptions.CERTIFICATIONS,
                                selectedKey = filters.certification,
                                rowTag = "trakt_filter_row_certification",
                                onSelect = { key ->
                                    onUpdateFilters { it.copy(certification = key) }
                                }
                            )
                        }

                        // Simple Row 6: Region
                        item(key = "row_region") {
                            DrawerFilterRowChips(
                                title = "Region",
                                options = TraktFilterOptions.REGIONS,
                                selectedKey = filters.region,
                                rowTag = "trakt_filter_row_region",
                                onSelect = { key ->
                                    onUpdateFilters { it.copy(region = key) }
                                }
                            )
                        }

                        // Simple Row 7: Status
                        item(key = "row_status") {
                            DrawerFilterRowChips(
                                title = "Status",
                                options = TraktFilterOptions.STATUSES,
                                selectedKey = filters.status,
                                rowTag = "trakt_filter_row_status",
                                onSelect = { key ->
                                    onUpdateFilters { it.copy(status = key) }
                                }
                            )
                        }

                        // Simple Row 8: Trakt Rating Slider
                        item(key = "row_trakt_rating") {
                            val ratingVal = (filters.traktRatingMin ?: 0.0).toFloat().coerceIn(0f, 10f)
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("trakt_filter_row_trakt_rating")
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Star,
                                                contentDescription = null,
                                                tint = Color(0xFFF5C518),
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = "Trakt Rating",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Color.White
                                            )
                                        }
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            StepNudgeButton(
                                                isPlus = false,
                                                contentDesc = "Decrease Trakt minimum rating",
                                                testTag = "trakt_rating_minus",
                                                onClick = {
                                                    val next = ((ratingVal * 2f).roundToInt() - 1).coerceAtLeast(0) / 2.0
                                                    onUpdateFilters { it.copy(traktRatingMin = if (next <= 0.0) null else next) }
                                                }
                                            )
                                            Text(
                                                text = if (ratingVal <= 0f) "Any" else "${String.format(Locale.US, "%.1f", ratingVal)}+",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            StepNudgeButton(
                                                isPlus = true,
                                                contentDesc = "Increase Trakt minimum rating",
                                                testTag = "trakt_rating_plus",
                                                onClick = {
                                                    val next = ((ratingVal * 2f).roundToInt() + 1).coerceAtMost(20) / 2.0
                                                    onUpdateFilters { it.copy(traktRatingMin = next) }
                                                }
                                            )
                                        }
                                    }
                                    Slider(
                                        value = ratingVal,
                                        onValueChange = { v ->
                                            val snapped = (v * 2f).roundToInt() / 2.0
                                            onUpdateFilters {
                                                it.copy(traktRatingMin = if (snapped <= 0.0) null else snapped)
                                            }
                                        },
                                        valueRange = 0f..10f,
                                        steps = 19,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("trakt_rating_slider")
                                    )
                                }
                            }
                        }

                        // Simple Row 9: DISPLAY Section (Watched, Watchlisted, CAM Releases toggles)
                        item(key = "section_display") {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("trakt_filter_display_section")
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Visibility,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = "DISPLAY",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.ExtraBold,
                                            letterSpacing = 0.8.sp,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }

                                    DrawerDisplayToggleRow(
                                        label = "Watchlisted",
                                        subtitle = if (filters.showWatchlisted) "Showing watchlisted titles" else "Hiding watchlisted titles",
                                        checked = filters.showWatchlisted,
                                        testTag = "trakt_filter_toggle_watchlisted",
                                        onCheckedChange = { checked ->
                                            onUpdateFilters { it.copy(showWatchlisted = checked) }
                                        }
                                    )
                                    DrawerDisplayToggleRow(
                                        label = "CAM Releases",
                                        subtitle = if (!filters.hideCam) "Showing CAM / Telesync releases" else "Hiding CAM / Telesync releases",
                                        checked = !filters.hideCam,
                                        testTag = "trakt_filter_toggle_cam",
                                        onCheckedChange = { showCam ->
                                            onUpdateFilters { it.copy(hideCam = !showCam) }
                                        }
                                    )
                                }
                            }
                        }

                        // ADVANCED FILTERS EXTRA SECTIONS
                        if (mode == "advanced") {
                            item(key = "advanced_divider") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    HorizontalDivider(
                                        modifier = Modifier.weight(1f),
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                                    )
                                    Text(
                                        text = "ADVANCED RANGES",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        letterSpacing = 0.9.sp,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    HorizontalDivider(
                                        modifier = Modifier.weight(1f),
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                                    )
                                }
                            }

                            // Advanced Dual-Thumb Slider 1: Released Year (1950..2026)
                            item(key = "adv_released_range") {
                                val minYear = (filters.yearMin ?: 1950).coerceIn(1950, 2026)
                                val maxYear = (filters.yearMax ?: 2026).coerceIn(minYear, 2026)
                                DualThumbRangeCard(
                                    title = "Released",
                                    valueText = "$minYear – $maxYear",
                                    valueRange = 1950f..2026f,
                                    currentRange = minYear.toFloat()..maxYear.toFloat(),
                                    steps = 0,
                                    sliderTag = "trakt_filter_adv_released_slider",
                                    onRangeChange = { range ->
                                        val lo = range.start.roundToInt().coerceIn(1950, 2026)
                                        val hi = range.endInclusive.roundToInt().coerceIn(lo, 2026)
                                        onUpdateFilters {
                                            it.copy(
                                                decade = null,
                                                yearMin = if (lo <= 1950) null else lo,
                                                yearMax = if (hi >= 2026) null else hi
                                            )
                                        }
                                    },
                                    onNudgeMin = { delta ->
                                        val lo = (minYear + delta).coerceIn(1950, maxYear)
                                        onUpdateFilters {
                                            it.copy(decade = null, yearMin = if (lo <= 1950) null else lo)
                                        }
                                    },
                                    onNudgeMax = { delta ->
                                        val hi = (maxYear + delta).coerceIn(minYear, 2026)
                                        onUpdateFilters {
                                            it.copy(decade = null, yearMax = if (hi >= 2026) null else hi)
                                        }
                                    },
                                    nudgeStep = 5
                                )
                            }

                            // Advanced Dual-Thumb Slider 2: Runtime (0..240 min)
                            item(key = "adv_runtime_range") {
                                val minRt = (filters.runtimeMin ?: 0).coerceIn(0, 240)
                                val maxRt = (filters.runtimeMax ?: 240).coerceIn(minRt, 240)
                                DualThumbRangeCard(
                                    title = "Runtime (min)",
                                    valueText = "${minRt}m – ${maxRt}m",
                                    valueRange = 0f..240f,
                                    currentRange = minRt.toFloat()..maxRt.toFloat(),
                                    steps = 23,
                                    sliderTag = "trakt_filter_adv_runtime_slider",
                                    onRangeChange = { range ->
                                        val lo = ((range.start / 10f).roundToInt() * 10).coerceIn(0, 240)
                                        val hi = ((range.endInclusive / 10f).roundToInt() * 10).coerceIn(lo, 240)
                                        onUpdateFilters {
                                            it.copy(
                                                runtimeMin = if (lo <= 0) null else lo,
                                                runtimeMax = if (hi >= 240) null else hi
                                            )
                                        }
                                    },
                                    onNudgeMin = { delta ->
                                        val lo = (minRt + delta).coerceIn(0, maxRt)
                                        onUpdateFilters { it.copy(runtimeMin = if (lo <= 0) null else lo) }
                                    },
                                    onNudgeMax = { delta ->
                                        val hi = (maxRt + delta).coerceIn(minRt, 240)
                                        onUpdateFilters { it.copy(runtimeMax = if (hi >= 240) null else hi) }
                                    },
                                    nudgeStep = 10
                                )
                            }

                            // Advanced Dual-Thumb Slider 3: Ratings (0.0..10.0)
                            item(key = "adv_ratings_range") {
                                val minRat = (filters.imdbMin ?: filters.traktRatingMin ?: 0.0).toFloat().coerceIn(0f, 10f)
                                val maxRat = (filters.imdbMax ?: filters.traktRatingMax ?: 10.0).toFloat().coerceIn(minRat, 10f)
                                DualThumbRangeCard(
                                    title = "Ratings",
                                    valueText = "${String.format(Locale.US, "%.1f", minRat)} – ${String.format(Locale.US, "%.1f", maxRat)}",
                                    valueRange = 0f..10f,
                                    currentRange = minRat..maxRat,
                                    steps = 19,
                                    sliderTag = "trakt_filter_adv_ratings_slider",
                                    onRangeChange = { range ->
                                        val lo = (range.start * 2f).roundToInt() / 2.0
                                        val hi = (range.endInclusive * 2f).roundToInt() / 2.0
                                        onUpdateFilters {
                                            it.copy(
                                                imdbMin = if (lo <= 0.0) null else lo,
                                                imdbMax = if (hi >= 10.0) null else hi,
                                                traktRatingMin = if (lo <= 0.0) null else lo,
                                                traktRatingMax = if (hi >= 10.0) null else hi
                                            )
                                        }
                                    },
                                    onNudgeMin = { delta ->
                                        val lo = ((minRat * 2f).roundToInt() + delta).coerceIn(0, (maxRat * 2f).roundToInt()) / 2.0
                                        onUpdateFilters {
                                            it.copy(
                                                imdbMin = if (lo <= 0.0) null else lo,
                                                traktRatingMin = if (lo <= 0.0) null else lo
                                            )
                                        }
                                    },
                                    onNudgeMax = { delta ->
                                        val hi = ((maxRat * 2f).roundToInt() + delta).coerceIn((minRat * 2f).roundToInt(), 20) / 2.0
                                        onUpdateFilters {
                                            it.copy(
                                                imdbMax = if (hi >= 10.0) null else hi,
                                                traktRatingMax = if (hi >= 10.0) null else hi
                                            )
                                        }
                                    },
                                    nudgeStep = 1
                                )
                            }

                            // PARENTAL GUIDANCE SECTION (5 dual-thumb sliders rated 0 to 10)
                            item(key = "adv_parental_guidance") {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.35f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("trakt_filter_parental_guidance_section")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Shield,
                                                contentDescription = null,
                                                tint = Color(0xFFF59E0B),
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = "PARENTAL GUIDANCE (0 – 10)",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.ExtraBold,
                                                letterSpacing = 0.7.sp,
                                                color = Color(0xFFF59E0B)
                                            )
                                        }

                                        ParentalGuidanceSliderRow(
                                            label = "Sex & Nudity",
                                            range = filters.pgSexNudity,
                                            testTag = "pg_slider_sex_nudity",
                                            onRangeChange = { r -> onUpdateFilters { it.copy(pgSexNudity = r) } }
                                        )
                                        ParentalGuidanceSliderRow(
                                            label = "Violence & Gore",
                                            range = filters.pgViolenceGore,
                                            testTag = "pg_slider_violence_gore",
                                            onRangeChange = { r -> onUpdateFilters { it.copy(pgViolenceGore = r) } }
                                        )
                                        ParentalGuidanceSliderRow(
                                            label = "Profanity",
                                            range = filters.pgProfanity,
                                            testTag = "pg_slider_profanity",
                                            onRangeChange = { r -> onUpdateFilters { it.copy(pgProfanity = r) } }
                                        )
                                        ParentalGuidanceSliderRow(
                                            label = "Alcohol/Drugs/Smoking",
                                            range = filters.pgAlcoholDrugsSmoking,
                                            testTag = "pg_slider_alcohol_drugs",
                                            onRangeChange = { r -> onUpdateFilters { it.copy(pgAlcoholDrugsSmoking = r) } }
                                        )
                                        ParentalGuidanceSliderRow(
                                            label = "Frightening & Intense Scenes",
                                            range = filters.pgFrighteningIntense,
                                            testTag = "pg_slider_frightening_intense",
                                            onRangeChange = { r -> onUpdateFilters { it.copy(pgFrighteningIntense = r) } }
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

    // Exact 2x10 Non-Scrolling Genre Selection Dialog
    if (visible && showGenreDialog) {
        GenreSelection2x10Dialog(
            selectedGenres = filters.genres,
            onToggleGenre = { genre ->
                onUpdateFilters { cur ->
                    val already = cur.genres.any { it.equals(genre, ignoreCase = true) }
                    val updated = if (already) {
                        cur.genres.filterNot { it.equals(genre, ignoreCase = true) }
                    } else {
                        cur.genres + genre
                    }
                    cur.copy(genres = updated)
                }
            },
            onSelectAll = {
                onUpdateFilters { it.copy(genres = emptyList()) }
            },
            onDismiss = { showGenreDialog = false }
        )
    }

    // Save as Smart List Dialog
    if (visible && showSaveSmartListDialog) {
        SaveSmartListDialog(
            filters = filters,
            onConfirmSave = { listName ->
                showSaveSmartListDialog = false
                onSaveAsSmartList(listName)
            },
            onDismiss = { showSaveSmartListDialog = false }
        )
    }
}

@Composable
private fun DrawerSegmentButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(50)
    Surface(
        onClick = onClick,
        interactionSource = interaction,
        shape = shape,
        color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        modifier = modifier
            .heightIn(min = 32.dp)
            .tvFocusBorderOverlay(focused = focused, shape = shape)
            .testTag(testTag)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.onPrimary else Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DrawerFilterRowChips(
    title: String,
    options: List<Pair<String?, String>>,
    selectedKey: String?,
    rowTag: String,
    onSelect: (String?) -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(rowTag)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = Color.White
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .focusGroup()
        ) {
            items(options, key = { it.first ?: "__any__" }) { (key, label) ->
                val selected = selectedKey == key
                FilterChip(
                    selected = selected,
                    onClick = { onSelect(key) },
                    label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier
                        .heightIn(min = 34.dp)
                        .tvSelectionOutline(shape = RoundedCornerShape(8.dp))
                        .testTag("${rowTag}_${key ?: "any"}")
                )
            }
        }
    }
}

@Composable
private fun DrawerDisplayToggleRow(
    label: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(8.dp)

    Surface(
        onClick = { onCheckedChange(!checked) },
        interactionSource = interaction,
        shape = shape,
        color = if (focused) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusBorderOverlay(focused = focused, shape = shape)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange
            )
        }
    }
}

@Composable
private fun DualThumbRangeCard(
    title: String,
    valueText: String,
    valueRange: ClosedFloatingPointRange<Float>,
    currentRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    sliderTag: String,
    onRangeChange: (ClosedFloatingPointRange<Float>) -> Unit,
    onNudgeMin: (Int) -> Unit,
    onNudgeMax: (Int) -> Unit,
    nudgeStep: Int
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    StepNudgeButton(
                        isPlus = false,
                        contentDesc = "Decrease $title minimum",
                        testTag = "${sliderTag}_min_minus",
                        onClick = { onNudgeMin(-nudgeStep) }
                    )
                    StepNudgeButton(
                        isPlus = true,
                        contentDesc = "Increase $title minimum",
                        testTag = "${sliderTag}_min_plus",
                        onClick = { onNudgeMin(nudgeStep) }
                    )
                    Text(
                        text = valueText,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                    StepNudgeButton(
                        isPlus = false,
                        contentDesc = "Decrease $title maximum",
                        testTag = "${sliderTag}_max_minus",
                        onClick = { onNudgeMax(-nudgeStep) }
                    )
                    StepNudgeButton(
                        isPlus = true,
                        contentDesc = "Increase $title maximum",
                        testTag = "${sliderTag}_max_plus",
                        onClick = { onNudgeMax(nudgeStep) }
                    )
                }
            }
            RangeSlider(
                value = currentRange,
                onValueChange = onRangeChange,
                valueRange = valueRange,
                steps = steps,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(sliderTag)
            )
        }
    }
}

@Composable
private fun ParentalGuidanceSliderRow(
    label: String,
    range: ParentalGuidanceRange,
    testTag: String,
    onRangeChange: (ParentalGuidanceRange) -> Unit
) {
    val norm = range.normalized()
    Column(
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("${testTag}_row")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                StepNudgeButton(
                    isPlus = false,
                    contentDesc = "Decrease $label minimum",
                    testTag = "${testTag}_min_minus",
                    onClick = { onRangeChange(ParentalGuidanceRange((norm.min - 1).coerceAtLeast(0), norm.max).normalized()) }
                )
                StepNudgeButton(
                    isPlus = true,
                    contentDesc = "Increase $label minimum",
                    testTag = "${testTag}_min_plus",
                    onClick = { onRangeChange(ParentalGuidanceRange((norm.min + 1).coerceAtMost(norm.max), norm.max).normalized()) }
                )
                Text(
                    text = norm.severityLabel(),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (norm.isActive) Color(0xFFF59E0B) else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                StepNudgeButton(
                    isPlus = false,
                    contentDesc = "Decrease $label maximum",
                    testTag = "${testTag}_max_minus",
                    onClick = { onRangeChange(ParentalGuidanceRange(norm.min, (norm.max - 1).coerceAtLeast(norm.min)).normalized()) }
                )
                StepNudgeButton(
                    isPlus = true,
                    contentDesc = "Increase $label maximum",
                    testTag = "${testTag}_max_plus",
                    onClick = { onRangeChange(ParentalGuidanceRange(norm.min, (norm.max + 1).coerceAtMost(10)).normalized()) }
                )
            }
        }
        RangeSlider(
            value = norm.min.toFloat()..norm.max.toFloat(),
            onValueChange = { r ->
                onRangeChange(
                    ParentalGuidanceRange(
                        min = r.start.roundToInt(),
                        max = r.endInclusive.roundToInt()
                    ).normalized()
                )
            },
            valueRange = 0f..10f,
            steps = 9,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(testTag)
        )
    }
}

@Composable
private fun StepNudgeButton(
    isPlus: Boolean,
    contentDesc: String,
    testTag: String,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(6.dp)
    Surface(
        onClick = onClick,
        interactionSource = interaction,
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, if (focused) Color.White else MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .size(26.dp)
            .tvFocusBorderOverlay(focused = focused, shape = shape)
            .testTag(testTag)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = if (isPlus) Icons.Default.Add else Icons.Default.Remove,
                contentDescription = contentDesc,
                tint = Color.White,
                modifier = Modifier.size(13.dp)
            )
        }
    }
}
