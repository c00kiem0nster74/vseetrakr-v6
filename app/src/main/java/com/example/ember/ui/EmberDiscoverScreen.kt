package com.example.ember.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.speech.RecognizerIntent
import android.view.inputmethod.InputMethodManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.BookmarkAdded
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.repository.CuratedDiscoverItem
import com.example.data.repository.DiscoverCategory
import com.example.data.repository.MetadataRepository
import com.example.data.repository.WatchProgressRepository
import com.example.ember.DrillDownReturnTarget
import com.example.ember.EmberCard
import com.example.ember.EmberFilters
import com.example.ember.EmberScreen
import com.example.ember.EmberUiState
import com.example.ember.FocusedMediaFocusMode
import com.example.ember.FocusedMediaHeroUiModel
import com.example.ui.components.tvFocusBorderOverlay
import com.example.ui.components.tvSelectionOutline
import kotlinx.coroutines.yield
import java.util.Locale

private val DiscoverImdbGold = Color(0xFFF5C518)

@Composable
fun EmberDiscoverScreen(
    state: EmberUiState,
    onSelectCategory: (String, DiscoverCategory) -> Unit,
    onQueryChange: (String) -> Unit,
    onUpdateFilters: ((EmberFilters) -> EmberFilters) -> Unit,
    onResetFilters: () -> Unit,
    onRefresh: () -> Unit,
    onOpenTitle: (EmberCard) -> Unit,
    onItemFocused: (CuratedDiscoverItem) -> Unit,
    onQuickToggleWatchlist: (EmberCard) -> Unit,
    onPlayTrailer: (CuratedDiscoverItem) -> Unit,
    onShowMessage: (String) -> Unit,
    onOpenTraktFilters: (() -> Unit)? = null,
    onSelectTheatreFilter: (String) -> Unit = {},
    onToggleReleaseReminder: (CuratedDiscoverItem) -> Unit = {},
    onOpenInlineTrailer: (CuratedDiscoverItem) -> Unit = onPlayTrailer,
    onCloseInlineTrailer: () -> Unit = {},
    onLongPressCard: (EmberCard) -> Unit = {},
    onOpenTitleFromCategory: ((categoryKey: String, card: EmberCard) -> Unit)? = null,
    pendingReturnTarget: DrillDownReturnTarget? = state.pendingDrillDownReturn,
    onConsumeReturnTarget: () -> Unit = {},
    onAutoRefreshLists: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val activeMediaType = state.discoverMediaType.lowercase(Locale.US)
    val selectedMediaPillType: String? = when (activeMediaType) {
        "show" -> "show"
        "movie" -> "movie"
        else -> null
    }
    val availableCategories = remember(activeMediaType) {
        DiscoverCategory.topBarCategories(activeMediaType)
    }
    val isTheatreGuideMode = state.discoverCategory == DiscoverCategory.IN_THEATRES_NOW &&
        !activeMediaType.equals("show", ignoreCase = true)
    val isComingSoonOrInTheatres = state.discoverCategory == DiscoverCategory.COMING_SOON ||
        state.discoverCategory == DiscoverCategory.IN_THEATRES_NOW

    val keyboardController = LocalSoftwareKeyboardController.current
    val hostView = LocalView.current
    var isAdvancedFiltersExpanded by remember { mutableStateOf(false) }
    val searchFocusRequester = remember { FocusRequester() }
    val gridState = rememberLazyGridState()
    val cardFocusRequesters = remember { mutableMapOf<String, FocusRequester>() }
    val activeDiscoverReturnTarget = remember(pendingReturnTarget) {
        pendingReturnTarget?.takeIf { it.screen == EmberScreen.Discover }
    }

    LaunchedEffect(Unit) {
        onAutoRefreshLists()
    }

    val showTvKeyboard = remember(hostView, keyboardController) {
        {
            keyboardController?.show()
            val imm = hostView.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.showSoftInput(hostView, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    val voiceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
            if (!spoken.isNullOrBlank()) {
                onQueryChange(spoken)
                onShowMessage("Filtering Discover for \"$spoken\"")
            }
        }
    }

    val watchedKeys = remember(
        state.movieWatchedMap,
        state.showWatchedMap,
        state.traktWatchedMovieKeys,
        state.traktWatchedShowKeys
    ) { state.watchedMediaKeys() }

    val watchlistKeys = remember(
        state.watchlistMediaKeys,
        state.watchlistMembershipByKey,
        state.vseeLists,
        state.traktWatchlist,
        state.traktCustomLists
    ) { state.allWatchlistMediaKeys() }

    val filteredItems = remember(
        state.discoverItems,
        state.discoverQuery,
        state.discoverFilters,
        watchedKeys,
        watchlistKeys
    ) {
        com.example.ember.EmberCardFilterEngine.filterDiscoverItems(
            items = state.discoverItems,
            query = state.discoverQuery,
            filters = state.discoverFilters,
            watchedKeys = watchedKeys,
            watchlistedKeys = watchlistKeys
        )
    }

    val focusedItem = remember(state.focusedDiscoverItem, filteredItems) {
        state.focusedDiscoverItem?.takeIf { f -> filteredItems.any { it.card.key == f.card.key } }
            ?: filteredItems.firstOrNull()
    }

    LaunchedEffect(state.discoverCategory, activeMediaType, state.discoverFilters, state.discoverQuery) {
        runCatching { gridState.scrollToItem(0) }
        val focusedStillVisible = state.focusedDiscoverItem != null &&
            filteredItems.any { it.card.key == state.focusedDiscoverItem.card.key }
        if (!focusedStillVisible && filteredItems.isNotEmpty()) {
            onItemFocused(filteredItems.first())
        }
    }

    LaunchedEffect(filteredItems.firstOrNull()?.card?.key, state.focusedDiscoverItem?.card?.key) {
        if (state.focusedDiscoverItem == null && filteredItems.isNotEmpty()) {
            onItemFocused(filteredItems.first())
        }
    }

    val resolvedHero: FocusedMediaHeroUiModel? = remember(state.focusedDiscoverHero, focusedItem) {
        val existing = state.focusedDiscoverHero
        if (existing != null && (focusedItem == null || existing.cardKey == focusedItem.card.key)) {
            existing
        } else {
            focusedItem?.let { item ->
                val card = item.card
                FocusedMediaHeroUiModel(
                    cardKey = card.key,
                    title = card.title,
                    isShow = card.isShow,
                    yearDisplay = card.year?.toString().orEmpty(),
                    contentRating = item.mpaaRating.trim(),
                    imdbRating = item.imdbRating.ifBlank {
                        card.imdb?.takeIf { it > 0.0 }?.let { String.format(Locale.US, "%.1f", it) }.orEmpty()
                    },
                    description = item.overview,
                    runtimeDisplay = MetadataRepository.formatRuntimeCompact(
                        item.runtimeMinutes.takeIf { it > 0 } ?: (card.runtime ?: 0)
                    ),
                    originalAirDate = item.expectedReleaseLabel.ifBlank {
                        WatchProgressRepository.formatIsoAirDate(item.releaseDate)
                    },
                    posterUrl = card.posterAt(342),
                    focusMode = if (card.isShow) FocusedMediaFocusMode.TOP_LEVEL_SHOW else FocusedMediaFocusMode.MOVIE,
                    focusKey = "discover:${card.key}"
                )
            }
        }
    }

    // Restore focus directly back to the previously opened card when returning from EmberTitleOverlay
    LaunchedEffect(activeDiscoverReturnTarget?.token, filteredItems.size) {
        val target = activeDiscoverReturnTarget ?: return@LaunchedEffect
        val idx = filteredItems.indexOfFirst { it.card.key == target.cardKey }
        if (idx >= 0) {
            onItemFocused(filteredItems[idx])
            runCatching { gridState.scrollToItem(idx) }
            yield()
            withFrameNanos { }
            runCatching { cardFocusRequesters[target.cardKey]?.requestFocus() }
        }
        onConsumeReturnTarget()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 6.dp)
            .testTag("ember_discover_screen"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 1. Single-Row Home-Matched Top Bar:
        // [All | Shows | Movies]  [Filters (N)]  [Search_____]  (X) (Mic) (Refresh)   [Clock overlay]
        val pillShape = RoundedCornerShape(50)
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp)
                .padding(end = GlobalClockHeaderClearanceEnd)
                .focusGroup()
                .testTag("discover_top_bar"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MediaTypeSegmentedPills(
                selectedType = selectedMediaPillType,
                onSelectType = { chosen ->
                    val nextMedia = chosen ?: "all"
                    val nextCat = if (nextMedia == "show" && state.discoverCategory == DiscoverCategory.IN_THEATRES_NOW) {
                        DiscoverCategory.FULL_CATALOG
                    } else {
                        state.discoverCategory
                    }
                    onSelectCategory(nextMedia, nextCat)
                }
            )

            // Filters button with active count badge (matches Home pill)
            if (onOpenTraktFilters != null) {
                val filterInteraction = remember { MutableInteractionSource() }
                val filterFocused by filterInteraction.collectIsFocusedAsState()
                val activeCount = state.discoverFilters.activeFilterCount
                Surface(
                    onClick = onOpenTraktFilters,
                    interactionSource = filterInteraction,
                    shape = pillShape,
                    color = if (activeCount > 0) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                    border = BorderStroke(
                        1.dp,
                        if (activeCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                    ),
                    modifier = Modifier
                        .height(34.dp)
                        .tvFocusBorderOverlay(focused = filterFocused, shape = pillShape, focusScale = 1.0f)
                        .testTag("open_trakt_filters_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = "Open Filters",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = if (activeCount > 0) "Filters ($activeCount)" else "Filters",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            } else {
                val sliderInteraction = remember { MutableInteractionSource() }
                val sliderFocused by sliderInteraction.collectIsFocusedAsState()
                val activeCount = state.discoverFilters.activeFilterCount
                val sliderActive = isAdvancedFiltersExpanded || activeCount > 0
                Surface(
                    onClick = { isAdvancedFiltersExpanded = !isAdvancedFiltersExpanded },
                    interactionSource = sliderInteraction,
                    shape = pillShape,
                    color = if (sliderActive) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(
                        1.dp,
                        if (sliderActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                    ),
                    modifier = Modifier
                        .height(34.dp)
                        .tvFocusBorderOverlay(focused = sliderFocused, shape = pillShape, focusScale = 1.0f)
                        .testTag("filter_slider_toggle_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = if (isAdvancedFiltersExpanded) "Hide filters" else "Show filters",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = if (activeCount > 0) "Filters ($activeCount)" else "Filters",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            if (!isTheatreGuideMode) {
                EmberSortPickerButton(
                    filters = state.discoverFilters,
                    onToggleSort = { option -> onUpdateFilters { it.toggleSort(option) } },
                    onClearSort = { onUpdateFilters { it.clearSort() } },
                    testTag = "discover_sort_picker_button"
                )
            }

            // Always-visible sleek Search input matching Home Screen
            val searchInteraction = remember { MutableInteractionSource() }
            val searchFocused by searchInteraction.collectIsFocusedAsState()
            val searchShape = RoundedCornerShape(10.dp)
            Surface(
                shape = searchShape,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (searchFocused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp)
                    .tvFocusBorderOverlay(focused = searchFocused, shape = searchShape, focusScale = 1.0f)
                    .testTag("discover_search_trigger")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = "Search Discover",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp)
                    )
                    BasicTextField(
                        value = state.discoverQuery,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        interactionSource = searchInteraction,
                        textStyle = MaterialTheme.typography.labelMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = { keyboardController?.hide() }
                        ),
                        decorationBox = { innerTextField ->
                            Box(
                                contentAlignment = Alignment.CenterStart,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                if (state.discoverQuery.isEmpty()) {
                                    Text(
                                        text = "Search Discover",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                }
                                innerTextField()
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(searchFocusRequester)
                            .onPreviewKeyEvent { ev ->
                                when {
                                    ev.type == KeyEventType.KeyDown && ev.key == Key.Back -> {
                                        keyboardController?.hide()
                                        false
                                    }
                                    ev.type == KeyEventType.KeyDown &&
                                        (ev.key == Key.DirectionCenter || ev.key == Key.Enter) -> {
                                        showTvKeyboard()
                                        true
                                    }
                                    else -> false
                                }
                            }
                            .testTag("discover_search_input")
                    )
                }
            }

            // Clear (X) circular icon button
            val clearInteraction = remember { MutableInteractionSource() }
            val clearFocused by clearInteraction.collectIsFocusedAsState()
            Surface(
                onClick = {
                    if (state.discoverQuery.isNotEmpty()) {
                        onQueryChange("")
                    } else if (state.discoverFilters.advancedFilterCount > 0) {
                        onResetFilters()
                    }
                    keyboardController?.hide()
                },
                interactionSource = clearInteraction,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .size(34.dp)
                    .tvFocusBorderOverlay(focused = clearFocused, shape = CircleShape, focusScale = 1.0f)
                    .testTag("discover_search_clear_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Clear,
                        contentDescription = "Clear search",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            // Voice Mic circular icon button
            val voiceInteraction = remember { MutableInteractionSource() }
            val voiceFocused by voiceInteraction.collectIsFocusedAsState()
            Surface(
                onClick = {
                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        putExtra(RecognizerIntent.EXTRA_PROMPT, "Say a title to filter Discover")
                    }
                    try {
                        voiceLauncher.launch(intent)
                    } catch (_: ActivityNotFoundException) {
                        onShowMessage("Voice search is not available on this device.")
                    }
                },
                interactionSource = voiceInteraction,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .size(34.dp)
                    .tvFocusBorderOverlay(focused = voiceFocused, shape = CircleShape, focusScale = 1.0f)
                    .testTag("discover_voice_search_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Mic,
                        contentDescription = "Voice search",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            // Refresh circular icon button
            val refreshInteraction = remember { MutableInteractionSource() }
            val refreshFocused by refreshInteraction.collectIsFocusedAsState()
            Surface(
                onClick = onRefresh,
                interactionSource = refreshInteraction,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .size(34.dp)
                    .tvFocusBorderOverlay(focused = refreshFocused, shape = CircleShape, focusScale = 1.0f)
                    .testTag("discover_refresh_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Refresh",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        if (isAdvancedFiltersExpanded && !isTheatreGuideMode) {
            EmberBasicAndAdvancedFilterBar(
                filters = state.discoverFilters,
                facets = state.facets,
                isAdvancedExpanded = true,
                onToggleAdvanced = { isAdvancedFiltersExpanded = false },
                onUpdateFilters = onUpdateFilters,
                onResetFilters = onResetFilters,
                showMediaPills = false,
                showSliderButton = false,
                showResetAction = false
            )
        }

        // 2. Horizontal Category Pills Strip (mirrors Home's Rail Selector Strip)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp)
                .focusGroup(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DiscoverCategoryChipsRow(
                categories = availableCategories,
                selectedCategory = state.discoverCategory,
                mediaType = activeMediaType,
                onSelectCategory = { cat -> onSelectCategory(activeMediaType, cat) },
                modifier = Modifier.weight(1f)
            )
            if (!isTheatreGuideMode && (state.discoverQuery.isNotBlank() || state.discoverFilters.advancedFilterCount > 0)) {
                val resetInteraction = remember { MutableInteractionSource() }
                val resetFocused by resetInteraction.collectIsFocusedAsState()
                val resetShape = RoundedCornerShape(10.dp)
                Surface(
                    onClick = onResetFilters,
                    interactionSource = resetInteraction,
                    shape = resetShape,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .height(34.dp)
                        .tvFocusBorderOverlay(focused = resetFocused, shape = resetShape, focusScale = 1.0f)
                        .testTag("discover_reset_filters_button")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = "Reset",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
        } // end LocalMinimumInteractiveComponentSize for top bar + category strip

        // Dedicated Theatre Guide content when "In Theatres" is active
        if (isTheatreGuideMode) {
            EmberTheatreGuideScreen(
                state = state,
                onSelectFilter = onSelectTheatreFilter,
                onQueryChange = onQueryChange,
                onRefresh = onRefresh,
                onOpenTitle = onOpenTitle,
                onItemFocused = onItemFocused,
                onQuickToggleWatchlist = onQuickToggleWatchlist,
                onToggleReleaseReminder = onToggleReleaseReminder,
                onOpenInlineTrailer = onOpenInlineTrailer,
                onCloseInlineTrailer = onCloseInlineTrailer,
                onPlayExternalTrailer = onPlayTrailer,
                onOpenTraktFilters = onOpenTraktFilters,
                onLongPressCard = onLongPressCard,
                modifier = Modifier.weight(1f)
            )
            return
        }

        // 3. Fixed Ambient Hero Info Zone (non-selectable display banner matching Home Screen)
        NaboFocusedHeroBanner(
            hero = resolvedHero,
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.26f)
                .heightIn(min = 136.dp, max = 172.dp)
        )

        // 4. Compact Focused-Item Quick Actions & Rating Badges Strip (actionable chips remain focusable)
        focusedItem?.let { item ->
            val mediaKey = item.card.toProgressMediaKey()
            val isInWatchlist = mediaKey in watchlistKeys || item.card.key in watchlistKeys
            val resolvedMilestone = item.milestoneBadgeLabel
                ?: state.episodeMilestonesByShowKey[mediaKey]?.primaryLabel
            val rtScoreText = item.rottenTomatoes.ifBlank {
                item.card.rt?.takeIf { it > 0.0 }?.let { "${it.toInt()}%" }.orEmpty()
            }
            val metaScoreText = item.metascore.trim()
            val showTrailerBtn = isComingSoonOrInTheatres || !item.youtubeTrailerKey.isNullOrBlank()

            CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .focusGroup()
                    .testTag("discover_focused_action_bar"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val wlInteraction = remember { MutableInteractionSource() }
                val wlFocused by wlInteraction.collectIsFocusedAsState()
                Surface(
                    onClick = { onQuickToggleWatchlist(item.card) },
                    interactionSource = wlInteraction,
                    shape = pillShape,
                    color = if (isInWatchlist) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.primary,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .height(32.dp)
                        .tvFocusBorderOverlay(focused = wlFocused, shape = pillShape, focusScale = 1.0f)
                        .testTag("discover_quick_watchlist_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = if (isInWatchlist) Icons.Default.BookmarkAdded else Icons.Default.BookmarkAdd,
                            contentDescription = null,
                            tint = if (isInWatchlist) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (isInWatchlist) "In Watchlist" else "+ Watchlist",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (isInWatchlist) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onPrimary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                val openInteraction = remember { MutableInteractionSource() }
                val openFocused by openInteraction.collectIsFocusedAsState()
                Surface(
                    onClick = { onOpenTitle(item.card) },
                    interactionSource = openInteraction,
                    shape = pillShape,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .height(32.dp)
                        .tvFocusBorderOverlay(focused = openFocused, shape = pillShape, focusScale = 1.0f)
                        .testTag("discover_open_details_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = "Details",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Details",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                if (showTrailerBtn) {
                    val trailerInteraction = remember { MutableInteractionSource() }
                    val trailerFocused by trailerInteraction.collectIsFocusedAsState()
                    Surface(
                        onClick = { onPlayTrailer(item) },
                        interactionSource = trailerInteraction,
                        shape = pillShape,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.7f)),
                        modifier = Modifier
                            .height(32.dp)
                            .tvFocusBorderOverlay(focused = trailerFocused, shape = pillShape, focusScale = 1.0f)
                            .testTag("discover_play_trailer_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = "Trailer",
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "Trailer",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                if (rtScoreText.isNotBlank()) {
                    RottenTomatoesBadge(
                        scoreText = rtScoreText,
                        compact = true
                    )
                }

                if (metaScoreText.isNotBlank()) {
                    MetacriticBadge(
                        scoreText = metaScoreText,
                        compact = true
                    )
                }

                if (isComingSoonOrInTheatres) {
                    val releaseLabel = item.expectedReleaseLabel.ifBlank {
                        WatchProgressRepository.formatIsoAirDate(item.releaseDate)
                    }.ifBlank { "TBA" }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                        modifier = Modifier.testTag("discover_release_date_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CalendarMonth,
                                contentDescription = "Expected release date",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "Expected: $releaseLabel",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    val imdbScore = item.imdbRating.ifBlank {
                        item.card.imdb?.takeIf { it > 0.0 }?.let { String.format(Locale.US, "%.1f", it) }.orEmpty()
                    }
                    if (imdbScore.isNotBlank() || item.imdbId.isNotBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, DiscoverImdbGold.copy(alpha = 0.55f)),
                            modifier = Modifier.testTag("discover_imdb_info_pill")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Star,
                                    contentDescription = "IMDb rating",
                                    tint = DiscoverImdbGold,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = buildString {
                                        append("IMDb ")
                                        if (imdbScore.isNotBlank()) append(imdbScore)
                                        if (item.imdbId.isNotBlank()) {
                                            if (imdbScore.isNotBlank()) append(" • ")
                                            append(item.imdbId)
                                        }
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }

                if (!resolvedMilestone.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.6f)),
                        modifier = Modifier.testTag("discover_focused_milestone_pill")
                    ) {
                        Text(
                            text = resolvedMilestone,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                if (state.discoverCategory == DiscoverCategory.SEASONAL_PICKS) {
                    val activeHoliday = item.holidayTag ?: state.activeSeasonalHoliday
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.55f)),
                        modifier = Modifier.testTag("discover_active_seasonal_pill")
                    ) {
                        Text(
                            text = "${activeHoliday.displayName} • ${activeHoliday.windowLabel}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                Spacer(Modifier.weight(1f))
                Text(
                    text = "${filteredItems.size} titles",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false
                )
            }
            }
        }

        if (state.isDiscoverLoading) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
            )
        }

        // 5. Clean Multi-Row Wrapped 2:3 Poster Grid (matches Home Screen density & spacing)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            when {
                state.isDiscoverLoading && filteredItems.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(32.dp))
                            Text(
                                text = "Loading ${state.discoverCategory.displayLabelForMediaType(activeMediaType)}…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                filteredItems.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = state.discoverError
                                    ?: "No titles match your current Discover search and filters.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = onRefresh,
                                shape = RoundedCornerShape(22.dp),
                                modifier = Modifier
                                    .heightIn(min = 44.dp)
                                    .tvSelectionOutline(shape = RoundedCornerShape(22.dp), focusScale = 1.0f)
                            ) {
                                Text("Refresh", maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
                else -> {
                    val posterScale = LocalPosterScale.current
                    LazyVerticalGrid(
                        state = gridState,
                        columns = UiScalingConfig.cappedPosterGridCells(
                            legacyBaseDp = 72.dp,
                            posterScale = posterScale,
                            maxColumns = UiScalingConfig.MAX_GRID_COLUMNS
                        ),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .focusGroup()
                            .testTag("discover_poster_grid")
                    ) {
                        items(filteredItems, key = { it.card.key }) { item ->
                            val mediaKey = item.card.toProgressMediaKey()
                            val cardRequester = remember(item.card.key) {
                                cardFocusRequesters.getOrPut(item.card.key) { FocusRequester() }
                            }
                            val milestoneLabel = item.milestoneBadgeLabel
                                ?: state.episodeMilestonesByShowKey[mediaKey]?.primaryLabel
                            val subtitleOverride = if (isComingSoonOrInTheatres) {
                                item.expectedReleaseLabel.ifBlank {
                                    WatchProgressRepository.formatIsoAirDate(item.releaseDate)
                                }.ifBlank { null }
                            } else {
                                item.card.genres.firstOrNull()?.takeIf { it.isNotBlank() }
                                    ?: item.card.year?.toString()
                            }

                            EmberPosterCard(
                                card = item.card,
                                modifier = Modifier.focusRequester(cardRequester),
                                unwatchedCount = state.unwatchedEpisodeCounts[mediaKey] ?: 0,
                                progressFraction = state.movieProgressMap[mediaKey] ?: 0f,
                                isWatched = mediaKey in watchedKeys || item.card.key in watchedKeys,
                                isInWatchlist = mediaKey in watchlistKeys || item.card.key in watchlistKeys,
                                compact = true,
                                landscapeMode = false,
                                milestoneBadgeText = milestoneLabel,
                                subtitleOverride = subtitleOverride,
                                onFocused = { onItemFocused(item) },
                                onClick = {
                                    if (onOpenTitleFromCategory != null) {
                                        onOpenTitleFromCategory(state.discoverCategory.key, item.card)
                                    } else {
                                        onOpenTitle(item.card)
                                    }
                                },
                                onLongPress = { onLongPressCard(item.card) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiscoverCategoryChipsRow(
    categories: List<DiscoverCategory>,
    selectedCategory: DiscoverCategory,
    mediaType: String,
    onSelectCategory: (DiscoverCategory) -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    LazyRow(
        state = listState,
        modifier = modifier
            .fillMaxWidth()
            .focusGroup()
            .testTag("discover_category_chips_row"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items(categories, key = { it.key }) { category ->
            val selected = category == selectedCategory
            val interaction = remember { MutableInteractionSource() }
            val focused by interaction.collectIsFocusedAsState()
            val chipShape = RoundedCornerShape(10.dp)
            val label = category.displayLabelForMediaType(mediaType)
            Surface(
                onClick = { onSelectCategory(category) },
                interactionSource = interaction,
                shape = chipShape,
                color = if (selected) {
                    MaterialTheme.colorScheme.surfaceVariant
                } else {
                    MaterialTheme.colorScheme.surface
                },
                border = BorderStroke(
                    width = 1.dp,
                    color = when {
                        focused -> Color.Transparent
                        selected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
                        else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)
                    }
                ),
                modifier = Modifier
                    .height(34.dp)
                    .tvFocusBorderOverlay(focused = focused, shape = chipShape, focusScale = 1.0f)
                    .testTag("discover_category_chip_${category.key}")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected || focused) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}
