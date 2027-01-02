package com.example.ember.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.focusGroup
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.repository.MetadataRepository
import com.example.data.repository.WatchProgressRepository
import com.example.data.repository.WatchlistNameSanitizer
import com.example.ember.DrillDownReturnTarget
import com.example.ember.EmberCard
import com.example.ember.EmberCardFilterEngine
import com.example.ember.EmberFilters
import com.example.ember.EmberScreen
import com.example.ember.EmberUiState
import com.example.ember.FocusedMediaFocusMode
import com.example.ember.FocusedMediaHeroUiModel
import com.example.ember.HomeRailConfigItem
import com.example.ember.SmartFilterList
import com.example.ui.components.AttachedFocusRequester
import com.example.ui.components.TvLoadMoreChipFooter
import com.example.ui.components.attachSafeFocusRequester
import com.example.ui.components.computeRowStartIndexForPinning
import com.example.ui.components.detectLazyGridColumns
import com.example.ui.components.pinFocusedPosterRowIfClipped
import com.example.ui.components.rememberAttachedFocusRequester
import com.example.ui.components.requestAttachedFocusForKey
import com.example.ui.components.safeDirectionalFocus
import com.example.ui.components.safeRequestFocusAfterFrame
import com.example.ui.components.tvLongPressUpToMenu
import com.example.ui.components.tvSelectionOutline
import com.example.ui.theme.TrakrDropdownOption
import com.example.ui.theme.TrakrStyle
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Resolved user-authored Watchlist entry displayed on the top-level **Lists** screen.
 * Curated lists and Continue Watching are strictly excluded.
 */
internal data class UserWatchlistSplitFeed(
    val id: String,
    val label: String,
    val source: String,
    val cards: List<EmberCard>
)

/**
 * Resolves ONLY user watchlists (local, linked, combined, vSeeBox, or Trakt personal watchlists)
 * that are currently enabled in Manage Lists. Explicitly excludes ALL built-in Curated Lists,
 * Continue Watching, and Smart Lists (while leaving a clean seam for Smart Lists to fold in later).
 */
internal fun resolveEnabledUserWatchlists(state: EmberUiState): List<UserWatchlistSplitFeed> {
    fun isUserListId(id: String, source: String = "", isBuiltinCurated: Boolean = false): Boolean {
        val normId = id.trim()
        if (normId.isBlank()) return false
        if (isBuiltinCurated) return false
        if (normId.equals("continue_watching", ignoreCase = true)) return false
        if (normId.startsWith("smart_", ignoreCase = true)) return false
        if (HomeRailConfigItem.isBuiltinRailId(normId)) return false
        val normSource = source.trim().lowercase(Locale.US)
        if (normSource == "curated" || normSource == "seasonal") return false
        return true
    }

    val cardsByRailId = LinkedHashMap<String, List<EmberCard>>()
    val metaByRailId = LinkedHashMap<String, Pair<String, String>>() // id -> (cleanName, source)

    state.homeWatchlistRails.forEach { rail ->
        if (isUserListId(rail.watchlistId, rail.source, rail.isBuiltinCurated)) {
            cardsByRailId[rail.watchlistId] = rail.items
            metaByRailId[rail.watchlistId] = WatchlistNameSanitizer.clean(rail.name, fallback = "Watchlist") to rail.source
        }
    }

    state.unifiedWatchlists.forEach { wl ->
        if (isUserListId(wl.id, wl.source, isBuiltinCurated = false)) {
            metaByRailId.putIfAbsent(
                wl.id,
                WatchlistNameSanitizer.clean(wl.cleanName.ifBlank { wl.rawName }, fallback = "Watchlist") to wl.source
            )
            if (wl.id == state.selectedUnifiedWatchlistId && state.selectedUnifiedWatchlistCards.isNotEmpty()) {
                cardsByRailId.putIfAbsent(wl.id, state.selectedUnifiedWatchlistCards)
            }
        }
    }

    val configuredUserConfigs = state.homeRailConfigs.filter { cfg ->
        isUserListId(cfg.railId, cfg.source, cfg.isBuiltinCurated)
    }

    val feeds = mutableListOf<UserWatchlistSplitFeed>()
    val seenIds = LinkedHashSet<String>()

    if (configuredUserConfigs.isNotEmpty()) {
        configuredUserConfigs
            .filter { it.isEnabled }
            .sortedBy { it.sortOrder }
            .forEach { cfg ->
                val id = cfg.railId.trim()
                if (seenIds.add(id)) {
                    val fallbackMeta = metaByRailId[id]
                    val label = WatchlistNameSanitizer.clean(
                        rawName = cfg.name.ifBlank { fallbackMeta?.first.orEmpty() },
                        fallback = "Watchlist"
                    )
                    val cards = cardsByRailId[id]
                        ?: if (id == state.selectedUnifiedWatchlistId) state.selectedUnifiedWatchlistCards else emptyList()
                    feeds.add(
                        UserWatchlistSplitFeed(
                            id = id,
                            label = label,
                            source = cfg.source.ifBlank { fallbackMeta?.second ?: "local" },
                            cards = cards
                        )
                    )
                }
            }
    } else {
        // Fallback when no explicit Manage Lists user rail config exists yet:
        // include user-authored rails or personal unified watchlists.
        val homeUserRails = state.homeWatchlistRails.filter {
            it.showOnHome && isUserListId(it.watchlistId, it.source, it.isBuiltinCurated)
        }
        homeUserRails.forEach { rail ->
            if (seenIds.add(rail.watchlistId)) {
                feeds.add(
                    UserWatchlistSplitFeed(
                        id = rail.watchlistId,
                        label = WatchlistNameSanitizer.clean(rail.name, fallback = "Watchlist"),
                        source = rail.source,
                        cards = rail.items
                    )
                )
            }
        }
        val unifiedPersonal = state.unifiedWatchlists.filter { isUserListId(it.id, it.source, false) }
        unifiedPersonal.forEach { wl ->
            if (seenIds.add(wl.id)) {
                val cards = cardsByRailId[wl.id]
                    ?: if (wl.id == state.selectedUnifiedWatchlistId) state.selectedUnifiedWatchlistCards else emptyList()
                feeds.add(
                    UserWatchlistSplitFeed(
                        id = wl.id,
                        label = WatchlistNameSanitizer.clean(wl.cleanName.ifBlank { wl.rawName }, fallback = "Watchlist"),
                        source = wl.source,
                        cards = cards
                    )
                )
            }
        }
    }

    return feeds
}

/**
 * Top-level **Lists** screen matching the exact 50/50 split layout and chrome of Home and Discover:
 * - Left 50% column: Focused title hero, metadata chips, watch progress, synopsis, 2-row controls
 *   (`Shows | Movies`, Filter, Sort, Refresh; Row 2 Watchlist selector dropdown), and inline Search bar.
 * - Watchlist popup shows ONLY enabled **USER LISTS** (curated lists excluded) plus the **Manage** chip.
 * - Right 50% column: 2-column vertical poster list of the selected user list.
 *
 * Architectural seam: [optionalSmartListsSeam] reserves a non-invasive extension point so Smart Lists
 * (currently hosted under its own sidebar destination) can later be folded into Lists without
 * restructuring layout or focus traversal.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun EmberWatchlistsSplitScreen(
    state: EmberUiState,
    onSelectUserList: (String) -> Unit,
    onQueryChange: (String) -> Unit,
    onSubmitSearch: (String) -> Unit = onQueryChange,
    onUpdateFilters: ((EmberFilters) -> EmberFilters) -> Unit,
    onResetFilters: () -> Unit,
    onRefresh: () -> Unit,
    onOpenTitle: (EmberCard) -> Unit,
    onShowMessage: (String) -> Unit,
    onCardFocused: (EmberCard) -> Unit = {},
    onOpenTraktFilters: (() -> Unit)? = null,
    onOpenManageLists: () -> Unit = {},
    onLongPressCard: ((EmberCard) -> Unit)? = null,
    onLongPressCardWithContext: ((listKey: String, itemIndex: Int, card: EmberCard) -> Unit)? = null,
    onOpenTitleFromList: ((listKey: String, itemIndex: Int, card: EmberCard) -> Unit)? = null,
    pendingReturnTarget: DrillDownReturnTarget? = state.pendingDrillDownReturn,
    onConsumeReturnTarget: () -> Unit = {},
    onAutoRefreshLists: () -> Unit = {},
    gridState: LazyGridState = rememberLazyGridState(),
    @Suppress("UNUSED_PARAMETER") optionalSmartListsSeam: List<SmartFilterList> = emptyList(),
    onContinueWatchingFocused: (com.example.ember.ContinueWatchingRailItem) -> Unit = { onCardFocused(it.card) },
    modifier: Modifier = Modifier
) {
    val coroutineScope = rememberCoroutineScope()
    var isAdvancedFiltersExpanded by remember { mutableStateOf(false) }
    val filterButtonFocusRequester = rememberAttachedFocusRequester()
    var wasFiltersDrawerOpen by remember { mutableStateOf(state.showTraktFiltersDrawer) }
    var recentLongPressGuard by remember { mutableStateOf<Pair<String, Int>?>(null) }
    var isListsSearchEditing by remember { mutableStateOf(false) }
    val activeListsQuery = state.listsQuery

    val activeMediaTypeKey = if (
        state.activeMediaType == com.example.model.MediaType.MOVIE ||
        state.filters.type.equals("movie", ignoreCase = true)
    ) "movie" else "show"
    val scopedFilters = remember(state.filters, activeMediaTypeKey) {
        state.filters.copy(type = activeMediaTypeKey)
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

    val enabledUserLists = remember(
        state.homeRailConfigs,
        state.homeWatchlistRails,
        state.unifiedWatchlists,
        state.selectedUnifiedWatchlistId,
        state.selectedUnifiedWatchlistCards
    ) {
        resolveEnabledUserWatchlists(state)
    }

    val activeReturnTarget = remember(pendingReturnTarget) {
        pendingReturnTarget?.takeIf {
            it.screen == EmberScreen.Watchlists || it.screen == EmberScreen.Lists
        }
    }

    var selectedUserListId by rememberSaveable {
        mutableStateOf(
            activeReturnTarget?.listKey?.takeIf { key -> enabledUserLists.any { it.id == key } }
                ?: state.selectedUnifiedWatchlistId?.takeIf { id -> enabledUserLists.any { it.id == id } }
                ?: enabledUserLists.firstOrNull()?.id.orEmpty()
        )
    }

    LaunchedEffect(Unit) {
        onAutoRefreshLists()
    }

    LaunchedEffect(activeReturnTarget?.token, enabledUserLists) {
        val returnKey = activeReturnTarget?.listKey
        if (!returnKey.isNullOrBlank() && enabledUserLists.any { it.id == returnKey } && selectedUserListId != returnKey) {
            selectedUserListId = returnKey
            onSelectUserList(returnKey)
        }
    }

    LaunchedEffect(enabledUserLists, selectedUserListId, state.selectedUnifiedWatchlistId) {
        if (enabledUserLists.isEmpty()) return@LaunchedEffect
        val resolvedId = if (enabledUserLists.any { it.id == selectedUserListId }) {
            selectedUserListId
        } else {
            state.selectedUnifiedWatchlistId?.takeIf { id -> enabledUserLists.any { it.id == id } }
                ?: enabledUserLists.first().id
        }
        if (resolvedId != selectedUserListId) {
            selectedUserListId = resolvedId
        }
        if (resolvedId.isNotBlank() && resolvedId != state.selectedUnifiedWatchlistId) {
            onSelectUserList(resolvedId)
        }
    }

    val activeUserList = remember(enabledUserLists, selectedUserListId) {
        enabledUserLists.firstOrNull { it.id == selectedUserListId } ?: enabledUserLists.firstOrNull()
    }

    var visibleItemCap by remember(activeUserList?.id, activeMediaTypeKey, activeListsQuery, scopedFilters) {
        mutableIntStateOf(com.example.data.repository.CatalogPaginationManager.DEFAULT_INITIAL_SIZE)
    }
    var pendingPostLoadFocusIndex by remember(activeUserList?.id, activeMediaTypeKey, activeListsQuery, scopedFilters) {
        mutableStateOf<Int?>(null)
    }
    var pinnedKeysAfterLoadMore by remember(activeUserList?.id, activeMediaTypeKey, activeListsQuery, scopedFilters) {
        mutableStateOf<List<String>>(emptyList())
    }
    val hasUnsortedAppendedItems = pinnedKeysAfterLoadMore.isNotEmpty()

    val filteredCards = remember(
        activeUserList,
        activeListsQuery,
        scopedFilters,
        watchedKeys,
        watchlistKeys,
        state.serviceEnrichmentByKey,
        state.episodeAirDatesByShowKey,
        pinnedKeysAfterLoadMore
    ) {
        val rawCards = activeUserList?.cards.orEmpty()
        if (rawCards.isEmpty()) emptyList()
        else {
            val shouldApplySort = pinnedKeysAfterLoadMore.isEmpty()
            val filtered = EmberCardFilterEngine.filterAndSort(
                cards = rawCards,
                query = activeListsQuery,
                filters = scopedFilters,
                watchedKeys = watchedKeys,
                watchlistedKeys = watchlistKeys,
                todayIso = com.example.ember.TraktFilterOptions.todayIsoDate(),
                serviceCacheByKey = state.serviceEnrichmentByKey,
                episodeAirDatesByShowKey = state.episodeAirDatesByShowKey,
                applySort = shouldApplySort
            )
            if (!shouldApplySort) {
                EmberCardFilterEngine.mergeAppendedOrder(
                    pinnedKeys = pinnedKeysAfterLoadMore,
                    filteredUnsorted = filtered,
                    keySelector = { it.key }
                )
            } else {
                filtered
            }
        }
    }

    val displayedCards = remember(filteredCards, visibleItemCap) {
        if (filteredCards.size > visibleItemCap) filteredCards.take(visibleItemCap) else filteredCards
    }
    val displayedCardKeys = remember(displayedCards) { displayedCards.map { it.key } }

    val continueWatchingByCardKey = remember(state.continueWatchingItems) {
        state.continueWatchingItems.associateBy { it.card.key }
    }
    val keyEpisodeMilestoneLookup = remember(state.traktCalendar, state.discoverItems) {
        HomeKeyEpisodeBadgeResolver.buildMilestoneLookup(
            calendarEntries = state.traktCalendar,
            discoverItems = state.discoverItems
        )
    }

    val watchlistDropdownFocusRequester = remember { FocusRequester() }
    val listsSearchBarIdleRequester = rememberAttachedFocusRequester()
    val listsSearchBarInputRequester = rememberAttachedFocusRequester()
    val cardFocusRequesters = remember { mutableMapOf<String, AttachedFocusRequester>() }
    var lastOpenedCardIndex by rememberSaveable { mutableIntStateOf(-1) }

    val activeCardKeys = remember(filteredCards) { filteredCards.map { it.key }.toSet() }
    val firstCard = filteredCards.firstOrNull()

    LaunchedEffect(activeUserList?.id, scopedFilters, activeListsQuery) {
        if (activeReturnTarget == null) {
            runCatching { gridState.scrollToItem(0) }
        }
    }

    // Move D-pad focus to the first newly loaded poster chip after LOAD MORE (never to [Shows | Movies])
    LaunchedEffect(pendingPostLoadFocusIndex, displayedCards.size) {
        val targetIndex = pendingPostLoadFocusIndex ?: return@LaunchedEffect
        if (targetIndex < 0) {
            pendingPostLoadFocusIndex = null
            return@LaunchedEffect
        }
        if (targetIndex >= displayedCards.size) {
            val fallbackIdx = displayedCards.lastIndex
            if (fallbackIdx >= 0) {
                val fallbackCard = displayedCards[fallbackIdx]
                val matchedCw = if (fallbackCard.isShow) continueWatchingByCardKey[fallbackCard.key] else null
                if (matchedCw != null) onContinueWatchingFocused(matchedCw) else onCardFocused(fallbackCard)
                requestAttachedFocusForKey(
                    key = fallbackCard.key,
                    requesters = cardFocusRequesters,
                    maxFrames = 6
                )
            }
            pendingPostLoadFocusIndex = null
            return@LaunchedEffect
        }
        val liveCols = detectLazyGridColumns(gridState, fallbackColumns = 2)
        val rowStart = computeRowStartIndexForPinning(targetIndex, liveCols)
        runCatching { gridState.scrollToItem(rowStart) }
        val targetCard = displayedCards[targetIndex]
        val matchedCw = if (targetCard.isShow) continueWatchingByCardKey[targetCard.key] else null
        if (matchedCw != null) onContinueWatchingFocused(matchedCw) else onCardFocused(targetCard)
        val focused = requestAttachedFocusForKey(
            key = targetCard.key,
            requesters = cardFocusRequesters,
            maxFrames = 10
        )
        if (!focused) {
            runCatching { gridState.scrollToItem(targetIndex) }
            requestAttachedFocusForKey(
                key = targetCard.key,
                requesters = cardFocusRequesters,
                maxFrames = 8
            )
        }
        pendingPostLoadFocusIndex = null
    }

    // Restore focus to FILTER button when exiting the Filters drawer
    LaunchedEffect(state.showTraktFiltersDrawer) {
        if (wasFiltersDrawerOpen && !state.showTraktFiltersDrawer) {
            filterButtonFocusRequester.safeRequestFocusAfterFrame()
        }
        wasFiltersDrawerOpen = state.showTraktFiltersDrawer
    }

    val activeFocusedKey = state.focusedHomeHero?.cardKey ?: state.focusedHomeCard?.key
    val isFocusedInList = activeFocusedKey != null && activeFocusedKey in activeCardKeys
    LaunchedEffect(activeUserList?.id, firstCard?.key, isFocusedInList, activeReturnTarget?.token) {
        if (activeReturnTarget == null && !isFocusedInList && firstCard != null) {
            val matchedCw = if (firstCard.isShow) continueWatchingByCardKey[firstCard.key] else null
            if (matchedCw != null) onContinueWatchingFocused(matchedCw) else onCardFocused(firstCard)
        }
    }

    // Restore return focus to the previously opened/long-pressed card (or next visible card if removed).
    // Never steal focus while Lists search is actively expanded/editing.
    LaunchedEffect(activeReturnTarget?.token, filteredCards.size, isListsSearchEditing) {
        if (isListsSearchEditing) return@LaunchedEffect
        val target = activeReturnTarget ?: return@LaunchedEffect
        val keys = filteredCards.map { it.key }
        if (keys.isEmpty()) {
            onConsumeReturnTarget()
            if (filterButtonFocusRequester.isAttached) {
                filterButtonFocusRequester.safeRequestFocusAfterFrame()
            } else {
                watchlistDropdownFocusRequester.safeRequestFocusAfterFrame()
            }
            return@LaunchedEffect
        }
        val prevIdx = if (target.itemIndex >= 0) target.itemIndex else lastOpenedCardIndex
        val resolvedIdx = com.example.ember.resolveReturnFocusIndex(
            cardKeys = keys,
            targetCardKey = target.cardKey,
            previousIndex = prevIdx,
            preferNextOnRemoval = target.preferNextOnRemoval
        )
        if (resolvedIdx >= 0 && resolvedIdx < filteredCards.size) {
            if (resolvedIdx >= visibleItemCap) {
                val step = com.example.data.repository.CatalogPaginationManager.DEFAULT_CHUNK_SIZE
                visibleItemCap = ((resolvedIdx / step) + 1) * step
                withFrameNanos { }
            }
            val resolvedCard = filteredCards[resolvedIdx]
            val matchedCw = if (resolvedCard.isShow) continueWatchingByCardKey[resolvedCard.key] else null
            if (matchedCw != null) onContinueWatchingFocused(matchedCw) else onCardFocused(resolvedCard)
            runCatching { gridState.scrollToItem(resolvedIdx) }
            val focused = requestAttachedFocusForKey(
                key = resolvedCard.key,
                requesters = cardFocusRequesters,
                maxFrames = 8
            )
            if (focused) {
                if (target.preferNextOnRemoval) {
                    recentLongPressGuard = target.cardKey to prevIdx
                }
                onConsumeReturnTarget()
            }
        }
    }

    // Async removal guard: if a long-press OK action removes/hides the selected card shortly after
    // closing the menu, restore focus cleanly to the next visible poster (or safe fallback if empty).
    LaunchedEffect(recentLongPressGuard, displayedCardKeys, isListsSearchEditing) {
        if (isListsSearchEditing) return@LaunchedEffect
        val guard = recentLongPressGuard ?: return@LaunchedEffect
        val keys = displayedCardKeys
        if (guard.first !in keys) {
            recentLongPressGuard = null
            if (keys.isNotEmpty()) {
                val resolvedIdx = com.example.ember.resolveReturnFocusIndex(
                    cardKeys = keys,
                    targetCardKey = guard.first,
                    previousIndex = guard.second,
                    preferNextOnRemoval = true
                )
                if (resolvedIdx >= 0 && resolvedIdx < displayedCards.size) {
                    val resolvedCard = displayedCards[resolvedIdx]
                    val matchedCw = if (resolvedCard.isShow) continueWatchingByCardKey[resolvedCard.key] else null
                    if (matchedCw != null) onContinueWatchingFocused(matchedCw) else onCardFocused(resolvedCard)
                    runCatching { gridState.scrollToItem(resolvedIdx) }
                    requestAttachedFocusForKey(
                        key = resolvedCard.key,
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

    val resolvedHeroCard = remember(state.focusedHomeHero?.cardKey, state.focusedHomeCard, filteredCards) {
        val heroKey = state.focusedHomeHero?.cardKey ?: state.focusedHomeCard?.key
        if (heroKey != null && heroKey in activeCardKeys) {
            filteredCards.firstOrNull { it.key == heroKey } ?: firstCard
        } else {
            firstCard
        }
    }

    val resolvedHero = remember(
        state.focusedHomeHero,
        state.focusedHomeCard,
        state.focusedHomeWatchSummary,
        resolvedHeroCard,
        state.movieProgressMap,
        state.movieWatchedMap,
        state.unwatchedEpisodeCounts,
        state.personalRatings,
        watchedKeys,
        continueWatchingByCardKey
    ) {
        val matchingFocusedHero = state.focusedHomeHero?.takeIf { hero ->
            resolvedHeroCard != null && hero.cardKey == resolvedHeroCard.key
        }
        matchingFocusedHero ?: resolvedHeroCard?.let { card ->
            val mediaKey = card.toProgressMediaKey()
            val matchedCw = if (card.isShow) continueWatchingByCardKey[card.key] else null
            val summary = state.focusedHomeWatchSummary?.takeIf { state.focusedHomeCard?.key == card.key }
            val movieFraction = if (!card.isShow) {
                if (state.movieWatchedMap[mediaKey] == true) 1f
                else (state.movieProgressMap[mediaKey] ?: 0f).coerceIn(0f, 1f)
            } else 0f
            val fraction = summary?.progressFraction ?: movieFraction
            val pct = (fraction * 100f).roundToInt().coerceIn(0, 100)
            FocusedMediaHeroUiModel(
                cardKey = card.key,
                title = card.title,
                isShow = card.isShow,
                yearDisplay = card.year?.toString().orEmpty(),
                contentRating = card.rated.orEmpty(),
                imdbRating = card.imdb?.takeIf { it > 0.0 }?.let { String.format(Locale.US, "%.1f", it) }.orEmpty(),
                episodeCode = if (matchedCw != null && (matchedCw.episodeNumber ?: 0) > 0) {
                    EpisodeCodeFormatter.format(matchedCw.seasonNumber ?: 1, matchedCw.episodeNumber ?: 1)
                } else "",
                episodeName = matchedCw?.episodeTitle?.trim().orEmpty(),
                description = matchedCw?.episodeOverview?.trim().orEmpty(),
                runtimeDisplay = if (card.isShow) {
                    MetadataRepository.formatRuntimeCompact(card.runtime ?: 0)
                } else {
                    MetadataRepository.formatMovieRuntimeStrict(card.runtime ?: 0)
                },
                originalAirDate = summary?.originalAirDate.orEmpty(),
                lastWatchedDate = summary?.lastWatchedDate.orEmpty(),
                watchedEpisodes = if (card.isShow) (summary?.watchedCount ?: 0) else 0,
                totalAiredEpisodes = if (card.isShow) (summary?.totalAiredCount ?: 0) else 0,
                progressPercent = pct,
                progressFraction = fraction,
                posterUrl = card.posterAt(342),
                focusMode = when {
                    !card.isShow -> FocusedMediaFocusMode.MOVIE
                    matchedCw != null && (matchedCw.episodeNumber ?: 0) > 0 -> FocusedMediaFocusMode.SPECIFIC_EPISODE
                    else -> FocusedMediaFocusMode.TOP_LEVEL_SHOW
                },
                originatingService = card.originatingService(),
                genres = card.genres,
                airedSeasonsCount = if (card.isShow) (card.seasons ?: 0) else 0,
                unwatchedAvailableCount = if (card.isShow) (summary?.unwatchedAiredCount ?: state.unwatchedEpisodeCounts[mediaKey] ?: 0) else 0,
                runtimeMinutes = card.runtime ?: 0,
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

    val dropdownOptions = remember(enabledUserLists, activeMediaTypeKey) {
        val wantMovies = activeMediaTypeKey == "movie"
        enabledUserLists.map { wl ->
            val mediaScopedCount = wl.cards.count { card -> card.isShow != wantMovies }
            TrakrDropdownOption(
                id = wl.id,
                label = wl.label,
                count = mediaScopedCount.takeIf { it > 0 }
            )
        }
    }

    val activeWatchlistLabel = remember(activeUserList) {
        activeUserList?.label?.ifBlank { "Lists" } ?: "No Lists Enabled"
    }

    fun resolveRightGridTargetRequester(): FocusRequester? {
        val targetKey = state.focusedHomeHero?.cardKey
            ?: state.focusedHomeCard?.key
            ?: filteredCards.firstOrNull()?.key
        return targetKey?.let { cardFocusRequesters[it] }?.takeIf { it.isAttached }?.requester
            ?: filteredCards.firstOrNull()?.key?.let { cardFocusRequesters[it] }?.takeIf { it.isAttached }?.requester
    }

    val fallbackTitle = activeUserList?.label?.ifBlank { "Lists" } ?: "Lists"

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(
                start = TrakrStyle.ScreenHorizontalPadding,
                end = TrakrStyle.ScreenHorizontalPadding,
                top = TrakrStyle.TopBarTopPadding,
                bottom = 0.dp
            )
            .testTag("ember_watchlists_split_screen")
    ) {
        SplitFocusedTitleBar(
            title = resolvedHero?.title.orEmpty(),
            fallbackTitle = fallbackTitle
        )

        Spacer(modifier = Modifier.height(16.dp))

        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .testTag("lists_split_body_row"),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .weight(0.50f)
                    .fillMaxHeight()
                    .padding(bottom = SidebarBottomSettingsTopOffsetDp)
                    .testTag("lists_left_column"),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                HomeSplitHeroPanel(
                    hero = resolvedHero,
                    fallbackTitle = fallbackTitle,
                    bannerTestTag = "lists_focused_hero_banner",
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

                HomeSplitControlsPanel(
                    watchlistDropdownOptions = dropdownOptions,
                    activeWatchlistId = activeUserList?.id,
                    activeWatchlistLabel = activeWatchlistLabel,
                    activeWatchlistIsContinueWatching = false,
                    onSelectWatchlist = { chosen ->
                        selectedUserListId = chosen.id
                        onSelectUserList(chosen.id)
                        enabledUserLists.firstOrNull { it.id == chosen.id }?.cards?.firstOrNull()?.let { first ->
                            val cw = if (first.isShow) continueWatchingByCardKey[first.key] else null
                            if (cw != null) onContinueWatchingFocused(cw) else onCardFocused(first)
                        }
                    },
                    onOpenConfigureHomeWatchlists = onOpenManageLists,
                    watchlistDropdownFocusRequester = watchlistDropdownFocusRequester,
                    selectedMediaType = activeMediaTypeKey,
                    onSelectMediaType = { normalized ->
                        onUpdateFilters { it.copy(type = normalized) }
                    },
                    filters = scopedFilters,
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
                    searchQuery = activeListsQuery,
                    onSearchQueryChange = onQueryChange,
                    onSubmitSearch = onSubmitSearch,
                    onVoiceMessage = onShowMessage,
                    resolveRightGridFocusRequester = { resolveRightGridTargetRequester() },
                    searchBarIdleRequester = listsSearchBarIdleRequester,
                    searchBarInputRequester = listsSearchBarInputRequester,
                    onSearchEditingChanged = { editing -> isListsSearchEditing = editing },
                    suppressEntryFocus = isListsSearchEditing || activeReturnTarget != null || pendingPostLoadFocusIndex != null,
                    showManageAction = true,
                    watchlistDialogTitle = "Select List",
                    watchlistTriggerTestTag = "lists_watchlist_dropdown_trigger",
                    watchlistDialogTestTag = "lists_watchlist_dropdown_dialog",
                    watchlistOptionTestTagPrefix = "lists_watchlist_option",
                    manageChipTestTag = "lists_select_list_manage_chip",
                    searchPlaceholder = "Search your lists",
                    searchVoicePrompt = "Say a title to filter your list",
                    searchBarTestTag = "lists_search_icon_button",
                    searchInputTestTag = "lists_search_input",
                    searchClearTestTag = "lists_search_clear_button",
                    searchMicTestTag = "lists_voice_search_button",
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
                    .testTag("lists_right_column")
            ) {
                when {
                    state.isCatalogLoading && filteredCards.isEmpty() && enabledUserLists.isNotEmpty() -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(32.dp))
                                Text(
                                    text = "Loading ${activeUserList?.label ?: "Lists"}…",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    enabledUserLists.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("lists_no_user_lists_empty"),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "No personal watchlists are currently enabled in Manage Lists.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                Button(
                                    onClick = onOpenManageLists,
                                    shape = RoundedCornerShape(22.dp),
                                    modifier = Modifier
                                        .heightIn(min = 44.dp)
                                        .tvSelectionOutline(shape = RoundedCornerShape(22.dp), focusScale = 1.0f)
                                        .testTag("lists_empty_manage_button")
                                ) {
                                    Text("Manage Lists", maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }
                    filteredCards.isEmpty() -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = if (state.query.isNotBlank() || scopedFilters.advancedFilterCount > 0) {
                                        "No titles match your current search and filters in ${activeUserList?.label ?: "this list"}."
                                    } else {
                                        val mediaLabel = if (activeMediaTypeKey == "movie") "movies" else "shows"
                                        "No $mediaLabel currently in ${activeUserList?.label ?: "this list"}."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                Button(
                                    onClick = if (state.query.isNotBlank() || scopedFilters.advancedFilterCount > 0) onResetFilters else onRefresh,
                                    shape = RoundedCornerShape(22.dp),
                                    modifier = Modifier
                                        .heightIn(min = 44.dp)
                                        .tvSelectionOutline(shape = RoundedCornerShape(22.dp), focusScale = 1.0f)
                                        .testTag(
                                            if (state.query.isNotBlank() || scopedFilters.advancedFilterCount > 0) {
                                                "lists_reset_filters_button"
                                            } else {
                                                "lists_empty_refresh_button"
                                            }
                                        )
                                ) {
                                    Text(
                                        text = if (state.query.isNotBlank() || scopedFilters.advancedFilterCount > 0) "Reset Filters" else "Refresh",
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                    else -> {
                        val leftReturnFromCol0Modifier = Modifier.safeDirectionalFocus(
                            leftTarget = {
                                listsSearchBarIdleRequester.takeIf { it.isAttached }?.requester
                                    ?: watchlistDropdownFocusRequester
                            }
                        )
                        val activeListId = activeUserList?.id.orEmpty()
                        val dimWatchedPosters =
                            scopedFilters.effectiveWatchedFilter == com.example.ember.WatchedFilterMode.DIM_WATCHED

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
                                        val topCard = filteredCards.firstOrNull() ?: return@launch
                                        val cw = if (topCard.isShow) continueWatchingByCardKey[topCard.key] else null
                                        if (cw != null) onContinueWatchingFocused(cw) else onCardFocused(topCard)
                                        requestAttachedFocusForKey(
                                            key = topCard.key,
                                            requesters = cardFocusRequesters,
                                            maxFrames = 8
                                        )
                                    }
                                }
                                .testTag("lists_poster_grid")
                        ) {
                            items(
                                items = displayedCards.withIndex().toList(),
                                key = { (_, card) -> "${activeListId}_${card.key}" }
                            ) { (idx, card) ->
                                val mediaKey = card.toProgressMediaKey()
                                val matchedCw = continueWatchingByCardKey[card.key]
                                    ?: state.continueWatchingItems.firstOrNull { it.card.toProgressMediaKey() == mediaKey }
                                val isCardWatched = mediaKey in watchedKeys || card.key in watchedKeys
                                val nextEp = HomeEpisodeFormatHelper.resolveNextEpisodeForShowCard(
                                    card = card,
                                    continueWatchingItem = matchedCw
                                )
                                val resolvedEpisodeName = HomeEpisodeFormatHelper.resolveEpisodeTitleForShowCard(
                                    card = card,
                                    continueWatchingItem = matchedCw,
                                    nextEpisodeLabel = nextEp,
                                    calendarEntries = state.traktCalendar,
                                    focusedHero = state.focusedHomeHero
                                )
                                val isCaughtUp = HomeEpisodeFormatHelper.resolveShowCaughtUp(
                                    card = card,
                                    nextEpisodeLabel = nextEp,
                                    isWatched = isCardWatched,
                                    trackedUnwatchedCount = state.unwatchedEpisodeCounts[mediaKey],
                                    showWatchedFlag = state.showWatchedMap[mediaKey]
                                )
                                val keyEpBadge = HomeKeyEpisodeBadgeResolver.resolveForCard(
                                    card = card,
                                    continueWatchingItem = matchedCw,
                                    milestoneLookup = keyEpisodeMilestoneLookup
                                )
                                val cardRequester = remember(card.key) {
                                    cardFocusRequesters.getOrPut(card.key) { AttachedFocusRequester() }
                                }
                                val colLeftMod = if (idx % 2 == 0) leftReturnFromCol0Modifier else Modifier

                                HomeSplitPosterListCard(
                                    card = card,
                                    modifier = Modifier
                                        .attachSafeFocusRequester(cardRequester)
                                        .then(colLeftMod),
                                    progressFraction = if (!card.isShow) {
                                        state.movieProgressMap[mediaKey] ?: 0f
                                    } else {
                                        matchedCw?.progressFraction ?: 0f
                                    },
                                    isWatched = isCardWatched,
                                    isInWatchlist = mediaKey in watchlistKeys || card.key in watchlistKeys,
                                    nextEpisodeLabel = nextEp,
                                    episodeName = resolvedEpisodeName,
                                    isCaughtUp = isCaughtUp,
                                    keyEpisodeBadge = keyEpBadge,
                                    dimWatched = dimWatchedPosters,
                                    onFocused = {
                                        if (card.isShow && matchedCw != null) {
                                            onContinueWatchingFocused(matchedCw)
                                        } else {
                                            onCardFocused(card)
                                        }
                                        coroutineScope.launch {
                                            pinFocusedPosterRowIfClipped(gridState, idx)
                                        }
                                    },
                                    onClick = {
                                        lastOpenedCardIndex = idx
                                        if (onOpenTitleFromList != null) {
                                            onOpenTitleFromList(activeListId, idx, card)
                                        } else {
                                            onOpenTitle(card)
                                        }
                                    },
                                    onLongPress = {
                                        lastOpenedCardIndex = idx
                                        recentLongPressGuard = card.key to idx
                                        when {
                                            onLongPressCardWithContext != null ->
                                                onLongPressCardWithContext(activeListId, idx, card)
                                            onLongPressCard != null ->
                                                onLongPressCard(card)
                                        }
                                    }
                                )
                            }

                            if (filteredCards.size > displayedCards.size) {
                                item(
                                    key = "lists_load_more_footer_$activeListId",
                                    span = { GridItemSpan(maxLineSpan) }
                                ) {
                                    val liveCols = detectLazyGridColumns(gridState, fallbackColumns = 2)
                                    val stepCount = com.example.data.repository.CatalogPaginationManager.computeLoadMoreIncrement(
                                        currentCount = displayedCards.size,
                                        columns = liveCols
                                    )
                                    TvLoadMoreChipFooter(
                                        loadedCount = displayedCards.size,
                                        totalCount = filteredCards.size,
                                        isLoading = false,
                                        incrementCount = stepCount,
                                        onLoadMore = {
                                            val prevCount = displayedCards.size
                                            pinnedKeysAfterLoadMore = displayedCards.map { it.key }
                                            pendingPostLoadFocusIndex = prevCount
                                            visibleItemCap = com.example.data.repository.CatalogPaginationManager
                                                .computeNextRowAlignedCount(prevCount, liveCols)
                                        },
                                        testTag = "lists_load_more"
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
