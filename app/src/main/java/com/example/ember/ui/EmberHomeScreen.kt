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
import androidx.compose.foundation.lazy.grid.GridCells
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
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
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
import com.example.ui.components.TvLoadMoreChipFooter
import com.example.ui.components.attachSafeFocusRequester
import com.example.ui.components.computeRowStartIndexForPinning
import com.example.ui.components.detectLazyGridColumns
import com.example.ui.components.pinFocusedPosterRowIfClipped
import com.example.ui.components.rememberAttachedFocusRequester
import com.example.ui.components.requestAttachedFocusForKey
import com.example.ui.components.safeDirectionalFocus
import com.example.ui.components.safeRequestFocus
import com.example.ui.components.safeRequestFocusAfterFrame
import com.example.ui.components.tvFocusBorderOverlay
import com.example.ui.components.tvLongPressUpToMenu
import com.example.ui.components.tvSelectionOutline
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
import java.util.Locale
import kotlin.math.roundToInt

private val HeroImdbGold = Color(0xFFF5C518)

internal object HomeHeroMetadataFormatter {
    private val yearRegex = Regex("\\b(19\\d{2}|20\\d{2})\\b")

    /**
     * Formats TV release year spans for the Home hero metadata line:
     * - Ended / Canceled shows: `"startYear - endYear"` (e.g., `"2014 - 2021"`).
     * - Still airing / returning / unknown status or end year: `"startYear - ?"` (e.g., `"2024 - ?"`).
     */
    fun formatShowYearSpan(
        rawYearDisplay: String,
        showStatus: String,
        fallbackStartYear: Int? = null
    ): String {
        val years = yearRegex.findAll(rawYearDisplay).map { it.value }.toList()
        val startYear = years.firstOrNull()
            ?: fallbackStartYear?.takeIf { it in 1900..2100 }?.toString()
            ?: return ""
        val isEndedOrCanceled = com.example.data.repository.EpisodeMilestoneTagger
            .resolveShowEndedOrCanceledBadge(showStatus) != null
        return if (isEndedOrCanceled) {
            val endYear = years.getOrNull(1)
            if (!endYear.isNullOrBlank()) "$startYear - $endYear" else "$startYear - $startYear"
        } else {
            "$startYear - ?"
        }
    }

    /**
     * Formats Movie release year strictly as a single 4-digit year (e.g., `"2024"`).
     */
    fun formatMovieYear(
        rawYearDisplay: String,
        fallbackYear: Int? = null
    ): String = yearRegex.find(rawYearDisplay)?.value
        ?: fallbackYear?.takeIf { it in 1900..2100 }?.toString()
        ?: ""
}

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

internal const val CONTINUE_WATCHING_HELPER_TEXT: String =
    "Want to search your saved shows or browse something new? Just pick Watchlist or Discover in the sidebar."

@OptIn(ExperimentalComposeUiApi::class)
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
    onLoadMoreFullCatalogWithCount: ((Int) -> Unit)? = null,
    onSetFullCatalogStreamingNow: (Boolean) -> Unit = {},
    onOpenConfigureHomeWatchlists: () -> Unit = onOpenManageLists,
    onSetPersonalRating: (EmberCard, Int?) -> Unit = { _, _ -> },
    onOpenWatchlistPickerForCard: ((EmberCard) -> Unit)? = null
) {
    val coroutineScope = androidx.compose.runtime.rememberCoroutineScope()
    var isAdvancedFiltersExpanded by remember { mutableStateOf(false) }
    var quickMenuCard by remember { mutableStateOf<EmberCard?>(null) }
    val filterButtonFocusRequester = rememberAttachedFocusRequester()
    var wasFiltersDrawerOpen by remember { mutableStateOf(state.showTraktFiltersDrawer) }
    var recentLongPressGuard by remember { mutableStateOf<Pair<String, Int>?>(null) }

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

    var pinnedKeysAfterLoadMore by remember(activeMediaTypeKey, state.query, homeFilters) {
        mutableStateOf<List<String>>(emptyList())
    }
    val hasUnsortedAppendedItems = pinnedKeysAfterLoadMore.isNotEmpty()

    // Filter Continue Watching items strictly to resumable Movies or Shows with a resumable /
    // next available unwatched episode, scoped to the active [Shows | Movies] toggle.
    val filteredContinueWatching = remember(
        state.continueWatchingItems,
        state.watchedThreshold,
        state.query,
        homeFilters,
        watchlistKeys,
        state.serviceEnrichmentByKey,
        state.episodeAirDatesByShowKey,
        pinnedKeysAfterLoadMore
    ) {
        if (state.continueWatchingItems.isEmpty()) {
            emptyList()
        } else {
            val cwFilters = homeFilters.copy(watchedFilter = com.example.ember.WatchedFilterMode.SHOW_WATCHED)
            val todayIso = com.example.ember.TraktFilterOptions.todayIsoDate()
            val matched = state.continueWatchingItems.filter { item ->
                ContinueWatchingSorter.isEligible(item, state.watchedThreshold) &&
                    EmberCardFilterEngine.matches(
                        card = item.card,
                        query = state.query,
                        filters = cwFilters,
                        watchedKeys = emptySet(),
                        watchlistedKeys = watchlistKeys,
                        todayIso = todayIso,
                        serviceCacheByKey = state.serviceEnrichmentByKey,
                        episodeAirDatesByShowKey = state.episodeAirDatesByShowKey
                    )
            }
            if (pinnedKeysAfterLoadMore.isNotEmpty()) {
                EmberCardFilterEngine.mergeAppendedOrder(
                    pinnedKeys = pinnedKeysAfterLoadMore,
                    filteredUnsorted = matched,
                    keySelector = { it.card.key }
                )
            } else if (cwFilters.activeSortOption != null) {
                val sortedKeys = EmberCardFilterEngine.sortCards(
                    cards = matched.map { it.card },
                    option = cwFilters.activeSortOption,
                    direction = cwFilters.effectiveSortDirection
                ).map { it.key }
                val byKey = matched.associateBy { it.card.key }
                sortedKeys.mapNotNull { byKey[it] }
            } else {
                matched
            }
        }
    }

    // Fast lookup of queued next episode info for any show card
    val continueWatchingByCardKey = remember(state.continueWatchingItems) {
        state.continueWatchingItems.associateBy { it.card.key }
    }

    // Home is dedicated exclusively to Continue Watching ("Currently Watching") for the active
    // [Shows | Movies] toggle, preserving the exact 50/50 split layout.
    val railTabs = remember(filteredContinueWatching) {
        listOf(
            HomeRailTab(
                key = "continue_watching",
                title = "Currently Watching",
                isContinueWatching = true,
                continueWatchingItems = filteredContinueWatching
            )
        )
    }

    val isMoviesMode = activeMediaTypeKey == "movie"
    val activeHomeReturnTarget = remember(pendingReturnTarget) {
        pendingReturnTarget?.takeIf { it.screen == EmberScreen.Home }
    }
    val railTabKeys = remember(railTabs) { railTabs.map { it.key } }
    val railKeySignature = remember(railTabKeys) { railTabKeys.joinToString(",") }
    val cardFocusRequesters = remember { mutableMapOf<String, AttachedFocusRequester>() }

    var selectedRailKey by rememberSaveable { mutableStateOf("continue_watching") }
    var lastOpenedCardIndex by rememberSaveable { mutableIntStateOf(-1) }

    LaunchedEffect(Unit) {
        onAutoRefreshLists()
    }

    val watchlistDropdownFocusRequester = remember { FocusRequester() }

    LaunchedEffect(railKeySignature) {
        if (selectedRailKey != "continue_watching") {
            selectedRailKey = "continue_watching"
        }
    }

    val activeTab = remember(railTabs) {
        railTabs.firstOrNull()
    }

    var visibleItemCap by remember(activeTab?.key, activeMediaTypeKey, state.query, homeFilters) {
        mutableIntStateOf(com.example.data.repository.CatalogPaginationManager.DEFAULT_INITIAL_SIZE)
    }
    var pendingPostLoadFocusIndex by remember(activeTab?.key, activeMediaTypeKey, state.query, homeFilters) {
        mutableStateOf<Int?>(null)
    }

    // Restore focus to FILTER button when exiting the Filters drawer
    LaunchedEffect(state.showTraktFiltersDrawer) {
        if (wasFiltersDrawerOpen && !state.showTraktFiltersDrawer) {
            filterButtonFocusRequester.safeRequestFocusAfterFrame()
        }
        wasFiltersDrawerOpen = state.showTraktFiltersDrawer
    }

    // Restore exact card focus after returning from EmberTitleOverlay or Long-Press OK actions
    LaunchedEffect(activeHomeReturnTarget?.token, activeTab?.key, activeTab?.count, state.isCatalogLoading) {
        val returnTarget = activeHomeReturnTarget ?: return@LaunchedEffect
        val tab = activeTab ?: return@LaunchedEffect
        if (selectedRailKey != "continue_watching") {
            selectedRailKey = "continue_watching"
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
            if (resolvedIdx >= visibleItemCap) {
                val step = com.example.data.repository.CatalogPaginationManager.DEFAULT_CHUNK_SIZE
                visibleItemCap = ((resolvedIdx / step) + 1) * step
                withFrameNanos { }
            }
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
                if (returnTarget.preferNextOnRemoval) {
                    recentLongPressGuard = returnTarget.cardKey to prevIdx
                }
                onConsumeReturnTarget()
            }
        }
    }

    // Async removal guard: if a long-press OK action removes/hides the previously selected card
    // shortly after closing the menu, restore focus cleanly to the next visible poster (or safe fallback if empty).
    val activeTabKeysSnapshot = remember(activeTab) {
        when {
            activeTab == null -> emptyList()
            activeTab.isContinueWatching -> activeTab.continueWatchingItems.map { it.card.key }
            else -> activeTab.cards.map { it.key }
        }
    }
    LaunchedEffect(recentLongPressGuard, activeTabKeysSnapshot) {
        val guard = recentLongPressGuard ?: return@LaunchedEffect
        val tab = activeTab ?: return@LaunchedEffect
        val cardKeys = activeTabKeysSnapshot
        if (guard.first !in cardKeys) {
            recentLongPressGuard = null
            if (cardKeys.isNotEmpty()) {
                val resolvedIdx = com.example.ember.resolveReturnFocusIndex(
                    cardKeys = cardKeys,
                    targetCardKey = guard.first,
                    previousIndex = guard.second,
                    preferNextOnRemoval = true
                )
                if (resolvedIdx >= 0 && resolvedIdx < cardKeys.size) {
                    if (tab.isContinueWatching) {
                        onContinueWatchingFocused(tab.continueWatchingItems[resolvedIdx])
                    } else {
                        onCardFocused(tab.cards[resolvedIdx])
                    }
                    runCatching { gridState.scrollToItem(resolvedIdx) }
                    requestAttachedFocusForKey(
                        key = cardKeys[resolvedIdx],
                        requesters = cardFocusRequesters,
                        maxFrames = 8
                    )
                }
            } else {
                if (filterButtonFocusRequester.isAttached) {
                    filterButtonFocusRequester.safeRequestFocusAfterFrame()
                } else {
                    watchlistDropdownFocusRequester.safeRequestFocusAfterFrame()
                }
            }
        }
    }
    LaunchedEffect(recentLongPressGuard) {
        if (recentLongPressGuard != null) {
            kotlinx.coroutines.delay(2_000L)
            recentLongPressGuard = null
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
        state.movieWatchedMap,
        state.personalRatings,
        watchedKeys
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
                contentRating = card.rated.orEmpty(),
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
                airedSeasonsCount = if (card.isShow) (card.seasons ?: 0) else 0,
                nextEpisodeCode = fallbackNextEp,
                unwatchedAvailableCount = fallbackUnwatched,
                movieStatus = if (!card.isShow) {
                    com.example.data.repository.ShowStatusFormatter.resolveMovieReleaseStatusBadge(
                        movieStatus = null,
                        releaseDateIso = card.year?.let { "$it-01-01" }
                    )
                } else "",
                runtimeMinutes = fallbackRuntimeMin,
                rottenTomatoes = card.rt?.takeIf { it > 0.0 }?.let { "${it.roundToInt()}%" }.orEmpty(),
                metascore = card.mc?.takeIf { it > 0.0 }?.let { it.roundToInt().toString() }.orEmpty(),
                imdbVotes = com.example.ui.theme.formatCompactVoteCount(card.votes),
                isTheatricalRelease = com.example.ui.theme.isTheatricalOnlyMovie(
                    isShow = card.isShow,
                    availableOnVseeBox = card.availableOnVseeBox,
                    catalogStatus = card.catalogStatus
                ),
                personalRating = state.personalRatings[mediaKey] ?: state.personalRatings[card.key],
                isWatched = mediaKey in watchedKeys || card.key in watchedKeys
            )
        }
    }

    val watchlistDropdownOptions = remember(filteredContinueWatching.size) {
        listOf(
            TrakrDropdownOption(
                id = "continue_watching",
                label = "Currently Watching",
                count = filteredContinueWatching.size.takeIf { it > 0 },
                leadingIcon = StyleKitIcons.vectorFor(StyleKitIconToken.CONTINUE_WATCHING)
            )
        )
    }

    val keyEpisodeMilestoneLookup = remember(state.traktCalendar, state.discoverItems) {
        HomeKeyEpisodeBadgeResolver.buildMilestoneLookup(
            calendarEntries = state.traktCalendar,
            discoverItems = state.discoverItems
        )
    }

    val searchBarIdleRequester = rememberAttachedFocusRequester()

    fun resolveRightGridTargetRequester(): FocusRequester? {
        val targetKey = state.focusedHomeHero?.cardKey
            ?: state.focusedHomeCard?.key
            ?: activeTab?.let { tab ->
                if (tab.isContinueWatching) tab.continueWatchingItems.firstOrNull()?.card?.key
                else tab.cards.firstOrNull()?.key
            }
        return targetKey
            ?.let { cardFocusRequesters[it] }
            ?.takeIf { it.isAttached }
            ?.requester
            ?: activeTab?.let { tab ->
                val firstKey = if (tab.isContinueWatching) {
                    tab.continueWatchingItems.firstOrNull()?.card?.key
                } else {
                    tab.cards.firstOrNull()?.key
                }
                firstKey?.let { cardFocusRequesters[it] }?.takeIf { it.isAttached }?.requester
            }
    }

    val fallbackHeroTitle = if (activeMediaTypeKey == "movie") "Movies" else "Shows"

    // Equal 50/50 Split Vertical Home Workspace:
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
            .testTag("ember_home_screen")
    ) {
        SplitFocusedTitleBar(
            title = resolvedHero?.title.orEmpty(),
            fallbackTitle = fallbackHeroTitle
        )

        // Generous vertical separation between the top title/clock bar and the 50/50 split workspace below
        Spacer(modifier = Modifier.height(16.dp))

        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .testTag("home_split_body_row"),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // LEFT COLUMN (50%): Metadata Rows 1 & 2, Watch Progress, Larger Synopsis, 2-Row Controls & Search
            // Bottom padding matches SidebarBottomSettingsTopOffsetDp so the Search bar bottom aligns
            // directly with the top edge of the sidebar's bottom Settings/Profile button.
            Column(
                modifier = Modifier
                    .weight(0.50f)
                    .fillMaxHeight()
                    .padding(bottom = SidebarBottomSettingsTopOffsetDp)
                    .testTag("home_left_column"),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                HomeSplitHeroPanel(
                    hero = resolvedHero,
                    fallbackTitle = fallbackHeroTitle,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )

                if (state.isCatalogLoading) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.5.dp)
                    )
                }

                val activeWatchlistLabel = "Currently Watching"

                HomeSplitControlsPanel(
                    watchlistDropdownOptions = watchlistDropdownOptions,
                    activeWatchlistId = "continue_watching",
                    activeWatchlistLabel = activeWatchlistLabel,
                    activeWatchlistIsContinueWatching = true,
                    onSelectWatchlist = { chosen ->
                        selectedRailKey = chosen.id
                        onSelectHomeRail(chosen.id)
                        filteredContinueWatching.firstOrNull()?.let { onContinueWatchingFocused(it) }
                    },
                    onOpenConfigureHomeWatchlists = onOpenConfigureHomeWatchlists,
                    watchlistDropdownFocusRequester = watchlistDropdownFocusRequester,
                    selectedMediaType = activeMediaTypeKey,
                    onSelectMediaType = { normalized ->
                        onUpdateFilters { it.copy(type = normalized) }
                    },
                    filters = homeFilters,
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
                    isRefreshing = state.isCatalogLoading,
                    hasUnsortedAppendedItems = hasUnsortedAppendedItems,
                    searchQuery = state.query,
                    onSearchQueryChange = onQueryChange,
                    onSubmitSearch = onSubmitSearch,
                    onVoiceMessage = onShowMessage,
                    resolveRightGridFocusRequester = { resolveRightGridTargetRequester() },
                    searchBarIdleRequester = searchBarIdleRequester,
                    suppressEntryFocus = activeHomeReturnTarget != null || pendingPostLoadFocusIndex != null,
                    showManageAction = true,
                    watchlistDialogTitle = "Currently Watching",
                    watchlistHelperText = CONTINUE_WATCHING_HELPER_TEXT,
                    watchlistHelperTextTestTag = "home_continue_watching_helper_text",
                    hideWatchlistOptionChipsInDialog = true,
                    watchlistLeadingIcon = null,
                    searchPlaceholder = "Search Currently Watching",
                    searchVoicePrompt = "Say a title to filter Currently Watching",
                    filterButtonFocusRequester = filterButtonFocusRequester,
                    modifier = Modifier.fillMaxWidth()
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
            }

            // RIGHT COLUMN (50%): Strictly 2-Column Vertical Poster List aligned on the same horizontal
            // top baseline as Left Column's Metadata Row 1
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
                    .testTag("home_right_column")
            ) {
                val currentTab = activeTab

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
                currentTab.isContinueWatching && state.isCatalogLoading && currentTab.continueWatchingItems.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(32.dp))
                            Text(
                                text = "Loading Currently Watching…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                currentTab.isContinueWatching && currentTab.continueWatchingItems.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("home_continue_watching_empty"),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = if (state.query.isNotBlank() || homeFilters.advancedFilterCount > 0) {
                                    "No titles match your current search and filters in Currently Watching."
                                } else {
                                    ContinueWatchingSorter.EMPTY_STATE_MESSAGE
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                            Button(
                                onClick = if (state.query.isNotBlank() || homeFilters.advancedFilterCount > 0) onResetFilters else onRefresh,
                                shape = RoundedCornerShape(22.dp),
                                modifier = Modifier
                                    .heightIn(min = 44.dp)
                                    .tvSelectionOutline(shape = RoundedCornerShape(22.dp), focusScale = 1.0f)
                            ) {
                                Text(
                                    text = if (state.query.isNotBlank() || homeFilters.advancedFilterCount > 0) "Reset Filters" else "Refresh",
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
                !currentTab.isContinueWatching && !state.isCatalogLoading && currentTab.cards.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = when {
                                    state.query.isNotBlank() || state.filters.advancedFilterCount > 0 ->
                                        "No titles matched your search or filters in ${currentTab.title}."
                                    else ->
                                        "No titles currently in ${currentTab.title}."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            if (state.query.isNotBlank() || state.filters.advancedFilterCount > 0) {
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
                        state.showWatchedMap,
                        watchedKeys,
                        watchlistKeys,
                        keyEpisodeMilestoneLookup
                    ) {
                        if (!currentTab.isContinueWatching) emptyList()
                        else currentTab.continueWatchingItems.mapIndexed { idx, item ->
                            val mediaKey = item.card.toProgressMediaKey()
                            val nextEp = HomeEpisodeFormatHelper.resolveNextEpisodeForShowCard(
                                card = item.card,
                                continueWatchingItem = item
                            )
                            val isCardWatched = mediaKey in watchedKeys || item.card.key in watchedKeys
                            val isCaughtUp = HomeEpisodeFormatHelper.resolveShowCaughtUp(
                                card = item.card,
                                nextEpisodeLabel = nextEp,
                                isWatched = isCardWatched,
                                trackedUnwatchedCount = state.unwatchedEpisodeCounts[mediaKey],
                                showWatchedFlag = state.showWatchedMap[mediaKey]
                            )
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
                                isInWatchlist = mediaKey in watchlistKeys || item.card.key in watchlistKeys,
                                nextEpisodeLabel = nextEp,
                                episodeName = HomeEpisodeFormatHelper.resolveEpisodeTitleForShowCard(
                                    card = item.card,
                                    continueWatchingItem = item,
                                    nextEpisodeLabel = nextEp,
                                    calendarEntries = state.traktCalendar,
                                    focusedHero = state.focusedHomeHero
                                ),
                                isCaughtUp = isCaughtUp,
                                keyEpisodeBadge = HomeKeyEpisodeBadgeResolver.resolveForCard(
                                    card = item.card,
                                    continueWatchingItem = item,
                                    milestoneLookup = keyEpisodeMilestoneLookup
                                )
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
                        state.showWatchedMap,
                        state.traktCalendar,
                        state.focusedHomeHero,
                        watchedKeys,
                        watchlistKeys,
                        keyEpisodeMilestoneLookup
                    ) {
                        if (currentTab.isContinueWatching) emptyList()
                        else currentTab.cards.mapIndexed { idx, card ->
                            val mediaKey = card.toProgressMediaKey()
                            val matchedCw = continueWatchingByCardKey[card.key]
                                ?: state.continueWatchingItems.firstOrNull { it.card.toProgressMediaKey() == mediaKey }
                            val isCardWatched = mediaKey in watchedKeys || card.key in watchedKeys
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
                                isWatched = isCardWatched,
                                isInWatchlist = mediaKey in watchlistKeys || card.key in watchlistKeys,
                                nextEpisodeLabel = nextEp,
                                episodeName = HomeEpisodeFormatHelper.resolveEpisodeTitleForShowCard(
                                    card = card,
                                    continueWatchingItem = matchedCw,
                                    nextEpisodeLabel = nextEp,
                                    calendarEntries = state.traktCalendar,
                                    focusedHero = state.focusedHomeHero
                                ),
                                isCaughtUp = isCaughtUp,
                                keyEpisodeBadge = HomeKeyEpisodeBadgeResolver.resolveForCard(
                                    card = card,
                                    continueWatchingItem = matchedCw,
                                    milestoneLookup = keyEpisodeMilestoneLookup
                                )
                            )
                        }
                    }
                    val isFullCatalogTab = currentTab.key == HomeRailConfigItem.BUILTIN_FULL_CATALOG
                    val displayedCwItems = remember(preparedCwItems, visibleItemCap) {
                        if (preparedCwItems.size > visibleItemCap) preparedCwItems.take(visibleItemCap) else preparedCwItems
                    }
                    val displayedTabCards = remember(preparedTabCards, visibleItemCap, isFullCatalogTab, currentTab.isSearchResults) {
                        if (!isFullCatalogTab && !currentTab.isSearchResults && preparedTabCards.size > visibleItemCap) {
                            preparedTabCards.take(visibleItemCap)
                        } else {
                            preparedTabCards
                        }
                    }
                    val displayedItemKeys = remember(currentTab.isContinueWatching, displayedCwItems, displayedTabCards) {
                        if (currentTab.isContinueWatching) {
                            displayedCwItems.map { it.item.card.key }
                        } else {
                            displayedTabCards.map { it.card.key }
                        }
                    }
                    val isLoadingMoreActive = state.isFullCatalogLoadingMore || state.isCatalogLoading
                    var awaitingAsyncLoadStart by remember(currentTab.key, activeMediaTypeKey) {
                        mutableStateOf(false)
                    }
                    LaunchedEffect(isLoadingMoreActive) {
                        if (isLoadingMoreActive) {
                            awaitingAsyncLoadStart = false
                        }
                    }
                    LaunchedEffect(
                        pendingPostLoadFocusIndex,
                        displayedItemKeys.size,
                        isLoadingMoreActive,
                        awaitingAsyncLoadStart
                    ) {
                        val targetIndex = pendingPostLoadFocusIndex ?: return@LaunchedEffect
                        if (targetIndex < 0) {
                            awaitingAsyncLoadStart = false
                            pendingPostLoadFocusIndex = null
                            return@LaunchedEffect
                        }
                        if (targetIndex >= displayedItemKeys.size) {
                            if (isLoadingMoreActive) {
                                return@LaunchedEffect
                            }
                            if (awaitingAsyncLoadStart) {
                                kotlinx.coroutines.delay(350L)
                                awaitingAsyncLoadStart = false
                                return@LaunchedEffect
                            }
                            val fallbackIdx = displayedItemKeys.lastIndex
                            if (fallbackIdx >= 0) {
                                requestAttachedFocusForKey(
                                    key = displayedItemKeys[fallbackIdx],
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
                        if (currentTab.isContinueWatching && targetIndex < displayedCwItems.size) {
                            onContinueWatchingFocused(displayedCwItems[targetIndex].item)
                        } else if (!currentTab.isContinueWatching && targetIndex < displayedTabCards.size) {
                            onCardFocused(displayedTabCards[targetIndex].card)
                        }
                        val targetKey = displayedItemKeys[targetIndex]
                        val focused = requestAttachedFocusForKey(
                            key = targetKey,
                            requesters = cardFocusRequesters,
                            maxFrames = 12
                        )
                        if (!focused) {
                            runCatching { gridState.scrollToItem(targetIndex) }
                            requestAttachedFocusForKey(
                                key = targetKey,
                                requesters = cardFocusRequesters,
                                maxFrames = 10
                            )
                        }
                        pendingPostLoadFocusIndex = null
                    }

                    val leftReturnFromCol0Modifier = Modifier.safeDirectionalFocus(
                        leftTarget = {
                            searchBarIdleRequester.takeIf { it.isAttached }?.requester
                                ?: watchlistDropdownFocusRequester
                        }
                    )

                    val dimWatchedPosters =
                        homeFilters.effectiveWatchedFilter == com.example.ember.WatchedFilterMode.DIM_WATCHED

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
                                    val firstKey = displayedItemKeys.firstOrNull() ?: return@launch
                                    if (currentTab.isContinueWatching) {
                                        displayedCwItems.firstOrNull()?.item?.let(onContinueWatchingFocused)
                                    } else {
                                        displayedTabCards.firstOrNull()?.card?.let(onCardFocused)
                                    }
                                    requestAttachedFocusForKey(
                                        key = firstKey,
                                        requesters = cardFocusRequesters,
                                        maxFrames = 8
                                    )
                                }
                            }
                            .testTag("home_poster_grid")
                    ) {
                        if (currentTab.isContinueWatching) {
                            items(
                                items = displayedCwItems,
                                key = { it.gridKey }
                            ) { prepared ->
                                val item = prepared.item
                                val cardRequester = remember(item.card.key) {
                                    cardFocusRequesters.getOrPut(item.card.key) { AttachedFocusRequester() }
                                }
                                val colLeftMod = if (prepared.index % 2 == 0) leftReturnFromCol0Modifier else Modifier
                                Box(modifier = Modifier.testTag("cw_item_${item.card.key}")) {
                                    HomeSplitPosterListCard(
                                        card = item.card,
                                        modifier = Modifier
                                            .attachSafeFocusRequester(cardRequester)
                                            .then(colLeftMod),
                                        progressFraction = prepared.progressFraction,
                                        isWatched = false,
                                        isInWatchlist = prepared.isInWatchlist,
                                        nextEpisodeLabel = prepared.nextEpisodeLabel,
                                        episodeName = prepared.episodeName,
                                        isCaughtUp = prepared.isCaughtUp,
                                        keyEpisodeBadge = prepared.keyEpisodeBadge,
                                        dimWatched = dimWatchedPosters,
                                        onFocused = {
                                            onContinueWatchingFocused(item)
                                            coroutineScope.launch {
                                                pinFocusedPosterRowIfClipped(gridState, prepared.index)
                                            }
                                        },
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
                                            recentLongPressGuard = item.card.key to prepared.index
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
                            if (preparedCwItems.size > displayedCwItems.size) {
                                item(
                                    key = "home_cw_load_more_footer",
                                    span = { GridItemSpan(maxLineSpan) }
                                ) {
                                    val liveCols = detectLazyGridColumns(gridState, fallbackColumns = 2)
                                    val stepCount = com.example.data.repository.CatalogPaginationManager.computeLoadMoreIncrement(
                                        currentCount = displayedCwItems.size,
                                        columns = liveCols
                                    )
                                    TvLoadMoreChipFooter(
                                        loadedCount = displayedCwItems.size,
                                        totalCount = preparedCwItems.size,
                                        isLoading = false,
                                        incrementCount = stepCount,
                                        onLoadMore = {
                                            val prevCount = displayedCwItems.size
                                            pinnedKeysAfterLoadMore = displayedCwItems.map { it.item.card.key }
                                            pendingPostLoadFocusIndex = prevCount
                                            visibleItemCap = com.example.data.repository.CatalogPaginationManager
                                                .computeNextRowAlignedCount(prevCount, liveCols)
                                        },
                                        testTag = "home_cw_load_more"
                                    )
                                }
                            }
                        } else {
                            items(
                                items = displayedTabCards,
                                key = { it.gridKey }
                            ) { prepared ->
                                val card = prepared.card
                                val cardRequester = remember(card.key) {
                                    cardFocusRequesters.getOrPut(card.key) { AttachedFocusRequester() }
                                }
                                val colLeftMod = if (prepared.index % 2 == 0) leftReturnFromCol0Modifier else Modifier
                                HomeSplitPosterListCard(
                                    card = card,
                                    modifier = Modifier
                                        .attachSafeFocusRequester(cardRequester)
                                        .then(colLeftMod),
                                    progressFraction = prepared.progressFraction,
                                    isWatched = prepared.isWatched,
                                    isInWatchlist = prepared.isInWatchlist,
                                    nextEpisodeLabel = prepared.nextEpisodeLabel,
                                    episodeName = prepared.episodeName,
                                    isCaughtUp = prepared.isCaughtUp,
                                    keyEpisodeBadge = prepared.keyEpisodeBadge,
                                    dimWatched = dimWatchedPosters,
                                    onFocused = {
                                        onCardFocused(card)
                                        coroutineScope.launch {
                                            pinFocusedPosterRowIfClipped(gridState, prepared.index)
                                        }
                                    },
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
                                        recentLongPressGuard = card.key to prepared.index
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
                                    val liveCols = detectLazyGridColumns(gridState, fallbackColumns = 2)
                                    val stepCount = com.example.data.repository.CatalogPaginationManager.computeLoadMoreIncrement(
                                        currentCount = displayedTabCards.size,
                                        columns = liveCols
                                    )
                                    TvLoadMoreChipFooter(
                                        loadedCount = displayedTabCards.size,
                                        isLoading = state.isFullCatalogLoadingMore,
                                        incrementCount = stepCount,
                                        onLoadMore = {
                                            pinnedKeysAfterLoadMore = displayedTabCards.map { it.card.key }
                                            pendingPostLoadFocusIndex = displayedTabCards.size
                                            awaitingAsyncLoadStart = true
                                            if (onLoadMoreFullCatalogWithCount != null) {
                                                onLoadMoreFullCatalogWithCount(stepCount)
                                            } else {
                                                onLoadMoreFullCatalog()
                                            }
                                        },
                                        testTag = "home_full_catalog_load_more"
                                    )
                                }
                            } else if (currentTab.isSearchResults && (state.hasMore || state.isCatalogLoading)) {
                                item(
                                    key = "home_search_load_more_footer",
                                    span = { GridItemSpan(maxLineSpan) }
                                ) {
                                    val liveCols = detectLazyGridColumns(gridState, fallbackColumns = 2)
                                    val stepCount = com.example.data.repository.CatalogPaginationManager.computeLoadMoreIncrement(
                                        currentCount = displayedTabCards.size,
                                        columns = liveCols
                                    )
                                    TvLoadMoreChipFooter(
                                        loadedCount = state.cards.size,
                                        totalCount = state.totalResults.takeIf { it > 0 },
                                        isLoading = state.isCatalogLoading,
                                        incrementCount = stepCount,
                                        onLoadMore = {
                                            pinnedKeysAfterLoadMore = displayedTabCards.map { it.card.key }
                                            pendingPostLoadFocusIndex = displayedTabCards.size
                                            awaitingAsyncLoadStart = true
                                            onLoadMore()
                                        },
                                        testTag = "load_more_button"
                                    )
                                }
                            } else if (!isFullCatalogTab && !currentTab.isSearchResults && preparedTabCards.size > displayedTabCards.size) {
                                item(
                                    key = "home_list_load_more_footer_${currentTab.key}",
                                    span = { GridItemSpan(maxLineSpan) }
                                ) {
                                    val liveCols = detectLazyGridColumns(gridState, fallbackColumns = 2)
                                    val stepCount = com.example.data.repository.CatalogPaginationManager.computeLoadMoreIncrement(
                                        currentCount = displayedTabCards.size,
                                        columns = liveCols
                                    )
                                    TvLoadMoreChipFooter(
                                        loadedCount = displayedTabCards.size,
                                        totalCount = preparedTabCards.size,
                                        isLoading = false,
                                        incrementCount = stepCount,
                                        onLoadMore = {
                                            val prevCount = displayedTabCards.size
                                            pinnedKeysAfterLoadMore = displayedTabCards.map { it.card.key }
                                            pendingPostLoadFocusIndex = prevCount
                                            visibleItemCap = com.example.data.repository.CatalogPaginationManager
                                                .computeNextRowAlignedCount(prevCount, liveCols)
                                        },
                                        testTag = "home_list_load_more"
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
 * - Prefers the queued next episode title when available in Continue Watching.
 * - Falls back to `"Continue Watching"` for Continue Watching items without an episode title.
 * - Otherwise displays the primary genre/category or release year.
 */
internal fun resolvePosterLine2Subtitle(
    card: EmberCard,
    queuedContinueWatching: ContinueWatchingRailItem?,
    fallbackCategory: String
): String {
    val queuedTitle = queuedContinueWatching?.episodeTitle?.trim()
        ?.takeIf {
            it.isNotBlank() &&
                !it.equals("Up Next", ignoreCase = true) &&
                !it.equals("Continue Watching", ignoreCase = true)
        }
        ?: queuedContinueWatching?.subtitle?.trim()
            ?.takeIf {
                it.isNotBlank() &&
                    !it.equals("Up Next", ignoreCase = true) &&
                    !it.equals("Continue Watching", ignoreCase = true)
            }
    if (!queuedTitle.isNullOrBlank()) {
        return queuedTitle
    }
    if (fallbackCategory.equals("Continue Watching", ignoreCase = true) || queuedContinueWatching != null) {
        return "Continue Watching"
    }
    val primaryCategory = card.genres.firstOrNull { it.isNotBlank() }?.trim()
    if (!primaryCategory.isNullOrBlank()) {
        return primaryCategory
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
                VodPlayActionButton(
                    playTarget = quickPlayTarget,
                    height = 48.dp,
                    testTag = "quick_action_play",
                    modifier = Modifier.fillMaxWidth(),
                    onPlay = { target ->
                        when (target) {
                            PlayTarget.HEAT_VOD -> onWatchHeatVod()
                            PlayTarget.VOD_ULTRA -> onWatchVodUltra()
                            PlayTarget.UNAVAILABLE -> Unit
                        }
                    }
                )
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
    height: Dp = 16.dp,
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
                // Row 1: Detail-matched top-line metadata format & order:
                // [Originating Service] | [Year] | [MPAA/Content Rating] | [Runtime / Seasons] | [Status] | [★ Rating]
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
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            var addedMeta = false
                            if (hero.originatingService.isNotBlank()) {
                                TrakrOriginatingServiceBadge(
                                    serviceName = hero.originatingService,
                                    testTag = "hero_originating_service_badge"
                                )
                                addedMeta = true
                            }
                            val movieYear = remember(hero.yearDisplay) {
                                HomeHeroMetadataFormatter.formatMovieYear(hero.yearDisplay)
                            }
                            if (movieYear.isNotBlank()) {
                                if (addedMeta) HeaderPipeDivider()
                                FixedHeroMetaChip(
                                    text = movieYear,
                                    width = 56.dp,
                                    testTag = "hero_meta_year"
                                )
                                addedMeta = true
                            }
                            if (hero.contentRating.isNotBlank()) {
                                if (addedMeta) HeaderPipeDivider()
                                FixedHeroMetaChip(
                                    text = hero.contentRating,
                                    width = 64.dp,
                                    testTag = "hero_content_rating"
                                )
                                addedMeta = true
                            }
                            if (addedMeta) HeaderPipeDivider()
                            FixedHeroMetaChip(
                                text = resolvedMovieRuntime,
                                width = 76.dp,
                                leadingIconToken = StyleKitIconToken.SCHEDULE,
                                testTag = "hero_movie_runtime"
                            )
                            addedMeta = true
                            if (resolvedMovieStatus.isNotBlank()) {
                                HeaderPipeDivider()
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
                            if (hero.imdbRating.isNotBlank()) {
                                HeaderPipeDivider()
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
                                .heightIn(min = 28.dp)
                                .testTag("hero_show_metadata_row"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            var addedMeta = false
                            if (hero.originatingService.isNotBlank()) {
                                TrakrOriginatingServiceBadge(
                                    serviceName = hero.originatingService,
                                    testTag = "hero_originating_service_badge"
                                )
                                addedMeta = true
                            }
                            val showYearSpan = remember(hero.yearDisplay, hero.showStatus) {
                                HomeHeroMetadataFormatter.formatShowYearSpan(
                                    rawYearDisplay = hero.yearDisplay,
                                    showStatus = hero.showStatus
                                )
                            }
                            if (showYearSpan.isNotBlank()) {
                                if (addedMeta) HeaderPipeDivider()
                                FixedHeroMetaChip(
                                    text = showYearSpan,
                                    width = 92.dp,
                                    testTag = "hero_meta_year"
                                )
                                addedMeta = true
                            }
                            if (!airedSeasonsLabel.isNullOrBlank()) {
                                if (addedMeta) HeaderPipeDivider()
                                FixedHeroMetaChip(
                                    text = airedSeasonsLabel,
                                    width = 96.dp,
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                    borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.72f),
                                    fontWeight = FontWeight.ExtraBold,
                                    testTag = "hero_aired_seasons_badge"
                                )
                                addedMeta = true
                            }
                            if (hero.contentRating.isNotBlank()) {
                                if (addedMeta) HeaderPipeDivider()
                                FixedHeroMetaChip(
                                    text = hero.contentRating,
                                    width = 64.dp,
                                    testTag = "hero_content_rating"
                                )
                                addedMeta = true
                            }
                            if (showStatusBadge != null) {
                                if (addedMeta) HeaderPipeDivider()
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
                                addedMeta = true
                            }
                            if (hero.imdbRating.isNotBlank()) {
                                if (addedMeta) HeaderPipeDivider()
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

                // Row 3: Standardized CompactWatchProgressCard (identical size, format & layout to Episode Detail)
                val endBound = remember(isMovieHero, hero.runtimeMinutes, hero.runtimeDisplay) {
                    if (isMovieHero) {
                        MetadataRepository.formatMovieRuntimeStrict(hero.runtimeMinutes, hero.runtimeDisplay)
                    } else {
                        hero.runtimeDisplay.trim().ifBlank { "N/A" }
                    }
                }
                val startBound = remember(hero.runtimeMinutes, hero.progressFraction, endBound) {
                    if (endBound.equals("N/A", ignoreCase = true)) {
                        "N/A"
                    } else if (hero.runtimeMinutes > 0 && hero.progressFraction > 0.01f) {
                        val elapsed = (hero.runtimeMinutes * hero.progressFraction.coerceIn(0f, 1f)).roundToInt()
                        MetadataRepository.formatRuntimeHrMin(elapsed, allowZero = true)
                    } else {
                        "0 hr 00 min"
                    }
                }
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
                val nextEpLabel = remember(hero.nextEpisodeCode, hero.episodeCode) {
                    val code = hero.nextEpisodeCode.trim().ifBlank { hero.episodeCode.trim() }
                    if (code.isNotBlank()) "Next Ep: $code" else null
                }
                CompactWatchProgressCard(
                    progressPercent = hero.progressPercent,
                    progressFraction = hero.progressFraction,
                    elapsedLabel = startBound,
                    totalRuntimeLabel = endBound,
                    originalAirText = hero.originalAirDate.ifBlank { "TBA" },
                    lastWatchedText = hero.lastWatchedDate.ifBlank { "Never" },
                    isShow = !isMovieHero,
                    watchedCount = hero.watchedEpisodes,
                    totalAiredCount = hero.totalAiredEpisodes,
                    unwatchedAiredCount = unwatchedCount,
                    nextEpisodeLabel = if (!isMovieHero) nextEpLabel else null,
                    isCaughtUp = !isMovieHero && hero.totalAiredEpisodes > 0 && hero.watchedEpisodes >= hero.totalAiredEpisodes,
                    progressLabelTestTag = "hero_progress_label",
                    elapsedTestTag = "hero_runtime_bound_start",
                    totalTestTag = "hero_runtime_bound_end",
                    modifier = Modifier.testTag("hero_progress_card")
                )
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
    val isInWatchlist: Boolean,
    val nextEpisodeLabel: String? = null,
    val episodeName: String? = null,
    val isCaughtUp: Boolean = false,
    val keyEpisodeBadge: String? = null
)

private data class PreparedHomePosterItem(
    val index: Int,
    val gridKey: String,
    val card: EmberCard,
    val unwatchedCount: Int,
    val progressFraction: Float,
    val subtitleOverride: String?,
    val isWatched: Boolean,
    val isInWatchlist: Boolean,
    val nextEpisodeLabel: String? = null,
    val episodeName: String? = null,
    val isCaughtUp: Boolean = false,
    val keyEpisodeBadge: String? = null
)
