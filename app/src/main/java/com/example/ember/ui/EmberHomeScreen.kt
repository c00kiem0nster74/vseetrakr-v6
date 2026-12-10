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
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.repository.MetadataRepository
import com.example.data.repository.WatchProgressRepository
import com.example.ember.ContinueWatchingRailItem
import com.example.ember.ContinueWatchingSorter
import com.example.ember.DrillDownReturnTarget
import com.example.ember.EmberCard
import com.example.ember.EmberCardFilterEngine
import com.example.ember.EmberFilters
import com.example.ember.EmberScreen
import com.example.ember.EmberUiState
import com.example.ember.FocusedMediaFocusMode
import com.example.ember.FocusedMediaHeroUiModel
import com.example.ember.HomeRailConfigItem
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
    returnRailKey: String? = null
): String? {
    val cleanReturn = returnRailKey?.trim().orEmpty()
    if (cleanReturn.isNotEmpty() && cleanReturn in railTabKeys) return cleanReturn
    if (isMoviesMode && HomeRailConfigItem.BUILTIN_RECOMMENDED_FOR_YOU in railTabKeys) {
        return HomeRailConfigItem.BUILTIN_RECOMMENDED_FOR_YOU
    }
    val cleanLast = lastViewedRailId.trim()
    if (cleanLast.isNotEmpty() && cleanLast in railTabKeys) return cleanLast
    if (HomeRailConfigItem.BUILTIN_RECOMMENDED_FOR_YOU in railTabKeys) {
        return HomeRailConfigItem.BUILTIN_RECOMMENDED_FOR_YOU
    }
    return railTabKeys.firstOrNull()
}

internal fun orderHomeRailKeysForMediaType(
    railKeys: List<String>,
    mediaType: String?
): List<String> {
    if (mediaType != "movie") return railKeys
    val recKey = HomeRailConfigItem.BUILTIN_RECOMMENDED_FOR_YOU
    if (recKey !in railKeys) return railKeys
    val searchKey = "catalog_search"
    return buildList(railKeys.size) {
        if (searchKey in railKeys) add(searchKey)
        add(recKey)
        railKeys.forEach { key ->
            if (key != searchKey && key != recKey) add(key)
        }
    }
}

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
    onSelectHomeRail: (String) -> Unit = {},
    onOpenTitleFromRail: ((railKey: String, card: EmberCard) -> Unit)? = null,
    pendingReturnTarget: DrillDownReturnTarget? = state.pendingDrillDownReturn,
    onConsumeReturnTarget: () -> Unit = {},
    onAutoRefreshLists: () -> Unit = {}
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    val hostView = LocalView.current
    var isAdvancedFiltersExpanded by remember { mutableStateOf(false) }
    var quickMenuCard by remember { mutableStateOf<EmberCard?>(null) }
    val searchFocusRequester = remember { FocusRequester() }
    val railStripListState = rememberLazyListState()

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
                onShowMessage("Searching \"$spoken\"")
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

    // Filter Continue Watching items according to media type, CAM policy, query, and active filters
    val filteredContinueWatching = remember(
        state.continueWatchingItems,
        state.query,
        state.filters,
        watchlistKeys
    ) {
        val cwFilters = state.filters.copy(watchedFilter = com.example.ember.WatchedFilterMode.SHOW_WATCHED)
        state.continueWatchingItems.filter { item ->
            EmberCardFilterEngine.filterAndSort(
                cards = listOf(item.card),
                query = state.query,
                filters = cwFilters,
                watchedKeys = emptySet(),
                watchlistedKeys = watchlistKeys
            ).isNotEmpty()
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

    val isDefaultBrowseMode = state.query.isBlank() && state.filters.advancedFilterCount == 0
    val visibleCatalogCards = remember(
        state.cards,
        state.filters,
        watchedKeys,
        watchlistKeys,
        isDefaultBrowseMode
    ) {
        if (isDefaultBrowseMode) emptyList()
        else EmberCardFilterEngine.filterAndSort(
            cards = state.cards,
            query = "", // API already filtered catalog cards by state.query
            filters = state.filters,
            watchedKeys = watchedKeys,
            watchlistedKeys = watchlistKeys
        )
    }

    val allSmartListCandidateCards = remember(
        state.cards,
        state.homeWatchlistRails,
        state.discoverItems,
        state.selectedUnifiedWatchlistCards,
        state.selectedSyncedWatchlistCards
    ) {
        state.allKnownCardsForSmartLists()
    }

    // Build ordered horizontal rail selector tabs:
    // Continue Watching -> enabled curated & personal Watchlists -> opt-in pinned Smart Lists (+ Search Results when searching)
    val railTabs = remember(
        filteredContinueWatching,
        resolvedHomeWatchlistRails,
        visibleCatalogCards,
        state.smartLists,
        allSmartListCandidateCards,
        state.query,
        state.filters,
        watchedKeys,
        watchlistKeys,
        state.isCatalogLoading,
        state.catalogError
    ) {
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
            if (state.filters.type != "movie") {
                add(
                    HomeRailTab(
                        key = "continue_watching",
                        title = "Continue Watching",
                        isContinueWatching = true,
                        continueWatchingItems = filteredContinueWatching
                    )
                )
            }
            resolvedHomeWatchlistRails.forEach { rail ->
                val filteredItems = EmberCardFilterEngine.filterAndSort(
                    cards = rail.items,
                    query = state.query,
                    filters = state.filters,
                    watchedKeys = watchedKeys,
                    watchlistedKeys = watchlistKeys
                )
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
            // Opt-in pinned Smart Lists (explicitly toggled "Add to Home Screen" by the user)
            state.smartLists
                .filter { it.showOnHome }
                .forEach { smartList ->
                    val effectiveFilters = if (state.filters.type != null) {
                        smartList.filters.copy(type = state.filters.type)
                    } else {
                        smartList.filters
                    }
                    val matchingSmartCards = EmberCardFilterEngine.filterAndSort(
                        cards = allSmartListCandidateCards,
                        query = state.query,
                        filters = effectiveFilters,
                        watchedKeys = watchedKeys,
                        watchlistedKeys = watchlistKeys
                    )
                    add(
                        HomeRailTab(
                            key = smartList.homeRailId,
                            title = smartList.name,
                            cards = matchingSmartCards
                        )
                    )
                }
        }.let { tabs ->
            // On Home – Movies, always place Recommended first in the rail selection bar
            // (immediately after Search Results when searching, otherwise at index 0).
            if (state.filters.type == "movie") {
                val orderedKeys = orderHomeRailKeysForMediaType(tabs.map { it.key }, state.filters.type)
                val byKey = tabs.associateBy { it.key }
                orderedKeys.mapNotNull { byKey[it] }
            } else {
                tabs
            }
        }
    }

    val isMoviesMode = state.filters.type == "movie"
    val activeHomeReturnTarget = remember(pendingReturnTarget) {
        pendingReturnTarget?.takeIf { it.screen == EmberScreen.Home }
    }
    val railTabKeys = remember(railTabs) { railTabs.map { it.key } }
    val railKeySignature = remember(railTabKeys) { railTabKeys.joinToString(",") }
    val railFocusRequesters = remember { mutableMapOf<String, FocusRequester>() }
    val cardFocusRequesters = remember { mutableMapOf<String, FocusRequester>() }
    val initialRailKey = remember(railTabKeys, state.lastViewedHomeRailId, isMoviesMode, activeHomeReturnTarget?.listKey) {
        resolveInitialHomeRailKey(
            railTabKeys = railTabKeys,
            lastViewedRailId = state.lastViewedHomeRailId,
            isMoviesMode = isMoviesMode,
            returnRailKey = activeHomeReturnTarget?.listKey
        )
    }

    var selectedRailKey by rememberSaveable {
        mutableStateOf(
            initialRailKey ?: HomeRailConfigItem.BUILTIN_RECOMMENDED_FOR_YOU
        )
    }
    var hasManualRailChoiceForType by remember(state.filters.type) {
        mutableStateOf(activeHomeReturnTarget != null)
    }
    var programmaticTargetKey by remember { mutableStateOf<String?>(null) }
    var previousQueryBlank by remember { mutableStateOf(state.query.isBlank()) }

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
                isMoviesMode = isMoviesMode
            ) ?: railTabKeys.firstOrNull().orEmpty()
        }
        previousQueryBlank = nowBlank
    }

    LaunchedEffect(
        state.filters.type,
        state.lastViewedHomeRailId,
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
                    isMoviesMode = isMoviesMode
                )
            if (restoredRail != null) {
                hasManualRailChoiceForType = true
                programmaticTargetKey = restoredRail
                selectedRailKey = restoredRail
                val targetIdx = railTabs.indexOfFirst { it.key == restoredRail }
                if (targetIdx >= 0) {
                    runCatching { railStripListState.scrollToItem(targetIdx) }
                }
            }
            return@LaunchedEffect
        }
        val currentValid = selectedRailKey in railTabKeys
        val desired = if (!hasManualRailChoiceForType || !currentValid) {
            resolveInitialHomeRailKey(
                railTabKeys = railTabKeys,
                lastViewedRailId = state.lastViewedHomeRailId,
                isMoviesMode = isMoviesMode
            )
        } else {
            selectedRailKey
        }
        if (desired != null) {
            programmaticTargetKey = desired
            selectedRailKey = desired
            val targetIdx = railTabs.indexOfFirst { it.key == desired }
            if (targetIdx >= 0) {
                runCatching { railStripListState.scrollToItem(targetIdx) }
            }
            if (!hasManualRailChoiceForType) {
                yield()
                runCatching { railFocusRequesters[desired]?.requestFocus() }
            }
        }
    }

    val activeTab = remember(railTabs, selectedRailKey) {
        railTabs.firstOrNull { it.key == selectedRailKey }
            ?: railTabs.firstOrNull { it.count > 0 }
            ?: railTabs.firstOrNull()
    }

    // Restore both the previously selected list/rail and exact card focus after returning from EmberTitleOverlay
    LaunchedEffect(activeHomeReturnTarget?.token, activeTab?.key, activeTab?.count) {
        val returnTarget = activeHomeReturnTarget ?: return@LaunchedEffect
        val tab = activeTab ?: return@LaunchedEffect
        val desiredRail = returnTarget.listKey?.takeIf { it in railTabKeys }
        if (desiredRail != null && tab.key != desiredRail) {
            hasManualRailChoiceForType = true
            selectedRailKey = desiredRail
            return@LaunchedEffect
        }
        val railIdx = railTabs.indexOfFirst { it.key == tab.key }
        if (railIdx >= 0) {
            runCatching { railStripListState.scrollToItem(railIdx) }
        }
        val cardIdx = if (tab.isContinueWatching) {
            tab.continueWatchingItems.indexOfFirst { it.card.key == returnTarget.cardKey }
        } else {
            tab.cards.indexOfFirst { it.key == returnTarget.cardKey }
        }
        if (cardIdx >= 0) {
            if (tab.isContinueWatching) {
                onContinueWatchingFocused(tab.continueWatchingItems[cardIdx])
            } else {
                onCardFocused(tab.cards[cardIdx])
            }
            runCatching { gridState.scrollToItem(cardIdx) }
            yield()
            withFrameNanos { }
            val focused = runCatching {
                cardFocusRequesters[returnTarget.cardKey]?.requestFocus()
                true
            }.getOrDefault(false)
            if (!focused) {
                yield()
                runCatching { cardFocusRequesters[returnTarget.cardKey]?.requestFocus() }
            }
        } else {
            yield()
            runCatching { railFocusRequesters[tab.key]?.requestFocus() }
        }
        onConsumeReturnTarget()
    }

    // Reset grid scroll & preview first item in hero whenever the selected rail, filters, or search query change
    LaunchedEffect(activeTab?.key, state.filters, state.query) {
        val tab = activeTab ?: return@LaunchedEffect
        if (activeHomeReturnTarget != null) return@LaunchedEffect
        runCatching { gridState.scrollToItem(0) }
        val focusedKey = state.focusedHomeHero?.cardKey ?: state.focusedHomeCard?.key
        if (tab.isContinueWatching) {
            val stillPresent = focusedKey != null && tab.continueWatchingItems.any { it.card.key == focusedKey }
            if (!stillPresent) {
                tab.continueWatchingItems.firstOrNull()?.let { onContinueWatchingFocused(it) }
            }
        } else {
            val stillPresent = focusedKey != null && tab.cards.any { it.key == focusedKey }
            if (!stillPresent) {
                tab.cards.firstOrNull()?.let { onCardFocused(it) }
            }
        }
    }

    // Auto-trigger TMDB overview fetch on initial Home launch before any card has received D-pad focus
    val initialAutoFocusKey = remember(
        state.focusedHomeHero?.focusKey,
        activeTab?.key,
        activeTab?.continueWatchingItems?.firstOrNull()?.card?.key,
        activeTab?.cards?.firstOrNull()?.key
    ) {
        if (state.focusedHomeHero != null) null
        else activeTab?.continueWatchingItems?.firstOrNull()?.let { "cw:${it.card.key}" }
            ?: activeTab?.cards?.firstOrNull()?.let { "card:${it.key}" }
    }
    LaunchedEffect(initialAutoFocusKey) {
        if (initialAutoFocusKey != null) {
            val firstCw = activeTab?.continueWatchingItems?.firstOrNull()
            if (firstCw != null) {
                onContinueWatchingFocused(firstCw)
            } else {
                activeTab?.cards?.firstOrNull()?.let { onCardFocused(it) }
            }
        }
    }

    // Resolve clickable hero card corresponding to the current hero banner
    val resolvedHeroCard: EmberCard? = remember(
        state.focusedHomeHero?.cardKey,
        state.focusedHomeCard,
        activeTab,
        filteredContinueWatching,
        state.cards
    ) {
        val heroKey = state.focusedHomeHero?.cardKey
        when {
            state.focusedHomeCard != null && (heroKey == null || state.focusedHomeCard.key == heroKey) ->
                state.focusedHomeCard
            heroKey != null -> {
                activeTab?.continueWatchingItems?.firstOrNull { it.card.key == heroKey }?.card
                    ?: activeTab?.cards?.firstOrNull { it.key == heroKey }
                    ?: filteredContinueWatching.firstOrNull { it.card.key == heroKey }?.card
                    ?: resolvedHomeWatchlistRails.firstNotNullOfOrNull { r -> r.items.firstOrNull { it.key == heroKey } }
                    ?: state.cards.firstOrNull { it.key == heroKey }
            }
            else -> null
        } ?: activeTab?.continueWatchingItems?.firstOrNull()?.card
            ?: activeTab?.cards?.firstOrNull()
            ?: filteredContinueWatching.firstOrNull()?.card
            ?: state.cards.firstOrNull()
    }

    // Resolve the fixed Ambient Hero Info model (falling back cleanly to the first item of the active rail)
    val resolvedHero: FocusedMediaHeroUiModel? = remember(
        state.focusedHomeHero,
        state.focusedHomeCard,
        state.focusedHomeWatchSummary,
        resolvedHeroCard,
        activeTab,
        state.movieProgressMap,
        state.movieWatchedMap
    ) {
        state.focusedHomeHero ?: resolvedHeroCard?.let { card ->
            val firstCw = activeTab?.continueWatchingItems?.firstOrNull { it.card.key == card.key }
            val isCwEpisodeFallback = state.focusedHomeCard == null &&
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
                runtimeDisplay = MetadataRepository.formatRuntimeCompact(
                    if (isCwEpisodeFallback && firstCw != null && firstCw.episodeRuntimeMinutes > 0) firstCw.episodeRuntimeMinutes
                    else (card.runtime ?: 0)
                ),
                originalAirDate = if (isCwEpisodeFallback && firstCw != null && firstCw.episodeAirDate.isNotBlank()) {
                    WatchProgressRepository.formatIsoAirDate(firstCw.episodeAirDate)
                } else {
                    summary?.originalAirDate.orEmpty()
                },
                lastWatchedDate = summary?.lastWatchedDate.orEmpty(),
                watchedEpisodes = summary?.watchedCount ?: 0,
                totalAiredEpisodes = summary?.totalAiredCount ?: 0,
                progressPercent = pct,
                progressFraction = fraction,
                posterUrl = card.posterAt(342),
                focusMode = focusMode
            )
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 6.dp)
            .testTag("ember_home_screen"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 1. Single-Row Top Action & Search Bar:
        // [All | Shows | Movies]  [Manage Lists]  [Sync]  [Filters (N)]  [Sort]  [Search_____]  (X) (Mic) (Refresh)
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp)
                .padding(end = GlobalClockHeaderClearanceEnd)
                .focusGroup()
                .testTag("ember_home_top_bar"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MediaTypeSegmentedPills(
                selectedType = state.filters.type,
                onSelectType = { chosen -> onUpdateFilters { it.copy(type = chosen) } }
            )

            // Manage Lists primary pill button
            val manageInteraction = remember { MutableInteractionSource() }
            val manageFocused by manageInteraction.collectIsFocusedAsState()
            val pillShape = RoundedCornerShape(50)
            Surface(
                onClick = onOpenManageLists,
                interactionSource = manageInteraction,
                shape = pillShape,
                color = MaterialTheme.colorScheme.primary,
                border = BorderStroke(1.dp, if (manageFocused) Color.Transparent else MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .height(34.dp)
                    .tvFocusBorderOverlay(focused = manageFocused, shape = pillShape, focusScale = 1.0f)
                    .testTag("home_manage_lists_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.DashboardCustomize,
                        contentDescription = "Manage Lists",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "Manage Lists",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimary,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            // Sync compact pill button (triggers full Trakt + Firestore + catalog refresh)
            val syncInteraction = remember { MutableInteractionSource() }
            val syncFocused by syncInteraction.collectIsFocusedAsState()
            Surface(
                onClick = onSyncNow,
                interactionSource = syncInteraction,
                shape = pillShape,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .height(34.dp)
                    .tvFocusBorderOverlay(focused = syncFocused, shape = pillShape, focusScale = 1.0f)
                    .testTag("home_sync_now_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (state.isCloudSyncing) {
                        CircularProgressIndicator(
                            strokeWidth = 1.8.dp,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(13.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Sync,
                            contentDescription = "Sync",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    Text(
                        text = "Sync",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            // Filters button with active count badge
            if (onOpenTraktFilters != null) {
                val filterInteraction = remember { MutableInteractionSource() }
                val filterFocused by filterInteraction.collectIsFocusedAsState()
                val activeCount = state.filters.activeFilterCount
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
                val activeCount = state.filters.activeFilterCount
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

            // Sort picker pill button with ASC/DESC arrow indicator
            EmberSortPickerButton(
                filters = state.filters,
                onToggleSort = { option -> onUpdateFilters { it.toggleSort(option) } },
                onClearSort = { onUpdateFilters { it.clearSort() } },
                testTag = "home_sort_picker_button"
            )

            // Always-visible sleek Search Input Field filling remaining bar width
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
                        contentDescription = "Search",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp)
                    )
                    BasicTextField(
                        value = state.query,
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
                                if (state.query.isEmpty()) {
                                    Text(
                                        text = "Search",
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
                            .testTag("ember_search_input")
                    )
                }
            }

            // Clear (X) circular icon button
            val clearInteraction = remember { MutableInteractionSource() }
            val clearFocused by clearInteraction.collectIsFocusedAsState()
            Surface(
                onClick = {
                    if (state.query.isNotEmpty()) {
                        onQueryChange("")
                    } else if (state.filters.advancedFilterCount > 0) {
                        onResetFilters()
                    }
                    keyboardController?.hide()
                },
                interactionSource = clearInteraction,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, if (clearFocused) Color.Transparent else MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .size(34.dp)
                    .tvFocusBorderOverlay(focused = clearFocused, shape = CircleShape, focusScale = 1.0f)
                    .testTag("ember_search_clear_button")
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
                        putExtra(RecognizerIntent.EXTRA_PROMPT, "Say a movie or TV show title")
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
                border = BorderStroke(1.dp, if (voiceFocused) Color.Transparent else MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .size(34.dp)
                    .tvFocusBorderOverlay(focused = voiceFocused, shape = CircleShape, focusScale = 1.0f)
                    .testTag("ember_voice_search_button")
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
                border = BorderStroke(1.dp, if (refreshFocused) Color.Transparent else MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .size(34.dp)
                    .tvFocusBorderOverlay(focused = refreshFocused, shape = CircleShape, focusScale = 1.0f)
                    .testTag("ember_refresh_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Refresh catalog",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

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

        // 2. Horizontal Rail Selector Strip (directly below top bar):
        // Focusing or clicking a rail pill switches the multi-row 2:3 poster grid below.
        LazyRow(
            state = railStripListState,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp)
                .focusGroup()
                .testTag("home_rail_selector_strip")
        ) {
            items(railTabs, key = { it.key }) { tab ->
                val isSelected = activeTab?.key == tab.key
                val pillInteraction = remember { MutableInteractionSource() }
                val pillFocused by pillInteraction.collectIsFocusedAsState()
                val pillShape = RoundedCornerShape(10.dp)
                val railRequester = remember(tab.key) {
                    railFocusRequesters.getOrPut(tab.key) { FocusRequester() }
                }
                val labelText = if (tab.count > 0) "${tab.title} (${tab.count})" else tab.title

                Surface(
                    onClick = {
                        hasManualRailChoiceForType = true
                        selectedRailKey = tab.key
                        if (!tab.isSearchResults) onSelectHomeRail(tab.key)
                    },
                    interactionSource = pillInteraction,
                    shape = pillShape,
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.surfaceVariant
                    } else {
                        MaterialTheme.colorScheme.surface
                    },
                    border = BorderStroke(
                        width = 1.dp,
                        color = when {
                            pillFocused -> Color.Transparent
                            isSelected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
                            else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)
                        }
                    ),
                    modifier = Modifier
                        .height(34.dp)
                        .focusRequester(railRequester)
                        .onFocusChanged { focusState ->
                            if (focusState.isFocused || focusState.hasFocus) {
                                if (selectedRailKey != tab.key) {
                                    hasManualRailChoiceForType = true
                                    selectedRailKey = tab.key
                                    if (!tab.isSearchResults) onSelectHomeRail(tab.key)
                                } else if (programmaticTargetKey == tab.key) {
                                    programmaticTargetKey = null
                                }
                            }
                        }
                        .tvFocusBorderOverlay(focused = pillFocused, shape = pillShape, focusScale = 1.0f)
                        .testTag("home_rail_pill_${tab.key}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (tab.isContinueWatching) {
                            Icon(
                                imageVector = Icons.Default.PlayCircle,
                                contentDescription = null,
                                tint = if (isSelected || pillFocused) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                        Text(
                            text = labelText,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected || pillFocused) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
        } // end LocalMinimumInteractiveComponentSize for top bar + rail selector strip

        // 3. Fixed Ambient Hero Info Zone (non-selectable display banner so D-pad glides cleanly
        // between the rail strip and poster grid below).
        NaboFocusedHeroBanner(
            hero = resolvedHero,
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.28f)
                .heightIn(min = 144.dp, max = 180.dp)
        )

        if (state.isCatalogLoading) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
            )
        }

        // 4. Filtered Multi-Row Wrapped 2:3 Poster Grid (strictly capped at max 10 columns across)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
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
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = if (state.query.isNotBlank() || state.filters.advancedFilterCount > 0) {
                                    "No titles matched your search or filters in ${currentTab.title}."
                                } else {
                                    "No titles currently in ${currentTab.title}."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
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
                                items = currentTab.continueWatchingItems,
                                key = { "cw_${it.card.key}" }
                            ) { item ->
                                val mediaKey = item.card.toProgressMediaKey()
                                val cardRequester = remember(item.card.key) {
                                    cardFocusRequesters.getOrPut(item.card.key) { FocusRequester() }
                                }
                                val unwatched = if (item.card.isShow) {
                                    state.unwatchedEpisodeCounts[mediaKey] ?: item.unwatchedCount
                                } else 0
                                val progress = if (!item.card.isShow) {
                                    maxOf(
                                        item.progressFraction,
                                        state.movieProgressMap[mediaKey] ?: 0f
                                    )
                                } else item.progressFraction
                                val line2 = resolvePosterLine2Subtitle(
                                    card = item.card,
                                    queuedContinueWatching = item,
                                    fallbackCategory = "Continue Watching"
                                )
                                Box(modifier = Modifier.testTag("cw_item_${item.card.key}")) {
                                    EmberPosterCard(
                                        card = item.card,
                                        modifier = Modifier.focusRequester(cardRequester),
                                        subtitleOverride = line2,
                                        unwatchedCount = unwatched,
                                        progressFraction = progress,
                                        isWatched = false,
                                        isInWatchlist = mediaKey in watchlistKeys || item.card.key in watchlistKeys,
                                        compact = true,
                                        landscapeMode = false,
                                        onFocused = { onContinueWatchingFocused(item) },
                                        onClick = {
                                            if (onOpenTitleFromRail != null) onOpenTitleFromRail(currentTab.key, item.card)
                                            else onOpenTitle(item.card)
                                        },
                                        onLongPress = {
                                            if (onLongPressCard != null) onLongPressCard(item.card)
                                            else quickMenuCard = item.card
                                        }
                                    )
                                }
                            }
                        } else {
                            items(
                                items = currentTab.cards,
                                key = { "${currentTab.key}_${it.key}" }
                            ) { card ->
                                val mediaKey = card.toProgressMediaKey()
                                val cardRequester = remember(card.key) {
                                    cardFocusRequesters.getOrPut(card.key) { FocusRequester() }
                                }
                                val matchedCw = continueWatchingByCardKey[card.key]
                                val unwatched = if (card.isShow) {
                                    state.unwatchedEpisodeCounts[mediaKey] ?: matchedCw?.unwatchedCount ?: 0
                                } else 0
                                val line2 = resolvePosterLine2Subtitle(
                                    card = card,
                                    queuedContinueWatching = matchedCw,
                                    fallbackCategory = currentTab.title
                                )
                                EmberPosterCard(
                                    card = card,
                                    modifier = Modifier.focusRequester(cardRequester),
                                    subtitleOverride = line2,
                                    unwatchedCount = unwatched,
                                    progressFraction = state.movieProgressMap[mediaKey] ?: 0f,
                                    isWatched = mediaKey in watchedKeys || card.key in watchedKeys,
                                    isInWatchlist = mediaKey in watchlistKeys || card.key in watchlistKeys,
                                    compact = true,
                                    landscapeMode = false,
                                    onFocused = { onCardFocused(card) },
                                    onClick = {
                                        if (onOpenTitleFromRail != null) onOpenTitleFromRail(currentTab.key, card)
                                        else onOpenTitle(card)
                                    },
                                    onLongPress = {
                                        if (onLongPressCard != null) onLongPressCard(card)
                                        else quickMenuCard = card
                                    }
                                )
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
            onDismiss = { quickMenuCard = null }
        )
    }
}

/**
 * Resolves Line 2 under each 2:3 Home poster card:
 * - Dynamically displays the queued next episode title when an episode is queued.
 * - Falls back to the category or release year for movies and unstarted shows.
 */
internal fun resolvePosterLine2Subtitle(
    card: EmberCard,
    queuedContinueWatching: ContinueWatchingRailItem?,
    fallbackCategory: String
): String {
    if (card.isShow && queuedContinueWatching != null) {
        val rawEpisodeTitle = queuedContinueWatching.episodeTitle.trim()
        if (rawEpisodeTitle.isNotEmpty()) return rawEpisodeTitle

        val rawSub = queuedContinueWatching.subtitle?.trim().orEmpty()
        if (rawSub.isNotEmpty()) {
            // Strip any leading episode code prefix like "S1E2 • " or "S01E02 - " when present
            val cleaned = rawSub.replace(Regex("^S\\d+\\s*E\\d+\\s*[•\\-:]\\s*", RegexOption.IGNORE_CASE), "").trim()
            if (cleaned.isNotEmpty() && !cleaned.matches(Regex("^S\\d+\\s*E\\d+$", RegexOption.IGNORE_CASE))) {
                return cleaned
            }
            return rawSub
        }
        return fallbackCategory.ifBlank { "Continue Watching" }
    }
    return card.genres.firstOrNull()?.takeIf { it.isNotBlank() }
        ?: card.year?.toString()?.takeIf { it.isNotBlank() }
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
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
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
                    .focusGroup(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QuickActionMenuRow(
                    label = if (isWatched) "Watched" else "Mark Watched",
                    icon = Icons.Default.CheckCircle,
                    testTag = "quick_action_mark_watched",
                    onClick = onMarkWatched
                )
                QuickActionMenuRow(
                    label = if (isInWatchlist) "Remove from Watchlist" else "+ Watchlist",
                    icon = if (isInWatchlist) Icons.Default.BookmarkRemove else Icons.Default.BookmarkAdd,
                    testTag = "quick_action_toggle_watchlist",
                    onClick = onToggleWatchlist
                )
                QuickActionMenuRow(
                    label = "Watch on Heat",
                    icon = Icons.Default.PlayArrow,
                    accent = true,
                    testTag = "quick_action_watch_heat_vod",
                    onClick = onWatchHeatVod
                )
                QuickActionMenuRow(
                    label = "Watch on Ultra",
                    icon = Icons.Default.LiveTv,
                    accent = true,
                    testTag = "quick_action_watch_vod_ultra",
                    onClick = onWatchVodUltra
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
    accent: Boolean = false
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(12.dp)
    Surface(
        onClick = onClick,
        interactionSource = interaction,
        shape = shape,
        color = if (accent) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(
            width = 1.dp,
            color = if (accent) MaterialTheme.colorScheme.primary.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outline
        ),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .tvFocusBorderOverlay(focused = focused, shape = shape, focusScale = 1.0f)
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
                tint = if (accent) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                color = if (accent) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Fixed Ambient Hero Info Zone:
 * Displays the focused/featured item's 2:3 poster thumbnail on the left alongside its Title,
 * Year span, maturity rating badge, star rating, multi-line synopsis, and right-aligned
 * air date / last watched / episode progress summary over a darkened backdrop scrim.
 * Pressing OK when [onClick] is provided opens EmberTitleOverlay for that title.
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
    // flows smoothly between controls/rail pills and poster grids without trapping focus here.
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
                        text = "Ratings, episode info, air dates, runtime, and watch progress appear here as you browse.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            return
        }

        // Seamless ambient backdrop fading directly into #0E1014 canvas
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
        // Horizontal scrim from solid #0E1014 on left for crisp text contrast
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
        // Bottom vertical scrim seamlessly melting hero into the poster grid below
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

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left: Crisp 2:3 poster thumbnail
            val posterUrl = remember(hero.posterUrl) {
                EmberCard.resolvePosterUrl(hero.posterUrl, width = 342)
            }
            var posterError by remember(posterUrl) { mutableStateOf(false) }
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surface),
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
                    Icon(
                        imageVector = if (hero.isShow) Icons.Default.Tv else Icons.Default.Movie,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }

            // Center: Title, Year span, maturity rating badge, star rating, episode header, and multi-line synopsis
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = hero.title,
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .testTag("hero_title")
                    )
                    if (hero.yearDisplay.isNotBlank()) {
                        Text(
                            text = hero.yearDisplay,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            modifier = Modifier.testTag("hero_year")
                        )
                    }
                    if (hero.contentRating.isNotBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                            modifier = Modifier.testTag("hero_content_rating")
                        ) {
                            Text(
                                text = hero.contentRating,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    if (hero.imdbRating.isNotBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier.testTag("hero_imdb_rating")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Star,
                                contentDescription = "IMDb rating",
                                tint = HeroImdbGold,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = hero.imdbRating,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                // Specific TV Episode ONLY (e.g., Continue Watching / Up Next): Episode badge ("S04 : E08") + Episode Name
                val showEpisodeHeader = hero.focusMode == FocusedMediaFocusMode.SPECIFIC_EPISODE &&
                    (hero.episodeCode.isNotBlank() || hero.episodeName.isNotBlank())
                if (showEpisodeHeader) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("hero_episode_header")
                    ) {
                        if (hero.episodeCode.isNotBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(5.dp)
                            ) {
                                Text(
                                    text = hero.episodeCode,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                        if (hero.episodeName.isNotBlank()) {
                            Text(
                                text = hero.episodeName,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                val descText = hero.description.ifBlank {
                    if (hero.isLoadingDetails) "Loading description…" else "Select to view full details, cast, and streaming options."
                }
                Text(
                    text = descText,
                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 19.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (showEpisodeHeader) 3 else 4,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("hero_description")
                )
            }

            // Right: Runtime, Air/Release Date, Last Watched, and Episode Progress summary + bar
            Column(
                modifier = Modifier
                    .width(236.dp)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (hero.runtimeDisplay.isNotBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.testTag("hero_runtime")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Schedule,
                                contentDescription = "Runtime",
                                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = hero.runtimeDisplay,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                    if (hero.originalAirDate.isNotBlank()) {
                        val datePrefix = if (hero.isShow) "Aired:" else "Released:"
                        Text(
                            text = "$datePrefix ${hero.originalAirDate}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("hero_original_date")
                        )
                    }
                }

                Text(
                    text = if (hero.lastWatchedDate.isNotBlank()) {
                        "Last Watched: ${hero.lastWatchedDate}"
                    } else {
                        "Last Watched: Not yet"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("hero_last_watched_date")
                )

                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val progressLabel = if (hero.isShow) {
                        if (hero.totalAiredEpisodes > 0) {
                            "${hero.watchedEpisodes} / ${hero.totalAiredEpisodes} episodes • ${hero.progressPercent}%"
                        } else {
                            "${hero.progressPercent}% watched"
                        }
                    } else {
                        if (hero.progressPercent >= 100) {
                            "Watched • 100%"
                        } else {
                            "${hero.progressPercent}% watched"
                        }
                    }
                    Text(
                        text = progressLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("hero_progress_label")
                    )
                    LinearProgressIndicator(
                        progress = { hero.progressFraction.coerceIn(0f, 1f) },
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .testTag("hero_progress_bar")
                    )
                }
            }
        }
    }
}
