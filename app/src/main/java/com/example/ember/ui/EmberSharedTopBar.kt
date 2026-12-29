package com.example.ember.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DashboardCustomize
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Tune
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ember.EmberFilters
import com.example.ember.EmberSortOption
import com.example.ui.components.AttachedFocusRequester
import com.example.ui.components.LocalMainPaneEntryRequester
import com.example.ui.components.attachSafeFocusRequester
import com.example.ui.components.rememberAttachedFocusRequester
import com.example.ui.components.safeDirectionalFocus
import com.example.ui.components.safeRequestFocus
import com.example.ui.components.safeRequestFocusAfterFrame
import com.example.ui.components.tvFocusBorderOverlay
import com.example.ui.components.tvLongPressOk
import com.example.ui.components.tvSelectionOutline
import com.example.ui.theme.TrakrPersistentSearchBar
import com.example.ui.theme.TrakrIconOnlyChip
import com.example.ui.theme.TrakrIconToken
import com.example.ui.theme.TrakrStyle
import com.example.ui.theme.TrakrStyleIcon

/**
 * Shared primary TV top bar used across both Home and Discover screens so height
 * (`TrakrStyle.TopBarHeight`), clock safe-area inset (`GlobalClockHeaderClearanceEnd`),
 * horizontal spacing, focus outlines, and action control sizing stay 100% consistent.
 *
 * Optional slots (leading selector, Manage Lists, Sync, Sort, optional status badge)
 * safely fall back when loading or empty so top bar proportions never shift.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun EmberSharedTopBar(
    selectedMediaType: String?,
    onSelectMediaType: (String?) -> Unit,
    filters: EmberFilters,
    onOpenTraktFilters: (() -> Unit)?,
    isInlineAdvancedFiltersExpanded: Boolean,
    onToggleInlineAdvancedFilters: () -> Unit,
    onToggleSort: (EmberSortOption) -> Unit,
    onClearSort: () -> Unit,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onVoiceMessage: (String) -> Unit,
    onSubmitSearch: (String) -> Unit = onSearchQueryChange,
    searchPlaceholder: String,
    searchVoicePrompt: String,
    onClearSearchWhenEmpty: (() -> Unit)?,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    topBarTestTag: String = "ember_shared_top_bar",
    applyClockSafeArea: Boolean = false,
    leadingSlot: (@Composable RowScope.() -> Unit)? = null,
    showManageLists: Boolean = false,
    onOpenManageLists: () -> Unit = {},
    manageListsTestTag: String = "home_manage_lists_button",
    onSyncNow: (() -> Unit)? = null,
    isSyncing: Boolean = false,
    syncTestTag: String = "home_sync_now_button",
    filterBadgeTestTag: String = "home_filter_count_badge",
    showSortPicker: Boolean = true,
    sortTestTag: String = "home_sort_picker_button",
    searchTriggerTestTag: String = "home_search_icon_button",
    searchInputTestTag: String = "ember_search_input",
    searchClearTestTag: String = "ember_search_clear_button",
    searchMicTestTag: String = "ember_voice_search_button",
    showRefreshButton: Boolean = true,
    isRefreshing: Boolean = false,
    refreshTestTag: String = "ember_refresh_button",
    refreshContentDescription: String = "Refresh",
    filterButtonFocusRequester: FocusRequester? = null,
    filterButtonAttachedRequester: AttachedFocusRequester? = null,
    downFocusRequester: FocusRequester? = null,
    resolveDownFocusRequester: (() -> FocusRequester?)? = null,
    entryLeafRequester: AttachedFocusRequester? = null,
    suppressEntryFocus: Boolean = false,
    onResetFilters: (() -> Unit)? = null
) {
    val activeFilterCount = filters.activeFilterCount.coerceAtLeast(0)
    var showClearFiltersDialog by remember { mutableStateOf(false) }
    val pillShape = TrakrStyle.PillShape
    val mainPaneEntry = LocalMainPaneEntryRequester.current
    val internalEntryLeaf = remember { AttachedFocusRequester() }
    val activeEntryLeaf = entryLeafRequester ?: mainPaneEntry ?: internalEntryLeaf
    val searchBarIdleRequester = rememberAttachedFocusRequester()
    val searchBarInputRequester = rememberAttachedFocusRequester()
    var isSearchBarFocusPinned by remember { mutableStateOf(false) }
    var isSearchBarEditing by remember { mutableStateOf(false) }
    val downModifier = if (resolveDownFocusRequester != null || downFocusRequester != null) {
        Modifier.safeDirectionalFocus(
            downTarget = { resolveDownFocusRequester?.invoke() ?: downFocusRequester }
        )
    } else {
        Modifier
    }

    UnscaledChipScope {
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .height(TrakrStyle.TopBarHeight)
                .then(if (applyClockSafeArea) Modifier.tvTopBarClockSafeArea() else Modifier)
                .focusProperties {
                    enter = { direction ->
                        when {
                            isSearchBarFocusPinned && isSearchBarEditing && searchBarInputRequester.isAttached ->
                                searchBarInputRequester.requester
                            isSearchBarFocusPinned && !isSearchBarEditing && searchBarIdleRequester.isAttached ->
                                searchBarIdleRequester.requester
                            isSearchBarFocusPinned -> FocusRequester.Default
                            suppressEntryFocus -> FocusRequester.Cancel
                            (direction == FocusDirection.Right || direction == FocusDirection.Up) && activeEntryLeaf.isAttached ->
                                activeEntryLeaf.requester
                            (direction == FocusDirection.Right || direction == FocusDirection.Up) &&
                                filterButtonAttachedRequester?.isAttached == true ->
                                filterButtonAttachedRequester.requester
                            else -> FocusRequester.Default
                        }
                    }
                }
                .focusGroup()
                .testTag(topBarTestTag),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // [TV Show Icon | Movie Icon] segmented toggle — attach entry requester directly to live Shows leaf pill
            MediaTypeSegmentedPills(
                selectedType = selectedMediaType,
                onSelectType = onSelectMediaType,
                iconOnly = true,
                firstPillFocusRequester = activeEntryLeaf,
                pillDownModifier = downModifier
            )

            // Optional leading dropdown / selector (Watchlist selector on Home; omitted on Discover)
            leadingSlot?.invoke(this)

            // Optional "Manage Lists" primary pill (shown on Home; omitted on Discover to avoid crowding)
            if (showManageLists) {
                val manageInteraction = remember { MutableInteractionSource() }
                val manageFocused by manageInteraction.collectIsFocusedAsState()
                Surface(
                    onClick = onOpenManageLists,
                    interactionSource = manageInteraction,
                    shape = pillShape,
                    color = MaterialTheme.colorScheme.primary,
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (manageFocused) Color.Transparent else MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier
                        .height(TrakrStyle.TopBarControlHeight)
                        .then(downModifier)
                        .tvFocusBorderOverlay(focused = manageFocused, shape = pillShape, focusScale = 1.0f)
                        .testTag(manageListsTestTag)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        TrakrStyleIcon(
                            token = TrakrIconToken.MANAGE_LISTS,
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
            }

            // Optional icon-only @sync chip (used on Home)
            if (onSyncNow != null) {
                TrakrIconOnlyChip(
                    iconToken = TrakrIconToken.SYNC,
                    contentDescription = "Sync",
                    onClick = onSyncNow,
                    isLoading = isSyncing,
                    contentColor = MaterialTheme.colorScheme.primary,
                    containerColor = MaterialTheme.colorScheme.surface,
                    testTag = syncTestTag,
                    modifier = downModifier
                )
            }

            // Icon-only @filter chip with active numeric badge (no "Filters" text label)
            // Long-pressing OK prompts to clear all active filters back to defaults.
            val filterFocusMod = when {
                filterButtonAttachedRequester != null -> Modifier.attachSafeFocusRequester(filterButtonAttachedRequester)
                filterButtonFocusRequester != null -> Modifier.focusRequester(filterButtonFocusRequester)
                else -> Modifier
            }
            val filterLongPressMod = if (onResetFilters != null) {
                Modifier.tvLongPressOk { showClearFiltersDialog = true }
            } else {
                Modifier
            }
            if (onOpenTraktFilters != null) {
                TrakrIconOnlyChip(
                    iconToken = TrakrIconToken.FILTER,
                    contentDescription = "Open Filters",
                    onClick = onOpenTraktFilters,
                    badgeCount = activeFilterCount,
                    badgeTestTag = filterBadgeTestTag,
                    isActive = activeFilterCount > 0,
                    testTag = "open_trakt_filters_button",
                    modifier = filterFocusMod.then(downModifier).then(filterLongPressMod)
                )
            } else {
                TrakrIconOnlyChip(
                    iconToken = TrakrIconToken.FILTER,
                    contentDescription = if (isInlineAdvancedFiltersExpanded) "Hide filters" else "Show filters",
                    onClick = onToggleInlineAdvancedFilters,
                    badgeCount = activeFilterCount,
                    badgeTestTag = filterBadgeTestTag,
                    isActive = isInlineAdvancedFiltersExpanded || activeFilterCount > 0,
                    testTag = "filter_slider_toggle_button",
                    modifier = filterFocusMod.then(downModifier).then(filterLongPressMod)
                )
            }

            // Sort picker pill button with ASC/DESC arrow indicator
            if (showSortPicker) {
                EmberSortPickerButton(
                    filters = filters,
                    onToggleSort = onToggleSort,
                    onClearSort = onClearSort,
                    testTag = sortTestTag,
                    modifier = downModifier
                )
            }

            // Stable flex spacer keeps Search & Refresh anchored identically on the right
            Spacer(Modifier.weight(1f))

            // Persistent inline search bar: always visible, keyboard opens only on explicit click/OK
            TrakrPersistentSearchBar(
                query = searchQuery,
                onQueryChange = onSearchQueryChange,
                onVoiceMessage = onVoiceMessage,
                onSubmitSearch = onSubmitSearch,
                placeholder = searchPlaceholder,
                voicePrompt = searchVoicePrompt,
                onClearWhenEmpty = onClearSearchWhenEmpty,
                barTestTag = searchTriggerTestTag,
                inputTestTag = searchInputTestTag,
                clearTestTag = searchClearTestTag,
                micTestTag = searchMicTestTag,
                idleFocusRequester = searchBarIdleRequester,
                inputFocusRequester = searchBarInputRequester,
                onSearchFocusHoldChanged = { pinned -> isSearchBarFocusPinned = pinned },
                onEditingStateChanged = { editing -> isSearchBarEditing = editing },
                modifier = downModifier
            )

            // Refresh circular icon button with crisp white icon tint matching Mic tint
            if (showRefreshButton) {
                TrakrIconOnlyChip(
                    iconToken = TrakrIconToken.REFRESH,
                    contentDescription = refreshContentDescription,
                    onClick = onRefresh,
                    isLoading = isRefreshing,
                    contentColor = Color.White,
                    testTag = refreshTestTag,
                    modifier = downModifier
                )
            }
        }
    }
    }

    if (showClearFiltersDialog && onResetFilters != null) {
        ClearFiltersConfirmDialog(
            onDismiss = { showClearFiltersDialog = false },
            onConfirm = {
                showClearFiltersDialog = false
                onResetFilters()
            }
        )
    }
}

/**
 * Confirmation dialog shown on long-press OK on the filter button.
 * Initializes focus onto an invisible neutral focus sink so neither YES nor NO
 * is pre-selected or highlighted until the user explicitly presses a D-pad key.
 */
@Composable
internal fun ClearFiltersConfirmDialog(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val dialogBtnShape = RoundedCornerShape(12.dp)
    val neutralFocusRequester = remember { FocusRequester() }
    val noButtonFocusRequester = remember { FocusRequester() }
    val yesButtonFocusRequester = remember { FocusRequester() }
    var hasUserNavigatedDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        neutralFocusRequester.safeRequestFocusAfterFrame()
    }

    val neutralKeyInterceptor: (androidx.compose.ui.input.key.KeyEvent) -> Boolean = { keyEvent ->
        if (!hasUserNavigatedDialog && keyEvent.type == KeyEventType.KeyDown) {
            when (keyEvent.key) {
                Key.DirectionLeft, Key.DirectionDown -> {
                    hasUserNavigatedDialog = true
                    noButtonFocusRequester.safeRequestFocus()
                    true
                }
                Key.DirectionRight, Key.DirectionUp -> {
                    hasUserNavigatedDialog = true
                    yesButtonFocusRequester.safeRequestFocus()
                    true
                }
                Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                    // Ignore OK/Enter while neither YES nor NO is selected
                    true
                }
                else -> false
            }
        } else {
            false
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier
            .onPreviewKeyEvent(neutralKeyInterceptor)
            .testTag("clear_filters_confirm_dialog"),
        title = {
            Text(
                text = "Clear Filters?",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Box {
                Box(
                    modifier = Modifier
                        .size(1.dp)
                        .focusRequester(neutralFocusRequester)
                        .onPreviewKeyEvent(neutralKeyInterceptor)
                        .focusable()
                        .testTag("clear_filters_neutral_focus_sink")
                )
                Text(
                    text = "Reset all active filters on this screen back to defaults?",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                shape = dialogBtnShape,
                modifier = Modifier
                    .focusRequester(noButtonFocusRequester)
                    .tvSelectionOutline(shape = dialogBtnShape, focusScale = 1.0f)
                    .testTag("clear_filters_confirm_no")
            ) {
                Text("NO", fontWeight = FontWeight.Bold)
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                shape = dialogBtnShape,
                modifier = Modifier
                    .focusRequester(yesButtonFocusRequester)
                    .tvSelectionOutline(shape = dialogBtnShape, focusScale = 1.0f)
                    .testTag("clear_filters_confirm_yes")
            ) {
                Text("YES", fontWeight = FontWeight.Bold)
            }
        }
    )
}

