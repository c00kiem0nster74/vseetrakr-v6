package com.example.ember.ui

import android.content.Context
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.repository.WatchlistNameSanitizer
import com.example.ember.EmberCard
import com.example.ember.EmberFilters
import com.example.ember.EmberUiState
import com.example.ember.UnifiedWatchlistSummary
import com.example.ui.components.tvSelectionOutline
import java.util.Locale

/**
 * Unified Watchlists screen merging My Watchlists (Room/Trakt/Imported/Local) and Watch on vSeeBox lists
 * into a single top-level list collection with clean stripped list names, compact Home-aligned filter chips
 * and 2:3 poster cards, and side-by-side "Manage Lists" and "Sync Now" top actions.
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
    modifier: Modifier = Modifier
) {
    val unifiedLists = remember(state.unifiedWatchlists, state.syncedWatchlists, state.vseeLists) {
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
            }
        }
    }

    val selectedListId = remember(state.selectedUnifiedWatchlistId, state.selectedSyncedWatchlistId, unifiedLists) {
        state.selectedUnifiedWatchlistId?.takeIf { id -> unifiedLists.any { it.id == id } }
            ?: state.selectedSyncedWatchlistId?.takeIf { id -> unifiedLists.any { it.id == id } }
            ?: unifiedLists.firstOrNull()?.id
    }
    val selectedList = remember(unifiedLists, selectedListId) {
        unifiedLists.firstOrNull { it.id == selectedListId }
    }

    val rawSelectedCards = remember(
        selectedListId,
        selectedList,
        state.selectedUnifiedWatchlistCards,
        state.selectedSyncedWatchlistCards,
        state.vseeListCards
    ) {
        when {
            state.selectedUnifiedWatchlistId == selectedListId && state.selectedUnifiedWatchlistCards.isNotEmpty() ->
                state.selectedUnifiedWatchlistCards
            selectedList?.isVseeBoxList == true -> state.vseeListCards
            else -> state.selectedSyncedWatchlistCards
        }
    }

    // Home-aligned compact filters (Shows / Movies / Media + Advanced Filters including Hide CAM)
    // Default to Media (type = null) so mixed Movie/Show watchlists display all items immediately.
    var localFilters by remember { mutableStateOf(EmberFilters(type = null, hideCam = state.filters.hideCam)) }
    var isAdvancedFiltersExpanded by remember { mutableStateOf(false) }

    val watchedKeys = remember(
        state.movieWatchedMap,
        state.showWatchedMap,
        state.traktWatchedMovieKeys,
        state.traktWatchedShowKeys
    ) { state.watchedMediaKeys() }

    val filteredCards = remember(rawSelectedCards, localFilters, state.filters.effectiveWatchedFilter, watchedKeys) {
        val base = rawSelectedCards.filter { card ->
            val mediaKey = card.toProgressMediaKey()
            val isWatched = mediaKey in watchedKeys || card.key in watchedKeys
            val matchesWatched = when (state.filters.effectiveWatchedFilter) {
                com.example.ember.WatchedFilterMode.HIDE_WATCHED -> !isWatched
                com.example.ember.WatchedFilterMode.SHOW_ONLY_WATCHED -> isWatched
                com.example.ember.WatchedFilterMode.SHOW_WATCHED -> true
            }
            val matchesType = when (localFilters.type) {
                "show" -> card.isShow
                "movie" -> !card.isShow
                else -> true
            }
            val matchesCam = localFilters.matchesCamPolicy(card)
            val matchesImdb = localFilters.imdbMin == null || (card.imdb ?: 0.0) >= localFilters.imdbMin!!
            val matchesYearFrom = localFilters.yearMin == null || (card.year ?: Int.MAX_VALUE) >= localFilters.yearMin!!
            val matchesYearTo = localFilters.yearMax == null || (card.year ?: 0) <= localFilters.yearMax!!
            val matchesFourK = !localFilters.fourK || card.quality?.equals("4k", ignoreCase = true) == true
            matchesWatched && matchesType && matchesCam && matchesImdb && matchesYearFrom && matchesYearTo && matchesFourK
        }
        when (localFilters.sort) {
            "imdb_desc" -> base.sortedByDescending { it.imdb ?: 0.0 }
            "year_desc" -> base.sortedByDescending { it.year ?: 0 }
            "title_asc" -> base.sortedBy { it.title.lowercase(Locale.US) }
            else -> base
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .testTag("ember_watchlists_screen"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 1. Top Row: Unified Watchlists title + side-by-side "Manage Lists" & "Sync Now" compact action chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(end = 152.dp)
                .focusGroup(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Watchlists",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1
            )
            Spacer(Modifier.weight(1f))
            Button(
                onClick = onOpenManageLists,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                modifier = Modifier
                    .heightIn(min = 34.dp)
                    .tvSelectionOutline(shape = RoundedCornerShape(18.dp))
                    .testTag("watchlists_manage_lists_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Tune,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = "Manage Lists",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
            OutlinedButton(
                onClick = {
                    onSyncCloudNow()
                    onRefresh()
                },
                enabled = !state.isCloudSyncing,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                modifier = Modifier
                    .heightIn(min = 34.dp)
                    .tvSelectionOutline(shape = RoundedCornerShape(18.dp))
                    .testTag("watchlists_sync_now_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = if (state.isCloudSyncing) "Syncing…" else "Sync Now",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }

        // 2. Single Unified Watchlist Selector Strip (clean names only, no source switcher, no Pin to Home chip)
        if (unifiedLists.isNotEmpty()) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusGroup()
                    .testTag("unified_watchlists_strip")
            ) {
                items(unifiedLists, key = { it.id }) { wl ->
                    FilterChip(
                        selected = wl.id == selectedListId,
                        onClick = {
                            onSelectSyncedList(wl.id)
                            if (wl.vseeListId != null) {
                                onSelectList(wl.vseeListId)
                            }
                        },
                        label = {
                            Text(
                                text = "${wl.cleanName} (${wl.itemCount})",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        modifier = Modifier
                            .heightIn(min = 32.dp)
                            .tvSelectionOutline(shape = RoundedCornerShape(8.dp))
                            .testTag("watchlist_chip_${wl.id}")
                    )
                }
            }
        }

        // 3. Compact Media Filter Bar (no duplicate Filters button when parent Lists header already exposes Filters)
        EmberBasicAndAdvancedFilterBar(
            filters = localFilters,
            facets = state.facets,
            isAdvancedExpanded = isAdvancedFiltersExpanded,
            onToggleAdvanced = {
                if (onOpenTraktFilters != null) onOpenTraktFilters()
                else isAdvancedFiltersExpanded = !isAdvancedFiltersExpanded
            },
            onUpdateFilters = { transform -> localFilters = transform(localFilters) },
            onResetFilters = { localFilters = EmberFilters() },
            showSliderButton = !hasParentFiltersButton
        )

        // 4. Unified 20%-smaller 2:3 Poster Grid (matching Home screen density)
        when {
            unifiedLists.isEmpty() -> {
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
                            text = "No watchlists yet",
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
                            "\"${selectedList?.cleanName ?: "Watchlist"}\" has no titles yet. Open any show or movie to add it here."
                        } else {
                            "No titles in \"${selectedList?.cleanName ?: "Watchlist"}\" match the active filters."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            else -> {
                val posterScale = LocalPosterScale.current
                LazyVerticalGrid(
                    columns = UiScalingConfig.cappedPosterGridCells(
                        legacyBaseDp = 72.dp,
                        posterScale = posterScale,
                        maxColumns = UiScalingConfig.MAX_GRID_COLUMNS
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .testTag("unified_watchlists_grid")
                ) {
                    items(filteredCards, key = { it.key }) { card ->
                        val mediaKey = card.toProgressMediaKey()
                        EmberPosterCard(
                            card = card,
                            unwatchedCount = state.unwatchedEpisodeCounts[mediaKey] ?: 0,
                            progressFraction = state.movieProgressMap[mediaKey] ?: 0f,
                            isWatched = state.isCardWatched(card),
                            compact = true,
                            onClick = { onOpenTitle(card) }
                        )
                    }
                }
            }
        }
    }
}
