package com.example.ember.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ember.DrillDownReturnTarget
import com.example.ember.EmberCard
import com.example.ember.EmberCardFilterEngine
import com.example.ember.EmberScreen
import com.example.ember.EmberUiState
import com.example.ember.SmartFilterList
import com.example.ui.components.AttachedFocusRequester
import com.example.ui.components.TvLoadMoreChipFooter
import com.example.ui.components.attachSafeFocusRequester
import com.example.ui.components.computeRowStartIndexForPinning
import com.example.ui.components.detectLazyGridColumns
import com.example.ui.components.pinFocusedPosterRowIfClipped
import com.example.ui.components.requestAttachedFocusForKey
import com.example.ui.components.safeRequestFocusAfterFrame
import com.example.ui.components.tvLongPressUpToMenu
import com.example.ui.components.tvSelectionOutline
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield

/**
 * Smart Lists section exposed automatically under the main "Lists" menu item.
 * Displays saved dynamic filter presets with live matching titles, filter chips,
 * and quick actions to edit in the Trakt Filters drawer, apply to Home, or delete.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EmberSmartListsSection(
    state: EmberUiState,
    onSelectSmartList: (String) -> Unit,
    onApplySmartListToHome: (SmartFilterList) -> Unit,
    onEditSmartList: (SmartFilterList) -> Unit,
    onDeleteSmartList: (String) -> Unit,
    onOpenTraktFilters: () -> Unit,
    onOpenTitle: (EmberCard) -> Unit,
    onOpenTitleWithIndex: ((smartListId: String, itemIndex: Int, card: EmberCard) -> Unit)? = null,
    onLongPressCard: (EmberCard) -> Unit = {},
    onLongPressCardWithContext: ((listKey: String, itemIndex: Int, card: EmberCard) -> Unit)? = null,
    pendingReturnTarget: DrillDownReturnTarget? = state.pendingDrillDownReturn,
    onConsumeReturnTarget: () -> Unit = {},
    onToggleSmartListOnHome: (String, Boolean) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    val coroutineScope = androidx.compose.runtime.rememberCoroutineScope()
    val smartLists = state.smartLists
    val activeSmartList = remember(smartLists, state.selectedSmartListId) {
        smartLists.firstOrNull { it.id == state.selectedSmartListId } ?: smartLists.firstOrNull()
    }
    val allCandidateCards = remember(
        state.cards,
        state.homeWatchlistRails,
        state.discoverItems,
        state.selectedUnifiedWatchlistCards,
        state.selectedSyncedWatchlistCards
    ) {
        state.allKnownCardsForSmartLists()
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
    val gridState = rememberLazyGridState()
    val activeMediaTypeKey = state.activeMediaTypeKey
    val matchingCards = remember(
        activeSmartList,
        allCandidateCards,
        activeMediaTypeKey,
        watchedKeys,
        watchlistKeys,
        state.serviceEnrichmentByKey
    ) {
        if (activeSmartList == null) emptyList()
        else EmberCardFilterEngine.filterAndSort(
            cards = allCandidateCards,
            query = "",
            filters = activeSmartList.filters.copy(type = activeMediaTypeKey),
            watchedKeys = watchedKeys,
            watchlistedKeys = watchlistKeys,
            serviceCacheByKey = state.serviceEnrichmentByKey
        )
    }
    val cardFocusRequesters = remember { mutableMapOf<String, AttachedFocusRequester>() }
    val fallbackControlFocusRequester = remember { FocusRequester() }
    var lastOpenedCardIndex by remember { mutableIntStateOf(-1) }
    val activeSmartReturnTarget = remember(pendingReturnTarget) {
        pendingReturnTarget?.takeIf {
            it.screen == EmberScreen.Lists && (it.selectionMode == null || it.selectionMode == "smart_lists")
        }
    }
    LaunchedEffect(activeSmartList?.id, activeSmartList?.filters) {
        if (activeSmartReturnTarget != null) return@LaunchedEffect
        runCatching { gridState.scrollToItem(0) }
    }
    LaunchedEffect(activeSmartReturnTarget?.token, matchingCards.size) {
        val target = activeSmartReturnTarget ?: return@LaunchedEffect
        val cardKeys = matchingCards.map { it.key }
        val prevIdx = if (target.itemIndex >= 0) target.itemIndex else lastOpenedCardIndex
        val resolvedIdx = com.example.ember.resolveReturnFocusIndex(
            cardKeys = cardKeys,
            targetCardKey = target.cardKey,
            previousIndex = prevIdx,
            preferNextOnRemoval = target.preferNextOnRemoval
        )
        if (resolvedIdx >= 0) {
            val resolvedKey = cardKeys[resolvedIdx]
            runCatching { gridState.scrollToItem(resolvedIdx) }
            val focused = requestAttachedFocusForKey(
                key = resolvedKey,
                requesters = cardFocusRequesters,
                maxFrames = 8
            )
            if (!focused) {
                fallbackControlFocusRequester.safeRequestFocusAfterFrame(retryNextFrame = false)
            }
        } else {
            fallbackControlFocusRequester.safeRequestFocusAfterFrame()
        }
        onConsumeReturnTarget()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 10.dp)
            .testTag("lists_smart_lists_section"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .tvTopBarClockSafeArea(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Smart Lists",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Dynamic filter lists saved from Filters — automatically updated as your catalog refreshes.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(12.dp))
            Button(
                onClick = onOpenTraktFilters,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                modifier = Modifier
                    .heightIn(min = 40.dp)
                    .focusRequester(fallbackControlFocusRequester)
                    .tvSelectionOutline(shape = RoundedCornerShape(20.dp))
                    .testTag("smart_lists_create_button")
            ) {
                Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("New Smart List")
            }
        }

        if (smartLists.isEmpty()) {
            // Friendly empty state guiding user into Trakt Filters Drawer
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("smart_lists_empty_state"),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    color = Color(0xFF141D30),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                    modifier = Modifier.padding(24.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 28.dp, vertical = 22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(34.dp)
                        )
                        Text(
                            text = "No Smart Lists Yet",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = "Open Filters, pick your genres, decades, ratings, or parental guidance rules, then select Save → Save as Smart List.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = onOpenTraktFilters,
                            modifier = Modifier
                                .tvSelectionOutline(shape = RoundedCornerShape(20.dp))
                                .testTag("smart_lists_empty_open_filters")
                        ) {
                            Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Open Filters")
                        }
                    }
                }
            }
        } else {
            // Smart List Selector Strip
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusGroup()
                    .testTag("smart_lists_selector_row")
            ) {
                items(smartLists, key = { it.id }) { smartList ->
                    val selected = smartList.id == activeSmartList?.id
                    val chipShape = RoundedCornerShape(10.dp)
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectSmartList(smartList.id) },
                        shape = chipShape,
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                        },
                        label = {
                            Text(
                                text = if (smartList.showOnHome) "${smartList.name} • Home" else smartList.name,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        modifier = Modifier
                            .heightIn(min = 38.dp)
                            .tvSelectionOutline(shape = chipShape, focusScale = 1.0f)
                            .testTag("smart_list_chip_${smartList.id}")
                    )
                }
            }

            // Active Smart List Summary + Quick Actions
            activeSmartList?.let { current ->
                Surface(
                    color = Color(0xFF141D30),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("active_smart_list_summary")
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = current.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                                Text(
                                    text = "${matchingCards.size} matching ${if (matchingCards.size == 1) "title" else "titles"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.focusGroup()
                            ) {
                                val actionPillShape = RoundedCornerShape(18.dp)
                                FilterChip(
                                    selected = current.showOnHome,
                                    onClick = { onToggleSmartListOnHome(current.id, !current.showOnHome) },
                                    shape = actionPillShape,
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Default.Home,
                                            contentDescription = null,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = if (current.showOnHome) "On Home Screen" else "Add to Home Screen",
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    },
                                    modifier = Modifier
                                        .heightIn(min = 36.dp)
                                        .tvSelectionOutline(shape = actionPillShape, focusScale = 1.0f)
                                        .testTag("smart_list_toggle_home")
                                )
                                Button(
                                    onClick = { onApplySmartListToHome(current) },
                                    shape = actionPillShape,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 5.dp),
                                    modifier = Modifier
                                        .heightIn(min = 36.dp)
                                        .tvSelectionOutline(shape = actionPillShape, focusScale = 1.0f)
                                        .testTag("smart_list_apply_home")
                                ) {
                                    Icon(Icons.Default.Home, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text("Apply to Home", style = MaterialTheme.typography.labelSmall)
                                }
                                OutlinedButton(
                                    onClick = { onEditSmartList(current) },
                                    shape = actionPillShape,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 5.dp),
                                    modifier = Modifier
                                        .heightIn(min = 36.dp)
                                        .tvSelectionOutline(shape = actionPillShape, focusScale = 1.0f)
                                        .testTag("smart_list_edit_filters")
                                ) {
                                    Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text("Edit Filters", style = MaterialTheme.typography.labelSmall, color = Color.White)
                                }
                                OutlinedButton(
                                    onClick = { onDeleteSmartList(current.id) },
                                    shape = actionPillShape,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
                                    modifier = Modifier
                                        .heightIn(min = 36.dp)
                                        .tvSelectionOutline(shape = actionPillShape, focusScale = 1.0f)
                                        .testTag("smart_list_delete")
                                ) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = "Delete Smart List",
                                        tint = Color(0xFFF87171),
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }

                        // Filter Rule Summary Badges
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            current.filters.summaryTags().forEach { tag ->
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = tag,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Matching Titles Grid
                if (matchingCards.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No loaded titles match this Smart List right now. Tap \"Apply to Home\" to query the full catalog.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    val posterScale = LocalPosterScale.current
                    val preparedSmartCards = remember(
                        matchingCards,
                        current.id,
                        state.unwatchedEpisodeCounts,
                        state.movieProgressMap,
                        watchedKeys,
                        watchlistKeys
                    ) {
                        matchingCards.mapIndexed { index, card ->
                            val mediaKey = card.toProgressMediaKey()
                            PreparedSmartListPosterItem(
                                index = index,
                                gridKey = "${current.id}_${card.key}",
                                card = card,
                                unwatchedCount = state.unwatchedEpisodeCounts[mediaKey] ?: 0,
                                progressFraction = state.movieProgressMap[mediaKey] ?: 0f,
                                isWatched = mediaKey in watchedKeys || card.key in watchedKeys,
                                isInWatchlist = mediaKey in watchlistKeys || card.key in watchlistKeys
                            )
                        }
                    }
                    var visibleItemCap by remember(current.id, activeMediaTypeKey) {
                        mutableIntStateOf(com.example.data.repository.CatalogPaginationManager.DEFAULT_INITIAL_SIZE)
                    }
                    var pendingPostLoadFocusIndex by remember(current.id, activeMediaTypeKey) {
                        mutableStateOf<Int?>(null)
                    }
                    val displayedSmartCards = remember(preparedSmartCards, visibleItemCap) {
                        if (preparedSmartCards.size > visibleItemCap) {
                            preparedSmartCards.take(visibleItemCap)
                        } else {
                            preparedSmartCards
                        }
                    }
                    LaunchedEffect(pendingPostLoadFocusIndex, displayedSmartCards.size) {
                        val targetIndex = pendingPostLoadFocusIndex ?: return@LaunchedEffect
                        if (targetIndex < 0 || targetIndex >= displayedSmartCards.size) return@LaunchedEffect
                        val liveCols = detectLazyGridColumns(gridState, fallbackColumns = 5)
                        val rowStart = computeRowStartIndexForPinning(targetIndex, liveCols)
                        runCatching { gridState.scrollToItem(rowStart) }
                        val targetKey = displayedSmartCards[targetIndex].card.key
                        val focused = requestAttachedFocusForKey(
                            key = targetKey,
                            requesters = cardFocusRequesters,
                            maxFrames = 10
                        )
                        if (!focused) {
                            runCatching { gridState.scrollToItem(targetIndex) }
                            requestAttachedFocusForKey(
                                key = targetKey,
                                requesters = cardFocusRequesters,
                                maxFrames = 8
                            )
                        }
                        pendingPostLoadFocusIndex = null
                    }
                    LazyVerticalGrid(
                        state = gridState,
                        columns = UiScalingConfig.cappedPosterGridCells(
                            legacyBaseDp = 112.dp,
                            posterScale = posterScale,
                            maxColumns = UiScalingConfig.MAX_GRID_COLUMNS
                        ),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(bottom = 140.dp),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .tvLongPressUpToMenu(targetFocusRequester = fallbackControlFocusRequester)
                            .testTag("smart_list_results_grid")
                    ) {
                        items(displayedSmartCards, key = { it.gridKey }) { prepared ->
                            val card = prepared.card
                            val cardRequester = remember(card.key) {
                                cardFocusRequesters.getOrPut(card.key) { AttachedFocusRequester() }
                            }
                            EmberPosterCard(
                                card = card,
                                modifier = Modifier.attachSafeFocusRequester(cardRequester),
                                unwatchedCount = prepared.unwatchedCount,
                                progressFraction = prepared.progressFraction,
                                isWatched = prepared.isWatched,
                                isInWatchlist = prepared.isInWatchlist,
                                compact = true,
                                onFocused = {
                                    coroutineScope.launch {
                                        pinFocusedPosterRowIfClipped(gridState, prepared.index)
                                    }
                                },
                                onClick = {
                                    lastOpenedCardIndex = prepared.index
                                    if (onOpenTitleWithIndex != null) {
                                        onOpenTitleWithIndex(current.id, prepared.index, card)
                                    } else {
                                        onOpenTitle(card)
                                    }
                                },
                                onLongPress = {
                                    lastOpenedCardIndex = prepared.index
                                    if (onLongPressCardWithContext != null) {
                                        onLongPressCardWithContext(current.id, prepared.index, card)
                                    } else {
                                        onLongPressCard(card)
                                    }
                                }
                            )
                        }
                        if (preparedSmartCards.size > displayedSmartCards.size) {
                            item(
                                key = "smart_list_load_more_footer_${current.id}",
                                span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }
                            ) {
                                val liveCols = detectLazyGridColumns(gridState, fallbackColumns = 5)
                                val stepCount = com.example.data.repository.CatalogPaginationManager.computeLoadMoreIncrement(
                                    currentCount = displayedSmartCards.size,
                                    columns = liveCols
                                )
                                TvLoadMoreChipFooter(
                                    loadedCount = displayedSmartCards.size,
                                    totalCount = preparedSmartCards.size,
                                    isLoading = false,
                                    incrementCount = stepCount,
                                    onLoadMore = {
                                        val prevCount = displayedSmartCards.size
                                        pendingPostLoadFocusIndex = prevCount
                                        visibleItemCap = com.example.data.repository.CatalogPaginationManager
                                            .computeNextRowAlignedCount(prevCount, liveCols)
                                    },
                                    testTag = "smart_list_load_more"
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class PreparedSmartListPosterItem(
    val index: Int,
    val gridKey: String,
    val card: EmberCard,
    val unwatchedCount: Int,
    val progressFraction: Float,
    val isWatched: Boolean,
    val isInWatchlist: Boolean
)
