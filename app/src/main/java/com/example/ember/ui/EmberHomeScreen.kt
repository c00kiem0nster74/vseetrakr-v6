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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.lazy.grid.GridItemSpan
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
import androidx.compose.material.icons.filled.BookmarkRemove
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.DashboardCustomize
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.ember.PlayTarget
import com.example.ember.VodAvailability
import com.example.ui.components.VodPlayActionButton
import coil.request.ImageRequest
import com.example.data.repository.MetadataRepository
import com.example.data.repository.WatchProgressRepository
import com.example.ember.ContinueWatchingRailItem
import com.example.ember.ContinueWatchingSorter
import com.example.ember.DrillDownReturnTarget
import com.example.ember.EmberCard
import com.example.ui.theme.TrakrDropdownOption
import com.example.ui.theme.TrakrDropdownSelector
import com.example.ui.theme.TrakrIconOnlyChip
import com.example.ui.theme.TrakrOriginatingServiceBadge
import com.example.ui.theme.TrakrStyle
import com.example.ember.EmberCardFilterEngine
import com.example.ember.EmberFilters
import com.example.ember.EmberScreen
import com.example.ember.EmberUiState
import com.example.ember.FocusedMediaFocusMode
import com.example.ember.FocusedMediaHeroUiModel
import com.example.ember.HomeRailConfigItem
import com.example.ui.StyleKitIcon
import com.example.ui.StyleKitIconToken
import com.example.ui.StyleKitIcons
import com.example.ui.components.AttachedFocusRequester
import com.example.ui.components.attachSafeFocusRequester
import com.example.ui.components.requestAttachedFocusForKey
import com.example.ui.components.safeRequestFocus
import com.example.ui.components.safeRequestFocusAfterFrame
import com.example.ui.components.tvFocusBorderOverlay
import com.example.ui.components.tvSelectionOutline
import kotlinx.coroutines.yield
import java.util.Locale
import kotlin.math.roundToInt

private val HeroImdbGold = Color(0xFFF5C518)

internal fun resolveInitialHomeRailKey(
    railTabKeys: List<String>,
    lastViewedRailId: String,
    isMoviesMode: Boolean = false,
    returnRailKey: String? = null,
    defaultStartupWatchlistId: String = "",
    forceContinueWatching: Boolean = false
): String? {
    val eligibleKeys = railTabKeys.filter { HomeRailConfigItem.isHomeEligibleRailId(it) }
    val cleanReturn = returnRailKey?.trim().orEmpty()
    if (cleanReturn.isNotEmpty() && cleanReturn in eligibleKeys) return cleanReturn
    if (forceContinueWatching && !isMoviesMode && "continue_watching" in eligibleKeys) {
        return "continue_watching"
    }
    val cleanLast = lastViewedRailId.trim()
    if (cleanLast.isNotEmpty() && cleanLast in eligibleKeys) return cleanLast
    val cleanDefault = defaultStartupWatchlistId.trim()
    if (cleanDefault.isNotEmpty() && cleanDefault in eligibleKeys) return cleanDefault
    if (!isMoviesMode && "continue_watching" in eligibleKeys) {
        return "continue_watching"
    }
    return eligibleKeys.firstOrNull()
}

internal fun orderHomeRailKeysForMediaType(
    railKeys: List<String>,
    mediaType: String?
): List<String> = railKeys.filter { HomeRailConfigItem.isHomeEligibleRailId(it) }

private data class HomeRailTab(
    val key: String,
    val title: String,
    val isContinueWatching: Boolean = false,
    val isSearchResults: Boolean = false,
    val isVipList: Boolean = false,
    val isBuiltinCurated: Boolean = false,
    val continueWatchingItems: List<ContinueWatchingRailItem> = emptyList(),
    val cards: List<EmberCard> = emptyList()
) {
    val count: Int get() = if (isContinueWatching) continueWatchingItems.size else cards.size
}

@Composable
fun EmberHomeScreen(
    state: EmberUiState,
    onQueryChange: (String) -> Unit,
    onUpdateFilters: ((EmberFilters) -> EmberFilters) -> Unit,
    onResetFilters: () -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenTitle: (EmberCard) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
    onSubmitSearch: (String) -> Unit = onQueryChange,
    gridState: LazyGridState = rememberLazyGridState(),
    onCardFocused: (EmberCard) -> Unit = {},
    onContinueWatchingFocused: (ContinueWatchingRailItem) -> Unit = { onCardFocused(it.card) },
    onToggleWatchlistOnHome: (String, Boolean) -> Unit = { _, _ -> },
    onMoveHomeWatchlistRail: (String, Boolean) -> Unit = { _, _ -> },
    onOpenBuiltinRail: (String) -> Unit = {},
    onResetHomeRails: () -> Unit = {},
    onOpenTraktFilters: (() -> Unit)? = null,
    onOpenManageLists: () -> Unit = {},
    onSyncNow: () -> Unit = {},
    onQuickMarkWatched: (EmberCard) -> Unit = {},
    onQuickToggleWatchlist: (EmberCard) -> Unit = {},
    onQuickWatchHeatVod: (EmberCard) -> Unit = {},
    onQuickWatchVodUltra: (EmberCard) -> Unit = {},
    onLongPressCard: ((EmberCard) -> Unit)? = null,
    onLongPressCardWithContext: ((railKey: String, itemIndex: Int, card: EmberCard) -> Unit)? = null,
    onSelectHomeRail: (String) -> Unit = {},
    onOpenTitleFromRail: ((railKey: String, card: EmberCard) -> Unit)? = null,
    onOpenTitleFromRailWithIndex: ((railKey: String, itemIndex: Int, card: EmberCard) -> Unit)? = null,
    pendingReturnTarget: DrillDownReturnTarget? = state.pendingDrillDownReturn,
    onConsumeReturnTarget: () -> Unit = {},
    onAutoRefreshLists: () -> Unit = {},
    onLoadMoreFullCatalog: () -> Unit = {},
    onSetFullCatalogStreamingNow: (Boolean) -> Unit = {}
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    val hostView = LocalView.current
    var isAdvancedFiltersExpanded by remember { mutableStateOf(false) }
    var quickMenuCard by remember { mutableStateOf<EmberCard?>(null) }
    val searchFocusRequester = remember { FocusRequester() }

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
            val rawSpoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
            val normalized = com.example.data.repository.VoiceSearchNormalizer.normalize(rawSpoken)
            if (normalized.isNotBlank()) {
                onQueryChange(normalized)
                onSubmitSearch(normalized)
                onShowMessage("Searching \"$normalized\"")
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

    val activeMediaTypeKey = if (
        state.activeMediaType == com.example.model.MediaType.MOVIE ||
        state.filters.type.equals("movie", ignoreCase = true)
    ) "movie" else "show"
    val homeFilters = remember(state.filters, activeMediaTypeKey) {
        state.filters.copy(type = activeMediaTypeKey)
    }

    // Filter Continue Watching items strictly according to active global media type, CAM policy, query, and active filters
    val filteredContinueWatching = remember(
        state.continueWatchingItems,
        state.query,
        homeFilters,
        watchlistKeys,
        state.serviceEnrichmentByKey
    ) {
        if (state.continueWatchingItems.isEmpty()) {
            emptyList()
        } else {
            val cwFilters = homeFilters.copy(watchedFilter = com.example.ember.WatchedFilterMode.SHOW_WATCHED)
            val todayIso = com.example.ember.TraktFilterOptions.todayIsoDate()
            state.continueWatchingItems.filter { item ->
                EmberCardFilterEngine.matches(
                    card = item.card,
                    query = state.query,
                    filters = cwFilters,
                    watchedKeys = emptySet(),
                    watchlistedKeys = watchlistKeys,
                    todayIso = todayIso,
                    serviceCacheByKey = state.serviceEnrichmentByKey
                )
            }
        }
    }

    // Fast lookup of queued next episode info for any show card across all rails
    val continueWatchingByCardKey = remember(state.continueWatchingItems) {
        state.continueWatchingItems.associateBy { it.card.key }
    }

    val resolvedHomeWatchlistRails = remember(
        state.homeWatchlistRails,
        state.unifiedWatchlists,
        state.selectedUnifiedWatchlistId,
        state.selectedUnifiedWatchlistCards
    ) {
        if (state.homeWatchlistRails.isNotEmpty()) {
            state.homeWatchlistRails
        } else if (state.selectedUnifiedWatchlistCards.isNotEmpty()) {
            val activeWl = state.unifiedWatchlists.firstOrNull { it.id == state.selectedUnifiedWatchlistId }
                ?: state.unifiedWatchlists.firstOrNull()
            listOf(
                com.example.ember.EmberHomeWatchlistRail(
                    watchlistId = activeWl?.id ?: "watchlist_default",
                    name = activeWl?.cleanName ?: "Watchlist",
                    source = activeWl?.source ?: "local",
                    items = state.selectedUnifiedWatchlistCards,
                    isBuiltinCurated = false
                )
            )
        } else {
            emptyList()
        }
    }

    val isDefaultBrowseMode = state.query.isBlank() && homeFilters.advancedFilterCount == 0
    val visibleCatalogCards = remember(
        state.cards,
        homeFilters,
        watchedKeys,
        watchlistKeys,
        isDefaultBrowseMode,
        state.serviceEnrichmentByKey
    ) {
        if (isDefaultBrowseMode) emptyList()
        else EmberCardFilterEngine.filterAndSort(
            cards = state.cards,
            query = "", // API already filtered catalog cards by state.query
            filters = homeFilters,
            watchedKeys = watchedKeys,
            watchlistedKeys = watchlistKeys,
            todayIso = com.example.ember.TraktFilterOptions.todayIsoDate(),
            serviceCacheByKey = state.serviceEnrichmentByKey
        )
    }

    val pinnedHomeSmartLists = remember(state.smartLists) {
        state.smartLists.filter { it.showOnHome }
    }
    val allSmartListCandidateCards = remember(
        pinnedHomeSmartLists,
        state.cards,
        state.homeWatchlistRails,
        state.discoverItems,
        state.selectedUnifiedWatchlistCards,
        state.selectedSyncedWatchlistCards
    ) {
        if (pinnedHomeSmartLists.isEmpty()) emptyList() else state.allKnownCardsForSmartLists()
    }

    // Build ordered horizontal rail selector tabs strictly scoped to the active global media type:
    // Continue Watching (Shows) -> enabled compatible curated & personal Watchlists -> opt-in pinned Smart Lists (+ Search Results when searching)
    val railTabs = remember(
        filteredContinueWatching,
        resolvedHomeWatchlistRails,
        visibleCatalogCards,
        pinnedHomeSmartLists,
        allSmartListCandidateCards,
        state.query,
        homeFilters,
        activeMediaTypeKey,
        watchedKeys,
        watchlistKeys,
        state.serviceEnrichmentByKey,
        state.fullCatalogStreamingNowOnly,
        state.roomVodAvailabilityKeys
    ) {
        val todayIso = com.example.ember.TraktFilterOptions.todayIsoDate()
        buildList {
            if (state.query.isNotBlank()) {
                add(
                    HomeRailTab(
                        key = "catalog_search",
                        title = "Search Results",
                        isSearchResults = true,
                        cards = visibleCatalogCards
                    )
                )
            }
            if (activeMediaTypeKey != "movie") {
                add(
                    HomeRailTab(
                        key = "continue_watching",
                        title = "Continue Watching",
                        isContinueWatching = true,
                        continueWatchingItems = filteredContinueWatching
                    )
                )
            }
            resolvedHomeWatchlistRails
                .filter { rail ->
                    HomeRailConfigItem.isHomeEligibleRailId(rail.watchlistId) &&
                        HomeRailConfigItem.isRailCompatibleWithMediaType(rail.watchlistId, activeMediaTypeKey)
                }
                .forEach { rail ->
                    val baseFiltered = EmberCardFilterEngine.filterAndSort(
                        cards = rail.items,
                        query = state.query,
                        filters = homeFilters,
                        watchedKeys = watchedKeys,
                        watchlistedKeys = watchlistKeys,
                        todayIso = todayIso,
                        serviceCacheByKey = state.serviceEnrichmentByKey
                    )
                    val filteredItems = if (
                        rail.watchlistId == HomeRailConfigItem.BUILTIN_FULL_CATALOG &&
                        state.fullCatalogStreamingNowOnly
                    ) {
                        baseFiltered.filter { card ->
                            card.availableOnVseeBox ||
                                (card.tmdbId > 0 && (card.tmdbId to card.isShow) in state.roomVodAvailabilityKeys)
                        }
                    } else {
                        baseFiltered
                    }
                    if (rail.isBuiltinCurated || filteredItems.isNotEmpty() || state.query.isBlank()) {
                        add(
                            HomeRailTab(
                                key = rail.watchlistId,
                                title = rail.name,
                                isVipList = rail.isVipList,
                                isBuiltinCurated = rail.isBuiltinCurated,
                                cards = filteredItems
                            )
                        )
                    }
                }
            // Opt-in pinned Smart Lists (always scoped strictly to active global media type — never combined)
            pinnedHomeSmartLists.forEach { smartList ->
                val effectiveFilters = smartList.filters.copy(type = activeMediaTypeKey)
                val matchingSmartCards = EmberCardFilterEngine.filterAndSort(
                    cards = allSmartListCandidateCards,
                    query = state.query,
                    filters = effectiveFilters,
                    watchedKeys = watchedKeys,
                    watchlistedKeys = watchlistKeys,
                    todayIso = todayIso,
                    serviceCacheByKey = state.serviceEnrichmentByKey
                )
                add(
                    HomeRailTab(
                        key = smartList.homeRailId,
                        title = smartList.name,
                        cards = matchingSmartCards
                    )
                )
            }
        }.filter { HomeRailConfigItem.isHomeEligibleRailId(it.key) }
    }

    val isMoviesMode = activeMediaTypeKey == "movie"
    val activeHomeReturnTarget = remember(pendingReturnTarget) {
        pendingReturnTarget?.takeIf { it.screen == EmberScreen.Home }
    }
    val railTabKeys = remember(railTabs) { railTabs.map { it.key } }
    val railKeySignature = remember(railTabKeys) { railTabKeys.joinToString(",") }
    val railFocusRequesters = remember { mutableMapOf<String, FocusRequester>() }
    val cardFocusRequesters = remember { mutableMapOf<String, AttachedFocusRequester>() }
    val initialRailKey = remember(
        railTabKeys,
        state.lastViewedHomeRailId,
        state.defaultStartupWatchlistId,
        state.startupForceContinueWatching,
        isMoviesMode,
        activeHomeReturnTarget?.listKey
    ) {
        resolveInitialHomeRailKey(
            railTabKeys = railTabKeys,
            lastViewedRailId = state.lastViewedHomeRailId,
            isMoviesMode = isMoviesMode,
            returnRailKey = activeHomeReturnTarget?.listKey,
            defaultStartupWatchlistId = state.defaultStartupWatchlistId,
            forceContinueWatching = state.startupForceContinueWatching
        )
    }

    var selectedRailKey by rememberSaveable {
        mutableStateOf(
            initialRailKey ?: if (!isMoviesMode && "continue_watching" in railTabKeys) {
                "continue_watching"
            } else {
                railTabKeys.firstOrNull().orEmpty()
            }
        )
    }
    var hasManualRailChoiceForType by remember(state.filters.type) {
        mutableStateOf(activeHomeReturnTarget != null)
    }
    var programmaticTargetKey by remember { mutableStateOf<String?>(null) }
    var previousQueryBlank by remember { mutableStateOf(state.query.isBlank()) }
    var lastOpenedCardIndex by rememberSaveable { mutableIntStateOf(-1) }

    LaunchedEffect(Unit) {
        onAutoRefreshLists()
    }

    LaunchedEffect(state.query.isBlank()) {
        val nowBlank = state.query.isBlank()
        if (previousQueryBlank && !nowBlank) {
            selectedRailKey = "catalog_search"
        } else if (!previousQueryBlank && nowBlank && selectedRailKey == "catalog_search") {
            selectedRailKey = resolveInitialHomeRailKey(
                railTabKeys = railTabKeys,
                lastViewedRailId = state.lastViewedHomeRailId,
                isMoviesMode = isMoviesMode,
                defaultStartupWatchlistId = state.defaultStartupWatchlistId,
                forceContinueWatching = state.startupForceContinueWatching
            ) ?: railTabKeys.firstOrNull().orEmpty()
        }
        previousQueryBlank = nowBlank
    }

    val watchlistDropdownFocusRequester = remember { FocusRequester() }

    LaunchedEffect(
        state.filters.type,
        state.lastViewedHomeRailId,
        state.defaultStartupWatchlistId,
        state.startupForceContinueWatching,
        railKeySignature,
        state.query.isBlank(),
        activeHomeReturnTarget?.token
    ) {
        if (state.query.isNotBlank() || railTabKeys.isEmpty()) return@LaunchedEffect
        val returnTarget = activeHomeReturnTarget
        if (returnTarget != null) {
            val restoredRail = returnTarget.listKey?.takeIf { it in railTabKeys }
                ?: resolveInitialHomeRailKey(
                    railTabKeys = railTabKeys,
                    lastViewedRailId = state.lastViewedHomeRailId,
                    isMoviesMode = isMoviesMode,
                    defaultStartupWatchlistId = state.defaultStartupWatchlistId,
                    forceContinueWatching = state.startupForceContinueWatching
                )
            if (restoredRail != null) {
                hasManualRailChoiceForType = true
                programmaticTargetKey = restoredRail
                selectedRailKey = restoredRail
            }
            return@LaunchedEffect
        }
        val currentValid = selectedRailKey in railTabKeys
        val desired = if (!hasManualRailChoiceForType || !currentValid) {
            resolveInitialHomeRailKey(
                railTabKeys = railTabKeys,
                lastViewedRailId = state.lastViewedHomeRailId,
                isMoviesMode = isMoviesMode,
                defaultStartupWatchlistId = state.defaultStartupWatchlistId,
                forceContinueWatching = state.startupForceContinueWatching
            )
        } else {
            selectedRailKey
        }
        if (desired != null) {
            programmaticTargetKey = desired
            selectedRailKey = desired
        }
    }

    val activeTab = remember(railTabs, selectedRailKey) {
        railTabs.firstOrNull { it.key == selectedRailKey }
            ?: railTabs.firstOrNull { it.count > 0 }
            ?: railTabs.firstOrNull()
    }

    // Restore both the previously selected list/rail and exact card focus after returning from EmberTitleOverlay
    LaunchedEffect(activeHomeReturnTarget?.token, activeTab?.key, activeTab?.count, state.isCatalogLoading) {
        val returnTarget = activeHomeReturnTarget ?: return@LaunchedEffect
        val tab = activeTab ?: return@LaunchedEffect
        val desiredRail = returnTarget.listKey?.takeIf { it in railTabKeys }
        if (desiredRail != null && tab.key != desiredRail) {
            hasManualRailChoiceForType = true
            selectedRailKey = desiredRail
            return@LaunchedEffect
        }
        val cardKeys = if (tab.isContinueWatching) {
            tab.continueWatchingItems.map { it.card.key }
        } else {
            tab.cards.map { it.key }
        }
        if (cardKeys.isEmpty()) {
            if (!tab.isContinueWatching && state.isCatalogLoading) {
                return@LaunchedEffect
            }
            repeat(4) { withFrameNanos { } }
            onConsumeReturnTarget()
            watchlistDropdownFocusRequester.safeRequestFocusAfterFrame()
            return@LaunchedEffect
        }
        val prevIdx = if (returnTarget.itemIndex >= 0) returnTarget.itemIndex else lastOpenedCardIndex
        val resolvedIdx = com.example.ember.resolveReturnFocusIndex(
            cardKeys = cardKeys,
            targetCardKey = returnTarget.cardKey,
            previousIndex = prevIdx,
            preferNextOnRemoval = returnTarget.preferNextOnRemoval
        )
        if (resolvedIdx >= 0) {
            val resolvedKey = cardKeys[resolvedIdx]
            if (tab.isContinueWatching) {
                onContinueWatchingFocused(tab.continueWatchingItems[resolvedIdx])
            } else {
                onCardFocused(tab.cards[resolvedIdx])
            }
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

    val activeTabCardKeys = remember(activeTab) {
        when {
            activeTab == null -> emptySet()
            activeTab.isContinueWatching -> activeTab.continueWatchingItems.map { it.card.key }.toSet()
            else -> activeTab.cards.map { it.key }.toSet()
        }
    }
    val activeTabFirstCw = remember(activeTab) {
        activeTab?.continueWatchingItems?.firstOrNull()
    }
    val activeTabFirstCard = remember(activeTab, activeTabFirstCw) {
        activeTabFirstCw?.card ?: activeTab?.cards?.firstOrNull()
    }

    // Reset grid scroll whenever the selected watchlist/rail, filters, or search query change
    LaunchedEffect(activeTab?.key, state.filters, state.query) {
        if (activeTab == null || activeHomeReturnTarget != null) return@LaunchedEffect
        runCatching { gridState.scrollToItem(0) }
    }

    // Dynamically default hero to the first title of the currently selected watchlist whenever no
    // item in the active watchlist is focused (initial load, watchlist switch, or list update).
    val activeFocusedKey = state.focusedHomeHero?.cardKey ?: state.focusedHomeCard?.key
    val isFocusedInActiveTab = activeFocusedKey != null && activeFocusedKey in activeTabCardKeys
    LaunchedEffect(activeTab?.key, activeTabFirstCard?.key, isFocusedInActiveTab, activeHomeReturnTarget?.token) {
        if (activeTab == null || activeHomeReturnTarget != null) return@LaunchedEffect
        if (!isFocusedInActiveTab) {
            if (activeTab.isContinueWatching) {
                activeTabFirstCw?.let { onContinueWatchingFocused(it) }
            } else {
                activeTabFirstCard?.let { onCardFocused(it) }
            }
        }
    }

    // Resolve clickable hero card strictly from the currently selected watchlist (or clean empty state)
    val resolvedHeroCard: EmberCard? = remember(
        state.focusedHomeHero?.cardKey,
        state.focusedHomeCard,
        activeTab,
        activeTabCardKeys,
        activeTabFirstCard,
        filteredContinueWatching,
        state.cards
    ) {
        if (activeTab != null) {
            val heroKey = state.focusedHomeHero?.cardKey ?: state.focusedHomeCard?.key
            val focusedInTab = if (heroKey != null && heroKey in activeTabCardKeys) {
                when {
                    state.focusedHomeCard != null && state.focusedHomeCard.key == heroKey ->
                        state.focusedHomeCard
                    activeTab.isContinueWatching ->
                        activeTab.continueWatchingItems.firstOrNull { it.card.key == heroKey }?.card
                    else ->
                        activeTab.cards.firstOrNull { it.key == heroKey }
                }
            } else {
                null
            }
            focusedInTab ?: activeTabFirstCard
        } else {
            filteredContinueWatching.firstOrNull()?.card ?: state.cards.firstOrNull()
        }
    }

    // Resolve the fixed Ambient Hero Info model (always bound to resolvedHeroCard so stale hero from
    // another watchlist never leaks across watchlist switches or empty watchlists)
    val resolvedHero: FocusedMediaHeroUiModel? = remember(
        state.focusedHomeHero,
        state.focusedHomeCard,
        state.focusedHomeWatchSummary,
        resolvedHeroCard,
        activeTab,
        state.movieProgressMap,
        state.movieWatchedMap
    ) {
        val matchingFocusedHero = state.focusedHomeHero?.takeIf { hero ->
            resolvedHeroCard != null && hero.cardKey == resolvedHeroCard.key
        }
        matchingFocusedHero ?: resolvedHeroCard?.let { card ->
            val firstCw = activeTab?.continueWatchingItems?.firstOrNull { it.card.key == card.key }
            val isCwEpisodeFallback = (state.focusedHomeCard == null || state.focusedHomeCard.key != card.key) &&
                firstCw != null &&
                card.isShow &&
                (firstCw.episodeNumber ?: 0) > 0
            val mediaKey = card.toProgressMediaKey()
            val summary = state.focusedHomeWatchSummary?.takeIf { state.focusedHomeCard?.key == card.key }
            val movieFraction = if (!card.isShow) {
                if (state.movieWatchedMap[mediaKey] == true) 1f
                else (state.movieProgressMap[mediaKey] ?: 0f).coerceIn(0f, 1f)
            } else 0f
            val fraction = summary?.progressFraction ?: movieFraction
            val pct = (fraction * 100f).roundToInt().coerceIn(0, 100)
            val focusMode = when {
                !card.isShow -> FocusedMediaFocusMode.MOVIE
                isCwEpisodeFallback -> FocusedMediaFocusMode.SPECIFIC_EPISODE
                else -> FocusedMediaFocusMode.TOP_LEVEL_SHOW
            }
            val fallbackRuntimeMin = if (isCwEpisodeFallback && firstCw != null && firstCw.episodeRuntimeMinutes > 0) {
                firstCw.episodeRuntimeMinutes
            } else {
                card.runtime ?: 0
            }
            val fallbackUnwatched = if (card.isShow) {
                summary?.unwatchedAiredCount
                    ?: state.unwatchedEpisodeCounts[mediaKey]
                    ?: firstCw?.unwatchedCount
                    ?: 0
            } else 0
            val fallbackNextEp = if (card.isShow) {
                when {
                    isCwEpisodeFallback && firstCw != null ->
                        EpisodeCodeFormatter.format(firstCw.seasonNumber ?: 1, firstCw.episodeNumber ?: 1)
                    summary != null && !summary.isCaughtUp && summary.currentSeasonNumber > 0 && summary.currentEpisodeNumber > 0 ->
                        WatchProgressRepository.formatEpisodeCode(summary.currentSeasonNumber, summary.currentEpisodeNumber)
                    else -> ""
                }
            } else ""
            FocusedMediaHeroUiModel(
                cardKey = card.key,
                title = card.title,
                isShow = card.isShow,
                yearDisplay = card.year?.toString().orEmpty(),
                imdbRating = card.imdb?.takeIf { it > 0.0 }?.let { String.format(Locale.US, "%.1f", it) }.orEmpty(),
                episodeCode = if (isCwEpisodeFallback && firstCw != null) {
                    EpisodeCodeFormatter.format(firstCw.seasonNumber ?: 1, firstCw.episodeNumber ?: 1)
                } else "",
                episodeName = if (isCwEpisodeFallback && firstCw != null) {
                    firstCw.episodeTitle.ifBlank { firstCw.subtitle.orEmpty() }
                } else "",
                description = if (isCwEpisodeFallback && firstCw != null) firstCw.episodeOverview else "",
                runtimeDisplay = if (card.isShow) {
                    MetadataRepository.formatRuntimeCompact(fallbackRuntimeMin)
                } else {
                    MetadataRepository.formatMovieRuntimeStrict(fallbackRuntimeMin)
                },
                originalAirDate = if (isCwEpisodeFallback && firstCw != null && firstCw.episodeAirDate.isNotBlank()) {
                    WatchProgressRepository.formatIsoAirDate(firstCw.episodeAirDate)
                } else {
                    summary?.originalAirDate.orEmpty()
                },
                lastWatchedDate = summary?.lastWatchedDate.orEmpty(),
                watchedEpisodes = if (card.isShow) (summary?.watchedCount ?: 0) else 0,
                totalAiredEpisodes = if (card.isShow) (summary?.totalAiredCount ?: 0) else 0,
                progressPercent = pct,
                progressFraction = fraction,
                posterUrl = card.posterAt(342),
                focusMode = focusMode,
                originatingService = card.originatingService(),
                genres = card.genres,
                airedSeasonsCount = 0,
                nextEpisodeCode = fallbackNextEp,
                unwatchedAvailableCount = fallbackUnwatched,
                movieStatus = if (!card.isShow) {
                    com.example.data.repository.ShowStatusFormatter.resolveMovieReleaseStatusBadge(
                        movieStatus = null,
                        releaseDateIso = card.year?.let { "$it-01-01" }
                    )
                } else "",
                runtimeMinutes = fallbackRuntimeMin
            )
        }
    }

    val watchlistDropdownOptions = remember(railTabs) {
        railTabs.map { tab ->
            TrakrDropdownOption(
                id = tab.key,
                label = tab.title,
                count = tab.count.takeIf { it > 0 },
                leadingIcon = if (tab.isContinueWatching) StyleKitIcons.vectorFor(StyleKitIconToken.TRAILER) else null
            )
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
            .testTag("ember_home_screen"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 1. Top Header Row: Left-aligned bold focused title on one horizontal row with right-pinned Clock/Date pill
        FocusedTitleTopHeaderRow(
            title = resolvedHero?.title.orEmpty(),
            fallbackTitle = if (activeMediaTypeKey == "movie") "Movies" else "Shows",
            modifier = Modifier.fillMaxWidth()
        )

        // 2. Fixed Ambient Hero Info Zone (flush with poster bottom edge; identical geometry across Shows/Movies/Discover)
        NaboFocusedHeroBanner(
            hero = resolvedHero,
            modifier = Modifier
                .fillMaxWidth()
                .height(TrakrStyle.HeroBannerFixedHeight)
        )

        // 3. Single-Row Action / Filter Control Bar directly BELOW the Hero Zone
        EmberSharedTopBar(
            selectedMediaType = activeMediaTypeKey,
            onSelectMediaType = { chosen ->
                val normalized = if (chosen.equals("movie", ignoreCase = true) || chosen.equals("movies", ignoreCase = true)) {
                    "movie"
                } else {
                    "show"
                }
                onUpdateFilters { it.copy(type = normalized) }
            },
            filters = homeFilters,
            onOpenTraktFilters = onOpenTraktFilters,
            isInlineAdvancedFiltersExpanded = isAdvancedFiltersExpanded,
            onToggleInlineAdvancedFilters = { isAdvancedFiltersExpanded = !isAdvancedFiltersExpanded },
            onToggleSort = { option -> onUpdateFilters { it.toggleSort(option) } },
            onClearSort = { onUpdateFilters { it.clearSort() } },
            searchQuery = state.query,
            onSearchQueryChange = onQueryChange,
            onVoiceMessage = onShowMessage,
            onSubmitSearch = onSubmitSearch,
            searchPlaceholder = "Search",
            searchVoicePrompt = "Say a movie or TV show title",
            onClearSearchWhenEmpty = {
                if (state.filters.advancedFilterCount > 0) onResetFilters()
            },
            onRefresh = onRefresh,
            topBarTestTag = "ember_home_top_bar",
            applyClockSafeArea = false,
            leadingSlot = {
                if (watchlistDropdownOptions.isNotEmpty()) {
                    val activeLabel = activeTab?.let { tab ->
                        if (tab.count > 0) "${tab.title} (${tab.count})" else tab.title
                    } ?: "Lists"
                    TrakrDropdownSelector(
                        dialogTitle = "Select List",
                        selectedLabel = activeLabel,
                        options = watchlistDropdownOptions,
                        selectedId = activeTab?.key,
                        onSelect = { chosen ->
                            hasManualRailChoiceForType = true
                            selectedRailKey = chosen.id
                            val matchedTab = railTabs.firstOrNull { it.key == chosen.id }
                            if (matchedTab != null) {
                                if (!matchedTab.isSearchResults) {
                                    onSelectHomeRail(chosen.id)
                                }
                                if (matchedTab.isContinueWatching) {
                                    matchedTab.continueWatchingItems.firstOrNull()?.let { onContinueWatchingFocused(it) }
                                } else {
                                    matchedTab.cards.firstOrNull()?.let { onCardFocused(it) }
                                }
                            }
                        },
                        leadingIcon = if (activeTab?.isContinueWatching == true) StyleKitIcons.vectorFor(StyleKitIconToken.TRAILER) else null,
                        isHighlighted = true,
                        height = TrakrStyle.TopBarControlHeight,
                        shape = TrakrStyle.PillShape,
                        triggerTestTag = "home_watchlist_dropdown_trigger",
                        dialogTestTag = "home_watchlist_dropdown_dialog",
                        optionTestTagPrefix = "home_rail_pill",
                        focusRequester = watchlistDropdownFocusRequester,
                        modifier = Modifier
                            .width(188.dp)
                            .testTag("home_rail_selector_strip")
                    )
                }
            },
            showManageLists = false,
            onOpenManageLists = onOpenManageLists,
            manageListsTestTag = "home_manage_lists_button",
            onSyncNow = null,
            isSyncing = state.isCloudSyncing,
            syncTestTag = "home_sync_now_button",
            filterBadgeTestTag = "home_filter_count_badge",
            showSortPicker = true,
            sortTestTag = "home_sort_picker_button",
            searchTriggerTestTag = "home_search_icon_button",
            searchInputTestTag = "ember_search_input",
            searchClearTestTag = "ember_search_clear_button",
            searchMicTestTag = "ember_voice_search_button",
            showRefreshButton = true,
            isRefreshing = state.isCatalogLoading,
            refreshTestTag = "ember_refresh_button",
            refreshContentDescription = "Refresh catalog",
            resolveDownFocusRequester = {
                val targetKey = state.focusedHomeHero?.cardKey
                    ?: state.focusedHomeCard?.key
                    ?: activeTab?.let { tab ->
                        if (tab.isContinueWatching) tab.continueWatchingItems.firstOrNull()?.card?.key
                        else tab.cards.firstOrNull()?.key
                    }
                targetKey
                    ?.let { cardFocusRequesters[it] }
                    ?.takeIf { it.isAttached }
                    ?.requester
            },
            suppressEntryFocus = activeHomeReturnTarget != null
        )

        if (isAdvancedFiltersExpanded) {
            EmberBasicAndAdvancedFilterBar(
                filters = state.filters,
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

        if (state.isCatalogLoading) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
            )
        }

        val isActiveHomeFullCatalog = activeTab?.key == HomeRailConfigItem.BUILTIN_FULL_CATALOG
        if (isActiveHomeFullCatalog && !isMoviesMode) {
            val visibleMatchCount = activeTab?.cards?.size ?: 0
            val showRecoveryActions = com.example.data.repository.FullCatalogStreamingNowController
                .shouldShowManualRecoveryActions(
                    streamingNowOnly = state.fullCatalogStreamingNowOnly,
                    visibleMatchCount = visibleMatchCount,
                    autoStopped = state.fullCatalogStreamingAutoStopped,
                    hasMore = state.fullCatalogHasMore
                )
            UnscaledChipScope {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusGroup()
                        .testTag("home_full_catalog_streaming_bar"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    com.example.ui.components.TvSelectableChip(
                        label = "Streaming Now",
                        selected = state.fullCatalogStreamingNowOnly,
                        onClick = { onSetFullCatalogStreamingNow(!state.fullCatalogStreamingNowOnly) },
                        modifier = Modifier.testTag("home_full_catalog_streaming_now_chip")
                    )
                    if (showRecoveryActions) {
                        if (state.fullCatalogHasMore && !state.isFullCatalogLoadingMore) {
                            OutlinedButton(
                                onClick = onLoadMoreFullCatalog,
                                shape = TrakrStyle.PillShape,
                                modifier = Modifier
                                    .heightIn(min = 36.dp)
                                    .tvSelectionOutline(shape = TrakrStyle.PillShape, focusScale = 1.0f)
                                    .testTag("home_full_catalog_load_next_page_button")
                            ) {
                                Text("Load Next Page", maxLines = 1, softWrap = false)
                            }
                        }
                        OutlinedButton(
                            onClick = { onSetFullCatalogStreamingNow(false) },
                            shape = TrakrStyle.PillShape,
                            modifier = Modifier
                                .heightIn(min = 36.dp)
                                .tvSelectionOutline(shape = TrakrStyle.PillShape, focusScale = 1.0f)
                                .testTag("home_full_catalog_clear_streaming_filter_button")
                        ) {
                            Text("Clear Filter", maxLines = 1, softWrap = false)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = if (state.fullCatalogStreamingNowOnly) {
                            "$visibleMatchCount streaming now"
                        } else {
                            "$visibleMatchCount loaded"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        // 4. Filtered Multi-Row Wrapped 2:3 Poster Grid (strictly capped at max 10 columns across)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .focusGroup()
        ) {
            val currentTab = activeTab
            val posterScale = LocalPosterScale.current

            when {
                currentTab == null -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = "No titles available right now.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                currentTab.isSearchResults && state.catalogError != null && currentTab.cards.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = state.catalogError,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = onRefresh,
                                shape = RoundedCornerShape(24.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .tvSelectionOutline(shape = RoundedCornerShape(24.dp), focusScale = 1.0f)
                            ) {
                                Text("Try Again", maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
                currentTab.isContinueWatching && currentTab.continueWatchingItems.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = 12.dp),
                        contentAlignment = Alignment.TopStart
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(
                                1.dp,
                                MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("home_continue_watching_empty")
                        ) {
                            Text(
                                text = ContinueWatchingSorter.EMPTY_STATE_MESSAGE,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                            )
                        }
                    }
                }
                !currentTab.isContinueWatching && !state.isCatalogLoading && currentTab.cards.isEmpty() -> {
                    val emptyFullCatalogStreaming = currentTab.key == HomeRailConfigItem.BUILTIN_FULL_CATALOG &&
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
                                    state.query.isNotBlank() || state.filters.advancedFilterCount > 0 ->
                                        "No titles matched your search or filters in ${currentTab.title}."
                                    else ->
                                        "No titles currently in ${currentTab.title}."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (emptyFullCatalogStreaming) {
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    if (state.fullCatalogHasMore) {
                                        Button(
                                            onClick = onLoadMoreFullCatalog,
                                            shape = RoundedCornerShape(20.dp),
                                            modifier = Modifier
                                                .heightIn(min = 42.dp)
                                                .tvSelectionOutline(shape = RoundedCornerShape(20.dp), focusScale = 1.0f)
                                                .testTag("home_full_catalog_empty_load_next_page")
                                        ) {
                                            Text("Load Next Page", maxLines = 1, softWrap = false)
                                        }
                                    }
                                    OutlinedButton(
                                        onClick = { onSetFullCatalogStreamingNow(false) },
                                        shape = RoundedCornerShape(20.dp),
                                        modifier = Modifier
                                            .heightIn(min = 42.dp)
                                            .tvSelectionOutline(shape = RoundedCornerShape(20.dp), focusScale = 1.0f)
                                            .testTag("home_full_catalog_empty_clear_filter")
                                    ) {
                                        Text("Clear Filter", maxLines = 1, softWrap = false)
                                    }
                                }
                            } else if (state.query.isNotBlank() || state.filters.advancedFilterCount > 0) {
                                OutlinedButton(
                                    onClick = onResetFilters,
                                    shape = RoundedCornerShape(20.dp),
                                    modifier = Modifier
                                        .heightIn(min = 42.dp)
                                        .tvSelectionOutline(shape = RoundedCornerShape(20.dp), focusScale = 1.0f)
                                        .testTag("reset_filters_button")
                                ) {
                                    Text("Reset Filters", maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }
                }
                else -> {
                    val preparedCwItems = remember(
                        currentTab.isContinueWatching,
                        currentTab.continueWatchingItems,
                        state.unwatchedEpisodeCounts,
                        state.movieProgressMap,
                        watchlistKeys
                    ) {
                        if (!currentTab.isContinueWatching) emptyList()
                        else currentTab.continueWatchingItems.mapIndexed { idx, item ->
                            val mediaKey = item.card.toProgressMediaKey()
                            PreparedHomeCwItem(
                                index = idx,
                                gridKey = "cw_${item.card.key}",
                                item = item,
                                unwatchedCount = if (item.card.isShow) {
                                    state.unwatchedEpisodeCounts[mediaKey] ?: item.unwatchedCount
                                } else 0,
                                progressFraction = if (!item.card.isShow) {
                                    maxOf(item.progressFraction, state.movieProgressMap[mediaKey] ?: 0f)
                                } else item.progressFraction,
                                subtitleOverride = resolvePosterLine2Subtitle(
                                    card = item.card,
                                    queuedContinueWatching = item,
                                    fallbackCategory = "Continue Watching"
                                ),
                                isInWatchlist = mediaKey in watchlistKeys || item.card.key in watchlistKeys
                            )
                        }
                    }
                    val preparedTabCards = remember(
                        currentTab.isContinueWatching,
                        currentTab.key,
                        currentTab.title,
                        currentTab.cards,
                        continueWatchingByCardKey,
                        state.unwatchedEpisodeCounts,
                        state.movieProgressMap,
                        watchedKeys,
                        watchlistKeys
                    ) {
                        if (currentTab.isContinueWatching) emptyList()
                        else currentTab.cards.mapIndexed { idx, card ->
                            val mediaKey = card.toProgressMediaKey()
                            val matchedCw = continueWatchingByCardKey[card.key]
                            PreparedHomePosterItem(
                                index = idx,
                                gridKey = "${currentTab.key}_${card.key}",
                                card = card,
                                unwatchedCount = if (card.isShow) {
                                    state.unwatchedEpisodeCounts[mediaKey] ?: matchedCw?.unwatchedCount ?: 0
                                } else 0,
                                progressFraction = state.movieProgressMap[mediaKey] ?: 0f,
                                subtitleOverride = resolvePosterLine2Subtitle(
                                    card = card,
                                    queuedContinueWatching = matchedCw,
                                    fallbackCategory = currentTab.title
                                ),
                                isWatched = mediaKey in watchedKeys || card.key in watchedKeys,
                                isInWatchlist = mediaKey in watchlistKeys || card.key in watchlistKeys
                            )
                        }
                    }
                    val isFullCatalogTab = currentTab.key == HomeRailConfigItem.BUILTIN_FULL_CATALOG
                    LaunchedEffect(
                        isFullCatalogTab,
                        preparedTabCards.size,
                        state.fullCatalogHasMore,
                        state.isFullCatalogLoadingMore
                    ) {
                        if (!isFullCatalogTab || !state.fullCatalogHasMore || state.isFullCatalogLoadingMore) return@LaunchedEffect
                        androidx.compose.runtime.snapshotFlow {
                            gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
                        }.collect { lastVisible ->
                            if (preparedTabCards.isNotEmpty() && lastVisible >= (preparedTabCards.size - 8).coerceAtLeast(0)) {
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
                            .testTag("home_poster_grid")
                    ) {
                        if (currentTab.isContinueWatching) {
                            items(
                                items = preparedCwItems,
                                key = { it.gridKey }
                            ) { prepared ->
                                val item = prepared.item
                                val cardRequester = remember(item.card.key) {
                                    cardFocusRequesters.getOrPut(item.card.key) { AttachedFocusRequester() }
                                }
                                Box(modifier = Modifier.testTag("cw_item_${item.card.key}")) {
                                    EmberPosterCard(
                                        card = item.card,
                                        modifier = Modifier.attachSafeFocusRequester(cardRequester),
                                        subtitleOverride = prepared.subtitleOverride,
                                        unwatchedCount = prepared.unwatchedCount,
                                        progressFraction = prepared.progressFraction,
                                        isWatched = false,
                                        isInWatchlist = prepared.isInWatchlist,
                                        compact = true,
                                        landscapeMode = false,
                                        onFocused = { onContinueWatchingFocused(item) },
                                        onClick = {
                                            lastOpenedCardIndex = prepared.index
                                            when {
                                                onOpenTitleFromRailWithIndex != null ->
                                                    onOpenTitleFromRailWithIndex(currentTab.key, prepared.index, item.card)
                                                onOpenTitleFromRail != null ->
                                                    onOpenTitleFromRail(currentTab.key, item.card)
                                                else -> onOpenTitle(item.card)
                                            }
                                        },
                                        onLongPress = {
                                            lastOpenedCardIndex = prepared.index
                                            when {
                                                onLongPressCardWithContext != null ->
                                                    onLongPressCardWithContext(currentTab.key, prepared.index, item.card)
                                                onLongPressCard != null -> onLongPressCard(item.card)
                                                else -> quickMenuCard = item.card
                                            }
                                        }
                                    )
                                }
                            }
                        } else {
                            items(
                                items = preparedTabCards,
                                key = { it.gridKey }
                            ) { prepared ->
                                val card = prepared.card
                                val cardRequester = remember(card.key) {
                                    cardFocusRequesters.getOrPut(card.key) { AttachedFocusRequester() }
                                }
                                EmberPosterCard(
                                    card = card,
                                    modifier = Modifier.attachSafeFocusRequester(cardRequester),
                                    subtitleOverride = prepared.subtitleOverride,
                                    unwatchedCount = prepared.unwatchedCount,
                                    progressFraction = prepared.progressFraction,
                                    isWatched = prepared.isWatched,
                                    isInWatchlist = prepared.isInWatchlist,
                                    compact = true,
                                    landscapeMode = false,
                                    onFocused = { onCardFocused(card) },
                                    onClick = {
                                        lastOpenedCardIndex = prepared.index
                                        when {
                                            onOpenTitleFromRailWithIndex != null ->
                                                onOpenTitleFromRailWithIndex(currentTab.key, prepared.index, card)
                                            onOpenTitleFromRail != null ->
                                                onOpenTitleFromRail(currentTab.key, card)
                                            else -> onOpenTitle(card)
                                        }
                                    },
                                    onLongPress = {
                                        lastOpenedCardIndex = prepared.index
                                        when {
                                            onLongPressCardWithContext != null ->
                                                onLongPressCardWithContext(currentTab.key, prepared.index, card)
                                            onLongPressCard != null -> onLongPressCard(card)
                                            else -> quickMenuCard = card
                                        }
                                    }
                                )
                            }

                            if (isFullCatalogTab && (state.fullCatalogHasMore || state.isFullCatalogLoadingMore)) {
                                item(
                                    key = "home_full_catalog_load_more_footer",
                                    span = { GridItemSpan(maxLineSpan) }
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
                                                    .testTag("home_full_catalog_loading_more")
                                            )
                                        } else {
                                            OutlinedButton(
                                                onClick = onLoadMoreFullCatalog,
                                                shape = RoundedCornerShape(24.dp),
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .tvSelectionOutline(shape = RoundedCornerShape(24.dp), focusScale = 1.0f)
                                                    .testTag("home_full_catalog_load_more")
                                            ) {
                                                Text(
                                                    text = "Load More (${preparedTabCards.size} loaded)",
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            if (currentTab.isSearchResults && state.hasMore) {
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (state.isCatalogLoading) {
                                            CircularProgressIndicator(modifier = Modifier.size(28.dp))
                                        } else {
                                            OutlinedButton(
                                                onClick = onLoadMore,
                                                shape = RoundedCornerShape(24.dp),
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .tvSelectionOutline(shape = RoundedCornerShape(24.dp), focusScale = 1.0f)
                                                    .testTag("load_more_button")
                                            ) {
                                                Text("Load More (${state.cards.size} of ${state.totalResults})", maxLines = 1, softWrap = false)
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

    quickMenuCard?.let { selectedCard ->
        val mediaKey = selectedCard.toProgressMediaKey()
        val isWatched = mediaKey in watchedKeys || selectedCard.key in watchedKeys
        val isInWatchlist = mediaKey in watchlistKeys || selectedCard.key in watchlistKeys
        PosterQuickActionsDialog(
            card = selectedCard,
            isWatched = isWatched,
            isInWatchlist = isInWatchlist,
            onMarkWatched = {
                quickMenuCard = null
                onQuickMarkWatched(selectedCard)
            },
            onToggleWatchlist = {
                quickMenuCard = null
                onQuickToggleWatchlist(selectedCard)
            },
            onWatchHeatVod = {
                quickMenuCard = null
                onQuickWatchHeatVod(selectedCard)
            },
            onWatchVodUltra = {
                quickMenuCard = null
                onQuickWatchVodUltra(selectedCard)
            },
            onDismiss = { quickMenuCard = null },
            onBlockedUnreleased = {
                quickMenuCard = null
                onQuickMarkWatched(selectedCard)
            }
        )
    }
}

/**
 * Resolves Line 2 under each 2:3 Home poster card:
 * - Displays `"Continue Watching"` for active Continue Watching cards.
 * - Otherwise displays the release Year (falling back cleanly if year is unavailable).
 */
internal fun resolvePosterLine2Subtitle(
    card: EmberCard,
    queuedContinueWatching: ContinueWatchingRailItem?,
    fallbackCategory: String
): String {
    if (fallbackCategory.equals("Continue Watching", ignoreCase = true) || queuedContinueWatching != null) {
        return "Continue Watching"
    }
    return card.year?.toString()?.takeIf { it.isNotBlank() }
        ?: fallbackCategory.ifBlank { if (card.isShow) "TV Show" else "Movie" }
}

/**
 * Compact D-pad Quick-Action Dialog triggered by Long-Press OK on any Home poster card.
 */
@Composable
internal fun PosterQuickActionsDialog(
    card: EmberCard,
    isWatched: Boolean,
    isInWatchlist: Boolean,
    onMarkWatched: () -> Unit,
    onToggleWatchlist: () -> Unit,
    onWatchHeatVod: () -> Unit,
    onWatchVodUltra: () -> Unit,
    onDismiss: () -> Unit,
    hasHeatVod: Boolean = card.availableOnVseeBox || !card.isCam,
    hasVodUltra: Boolean = false,
    onBlockedUnreleased: (() -> Unit)? = null
) {
    val neutralFocusRequester = remember { FocusRequester() }
    val firstOptionFocusRequester = remember { FocusRequester() }
    var hasUserDpadInput by remember(card.key) { mutableStateOf(false) }

    LaunchedEffect(card.key) {
        neutralFocusRequester.safeRequestFocusAfterFrame()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = TrakrStyle.DialogShape,
        modifier = Modifier.testTag("poster_quick_actions_dialog"),
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = card.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = listOfNotNull(card.year?.toString(), if (card.isShow) "TV Show" else "Movie").joinToString(" • "),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .onPreviewKeyEvent { ev ->
                        if (ev.type == KeyEventType.KeyDown &&
                            (ev.key == Key.DirectionDown || ev.key == Key.DirectionUp ||
                                ev.key == Key.DirectionLeft || ev.key == Key.DirectionRight)
                        ) {
                            hasUserDpadInput = true
                        }
                        false
                    }
                    .focusGroup(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(1.dp)
                        .focusRequester(neutralFocusRequester)
                        .onPreviewKeyEvent { ev ->
                            if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (ev.key) {
                                Key.DirectionDown, Key.DirectionUp, Key.DirectionLeft, Key.DirectionRight -> {
                                    hasUserDpadInput = true
                                    firstOptionFocusRequester.safeRequestFocus()
                                    true
                                }
                                Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> true
                                else -> false
                            }
                        }
                        .focusable()
                        .testTag("quick_action_neutral_focus_anchor")
                )
                // 1st Option: Add to Watchlist / Remove from Watchlist
                QuickActionMenuRow(
                    label = if (isInWatchlist) "Remove from Watchlist" else "Add to Watchlist",
                    icon = if (isInWatchlist) com.example.ui.theme.TrakrIcons.WatchlistRemove else com.example.ui.theme.TrakrIcons.WatchlistAdd,
                    showFocusHighlight = hasUserDpadInput,
                    testTag = "quick_action_toggle_watchlist",
                    modifier = Modifier.focusRequester(firstOptionFocusRequester),
                    onClick = onToggleWatchlist
                )
                // 2nd Option: Smart Mark as Watched / Mark as Unwatched (guarded for unreleased titles)
                val isQuickActionUnreleased = remember(card.releaseDate, card.year) {
                    com.example.data.repository.WatchProgressRepository.isFutureReleaseDate(
                        rawDate = card.releaseDate,
                        fallbackYear = card.year
                    )
                }
                val blockQuickWatched = isQuickActionUnreleased && !isWatched
                QuickActionMenuRow(
                    label = when {
                        isWatched -> "Mark as Unwatched"
                        blockQuickWatched -> "Not released yet"
                        else -> "Mark as Watched"
                    },
                    icon = if (isWatched) com.example.ui.theme.TrakrIcons.Watched else com.example.ui.theme.TrakrIcons.Unwatched,
                    showFocusHighlight = hasUserDpadInput,
                    testTag = "quick_action_mark_watched",
                    onClick = {
                        if (blockQuickWatched) {
                            onBlockedUnreleased?.invoke()
                        } else {
                            onMarkWatched()
                        }
                    }
                )
                val quickPlayTarget = remember(hasHeatVod, hasVodUltra) {
                    VodAvailability.resolvePlayTarget(
                        hasHeatVod = hasHeatVod,
                        hasVodUltra = hasVodUltra
                    )
                }
                if (quickPlayTarget.isAvailable) {
                    QuickActionMenuRow(
                        label = "Play",
                        icon = com.example.ui.theme.TrakrIcons.Play,
                        showFocusHighlight = hasUserDpadInput,
                        testTag = "quick_action_play",
                        onClick = {
                            when (quickPlayTarget) {
                                PlayTarget.HEAT_VOD -> onWatchHeatVod()
                                PlayTarget.VOD_ULTRA -> onWatchVodUltra()
                                PlayTarget.UNAVAILABLE -> Unit
                            }
                        }
                    )
                } else {
                    VodPlayActionButton(
                        playTarget = PlayTarget.UNAVAILABLE,
                        height = 44.dp,
                        testTag = "quick_action_play",
                        modifier = Modifier.fillMaxWidth(),
                        onPlay = {}
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .tvSelectionOutline(shape = RoundedCornerShape(18.dp), focusScale = 1.0f)
                    .testTag("quick_action_close")
            ) {
                Text("Cancel", maxLines = 1, softWrap = false)
            }
        }
    )
}

@Composable
private fun QuickActionMenuRow(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    testTag: String,
    onClick: () -> Unit,
    showFocusHighlight: Boolean = true,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val effectiveFocused = focused && showFocusHighlight
    val shape = RoundedCornerShape(12.dp)
    Surface(
        onClick = onClick,
        interactionSource = interaction,
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(
            width = 1.dp,
            color = if (effectiveFocused) Color.Transparent else MaterialTheme.colorScheme.outline
        ),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .tvFocusBorderOverlay(focused = effectiveFocused, shape = shape, focusScale = 1.0f)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Shared Top Header Row across Shows Home, Movies Home, and Discover:
 * Displays the focused title (bold, left-aligned) on one horizontal row aligned with the
 * right-pinned Clock/Date pill (`NaboClockDateOverlay`) with guaranteed zero overlap.
 */
@Composable
internal fun FocusedTitleTopHeaderRow(
    title: String,
    fallbackTitle: String = "",
    modifier: Modifier = Modifier
) {
    val displayTitle = title.trim().ifBlank { fallbackTitle.trim() }
    Box(
        modifier = modifier
            .height(TrakrStyle.TopBarHeight)
            .tvTopBarClockSafeArea()
            .testTag("unified_top_header_row"),
        contentAlignment = Alignment.CenterStart
    ) {
        Text(
            text = displayTitle,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("hero_title")
        )
    }
}

/**
 * Fixed-dimension, non-scaling metadata chip used in the Hero Zone across Shows Home,
 * Movies Home, and Discover. Strictly locked to fixed [width] and [height] bounds with
 * centered single-line ellipsis text inside [UnscaledChipScope].
 */
@Composable
internal fun FixedHeroMetaChip(
    text: String,
    width: Dp,
    testTag: String,
    height: Dp = 26.dp,
    containerColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    borderColor: Color = MaterialTheme.colorScheme.outline.copy(alpha = 0.72f),
    leadingIconToken: StyleKitIconToken? = null,
    leadingIconTint: Color = contentColor,
    fontWeight: FontWeight = FontWeight.Bold
) {
    UnscaledChipScope {
        Surface(
            color = containerColor,
            shape = TrakrStyle.BadgeShape,
            border = BorderStroke(1.dp, borderColor),
            modifier = Modifier
                .width(width)
                .height(height)
                .semantics(mergeDescendants = true) {}
                .testTag(testTag)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)
            ) {
                if (leadingIconToken != null) {
                    StyleKitIcon(
                        token = leadingIconToken,
                        contentDescription = null,
                        tint = leadingIconTint,
                        modifier = Modifier.size(13.dp)
                    )
                }
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = fontWeight,
                    color = contentColor,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

/**
 * Unified Ambient Hero Info Zone shared by Shows Home, Movies Home, and Discover:
 * - Left: 2:3 vertical poster card sized to TV Show detail hero dimensions (`128.dp x 192.dp`, 100% scale).
 * - Right (exact `192.dp` height, `Arrangement.SpaceBetween`):
 *   - Row 1: Fixed-size metadata chips in exact Shows or Movies order (exempt from scaling).
 *   - Row 2: 2-line synopsis with ellipsis overflow.
 *   - Row 3: Compact progress/status card anchored flush with the poster bottom edge.
 */
@Composable
internal fun NaboFocusedHeroBanner(
    hero: FocusedMediaHeroUiModel?,
    modifier: Modifier = Modifier,
    @Suppress("UNUSED_PARAMETER") onClick: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val canvasBg = MaterialTheme.colorScheme.background
    val heroShape = RoundedCornerShape(10.dp)

    // Hero display banner is intentionally non-focusable and non-selectable so D-pad navigation
    // flows smoothly between controls and poster grids without trapping focus here.
    Box(
        modifier = modifier
            .clip(heroShape)
            .background(canvasBg)
            .testTag("home_focused_hero_banner")
    ) {
        if (hero == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Highlight any show or movie below",
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White
                    )
                    Text(
                        text = "Ratings, status, release dates, runtime, and watch progress appear here as you browse.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            return
        }

        // Seamless ambient backdrop fading directly into canvas background
        val backdropUrl = remember(hero.backdropUrl, hero.posterUrl) {
            EmberCard.resolvePosterUrl(hero.backdropUrl?.takeIf { it.isNotBlank() } ?: hero.posterUrl, width = 780)
        }
        if (!backdropUrl.isNullOrBlank()) {
            val backdropReq = remember(context, backdropUrl) {
                ImageRequest.Builder(context)
                    .data(backdropUrl)
                    .crossfade(true)
                    .build()
            }
            AsyncImage(
                model = backdropReq,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alpha = 0.34f,
                modifier = Modifier.fillMaxSize()
            )
        }
        // Horizontal scrim for crisp text contrast
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        colorStops = arrayOf(
                            0.0f to canvasBg.copy(alpha = 0.96f),
                            0.48f to canvasBg.copy(alpha = 0.76f),
                            0.85f to canvasBg.copy(alpha = 0.54f),
                            1.0f to canvasBg.copy(alpha = 0.92f)
                        )
                    )
                )
        )
        // Bottom vertical scrim seamlessly melting hero into the control bar below
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to canvasBg.copy(alpha = 0.32f),
                            0.65f to Color.Transparent,
                            1.0f to canvasBg
                        )
                    )
                )
        )

        val isMovieHero = !hero.isShow || hero.focusMode == FocusedMediaFocusMode.MOVIE

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.Top
        ) {
            // Left: Crisp 2:3 vertical poster sized to TV Show Detail hero dimensions (128dp x 192dp at 100% scale)
            val posterUrl = remember(hero.posterUrl) {
                EmberCard.resolvePosterUrl(hero.posterUrl, width = 342)
            }
            var posterError by remember(posterUrl) { mutableStateOf(false) }
            Box(
                modifier = Modifier
                    .width(UiScalingConfig.HERO_POSTER_WIDTH_DP)
                    .height(UiScalingConfig.HERO_POSTER_HEIGHT_DP)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .testTag("home_hero_poster"),
                contentAlignment = Alignment.Center
            ) {
                if (!posterUrl.isNullOrBlank() && !posterError) {
                    val posterReq = remember(context, posterUrl) {
                        ImageRequest.Builder(context)
                            .data(posterUrl)
                            .crossfade(true)
                            .build()
                    }
                    AsyncImage(
                        model = posterReq,
                        contentDescription = hero.title,
                        contentScale = ContentScale.Crop,
                        onError = { posterError = true },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    StyleKitIcon(
                        token = if (isMovieHero) StyleKitIconToken.MOVIE else StyleKitIconToken.TV_SHOW,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }

            // Right: Exact height of poster (192dp) with SpaceBetween so Row 3 sits dead-flush with poster bottom edge
            Column(
                modifier = Modifier
                    .weight(1f)
                    .height(UiScalingConfig.HERO_POSTER_HEIGHT_DP),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Row 1: Fixed-size Metadata Chips (exact Shows or Movies order, strictly exempt from scaling)
                if (isMovieHero) {
                    val resolvedMovieRuntime = remember(hero.runtimeMinutes, hero.runtimeDisplay) {
                        MetadataRepository.formatMovieRuntimeStrict(hero.runtimeMinutes, hero.runtimeDisplay)
                    }
                    val resolvedMovieStatus = remember(hero.movieStatus, hero.originalAirDate) {
                        val raw = hero.movieStatus.trim()
                            .takeUnless { it.contains("streaming", ignoreCase = true) }
                            .orEmpty()
                        raw.ifBlank {
                            com.example.data.repository.ShowStatusFormatter.resolveMovieReleaseStatusBadge(
                                movieStatus = null,
                                releaseDateIso = hero.originalAirDate
                            )
                        }.ifBlank { "RELEASED" }
                    }
                    UnscaledChipScope {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 28.dp)
                                .testTag("hero_movie_metadata_row"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            // 1. MPAA rating
                            if (hero.contentRating.isNotBlank()) {
                                FixedHeroMetaChip(
                                    text = hero.contentRating,
                                    width = 64.dp,
                                    testTag = "hero_content_rating"
                                )
                            }
                            // 2. Studio / source badge
                            if (hero.originatingService.isNotBlank()) {
                                FixedHeroMetaChip(
                                    text = hero.originatingService,
                                    width = 104.dp,
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f),
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                    borderColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.72f),
                                    leadingIconToken = StyleKitIconToken.SERVICE,
                                    testTag = "hero_originating_service_badge"
                                )
                            }
                            // 3. Runtime chip (Xh Ym or N/A)
                            FixedHeroMetaChip(
                                text = resolvedMovieRuntime,
                                width = 76.dp,
                                leadingIconToken = StyleKitIconToken.SCHEDULE,
                                testTag = "hero_movie_runtime"
                            )
                            // 4. Release status chip
                            if (resolvedMovieStatus.isNotBlank()) {
                                val isUpcoming = resolvedMovieStatus.equals("UPCOMING", ignoreCase = true) ||
                                    resolvedMovieStatus.contains("PROD", ignoreCase = true)
                                val statusAccent = if (isUpcoming) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                                FixedHeroMetaChip(
                                    text = resolvedMovieStatus,
                                    width = 104.dp,
                                    containerColor = statusAccent.copy(alpha = 0.22f),
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                    borderColor = statusAccent.copy(alpha = 0.72f),
                                    fontWeight = FontWeight.ExtraBold,
                                    testTag = "hero_movie_status_badge"
                                )
                            }
                            // 5. Star rating
                            if (hero.imdbRating.isNotBlank()) {
                                FixedHeroMetaChip(
                                    text = hero.imdbRating,
                                    width = 68.dp,
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                    borderColor = HeroImdbGold.copy(alpha = 0.65f),
                                    leadingIconToken = StyleKitIconToken.STAR,
                                    leadingIconTint = HeroImdbGold,
                                    testTag = "hero_imdb_rating"
                                )
                            }
                        }
                    }
                } else {
                    val airedSeasonsLabel = remember(hero.airedSeasonsCount) {
                        com.example.data.repository.ShowStatusFormatter.formatAiredSeasonsLabel(hero.airedSeasonsCount)
                    }
                    val endedOrCanceledBadge = remember(hero.showStatus) {
                        com.example.data.repository.EpisodeMilestoneTagger
                            .resolveShowEndedOrCanceledBadge(hero.showStatus)
                    }
                    val returningStatusBadge = remember(hero.showStatus, hero.expectedReturnDateIso, endedOrCanceledBadge) {
                        if (endedOrCanceledBadge == null) {
                            com.example.data.repository.ShowStatusFormatter.resolveReturningStatusLabel(
                                showStatus = hero.showStatus,
                                expectedReturnDateIso = hero.expectedReturnDateIso
                            )
                        } else null
                    }
                    val showStatusBadge = remember(endedOrCanceledBadge, returningStatusBadge) {
                        val raw = endedOrCanceledBadge ?: returningStatusBadge ?: return@remember null
                        if (raw.equals("Returning", ignoreCase = true)) "RETURNING" else raw.uppercase(Locale.US)
                    }

                    UnscaledChipScope {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("hero_show_metadata_row"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            // 1. Content rating (TV-14)
                            if (hero.contentRating.isNotBlank()) {
                                FixedHeroMetaChip(
                                    text = hero.contentRating,
                                    width = 64.dp,
                                    testTag = "hero_content_rating"
                                )
                            }
                            // 2. Network / source badge (NBC)
                            if (hero.originatingService.isNotBlank()) {
                                FixedHeroMetaChip(
                                    text = hero.originatingService,
                                    width = 96.dp,
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f),
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                    borderColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.72f),
                                    leadingIconToken = StyleKitIconToken.SERVICE,
                                    testTag = "hero_originating_service_badge"
                                )
                            }
                            // 3. Aired Seasons Count chip (9 SEASONS / 1 SEASON; omitted if 0/unavailable)
                            if (!airedSeasonsLabel.isNullOrBlank()) {
                                FixedHeroMetaChip(
                                    text = airedSeasonsLabel,
                                    width = 96.dp,
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                    borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.72f),
                                    fontWeight = FontWeight.ExtraBold,
                                    testTag = "hero_aired_seasons_badge"
                                )
                            }
                            // 4. Status chip (ENDED / CANCELED / RETURNING + optional return date)
                            if (showStatusBadge != null) {
                                val isCanceled = showStatusBadge == "CANCELED"
                                val isReturning = endedOrCanceledBadge == null
                                val badgeColor = when {
                                    isCanceled -> MaterialTheme.colorScheme.error
                                    isReturning -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                }
                                FixedHeroMetaChip(
                                    text = showStatusBadge,
                                    width = 136.dp,
                                    containerColor = badgeColor.copy(alpha = 0.22f),
                                    contentColor = if (isCanceled) Color(0xFFFCA5A5) else MaterialTheme.colorScheme.onSurface,
                                    borderColor = badgeColor.copy(alpha = 0.72f),
                                    fontWeight = FontWeight.ExtraBold,
                                    testTag = "hero_show_status_badge"
                                )
                            }
                            // 5. Star rating (★ 8.6)
                            if (hero.imdbRating.isNotBlank()) {
                                FixedHeroMetaChip(
                                    text = hero.imdbRating,
                                    width = 68.dp,
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                    borderColor = HeroImdbGold.copy(alpha = 0.65f),
                                    leadingIconToken = StyleKitIconToken.STAR,
                                    leadingIconTint = HeroImdbGold,
                                    testTag = "hero_imdb_rating"
                                )
                            }
                        }
                    }
                }

                // Row 2: 2-line Synopsis with ellipsis overflow
                val descText = hero.description.ifBlank {
                    if (hero.isLoadingDetails) "Loading description…" else "Select to view full details, cast, and streaming options."
                }
                Text(
                    text = descText,
                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 19.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("hero_description")
                )

                // Row 3: Compact Progress / Status Card anchored flush with the poster bottom edge
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.78f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("hero_progress_card")
                ) {
                    if (isMovieHero) {
                        val resolvedMovieRuntimeEnd = remember(hero.runtimeMinutes, hero.runtimeDisplay) {
                            MetadataRepository.formatMovieRuntimeStrict(hero.runtimeMinutes, hero.runtimeDisplay)
                        }
                        val hasRuntime = !resolvedMovieRuntimeEnd.equals("N/A", ignoreCase = true)
                        val startBound = remember(hero.runtimeMinutes, hero.progressFraction, hasRuntime) {
                            if (!hasRuntime) {
                                "N/A"
                            } else if (hero.runtimeMinutes > 0 && hero.progressFraction > 0.01f) {
                                val elapsedMin = (hero.runtimeMinutes * hero.progressFraction.coerceIn(0f, 1f)).roundToInt()
                                MetadataRepository.formatRuntimeHrMin(elapsedMin, allowZero = true)
                            } else {
                                "0 hr 00 min"
                            }
                        }
                        val movieStatusPillText = when {
                            hero.progressPercent >= 100 || hero.progressFraction >= 0.995f -> "Watched"
                            hero.progressPercent > 0 || hero.progressFraction > 0.01f -> "In Progress"
                            else -> "Unwatched"
                        }
                        val movieStatusPillColor = when {
                            hero.progressPercent >= 100 || hero.progressFraction >= 0.995f -> Color(0xFF10B981)
                            hero.progressPercent > 0 || hero.progressFraction > 0.01f -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.outline
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Watch Progress • ${hero.progressPercent}%",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("hero_progress_label")
                                )
                                FixedHeroMetaChip(
                                    text = movieStatusPillText,
                                    width = 96.dp,
                                    height = 22.dp,
                                    containerColor = movieStatusPillColor.copy(alpha = 0.24f),
                                    contentColor = Color.White,
                                    borderColor = movieStatusPillColor.copy(alpha = 0.78f),
                                    testTag = "hero_movie_progress_status_pill"
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                val isFutureMovieRelease = com.example.data.repository.WatchProgressRepository.isFutureReleaseDate(hero.originalAirDate)
                                Text(
                                    text = "Release Date: ${hero.originalAirDate.ifBlank { "TBA" }}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isFutureMovieRelease) com.example.ui.theme.FutureReleaseDateGold else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.testTag("hero_original_date")
                                )
                                Text(
                                    text = "Last Watched: ${hero.lastWatchedDate.ifBlank { "Not yet" }}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.testTag("hero_last_watched_date")
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = startBound,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.testTag("hero_runtime_bound_start")
                                )
                                LinearProgressIndicator(
                                    progress = { hero.progressFraction.coerceIn(0f, 1f) },
                                    color = MaterialTheme.colorScheme.primary,
                                    trackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(4.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .testTag("hero_progress_bar")
                                )
                                Text(
                                    text = resolvedMovieRuntimeEnd,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.testTag("hero_runtime_bound_end")
                                )
                            }
                        }
                    } else {
                        val unwatchedCount = remember(
                            hero.unwatchedAvailableCount,
                            hero.totalAiredEpisodes,
                            hero.watchedEpisodes
                        ) {
                            when {
                                hero.unwatchedAvailableCount > 0 -> hero.unwatchedAvailableCount
                                hero.totalAiredEpisodes > 0 -> (hero.totalAiredEpisodes - hero.watchedEpisodes).coerceAtLeast(0)
                                else -> 0
                            }
                        }
                        val nextEpCode = remember(hero.nextEpisodeCode, hero.episodeCode) {
                            hero.nextEpisodeCode.trim().ifBlank { hero.episodeCode.trim() }
                        }
                        val progressLabel = if (hero.totalAiredEpisodes > 0) {
                            "Watch Progress • ${hero.progressPercent}% (${hero.watchedEpisodes}/${hero.totalAiredEpisodes} available)"
                        } else {
                            "Watch Progress • ${hero.progressPercent}%"
                        }
                        val endBound = hero.runtimeDisplay.trim().ifBlank { "N/A" }
                        val startBound = if (endBound.equals("N/A", ignoreCase = true)) {
                            "N/A"
                        } else if (hero.runtimeMinutes > 0 && hero.progressFraction > 0.01f) {
                            val elapsed = (hero.runtimeMinutes * hero.progressFraction.coerceIn(0f, 1f)).roundToInt()
                            MetadataRepository.formatRuntimeHrMin(elapsed, allowZero = true)
                        } else {
                            "0 hr 00 min"
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = progressLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("hero_progress_label")
                                )
                                if (unwatchedCount > 0) {
                                    FixedHeroMetaChip(
                                        text = "$unwatchedCount unwatched",
                                        width = 108.dp,
                                        height = 22.dp,
                                        containerColor = Color(0xFFF59E0B),
                                        contentColor = Color(0xFF1A1200),
                                        borderColor = Color(0xFFD97706),
                                        fontWeight = FontWeight.ExtraBold,
                                        testTag = "hero_unwatched_pill"
                                    )
                                } else if (hero.totalAiredEpisodes > 0 && hero.watchedEpisodes >= hero.totalAiredEpisodes) {
                                    FixedHeroMetaChip(
                                        text = "Watched",
                                        width = 96.dp,
                                        height = 22.dp,
                                        containerColor = Color(0xFF10B981).copy(alpha = 0.24f),
                                        contentColor = Color.White,
                                        borderColor = Color(0xFF10B981).copy(alpha = 0.78f),
                                        fontWeight = FontWeight.ExtraBold,
                                        testTag = "hero_caught_up_pill"
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                val isFutureShowAir = com.example.data.repository.WatchProgressRepository.isFutureReleaseDate(hero.originalAirDate)
                                Text(
                                    text = "Original Air: ${hero.originalAirDate.ifBlank { "TBA" }}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isFutureShowAir) com.example.ui.theme.FutureReleaseDateGold else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.testTag("hero_original_date")
                                )
                                Text(
                                    text = "Last Watched: ${hero.lastWatchedDate.ifBlank { "Not yet" }}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.testTag("hero_last_watched_date")
                                )
                                if (nextEpCode.isNotBlank()) {
                                    Text(
                                        text = "Next Ep: $nextEpCode",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.testTag("hero_next_episode")
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = startBound,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.testTag("hero_runtime_bound_start")
                                )
                                LinearProgressIndicator(
                                    progress = { hero.progressFraction.coerceIn(0f, 1f) },
                                    color = MaterialTheme.colorScheme.primary,
                                    trackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(4.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .testTag("hero_progress_bar")
                                )
                                Text(
                                    text = endBound,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.testTag("hero_runtime_bound_end")
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class PreparedHomeCwItem(
    val index: Int,
    val gridKey: String,
    val item: ContinueWatchingRailItem,
    val unwatchedCount: Int,
    val progressFraction: Float,
    val subtitleOverride: String?,
    val isInWatchlist: Boolean
)

private data class PreparedHomePosterItem(
    val index: Int,
    val gridKey: String,
    val card: EmberCard,
    val unwatchedCount: Int,
    val progressFraction: Float,
    val subtitleOverride: String?,
    val isWatched: Boolean,
    val isInWatchlist: Boolean
)
