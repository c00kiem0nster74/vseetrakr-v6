package com.example.ember.ui

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Tune
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import com.example.ui.StyleKitIcon
import com.example.ui.StyleKitIconToken
import com.example.ui.StyleKitIcons
import com.example.ui.theme.TrakrDropdownOption
import com.example.ui.theme.TrakrDropdownSelector
import com.example.ui.theme.TrakrIconOnlyChip
import com.example.ui.theme.TrakrIconToken
import com.example.ui.theme.TrakrStyle
import com.example.ui.theme.TrakrStyleIcon
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.repository.WatchlistNameSanitizer
import com.example.ember.ContinueWatchingRailItem
import com.example.ember.DrillDownReturnTarget
import com.example.ember.EmberCard
import com.example.ember.EmberFilters
import com.example.ember.EmberScreen
import com.example.ember.EmberUiState
import com.example.ember.HomeRailConfigItem
import com.example.ember.UnifiedWatchlistSummary
import com.example.ui.components.AttachedFocusRequester
import com.example.ui.components.TvLoadMoreChipFooter
import com.example.ui.components.TvSelectableChip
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
import java.util.Locale

private data class CuratedWatchlistChip(
    val id: String,
    val label: String,
    val count: Int,
    val isContinueWatching: Boolean = false
)

/**
 * Unified Watchlists screen displaying:
 * - Row 1: Personal watchlists enabled as Home Watchlists
 * - Row 2 (on a new line below): Curated watchlists enabled as Home Watchlists,
 *   with Continue Watching selected as the default curated watchlist chip.
 */
@Composable
fun EmberWatchlistsScreen(
    state: EmberUiState,
    onOpenVseeSignIn: () -> Unit,
    onSelectList: (Int) -> Unit,
    onCreateList: (String) -> Unit,
    onRefresh: () -> Unit,
    onOpenTitle: (EmberCard) -> Unit,
    onSelectSyncedList: (String) -> Unit = {},
    onCreateLocalList: (String) -> Unit = {},
    onToggleWatchlistOnHome: (String, Boolean) -> Unit = { _, _ -> },
    onOpenImportOverlay: () -> Unit = {},
    onOpenManageLists: () -> Unit = onOpenImportOverlay,
    onSignInGoogle: (Context) -> Unit = {},
    onSyncCloudNow: () -> Unit = {},
    onOpenTraktFilters: (() -> Unit)? = null,
    hasParentFiltersButton: Boolean = false,
    onLongPressCard: (EmberCard) -> Unit = {},
    onLongPressCardWithContext: ((selectionMode: String, listKey: String, itemIndex: Int, card: EmberCard) -> Unit)? = null,
    onOpenTitleFromWatchlist: ((selectionMode: String, listKey: String, card: EmberCard) -> Unit)? = null,
    onOpenTitleFromWatchlistWithIndex: ((selectionMode: String, listKey: String, itemIndex: Int, card: EmberCard) -> Unit)? = null,
    pendingReturnTarget: DrillDownReturnTarget? = state.pendingDrillDownReturn,
    onConsumeReturnTarget: () -> Unit = {},
    onAutoRefreshLists: () -> Unit = {},
    onSelectGlobalMediaType: (String?) -> Unit = {},
    onOpenConfigureHomeWatchlists: () -> Unit = onOpenManageLists,
    modifier: Modifier = Modifier
) {
    val coroutineScope = androidx.compose.runtime.rememberCoroutineScope()
    val topMenuFocusRequester = remember { FocusRequester() }
    val activeMediaTypeKey = state.activeMediaTypeKey
    val isMoviesMode = activeMediaTypeKey == "movie"
    val allUnifiedLists = remember(state.unifiedWatchlists, state.syncedWatchlists, state.vseeLists, state.combinedWatchlists) {
        if (state.unifiedWatchlists.isNotEmpty()) {
            state.unifiedWatchlists
        } else {
            buildList {
                state.syncedWatchlists.forEach { wl ->
                    add(
                        UnifiedWatchlistSummary(
                            id = wl.watchlistId,
                            cleanName = WatchlistNameSanitizer.clean(wl.name),
                            rawName = wl.name,
                            itemCount = wl.itemCount,
                            source = wl.source,
                            isVseeBoxList = false,
                            traktSlug = wl.traktSlug
                        )
                    )
                }
                state.vseeLists.forEach { wl ->
                    add(
                        UnifiedWatchlistSummary(
                            id = "vsee_list_${wl.id}",
                            cleanName = WatchlistNameSanitizer.clean(wl.name.ifBlank { "List #${wl.id}" }),
                            rawName = wl.name,
                            itemCount = wl.items.size,
                            source = "vseebox",
                            isVseeBoxList = true,
                            vseeListId = wl.id
                        )
                    )
                }
                state.combinedWatchlists.forEach { def ->
                    add(
                        UnifiedWatchlistSummary(
                            id = def.id,
                            cleanName = WatchlistNameSanitizer.clean(def.name, fallback = "Combined Watchlist"),
                            rawName = def.name,
                            itemCount = 0,
                            source = com.example.ember.CombinedWatchlistDefinition.SOURCE_COMBINED,
                            isVseeBoxList = false,
                            isDeletable = true,
                            isCombined = true,
                            memberListIds = def.memberListIds,
                            defaultSourceListId = def.defaultSourceListId
                        )
                    )
                }
            }
        }
    }

    // Row 1: Personal watchlists enabled as rails (falling back to all personal watchlists if no rail config exists yet)
    val enabledPersonalLists = remember(allUnifiedLists, state.homeRailConfigs) {
        val personalConfigs = state.homeRailConfigs.filter { !it.isBuiltinCurated && !HomeRailConfigItem.isBuiltinRailId(it.railId) }
        if (personalConfigs.isEmpty()) {
            allUnifiedLists
        } else {
            val enabledIds = personalConfigs.filter { it.isEnabled }.map { it.railId }.toSet()
            val byId = allUnifiedLists.associateBy { it.id }
            val ordered = personalConfigs.filter { it.isEnabled }.mapNotNull { cfg ->
                byId[cfg.railId] ?: UnifiedWatchlistSummary(
                    id = cfg.railId,
                    cleanName = WatchlistNameSanitizer.clean(cfg.name),
                    rawName = cfg.name,
                    itemCount = cfg.itemCount,
                    source = cfg.source,
                    isVseeBoxList = cfg.source.equals("vseebox", ignoreCase = true)
                )
            }
            if (ordered.isNotEmpty()) ordered
            else allUnifiedLists.filter { it.id in enabledIds }
        }
    }

    // Row 2: Curated watchlists enabled as rails, strictly scoped to active global media type (no combined/opposite-type lists)
    val enabledCuratedChips = remember(
        state.homeRailConfigs,
        state.homeWatchlistRails,
        state.continueWatchingItems,
        state.unifiedWatchlists,
        activeMediaTypeKey
    ) {
        fun List<EmberCard>.countForActiveType(): Int =
            count { card -> if (isMoviesMode) !card.isShow else card.isShow }

        buildList {
            if (!isMoviesMode) {
                add(
                    CuratedWatchlistChip(
                        id = "continue_watching",
                        label = "Continue Watching",
                        count = state.continueWatchingItems.count { it.card.isShow },
                        isContinueWatching = true
                    )
                )
            }
            val railItemsById = state.homeWatchlistRails.associateBy { it.watchlistId }
            val unifiedById = state.unifiedWatchlists.associateBy { it.id }
            val curatedConfigs = state.homeRailConfigs.filter {
                (it.isBuiltinCurated || HomeRailConfigItem.isBuiltinRailId(it.railId)) &&
                    it.isEnabled &&
                    HomeRailConfigItem.isRailCompatibleWithMediaType(it.railId, activeMediaTypeKey)
            }
            if (curatedConfigs.isNotEmpty()) {
                curatedConfigs.forEach { cfg ->
                    val railItems = railItemsById[cfg.railId]?.items.orEmpty()
                    val count = when {
                        railItems.isNotEmpty() -> railItems.countForActiveType()
                        cfg.itemCount > 0 -> cfg.itemCount
                        else -> unifiedById[cfg.railId]?.itemCount ?: 0
                    }
                    add(
                        CuratedWatchlistChip(
                            id = cfg.railId,
                            label = cfg.name,
                            count = count
                        )
                    )
                }
            } else {
                val builtinRails = state.homeWatchlistRails.filter {
                    HomeRailConfigItem.isHomeEligibleRailId(it.watchlistId) &&
                        (it.isBuiltinCurated || HomeRailConfigItem.isBuiltinRailId(it.watchlistId)) &&
                        HomeRailConfigItem.isRailCompatibleWithMediaType(it.watchlistId, activeMediaTypeKey)
                }
                if (builtinRails.isNotEmpty()) {
                    builtinRails.forEach { rail ->
                        add(
                            CuratedWatchlistChip(
                                id = rail.watchlistId,
                                label = rail.name,
                                count = rail.items.countForActiveType()
                            )
                        )
                    }
                } else {
                    HomeRailConfigItem.ALL_BUILTIN_SPECS
                        .filter {
                            HomeRailConfigItem.isHomeEligibleRailId(it.railId) &&
                                it.isDefaultEnabled &&
                                HomeRailConfigItem.isRailCompatibleWithMediaType(it.railId, activeMediaTypeKey)
                        }
                        .forEach { spec ->
                            add(
                                CuratedWatchlistChip(
                                    id = spec.railId,
                                    label = spec.title,
                                    count = unifiedById[spec.railId]?.itemCount ?: 0
                                )
                            )
                        }
                }
            }
            // Guarantee Seasonal Picks is surfaced in Lists/Watchlists even when toggled off on Home
            if (none { it.id == HomeRailConfigItem.BUILTIN_SEASONAL_PICKS }) {
                val seasonalUnified = unifiedById[HomeRailConfigItem.BUILTIN_SEASONAL_PICKS]
                val seasonalRail = railItemsById[HomeRailConfigItem.BUILTIN_SEASONAL_PICKS]
                val seasonalCount = seasonalRail?.items?.countForActiveType()
                    ?: seasonalUnified?.itemCount ?: 0
                add(
                    if (isNotEmpty()) 1 else 0,
                    CuratedWatchlistChip(
                        id = HomeRailConfigItem.BUILTIN_SEASONAL_PICKS,
                        label = seasonalUnified?.cleanName ?: "Seasonal Picks",
                        count = seasonalCount
                    )
                )
            }
        }
    }

    val activeWatchlistReturnTarget = remember(pendingReturnTarget) {
        pendingReturnTarget?.takeIf {
            it.screen == EmberScreen.Lists || it.screen == EmberScreen.Watchlists
        }
    }
    val cardFocusRequesters = remember { mutableMapOf<String, AttachedFocusRequester>() }
    var lastOpenedCardIndex by remember { mutableStateOf(-1) }

    // Default curated chip: Continue Watching (or restored selection mode when returning from a title drill-down)
    var activeSelectionMode by remember {
        mutableStateOf(
            activeWatchlistReturnTarget?.selectionMode
                ?: if (state.continueWatchingItems.isEmpty() && state.selectedUnifiedWatchlistCards.isNotEmpty()) {
                    "personal"
                } else {
                    "curated"
                }
        )
    }
    var selectedCuratedId by remember {
        mutableStateOf(
            if (activeWatchlistReturnTarget?.selectionMode == "curated" && !activeWatchlistReturnTarget.listKey.isNullOrBlank()) {
                activeWatchlistReturnTarget.listKey
            } else {
                "continue_watching"
            }
        )
    }

    LaunchedEffect(Unit) {
        onAutoRefreshLists()
    }

    val selectedPersonalId = remember(state.selectedUnifiedWatchlistId, state.selectedSyncedWatchlistId, enabledPersonalLists, allUnifiedLists) {
        state.selectedUnifiedWatchlistId?.takeIf { id -> allUnifiedLists.any { it.id == id } }
            ?: state.selectedSyncedWatchlistId?.takeIf { id -> allUnifiedLists.any { it.id == id } }
            ?: enabledPersonalLists.firstOrNull()?.id
            ?: allUnifiedLists.firstOrNull()?.id
    }
    val selectedPersonalList = remember(allUnifiedLists, selectedPersonalId) {
        allUnifiedLists.firstOrNull { it.id == selectedPersonalId }
    }
    val selectedCuratedChip = remember(enabledCuratedChips, selectedCuratedId) {
        enabledCuratedChips.firstOrNull { it.id == selectedCuratedId } ?: enabledCuratedChips.first()
    }

    val continueWatchingByKey = remember(state.continueWatchingItems) {
        state.continueWatchingItems.associateBy { it.card.key }
    }

    val rawSelectedPersonalCards = remember(
        selectedPersonalId,
        selectedPersonalList,
        state.selectedUnifiedWatchlistId,
        state.selectedUnifiedWatchlistCards,
        state.selectedSyncedWatchlistCards,
        state.vseeListCards,
        state.homeWatchlistRails
    ) {
        when {
            state.selectedUnifiedWatchlistId == selectedPersonalId && state.selectedUnifiedWatchlistCards.isNotEmpty() ->
                state.selectedUnifiedWatchlistCards
            selectedPersonalList?.isVseeBoxList == true -> state.vseeListCards
            state.selectedSyncedWatchlistCards.isNotEmpty() -> state.selectedSyncedWatchlistCards
            else -> state.homeWatchlistRails.firstOrNull { it.watchlistId == selectedPersonalId }?.items.orEmpty()
        }
    }

    val rawSelectedCards = remember(
        activeSelectionMode,
        selectedCuratedChip,
        state.continueWatchingItems,
        state.homeWatchlistRails,
        state.selectedUnifiedWatchlistId,
        state.selectedUnifiedWatchlistCards,
        state.selectedSyncedWatchlistId,
        state.selectedSyncedWatchlistCards,
        rawSelectedPersonalCards
    ) {
        if (activeSelectionMode == "curated") {
            if (selectedCuratedChip.isContinueWatching) {
                state.continueWatchingItems.map { it.card }
            } else {
                val railCards = state.homeWatchlistRails
                    .firstOrNull { it.watchlistId == selectedCuratedChip.id }
                    ?.items.orEmpty()
                when {
                    railCards.isNotEmpty() -> railCards
                    state.selectedUnifiedWatchlistId == selectedCuratedChip.id &&
                        state.selectedUnifiedWatchlistCards.isNotEmpty() -> state.selectedUnifiedWatchlistCards
                    state.selectedSyncedWatchlistId == selectedCuratedChip.id &&
                        state.selectedSyncedWatchlistCards.isNotEmpty() -> state.selectedSyncedWatchlistCards
                    else -> emptyList()
                }
            }
        } else {
            rawSelectedPersonalCards
        }
    }

    val activeWatchlistLabel = if (activeSelectionMode == "curated") {
        selectedCuratedChip.label
    } else {
        selectedPersonalList?.cleanName ?: "Watchlist"
    }

    // Home-aligned compact filters ([Shows | Movies] synced globally + Advanced Filters including Hide CAM & global Services)
    var localFilters by remember { mutableStateOf(EmberFilters(type = activeMediaTypeKey, hideCam = state.filters.hideCam)) }
    var isAdvancedFiltersExpanded by remember { mutableStateOf(false) }
    val gridState = rememberLazyGridState()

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

    val effectiveFilters = remember(localFilters, state.filters, activeMediaTypeKey, activeSelectionMode, selectedCuratedChip) {
        val skipWatchedHide = activeSelectionMode == "curated" && selectedCuratedChip.isContinueWatching
        localFilters.copy(
            type = activeMediaTypeKey,
            hideCam = localFilters.hideCam || state.filters.hideCam,
            camFilter = localFilters.camFilter ?: state.filters.camFilter,
            services = (localFilters.services + state.filters.services).distinct(),
            sort = localFilters.sort ?: state.filters.sort,
            sortDirection = if (localFilters.sort != null) localFilters.sortDirection else state.filters.sortDirection,
            watchedFilter = if (skipWatchedHide) {
                com.example.ember.WatchedFilterMode.SHOW_WATCHED
            } else {
                state.filters.effectiveWatchedFilter
            }
        )
    }

    val filteredCards = remember(rawSelectedCards, effectiveFilters, watchedKeys, watchlistKeys, state.serviceEnrichmentByKey) {
        com.example.ember.EmberCardFilterEngine.filterAndSort(
            cards = rawSelectedCards,
            query = "",
            filters = effectiveFilters,
            watchedKeys = watchedKeys,
            watchlistedKeys = watchlistKeys,
            serviceCacheByKey = state.serviceEnrichmentByKey
        )
    }

    // Restore both selected list and card focus when returning from EmberTitleOverlay
    LaunchedEffect(activeWatchlistReturnTarget?.token, filteredCards.size, activeSelectionMode, selectedCuratedId, selectedPersonalId) {
        val target = activeWatchlistReturnTarget ?: return@LaunchedEffect
        val targetMode = target.selectionMode
        val targetListKey = target.listKey
        if (targetMode == "curated" && !targetListKey.isNullOrBlank()) {
            if (activeSelectionMode != "curated" || selectedCuratedId != targetListKey) {
                activeSelectionMode = "curated"
                selectedCuratedId = targetListKey
                return@LaunchedEffect
            }
        } else if (targetMode == "personal" && !targetListKey.isNullOrBlank()) {
            if (activeSelectionMode != "personal") {
                activeSelectionMode = "personal"
            }
            if (selectedPersonalId != targetListKey) {
                onSelectSyncedList(targetListKey)
                return@LaunchedEffect
            }
        }
        val cardKeys = filteredCards.map { it.key }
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
            requestAttachedFocusForKey(
                key = resolvedKey,
                requesters = cardFocusRequesters,
                maxFrames = 8
            )
        }
        onConsumeReturnTarget()
    }

    LaunchedEffect(activeSelectionMode, selectedCuratedChip.id, selectedPersonalId, effectiveFilters) {
        if (activeWatchlistReturnTarget != null) return@LaunchedEffect
        runCatching { gridState.scrollToItem(0) }
    }

    val personalDropdownOptions = remember(enabledPersonalLists) {
        enabledPersonalLists.map { wl ->
            TrakrDropdownOption(
                id = wl.id,
                label = wl.cleanName,
                count = wl.itemCount
            )
        }
    }
    val curatedDropdownOptions = remember(enabledCuratedChips) {
        enabledCuratedChips.map { c ->
            TrakrDropdownOption(
                id = c.id,
                label = c.label,
                count = c.count.takeIf { it > 0 },
                leadingIcon = if (c.isContinueWatching) StyleKitIcons.vectorFor(StyleKitIconToken.TRAILER) else null
            )
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(
                start = 16.dp,
                end = 16.dp,
                top = TrakrStyle.TopBarTopPadding,
                bottom = 6.dp
            )
            .testTag("ember_watchlists_screen"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 1. Top Row aligned inline with GlobalClockOverlay: Watchlists title, dropdown selectors, Manage Lists, icon-only @sync
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(TrakrStyle.TopBarHeight)
                .tvTopBarClockSafeArea()
                .focusGroup(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Watchlists",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )

            // Personal Watchlists Dropdown (grid only updates on explicit selection, never on focus)
            if (personalDropdownOptions.isNotEmpty()) {
                val personalLabel = selectedPersonalList?.let { "${it.cleanName} (${it.itemCount})" }
                    ?: "Personal Lists"
                TrakrDropdownSelector(
                    dialogTitle = "Personal Watchlists",
                    selectedLabel = personalLabel,
                    options = personalDropdownOptions,
                    selectedId = if (activeSelectionMode == "personal") selectedPersonalId else null,
                    onSelect = { chosen ->
                        activeSelectionMode = "personal"
                        onSelectSyncedList(chosen.id)
                        enabledPersonalLists.firstOrNull { it.id == chosen.id }?.vseeListId?.let {
                            onSelectList(it)
                        }
                    },
                    leadingIcon = StyleKitIcons.vectorFor(StyleKitIconToken.WATCHLISTS),
                    isHighlighted = activeSelectionMode == "personal",
                    height = TrakrStyle.TopBarControlHeight,
                    shape = TrakrStyle.PillShape,
                    triggerTestTag = "personal_watchlists_chip_row",
                    dialogTestTag = "personal_watchlists_dropdown_dialog",
                    optionTestTagPrefix = "watchlist_chip",
                    focusRequester = topMenuFocusRequester,
                    secondaryActionLabel = "Manage",
                    secondaryActionTestTag = "select_list_manage_chip",
                    onSecondaryAction = onOpenConfigureHomeWatchlists,
                    modifier = Modifier.widthIn(min = 120.dp, max = 230.dp)
                )
                if (activeSelectionMode == "personal" && selectedPersonalList?.isCombined == true) {
                    Surface(
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.20f),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)),
                        modifier = Modifier.testTag("watchlists_active_combined_badge")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            StyleKitIcon(
                                token = StyleKitIconToken.LAYERS,
                                contentDescription = "Combined Watchlist",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = "Combined",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            // Curated Watchlists Dropdown (grid only updates on explicit selection, never on focus)
            if (curatedDropdownOptions.isNotEmpty()) {
                val curatedLabel = if (selectedCuratedChip.count > 0) {
                    "${selectedCuratedChip.label} (${selectedCuratedChip.count})"
                } else {
                    selectedCuratedChip.label
                }
                TrakrDropdownSelector(
                    dialogTitle = "Curated Lists",
                    selectedLabel = curatedLabel,
                    options = curatedDropdownOptions,
                    selectedId = if (activeSelectionMode == "curated") selectedCuratedChip.id else null,
                    onSelect = { chosen ->
                        activeSelectionMode = "curated"
                        selectedCuratedId = chosen.id
                        if (chosen.id == HomeRailConfigItem.BUILTIN_SEASONAL_PICKS) {
                            onSelectSyncedList(chosen.id)
                        }
                    },
                    leadingIcon = if (selectedCuratedChip.isContinueWatching) StyleKitIcons.vectorFor(StyleKitIconToken.TRAILER) else null,
                    isHighlighted = activeSelectionMode == "curated",
                    height = TrakrStyle.TopBarControlHeight,
                    shape = TrakrStyle.PillShape,
                    triggerTestTag = "curated_watchlists_chip_row",
                    dialogTestTag = "curated_watchlists_dropdown_dialog",
                    optionTestTagPrefix = "watchlist_curated_chip",
                    secondaryActionLabel = "Manage",
                    secondaryActionTestTag = "select_list_manage_chip",
                    onSecondaryAction = onOpenConfigureHomeWatchlists,
                    modifier = Modifier.widthIn(min = 120.dp, max = 230.dp)
                )
            }

            Spacer(Modifier.weight(1f))
            val headerBtnShape = TrakrStyle.PillShape
            Button(
                onClick = onOpenManageLists,
                shape = headerBtnShape,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                modifier = Modifier
                    .height(TrakrStyle.TopBarControlHeight)
                    .tvSelectionOutline(shape = headerBtnShape, focusScale = 1.0f)
                    .testTag("watchlists_manage_lists_button")
            ) {
                TrakrStyleIcon(
                    token = TrakrIconToken.MANAGE_LISTS,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = "Manage Lists",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false
                )
            }
            // Icon-only @sync chip
            TrakrIconOnlyChip(
                iconToken = TrakrIconToken.SYNC,
                contentDescription = "Sync",
                onClick = {
                    onSyncCloudNow()
                    onRefresh()
                },
                enabled = !state.isCloudSyncing,
                isLoading = state.isCloudSyncing,
                contentColor = MaterialTheme.colorScheme.primary,
                testTag = "watchlists_sync_now_button"
            )
        }
        }

        // 4. Compact Media Filter Bar ([Shows | Movies] synced globally)
        EmberBasicAndAdvancedFilterBar(
            filters = localFilters.copy(type = activeMediaTypeKey),
            facets = state.facets,
            isAdvancedExpanded = isAdvancedFiltersExpanded,
            onToggleAdvanced = {
                if (onOpenTraktFilters != null) onOpenTraktFilters()
                else isAdvancedFiltersExpanded = !isAdvancedFiltersExpanded
            },
            onUpdateFilters = { transform ->
                val next = transform(localFilters.copy(type = activeMediaTypeKey))
                val nextType = if (next.type.equals("movie", ignoreCase = true) || next.type.equals("movies", ignoreCase = true)) {
                    "movie"
                } else {
                    "show"
                }
                localFilters = next.copy(type = nextType)
                if (nextType != activeMediaTypeKey) {
                    onSelectGlobalMediaType(nextType)
                }
            },
            onResetFilters = { localFilters = EmberFilters(type = activeMediaTypeKey) },
            showSliderButton = !hasParentFiltersButton
        )

        if (activeSelectionMode == "personal" && selectedPersonalList?.isCombined == true) {
            val memberNames = remember(selectedPersonalList, allUnifiedLists) {
                val byId = allUnifiedLists.associateBy { it.id }
                selectedPersonalList.memberListIds.mapNotNull { byId[it]?.cleanName }
            }
            val defaultSourceName = remember(selectedPersonalList, allUnifiedLists) {
                val defaultId = selectedPersonalList.defaultSourceListId
                allUnifiedLists.firstOrNull { it.id == defaultId }?.cleanName
            }
            val summaryText = buildString {
                if (memberNames.isNotEmpty()) {
                    append("Combined from: ")
                    append(memberNames.joinToString(" + "))
                } else {
                    append("Combined watchlist (${selectedPersonalList.memberListIds.size} lists)")
                }
                if (!defaultSourceName.isNullOrBlank()) {
                    append(" • Default source: $defaultSourceName")
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp)
                    .testTag("watchlists_combined_membership_banner"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StyleKitIcon(
                    token = StyleKitIconToken.LAYERS,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = summaryText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // 5. Watchlist Poster Grid
        when {
            activeSelectionMode == "personal" && enabledPersonalLists.isEmpty() && allUnifiedLists.isEmpty() -> {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "No personal watchlists yet",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Use Manage Lists above to create a new list or import watchlists from Trakt, IMDb, Letterboxd, Watch on vSeeBox, or CSV/JSON.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            state.isVseeListLoading && filteredCards.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            }

            filteredCards.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (rawSelectedCards.isEmpty()) {
                            "\"$activeWatchlistLabel\" has no titles yet. Long-press OK on any show or movie to add it to a watchlist."
                        } else {
                            "No titles in \"$activeWatchlistLabel\" match the active filters."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            else -> {
                val posterScale = LocalPosterScale.current
                val isContinueWatchingActive = activeSelectionMode == "curated" && selectedCuratedChip.isContinueWatching
                val activeListKey = if (activeSelectionMode == "curated") {
                    selectedCuratedChip.id
                } else {
                    selectedPersonalId ?: "personal"
                }
                val preparedWatchlistItems = remember(
                    filteredCards,
                    activeListKey,
                    isContinueWatchingActive,
                    continueWatchingByKey,
                    state.unwatchedEpisodeCounts,
                    state.movieProgressMap,
                    watchedKeys,
                    watchlistKeys,
                    activeSelectionMode
                ) {
                    filteredCards.mapIndexed { idx, card ->
                        val mediaKey = card.toProgressMediaKey()
                        val cwItem = if (isContinueWatchingActive) continueWatchingByKey[card.key] else null
                        PreparedWatchlistPosterItem(
                            index = idx,
                            gridKey = "${activeListKey}_${card.key}",
                            card = card,
                            badgeText = cwItem?.badgeText,
                            subtitleOverride = cwItem?.subtitle,
                            unwatchedCount = state.unwatchedEpisodeCounts[mediaKey] ?: (cwItem?.unwatchedCount ?: 0),
                            progressFraction = maxOf(
                                cwItem?.progressFraction ?: 0f,
                                state.movieProgressMap[mediaKey] ?: 0f
                            ),
                            isWatched = !isContinueWatchingActive && (mediaKey in watchedKeys || card.key in watchedKeys),
                            isInWatchlist = activeSelectionMode == "personal" || mediaKey in watchlistKeys || card.key in watchlistKeys
                        )
                    }
                }
                var visibleItemCap by remember(activeSelectionMode, activeListKey, activeMediaTypeKey, effectiveFilters) {
                    androidx.compose.runtime.mutableIntStateOf(
                        com.example.data.repository.CatalogPaginationManager.DEFAULT_INITIAL_SIZE
                    )
                }
                var pendingPostLoadFocusIndex by remember(activeSelectionMode, activeListKey, activeMediaTypeKey, effectiveFilters) {
                    mutableStateOf<Int?>(null)
                }
                val displayedWatchlistItems = remember(preparedWatchlistItems, visibleItemCap) {
                    if (preparedWatchlistItems.size > visibleItemCap) {
                        preparedWatchlistItems.take(visibleItemCap)
                    } else {
                        preparedWatchlistItems
                    }
                }
                LaunchedEffect(pendingPostLoadFocusIndex, displayedWatchlistItems.size) {
                    val targetIndex = pendingPostLoadFocusIndex ?: return@LaunchedEffect
                    if (targetIndex < 0 || targetIndex >= displayedWatchlistItems.size) return@LaunchedEffect
                    val liveCols = detectLazyGridColumns(gridState, fallbackColumns = 6)
                    val rowStart = computeRowStartIndexForPinning(targetIndex, liveCols)
                    runCatching { gridState.scrollToItem(rowStart) }
                    val targetKey = displayedWatchlistItems[targetIndex].card.key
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
                        legacyBaseDp = 72.dp,
                        posterScale = posterScale,
                        maxColumns = UiScalingConfig.MAX_GRID_COLUMNS
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(start = 4.dp, end = 4.dp, top = 6.dp, bottom = 140.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .tvLongPressUpToMenu(targetFocusRequester = topMenuFocusRequester)
                        .testTag("unified_watchlists_grid")
                ) {
                    items(displayedWatchlistItems, key = { it.gridKey }) { prepared ->
                        val card = prepared.card
                        val cardRequester = remember(card.key) {
                            cardFocusRequesters.getOrPut(card.key) { AttachedFocusRequester() }
                        }
                        EmberPosterCard(
                            card = card,
                            modifier = Modifier.attachSafeFocusRequester(cardRequester),
                            badgeText = prepared.badgeText,
                            subtitleOverride = prepared.subtitleOverride,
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
                                when {
                                    onOpenTitleFromWatchlistWithIndex != null ->
                                        onOpenTitleFromWatchlistWithIndex(activeSelectionMode, activeListKey, prepared.index, card)
                                    onOpenTitleFromWatchlist != null ->
                                        onOpenTitleFromWatchlist(activeSelectionMode, activeListKey, card)
                                    else -> onOpenTitle(card)
                                }
                            },
                            onLongPress = {
                                lastOpenedCardIndex = prepared.index
                                if (onLongPressCardWithContext != null) {
                                    onLongPressCardWithContext(activeSelectionMode, activeListKey, prepared.index, card)
                                } else {
                                    onLongPressCard(card)
                                }
                            }
                        )
                    }
                    if (preparedWatchlistItems.size > displayedWatchlistItems.size) {
                        item(
                            key = "watchlists_load_more_footer_$activeListKey",
                            span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }
                        ) {
                            val liveCols = detectLazyGridColumns(gridState, fallbackColumns = 6)
                            val stepCount = com.example.data.repository.CatalogPaginationManager.computeLoadMoreIncrement(
                                currentCount = displayedWatchlistItems.size,
                                columns = liveCols
                            )
                            TvLoadMoreChipFooter(
                                loadedCount = displayedWatchlistItems.size,
                                totalCount = preparedWatchlistItems.size,
                                isLoading = false,
                                incrementCount = stepCount,
                                onLoadMore = {
                                    val prevCount = displayedWatchlistItems.size
                                    pendingPostLoadFocusIndex = prevCount
                                    visibleItemCap = com.example.data.repository.CatalogPaginationManager
                                        .computeNextRowAlignedCount(prevCount, liveCols)
                                },
                                testTag = "watchlists_load_more"
                            )
                        }
                    }
                }
            }
        }
    }
}

private data class PreparedWatchlistPosterItem(
    val index: Int,
    val gridKey: String,
    val card: EmberCard,
    val badgeText: String?,
    val subtitleOverride: String?,
    val unwatchedCount: Int,
    val progressFraction: Float,
    val isWatched: Boolean,
    val isInWatchlist: Boolean
)
