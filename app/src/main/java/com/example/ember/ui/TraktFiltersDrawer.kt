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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ember.CamFilterMode
import com.example.ember.EmberFilters
import com.example.ember.EmberSortDirection
import com.example.ember.EmberSortOption
import com.example.ember.ParentalGuidanceRange
import com.example.ember.StreamingServiceCatalog
import com.example.ember.TraktFilterOptions
import com.example.ember.WatchedFilterMode
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.Dp
import com.example.ui.StyleKitIcon
import com.example.ui.StyleKitIconToken
import com.example.ui.components.safeRequestFocusAfterFrame
import com.example.ui.components.tvFocusBorderOverlay
import com.example.ui.components.tvLongPressUpToMenu
import com.example.ui.components.tvSelectionOutline
import com.example.ui.theme.TrakrIcons
import com.example.ui.theme.TrakrStyle
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.roundToInt

private enum class ActiveFilterPopup {
    SORT,
    WATCHED,
    CAM,
    STREAMING_SERVICES,
    RELEASE_DATE,
    RUNTIME,
    CERTIFICATION,
    REGION,
    STATUS
}

/**
 * Right-hand slide-over Trakt-style Filters Drawer accessible from Home, Search, Discover,
 * Watchlists, and Calendar.
 *
 * Uses clean dropdown/popup selectors for every filter dimension:
 * - Defaults: Watched = Hide Watched, CAM Releases = Hide CAM.
 * - Availability provider list removed.
 * - Streaming Services popup lists mainstream services first in curated order, followed by an
 *   alphabetical sub-list of remaining discovered services.
 * - Release Date popup starts with "Recent" (past 24 months) followed by 2020s..1980s and <1980,
 *   with +/- buttons stepping by 1.
 * - Ratings filter uses the 0–10 TMDB rating scale.
 * - Status appears ONLY in Advanced Filters.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalComposeUiApi::class)
@Composable
fun TraktFiltersDrawerOverlay(
    visible: Boolean,
    filters: EmberFilters,
    mode: String, // "simple" or "advanced"
    availableStreamingServices: List<String> = StreamingServiceCatalog.DEFAULT_FAVORITE_SERVICES,
    favoriteStreamingServices: List<String> = StreamingServiceCatalog.DEFAULT_FAVORITE_SERVICES,
    onAddFavoriteStreamingService: (String) -> Unit = {},
    onRemoveFavoriteStreamingService: (String) -> Unit = {},
    hasDefaultFilterSaved: Boolean = false,
    onModeChange: (String) -> Unit,
    onUpdateFilters: ((EmberFilters) -> EmberFilters) -> Unit,
    onClearAll: () -> Unit,
    onSaveAsSmartList: (String) -> Unit,
    onSaveAsDefaultFilter: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    var activePopup by remember { mutableStateOf<ActiveFilterPopup?>(null) }
    var showGenreDialog by remember { mutableStateOf(false) }
    var showSaveMenu by remember { mutableStateOf(false) }
    var showSaveSmartListDialog by remember { mutableStateOf(false) }
    var hasRequestedInitialFocus by remember { mutableStateOf(false) }
    val firstRowFocusRequester = remember { FocusRequester() }
    val saveButtonFocusRequester = remember { FocusRequester() }

    LaunchedEffect(visible) {
        if (visible) {
            if (!hasRequestedInitialFocus) {
                var focused = firstRowFocusRequester.safeRequestFocusAfterFrame(retryNextFrame = true)
                var attempts = 0
                while (!focused && attempts < 8) {
                    delay(32L)
                    focused = firstRowFocusRequester.safeRequestFocusAfterFrame(retryNextFrame = false)
                    attempts++
                }
                hasRequestedInitialFocus = focused
            }
        } else {
            hasRequestedInitialFocus = false
            activePopup = null
            showGenreDialog = false
            showSaveMenu = false
            showSaveSmartListDialog = false
        }
    }

    if (visible) {
        BackHandler {
            when {
                activePopup != null -> activePopup = null
                showGenreDialog -> showGenreDialog = false
                showSaveSmartListDialog -> showSaveSmartListDialog = false
                showSaveMenu -> showSaveMenu = false
                else -> onClose()
            }
        }
    }

    val (favoriteServicesAlpha, otherServicesAlpha) = remember(
        availableStreamingServices,
        favoriteStreamingServices,
        filters.services
    ) {
        StreamingServiceCatalog.splitFavoritesAndOthers(
            dynamicNames = availableStreamingServices + filters.services,
            favoriteServices = favoriteStreamingServices
        )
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
                    .focusProperties { canFocus = false }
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
                    .width(560.dp)
                    .fillMaxHeight()
                    .testTag("trakt_filters_drawer")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 18.dp, vertical = 14.dp)
                        .focusProperties {
                            exit = {
                                if (visible) FocusRequester.Cancel else FocusRequester.Default
                            }
                        }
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
                            StyleKitIcon(
                                token = StyleKitIconToken.FILTER,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Filters",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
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

                    // 1. TOP ACTION BAR: Clear All | Save | Close + Media Type + Mode Switcher
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("trakt_filters_top_bar")
                    ) {
                        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusGroup(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = onClearAll,
                                    shape = RoundedCornerShape(18.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier
                                        .height(36.dp)
                                        .tvSelectionOutline(shape = RoundedCornerShape(18.dp), focusScale = 1.0f)
                                        .testTag("trakt_filter_clear_all")
                                ) {
                                    StyleKitIcon(
                                        token = StyleKitIconToken.DELETE_SWEEP,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text("Clear All", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
                                }

                                Box {
                                    Button(
                                        onClick = { showSaveMenu = !showSaveMenu },
                                        shape = RoundedCornerShape(18.dp),
                                        contentPadding = PaddingValues(horizontal = 11.dp, vertical = 4.dp),
                                        modifier = Modifier
                                            .height(36.dp)
                                            .focusRequester(saveButtonFocusRequester)
                                            .tvSelectionOutline(shape = RoundedCornerShape(18.dp), focusScale = 1.0f)
                                            .testTag("trakt_filter_save_button")
                                    ) {
                                        StyleKitIcon(
                                            token = StyleKitIconToken.SAVE,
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
                                                StyleKitIcon(
                                                    token = StyleKitIconToken.BOOKMARK_ADD,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary
                                                )
                                            },
                                            text = {
                                                Text(
                                                    "Save as Smart List",
                                                    color = MaterialTheme.colorScheme.onSurface,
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
                                                StyleKitIcon(
                                                    token = StyleKitIconToken.SMART_LISTS,
                                                    contentDescription = null,
                                                    tint = Color(0xFF34D399)
                                                )
                                            },
                                            text = {
                                                Text(
                                                    "Save as Default Filter",
                                                    color = MaterialTheme.colorScheme.onSurface,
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
                                    shape = RoundedCornerShape(18.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier
                                        .height(36.dp)
                                        .tvSelectionOutline(shape = RoundedCornerShape(18.dp), focusScale = 1.0f)
                                        .testTag("trakt_filter_close_button")
                                ) {
                                    StyleKitIcon(
                                        token = StyleKitIconToken.CLOSE,
                                        contentDescription = "Close Filters",
                                        tint = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text("Close", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
                                }
                            }
                        }

                        // Media Type Toggle: [ All | Shows | Movies ]
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("trakt_filter_media_type_toggle")
                        ) {
                            val isMovieSelected = filters.type.equals("movie", ignoreCase = true) ||
                                filters.type.equals("movies", ignoreCase = true)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(3.dp)
                                    .focusGroup(),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                DrawerSegmentButton(
                                    label = "Shows",
                                    selected = !isMovieSelected,
                                    onClick = { onUpdateFilters { it.copy(type = "show") } },
                                    testTag = "trakt_filter_type_shows",
                                    modifier = Modifier.weight(1f)
                                )
                                DrawerSegmentButton(
                                    label = "Movies",
                                    selected = isMovieSelected,
                                    onClick = { onUpdateFilters { it.copy(type = "movie") } },
                                    testTag = "trakt_filter_type_movies",
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        // 2. MODE SWITCHER: Simple Filters vs Advanced Filters
                        Surface(
                            shape = RoundedCornerShape(50),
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

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))

                    // 3. CLEAN TRAKT-STYLE DROPDOWN / POPUP FILTER ROWS (Long-press UP jumps to Save chip)
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .tvLongPressUpToMenu(targetFocusRequester = saveButtonFocusRequester)
                            .testTag("trakt_filters_rows_list"),
                        contentPadding = PaddingValues(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Row 1: Watched (default = Dim Watched)
                        item(key = "row_watched") {
                            val selectedWatched = filters.effectiveWatchedFilter
                            DrawerDropdownSelectorRow(
                                title = "Watched",
                                valueText = selectedWatched.label,
                                isHighlighted = selectedWatched != WatchedFilterMode.DIM_WATCHED,
                                rowTag = "trakt_filter_row_watched",
                                buttonTag = "trakt_filter_watched_dropdown_button",
                                focusRequester = firstRowFocusRequester,
                                onClick = { activePopup = ActiveFilterPopup.WATCHED }
                            )
                        }

                        // Row 2: CAM Releases (default = Hide CAM)
                        item(key = "row_cam") {
                            val selectedCam = filters.effectiveCamFilter
                            DrawerDropdownSelectorRow(
                                title = "CAM Releases",
                                valueText = selectedCam.label,
                                isHighlighted = selectedCam != CamFilterMode.HIDE_CAM,
                                rowTag = "trakt_filter_row_cam",
                                buttonTag = "trakt_filter_cam_dropdown_button",
                                onClick = { activePopup = ActiveFilterPopup.CAM }
                            )
                        }

                        // Row 3: Sort By (Release Date, Alphabetical, IMDb, RT, Meta with ASC/DESC arrow)
                        item(key = "row_sort") {
                            val activeSort = filters.activeSortOption
                            val activeDir = filters.effectiveSortDirection
                            val sortValue = if (activeSort != null) {
                                "${activeSort.label} ${activeDir.arrowSymbol}"
                            } else {
                                "Default"
                            }
                            DrawerDropdownSelectorRow(
                                title = "Sort By",
                                valueText = sortValue,
                                isHighlighted = activeSort != null,
                                rowTag = "trakt_filter_row_sort",
                                buttonTag = "trakt_filter_sort_dropdown_button",
                                onClick = { activePopup = ActiveFilterPopup.SORT }
                            )
                        }

                        // Row 4: Streaming Services (Inline 2-column grid of 14 major services; Hold OK to exclude)
                        item(key = "row_streaming_services") {
                            StreamingServicesFilterSectionCard(
                                selectedServices = filters.services,
                                excludedServices = filters.excludedServices,
                                onToggleService = { serviceLabel ->
                                    onUpdateFilters { current ->
                                        val nextIncluded = toggleMajorServiceSelection(
                                            currentServices = current.services,
                                            serviceLabel = serviceLabel
                                        )
                                        val nextExcluded = if (isMajorServiceSelected(serviceLabel, current.excludedServices)) {
                                            toggleMajorServiceSelection(current.excludedServices, serviceLabel)
                                        } else {
                                            current.excludedServices
                                        }
                                        current.copy(
                                            services = nextIncluded,
                                            excludedServices = nextExcluded
                                        )
                                    }
                                },
                                onToggleExcludeService = { serviceLabel ->
                                    onUpdateFilters { current ->
                                        val nextExcluded = toggleMajorServiceSelection(
                                            currentServices = current.excludedServices,
                                            serviceLabel = serviceLabel
                                        )
                                        val nextIncluded = if (isMajorServiceSelected(serviceLabel, current.services)) {
                                            toggleMajorServiceSelection(current.services, serviceLabel)
                                        } else {
                                            current.services
                                        }
                                        current.copy(
                                            services = nextIncluded,
                                            excludedServices = nextExcluded
                                        )
                                    }
                                },
                                onClear = {
                                    onUpdateFilters { it.copy(services = emptyList(), excludedServices = emptyList()) }
                                }
                            )
                        }

                        // Row 5: Genres (Inline 9x2 unified genre grid; Hold OK to exclude + Match Any/All toggle)
                        item(key = "row_genre") {
                            GenresFilterSectionCard(
                                selectedGenres = filters.genres,
                                excludedGenres = filters.excludedGenres,
                                matchAll = filters.allGenres,
                                onToggleGenre = { genreLabel ->
                                    onUpdateFilters { current ->
                                        val nextIncluded = toggleUnifiedGenreSelection(
                                            currentGenres = current.genres,
                                            genreLabel = genreLabel
                                        )
                                        val nextExcluded = if (isUnifiedGenreSelected(genreLabel, current.excludedGenres)) {
                                            toggleUnifiedGenreSelection(current.excludedGenres, genreLabel)
                                        } else {
                                            current.excludedGenres
                                        }
                                        current.copy(
                                            genres = nextIncluded,
                                            excludedGenres = nextExcluded
                                        )
                                    }
                                },
                                onToggleExcludeGenre = { genreLabel ->
                                    onUpdateFilters { current ->
                                        val nextExcluded = toggleUnifiedGenreSelection(
                                            currentGenres = current.excludedGenres,
                                            genreLabel = genreLabel
                                        )
                                        val nextIncluded = if (isUnifiedGenreSelected(genreLabel, current.genres)) {
                                            toggleUnifiedGenreSelection(current.genres, genreLabel)
                                        } else {
                                            current.genres
                                        }
                                        current.copy(
                                            genres = nextIncluded,
                                            excludedGenres = nextExcluded
                                        )
                                    }
                                },
                                onMatchAllChange = { matchAll ->
                                    onUpdateFilters { it.copy(allGenres = matchAll) }
                                },
                                onClear = {
                                    onUpdateFilters { it.copy(genres = emptyList(), excludedGenres = emptyList()) }
                                }
                            )
                        }

                        // Row 6: Release Date (Renamed from Decade: Recent [past 24mo] -> 2020s..1980s -> <1980, with +/- stepping by 1)
                        item(key = "row_release_date") {
                            val options = TraktFilterOptions.RELEASE_DATES
                            val currentIdx = remember(filters.decade, filters.yearMin, filters.yearMax) {
                                when {
                                    filters.decade != null -> options.indexOfFirst { it.first == filters.decade }.coerceAtLeast(0)
                                    filters.yearMin == null && filters.yearMax == null -> 0
                                    else -> -1
                                }
                            }
                            val releaseDisplay = when {
                                filters.decade == "recent" -> "Recent (Past 24 mo)"
                                filters.decade != null -> TraktFilterOptions.releaseDateLabel(filters.decade)
                                filters.yearMin != null || filters.yearMax != null -> {
                                    val lo = filters.yearMin?.toString() ?: "…"
                                    val hi = filters.yearMax?.toString() ?: "Now"
                                    "$lo – $hi"
                                }
                                else -> "Any"
                            }
                            val isActive = filters.decade != null || filters.yearMin != null || filters.yearMax != null

                            Column(
                                verticalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("trakt_filter_row_release_date")
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Release Date",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        StepNudgeButton(
                                            isPlus = false,
                                            contentDesc = "Previous Release Date option",
                                            testTag = "trakt_release_date_minus",
                                            onClick = {
                                                val baseIdx = if (currentIdx >= 0) currentIdx else 0
                                                val nextIdx = (baseIdx - 1).coerceIn(0, options.lastIndex)
                                                val chosen = options[nextIdx]
                                                onUpdateFilters {
                                                    it.copy(
                                                        decade = chosen.first,
                                                        yearMin = chosen.third.first,
                                                        yearMax = chosen.third.second
                                                    )
                                                }
                                            }
                                        )
                                        StepNudgeButton(
                                            isPlus = true,
                                            contentDesc = "Next Release Date option",
                                            testTag = "trakt_release_date_plus",
                                            onClick = {
                                                val baseIdx = if (currentIdx >= 0) currentIdx else 0
                                                val nextIdx = (baseIdx + 1).coerceIn(0, options.lastIndex)
                                                val chosen = options[nextIdx]
                                                onUpdateFilters {
                                                    it.copy(
                                                        decade = chosen.first,
                                                        yearMin = chosen.third.first,
                                                        yearMax = chosen.third.second
                                                    )
                                                }
                                            }
                                        )
                                    }
                                }
                                DrawerDropdownButtonSurface(
                                    valueText = releaseDisplay,
                                    isHighlighted = isActive,
                                    buttonTag = "trakt_filter_release_date_dropdown_button",
                                    onClick = { activePopup = ActiveFilterPopup.RELEASE_DATE }
                                )
                            }
                        }

                        // Row 7: Runtime (Dropdown)
                        item(key = "row_runtime") {
                            val selectedRuntimeLabel = remember(filters.runtimeMin, filters.runtimeMax) {
                                TraktFilterOptions.RUNTIMES.firstOrNull {
                                    it.third.first == filters.runtimeMin && it.third.second == filters.runtimeMax
                                }?.second ?: when {
                                    filters.runtimeMin != null || filters.runtimeMax != null ->
                                        "${filters.runtimeMin ?: 0}m – ${filters.runtimeMax ?: 240}m"
                                    else -> "Any"
                                }
                            }
                            DrawerDropdownSelectorRow(
                                title = "Runtime",
                                valueText = selectedRuntimeLabel,
                                isHighlighted = filters.runtimeMin != null || filters.runtimeMax != null,
                                rowTag = "trakt_filter_row_runtime",
                                buttonTag = "trakt_filter_runtime_dropdown_button",
                                onClick = { activePopup = ActiveFilterPopup.RUNTIME }
                            )
                        }

                        // Row 8: Maturity Rating (6-step discrete slider + clickable step ticks + Include Unrated/NR switch)
                        item(key = "row_certification") {
                            MaturityRatingFilterSectionCard(
                                maxStep = filters.maturityMaxStep,
                                includeUnrated = filters.includeUnrated,
                                onStepChange = { step ->
                                    onUpdateFilters { it.withMaturityStep(step) }
                                },
                                onIncludeUnratedChange = { enabled ->
                                    onUpdateFilters { it.withIncludeUnrated(enabled) }
                                },
                                onReset = {
                                    onUpdateFilters { it.resetMaturityRating() }
                                }
                            )
                        }

                        // Row 9: Region (Dropdown)
                        item(key = "row_region") {
                            DrawerDropdownSelectorRow(
                                title = "Region",
                                valueText = TraktFilterOptions.regionLabel(filters.region),
                                isHighlighted = filters.region != null,
                                rowTag = "trakt_filter_row_region",
                                buttonTag = "trakt_filter_region_dropdown_button",
                                onClick = { activePopup = ActiveFilterPopup.REGION }
                            )
                        }

                        // Row 10: TMDB Rating Slider (0–10 TMDB rating scale)
                        item(key = "row_tmdb_rating") {
                            val ratingVal = (filters.effectiveTmdbRatingMin ?: 0.0).toFloat().coerceIn(0f, 10f)
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (ratingVal > 0f) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("trakt_filter_row_tmdb_rating")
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
                                            StyleKitIcon(
                                                token = StyleKitIconToken.STAR,
                                                contentDescription = null,
                                                tint = Color(0xFFF5C518),
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = "TMDB Rating (0–10)",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            StepNudgeButton(
                                                isPlus = false,
                                                contentDesc = "Decrease TMDB minimum rating",
                                                testTag = "tmdb_rating_minus",
                                                onClick = {
                                                    val next = ((ratingVal * 2f).roundToInt() - 1).coerceAtLeast(0) / 2.0
                                                    onUpdateFilters {
                                                        it.copy(
                                                            tmdbRatingMin = if (next <= 0.0) null else next,
                                                            traktRatingMin = null
                                                        )
                                                    }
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
                                                contentDesc = "Increase TMDB minimum rating",
                                                testTag = "tmdb_rating_plus",
                                                onClick = {
                                                    val next = ((ratingVal * 2f).roundToInt() + 1).coerceAtMost(20) / 2.0
                                                    onUpdateFilters {
                                                        it.copy(
                                                            tmdbRatingMin = next,
                                                            traktRatingMin = null
                                                        )
                                                    }
                                                }
                                            )
                                        }
                                    }
                                    Slider(
                                        value = ratingVal,
                                        onValueChange = { v ->
                                            val snapped = (v * 2f).roundToInt() / 2.0
                                            onUpdateFilters {
                                                it.copy(
                                                    tmdbRatingMin = if (snapped <= 0.0) null else snapped,
                                                    traktRatingMin = null
                                                )
                                            }
                                        },
                                        valueRange = 0f..10f,
                                        steps = 19,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("tmdb_rating_slider")
                                    )
                                }
                            }
                        }

                        // Row 11: DISPLAY Section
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
                                        StyleKitIcon(
                                            token = StyleKitIconToken.VISIBLE,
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
                                }
                            }
                        }

                        // ADVANCED FILTERS EXTRA SECTIONS (Status appears ONLY in Advanced Filters!)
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
                                        text = "ADVANCED FILTERS",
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

                            // Advanced-Only Row: Status Dropdown
                            item(key = "adv_row_status") {
                                DrawerDropdownSelectorRow(
                                    title = "Status",
                                    valueText = TraktFilterOptions.statusLabel(filters.status),
                                    isHighlighted = filters.status != null,
                                    rowTag = "trakt_filter_row_status",
                                    buttonTag = "trakt_filter_status_dropdown_button",
                                    onClick = { activePopup = ActiveFilterPopup.STATUS }
                                )
                            }

                            // Advanced Dual-Thumb Slider 1: Release Date Year Range (step = 1)
                            item(key = "adv_released_range") {
                                val minYear = (filters.yearMin ?: 1950).coerceIn(1950, 2026)
                                val maxYear = (filters.yearMax ?: 2026).coerceIn(minYear, 2026)
                                DualThumbRangeCard(
                                    title = "Release Date (Years)",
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
                                    nudgeStep = 1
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

                            // Advanced Dual-Thumb Slider 3: TMDB Rating (0.0..10.0)
                            item(key = "adv_ratings_range") {
                                val minRat = (filters.effectiveTmdbRatingMin ?: 0.0).toFloat().coerceIn(0f, 10f)
                                val maxRat = (filters.effectiveTmdbRatingMax ?: 10.0).toFloat().coerceIn(minRat, 10f)
                                DualThumbRangeCard(
                                    title = "TMDB Rating (0–10)",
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
                                                tmdbRatingMin = if (lo <= 0.0) null else lo,
                                                tmdbRatingMax = if (hi >= 10.0) null else hi,
                                                traktRatingMin = null,
                                                traktRatingMax = null
                                            )
                                        }
                                    },
                                    onNudgeMin = { delta ->
                                        val lo = ((minRat * 2f).roundToInt() + delta).coerceIn(0, (maxRat * 2f).roundToInt()) / 2.0
                                        onUpdateFilters {
                                            it.copy(
                                                tmdbRatingMin = if (lo <= 0.0) null else lo,
                                                traktRatingMin = null
                                            )
                                        }
                                    },
                                    onNudgeMax = { delta ->
                                        val hi = ((maxRat * 2f).roundToInt() + delta).coerceIn((minRat * 2f).roundToInt(), 20) / 2.0
                                        onUpdateFilters {
                                            it.copy(
                                                tmdbRatingMax = if (hi >= 10.0) null else hi,
                                                traktRatingMax = null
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
                                            StyleKitIcon(
                                                token = StyleKitIconToken.SHIELD,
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

    // Popup selection dialogs for clean Trakt-like D-pad UX
    if (visible && activePopup != null) {
        when (activePopup) {
            ActiveFilterPopup.SORT -> {
                EmberSortPickerDialog(
                    activeOption = filters.activeSortOption,
                    activeDirection = filters.effectiveSortDirection,
                    onSelectOption = { opt -> onUpdateFilters { it.toggleSort(opt) } },
                    onResetDefault = {
                        onUpdateFilters { it.clearSort() }
                        activePopup = null
                    },
                    onDismiss = { activePopup = null }
                )
            }

            ActiveFilterPopup.WATCHED -> {
                SingleChoiceFilterPopupDialog(
                    title = "Watched Filter",
                    options = TraktFilterOptions.WATCHED_OPTIONS.map { Triple(it.key, it.label, null) },
                    selectedKey = filters.effectiveWatchedFilter.key,
                    optionTagPrefix = "trakt_filter_watched_option",
                    onSelect = { key ->
                        val modeObj = WatchedFilterMode.fromKey(key) ?: WatchedFilterMode.DIM_WATCHED
                        onUpdateFilters { it.withWatchedFilter(modeObj) }
                        activePopup = null
                    },
                    onDismiss = { activePopup = null }
                )
            }

            ActiveFilterPopup.CAM -> {
                SingleChoiceFilterPopupDialog(
                    title = "CAM Releases",
                    options = TraktFilterOptions.CAM_OPTIONS.map { Triple(it.key, it.label, null) },
                    selectedKey = filters.effectiveCamFilter.key,
                    optionTagPrefix = "trakt_filter_cam_option",
                    onSelect = { key ->
                        val modeObj = CamFilterMode.fromKey(key) ?: CamFilterMode.HIDE_CAM
                        onUpdateFilters { it.withCamFilter(modeObj) }
                        activePopup = null
                    },
                    onDismiss = { activePopup = null }
                )
            }

            ActiveFilterPopup.STREAMING_SERVICES -> {
                StreamingServicesPopupDialog(
                    favoriteServicesAlphabetical = favoriteServicesAlpha,
                    otherServicesAlphabetical = otherServicesAlpha,
                    selectedServices = filters.services,
                    onToggleService = { canonical ->
                        onUpdateFilters { current ->
                            val next = current.services
                                .map { StreamingServiceCatalog.canonicalize(it) }
                                .filter { it.isNotBlank() }
                                .toMutableList()
                            val idx = next.indexOfFirst { it.equals(canonical, ignoreCase = true) }
                            if (idx >= 0) next.removeAt(idx) else next.add(canonical)
                            current.copy(services = next)
                        }
                    },
                    onAddFavoriteService = onAddFavoriteStreamingService,
                    onRemoveFavoriteService = onRemoveFavoriteStreamingService,
                    onClearAll = { onUpdateFilters { it.copy(services = emptyList()) } },
                    onDismiss = { activePopup = null }
                )
            }

            ActiveFilterPopup.RELEASE_DATE -> {
                // Present "Recent" FIRST, followed by 2020s..1980s and <1980, with Clear/Any button
                val orderedReleaseOptions = remember {
                    TraktFilterOptions.RELEASE_DATES
                        .filter { it.first != null }
                        .map { (key, label, _) ->
                            val subtitle = if (key == "recent") "Released within the past 24 months" else null
                            Triple(key, label, subtitle)
                        }
                }
                SingleChoiceFilterPopupDialog(
                    title = "Release Date",
                    options = orderedReleaseOptions,
                    selectedKey = filters.decade,
                    optionTagPrefix = "trakt_filter_release_date_option",
                    showClearAny = true,
                    onClearAny = {
                        onUpdateFilters { it.copy(decade = null, yearMin = null, yearMax = null) }
                        activePopup = null
                    },
                    onSelect = { key ->
                        val bounds = TraktFilterOptions.decadeBounds(key)
                        onUpdateFilters {
                            it.copy(
                                decade = key,
                                yearMin = bounds.first,
                                yearMax = bounds.second
                            )
                        }
                        activePopup = null
                    },
                    onDismiss = { activePopup = null }
                )
            }

            ActiveFilterPopup.RUNTIME -> {
                val selectedRuntimeKey = TraktFilterOptions.RUNTIMES.firstOrNull {
                    it.third.first == filters.runtimeMin && it.third.second == filters.runtimeMax
                }?.first
                SingleChoiceFilterPopupDialog(
                    title = "Runtime",
                    options = TraktFilterOptions.RUNTIMES.map { Triple(it.first, it.second, null) },
                    selectedKey = selectedRuntimeKey,
                    optionTagPrefix = "trakt_filter_runtime_option",
                    onSelect = { key ->
                        val bounds = TraktFilterOptions.RUNTIMES.firstOrNull { it.first == key }?.third ?: (null to null)
                        onUpdateFilters { it.copy(runtimeMin = bounds.first, runtimeMax = bounds.second) }
                        activePopup = null
                    },
                    onDismiss = { activePopup = null }
                )
            }

            ActiveFilterPopup.CERTIFICATION -> {
                SingleChoiceFilterPopupDialog(
                    title = "Certification",
                    options = TraktFilterOptions.CERTIFICATIONS.map { Triple(it.first, it.second, null) },
                    selectedKey = filters.certification,
                    optionTagPrefix = "trakt_filter_certification_option",
                    onSelect = { key ->
                        onUpdateFilters { it.copy(certification = key) }
                        activePopup = null
                    },
                    onDismiss = { activePopup = null }
                )
            }

            ActiveFilterPopup.REGION -> {
                SingleChoiceFilterPopupDialog(
                    title = "Region",
                    options = TraktFilterOptions.REGIONS.map { Triple(it.first, it.second, null) },
                    selectedKey = filters.region,
                    optionTagPrefix = "trakt_filter_region_option",
                    onSelect = { key ->
                        onUpdateFilters { it.copy(region = key) }
                        activePopup = null
                    },
                    onDismiss = { activePopup = null }
                )
            }

            ActiveFilterPopup.STATUS -> {
                SingleChoiceFilterPopupDialog(
                    title = "Status (Advanced)",
                    options = TraktFilterOptions.STATUSES.map { Triple(it.first, it.second, null) },
                    selectedKey = filters.status,
                    optionTagPrefix = "trakt_filter_status_option",
                    onSelect = { key ->
                        onUpdateFilters { it.copy(status = key) }
                        activePopup = null
                    },
                    onDismiss = { activePopup = null }
                )
            }

            null -> Unit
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
private fun DrawerDropdownSelectorRow(
    title: String,
    valueText: String,
    isHighlighted: Boolean,
    rowTag: String,
    buttonTag: String,
    trailingHint: String? = null,
    useChevronRight: Boolean = false,
    focusRequester: FocusRequester? = null,
    trailingClear: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(rowTag)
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
                color = if (isHighlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
            )
            if (trailingClear != null) {
                CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                    val clearShape = RoundedCornerShape(8.dp)
                    TextButton(
                        onClick = trailingClear,
                        shape = clearShape,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier
                            .heightIn(min = 26.dp)
                            .tvSelectionOutline(shape = clearShape, focusScale = 1.0f)
                            .testTag("${rowTag}_clear_button")
                    ) {
                        Text(
                            text = "Clear",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
        DrawerDropdownButtonSurface(
            valueText = valueText,
            isHighlighted = isHighlighted,
            buttonTag = buttonTag,
            trailingHint = trailingHint,
            useChevronRight = useChevronRight,
            focusRequester = focusRequester,
            onClick = onClick
        )
    }
}

@Composable
private fun DrawerDropdownButtonSurface(
    valueText: String,
    isHighlighted: Boolean,
    buttonTag: String,
    trailingHint: String? = null,
    useChevronRight: Boolean = false,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(10.dp)

    Surface(
        onClick = onClick,
        interactionSource = interaction,
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(
            width = 1.dp,
            color = if (isHighlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
        ),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 42.dp)
            .let { if (focusRequester != null) it.focusRequester(focusRequester) else it }
            .tvFocusBorderOverlay(focused = focused, shape = shape, focusScale = 1.0f)
            .testTag(buttonTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = valueText,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = if (isHighlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (!trailingHint.isNullOrBlank()) {
                    Text(
                        text = trailingHint,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                StyleKitIcon(
                    token = if (useChevronRight) {
                        StyleKitIconToken.CHEVRON_RIGHT
                    } else {
                        StyleKitIconToken.DROPDOWN
                    },
                    contentDescription = "Select option",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun SingleChoiceFilterPopupDialog(
    title: String,
    options: List<Triple<String?, String, String?>>,
    selectedKey: String?,
    optionTagPrefix: String,
    showClearAny: Boolean = false,
    onClearAny: (() -> Unit)? = null,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .focusGroup()
                    .testTag("${optionTagPrefix}_dialog_list")
            ) {
                items(options, key = { it.first ?: "__any__" }) { (key, label, subtitle) ->
                    val isSelected = selectedKey == key
                    val interaction = remember { MutableInteractionSource() }
                    val focused by interaction.collectIsFocusedAsState()
                    val rowShape = RoundedCornerShape(10.dp)
                    Surface(
                        onClick = { onSelect(key) },
                        interactionSource = interaction,
                        shape = rowShape,
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        border = BorderStroke(
                            1.dp,
                            if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 42.dp)
                            .tvFocusBorderOverlay(focused = focused, shape = rowShape, focusScale = 1.0f)
                            .testTag("${optionTagPrefix}_${key ?: "any"}")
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
                                    text = label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                                if (!subtitle.isNullOrBlank()) {
                                    Text(
                                        text = subtitle,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            if (isSelected) {
                                StyleKitIcon(
                                    token = StyleKitIconToken.CHECK,
                                    contentDescription = "Selected",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        },
        dismissButton = {
            if (showClearAny && onClearAny != null) {
                TextButton(
                    onClick = onClearAny,
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .tvSelectionOutline(shape = RoundedCornerShape(10.dp), focusScale = 1.0f)
                        .testTag("${optionTagPrefix}_clear_any")
                ) {
                    Text("Any (Clear)")
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 40.dp)
                    .tvSelectionOutline(shape = RoundedCornerShape(10.dp), focusScale = 1.0f)
            ) {
                Text("Close")
            }
        }
    )
}

/**
 * Multi-select Streaming Services 2-column grid dialog (styled after GenreSelection2x10Dialog):
 * - Organizes Favorites and More Services (A–Z) into a spacious 2-column TV grid.
 * - Lists English-primary services strictly alphabetically under "FAVORITES" (including "Hallmark"
 *   aggregating Hallmark Channel, Hallmark Mystery, Hallmark Family, and Hallmark+) followed by
 *   an expandable alphabetical 2-column "More Services (A–Z)" sub-list.
 * - Includes an inline search input inside the dialog to filter services live (click-to-open keyboard).
 * - Long-Press OK on a non-favorite service adds it to Favorites; Long-Press OK on a favorited
 *   service opens a "Remove From Favorites" confirmation dialog.
 */
@Composable
internal fun StreamingServicesPopupDialog(
    favoriteServicesAlphabetical: List<String>,
    otherServicesAlphabetical: List<String>,
    selectedServices: List<String>,
    onToggleService: (String) -> Unit,
    onAddFavoriteService: (String) -> Unit,
    onRemoveFavoriteService: (String) -> Unit,
    onClearAll: () -> Unit,
    onDismiss: () -> Unit
) {
    val selectedLower = remember(selectedServices) {
        selectedServices.map { StreamingServiceCatalog.canonicalize(it).lowercase(Locale.US) }.toSet()
    }
    var searchQuery by remember { mutableStateOf("") }
    var searchEditing by remember { mutableStateOf(false) }
    var pendingRemoveFavorite by remember { mutableStateOf<String?>(null) }
    var moreExpanded by remember { mutableStateOf(otherServicesAlphabetical.any { it.lowercase(Locale.US) in selectedLower }) }
    val searchInputRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    val trimmedQuery = searchQuery.trim()
    val filteredFavorites = remember(favoriteServicesAlphabetical, trimmedQuery) {
        if (trimmedQuery.isEmpty()) favoriteServicesAlphabetical
        else favoriteServicesAlphabetical.filter { it.contains(trimmedQuery, ignoreCase = true) }
    }
    val filteredOthers = remember(otherServicesAlphabetical, trimmedQuery) {
        if (trimmedQuery.isEmpty()) otherServicesAlphabetical
        else otherServicesAlphabetical.filter { it.contains(trimmedQuery, ignoreCase = true) }
    }
    val favoriteRows = remember(filteredFavorites) { filteredFavorites.chunked(2) }
    val otherRows = remember(filteredOthers) { filteredOthers.chunked(2) }
    val effectiveMoreExpanded = moreExpanded || trimmedQuery.isNotEmpty()

    LaunchedEffect(searchEditing) {
        if (searchEditing) {
            searchInputRequester.safeRequestFocusAfterFrame()
            keyboardController?.show()
        }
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
                .widthIn(min = 560.dp, max = 680.dp)
                .padding(horizontal = 24.dp, vertical = 12.dp)
                .testTag("streaming_services_2col_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 12.dp)
                    .focusGroup(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Header matching GenreSelection2x10Dialog
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        StyleKitIcon(
                            token = StyleKitIconToken.FILTER,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Column {
                            Text(
                                text = if (selectedServices.isEmpty()) {
                                    "Streaming Services"
                                } else {
                                    "Streaming Services (${selectedServices.size})"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Long-press OK to add or remove a service from Favorites.",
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
                        if (selectedServices.isNotEmpty()) {
                            OutlinedButton(
                                onClick = onClearAll,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier
                                    .heightIn(min = 32.dp)
                                    .tvSelectionOutline(shape = TrakrStyle.PillShape, focusScale = 1.0f)
                                    .testTag("trakt_filter_services_clear_button")
                            ) {
                                Text(
                                    text = "Clear All",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        Button(
                            onClick = onDismiss,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            modifier = Modifier
                                .heightIn(min = 32.dp)
                                .tvSelectionOutline(shape = TrakrStyle.PillShape, focusScale = 1.0f)
                                .testTag("streaming_services_popup_done")
                        ) {
                            StyleKitIcon(
                                token = StyleKitIconToken.CLEAR,
                                contentDescription = "Close streaming services",
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("Done", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }

                // Inline Search Input inside Streaming Services dialog (click to open keyboard; focus never triggers keyboard)
                if (!searchEditing && searchQuery.isEmpty()) {
                    val searchTriggerInteraction = remember { MutableInteractionSource() }
                    val searchTriggerFocused by searchTriggerInteraction.collectIsFocusedAsState()
                    val searchShape = TrakrStyle.ChipShape
                    Surface(
                        onClick = { searchEditing = true },
                        interactionSource = searchTriggerInteraction,
                        shape = searchShape,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(
                            1.dp,
                            if (searchTriggerFocused) Color.Transparent else MaterialTheme.colorScheme.outline
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 36.dp)
                            .tvFocusBorderOverlay(focused = searchTriggerFocused, shape = searchShape, focusScale = 1.0f)
                            .testTag("streaming_services_search_input")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            StyleKitIcon(
                                token = StyleKitIconToken.SEARCH,
                                contentDescription = "Search streaming services",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Search streaming services...",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                } else {
                    val searchFieldShape = TrakrStyle.ChipShape
                    Surface(
                        shape = searchFieldShape,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            StyleKitIcon(
                                token = StyleKitIconToken.SEARCH,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(15.dp)
                            )
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodySmall.copy(
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(
                                    onSearch = {
                                        searchEditing = false
                                        keyboardController?.hide()
                                    },
                                    onDone = {
                                        searchEditing = false
                                        keyboardController?.hide()
                                    }
                                ),
                                decorationBox = { inner ->
                                    Box(modifier = Modifier.fillMaxWidth()) {
                                        if (searchQuery.isEmpty()) {
                                            Text(
                                                text = "Search streaming services...",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        inner()
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .focusRequester(searchInputRequester)
                                    .onPreviewKeyEvent { keyEvent ->
                                        if (keyEvent.type == KeyEventType.KeyDown &&
                                            (keyEvent.key == Key.Back || keyEvent.key == Key.Escape)
                                        ) {
                                            searchEditing = false
                                            keyboardController?.hide()
                                            true
                                        } else {
                                            false
                                        }
                                    }
                                    .testTag("streaming_services_search_input")
                            )
                            Surface(
                                onClick = {
                                    searchQuery = ""
                                    searchEditing = false
                                    keyboardController?.hide()
                                },
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier
                                    .size(24.dp)
                                    .tvSelectionOutline(shape = CircleShape, focusScale = 1.0f)
                                    .testTag("streaming_services_search_clear")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    StyleKitIcon(
                                        token = StyleKitIconToken.CLEAR,
                                        contentDescription = "Clear search",
                                        tint = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // 2-Column Grid LazyColumn (matches GenreSelection2x10Dialog paired rows)
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp)
                        .focusGroup()
                        .testTag("streaming_services_popup_list")
                ) {
                    if (favoriteRows.isNotEmpty()) {
                        item(key = "hdr_favorites") {
                            Text(
                                text = "FAVORITES",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.7.sp,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .padding(top = 2.dp, bottom = 2.dp)
                                    .testTag("streaming_services_favorites_header")
                            )
                        }

                        items(
                            count = favoriteRows.size,
                            key = { idx -> "fav_row_${favoriteRows[idx].joinToString("_")}" }
                        ) { rowIndex ->
                            val rowPair = favoriteRows[rowIndex]
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("streaming_services_fav_row_$rowIndex"),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val leftCanonical = StreamingServiceCatalog.canonicalize(rowPair[0])
                                ServiceToggleTile(
                                    label = leftCanonical,
                                    selected = leftCanonical.lowercase(Locale.US) in selectedLower,
                                    isFavorite = true,
                                    testTag = "trakt_filter_service_${StreamingServiceCatalog.slugFor(leftCanonical)}",
                                    onClick = { onToggleService(leftCanonical) },
                                    onLongPress = { pendingRemoveFavorite = leftCanonical },
                                    modifier = Modifier.weight(1f)
                                )
                                if (rowPair.size > 1) {
                                    val rightCanonical = StreamingServiceCatalog.canonicalize(rowPair[1])
                                    ServiceToggleTile(
                                        label = rightCanonical,
                                        selected = rightCanonical.lowercase(Locale.US) in selectedLower,
                                        isFavorite = true,
                                        testTag = "trakt_filter_service_${StreamingServiceCatalog.slugFor(rightCanonical)}",
                                        onClick = { onToggleService(rightCanonical) },
                                        onLongPress = { pendingRemoveFavorite = rightCanonical },
                                        modifier = Modifier.weight(1f)
                                    )
                                } else {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }

                    if (otherRows.isNotEmpty()) {
                        item(key = "hdr_more_services_sublist") {
                            val subInteraction = remember { MutableInteractionSource() }
                            val subFocused by subInteraction.collectIsFocusedAsState()
                            val subShape = TrakrStyle.ChipShape
                            Surface(
                                onClick = { moreExpanded = !moreExpanded },
                                interactionSource = subInteraction,
                                shape = subShape,
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f),
                                border = BorderStroke(
                                    1.dp,
                                    if (subFocused) Color.Transparent else MaterialTheme.colorScheme.outline
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp)
                                    .heightIn(min = 38.dp)
                                    .tvFocusBorderOverlay(focused = subFocused, shape = subShape, focusScale = 1.0f)
                                    .testTag("streaming_services_more_sublist_toggle")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "More Services (A–Z) • ${filteredOthers.size}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    StyleKitIcon(
                                        token = if (effectiveMoreExpanded) StyleKitIconToken.EXPAND_LESS else StyleKitIconToken.EXPAND_MORE,
                                        contentDescription = if (effectiveMoreExpanded) "Collapse more services" else "Expand more services",
                                        tint = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        if (effectiveMoreExpanded) {
                            items(
                                count = otherRows.size,
                                key = { idx -> "other_row_${otherRows[idx].joinToString("_")}" }
                            ) { rowIndex ->
                                val rowPair = otherRows[rowIndex]
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("streaming_services_other_row_$rowIndex"),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    val leftCanonical = StreamingServiceCatalog.canonicalize(rowPair[0])
                                    ServiceToggleTile(
                                        label = leftCanonical,
                                        selected = leftCanonical.lowercase(Locale.US) in selectedLower,
                                        isFavorite = false,
                                        testTag = "trakt_filter_service_${StreamingServiceCatalog.slugFor(leftCanonical)}",
                                        onClick = { onToggleService(leftCanonical) },
                                        onLongPress = { onAddFavoriteService(leftCanonical) },
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (rowPair.size > 1) {
                                        val rightCanonical = StreamingServiceCatalog.canonicalize(rowPair[1])
                                        ServiceToggleTile(
                                            label = rightCanonical,
                                            selected = rightCanonical.lowercase(Locale.US) in selectedLower,
                                            isFavorite = false,
                                            testTag = "trakt_filter_service_${StreamingServiceCatalog.slugFor(rightCanonical)}",
                                            onClick = { onToggleService(rightCanonical) },
                                            onLongPress = { onAddFavoriteService(rightCanonical) },
                                            modifier = Modifier.weight(1f)
                                        )
                                    } else {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }

                    if (filteredFavorites.isEmpty() && filteredOthers.isEmpty()) {
                        item(key = "services_empty_match") {
                            Text(
                                text = "No matching streaming services for \"$trimmedQuery\".",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 12.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    // Confirmation dialog when Long-Pressing OK on a Favorited streaming service
    pendingRemoveFavorite?.let { serviceName ->
        AlertDialog(
            onDismissRequest = { pendingRemoveFavorite = null },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = TrakrStyle.DialogShape,
            modifier = Modifier.testTag("remove_favorite_service_dialog"),
            title = {
                Text(
                    text = "Remove From Favorites",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Text(
                    text = "Remove \"$serviceName\" from your Favorites streaming services list?",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingRemoveFavorite = null },
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .tvSelectionOutline(shape = TrakrStyle.ChipShape, focusScale = 1.0f)
                        .testTag("cancel_remove_favorite_service")
                ) {
                    Text("Cancel")
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRemoveFavoriteService(serviceName)
                        pendingRemoveFavorite = null
                    },
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .tvSelectionOutline(shape = TrakrStyle.ChipShape, focusScale = 1.0f)
                        .testTag("confirm_remove_favorite_service")
                ) {
                    Text("Remove From Favorites")
                }
            }
        )
    }
}

@Composable
private fun ServiceToggleTile(
    label: String,
    selected: Boolean,
    isFavorite: Boolean,
    testTag: String,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = TrakrStyle.ChipShape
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
            .height(36.dp)
            .tvFocusBorderOverlay(focused = focused, shape = shape, focusScale = 1.0f)
            .tvLongPressOk(onLongPress = onLongPress)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (isFavorite) {
                    StyleKitIcon(
                        token = StyleKitIconToken.STAR,
                        contentDescription = "Favorite service",
                        tint = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(13.dp)
                    )
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.5.sp),
                    fontWeight = if (selected || focused) FontWeight.Bold else FontWeight.Medium,
                    color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (selected) {
                StyleKitIcon(
                    token = StyleKitIconToken.CHECK,
                    contentDescription = "$label selected",
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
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
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        Surface(
            onClick = onClick,
            interactionSource = interaction,
            shape = shape,
            color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
            modifier = modifier
                .height(32.dp)
                .tvFocusBorderOverlay(focused = focused, shape = shape, focusScale = 1.0f)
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
                    color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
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
            .tvFocusBorderOverlay(focused = focused, shape = shape, focusScale = 1.0f)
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
                    color = MaterialTheme.colorScheme.onSurface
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
                    color = MaterialTheme.colorScheme.onSurface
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
                color = MaterialTheme.colorScheme.onSurface,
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
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        Surface(
            onClick = onClick,
            interactionSource = interaction,
            shape = shape,
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(1.dp, if (focused) Color.Transparent else MaterialTheme.colorScheme.outline),
            modifier = Modifier
                .size(26.dp)
                .tvFocusBorderOverlay(focused = focused, shape = shape, focusScale = 1.0f)
                .testTag(testTag)
        ) {
            Box(contentAlignment = Alignment.Center) {
                StyleKitIcon(
                    token = if (isPlus) StyleKitIconToken.ADD else StyleKitIconToken.REMOVE,
                    contentDescription = contentDesc,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(13.dp)
                )
            }
        }
    }
}
