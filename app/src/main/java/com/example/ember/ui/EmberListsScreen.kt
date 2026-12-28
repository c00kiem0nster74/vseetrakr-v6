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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import com.example.ui.theme.TrakrIconOnlyChip
import com.example.ui.theme.TrakrStyle
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.DashboardCustomize
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.lazy.rememberLazyListState
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ember.DrillDownReturnTarget
import com.example.ember.EmberCard
import com.example.ember.EmberUiState
import com.example.ember.HomeRailConfigItem
import com.example.ember.SmartFilterList
import com.example.ember.TraktUpNextCard
import com.example.model.CalendarEntry
import com.example.ui.components.TvSelectableChip
import com.example.ui.components.attachMainPaneEntryFocus
import com.example.ui.components.safeRequestFocus
import com.example.ui.components.safeRequestFocusAfterFrame
import com.example.ui.components.tvSelectionOutline

/**
 * Combined `Lists` destination unifying Unified Watchlists, Calendar,
 * Nabo-style Home Screen Rails configuration, and optional Trakt.tv Hub.
 */
@Composable
fun EmberListsScreen(
    state: EmberUiState,
    selectedSection: String,
    onSelectSection: (String) -> Unit,
    // Trakt callbacks
    onConnectTrakt: () -> Unit,
    onCancelPairing: () -> Unit,
    onOpenSettings: () -> Unit,
    onRefreshTrakt: () -> Unit,
    onSelectTraktTab: (String) -> Unit,
    onOpenUpNext: (TraktUpNextCard) -> Unit,
    onMarkUpNextWatched: (TraktUpNextCard) -> Unit,
    onOpenCalendarEntry: (CalendarEntry) -> Unit,
    onOpenTraktCard: (EmberCard, Int) -> Unit,
    // Watchlists callbacks
    onOpenVseeSignIn: () -> Unit,
    onSelectVseeList: (Int) -> Unit,
    onCreateVseeList: (String) -> Unit,
    onRefreshVsee: () -> Unit,
    onOpenTitle: (EmberCard) -> Unit,
    onSelectSyncedList: (String) -> Unit,
    onCreateLocalList: (String) -> Unit,
    onToggleWatchlistOnHome: (String, Boolean) -> Unit,
    onMoveHomeWatchlistRail: (String, Boolean) -> Unit,
    onOpenImportOverlay: () -> Unit,
    onSignInGoogle: (Context) -> Unit,
    onSyncCloudNow: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenDiscover: () -> Unit = {},
    onOpenManageLists: () -> Unit = onOpenImportOverlay,
    onOpenBuiltinRail: (String) -> Unit = {},
    onResetHomeRails: () -> Unit = {},
    onOpenTraktFilters: (() -> Unit)? = null,
    onSelectSmartList: (String) -> Unit = {},
    onApplySmartListToHome: (SmartFilterList) -> Unit = {},
    onToggleSmartListOnHome: (String, Boolean) -> Unit = { _, _ -> },
    onEditSmartList: (SmartFilterList) -> Unit = {},
    onDeleteSmartList: (String) -> Unit = {},
    onPreviousCalendarWeek: (() -> Unit)? = null,
    onTodayCalendarWeek: (() -> Unit)? = null,
    onNextCalendarWeek: (() -> Unit)? = null,
    onRefreshCalendarWeek: (() -> Unit)? = null,
    onCalendarViewModeChange: ((String) -> Unit)? = null,
    onCalendarMediaTypeChange: ((String) -> Unit)? = null,
    onCalendarShowWatchedChange: ((Boolean) -> Unit)? = null,
    onCalendarCycleWatchedFilter: (() -> Unit)? = null,
    onCalendarToggleWatchlistFilter: (() -> Unit)? = null,
    onCalendarApplyWatchlistSelection: ((Set<String>) -> Unit)? = null,
    onCalendarPremieresFinalesChange: ((Boolean) -> Unit)? = null,
    onFocusCalendarEntry: ((CalendarEntry) -> Unit)? = null,
    onToggleCalendarEntryWatched: ((CalendarEntry) -> Unit)? = null,
    onWatchCalendarHeatVod: ((CalendarEntry) -> Unit)? = null,
    onWatchCalendarVodUltra: ((CalendarEntry) -> Unit)? = null,
    onOpenPersonProfile: ((Int, String, String?) -> Unit)? = null,
    onLongPressCard: (EmberCard) -> Unit = {},
    onLongPressCardWithContext: ((screen: com.example.ember.EmberScreen, listKey: String?, selectionMode: String?, itemIndex: Int, card: EmberCard) -> Unit)? = null,
    onOpenTitleFromWatchlist: ((selectionMode: String, listKey: String, card: EmberCard) -> Unit)? = null,
    onOpenTitleFromWatchlistWithIndex: ((selectionMode: String, listKey: String, itemIndex: Int, card: EmberCard) -> Unit)? = null,
    onOpenTitleFromSmartListWithIndex: ((smartListId: String, itemIndex: Int, card: EmberCard) -> Unit)? = null,
    pendingReturnTarget: DrillDownReturnTarget? = state.pendingDrillDownReturn,
    onConsumeReturnTarget: () -> Unit = {},
    onAutoRefreshLists: () -> Unit = {},
    onSelectGlobalMediaType: (String?) -> Unit = {}
) {
    val unifiedWatchlistCount = remember(state.unifiedWatchlists, state.syncedWatchlists, state.vseeLists) {
        if (state.unifiedWatchlists.isNotEmpty()) state.unifiedWatchlists.size
        else state.syncedWatchlists.size + state.vseeLists.size
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("ember_lists_screen")
    ) {
        // Unified Lists Section Switcher Bar (padded end=172.dp for top-right Clock/Date overlay)
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = 16.dp,
                    top = TrakrStyle.TopBarTopPadding,
                    bottom = 2.dp
                )
                .tvTopBarClockSafeArea()
                .height(TrakrStyle.TopBarHeight)
                .focusGroup(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val sectionChipShape = RoundedCornerShape(10.dp)
            TvSelectableChip(
                label = "Watchlists ($unifiedWatchlistCount)",
                selected = selectedSection == "watchlists",
                onClick = { onSelectSection("watchlists") },
                shape = sectionChipShape,
                minHeight = 34.dp,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Bookmarks,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp)
                    )
                },
                modifier = Modifier
                    .attachMainPaneEntryFocus()
                    .testTag("lists_section_watchlists")
            )
            TvSelectableChip(
                label = if (state.smartLists.isNotEmpty()) "Smart Lists (${state.smartLists.size})"
                else "Smart Lists",
                selected = selectedSection == "smart_lists",
                onClick = { onSelectSection("smart_lists") },
                shape = sectionChipShape,
                minHeight = 34.dp,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp)
                    )
                },
                modifier = Modifier.testTag("lists_section_smart_lists")
            )
            if (state.showTraktHub) {
                TvSelectableChip(
                    label = if (state.isTraktConnected) "Trakt.tv" else "Trakt.tv (Connect)",
                    selected = selectedSection == "trakt",
                    onClick = { onSelectSection("trakt") },
                    shape = sectionChipShape,
                    minHeight = 34.dp,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Sync,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp)
                        )
                    },
                    modifier = Modifier.testTag("lists_section_trakt")
                )
            }
            val showListsHeaderFilters = onOpenTraktFilters != null &&
                (selectedSection == "watchlists" || selectedSection == "smart_lists")
            if (selectedSection == "smart_lists") {
                Spacer(Modifier.weight(1f))
                MediaTypeSegmentedPills(
                    selectedType = state.activeMediaTypeKey,
                    onSelectType = onSelectGlobalMediaType
                )
                if (showListsHeaderFilters) {
                    val activeFilterCount = state.filters.activeFilterCount
                    TrakrIconOnlyChip(
                        icon = Icons.Default.Tune,
                        contentDescription = "Open Filters",
                        onClick = onOpenTraktFilters,
                        badgeCount = activeFilterCount,
                        badgeTestTag = "lists_filter_count_badge",
                        isActive = activeFilterCount > 0,
                        testTag = "lists_open_filters_button"
                    )
                }
            } else if (showListsHeaderFilters) {
                Spacer(Modifier.weight(1f))
                val activeFilterCount = state.filters.activeFilterCount
                TrakrIconOnlyChip(
                    icon = Icons.Default.Tune,
                    contentDescription = "Open Filters",
                    onClick = onOpenTraktFilters,
                    badgeCount = activeFilterCount,
                    badgeTestTag = "lists_filter_count_badge",
                    isActive = activeFilterCount > 0,
                    testTag = "lists_open_filters_button"
                )
            }
        }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (selectedSection) {
                "trakt" -> if (state.showTraktHub) {
                    EmberTraktScreen(
                        state = state,
                        onConnectTrakt = onConnectTrakt,
                        onCancelPairing = onCancelPairing,
                        onOpenSettings = onOpenSettings,
                        onRefreshTrakt = onRefreshTrakt,
                        onSelectTab = onSelectTraktTab,
                        onOpenUpNext = onOpenUpNext,
                        onMarkUpNextWatched = onMarkUpNextWatched,
                        onOpenCalendarEntry = onOpenCalendarEntry,
                        onOpenCard = onOpenTraktCard,
                        onPreviousCalendarWeek = onPreviousCalendarWeek,
                        onTodayCalendarWeek = onTodayCalendarWeek,
                        onNextCalendarWeek = onNextCalendarWeek,
                        onCalendarViewModeChange = onCalendarViewModeChange,
                        onCalendarMediaTypeChange = onCalendarMediaTypeChange,
                        onCalendarShowWatchedChange = onCalendarShowWatchedChange,
                        onCalendarCycleWatchedFilter = onCalendarCycleWatchedFilter,
                        onCalendarToggleWatchlistFilter = onCalendarToggleWatchlistFilter,
                        onCalendarApplyWatchlistSelection = onCalendarApplyWatchlistSelection,
                        onCalendarPremieresFinalesChange = onCalendarPremieresFinalesChange,
                        onOpenTraktFilters = onOpenTraktFilters,
                        onFocusCalendarEntry = onFocusCalendarEntry,
                        onToggleCalendarEntryWatched = onToggleCalendarEntryWatched,
                        onWatchCalendarHeatVod = onWatchCalendarHeatVod,
                        onWatchCalendarVodUltra = onWatchCalendarVodUltra,
                        onOpenPersonProfile = onOpenPersonProfile,
                        onLongPressCard = onLongPressCard
                    )
                } else {
                    EmberWatchlistsScreen(
                        state = state,
                        onOpenVseeSignIn = onOpenVseeSignIn,
                        onSelectList = onSelectVseeList,
                        onCreateList = onCreateVseeList,
                        onRefresh = onRefreshVsee,
                        onOpenTitle = onOpenTitle,
                        onSelectSyncedList = onSelectSyncedList,
                        onCreateLocalList = onCreateLocalList,
                        onToggleWatchlistOnHome = onToggleWatchlistOnHome,
                        onOpenImportOverlay = onOpenImportOverlay,
                        onOpenManageLists = onOpenManageLists,
                        onSignInGoogle = onSignInGoogle,
                        onSyncCloudNow = onSyncCloudNow,
                        onOpenTraktFilters = onOpenTraktFilters,
                        hasParentFiltersButton = onOpenTraktFilters != null,
                        onLongPressCard = onLongPressCard,
                        onLongPressCardWithContext = onLongPressCardWithContext?.let { cb ->
                            { mode, listKey, itemIdx, card ->
                                cb(com.example.ember.EmberScreen.Watchlists, listKey, mode, itemIdx, card)
                            }
                        },
                        onOpenTitleFromWatchlist = onOpenTitleFromWatchlist,
                        onOpenTitleFromWatchlistWithIndex = onOpenTitleFromWatchlistWithIndex,
                        pendingReturnTarget = pendingReturnTarget,
                        onConsumeReturnTarget = onConsumeReturnTarget,
                        onAutoRefreshLists = onAutoRefreshLists,
                        onSelectGlobalMediaType = onSelectGlobalMediaType
                    )
                }
                "smart_lists" -> EmberSmartListsSection(
                    state = state,
                    onSelectSmartList = onSelectSmartList,
                    onApplySmartListToHome = onApplySmartListToHome,
                    onEditSmartList = onEditSmartList,
                    onDeleteSmartList = onDeleteSmartList,
                    onOpenTraktFilters = { onOpenTraktFilters?.invoke() },
                    onOpenTitle = onOpenTitle,
                    onOpenTitleWithIndex = onOpenTitleFromSmartListWithIndex,
                    onLongPressCard = onLongPressCard,
                    onLongPressCardWithContext = onLongPressCardWithContext?.let { cb ->
                        { listKey, itemIdx, card ->
                            cb(com.example.ember.EmberScreen.Lists, listKey, "smart_lists", itemIdx, card)
                        }
                    },
                    pendingReturnTarget = pendingReturnTarget,
                    onConsumeReturnTarget = onConsumeReturnTarget,
                    onToggleSmartListOnHome = onToggleSmartListOnHome
                )
                else -> EmberWatchlistsScreen(
                    state = state,
                    onOpenVseeSignIn = onOpenVseeSignIn,
                    onSelectList = onSelectVseeList,
                    onCreateList = onCreateVseeList,
                    onRefresh = onRefreshVsee,
                    onOpenTitle = onOpenTitle,
                    onSelectSyncedList = onSelectSyncedList,
                    onCreateLocalList = onCreateLocalList,
                    onToggleWatchlistOnHome = onToggleWatchlistOnHome,
                    onOpenImportOverlay = onOpenImportOverlay,
                    onOpenManageLists = onOpenManageLists,
                    onSignInGoogle = onSignInGoogle,
                    onSyncCloudNow = onSyncCloudNow,
                    onOpenTraktFilters = onOpenTraktFilters,
                    hasParentFiltersButton = onOpenTraktFilters != null,
                    onLongPressCard = onLongPressCard,
                    onLongPressCardWithContext = onLongPressCardWithContext?.let { cb ->
                        { mode, listKey, itemIdx, card ->
                            cb(com.example.ember.EmberScreen.Watchlists, listKey, mode, itemIdx, card)
                        }
                    },
                    onOpenTitleFromWatchlist = onOpenTitleFromWatchlist,
                    onOpenTitleFromWatchlistWithIndex = onOpenTitleFromWatchlistWithIndex,
                    pendingReturnTarget = pendingReturnTarget,
                    onConsumeReturnTarget = onConsumeReturnTarget,
                    onAutoRefreshLists = onAutoRefreshLists,
                    onSelectGlobalMediaType = onSelectGlobalMediaType
                )
            }
        }
    }
}

@Composable
internal fun EmberHomeRailsManagerSection(
    state: EmberUiState,
    onToggleWatchlistOnHome: (String, Boolean) -> Unit,
    onMoveHomeWatchlistRail: (String, Boolean) -> Unit,
    onOpenManageLists: () -> Unit,
    onOpenBuiltinRail: (String) -> Unit,
    onResetHomeRails: () -> Unit = {},
    embeddedInSettings: Boolean = false,
    onToggleSmartListOnHome: (String, Boolean) -> Unit = { _, _ -> },
    defaultStartupWatchlistId: String = state.defaultStartupWatchlistId,
    onSetDefaultStartupWatchlist: (String?) -> Unit = {}
) {
    val resolvedConfigs = remember(state.homeRailConfigs, state.syncedWatchlists) {
        val raw = if (state.homeRailConfigs.isNotEmpty()) {
            state.homeRailConfigs
        } else {
            buildList {
                state.syncedWatchlists.forEachIndexed { idx, wl ->
                    add(
                        HomeRailConfigItem(
                            railId = wl.watchlistId,
                            name = wl.name,
                            source = wl.source,
                            sourceLabel = wl.source.uppercase(),
                            itemCount = wl.itemCount,
                            isVipList = wl.isVipList,
                            isEnabled = wl.showOnHome,
                            sortOrder = idx
                        )
                    )
                }
                HomeRailConfigItem.ALL_BUILTIN_SPECS.forEach { spec ->
                    add(
                        HomeRailConfigItem(
                            railId = spec.railId,
                            name = spec.title,
                            source = "curated",
                            sourceLabel = spec.sourceLabel,
                            itemCount = 0,
                            isEnabled = spec.isDefaultEnabled,
                            sortOrder = size,
                            isBuiltinCurated = true
                        )
                    )
                }
            }
        }
        raw.filter { HomeRailConfigItem.isHomeEligibleRailId(it.railId) }
    }
    val enabledRails = remember(resolvedConfigs) { resolvedConfigs.filter { it.isEnabled } }
    val availableRails = remember(resolvedConfigs) { resolvedConfigs.filter { !it.isEnabled } }
    val availableSourceGroups = remember(availableRails) {
        groupAvailableWatchlistsBySource(availableRails)
    }
    var activeAvailableSourceKey by remember { mutableStateOf<String?>(null) }
    val effectiveDefaultStartupId = remember(defaultStartupWatchlistId, enabledRails) {
        val clean = defaultStartupWatchlistId.trim()
        if (clean.isNotEmpty() && enabledRails.any { it.railId == clean }) clean else ""
    }

    // Strict D-pad focus lock across rail reordering, disabling & vertical navigation
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val controlRequesters = remember { mutableMapOf<String, FocusRequester>() }
    var pendingFocusKey by remember { mutableStateOf<String?>(null) }
    var pendingScrollRailId by remember { mutableStateOf<String?>(null) }
    var pendingScrollToTop by remember { mutableStateOf(false) }
    var pendingBeforeSignature by remember { mutableStateOf<String?>(null) }
    var pendingFocusTick by remember { mutableIntStateOf(0) }
    val enabledOrderSignature = remember(enabledRails) { enabledRails.joinToString(",") { it.railId } }
    val availableOrderSignature = remember(availableRails) { availableRails.joinToString(",") { it.railId } }
    val combinedOrderSignature = "$enabledOrderSignature|$availableOrderSignature"

    fun isLazyIndexComfortablyVisible(lazyIndex: Int): Boolean {
        val layoutInfo = listState.layoutInfo
        val itemInfo = layoutInfo.visibleItemsInfo.firstOrNull { it.index == lazyIndex } ?: return false
        return itemInfo.offset >= layoutInfo.viewportStartOffset &&
            (itemInfo.offset + itemInfo.size) <= layoutInfo.viewportEndOffset
    }

    LaunchedEffect(combinedOrderSignature, pendingFocusTick) {
        val targetKey = pendingFocusKey ?: return@LaunchedEffect
        val beforeSig = pendingBeforeSignature
        // Wait for async ViewModel/DataStore mutation to commit the reordered/toggled list before focusing
        if (beforeSig != null && combinedOrderSignature == beforeSig) {
            return@LaunchedEffect
        }
        if (!embeddedInSettings) {
            val railIdToScroll = pendingScrollRailId
            val shouldScrollTop = pendingScrollToTop
            if (shouldScrollTop) {
                if (!isLazyIndexComfortablyVisible(2)) {
                    runCatching { listState.scrollToItem(0) }
                }
            } else if (railIdToScroll != null) {
                val enabledIdx = enabledRails.indexOfFirst { it.railId == railIdToScroll }
                val availableIdx = availableRails.indexOfFirst { it.railId == railIdToScroll }
                val lazyIndex = when {
                    enabledIdx >= 0 -> 2 + enabledIdx
                    availableIdx >= 0 -> 2 + (if (enabledRails.isEmpty()) 1 else enabledRails.size) + 1 + availableIdx
                    else -> -1
                }
                if (lazyIndex >= 0 && !isLazyIndexComfortablyVisible(lazyIndex)) {
                    runCatching { listState.scrollToItem((lazyIndex - 1).coerceAtLeast(0)) }
                }
            }
        }
        // Let layout finish positioning the moved/updated rows before requesting focus
        controlRequesters[targetKey].safeRequestFocusAfterFrame(retryNextFrame = true)
        pendingFocusKey = null
        pendingScrollRailId = null
        pendingScrollToTop = false
        pendingBeforeSignature = null
    }

    fun requestRowFocus(targetKey: String, listIndex: Int, fallbackKey: String? = null) {
        scope.launch {
            if (!isLazyIndexComfortablyVisible(listIndex)) {
                runCatching { listState.animateScrollToItem((listIndex - 1).coerceAtLeast(0)) }
                withFrameNanos { }
            }
            val primaryRequester = controlRequesters[targetKey]
            val resolvedKey = if (primaryRequester != null) targetKey else (fallbackKey ?: targetKey)
            val focused = controlRequesters[resolvedKey].safeRequestFocus()
            if (!focused) {
                runCatching { listState.scrollToItem((listIndex - 1).coerceAtLeast(0)) }
                controlRequesters[resolvedKey].safeRequestFocusAfterFrame(retryNextFrame = true)
            }
        }
    }

    Column(
        modifier = Modifier
            .then(if (embeddedInSettings) Modifier.fillMaxWidth() else Modifier.fillMaxSize())
            .padding(horizontal = if (embeddedInSettings) 0.dp else 20.dp, vertical = if (embeddedInSettings) 4.dp else 10.dp)
            .testTag("lists_home_rails_section"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Home Screen Watchlists",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Toggle curated and personal watchlists ON/OFF and reorder them below Continue Watching.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(12.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onResetHomeRails,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .heightIn(min = 42.dp)
                        .tvSelectionOutline(shape = RoundedCornerShape(22.dp))
                        .testTag("home_rails_reset_defaults_button")
                ) {
                    Text("Reset Watchlists")
                }
                Button(
                    onClick = onOpenManageLists,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier
                        .heightIn(min = 42.dp)
                        .tvSelectionOutline(shape = RoundedCornerShape(22.dp))
                        .testTag("home_rails_manage_lists_button")
                ) {
                    Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Manage Lists")
                }
            }
        }

        if (embeddedInSettings) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("home_rail_pinned_continue_watching")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.primary,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = "#1",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                        Icon(
                            imageVector = Icons.Default.PlayCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Continue Watching",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                                if (effectiveDefaultStartupId.isEmpty()) {
                                    Surface(
                                        color = Color(0xFF34D399).copy(alpha = 0.2f),
                                        shape = RoundedCornerShape(6.dp),
                                        border = BorderStroke(1.dp, Color(0xFF34D399).copy(alpha = 0.65f)),
                                        modifier = Modifier.testTag("rail_default_badge_continue_watching")
                                    ) {
                                        Text(
                                            text = "DEFAULT",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFF34D399),
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            Text(
                                text = "Always pinned first below the focused hero banner • Fallback startup watchlist",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (effectiveDefaultStartupId.isNotEmpty()) {
                            OutlinedButton(
                                onClick = { onSetDefaultStartupWatchlist(null) },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier
                                    .heightIn(min = 36.dp)
                                    .tvSelectionOutline(shape = RoundedCornerShape(18.dp))
                                    .testTag("rail_set_default_continue_watching")
                            ) {
                                Text(
                                    text = "Set Default",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
                Text(
                    text = "Enabled on Home Screen (${enabledRails.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(top = 6.dp)
                )
                enabledRails.forEachIndexed { idx, rail ->
                    androidx.compose.runtime.key("embedded_enabled_${rail.railId}") {
                        val upKey = "up_${rail.railId}"
                        val downKey = "down_${rail.railId}"
                        val switchKey = "switch_${rail.railId}"
                        val exploreKey = "explore_${rail.railId}"
                        val defaultKey = "default_${rail.railId}"
                        val upRequester = remember(upKey) { controlRequesters.getOrPut(upKey) { FocusRequester() } }
                        val downRequester = remember(downKey) { controlRequesters.getOrPut(downKey) { FocusRequester() } }
                        val switchRequester = remember(switchKey) { controlRequesters.getOrPut(switchKey) { FocusRequester() } }
                        val exploreRequester = remember(exploreKey) { controlRequesters.getOrPut(exploreKey) { FocusRequester() } }
                        val defaultRequester = remember(defaultKey) { controlRequesters.getOrPut(defaultKey) { FocusRequester() } }
                        val isDefault = rail.railId == effectiveDefaultStartupId

                        HomeRailConfigRow(
                            rail = rail,
                            rankNumber = idx + 2,
                            canMoveUp = idx > 0,
                            canMoveDown = idx < enabledRails.lastIndex,
                            upFocusRequester = upRequester,
                            downFocusRequester = downRequester,
                            switchFocusRequester = switchRequester,
                            exploreFocusRequester = exploreRequester,
                            defaultFocusRequester = defaultRequester,
                            isDefaultStartup = isDefault,
                            onSetDefaultStartup = {
                                onSetDefaultStartupWatchlist(if (isDefault) null else rail.railId)
                            },
                            onMoveUp = {
                                if (idx > 0) {
                                    pendingFocusKey = upKey
                                    pendingScrollRailId = rail.railId
                                    pendingScrollToTop = false
                                    pendingBeforeSignature = combinedOrderSignature
                                    pendingFocusTick++
                                    onMoveHomeWatchlistRail(rail.railId, true)
                                }
                            },
                            onMoveDown = {
                                if (idx < enabledRails.lastIndex) {
                                    pendingFocusKey = downKey
                                    pendingScrollRailId = rail.railId
                                    pendingScrollToTop = false
                                    pendingBeforeSignature = combinedOrderSignature
                                    pendingFocusTick++
                                    onMoveHomeWatchlistRail(rail.railId, false)
                                }
                            },
                            onToggle = { enabled ->
                                if (!enabled) {
                                    val topRemainingEnabled = enabledRails.firstOrNull { it.railId != rail.railId }
                                    pendingFocusKey = topRemainingEnabled?.let { "switch_${it.railId}" } ?: switchKey
                                    pendingScrollRailId = topRemainingEnabled?.railId ?: rail.railId
                                } else {
                                    pendingFocusKey = switchKey
                                    pendingScrollRailId = rail.railId
                                }
                                pendingScrollToTop = false
                                pendingBeforeSignature = combinedOrderSignature
                                pendingFocusTick++
                                onToggleWatchlistOnHome(rail.railId, enabled)
                            },
                            onOpenBuiltin = if (rail.isBuiltinCurated || HomeRailConfigItem.isBuiltinRailId(rail.railId)) {
                                { onOpenBuiltinRail(rail.railId) }
                            } else null
                        )
                    }
                }
                if (availableSourceGroups.isNotEmpty()) {
                    Text(
                        text = "Available Watchlists by Source (${availableRails.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                    availableSourceGroups.forEach { group ->
                        AvailableSourceGroupCard(
                            group = group,
                            onClick = { activeAvailableSourceKey = group.sourceKey }
                        )
                    }
                }
                if (state.smartLists.isNotEmpty()) {
                    Text(
                        text = "Smart Lists (${state.smartLists.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                    state.smartLists.forEach { smartList ->
                        val smartConfig = HomeRailConfigItem(
                            railId = smartList.homeRailId,
                            name = smartList.name,
                            source = "smart_list",
                            sourceLabel = "SMART LIST",
                            itemCount = 0,
                            isEnabled = smartList.showOnHome,
                            sortOrder = 0
                        )
                        HomeRailConfigRow(
                            rail = smartConfig,
                            rankNumber = null,
                            canMoveUp = false,
                            canMoveDown = false,
                            upFocusRequester = null,
                            downFocusRequester = null,
                            onMoveUp = {},
                            onMoveDown = {},
                            onToggle = { enabled -> onToggleSmartListOnHome(smartList.id, enabled) },
                            onOpenBuiltin = null
                        )
                    }
                }
            }
            activeAvailableSourceKey?.let { key ->
                val group = availableSourceGroups.firstOrNull { it.sourceKey == key }
                if (group != null) {
                    AvailableSourceGroupDialog(
                        group = group,
                        onToggleWatchlistOnHome = onToggleWatchlistOnHome,
                        onOpenBuiltinRail = onOpenBuiltinRail,
                        onDismiss = { activeAvailableSourceKey = null }
                    )
                } else {
                    activeAvailableSourceKey = null
                }
            }
            return
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Mandatory Pinned #1 Continue Watching Row
            item(key = "pinned_continue_watching") {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("home_rail_pinned_continue_watching")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.primary,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = "#1",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                        Icon(
                            imageVector = Icons.Default.PlayCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Continue Watching",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                                if (effectiveDefaultStartupId.isEmpty()) {
                                    Surface(
                                        color = Color(0xFF34D399).copy(alpha = 0.2f),
                                        shape = RoundedCornerShape(6.dp),
                                        border = BorderStroke(1.dp, Color(0xFF34D399).copy(alpha = 0.65f)),
                                        modifier = Modifier.testTag("rail_default_badge_continue_watching")
                                    ) {
                                        Text(
                                            text = "DEFAULT",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFF34D399),
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            Text(
                                text = "Always pinned first below the focused info banner • Fallback startup watchlist",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (effectiveDefaultStartupId.isNotEmpty()) {
                            OutlinedButton(
                                onClick = { onSetDefaultStartupWatchlist(null) },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier
                                    .heightIn(min = 36.dp)
                                    .tvSelectionOutline(shape = RoundedCornerShape(18.dp))
                                    .testTag("rail_set_default_continue_watching")
                            ) {
                                Text(
                                    text = "Set Default",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Lock,
                                    contentDescription = "Locked first rail",
                                    tint = Color.White,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "ALWAYS FIRST",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
            }

            // Enabled Rails Section (with Focus-Preserving Display Order Up / Down Controls)
            item(key = "header_enabled_rails") {
                Text(
                    text = "Enabled on Home Screen (${enabledRails.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }

            if (enabledRails.isEmpty()) {
                item(key = "no_enabled_rails_hint") {
                    Text(
                        text = "Toggle any list or curated collection below ON to display it as a compact poster rail on your Home screen.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }
            } else {
                itemsIndexed(enabledRails, key = { _, rail -> "enabled_${rail.railId}" }) { idx, rail ->
                    val upKey = "up_${rail.railId}"
                    val downKey = "down_${rail.railId}"
                    val switchKey = "switch_${rail.railId}"
                    val exploreKey = "explore_${rail.railId}"
                    val defaultKey = "default_${rail.railId}"
                    val upRequester = remember(upKey) { controlRequesters.getOrPut(upKey) { FocusRequester() } }
                    val downRequester = remember(downKey) { controlRequesters.getOrPut(downKey) { FocusRequester() } }
                    val switchRequester = remember(switchKey) { controlRequesters.getOrPut(switchKey) { FocusRequester() } }
                    val exploreRequester = remember(exploreKey) { controlRequesters.getOrPut(exploreKey) { FocusRequester() } }
                    val defaultRequester = remember(defaultKey) { controlRequesters.getOrPut(defaultKey) { FocusRequester() } }
                    val isDefault = rail.railId == effectiveDefaultStartupId
                    val prevRailId = enabledRails.getOrNull(idx - 1)?.railId
                    val nextEnabledRailId = enabledRails.getOrNull(idx + 1)?.railId
                    val firstAvailRailId = availableRails.firstOrNull()?.railId
                    val availableSectionStartIdx = 2 + enabledRails.size + 1

                    HomeRailConfigRow(
                        rail = rail,
                        rankNumber = idx + 2,
                        canMoveUp = idx > 0,
                        canMoveDown = idx < enabledRails.lastIndex,
                        upFocusRequester = upRequester,
                        downFocusRequester = downRequester,
                        switchFocusRequester = switchRequester,
                        exploreFocusRequester = exploreRequester,
                        defaultFocusRequester = defaultRequester,
                        isDefaultStartup = isDefault,
                        onSetDefaultStartup = {
                            onSetDefaultStartupWatchlist(if (isDefault) null else rail.railId)
                        },
                        onDpadNavigateVertical = { column, moveUpDir ->
                            if (moveUpDir) {
                                if (prevRailId != null) {
                                    requestRowFocus(
                                        targetKey = "${column}_$prevRailId",
                                        listIndex = 2 + (idx - 1),
                                        fallbackKey = "up_$prevRailId"
                                    )
                                    true
                                } else {
                                    // Stay locked at row 0 instead of jumping randomly to top bar
                                    false
                                }
                            } else {
                                when {
                                    nextEnabledRailId != null -> {
                                        requestRowFocus(
                                            targetKey = "${column}_$nextEnabledRailId",
                                            listIndex = 2 + (idx + 1),
                                            fallbackKey = "up_$nextEnabledRailId"
                                        )
                                        true
                                    }
                                    firstAvailRailId != null -> {
                                        requestRowFocus("switch_$firstAvailRailId", listIndex = availableSectionStartIdx)
                                        true
                                    }
                                    else -> true // Lock at bottom row so focus never escapes randomly
                                }
                            }
                        },
                        onMoveUp = {
                            if (idx > 0) {
                                // Keep focus strictly locked on this exact Up button after the row moves up
                                pendingFocusKey = upKey
                                pendingScrollRailId = rail.railId
                                pendingScrollToTop = false
                                pendingBeforeSignature = combinedOrderSignature
                                pendingFocusTick++
                                onMoveHomeWatchlistRail(rail.railId, true)
                            }
                        },
                        onMoveDown = {
                            if (idx < enabledRails.lastIndex) {
                                // Keep focus strictly locked on this exact Down button after the row moves down
                                pendingFocusKey = downKey
                                pendingScrollRailId = rail.railId
                                pendingScrollToTop = false
                                pendingBeforeSignature = combinedOrderSignature
                                pendingFocusTick++
                                onMoveHomeWatchlistRail(rail.railId, false)
                            }
                        },
                        onToggle = { enabled ->
                            if (!enabled) {
                                // When disabling a rail, move it to the bottom and automatically focus the first (top) enabled rail
                                val topRemainingEnabled = enabledRails.firstOrNull { it.railId != rail.railId }
                                if (topRemainingEnabled != null) {
                                    pendingFocusKey = "switch_${topRemainingEnabled.railId}"
                                    pendingScrollRailId = topRemainingEnabled.railId
                                    pendingScrollToTop = true
                                } else {
                                    pendingFocusKey = switchKey
                                    pendingScrollRailId = rail.railId
                                    pendingScrollToTop = false
                                }
                            } else {
                                pendingFocusKey = switchKey
                                pendingScrollRailId = rail.railId
                                pendingScrollToTop = false
                            }
                            pendingBeforeSignature = combinedOrderSignature
                            pendingFocusTick++
                            onToggleWatchlistOnHome(rail.railId, enabled)
                        },
                        onOpenBuiltin = if (rail.isBuiltinCurated || HomeRailConfigItem.isBuiltinRailId(rail.railId)) {
                            { onOpenBuiltinRail(rail.railId) }
                        } else null
                    )
                }
            }

            // Available (Disabled) Watchlists Grouped by Source
            if (availableSourceGroups.isNotEmpty()) {
                item(key = "header_available_rails") {
                    Text(
                        text = "Available Watchlists by Source (${availableRails.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.padding(top = 10.dp)
                    )
                }
                items(availableSourceGroups, key = { "avail_src_${it.sourceKey}" }) { group ->
                    AvailableSourceGroupCard(
                        group = group,
                        onClick = { activeAvailableSourceKey = group.sourceKey }
                    )
                }
            }
        }

        activeAvailableSourceKey?.let { key ->
            val group = availableSourceGroups.firstOrNull { it.sourceKey == key }
            if (group != null) {
                AvailableSourceGroupDialog(
                    group = group,
                    onToggleWatchlistOnHome = onToggleWatchlistOnHome,
                    onOpenBuiltinRail = onOpenBuiltinRail,
                    onDismiss = { activeAvailableSourceKey = null }
                )
            } else {
                activeAvailableSourceKey = null
            }
        }
    }
}

internal data class AvailableWatchlistSourceGroup(
    val sourceKey: String,
    val displayTitle: String,
    val accentColor: Color,
    val rails: List<HomeRailConfigItem>
)

internal fun groupAvailableWatchlistsBySource(
    availableRails: List<HomeRailConfigItem>
): List<AvailableWatchlistSourceGroup> {
    if (availableRails.isEmpty()) return emptyList()
    fun classify(rail: HomeRailConfigItem): Triple<String, String, Color> {
        val isBuiltin = rail.isBuiltinCurated || HomeRailConfigItem.isBuiltinRailId(rail.railId)
        val src = rail.source.lowercase(java.util.Locale.US)
        val lbl = rail.sourceLabel.uppercase(java.util.Locale.US)
        return when {
            isBuiltin || src == "curated" -> Triple("curated", "Curated Collections", Color(0xFFEC4899))
            src == "combined" || lbl == "COMBINED" -> Triple("combined", "Combined Lists", Color(0xFF00E676))
            rail.isVipList || lbl.contains("VIP") -> Triple("trakt_vip", "Trakt VIP Lists", Color(0xFFF59E0B))
            src.startsWith("trakt") || lbl.startsWith("TRAKT") -> Triple("trakt", "Trakt.tv", Color(0xFFEF4444))
            src == "vseebox" || lbl == "VSEEBOX" -> Triple("vseebox", "Watch on vSeeBox", Color(0xFF38BDF8))
            src.contains("imdb") || src.contains("letterboxd") || src.contains("import") ||
                lbl.contains("IMDB") || lbl.contains("LETTERBOXD") -> Triple("imported", "Imported Lists", Color(0xFF10B981))
            else -> Triple("local", "Local & Personal Lists", Color(0xFF60A5FA))
        }
    }
    val orderPriority = listOf("curated", "local", "combined", "trakt", "trakt_vip", "vseebox", "imported")
    val grouped = LinkedHashMap<String, Triple<String, Color, MutableList<HomeRailConfigItem>>>()
    availableRails.forEach { rail ->
        val (key, title, accent) = classify(rail)
        val entry = grouped.getOrPut(key) { Triple(title, accent, mutableListOf()) }
        entry.third.add(rail)
    }
    return grouped.entries
        .sortedBy { (k, _) -> orderPriority.indexOf(k).let { if (it >= 0) it else Int.MAX_VALUE } }
        .map { (key, triple) ->
            AvailableWatchlistSourceGroup(
                sourceKey = key,
                displayTitle = triple.first,
                accentColor = triple.second,
                rails = triple.third
            )
        }
}

@Composable
private fun AvailableSourceGroupCard(
    group: AvailableWatchlistSourceGroup,
    onClick: () -> Unit
) {
    val previewNames = remember(group.rails) {
        group.rails.take(4).joinToString(" • ") { it.name } +
            if (group.rails.size > 4) " +${group.rails.size - 4} more" else ""
    }
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, group.accentColor.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .tvSelectionOutline(shape = RoundedCornerShape(12.dp), focusScale = 1.0f)
            .testTag("available_source_group_${group.sourceKey}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                color = group.accentColor.copy(alpha = 0.2f),
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, group.accentColor.copy(alpha = 0.6f))
            ) {
                Text(
                    text = "${group.rails.size}",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = group.accentColor,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = group.displayTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = previewNames,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = "Select ›",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = group.accentColor
            )
        }
    }
}

@Composable
private fun AvailableSourceGroupDialog(
    group: AvailableWatchlistSourceGroup,
    onToggleWatchlistOnHome: (railId: String, enabled: Boolean) -> Unit,
    onOpenBuiltinRail: (railId: String) -> Unit,
    onDismiss: () -> Unit
) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = group.displayTitle,
                    fontWeight = FontWeight.Bold
                )
                Surface(
                    color = group.accentColor.copy(alpha = 0.2f),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = "${group.rails.size} available",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = group.accentColor,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        },
        text = {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(group.rails, key = { it.railId }) { rail ->
                    HomeRailConfigRow(
                        rail = rail,
                        rankNumber = null,
                        canMoveUp = false,
                        canMoveDown = false,
                        upFocusRequester = null,
                        downFocusRequester = null,
                        onMoveUp = {},
                        onMoveDown = {},
                        onToggle = { enabled -> onToggleWatchlistOnHome(rail.railId, enabled) },
                        onOpenBuiltin = if (rail.isBuiltinCurated || HomeRailConfigItem.isBuiltinRailId(rail.railId)) {
                            {
                                onDismiss()
                                onOpenBuiltinRail(rail.railId)
                            }
                        } else null
                    )
                }
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .heightIn(min = 40.dp)
                    .tvSelectionOutline(shape = RoundedCornerShape(18.dp), focusScale = 1.0f)
                    .testTag("available_source_group_dialog_close")
            ) {
                Text("Close")
            }
        },
        modifier = Modifier.testTag("available_source_group_dialog")
    )
}

@Composable
private fun HomeRailConfigRow(
    rail: HomeRailConfigItem,
    rankNumber: Int?,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    upFocusRequester: FocusRequester?,
    downFocusRequester: FocusRequester?,
    switchFocusRequester: FocusRequester? = null,
    exploreFocusRequester: FocusRequester? = null,
    defaultFocusRequester: FocusRequester? = null,
    isDefaultStartup: Boolean = false,
    onSetDefaultStartup: (() -> Unit)? = null,
    onDpadNavigateVertical: ((column: String, moveUp: Boolean) -> Boolean)? = null,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onOpenBuiltin: (() -> Unit)? = null
) {
    val isBuiltin = rail.isBuiltinCurated || HomeRailConfigItem.isBuiltinRailId(rail.railId)
    val sourceAccent = when {
        isBuiltin -> Color(0xFFEC4899)
        rail.isVipList -> Color(0xFFF59E0B)
        rail.sourceLabel.startsWith("TRAKT") -> Color(0xFFEF4444)
        rail.sourceLabel == "VSEEBOX" -> Color(0xFF38BDF8)
        rail.sourceLabel == "IMDB IMPORT" -> Color(0xFFF5C518)
        rail.sourceLabel == "LETTERBOXD" -> Color(0xFF10B981)
        else -> MaterialTheme.colorScheme.primary
    }

    fun verticalKeyModifier(column: String): Modifier = if (onDpadNavigateVertical != null) {
        Modifier.onPreviewKeyEvent { ev ->
            if (ev.type == KeyEventType.KeyDown) {
                when (ev.key) {
                    Key.DirectionUp -> onDpadNavigateVertical(column, true)
                    Key.DirectionDown -> onDpadNavigateVertical(column, false)
                    else -> false
                }
            } else false
        }
    } else Modifier

    Surface(
        color = if (rail.isEnabled) {
            MaterialTheme.colorScheme.surfaceVariant
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
        },
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            1.dp,
            if (rail.isEnabled) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
            else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("home_rail_config_row_${rail.railId}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .focusGroup(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (rankNumber != null) {
                Surface(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = "#$rankNumber",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = rail.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Surface(
                        color = sourceAccent.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = rail.sourceLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = sourceAccent,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    if (isDefaultStartup) {
                        Surface(
                            color = Color(0xFF34D399).copy(alpha = 0.2f),
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, Color(0xFF34D399).copy(alpha = 0.65f)),
                            modifier = Modifier.testTag("rail_default_badge_${rail.railId}")
                        ) {
                            Text(
                                text = "DEFAULT",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF34D399),
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Text(
                    text = if (isBuiltin && rail.itemCount == 0) {
                        "Built-in curated collection • Search & Filter ready"
                    } else {
                        "${rail.itemCount} ${if (rail.itemCount == 1) "title" else "titles"}" +
                            if (rail.isEnabled) " • Visible on Home screen" else " • Hidden from Home screen"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (rail.isEnabled && onSetDefaultStartup != null) {
                OutlinedButton(
                    onClick = onSetDefaultStartup,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    border = BorderStroke(
                        1.dp,
                        if (isDefaultStartup) Color(0xFF34D399) else MaterialTheme.colorScheme.outline
                    ),
                    modifier = Modifier
                        .heightIn(min = 36.dp)
                        .then(if (defaultFocusRequester != null) Modifier.focusRequester(defaultFocusRequester) else Modifier)
                        .then(verticalKeyModifier("default"))
                        .tvSelectionOutline(shape = RoundedCornerShape(18.dp))
                        .testTag("rail_set_default_${rail.railId}")
                ) {
                    Text(
                        text = if (isDefaultStartup) "Default" else "Set Default",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = if (isDefaultStartup) Color(0xFF34D399) else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            if (onOpenBuiltin != null) {
                OutlinedButton(
                    onClick = onOpenBuiltin,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier
                        .heightIn(min = 36.dp)
                        .then(if (exploreFocusRequester != null) Modifier.focusRequester(exploreFocusRequester) else Modifier)
                        .then(verticalKeyModifier("explore"))
                        .tvSelectionOutline(shape = RoundedCornerShape(18.dp))
                        .testTag("rail_open_${rail.railId}")
                ) {
                    Icon(Icons.Default.Explore, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "Explore",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp)
                    )
                }
            }

            if (rail.isEnabled) {
                // Keep Move Up / Move Down ALWAYS focusable (enabled = true) so reaching index 0 or lastIndex
                // never ejects TV D-pad focus to the top bar or sidebar!
                val upMod = Modifier
                    .size(48.dp)
                    .then(if (upFocusRequester != null) Modifier.focusRequester(upFocusRequester) else Modifier)
                    .then(verticalKeyModifier("up"))
                    .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                    .testTag("rail_move_up_${rail.railId}")
                IconButton(
                    onClick = { if (canMoveUp) onMoveUp() },
                    enabled = true,
                    modifier = upMod
                ) {
                    Icon(
                        imageVector = Icons.Default.ArrowUpward,
                        contentDescription = "Move ${rail.name} rail up",
                        tint = if (canMoveUp) Color.White else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f)
                    )
                }
                val downMod = Modifier
                    .size(48.dp)
                    .then(if (downFocusRequester != null) Modifier.focusRequester(downFocusRequester) else Modifier)
                    .then(verticalKeyModifier("down"))
                    .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                    .testTag("rail_move_down_${rail.railId}")
                IconButton(
                    onClick = { if (canMoveDown) onMoveDown() },
                    enabled = true,
                    modifier = downMod
                ) {
                    Icon(
                        imageVector = Icons.Default.ArrowDownward,
                        contentDescription = "Move ${rail.name} rail down",
                        tint = if (canMoveDown) Color.White else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f)
                    )
                }
            }

            Switch(
                checked = rail.isEnabled,
                onCheckedChange = onToggle,
                modifier = Modifier
                    .then(if (switchFocusRequester != null) Modifier.focusRequester(switchFocusRequester) else Modifier)
                    .then(verticalKeyModifier("switch"))
                    .tvSelectionOutline(shape = RoundedCornerShape(18.dp))
                    .testTag("rail_toggle_${rail.railId}")
            )
        }
    }
}
