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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.DashboardCustomize
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.unit.sp
import com.example.ember.EmberCard
import com.example.ember.EmberUiState
import com.example.ember.HomeRailConfigItem
import com.example.ember.TraktUpNextCard
import com.example.model.CalendarEntry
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
    onOpenBuiltinRail: (String) -> Unit = {}
) {
    val enabledRailCount = remember(state.homeRailConfigs, state.homeWatchlistRails) {
        if (state.homeRailConfigs.isNotEmpty()) state.homeRailConfigs.count { it.isEnabled }
        else state.homeWatchlistRails.size
    }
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
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 172.dp, top = 10.dp, bottom = 2.dp)
                .focusGroup(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = selectedSection == "watchlists",
                onClick = { onSelectSection("watchlists") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Bookmarks,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp)
                    )
                },
                label = {
                    Text(
                        "Watchlists ($unifiedWatchlistCount)",
                        style = MaterialTheme.typography.labelSmall
                    )
                },
                modifier = Modifier
                    .heightIn(min = 34.dp)
                    .tvSelectionOutline(shape = RoundedCornerShape(8.dp))
                    .testTag("lists_section_watchlists")
            )
            FilterChip(
                selected = selectedSection == "calendar",
                onClick = { onSelectSection("calendar") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.CalendarMonth,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp)
                    )
                },
                label = {
                    Text(
                        if (state.traktCalendar.isNotEmpty()) "Calendar (${state.traktCalendar.size})"
                        else "Calendar",
                        style = MaterialTheme.typography.labelSmall
                    )
                },
                modifier = Modifier
                    .heightIn(min = 34.dp)
                    .tvSelectionOutline(shape = RoundedCornerShape(8.dp))
                    .testTag("lists_section_calendar")
            )
            FilterChip(
                selected = selectedSection == "home_rails",
                onClick = { onSelectSection("home_rails") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.DashboardCustomize,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp)
                    )
                },
                label = {
                    Text(
                        "Home Rails ($enabledRailCount)",
                        style = MaterialTheme.typography.labelSmall
                    )
                },
                modifier = Modifier
                    .heightIn(min = 34.dp)
                    .tvSelectionOutline(shape = RoundedCornerShape(8.dp))
                    .testTag("lists_section_home_rails")
            )
            if (state.showTraktHub) {
                FilterChip(
                    selected = selectedSection == "trakt",
                    onClick = { onSelectSection("trakt") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Sync,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp)
                        )
                    },
                    label = {
                        Text(
                            if (state.isTraktConnected) "Trakt.tv" else "Trakt.tv (Connect)",
                            style = MaterialTheme.typography.labelSmall
                        )
                    },
                    modifier = Modifier
                        .heightIn(min = 34.dp)
                        .tvSelectionOutline(shape = RoundedCornerShape(8.dp))
                        .testTag("lists_section_trakt")
                )
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (selectedSection) {
                "calendar" -> EmberCalendarSection(
                    state = state,
                    onConnectTrakt = onConnectTrakt,
                    onCancelPairing = onCancelPairing,
                    onOpenSettings = onOpenSettings,
                    onRefreshTrakt = onRefreshTrakt,
                    onOpenCalendarEntry = onOpenCalendarEntry
                )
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
                        onOpenCard = onOpenTraktCard
                    )
                } else {
                    EmberCalendarSection(
                        state = state,
                        onConnectTrakt = onConnectTrakt,
                        onCancelPairing = onCancelPairing,
                        onOpenSettings = onOpenSettings,
                        onRefreshTrakt = onRefreshTrakt,
                        onOpenCalendarEntry = onOpenCalendarEntry
                    )
                }
                "home_rails" -> EmberHomeRailsManagerSection(
                    state = state,
                    onToggleWatchlistOnHome = onToggleWatchlistOnHome,
                    onMoveHomeWatchlistRail = onMoveHomeWatchlistRail,
                    onOpenManageLists = onOpenManageLists,
                    onOpenBuiltinRail = onOpenBuiltinRail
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
                    onSyncCloudNow = onSyncCloudNow
                )
            }
        }
    }
}

@Composable
private fun EmberHomeRailsManagerSection(
    state: EmberUiState,
    onToggleWatchlistOnHome: (String, Boolean) -> Unit,
    onMoveHomeWatchlistRail: (String, Boolean) -> Unit,
    onOpenManageLists: () -> Unit,
    onOpenBuiltinRail: (String) -> Unit
) {
    val resolvedConfigs = remember(state.homeRailConfigs, state.syncedWatchlists) {
        if (state.homeRailConfigs.isNotEmpty()) {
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
                add(
                    HomeRailConfigItem(
                        railId = HomeRailConfigItem.BUILTIN_SEASONAL_PICKS,
                        name = "Seasonal Picks",
                        source = "curated",
                        sourceLabel = "CURATED",
                        itemCount = 0,
                        isEnabled = false,
                        sortOrder = size,
                        isBuiltinCurated = true
                    )
                )
                add(
                    HomeRailConfigItem(
                        railId = HomeRailConfigItem.BUILTIN_HALLMARK,
                        name = "Hallmark",
                        source = "curated",
                        sourceLabel = "CURATED",
                        itemCount = 0,
                        isEnabled = false,
                        sortOrder = size,
                        isBuiltinCurated = true
                    )
                )
            }
        }
    }
    val enabledRails = remember(resolvedConfigs) { resolvedConfigs.filter { it.isEnabled } }
    val availableRails = remember(resolvedConfigs) { resolvedConfigs.filter { !it.isEnabled } }

    // Preserve D-pad focus locked on the exact same rail's Up or Down arrow across reordering!
    val arrowFocusRequesters = remember { mutableMapOf<String, FocusRequester>() }
    var pendingFocusArrowKey by remember { mutableStateOf<String?>(null) }
    var pendingFocusTick by remember { mutableIntStateOf(0) }
    val enabledOrderSignature = remember(enabledRails) { enabledRails.joinToString(",") { it.railId } }

    LaunchedEffect(enabledOrderSignature, pendingFocusTick) {
        val targetKey = pendingFocusArrowKey ?: return@LaunchedEffect
        // Wait one frame for LazyColumn to commit the reordered item positions before re-locking focus
        withFrameNanos { }
        runCatching { arrowFocusRequesters[targetKey]?.requestFocus() }
        pendingFocusArrowKey = null
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 10.dp)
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
                    text = "Home Screen Rails",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Toggle watchlists and curated rails (Seasonal Picks, Hallmark) ON/OFF and reorder them below Continue Watching.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(12.dp))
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

        LazyColumn(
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
                            Text(
                                text = "Continue Watching",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text(
                                text = "Always pinned first below the focused info banner • Respects active Shows / Movies / Media filter",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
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
                    val upRequester = remember(upKey) {
                        arrowFocusRequesters.getOrPut(upKey) { FocusRequester() }
                    }
                    val downRequester = remember(downKey) {
                        arrowFocusRequesters.getOrPut(downKey) { FocusRequester() }
                    }
                    HomeRailConfigRow(
                        rail = rail,
                        rankNumber = idx + 2,
                        canMoveUp = idx > 0,
                        canMoveDown = idx < enabledRails.lastIndex,
                        upFocusRequester = upRequester,
                        downFocusRequester = downRequester,
                        onMoveUp = {
                            if (idx > 0) {
                                val nextIndex = idx - 1
                                pendingFocusArrowKey = if (nextIndex > 0) upKey else downKey
                                pendingFocusTick++
                                onMoveHomeWatchlistRail(rail.railId, true)
                            }
                        },
                        onMoveDown = {
                            if (idx < enabledRails.lastIndex) {
                                val nextIndex = idx + 1
                                pendingFocusArrowKey = if (nextIndex < enabledRails.lastIndex) downKey else upKey
                                pendingFocusTick++
                                onMoveHomeWatchlistRail(rail.railId, false)
                            }
                        },
                        onToggle = { enabled -> onToggleWatchlistOnHome(rail.railId, enabled) },
                        onOpenBuiltin = if (rail.isBuiltinCurated || HomeRailConfigItem.isBuiltinRailId(rail.railId)) {
                            { onOpenBuiltinRail(rail.railId) }
                        } else null
                    )
                }
            }

            // Available (Disabled) Lists & Curated Rails Section
            if (availableRails.isNotEmpty()) {
                item(key = "header_available_rails") {
                    Text(
                        text = "Available Lists & Curated Rails (${availableRails.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.padding(top = 10.dp)
                    )
                }
                itemsIndexed(availableRails, key = { _, rail -> "avail_${rail.railId}" }) { _, rail ->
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
                            { onOpenBuiltinRail(rail.railId) }
                        } else null
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeRailConfigRow(
    rail: HomeRailConfigItem,
    rankNumber: Int?,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    upFocusRequester: FocusRequester?,
    downFocusRequester: FocusRequester?,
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

            if (onOpenBuiltin != null) {
                OutlinedButton(
                    onClick = onOpenBuiltin,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier
                        .heightIn(min = 36.dp)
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
                val upMod = Modifier
                    .size(48.dp)
                    .then(if (upFocusRequester != null) Modifier.focusRequester(upFocusRequester) else Modifier)
                    .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                    .testTag("rail_move_up_${rail.railId}")
                IconButton(
                    onClick = onMoveUp,
                    enabled = canMoveUp,
                    modifier = upMod
                ) {
                    Icon(
                        imageVector = Icons.Default.ArrowUpward,
                        contentDescription = "Move ${rail.name} rail up",
                        tint = if (canMoveUp) Color.White else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                    )
                }
                val downMod = Modifier
                    .size(48.dp)
                    .then(if (downFocusRequester != null) Modifier.focusRequester(downFocusRequester) else Modifier)
                    .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                    .testTag("rail_move_down_${rail.railId}")
                IconButton(
                    onClick = onMoveDown,
                    enabled = canMoveDown,
                    modifier = downMod
                ) {
                    Icon(
                        imageVector = Icons.Default.ArrowDownward,
                        contentDescription = "Move ${rail.name} rail down",
                        tint = if (canMoveDown) Color.White else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                    )
                }
            }

            Switch(
                checked = rail.isEnabled,
                onCheckedChange = onToggle,
                modifier = Modifier
                    .tvSelectionOutline(shape = RoundedCornerShape(18.dp))
                    .testTag("rail_toggle_${rail.railId}")
            )
        }
    }
}
