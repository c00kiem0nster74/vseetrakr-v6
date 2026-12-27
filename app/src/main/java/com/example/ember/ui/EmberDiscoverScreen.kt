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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.LazyGridState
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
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
import com.example.ember.StreamingServiceCatalog
import com.example.ui.components.tvFocusBorderOverlay
import com.example.ui.components.tvSelectionOutline
import com.example.ui.theme.TrakrDropdownOption
import com.example.ui.theme.TrakrDropdownSelector
import com.example.ui.StyleKitIcon
import com.example.ui.StyleKitIconToken
import com.example.ui.components.AttachedFocusRequester
import com.example.ui.components.attachSafeFocusRequester
import com.example.ui.components.rememberAttachedFocusRequester
import com.example.ui.components.safeDirectionalFocus
import com.example.ui.theme.TrakrIconOnlyChip
import com.example.ui.components.requestAttachedFocusForKey
import com.example.ui.theme.TrakrIconToken
import com.example.ui.theme.TrakrStyle
import com.example.ui.theme.TrakrStyleIcon
import kotlinx.coroutines.yield
import java.util.Locale

private val DiscoverImdbGold = Color(0xFFF5C518)

private data class DiscoverQuerySignature(
    val category: DiscoverCategory,
    val mediaType: String,
    val filters: EmberFilters,
    val query: String
)

@Composable
fun EmberDiscoverScreen(
    state: EmberUiState,
    onSelectCategory: (String, DiscoverCategory) -> Unit,
    onQueryChange: (String) -> Unit,
    onSubmitSearch: (String) -> Unit = onQueryChange,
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
    onLongPressCardWithContext: ((categoryKey: String, itemIndex: Int, card: EmberCard) -> Unit)? = null,
    onOpenTitleFromCategory: ((categoryKey: String, card: EmberCard) -> Unit)? = null,
    onOpenTitleFromCategoryWithIndex: ((categoryKey: String, itemIndex: Int, card: EmberCard) -> Unit)? = null,
    pendingReturnTarget: DrillDownReturnTarget? = state.pendingDrillDownReturn,
    onConsumeReturnTarget: () -> Unit = {},
    onAutoRefreshLists: () -> Unit = {},
    onLoadMoreFullCatalog: () -> Unit = {},
    onSetFullCatalogStreamingNow: (Boolean) -> Unit = {},
    gridState: LazyGridState = rememberLazyGridState(),
    modifier: Modifier = Modifier
) {
    val activeMediaType = if (
        state.activeMediaType == com.example.model.MediaType.MOVIE ||
        state.discoverMediaType.equals("movie", ignoreCase = true) ||
        state.discoverFilters.type.equals("movie", ignoreCase = true)
    ) "movie" else "show"
    val selectedMediaPillType: String = activeMediaType
    val availableCategories = remember(activeMediaType) {
        DiscoverCategory.topBarCategories(activeMediaType)
    }
    val isTheatreGuideMode = state.discoverCategory == DiscoverCategory.IN_THEATRES_NOW &&
        activeMediaType == "movie"
    val isComingSoonOrInTheatres = state.discoverCategory == DiscoverCategory.COMING_SOON ||
        state.discoverCategory == DiscoverCategory.IN_THEATRES_NOW

    val keyboardController = LocalSoftwareKeyboardController.current
    val hostView = LocalView.current
    var isAdvancedFiltersExpanded by remember { mutableStateOf(false) }
    val filterButtonFocusRequester = rememberAttachedFocusRequester()
    val cardFocusRequesters = remember { mutableMapOf<String, AttachedFocusRequester>() }
    var lastOpenedCardIndex by rememberSaveable { mutableIntStateOf(-1) }
    var wasFiltersDrawerOpen by remember { mutableStateOf(state.showTraktFiltersDrawer) }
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

    val scopedDiscoverFilters = remember(state.discoverFilters, activeMediaType) {
        state.discoverFilters.copy(type = activeMediaType)
    }

    val filteredItems = remember(
        state.discoverItems,
        state.discoverQuery,
        state.discoverCategory,
        state.fullCatalogStreamingNowOnly,
        state.roomVodAvailabilityKeys,
        scopedDiscoverFilters,
        watchedKeys,
        watchlistKeys,
        state.serviceEnrichmentByKey
    ) {
        if (state.discoverItems.isEmpty()) {
            emptyList()
        } else {
            val todayIso = com.example.ember.TraktFilterOptions.todayIsoDate()
            val baseFiltered = com.example.ember.EmberCardFilterEngine.filterDiscoverItems(
                items = state.discoverItems,
                query = state.discoverQuery,
                filters = scopedDiscoverFilters,
                watchedKeys = watchedKeys,
                watchlistedKeys = watchlistKeys,
                todayIso = todayIso,
                serviceCacheByKey = state.serviceEnrichmentByKey
            )
            if (state.discoverCategory == DiscoverCategory.FULL_CATALOG && state.fullCatalogStreamingNowOnly) {
                baseFiltered.filter { item ->
                    item.card.availableOnVseeBox ||
                        (item.card.tmdbId > 0 && (item.card.tmdbId to item.card.isShow) in state.roomVodAvailabilityKeys)
                }
            } else {
                baseFiltered
            }
        }
    }

    val preparedItems = remember(filteredItems, isComingSoonOrInTheatres) {
        filteredItems.mapIndexed { index, item ->
            val mediaKey = item.card.toProgressMediaKey()
            val subtitleOverride = if (isComingSoonOrInTheatres) {
                item.expectedReleaseLabel.ifBlank {
                    WatchProgressRepository.formatIsoAirDate(item.releaseDate)
                }.ifBlank { item.card.year?.toString() }
            } else {
                item.card.year?.toString()
            }
            PreparedDiscoverGridItem(
                index = index,
                item = item,
                mediaKey = mediaKey,
                subtitleOverride = subtitleOverride
            )
        }
    }

    val focusedItem = remember(state.focusedDiscoverItem, filteredItems) {
        state.focusedDiscoverItem?.takeIf { f -> filteredItems.any { it.card.key == f.card.key } }
            ?: filteredItems.firstOrNull()
    }

    // Preserve Discover scroll position across top bar control opens/returns;
    // only reset to index 0 when category, media type, filters, or query actually change.
    val currentQuerySignature = remember(
        state.discoverCategory,
        activeMediaType,
        state.discoverFilters,
        state.discoverQuery
    ) {
        DiscoverQuerySignature(
            category = state.discoverCategory,
            mediaType = activeMediaType,
            filters = state.discoverFilters,
            query = state.discoverQuery
        )
    }
    var lastCommittedSignature by remember { mutableStateOf(currentQuerySignature) }

    LaunchedEffect(currentQuerySignature) {
        if (currentQuerySignature != lastCommittedSignature) {
            lastCommittedSignature = currentQuerySignature
            runCatching { gridState.scrollToItem(0) }
            val focusedStillVisible = state.focusedDiscoverItem != null &&
                filteredItems.any { it.card.key == state.focusedDiscoverItem.card.key }
            if (!focusedStillVisible && filteredItems.isNotEmpty()) {
                onItemFocused(filteredItems.first())
            }
        }
    }

    // Restore focus cleanly when closing the Filters Drawer without losing scroll or selection
    LaunchedEffect(state.showTraktFiltersDrawer) {
        if (wasFiltersDrawerOpen && !state.showTraktFiltersDrawer) {
            filterButtonFocusRequester.safeRequestFocusAfterFrame()
        }
        wasFiltersDrawerOpen = state.showTraktFiltersDrawer
    }

    LaunchedEffect(filteredItems.firstOrNull()?.card?.key, state.focusedDiscoverItem?.card?.key) {
        if (state.focusedDiscoverItem == null && filteredItems.isNotEmpty()) {
            onItemFocused(filteredItems.first())
        }
    }

    val visibleFocusedItem = remember(focusedItem, filteredItems) {
        val current = focusedItem
        if (current != null && filteredItems.any { it.card.key == current.card.key }) {
            current
        } else {
            filteredItems.firstOrNull()
        }
    }

    val resolvedHero: FocusedMediaHeroUiModel? = remember(
        state.focusedDiscoverHero,
        visibleFocusedItem,
        state.unwatchedEpisodeCounts,
        state.movieProgressMap,
        state.movieWatchedMap
    ) {
        val existing = state.focusedDiscoverHero?.takeIf { hero ->
            visibleFocusedItem != null && hero.cardKey == visibleFocusedItem.card.key
        }
        if (existing != null) {
            existing
        } else {
            visibleFocusedItem?.let { item ->
                val card = item.card
                val mediaKey = card.toProgressMediaKey()
                val runtimeMin = item.runtimeMinutes.takeIf { it > 0 } ?: (card.runtime ?: 0)
                val movieFraction = if (!card.isShow) {
                    if (state.movieWatchedMap[mediaKey] == true) 1f
                    else (state.movieProgressMap[mediaKey] ?: 0f).coerceIn(0f, 1f)
                } else 0f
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
                    runtimeDisplay = if (card.isShow) {
                        MetadataRepository.formatRuntimeCompact(runtimeMin)
                    } else {
                        MetadataRepository.formatMovieRuntimeStrict(runtimeMin)
                    },
                    originalAirDate = item.expectedReleaseLabel.ifBlank {
                        WatchProgressRepository.formatIsoAirDate(item.releaseDate)
                    },
                    progressPercent = if (!card.isShow) kotlin.math.round(movieFraction * 100f).toInt().coerceIn(0, 100) else 0,
                    progressFraction = movieFraction,
                    posterUrl = card.posterAt(342),
                    focusMode = if (card.isShow) FocusedMediaFocusMode.TOP_LEVEL_SHOW else FocusedMediaFocusMode.MOVIE,
                    focusKey = "discover:${card.key}",
                    originatingService = StreamingServiceCatalog.resolveOriginatingService(
                        services = card.services,
                        networks = item.networks + card.networks
                    ),
                    genres = card.genres,
                    airedSeasonsCount = 0,
                    nextEpisodeCode = "",
                    unwatchedAvailableCount = if (card.isShow) (state.unwatchedEpisodeCounts[mediaKey] ?: 0) else 0,
                    movieStatus = if (!card.isShow) {
                        com.example.data.repository.ShowStatusFormatter.resolveMovieReleaseStatusBadge(
                            movieStatus = null,
                            releaseDateIso = item.releaseDate.ifBlank { card.year?.let { "$it-01-01" } }
                        )
                    } else "",
                    runtimeMinutes = runtimeMin
                )
            }
        }
    }

    // Restore focus directly back to the previously opened/long-pressed card (or left-neighbor/fallback)
    LaunchedEffect(activeDiscoverReturnTarget?.token, filteredItems.size, state.isDiscoverLoading) {
        val target = activeDiscoverReturnTarget ?: return@LaunchedEffect
        val cardKeys = filteredItems.map { it.card.key }
        if (cardKeys.isEmpty()) {
            if (state.isDiscoverLoading) {
                return@LaunchedEffect
            }
            repeat(4) { withFrameNanos { } }
            onConsumeReturnTarget()
            filterButtonFocusRequester.safeRequestFocusAfterFrame()
            return@LaunchedEffect
        }
        val prevIdx = if (target.itemIndex >= 0) target.itemIndex else lastOpenedCardIndex
        val resolvedIdx = com.example.ember.resolveReturnFocusIndex(
            cardKeys = cardKeys,
            targetCardKey = target.cardKey,
            previousIndex = prevIdx,
            preferNextOnRemoval = target.preferNextOnRemoval
        )
        if (resolvedIdx >= 0) {
            val resolvedKey = cardKeys[resolvedIdx]
            onItemFocused(filteredItems[resolvedIdx])
            runCatching { gridState.scrollToItem(resolvedIdx) }
            var focused = requestAttachedFocusForKey(
                key = resolvedKey,
                requesters = cardFocusRequesters,
                maxFrames = 8
            )
            if (!focused) {
                runCatching { gridState.scrollToItem(resolvedIdx) }
                focused = requestAttachedFocusForKey(
                    key = resolvedKey,
                    requesters = cardFocusRequesters,
                    maxFrames = 8
                )
            }
            if (focused) {
                onConsumeReturnTarget()
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(
                start = TrakrStyle.ScreenHorizontalPadding,
                end = TrakrStyle.ScreenHorizontalPadding,
                top = TrakrStyle.TopBarTopPadding,
                bottom = 6.dp
            )
            .testTag("ember_discover_screen"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val discoverDropdownOptions = remember(availableCategories, activeMediaType) {
            availableCategories.map { cat ->
                TrakrDropdownOption(
                    id = cat.name,
                    label = cat.displayLabelForMediaType(activeMediaType)
                )
            }
        }
        val activeCategoryLabel = remember(state.discoverCategory, activeMediaType) {
            state.discoverCategory.displayLabelForMediaType(activeMediaType).ifBlank { "Discover" }
        }
        val targetGridCardKey = focusedItem?.card?.key ?: filteredItems.firstOrNull()?.card?.key
        val resolveTopBarDownTarget: () -> FocusRequester? = {
            if (isTheatreGuideMode) {
                null
            } else {
                targetGridCardKey
                    ?.let { cardFocusRequesters[it] }
                    ?.takeIf { it.isAttached }
                    ?.requester
            }
        }

        // 1. Top Header Row: Left-aligned bold focused title on one horizontal row with right-pinned Clock/Date pill
        FocusedTitleTopHeaderRow(
            title = if (isTheatreGuideMode) activeCategoryLabel else resolvedHero?.title.orEmpty(),
            fallbackTitle = activeCategoryLabel,
            modifier = Modifier.fillMaxWidth()
        )

        // 2. Fixed Ambient Hero Info Zone (flush with poster bottom; identical geometry to Shows Home & Movies Home)
        if (!isTheatreGuideMode) {
            NaboFocusedHeroBanner(
                hero = resolvedHero,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(TrakrStyle.HeroBannerFixedHeight)
            )
        }

        // 3. Single-Row Action / Filter Control Bar directly BELOW the Hero Zone
        //    Discover: [Shows|Movies] icon toggle, Category dropdown pill (omit "Manage Lists"), Filter icon with count, circular Search icon
        EmberSharedTopBar(
            selectedMediaType = selectedMediaPillType,
            onSelectMediaType = { chosen ->
                val nextMedia = if (chosen.equals("movie", ignoreCase = true) || chosen.equals("movies", ignoreCase = true)) {
                    "movie"
                } else {
                    "show"
                }
                val nextCat = if (nextMedia == "show" && state.discoverCategory == DiscoverCategory.IN_THEATRES_NOW) {
                    DiscoverCategory.RECOMMENDED_FOR_YOU
                } else {
                    state.discoverCategory
                }
                onSelectCategory(nextMedia, nextCat)
            },
            filters = scopedDiscoverFilters,
            onOpenTraktFilters = onOpenTraktFilters,
            isInlineAdvancedFiltersExpanded = isAdvancedFiltersExpanded,
            onToggleInlineAdvancedFilters = { isAdvancedFiltersExpanded = !isAdvancedFiltersExpanded },
            onToggleSort = { option -> onUpdateFilters { it.toggleSort(option) } },
            onClearSort = { onUpdateFilters { it.clearSort() } },
            searchQuery = state.discoverQuery,
            onSearchQueryChange = onQueryChange,
            onVoiceMessage = onShowMessage,
            onSubmitSearch = onSubmitSearch,
            searchPlaceholder = "Search Discover",
            searchVoicePrompt = "Say a title to filter Discover",
            onClearSearchWhenEmpty = {
                if (state.discoverFilters.advancedFilterCount > 0) onResetFilters()
            },
            onRefresh = onRefresh,
            topBarTestTag = "discover_top_bar",
            applyClockSafeArea = false,
            leadingSlot = {
                TrakrDropdownSelector(
                    dialogTitle = "Discover Feed",
                    selectedLabel = activeCategoryLabel,
                    options = discoverDropdownOptions,
                    selectedId = state.discoverCategory.name,
                    onSelect = { chosen ->
                        val cat = availableCategories.firstOrNull { it.name == chosen.id } ?: return@TrakrDropdownSelector
                        onSelectCategory(activeMediaType, cat)
                    },
                    isHighlighted = true,
                    height = TrakrStyle.TopBarControlHeight,
                    shape = TrakrStyle.PillShape,
                    triggerTestTag = "discover_category_dropdown_trigger",
                    dialogTestTag = "discover_category_dropdown_dialog",
                    optionTestTagPrefix = "discover_category_dropdown_option",
                    modifier = Modifier
                        .width(188.dp)
                        .safeDirectionalFocus(downTarget = resolveTopBarDownTarget)
                )
            },
            showManageLists = false,
            onSyncNow = null,
            filterBadgeTestTag = "discover_filter_count_badge",
            showSortPicker = false,
            sortTestTag = "discover_sort_picker_button",
            searchTriggerTestTag = "discover_search_trigger",
            searchInputTestTag = "discover_search_input",
            searchClearTestTag = "discover_search_clear_button",
            searchMicTestTag = "discover_voice_search_button",
            showRefreshButton = false,
            isRefreshing = state.isDiscoverLoading,
            refreshTestTag = "discover_refresh_button",
            refreshContentDescription = "Refresh",
            filterButtonAttachedRequester = filterButtonFocusRequester,
            resolveDownFocusRequester = resolveTopBarDownTarget,
            suppressEntryFocus = activeDiscoverReturnTarget != null
        )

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

        // Dedicated Theatre Guide content when "In Theatres" is active
        if (isTheatreGuideMode) {
            EmberTheatreGuideScreen(
                state = state,
                onSelectFilter = onSelectTheatreFilter,
                onQueryChange = onQueryChange,
                onRefresh = onRefresh,
                onOpenTitle = onOpenTitle,
                onOpenTitleWithIndex = onOpenTitleFromCategoryWithIndex?.let { cb ->
                    { itemIdx, card -> cb(state.discoverCategory.key, itemIdx, card) }
                },
                onItemFocused = onItemFocused,
                onQuickToggleWatchlist = onQuickToggleWatchlist,
                onToggleReleaseReminder = onToggleReleaseReminder,
                onOpenInlineTrailer = onOpenInlineTrailer,
                onCloseInlineTrailer = onCloseInlineTrailer,
                onPlayExternalTrailer = onPlayTrailer,
                onOpenTraktFilters = onOpenTraktFilters,
                onLongPressCard = onLongPressCard,
                onLongPressCardWithContext = onLongPressCardWithContext,
                pendingReturnTarget = pendingReturnTarget,
                onConsumeReturnTarget = onConsumeReturnTarget,
                modifier = Modifier.weight(1f)
            )
            return
        }

        if (state.discoverCategory == DiscoverCategory.FULL_CATALOG && activeMediaType != "movie") {
            val showRecoveryActions = com.example.data.repository.FullCatalogStreamingNowController
                .shouldShowManualRecoveryActions(
                    streamingNowOnly = state.fullCatalogStreamingNowOnly,
                    visibleMatchCount = filteredItems.size,
                    autoStopped = state.fullCatalogStreamingAutoStopped,
                    hasMore = state.fullCatalogHasMore
                )
            UnscaledChipScope {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusGroup()
                        .testTag("discover_full_catalog_streaming_bar"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    com.example.ui.components.TvSelectableChip(
                        label = "Streaming Now",
                        selected = state.fullCatalogStreamingNowOnly,
                        onClick = { onSetFullCatalogStreamingNow(!state.fullCatalogStreamingNowOnly) },
                        modifier = Modifier.testTag("discover_full_catalog_streaming_now_chip")
                    )
                    if (showRecoveryActions) {
                        if (state.fullCatalogHasMore && !state.isFullCatalogLoadingMore) {
                            androidx.compose.material3.OutlinedButton(
                                onClick = onLoadMoreFullCatalog,
                                shape = TrakrStyle.PillShape,
                                modifier = Modifier
                                    .heightIn(min = 36.dp)
                                    .tvSelectionOutline(shape = TrakrStyle.PillShape, focusScale = 1.0f)
                                    .testTag("discover_full_catalog_load_next_page_button")
                            ) {
                                Text("Load Next Page", maxLines = 1, softWrap = false)
                            }
                        }
                        androidx.compose.material3.OutlinedButton(
                            onClick = { onSetFullCatalogStreamingNow(false) },
                            shape = TrakrStyle.PillShape,
                            modifier = Modifier
                                .heightIn(min = 36.dp)
                                .tvSelectionOutline(shape = TrakrStyle.PillShape, focusScale = 1.0f)
                                .testTag("discover_full_catalog_clear_streaming_filter_button")
                        ) {
                            Text("Clear Filter", maxLines = 1, softWrap = false)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = if (state.fullCatalogStreamingNowOnly) {
                            "${filteredItems.size} streaming now"
                        } else {
                            "${filteredItems.size} loaded"
                        },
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
                .focusGroup()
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
                    val emptyFullCatalogStreaming = state.discoverCategory == DiscoverCategory.FULL_CATALOG &&
                        state.fullCatalogStreamingNowOnly
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = when {
                                    emptyFullCatalogStreaming ->
                                        "No Streaming Now titles found in the loaded Full Catalog pages."
                                    else -> state.discoverError
                                        ?: "No titles match your current Discover search and filters."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (emptyFullCatalogStreaming) {
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    if (state.fullCatalogHasMore) {
                                        Button(
                                            onClick = onLoadMoreFullCatalog,
                                            shape = RoundedCornerShape(22.dp),
                                            modifier = Modifier
                                                .heightIn(min = 44.dp)
                                                .tvSelectionOutline(shape = RoundedCornerShape(22.dp), focusScale = 1.0f)
                                                .testTag("discover_full_catalog_empty_load_next_page")
                                        ) {
                                            Text("Load Next Page", maxLines = 1, softWrap = false)
                                        }
                                    }
                                    androidx.compose.material3.OutlinedButton(
                                        onClick = { onSetFullCatalogStreamingNow(false) },
                                        shape = RoundedCornerShape(22.dp),
                                        modifier = Modifier
                                            .heightIn(min = 44.dp)
                                            .tvSelectionOutline(shape = RoundedCornerShape(22.dp), focusScale = 1.0f)
                                            .testTag("discover_full_catalog_empty_clear_filter")
                                    ) {
                                        Text("Clear Filter", maxLines = 1, softWrap = false)
                                    }
                                }
                            } else {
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
                }
                else -> {
                    val posterScale = LocalPosterScale.current
                    val isFullCatalogDiscover = state.discoverCategory == DiscoverCategory.FULL_CATALOG
                    LaunchedEffect(
                        isFullCatalogDiscover,
                        preparedItems.size,
                        state.fullCatalogHasMore,
                        state.isFullCatalogLoadingMore
                    ) {
                        if (!isFullCatalogDiscover || !state.fullCatalogHasMore || state.isFullCatalogLoadingMore) return@LaunchedEffect
                        androidx.compose.runtime.snapshotFlow {
                            gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
                        }.collect { lastVisible ->
                            if (preparedItems.isNotEmpty() && lastVisible >= (preparedItems.size - 8).coerceAtLeast(0)) {
                                onLoadMoreFullCatalog()
                            }
                        }
                    }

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
                        items(preparedItems, key = { it.item.card.key }) { prepared ->
                            val item = prepared.item
                            val mediaKey = prepared.mediaKey
                            val cardRequester = remember(item.card.key) {
                                cardFocusRequesters.getOrPut(item.card.key) { AttachedFocusRequester() }
                            }
                            val milestoneLabel = item.milestoneBadgeLabel
                                ?: state.episodeMilestonesByShowKey[mediaKey]?.primaryLabel

                            EmberPosterCard(
                                card = item.card,
                                modifier = Modifier.attachSafeFocusRequester(cardRequester),
                                unwatchedCount = if (item.card.isShow) (state.unwatchedEpisodeCounts[mediaKey] ?: 0) else 0,
                                progressFraction = if (!item.card.isShow) (state.movieProgressMap[mediaKey] ?: 0f) else 0f,
                                isWatched = mediaKey in watchedKeys || item.card.key in watchedKeys,
                                isInWatchlist = mediaKey in watchlistKeys || item.card.key in watchlistKeys,
                                compact = true,
                                landscapeMode = false,
                                milestoneBadgeText = if (item.card.isShow) milestoneLabel else null,
                                subtitleOverride = prepared.subtitleOverride,
                                onFocused = { onItemFocused(item) },
                                onClick = {
                                    lastOpenedCardIndex = prepared.index
                                    when {
                                        onOpenTitleFromCategoryWithIndex != null ->
                                            onOpenTitleFromCategoryWithIndex(state.discoverCategory.key, prepared.index, item.card)
                                        onOpenTitleFromCategory != null ->
                                            onOpenTitleFromCategory(state.discoverCategory.key, item.card)
                                        else -> onOpenTitle(item.card)
                                    }
                                },
                                onLongPress = {
                                    lastOpenedCardIndex = prepared.index
                                    if (onLongPressCardWithContext != null) {
                                        onLongPressCardWithContext(state.discoverCategory.key, prepared.index, item.card)
                                    } else {
                                        onLongPressCard(item.card)
                                    }
                                }
                            )
                        }

                        if (isFullCatalogDiscover && (state.fullCatalogHasMore || state.isFullCatalogLoadingMore)) {
                            item(
                                key = "discover_full_catalog_load_more_footer",
                                span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (state.isFullCatalogLoadingMore) {
                                        CircularProgressIndicator(
                                            modifier = Modifier
                                                .size(26.dp)
                                                .testTag("discover_full_catalog_loading_more")
                                        )
                                    } else {
                                        androidx.compose.material3.OutlinedButton(
                                            onClick = onLoadMoreFullCatalog,
                                            shape = RoundedCornerShape(24.dp),
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .tvSelectionOutline(shape = RoundedCornerShape(24.dp), focusScale = 1.0f)
                                                .testTag("discover_full_catalog_load_more")
                                        ) {
                                            Text(
                                                text = "Load More (${preparedItems.size} loaded)",
                                                maxLines = 1,
                                                softWrap = false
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
    }
}

private data class PreparedDiscoverGridItem(
    val index: Int,
    val item: CuratedDiscoverItem,
    val mediaKey: String,
    val subtitleOverride: String?
)
