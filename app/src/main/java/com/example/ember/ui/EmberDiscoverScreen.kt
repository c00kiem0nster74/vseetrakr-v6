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
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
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
import com.example.ui.components.LocalMainPaneEntryRequester
import com.example.ui.components.TvLoadMoreChipFooter
import com.example.ui.components.attachSafeFocusRequester
import com.example.ui.components.computeRowStartIndexForPinning
import com.example.ui.components.detectLazyGridColumns
import com.example.ui.components.pinFocusedPosterRowIfClipped
import com.example.ui.components.rememberAttachedFocusRequester
import com.example.ui.components.requestAttachedFocusForKey
import com.example.ui.components.safeDirectionalFocus
import com.example.ui.components.tvLongPressOk
import com.example.ui.components.tvLongPressUpToMenu
import com.example.ui.theme.TrakrIconOnlyChip
import com.example.ui.theme.TrakrIconToken
import com.example.ui.theme.TrakrIcons
import com.example.ui.theme.TrakrStyle
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

private val DiscoverImdbGold = Color(0xFFF5C518)

/**
 * Resolves ONLY Curated Lists turned on in Manage Lists for the Discover screen's Watchlist popup.
 * All user lists (local, linked, combined, vSeeBox, Trakt) are strictly excluded.
 * Single list name pairing is enforced via [DiscoverCategory.fromBuiltinRailId] and scoped strictly
 * by the active `[Shows | Movies]` toggle (e.g., In Theatres Now is hidden when Shows is active).
 */
internal fun resolveEnabledCuratedDiscoverCategories(
    homeRailConfigs: List<com.example.ember.HomeRailConfigItem>,
    activeMediaType: String
): List<DiscoverCategory> {
    val isMovie = activeMediaType.equals("movie", ignoreCase = true) ||
        activeMediaType.equals("movies", ignoreCase = true)
    val configuredCurated = homeRailConfigs.filter { cfg ->
        cfg.isBuiltinCurated || com.example.ember.HomeRailConfigItem.isBuiltinRailId(cfg.railId)
    }
    if (configuredCurated.isEmpty()) {
        return DiscoverCategory.topBarCategories(if (isMovie) "movie" else "show")
    }
    val hasExplicitRecommendedConfig = configuredCurated.any { cfg ->
        com.example.ember.HomeRailConfigItem.canonicalizeRailId(cfg.railId) ==
            com.example.ember.HomeRailConfigItem.BUILTIN_RECOMMENDED_FOR_YOU
    }
    val enabled = configuredCurated
        .filter { it.isEnabled }
        .sortedBy { it.sortOrder }
        .mapNotNull { cfg -> DiscoverCategory.fromBuiltinRailId(cfg.railId) }
        .filter { cat -> isMovie || cat != DiscoverCategory.IN_THEATRES_NOW }
        .distinct()
    // Keep Gemini-powered Recommended inside Curated Lists on Discover unless explicitly disabled
    return if (!hasExplicitRecommendedConfig && DiscoverCategory.RECOMMENDED_FOR_YOU !in enabled) {
        listOf(DiscoverCategory.RECOMMENDED_FOR_YOU) + enabled
    } else {
        enabled
    }
}

private data class DiscoverQuerySignature(
    val category: DiscoverCategory,
    val mediaType: String,
    val filters: EmberFilters,
    val query: String
)

@OptIn(ExperimentalComposeUiApi::class)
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
    onLoadMoreFullCatalogWithCount: ((Int) -> Unit)? = null,
    onSetFullCatalogStreamingNow: (Boolean) -> Unit = {},
    onOpenManageLists: () -> Unit = {},
    onSetPersonalRating: (EmberCard, Int?) -> Unit = { _, _ -> },
    onOpenWatchlistPickerForCard: ((EmberCard) -> Unit)? = null,
    onLoadMoreCuratedDiscover: (Int) -> Unit = {},
    gridState: LazyGridState = rememberLazyGridState(),
    modifier: Modifier = Modifier
) {
    val activeMediaType = if (
        state.activeMediaType == com.example.model.MediaType.MOVIE ||
        state.discoverMediaType.equals("movie", ignoreCase = true) ||
        state.discoverFilters.type.equals("movie", ignoreCase = true)
    ) "movie" else "show"
    val selectedMediaPillType: String = activeMediaType
    val availableCategories = remember(state.homeRailConfigs, activeMediaType) {
        resolveEnabledCuratedDiscoverCategories(
            homeRailConfigs = state.homeRailConfigs,
            activeMediaType = activeMediaType
        )
    }
    LaunchedEffect(availableCategories, state.discoverCategory, activeMediaType) {
        if (availableCategories.isNotEmpty() && state.discoverCategory !in availableCategories) {
            onSelectCategory(activeMediaType, availableCategories.first())
        }
    }
    val isTheatreGuideMode = state.discoverCategory == DiscoverCategory.IN_THEATRES_NOW &&
        activeMediaType == "movie"
    val isComingSoonOrInTheatres = state.discoverCategory == DiscoverCategory.COMING_SOON ||
        state.discoverCategory == DiscoverCategory.IN_THEATRES_NOW

    val coroutineScope = androidx.compose.runtime.rememberCoroutineScope()
    var isAdvancedFiltersExpanded by remember { mutableStateOf(false) }
    val categoryDropdownFocusRequester = remember { FocusRequester() }
    val filterButtonFocusRequester = rememberAttachedFocusRequester()
    val cardFocusRequesters = remember { mutableMapOf<String, AttachedFocusRequester>() }
    var lastOpenedCardIndex by rememberSaveable { mutableIntStateOf(-1) }
    var wasFiltersDrawerOpen by remember { mutableStateOf(state.showTraktFiltersDrawer) }
    var recentLongPressGuard by remember { mutableStateOf<Pair<String, Int>?>(null) }
    val activeDiscoverReturnTarget = remember(pendingReturnTarget) {
        pendingReturnTarget?.takeIf { it.screen == EmberScreen.Discover }
    }

    LaunchedEffect(Unit) {
        onAutoRefreshLists()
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

    val sourceDiscoverItems = remember(
        state.discoverCategory,
        state.discoverQuery,
        state.discoverItems,
        state.fullCatalogLocalSearchItems,
        state.curatedSupplementItems
    ) {
        val base = if (state.discoverCategory == DiscoverCategory.FULL_CATALOG &&
            state.discoverQuery.isNotBlank() &&
            state.fullCatalogLocalSearchItems.isNotEmpty()
        ) {
            state.fullCatalogLocalSearchItems + state.discoverItems
        } else {
            state.discoverItems
        }
        if (state.curatedSupplementItems.isNotEmpty()) {
            (base + state.curatedSupplementItems).distinctBy { it.card.key }
        } else {
            base.distinctBy { it.card.key }
        }
    }

    var pinnedKeysAfterLoadMore by remember(
        state.discoverCategory,
        activeMediaType,
        state.discoverFilters,
        state.discoverQuery
    ) {
        mutableStateOf<List<String>>(emptyList())
    }
    val hasUnsortedAppendedItems = pinnedKeysAfterLoadMore.isNotEmpty()

    val filteredItems = remember(
        sourceDiscoverItems,
        state.discoverQuery,
        state.discoverCategory,
        state.fullCatalogStreamingNowOnly,
        state.roomVodAvailabilityKeys,
        scopedDiscoverFilters,
        watchedKeys,
        watchlistKeys,
        state.serviceEnrichmentByKey,
        state.episodeAirDatesByShowKey,
        pinnedKeysAfterLoadMore
    ) {
        if (sourceDiscoverItems.isEmpty()) {
            emptyList()
        } else {
            val todayIso = com.example.ember.TraktFilterOptions.todayIsoDate()
            val shouldApplySort = pinnedKeysAfterLoadMore.isEmpty()
            val filtered = com.example.ember.EmberCardFilterEngine.filterDiscoverItems(
                items = sourceDiscoverItems,
                query = state.discoverQuery,
                filters = scopedDiscoverFilters,
                watchedKeys = watchedKeys,
                watchlistedKeys = watchlistKeys,
                todayIso = todayIso,
                serviceCacheByKey = state.serviceEnrichmentByKey,
                episodeAirDatesByShowKey = state.episodeAirDatesByShowKey,
                applySort = shouldApplySort
            )
            if (!shouldApplySort) {
                com.example.ember.EmberCardFilterEngine.mergeAppendedOrder(
                    pinnedKeys = pinnedKeysAfterLoadMore,
                    filteredUnsorted = filtered,
                    keySelector = { it.card.key }
                )
            } else {
                filtered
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
    // only reset to index 0 when category, custom watchlist, media type, filters, or query actually change.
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
        state.previewCastCache,
        state.unwatchedEpisodeCounts,
        state.movieProgressMap,
        state.movieWatchedMap,
        state.personalRatings,
        watchedKeys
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
                val preview = state.previewCastCache[card.key] ?: state.previewCastCache[mediaKey]
                val runtimeMin = item.runtimeMinutes.takeIf { it > 0 }
                    ?: preview?.runtimeMinutes?.takeIf { it > 0 }
                    ?: (card.runtime ?: 0)
                val movieFraction = if (!card.isShow) {
                    if (state.movieWatchedMap[mediaKey] == true) 1f
                    else (state.movieProgressMap[mediaKey] ?: 0f).coerceIn(0f, 1f)
                } else 0f
                val showStatus = if (card.isShow) {
                    preview?.showStatus?.trim().orEmpty().ifBlank { card.catalogStatus.orEmpty().trim() }
                } else ""
                val startYear = preview?.firstAirYear ?: card.year
                val lastAirYear = preview?.lastAirYear
                    ?: card.lastAirDate?.take(4)?.toIntOrNull()?.takeIf { it in 1900..2100 }
                val rawYearDisplay = if (card.isShow) {
                    when {
                        startYear != null && lastAirYear != null && lastAirYear >= startYear -> "$startYear - $lastAirYear"
                        startYear != null -> startYear.toString()
                        else -> ""
                    }
                } else {
                    card.year?.toString().orEmpty()
                }
                val airedSeasons = if (card.isShow) {
                    (preview?.airedSeasonsCount?.takeIf { it > 0 } ?: card.seasons ?: 0).coerceAtLeast(0)
                } else 0
                FocusedMediaHeroUiModel(
                    cardKey = card.key,
                    title = card.title,
                    isShow = card.isShow,
                    yearDisplay = rawYearDisplay,
                    contentRating = item.mpaaRating.ifBlank { card.rated.orEmpty() }.trim(),
                    imdbRating = item.imdbRating.ifBlank {
                        card.imdb?.takeIf { it > 0.0 }?.let { String.format(Locale.US, "%.1f", it) }.orEmpty()
                    },
                    description = item.overview.ifBlank { preview?.overview.orEmpty() },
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
                    originatingService = preview?.originatingService?.takeIf { it.isNotBlank() }
                        ?: StreamingServiceCatalog.resolveOriginatingService(
                            services = card.services,
                            networks = item.networks + card.networks
                        ),
                    genres = card.genres,
                    showStatus = showStatus,
                    airedSeasonsCount = airedSeasons,
                    nextEpisodeCode = "",
                    unwatchedAvailableCount = if (card.isShow) (state.unwatchedEpisodeCounts[mediaKey] ?: 0) else 0,
                    movieStatus = if (!card.isShow) {
                        com.example.data.repository.ShowStatusFormatter.resolveMovieReleaseStatusBadge(
                            movieStatus = null,
                            releaseDateIso = item.releaseDate.ifBlank { card.year?.let { "$it-01-01" } }
                        )
                    } else "",
                    runtimeMinutes = runtimeMin,
                    rottenTomatoes = item.rottenTomatoes.trim().ifBlank {
                        card.rt?.takeIf { it > 0.0 }?.let { "${it.roundToInt()}%" }.orEmpty()
                    },
                    metascore = item.metascore.trim().ifBlank {
                        card.mc?.takeIf { it > 0.0 }?.let { it.roundToInt().toString() }.orEmpty()
                    },
                    imdbVotes = com.example.ui.theme.normalizeVoteCountLabel(item.imdbVotes).ifBlank {
                        com.example.ui.theme.formatCompactVoteCount(card.votes)
                    },
                    isTheatricalRelease = com.example.ui.theme.isTheatricalOnlyMovie(
                        isShow = card.isShow,
                        availableOnVseeBox = card.availableOnVseeBox,
                        catalogStatus = card.catalogStatus,
                        isTheatreCategory = state.discoverCategory == DiscoverCategory.IN_THEATRES_NOW
                    ),
                    personalRating = state.personalRatings[mediaKey] ?: state.personalRatings[card.key],
                    isWatched = mediaKey in watchedKeys || card.key in watchedKeys
                )
            }
        }
    }

    var visibleItemCap by remember(
        state.discoverCategory,
        activeMediaType,
        state.discoverFilters,
        state.discoverQuery
    ) {
        mutableIntStateOf(com.example.data.repository.CatalogPaginationManager.DEFAULT_INITIAL_SIZE)
    }
    var pendingPostLoadFocusIndex by remember(
        state.discoverCategory,
        activeMediaType,
        state.discoverFilters,
        state.discoverQuery
    ) {
        mutableStateOf<Int?>(null)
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
            if (resolvedIdx >= visibleItemCap) {
                val step = com.example.data.repository.CatalogPaginationManager.DEFAULT_CHUNK_SIZE
                visibleItemCap = ((resolvedIdx / step) + 1) * step
                withFrameNanos { }
            }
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
                if (target.preferNextOnRemoval) {
                    recentLongPressGuard = target.cardKey to prevIdx
                }
                onConsumeReturnTarget()
            }
        }
    }

    // Async removal guard: if a long-press OK action removes/hides the selected poster shortly after
    // closing the menu, restore focus cleanly to the next visible poster (or safe fallback if empty).
    val discoverFilteredKeys = remember(filteredItems) { filteredItems.map { it.card.key } }
    LaunchedEffect(recentLongPressGuard, discoverFilteredKeys) {
        val guard = recentLongPressGuard ?: return@LaunchedEffect
        val cardKeys = discoverFilteredKeys
        if (guard.first !in cardKeys) {
            recentLongPressGuard = null
            if (cardKeys.isNotEmpty()) {
                val resolvedIdx = com.example.ember.resolveReturnFocusIndex(
                    cardKeys = cardKeys,
                    targetCardKey = guard.first,
                    previousIndex = guard.second,
                    preferNextOnRemoval = true
                )
                if (resolvedIdx >= 0 && resolvedIdx < filteredItems.size) {
                    onItemFocused(filteredItems[resolvedIdx])
                    runCatching { gridState.scrollToItem(resolvedIdx) }
                    requestAttachedFocusForKey(
                        key = filteredItems[resolvedIdx].card.key,
                        requesters = cardFocusRequesters,
                        maxFrames = 8
                    )
                }
            } else {
                filterButtonFocusRequester.safeRequestFocusAfterFrame()
            }
        }
    }
    LaunchedEffect(recentLongPressGuard) {
        if (recentLongPressGuard != null) {
            kotlinx.coroutines.delay(2_000L)
            recentLongPressGuard = null
        }
    }

    val continueWatchingByCardKey = remember(state.continueWatchingItems) {
        state.continueWatchingItems.associateBy { it.card.key }
    }
    val keyEpisodeMilestoneLookup = remember(state.traktCalendar, state.discoverItems) {
        HomeKeyEpisodeBadgeResolver.buildMilestoneLookup(
            calendarEntries = state.traktCalendar,
            discoverItems = state.discoverItems
        )
    }
    val searchBarIdleRequester = rememberAttachedFocusRequester()

    val discoverDropdownOptions = remember(availableCategories, activeMediaType) {
        availableCategories.map { cat ->
            TrakrDropdownOption(
                id = cat.name,
                label = cat.displayLabelForMediaType(activeMediaType)
            )
        }
    }
    val activeCategoryLabel = remember(availableCategories, state.discoverCategory, activeMediaType) {
        if (availableCategories.isEmpty()) {
            "No Curated Lists Enabled"
        } else {
            state.discoverCategory.displayLabelForMediaType(activeMediaType).ifBlank { "Discover" }
        }
    }
    val selectedDropdownId = remember(state.discoverCategory) {
        state.discoverCategory.name
    }
    val activeFeedKey = remember(state.discoverCategory) {
        state.discoverCategory.key
    }
    val targetGridCardKey = focusedItem?.card?.key ?: filteredItems.firstOrNull()?.card?.key
    fun resolveRightGridTargetRequester(): FocusRequester? {
        if (isTheatreGuideMode) return null
        return targetGridCardKey
            ?.let { cardFocusRequesters[it] }
            ?.takeIf { it.isAttached }
            ?.requester
            ?: filteredItems.firstOrNull()?.card?.key
                ?.let { cardFocusRequesters[it] }
                ?.takeIf { it.isAttached }
                ?.requester
    }

    val handleSelectMediaType: (String) -> Unit = { chosen ->
        val nextMedia = if (
            chosen.equals("movie", ignoreCase = true) ||
            chosen.equals("movies", ignoreCase = true)
        ) "movie" else "show"
        val nextCat = if (nextMedia == "show" && state.discoverCategory == DiscoverCategory.IN_THEATRES_NOW) {
            availableCategories.firstOrNull { it != DiscoverCategory.IN_THEATRES_NOW }
                ?: DiscoverCategory.RECOMMENDED_FOR_YOU
        } else {
            state.discoverCategory
        }
        onSelectCategory(nextMedia, nextCat)
    }
    val handleSelectDiscoverFeed: (TrakrDropdownOption) -> Unit = { chosen ->
        val cat = availableCategories.firstOrNull { it.name == chosen.id }
        if (cat != null) {
            onSelectCategory(activeMediaType, cat)
        }
    }

    // Equal 50/50 Split Vertical Discover Workspace (mirrored from revised Home screen):
    // Top focused title bar (clock safe-area cleared) -> generous 16.dp vertical padding ->
    // 50/50 split row where Left Metadata Row 1 and Right 2-column poster list start on the EXACT same horizontal baseline.
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(
                start = TrakrStyle.ScreenHorizontalPadding,
                end = TrakrStyle.ScreenHorizontalPadding,
                top = TrakrStyle.TopBarTopPadding,
                bottom = 0.dp
            )
            .testTag("ember_discover_screen")
    ) {
        SplitFocusedTitleBar(
            title = if (isTheatreGuideMode) activeCategoryLabel else resolvedHero?.title.orEmpty(),
            fallbackTitle = activeCategoryLabel
        )

        // Generous vertical separation between the top title/clock bar and the content below
        Spacer(modifier = Modifier.height(16.dp))

        // Dedicated Theatre Guide content when "In Theatres" is active
        if (isTheatreGuideMode) {
            DiscoverSplitControlsPanel(
                discoverDropdownOptions = discoverDropdownOptions,
                selectedDropdownId = selectedDropdownId,
                activeCategoryLabel = activeCategoryLabel,
                onSelectFeed = handleSelectDiscoverFeed,
                categoryDropdownFocusRequester = categoryDropdownFocusRequester,
                selectedMediaType = selectedMediaPillType,
                onSelectMediaType = handleSelectMediaType,
                filters = scopedDiscoverFilters,
                onOpenTraktFilters = onOpenTraktFilters,
                isInlineAdvancedFiltersExpanded = isAdvancedFiltersExpanded,
                onToggleInlineAdvancedFilters = { isAdvancedFiltersExpanded = !isAdvancedFiltersExpanded },
                onToggleSort = { option -> onUpdateFilters { it.toggleSort(option) } },
                onClearSort = { onUpdateFilters { it.clearSort() } },
                onResetFilters = onResetFilters,
                onRefresh = onRefresh,
                isRefreshing = state.isDiscoverLoading,
                searchQuery = state.discoverQuery,
                onSearchQueryChange = onQueryChange,
                onSubmitSearch = onSubmitSearch,
                onVoiceMessage = onShowMessage,
                filterButtonFocusRequester = filterButtonFocusRequester,
                resolveRightGridFocusRequester = { null },
                searchBarIdleRequester = searchBarIdleRequester,
                suppressEntryFocus = activeDiscoverReturnTarget != null,
                onOpenManageLists = onOpenManageLists,
                modifier = Modifier
                    .fillMaxWidth(0.50f)
                    .padding(bottom = 8.dp)
            )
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

        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .testTag("discover_split_body_row"),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // LEFT COLUMN (50%): Standardized 2-Row Metadata, Watch Progress, 2-Step Synopsis, 2-Row Controls & Search
            // Bottom padding matches SidebarBottomSettingsTopOffsetDp so Search bar bottom aligns with sidebar Settings/Profile top.
            Column(
                modifier = Modifier
                    .weight(0.50f)
                    .fillMaxHeight()
                    .padding(bottom = SidebarBottomSettingsTopOffsetDp)
                    .testTag("discover_left_column"),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                HomeSplitHeroPanel(
                    hero = resolvedHero,
                    fallbackTitle = activeCategoryLabel,
                    bannerTestTag = "discover_focused_hero_banner",
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )

                if (state.isDiscoverLoading) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.5.dp)
                    )
                }

                DiscoverSplitControlsPanel(
                    discoverDropdownOptions = discoverDropdownOptions,
                    selectedDropdownId = selectedDropdownId,
                    activeCategoryLabel = activeCategoryLabel,
                    onSelectFeed = handleSelectDiscoverFeed,
                    categoryDropdownFocusRequester = categoryDropdownFocusRequester,
                    selectedMediaType = selectedMediaPillType,
                    onSelectMediaType = handleSelectMediaType,
                    filters = scopedDiscoverFilters,
                    onOpenTraktFilters = onOpenTraktFilters,
                    isInlineAdvancedFiltersExpanded = isAdvancedFiltersExpanded,
                    onToggleInlineAdvancedFilters = { isAdvancedFiltersExpanded = !isAdvancedFiltersExpanded },
                    onToggleSort = { option -> onUpdateFilters { it.toggleSort(option) } },
                    onClearSort = { onUpdateFilters { it.clearSort() } },
                    onResetFilters = {
                        pinnedKeysAfterLoadMore = emptyList()
                        onResetFilters()
                    },
                    onRefresh = {
                        if (hasUnsortedAppendedItems) {
                            pinnedKeysAfterLoadMore = emptyList()
                        } else {
                            onRefresh()
                        }
                    },
                    isRefreshing = state.isDiscoverLoading,
                    hasUnsortedAppendedItems = hasUnsortedAppendedItems,
                    searchQuery = state.discoverQuery,
                    onSearchQueryChange = onQueryChange,
                    onSubmitSearch = onSubmitSearch,
                    onVoiceMessage = onShowMessage,
                    filterButtonFocusRequester = filterButtonFocusRequester,
                    resolveRightGridFocusRequester = { resolveRightGridTargetRequester() },
                    searchBarIdleRequester = searchBarIdleRequester,
                    suppressEntryFocus = activeDiscoverReturnTarget != null || pendingPostLoadFocusIndex != null,
                    onOpenManageLists = onOpenManageLists,
                    modifier = Modifier.fillMaxWidth()
                )

                if (isAdvancedFiltersExpanded) {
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
            }

            // RIGHT COLUMN (50%): Strictly 2-Column Vertical Poster List aligned on the same top baseline
            // as Left Column's Metadata Row 1
            Box(
                modifier = Modifier
                    .weight(0.50f)
                    .fillMaxHeight()
                    .focusProperties {
                        enter = { direction ->
                            if (direction == FocusDirection.Right) {
                                resolveRightGridTargetRequester() ?: FocusRequester.Default
                            } else {
                                FocusRequester.Default
                            }
                        }
                    }
                    .focusGroup()
                    .testTag("discover_right_column")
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
                                val emptyMessage = state.discoverError
                                    ?: "No titles match your current Discover search and filters."
                                Text(
                                    text = emptyMessage,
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
                        val isFullCatalogDiscover = state.discoverCategory == DiscoverCategory.FULL_CATALOG
                        val displayedItems = remember(preparedItems, visibleItemCap, isFullCatalogDiscover) {
                            if (!isFullCatalogDiscover && preparedItems.size > visibleItemCap) {
                                preparedItems.take(visibleItemCap)
                            } else {
                                preparedItems
                            }
                        }
                        val isLoadingMoreDiscover = state.isFullCatalogLoadingMore || state.isCuratedLoadingMore
                        var awaitingAsyncLoadStart by remember(state.discoverCategory, activeMediaType) {
                            mutableStateOf(false)
                        }
                        LaunchedEffect(isLoadingMoreDiscover) {
                            if (isLoadingMoreDiscover) {
                                awaitingAsyncLoadStart = false
                            }
                        }
                        LaunchedEffect(
                            pendingPostLoadFocusIndex,
                            displayedItems.size,
                            isLoadingMoreDiscover,
                            awaitingAsyncLoadStart
                        ) {
                            val targetIndex = pendingPostLoadFocusIndex ?: return@LaunchedEffect
                            if (targetIndex < 0) {
                                awaitingAsyncLoadStart = false
                                pendingPostLoadFocusIndex = null
                                return@LaunchedEffect
                            }
                            if (targetIndex >= displayedItems.size) {
                                if (isLoadingMoreDiscover) {
                                    return@LaunchedEffect
                                }
                                if (awaitingAsyncLoadStart) {
                                    kotlinx.coroutines.delay(350L)
                                    awaitingAsyncLoadStart = false
                                    return@LaunchedEffect
                                }
                                val fallbackIdx = displayedItems.lastIndex
                                if (fallbackIdx >= 0) {
                                    val fallbackItem = displayedItems[fallbackIdx].item
                                    onItemFocused(fallbackItem)
                                    requestAttachedFocusForKey(
                                        key = fallbackItem.card.key,
                                        requesters = cardFocusRequesters,
                                        maxFrames = 8
                                    )
                                }
                                pendingPostLoadFocusIndex = null
                                return@LaunchedEffect
                            }
                            awaitingAsyncLoadStart = false
                            val liveCols = detectLazyGridColumns(gridState, fallbackColumns = 2)
                            val rowStart = computeRowStartIndexForPinning(targetIndex, liveCols)
                            runCatching { gridState.scrollToItem(rowStart) }
                            val targetItem = displayedItems[targetIndex].item
                            onItemFocused(targetItem)
                            val focused = requestAttachedFocusForKey(
                                key = targetItem.card.key,
                                requesters = cardFocusRequesters,
                                maxFrames = 12
                            )
                            if (!focused) {
                                runCatching { gridState.scrollToItem(targetIndex) }
                                requestAttachedFocusForKey(
                                    key = targetItem.card.key,
                                    requesters = cardFocusRequesters,
                                    maxFrames = 10
                                )
                            }
                            pendingPostLoadFocusIndex = null
                        }

                        val leftReturnFromCol0Modifier = Modifier.safeDirectionalFocus(
                            leftTarget = {
                                searchBarIdleRequester.takeIf { it.isAttached }?.requester
                                    ?: categoryDropdownFocusRequester
                            }
                        )

                        val dimWatchedPosters =
                            scopedDiscoverFilters.effectiveWatchedFilter == com.example.ember.WatchedFilterMode.DIM_WATCHED

                        LazyVerticalGrid(
                            state = gridState,
                            columns = GridCells.Fixed(2),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(start = 2.dp, end = 2.dp, top = 0.dp, bottom = 36.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .focusGroup()
                                .tvLongPressUpToMenu {
                                    coroutineScope.launch {
                                        runCatching { gridState.scrollToItem(0) }
                                        val topItem = displayedItems.firstOrNull()?.item ?: return@launch
                                        onItemFocused(topItem)
                                        requestAttachedFocusForKey(
                                            key = topItem.card.key,
                                            requesters = cardFocusRequesters,
                                            maxFrames = 8
                                        )
                                    }
                                }
                                .testTag("discover_poster_grid")
                        ) {
                            items(displayedItems, key = { it.item.card.key }) { prepared ->
                                val item = prepared.item
                                val card = item.card
                                val mediaKey = prepared.mediaKey
                                val cardRequester = remember(card.key) {
                                    cardFocusRequesters.getOrPut(card.key) { AttachedFocusRequester() }
                                }
                                val matchedCw = continueWatchingByCardKey[card.key]
                                val isCardWatched = mediaKey in watchedKeys || card.key in watchedKeys
                                val isCardWatchlisted = mediaKey in watchlistKeys || card.key in watchlistKeys
                                val nextEp = HomeEpisodeFormatHelper.resolveNextEpisodeForShowCard(
                                    card = card,
                                    continueWatchingItem = matchedCw
                                )
                                val isCaughtUp = HomeEpisodeFormatHelper.resolveShowCaughtUp(
                                    card = card,
                                    nextEpisodeLabel = nextEp,
                                    isWatched = isCardWatched,
                                    trackedUnwatchedCount = state.unwatchedEpisodeCounts[mediaKey],
                                    showWatchedFlag = state.showWatchedMap[mediaKey]
                                )
                                val keyEpBadge = if (card.isShow) {
                                    HomeKeyEpisodeBadgeResolver.normalizeBadgeLabel(
                                        item.milestoneBadgeLabel ?: state.episodeMilestonesByShowKey[mediaKey]?.primaryLabel
                                    ) ?: HomeKeyEpisodeBadgeResolver.resolveForCard(
                                        card = card,
                                        continueWatchingItem = matchedCw,
                                        milestoneLookup = keyEpisodeMilestoneLookup
                                    )
                                } else null
                                val colLeftMod = if (prepared.index % 2 == 0) leftReturnFromCol0Modifier else Modifier

                                HomeSplitPosterListCard(
                                    card = card,
                                    modifier = Modifier
                                        .attachSafeFocusRequester(cardRequester)
                                        .then(colLeftMod),
                                    progressFraction = if (!card.isShow) (state.movieProgressMap[mediaKey] ?: 0f) else (matchedCw?.progressFraction ?: 0f),
                                    isWatched = isCardWatched,
                                    isInWatchlist = isCardWatchlisted,
                                    nextEpisodeLabel = nextEp,
                                    episodeName = matchedCw?.episodeTitle?.trim()?.takeIf { it.isNotBlank() },
                                    isCaughtUp = isCaughtUp,
                                    keyEpisodeBadge = keyEpBadge,
                                    dimWatched = dimWatchedPosters,
                                    isUpcomingContext = state.discoverCategory == DiscoverCategory.COMING_SOON,
                                    isTheatreCategory = state.discoverCategory == DiscoverCategory.IN_THEATRES_NOW,
                                    onFocused = {
                                        onItemFocused(item)
                                        coroutineScope.launch {
                                            pinFocusedPosterRowIfClipped(gridState, prepared.index)
                                        }
                                    },
                                    onClick = {
                                        lastOpenedCardIndex = prepared.index
                                        when {
                                            onOpenTitleFromCategoryWithIndex != null ->
                                                onOpenTitleFromCategoryWithIndex(activeFeedKey, prepared.index, card)
                                            onOpenTitleFromCategory != null ->
                                                onOpenTitleFromCategory(activeFeedKey, card)
                                            else -> onOpenTitle(card)
                                        }
                                    },
                                    onLongPress = {
                                        lastOpenedCardIndex = prepared.index
                                        recentLongPressGuard = card.key to prepared.index
                                        if (onLongPressCardWithContext != null) {
                                            onLongPressCardWithContext(activeFeedKey, prepared.index, card)
                                        } else {
                                            onLongPressCard(card)
                                        }
                                    }
                                )
                            }

                            if (isFullCatalogDiscover && (state.fullCatalogHasMore || state.isFullCatalogLoadingMore)) {
                                item(
                                    key = "discover_full_catalog_load_more_footer",
                                    span = { GridItemSpan(maxLineSpan) }
                                ) {
                                    val liveCols = detectLazyGridColumns(gridState, fallbackColumns = 2)
                                    val stepCount = com.example.data.repository.CatalogPaginationManager.computeLoadMoreIncrement(
                                        currentCount = displayedItems.size,
                                        columns = liveCols
                                    )
                                    TvLoadMoreChipFooter(
                                        loadedCount = displayedItems.size,
                                        isLoading = state.isFullCatalogLoadingMore,
                                        incrementCount = stepCount,
                                        onLoadMore = {
                                            pinnedKeysAfterLoadMore = displayedItems.map { it.item.card.key }
                                            pendingPostLoadFocusIndex = displayedItems.size
                                            awaitingAsyncLoadStart = true
                                            if (onLoadMoreFullCatalogWithCount != null) {
                                                onLoadMoreFullCatalogWithCount(stepCount)
                                            } else {
                                                onLoadMoreFullCatalog()
                                            }
                                        },
                                        testTag = "discover_full_catalog_load_more"
                                    )
                                }
                            } else if (!isFullCatalogDiscover &&
                                (preparedItems.size > displayedItems.size || state.curatedHasMore || state.isCuratedLoadingMore)
                            ) {
                                item(
                                    key = "discover_list_load_more_footer_${state.discoverCategory.name}",
                                    span = { GridItemSpan(maxLineSpan) }
                                ) {
                                    val liveCols = detectLazyGridColumns(gridState, fallbackColumns = 2)
                                    val stepCount = com.example.data.repository.CatalogPaginationManager.computeLoadMoreIncrement(
                                        currentCount = displayedItems.size,
                                        columns = liveCols
                                    )
                                    TvLoadMoreChipFooter(
                                        loadedCount = displayedItems.size,
                                        totalCount = if (!state.curatedHasMore) preparedItems.size else null,
                                        isLoading = state.isCuratedLoadingMore,
                                        incrementCount = stepCount,
                                        onLoadMore = {
                                            val prevCount = displayedItems.size
                                            pinnedKeysAfterLoadMore = displayedItems.map { it.item.card.key }
                                            pendingPostLoadFocusIndex = prevCount
                                            val nextCap = com.example.data.repository.CatalogPaginationManager
                                                .computeNextRowAlignedCount(prevCount, liveCols)
                                            visibleItemCap = nextCap
                                            if (nextCap > preparedItems.size && state.curatedHasMore && !state.isCuratedLoadingMore) {
                                                awaitingAsyncLoadStart = true
                                                onLoadMoreCuratedDiscover(stepCount)
                                            }
                                        },
                                        testTag = "discover_list_load_more"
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

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun DiscoverSplitControlsPanel(
    discoverDropdownOptions: List<TrakrDropdownOption>,
    selectedDropdownId: String,
    activeCategoryLabel: String,
    onSelectFeed: (TrakrDropdownOption) -> Unit,
    categoryDropdownFocusRequester: FocusRequester,
    selectedMediaType: String,
    onSelectMediaType: (String) -> Unit,
    filters: EmberFilters,
    onOpenTraktFilters: (() -> Unit)?,
    isInlineAdvancedFiltersExpanded: Boolean,
    onToggleInlineAdvancedFilters: () -> Unit,
    onToggleSort: (com.example.ember.EmberSortOption) -> Unit,
    onClearSort: () -> Unit,
    onResetFilters: () -> Unit,
    onRefresh: () -> Unit,
    isRefreshing: Boolean,
    hasUnsortedAppendedItems: Boolean = false,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onSubmitSearch: (String) -> Unit,
    onVoiceMessage: (String) -> Unit,
    filterButtonFocusRequester: AttachedFocusRequester,
    resolveRightGridFocusRequester: () -> FocusRequester?,
    searchBarIdleRequester: AttachedFocusRequester,
    suppressEntryFocus: Boolean,
    onOpenManageLists: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val activeFilterCount = filters.activeFilterCount.coerceAtLeast(0)
    var showClearFiltersDialog by remember { mutableStateOf(false) }

    val mainPaneEntry = LocalMainPaneEntryRequester.current
    val internalEntryLeaf = remember { AttachedFocusRequester() }
    val activeEntryLeaf = mainPaneEntry ?: internalEntryLeaf

    val searchBarInputRequester = rememberAttachedFocusRequester()
    var isSearchBarFocusPinned by remember { mutableStateOf(false) }
    var isSearchBarEditing by remember { mutableStateOf(false) }

    val downToRow2Modifier = Modifier.safeDirectionalFocus(
        downTarget = { categoryDropdownFocusRequester }
    )
    val upToRow1Modifier = Modifier.safeDirectionalFocus(
        upTarget = {
            activeEntryLeaf.takeIf { it.isAttached }?.requester
                ?: filterButtonFocusRequester.takeIf { it.isAttached }?.requester
        }
    )
    val downToSearchModifier = Modifier.safeDirectionalFocus(
        downTarget = { searchBarIdleRequester.takeIf { it.isAttached }?.requester }
    )
    val rightToGridModifier = Modifier.safeDirectionalFocus(
        rightTarget = { resolveRightGridFocusRequester() }
    )

    UnscaledChipScope {
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
            Column(
                modifier = modifier
                    .fillMaxWidth()
                    .focusProperties {
                        enter = { direction ->
                            when {
                                isSearchBarFocusPinned && isSearchBarEditing && searchBarInputRequester.isAttached ->
                                    searchBarInputRequester.requester
                                isSearchBarFocusPinned && !isSearchBarEditing && searchBarIdleRequester.isAttached ->
                                    searchBarIdleRequester.requester
                                isSearchBarFocusPinned -> FocusRequester.Default
                                suppressEntryFocus -> FocusRequester.Cancel
                                direction == FocusDirection.Right && activeEntryLeaf.isAttached ->
                                    activeEntryLeaf.requester
                                else -> FocusRequester.Default
                            }
                        }
                    }
                    .focusGroup()
                    .testTag("discover_top_bar"),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Row 1: Icon-only [Shows | Movies] toggle + Filter, Sort (+ optional Reset), and Refresh (@sync)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(TrakrStyle.TopBarControlHeight)
                        .testTag("discover_controls_row_1"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)
                ) {
                    MediaTypeSegmentedPills(
                        selectedType = selectedMediaType,
                        onSelectType = { chosen ->
                            val normalized = if (
                                chosen.equals("movie", ignoreCase = true) ||
                                chosen.equals("movies", ignoreCase = true)
                            ) "movie" else "show"
                            onSelectMediaType(normalized)
                        },
                        iconOnly = true,
                        firstPillFocusRequester = activeEntryLeaf,
                        pillDownModifier = downToRow2Modifier
                    )

                    val filterLongPressMod = Modifier.tvLongPressOk { showClearFiltersDialog = true }
                    if (onOpenTraktFilters != null) {
                        TrakrIconOnlyChip(
                            iconToken = TrakrIconToken.FILTER,
                            contentDescription = "Open Filters",
                            onClick = onOpenTraktFilters,
                            badgeCount = activeFilterCount,
                            badgeTestTag = "discover_filter_count_badge",
                            isActive = activeFilterCount > 0,
                            testTag = "open_trakt_filters_button",
                            modifier = Modifier
                                .attachSafeFocusRequester(filterButtonFocusRequester)
                                .then(downToRow2Modifier)
                                .then(filterLongPressMod)
                        )
                    } else {
                        TrakrIconOnlyChip(
                            iconToken = TrakrIconToken.FILTER,
                            contentDescription = if (isInlineAdvancedFiltersExpanded) "Hide filters" else "Show filters",
                            onClick = onToggleInlineAdvancedFilters,
                            badgeCount = activeFilterCount,
                            badgeTestTag = "discover_filter_count_badge",
                            isActive = isInlineAdvancedFiltersExpanded || activeFilterCount > 0,
                            testTag = "filter_slider_toggle_button",
                            modifier = Modifier
                                .attachSafeFocusRequester(filterButtonFocusRequester)
                                .then(downToRow2Modifier)
                                .then(filterLongPressMod)
                        )
                    }

                    EmberSortPickerButton(
                        filters = filters,
                        onToggleSort = onToggleSort,
                        onClearSort = onClearSort,
                        testTag = "discover_sort_picker_button",
                        modifier = downToRow2Modifier
                    )

                    if (activeFilterCount > 0) {
                        val resetInteraction = remember { MutableInteractionSource() }
                        val resetFocused by resetInteraction.collectIsFocusedAsState()
                        Surface(
                            onClick = onResetFilters,
                            interactionSource = resetInteraction,
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (resetFocused) Color.Transparent else MaterialTheme.colorScheme.outline
                            ),
                            modifier = Modifier
                                .size(TrakrStyle.TopBarControlHeight)
                                .then(downToRow2Modifier)
                                .tvFocusBorderOverlay(focused = resetFocused, shape = CircleShape, focusScale = 1.0f)
                                .testTag("discover_reset_filters_chip")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = TrakrIcons.Clear,
                                    contentDescription = "Reset filters",
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }

                    Box {
                        TrakrIconOnlyChip(
                            iconToken = TrakrIconToken.SYNC,
                            contentDescription = if (hasUnsortedAppendedItems) "Refresh to re-apply sort" else "Refresh",
                            onClick = onRefresh,
                            isLoading = isRefreshing,
                            isActive = hasUnsortedAppendedItems,
                            contentColor = if (hasUnsortedAppendedItems) Color(0xFFFFB74D) else Color.White,
                            testTag = "discover_refresh_button",
                            modifier = downToRow2Modifier.then(rightToGridModifier)
                        )
                        if (hasUnsortedAppendedItems && !isRefreshing) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(top = 3.dp, end = 3.dp)
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFFFB74D))
                                    .testTag("unsorted_refresh_indicator")
                            )
                        }
                    }
                }

                // Row 2: Full-width Curated Discover Feed selector dropdown with Manage Lists chip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(TrakrStyle.TopBarControlHeight)
                        .testTag("discover_controls_row_2"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .widthIn(min = 140.dp)
                    ) {
                        TrakrDropdownSelector(
                            dialogTitle = "Discover Feed",
                            selectedLabel = activeCategoryLabel,
                            options = discoverDropdownOptions,
                            selectedId = selectedDropdownId,
                            onSelect = onSelectFeed,
                            isHighlighted = true,
                            height = TrakrStyle.TopBarControlHeight,
                            shape = TrakrStyle.PillShape,
                            triggerTestTag = "discover_category_dropdown_trigger",
                            dialogTestTag = "discover_category_dropdown_dialog",
                            optionTestTagPrefix = "discover_category_dropdown_option",
                            focusRequester = categoryDropdownFocusRequester,
                            secondaryActionLabel = "Manage",
                            secondaryActionTestTag = "discover_select_list_manage_chip",
                            onSecondaryAction = onOpenManageLists,
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(upToRow1Modifier)
                                .then(downToSearchModifier)
                                .then(rightToGridModifier)
                        )
                    }
                }

                // Row 3: Full-width inline Search bar aligned with top of sidebar Settings/Profile button
                HomeFullWidthSearchBar(
                    query = searchQuery,
                    onQueryChange = onSearchQueryChange,
                    onVoiceMessage = onVoiceMessage,
                    onSubmitSearch = onSubmitSearch,
                    placeholder = "Search Discover",
                    voicePrompt = "Say a title to filter Discover",
                    onClearWhenEmpty = {
                        if (filters.advancedFilterCount > 0) onResetFilters()
                    },
                    barTestTag = "discover_search_trigger",
                    inputTestTag = "discover_search_input",
                    clearTestTag = "discover_search_clear_button",
                    micTestTag = "discover_voice_search_button",
                    idleFocusRequester = searchBarIdleRequester,
                    inputFocusRequester = searchBarInputRequester,
                    onSearchFocusHoldChanged = { pinned -> isSearchBarFocusPinned = pinned },
                    onEditingStateChanged = { editing -> isSearchBarEditing = editing },
                    upFocusTarget = { categoryDropdownFocusRequester },
                    rightFocusTarget = resolveRightGridFocusRequester,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    if (showClearFiltersDialog) {
        ClearFiltersConfirmDialog(
            onDismiss = { showClearFiltersDialog = false },
            onConfirm = {
                showClearFiltersDialog = false
                onResetFilters()
            }
        )
    }
}

private data class PreparedDiscoverGridItem(
    val index: Int,
    val item: CuratedDiscoverItem,
    val mediaKey: String,
    val subtitleOverride: String?
)
