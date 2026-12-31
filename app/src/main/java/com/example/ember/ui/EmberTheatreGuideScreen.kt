package com.example.ember.ui

import android.annotation.SuppressLint
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.BookmarkAdded
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocalMovies
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Theaters
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import com.example.ui.components.TvClickOnlyOutlinedTextField as OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.example.data.repository.CuratedDiscoverItem
import com.example.data.repository.TheatreAvailabilityStatus
import com.example.ember.EmberCard
import com.example.ember.EmberUiState
import com.example.ui.components.requestFocusForKeyAfterFrames
import com.example.ui.components.safeRequestFocusAfterFrame
import com.example.ui.components.tvFocusBorderOverlay
import com.example.ui.components.tvSelectionOutline

private val TheatreImdbGold = Color(0xFFF5C518)
private val TheatreRtRed = Color(0xFFFA320A)
private val TheatreMetascoreGreen = Color(0xFF22C55E)
private val TheatreStreamingGreen = Color(0xFF10B981)
private val TheatreOnlyAmber = Color(0xFFF59E0B)
private val TheatreCamRed = Color(0xFFDC2626)
private val TheatreTrailerRed = Color(0xFFE11D48)

/**
 * Nabo-style Android TV **Theatre Guide** screen wired to TMDB `/movie/now_playing?region=US`
 * (Pages 1 & 2, `vote_count >= 30`) and cross-referenced against the vSeeBox local/cloud VOD catalog.
 */
@Composable
fun EmberTheatreGuideScreen(
    state: EmberUiState,
    onSelectFilter: (String) -> Unit,
    onQueryChange: (String) -> Unit,
    onRefresh: () -> Unit,
    onOpenTitle: (EmberCard) -> Unit,
    onOpenTitleWithIndex: ((itemIndex: Int, card: EmberCard) -> Unit)? = null,
    onItemFocused: (CuratedDiscoverItem) -> Unit,
    onQuickToggleWatchlist: (EmberCard) -> Unit,
    onToggleReleaseReminder: (CuratedDiscoverItem) -> Unit,
    onOpenInlineTrailer: (CuratedDiscoverItem) -> Unit,
    onCloseInlineTrailer: () -> Unit,
    onPlayExternalTrailer: (CuratedDiscoverItem) -> Unit,
    onOpenTraktFilters: (() -> Unit)? = null,
    onLongPressCard: (EmberCard) -> Unit = {},
    onLongPressCardWithContext: ((categoryKey: String, itemIndex: Int, card: EmberCard) -> Unit)? = null,
    pendingReturnTarget: com.example.ember.DrillDownReturnTarget? = state.pendingDrillDownReturn,
    onConsumeReturnTarget: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var showSearchBar by remember { mutableStateOf(state.discoverQuery.isNotBlank()) }
    val searchFocusRequester = remember { FocusRequester() }
    val cardFocusRequesters = remember { mutableMapOf<String, FocusRequester>() }
    val theatreGridState = rememberLazyGridState()
    val activeTheatreReturnTarget = remember(pendingReturnTarget) {
        pendingReturnTarget?.takeIf { it.screen == com.example.ember.EmberScreen.Discover }
    }

    val allItems = state.discoverItems
    val inTheatersCount = remember(allItems) {
        allItems.count { it.theatreAvailability == TheatreAvailabilityStatus.IN_THEATERS_ONLY }
    }
    val streamingCount = remember(allItems) {
        allItems.count { it.isStreamingNow }
    }

    val watchedKeys = remember(
        state.movieWatchedMap,
        state.showWatchedMap,
        state.traktWatchedMovieKeys,
        state.traktWatchedShowKeys
    ) { state.watchedMediaKeys() }

    val filteredItems = remember(allItems, state.theatreGuideFilter, state.discoverQuery, state.discoverFilters, watchedKeys) {
        val q = state.discoverQuery.trim().lowercase()
        val f = state.discoverFilters
        allItems.filter { item ->
            val matchesSegment = when (state.theatreGuideFilter) {
                "in_theaters_only" -> item.theatreAvailability == TheatreAvailabilityStatus.IN_THEATERS_ONLY
                "streaming_now" -> item.isStreamingNow
                else -> true
            }
            val matchesQuery = q.isBlank() ||
                item.card.title.lowercase().contains(q) ||
                item.director.lowercase().contains(q) ||
                item.topCast.any { it.lowercase().contains(q) } ||
                item.overview.lowercase().contains(q)
            val matchesGenre = f.genres.isEmpty() ||
                f.genres.any { g -> item.card.genres.any { it.equals(g, ignoreCase = true) } }
            val matchesRating = f.imdbMin == null || (item.card.imdb ?: 0.0) >= f.imdbMin
            val matchesCamRule = !f.hideCam || item.theatreAvailability != TheatreAvailabilityStatus.STREAMING_CAM
            val isWatched = item.card.toProgressMediaKey() in watchedKeys || item.card.key in watchedKeys
            val matchesWatched = when (f.effectiveWatchedFilter) {
                com.example.ember.WatchedFilterMode.HIDE_WATCHED -> !isWatched
                com.example.ember.WatchedFilterMode.SHOW_ONLY_WATCHED -> isWatched
                com.example.ember.WatchedFilterMode.DIM_WATCHED,
                com.example.ember.WatchedFilterMode.SHOW_WATCHED -> true
            }
            matchesSegment && matchesQuery && matchesGenre && matchesRating && matchesCamRule && matchesWatched
        }
    }

    val activeFocused = remember(state.focusedDiscoverItem, filteredItems) {
        val current = state.focusedDiscoverItem
        if (current != null && filteredItems.any { it.card.key == current.card.key }) {
            current
        } else {
            filteredItems.firstOrNull()
        }
    }

    LaunchedEffect(filteredItems.firstOrNull()?.card?.key) {
        if (state.focusedDiscoverItem == null && filteredItems.isNotEmpty()) {
            onItemFocused(filteredItems.first())
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 14.dp)
            .testTag("ember_theatre_guide_screen"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // ── Top Bar: Branding + Segmented Control Pills + Search & Trakt Filters ──
        TheatreGuideTopControlBar(
            selectedFilter = state.theatreGuideFilter,
            totalCount = allItems.size,
            inTheatersCount = inTheatersCount,
            streamingCount = streamingCount,
            isSearchOpen = showSearchBar,
            activeFilterCount = state.discoverFilters.activeFilterCount,
            onSelectFilter = onSelectFilter,
            onToggleSearch = {
                showSearchBar = !showSearchBar
                if (!showSearchBar && state.discoverQuery.isNotEmpty()) {
                    onQueryChange("")
                }
            },
            onOpenTraktFilters = onOpenTraktFilters,
            onRefresh = onRefresh
        )

        if (showSearchBar) {
            LaunchedEffect(Unit) {
                searchFocusRequester.safeRequestFocusAfterFrame()
            }
            OutlinedTextField(
                value = state.discoverQuery,
                onValueChange = onQueryChange,
                singleLine = true,
                placeholder = { Text("Search Theatre Guide by title, director, or cast…") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (state.discoverQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { onQueryChange("") },
                            modifier = Modifier.testTag("theatre_search_clear")
                        ) {
                            Icon(Icons.Default.Clear, contentDescription = "Clear search")
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {}),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(searchFocusRequester)
                    .testTag("theatre_search_input")
            )
        }

        val watchlistKeys = remember(
            state.watchlistMediaKeys,
            state.watchlistMembershipByKey,
            state.vseeLists,
            state.traktWatchlist,
            state.traktCustomLists
        ) { state.allWatchlistMediaKeys() }
        val watchedKeys = remember(
            state.movieWatchedMap,
            state.showWatchedMap,
            state.traktWatchedMovieKeys,
            state.traktWatchedShowKeys
        ) { state.watchedMediaKeys() }

        // ── Nabo Theatrical Details Hero Panel (Updates live on D-pad focus) ──
        if (activeFocused != null) {
            val focusedMediaKey = activeFocused.card.toProgressMediaKey()
            TheatreGuideHeroPanel(
                item = activeFocused,
                isInWatchlist = focusedMediaKey in watchlistKeys || activeFocused.card.key in watchlistKeys,
                isReminderSet = activeFocused.card.tmdbId in state.theatreReminderTmdbIds,
                onPlayTrailer = {
                    if (!activeFocused.youtubeTrailerKey.isNullOrBlank()) {
                        onOpenInlineTrailer(activeFocused)
                    } else {
                        onPlayExternalTrailer(activeFocused)
                    }
                },
                onToggleWatchlist = { onQuickToggleWatchlist(activeFocused.card) },
                onToggleReminder = { onToggleReleaseReminder(activeFocused) },
                onOpenDetails = { onOpenTitle(activeFocused.card) }
            )
        }

        // ── Poster Grid / Loading / Empty State ──
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                state.isDiscoverLoading && allItems.isEmpty() -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator()
                        Text(
                            text = "Loading US Theatrical Releases…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                filteredItems.isEmpty() -> {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(24.dp)
                            .testTag("theatre_empty_state")
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Default.Theaters,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(36.dp)
                            )
                            Text(
                                text = state.discoverError ?: "No theatrical movies match the selected filter.",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (state.theatreGuideFilter != "all" || state.discoverQuery.isNotBlank()) {
                                OutlinedButton(
                                    onClick = {
                                        onSelectFilter("all")
                                        onQueryChange("")
                                    },
                                    modifier = Modifier.tvSelectionOutline(shape = RoundedCornerShape(12.dp))
                                ) {
                                    Text("Show All Theatrical Releases")
                                }
                            }
                        }
                    }
                }
                else -> {
                    val posterScale = LocalPosterScale.current
                    LaunchedEffect(state.theatreGuideFilter, state.discoverQuery, state.discoverFilters) {
                        if (activeTheatreReturnTarget != null) return@LaunchedEffect
                        runCatching { theatreGridState.scrollToItem(0) }
                    }
                    LaunchedEffect(activeTheatreReturnTarget?.token, filteredItems.size) {
                        val target = activeTheatreReturnTarget ?: return@LaunchedEffect
                        val cardKeys = filteredItems.map { it.card.key }
                        val resolvedIdx = com.example.ember.resolveReturnFocusIndex(
                            cardKeys = cardKeys,
                            targetCardKey = target.cardKey,
                            previousIndex = target.itemIndex,
                            preferNextOnRemoval = target.preferNextOnRemoval
                        )
                        if (resolvedIdx >= 0) {
                            val resolvedKey = cardKeys[resolvedIdx]
                            onItemFocused(filteredItems[resolvedIdx])
                            runCatching { theatreGridState.scrollToItem(resolvedIdx) }
                            requestFocusForKeyAfterFrames(
                                key = resolvedKey,
                                requesters = cardFocusRequesters,
                                maxFrames = 8
                            )
                        }
                        onConsumeReturnTarget()
                    }
                    LazyVerticalGrid(
                        state = theatreGridState,
                        columns = UiScalingConfig.cappedPosterGridCells(
                            legacyBaseDp = 152.dp,
                            posterScale = posterScale,
                            maxColumns = UiScalingConfig.MAX_GRID_COLUMNS
                        ),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .focusGroup()
                            .testTag("discover_poster_grid")
                    ) {
                        items(filteredItems.size, key = { filteredItems[it].card.key }) { idx ->
                            val item = filteredItems[idx]
                            val mediaKey = item.card.toProgressMediaKey()
                            val cardRequester = remember(item.card.key) {
                                cardFocusRequesters.getOrPut(item.card.key) { FocusRequester() }
                            }
                            Box(modifier = Modifier.focusRequester(cardRequester)) {
                                TheatreGuidePosterCard(
                                    item = item,
                                    isSelected = activeFocused?.card?.key == item.card.key,
                                    isReminderSet = item.card.tmdbId in state.theatreReminderTmdbIds,
                                    isInWatchlist = mediaKey in watchlistKeys || item.card.key in watchlistKeys,
                                    isWatched = mediaKey in watchedKeys || item.card.key in watchedKeys,
                                    onFocused = { onItemFocused(item) },
                                    onClick = {
                                        if (onOpenTitleWithIndex != null) {
                                            onOpenTitleWithIndex(idx, item.card)
                                        } else {
                                            onOpenTitle(item.card)
                                        }
                                    },
                                    onLongPress = {
                                        if (onLongPressCardWithContext != null) {
                                            onLongPressCardWithContext(state.discoverCategory.key, idx, item.card)
                                        } else {
                                            onLongPressCard(item.card)
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // ── Inline Playable YouTube Trailer Modal ──
    state.inlineTrailerItem?.let { trailerItem ->
        InlineYouTubeTrailerModal(
            item = trailerItem,
            onDismiss = onCloseInlineTrailer,
            onOpenExternalYouTube = {
                onCloseInlineTrailer()
                onPlayExternalTrailer(trailerItem)
            }
        )
    }
}

@Composable
private fun TheatreGuideTopControlBar(
    selectedFilter: String,
    totalCount: Int,
    inTheatersCount: Int,
    streamingCount: Int,
    isSearchOpen: Boolean,
    activeFilterCount: Int,
    onSelectFilter: (String) -> Unit,
    onToggleSearch: () -> Unit,
    onOpenTraktFilters: (() -> Unit)?,
    onRefresh: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .focusGroup()
            .testTag("theatre_top_control_bar"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Brand Header
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = TheatreOnlyAmber.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, TheatreOnlyAmber.copy(alpha = 0.55f))
            ) {
                Icon(
                    imageVector = Icons.Default.Theaters,
                    contentDescription = "Theatre Guide",
                    tint = TheatreOnlyAmber,
                    modifier = Modifier.padding(8.dp).size(20.dp)
                )
            }
            Column {
                Text(
                    text = "Theatre Guide",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    modifier = Modifier.testTag("theatre_guide_title")
                )
                Text(
                    text = "US Box Office • In Theatres Now",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }

        Spacer(modifier = Modifier.width(6.dp))

        // Segmented Filter Pills: All (Default), In Theaters Only, Streaming Now
        LazyRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            item {
                TheatreSegmentPill(
                    label = "All",
                    count = totalCount,
                    selected = selectedFilter == "all",
                    accentColor = MaterialTheme.colorScheme.primary,
                    testTag = "theatre_filter_all",
                    onClick = { onSelectFilter("all") }
                )
            }
            item {
                TheatreSegmentPill(
                    label = "In Theaters Only",
                    count = inTheatersCount,
                    selected = selectedFilter == "in_theaters_only",
                    accentColor = TheatreOnlyAmber,
                    testTag = "theatre_filter_in_theaters_only",
                    onClick = { onSelectFilter("in_theaters_only") }
                )
            }
            item {
                TheatreSegmentPill(
                    label = "On VOD",
                    count = streamingCount,
                    selected = selectedFilter == "streaming_now",
                    accentColor = TheatreStreamingGreen,
                    testTag = "theatre_filter_streaming_now",
                    onClick = { onSelectFilter("streaming_now") }
                )
            }
        }

        // Quick Action Buttons: Search, Trakt Filters Drawer, Refresh
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TheatreQuickActionButton(
                label = "Search",
                icon = Icons.Default.Search,
                active = isSearchOpen,
                testTag = "theatre_search_button",
                onClick = onToggleSearch
            )
            if (onOpenTraktFilters != null) {
                TheatreQuickActionButton(
                    label = if (activeFilterCount > 0) "Filters ($activeFilterCount)" else "Filters",
                    icon = Icons.Default.Tune,
                    active = activeFilterCount > 0,
                    testTag = "theatre_trakt_filters_button",
                    onClick = onOpenTraktFilters
                )
            }
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                modifier = Modifier
                    .size(44.dp)
                    .tvSelectionOutline(shape = CircleShape)
                    .clickable(onClick = onRefresh)
                    .testTag("theatre_refresh_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Refresh Theatre Guide",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun TheatreSegmentPill(
    label: String,
    count: Int,
    selected: Boolean,
    accentColor: Color,
    testTag: String,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val bgColor = when {
        selected -> accentColor.copy(alpha = 0.22f)
        isFocused -> MaterialTheme.colorScheme.surfaceContainerHighest
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }
    val borderColor = when {
        isFocused -> Color.White
        selected -> accentColor
        else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    }

    UnscaledChipScope {
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = bgColor,
            border = BorderStroke(if (isFocused || selected) 1.5.dp else 1.dp, borderColor),
            modifier = Modifier
                .heightIn(min = 42.dp)
                .tvFocusBorderOverlay(focused = isFocused, selected = selected, shape = RoundedCornerShape(999.dp))
                .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
                .testTag(testTag)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
                if (count > 0) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (selected) accentColor.copy(alpha = 0.35f) else MaterialTheme.colorScheme.surfaceContainerHighest
                    ) {
                        Text(
                            text = count.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TheatreQuickActionButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    active: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    UnscaledChipScope {
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(
                width = if (isFocused || active) 1.5.dp else 1.dp,
                color = when {
                    isFocused -> Color.White
                    active -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                }
            ),
            modifier = Modifier
                .heightIn(min = 42.dp)
                .tvFocusBorderOverlay(focused = isFocused, selected = active, shape = RoundedCornerShape(999.dp))
                .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
                .testTag(testTag)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun TheatreGuideHeroPanel(
    item: CuratedDiscoverItem,
    isInWatchlist: Boolean,
    isReminderSet: Boolean,
    onPlayTrailer: () -> Unit,
    onToggleWatchlist: () -> Unit,
    onToggleReminder: () -> Unit,
    onOpenDetails: () -> Unit
) {
    val releaseLabel = item.expectedReleaseLabel.ifBlank { item.releaseDate }
    val runtimeLabel = formatTheatreRuntime(item.runtimeMinutes.takeIf { it > 0 } ?: item.card.runtime ?: 0)
    val imdbScore = item.imdbRating.ifBlank { item.card.imdb?.let { String.format(java.util.Locale.US, "%.1f", it) }.orEmpty() }
    val rtScore = item.rottenTomatoes.ifBlank { item.card.rt?.takeIf { it > 0 }?.let { "${it.toInt()}%" }.orEmpty() }
    val metaScore = item.metascore.ifBlank { item.card.mc?.takeIf { it > 0 }?.toInt()?.toString().orEmpty() }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color(0xFF10131C),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 218.dp, max = 276.dp)
            .testTag("theatre_hero_panel")
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Cinematic backdrop fanart
            val backdropModel = item.backdropUrl.ifBlank { item.card.posterAt(500).orEmpty() }
            if (backdropModel.isNotBlank()) {
                AsyncImage(
                    model = backdropModel,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth(0.58f)
                        .fillMaxHeight()
                        .align(Alignment.CenterEnd)
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            0.0f to Color(0xFF0E1119),
                            0.48f to Color(0xF20E1119),
                            0.74f to Color(0xB80E1119),
                            1.0f to Color(0x550E1119)
                        )
                    )
            )

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.Top
            ) {
                // Poster thumbnail (exact 128dp x 192dp hero parity)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFF1A1F2E),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                    modifier = Modifier
                        .width(UiScalingConfig.HERO_POSTER_WIDTH_DP)
                        .height(UiScalingConfig.HERO_POSTER_HEIGHT_DP)
                        .testTag("theatre_hero_poster")
                ) {
                    val posterUrl = item.card.posterAt(342)
                    if (!posterUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = posterUrl,
                            contentDescription = item.card.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                            Icon(
                                Icons.Default.LocalMovies,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.5f),
                                modifier = Modifier.size(34.dp)
                            )
                        }
                    }
                }

                // Nabo Theatrical Metadata Column (flush bottom-edge action row with 192dp poster)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = UiScalingConfig.HERO_POSTER_HEIGHT_DP),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    // Row 1: Title + Availability Status + Prominent CAM Badge
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = item.card.title,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .testTag("theatre_hero_title")
                        )

                        // Show In Theaters Only pill when not yet on VOD (omit "Streaming Now" badge everywhere)
                        val isStreaming = item.isStreamingNow
                        val availabilityLabel = item.theatreAvailability.badgeLabel
                        if (item.theatreAvailability == TheatreAvailabilityStatus.IN_THEATERS_ONLY) {
                            com.example.ui.theme.TheatricalReleaseBadge(
                                compactIconOnly = false,
                                label = availabilityLabel,
                                testTag = "theatre_hero_availability_badge"
                            )
                        } else if (!isStreaming && availabilityLabel.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = TheatreOnlyAmber.copy(alpha = 0.22f),
                                border = BorderStroke(1.dp, TheatreOnlyAmber),
                                modifier = Modifier
                                    .semantics(mergeDescendants = true) {}
                                    .testTag("theatre_hero_availability_badge")
                            ) {
                                Text(
                                    text = availabilityLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFFFDE68A),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }

                        // Prominent Red CAM badge when VOD source is CAM
                        if (item.theatreAvailability == TheatreAvailabilityStatus.STREAMING_CAM || item.isCam) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = TheatreCamRed,
                                modifier = Modifier.testTag("theatre_hero_cam_badge")
                            ) {
                                Text(
                                    text = "CAM",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        } else if (isStreaming) {
                            val qualityLabel = item.vodQuality.trim()
                            if (qualityLabel.isNotBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
                                    modifier = Modifier.testTag("theatre_hero_vod_source_badge")
                                ) {
                                    Text(
                                        text = qualityLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Row 2: Genres, Theatrical Release Date, MPAA, Runtime, IMDb + Votes, Rotten Tomatoes %, Metascore
                    LazyRow(
                        modifier = Modifier.padding(top = 2.dp, bottom = 3.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (item.card.genres.isNotEmpty()) {
                            item {
                                Text(
                                    text = item.card.genres.take(3).joinToString(" • "),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.testTag("theatre_hero_genres")
                                )
                            }
                        }
                        if (releaseLabel.isNotBlank()) {
                            item {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = Color.White.copy(alpha = 0.08f),
                                    modifier = Modifier
                                        .semantics(mergeDescendants = true) {}
                                        .testTag("discover_release_date_pill")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        val isFutureTheatreRelease = com.example.data.repository.WatchProgressRepository.isFutureReleaseDate(
                                            rawDate = item.releaseDate.ifBlank { releaseLabel },
                                            fallbackYear = item.card.year
                                        )
                                        Icon(
                                            Icons.Default.CalendarMonth,
                                            contentDescription = null,
                                            tint = if (isFutureTheatreRelease) com.example.ui.theme.FutureReleaseDateGold else TheatreOnlyAmber,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = "Theaters: $releaseLabel",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (isFutureTheatreRelease) com.example.ui.theme.FutureReleaseDateGold else Color.White
                                        )
                                    }
                                }
                            }
                        }

                        if (item.mpaaRating.isNotBlank()) {
                            item {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = Color.White.copy(alpha = 0.12f),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                                    modifier = Modifier
                                        .semantics(mergeDescendants = true) {}
                                        .testTag("theatre_hero_mpaa_badge")
                                ) {
                                    Text(
                                        text = item.mpaaRating,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }

                        if (runtimeLabel.isNotBlank()) {
                            item {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = Color.White.copy(alpha = 0.08f),
                                    modifier = Modifier
                                        .semantics(mergeDescendants = true) {}
                                        .testTag("theatre_hero_runtime_badge")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Schedule,
                                            contentDescription = null,
                                            tint = Color.White.copy(alpha = 0.78f),
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = runtimeLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White
                                        )
                                    }
                                }
                            }
                        }

                        if (imdbScore.isNotBlank()) {
                            item {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = TheatreImdbGold.copy(alpha = 0.18f),
                                    border = BorderStroke(1.dp, TheatreImdbGold.copy(alpha = 0.55f)),
                                    modifier = Modifier
                                        .semantics(mergeDescendants = true) {}
                                        .testTag("discover_imdb_info_pill")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Star,
                                            contentDescription = null,
                                            tint = TheatreImdbGold,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        val voteText = item.imdbVotes.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
                                        Text(
                                            text = "$imdbScore$voteText",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = TheatreImdbGold
                                        )
                                    }
                                }
                            }
                        }

                        if (rtScore.isNotBlank()) {
                            item {
                                RottenTomatoesBadge(
                                    scoreText = rtScore,
                                    compact = true,
                                    testTag = "theatre_hero_rt_pill"
                                )
                            }
                        }

                        if (metaScore.isNotBlank()) {
                            item {
                                MetacriticBadge(
                                    scoreText = metaScore,
                                    compact = true,
                                    testTag = "theatre_hero_metascore_pill"
                                )
                            }
                        }
                    }

                    // Row 3: Director & Top Cast
                    if (item.director.isNotBlank() || item.topCast.isNotEmpty()) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (item.director.isNotBlank()) {
                                Text(
                                    text = "Director: ${item.director}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.testTag("theatre_hero_director")
                                )
                            }
                            if (item.topCast.isNotEmpty()) {
                                Text(
                                    text = "Cast: ${item.topCast.joinToString(", ")}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .weight(1f, fill = false)
                                        .testTag("theatre_hero_cast")
                                )
                            }
                        }
                    }

                    // Row 4: Detailed Synopsis
                    if (item.overview.isNotBlank()) {
                        Text(
                            text = item.overview,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("theatre_hero_synopsis")
                        )
                    }

                    }

                    // Row 5: Full Functionality Actions flush with 192dp poster bottom edge & exempt from global scaling
                    val actionBtnShape = RoundedCornerShape(12.dp)
                    UnscaledChipScope {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.focusGroup()
                        ) {
                        Button(
                            onClick = onPlayTrailer,
                            shape = actionBtnShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier
                                .heightIn(min = 42.dp)
                                .tvSelectionOutline(shape = actionBtnShape, focusScale = 1.0f)
                                .testTag("discover_play_trailer_button")
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Trailer",
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }

                        OutlinedButton(
                            onClick = onToggleWatchlist,
                            shape = actionBtnShape,
                            border = BorderStroke(
                                1.dp,
                                if (isInWatchlist) TheatreStreamingGreen else MaterialTheme.colorScheme.outline
                            ),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier
                                .heightIn(min = 42.dp)
                                .tvSelectionOutline(shape = actionBtnShape, focusScale = 1.0f)
                                .testTag("discover_quick_watchlist_button")
                        ) {
                            Icon(
                                imageVector = if (isInWatchlist) Icons.Default.BookmarkAdded else Icons.Default.BookmarkAdd,
                                contentDescription = null,
                                tint = if (isInWatchlist) TheatreStreamingGreen else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isInWatchlist) "In Watchlist" else "+ Watchlist",
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }

                        OutlinedButton(
                            onClick = onToggleReminder,
                            shape = actionBtnShape,
                            border = BorderStroke(
                                1.dp,
                                if (isReminderSet) TheatreOnlyAmber else MaterialTheme.colorScheme.outline
                            ),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier
                                .heightIn(min = 42.dp)
                                .tvSelectionOutline(shape = actionBtnShape, focusScale = 1.0f)
                                .testTag("theatre_reminder_button")
                        ) {
                            Icon(
                                imageVector = if (isReminderSet) Icons.Default.NotificationsActive else Icons.Default.NotificationsNone,
                                contentDescription = null,
                                tint = if (isReminderSet) TheatreOnlyAmber else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isReminderSet) "Reminder Set" else "Release Reminder",
                                color = if (isReminderSet) TheatreOnlyAmber else MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                    }
                }
            }
        }
    }
}

@Composable
private fun TheatreGuidePosterCard(
    item: CuratedDiscoverItem,
    isSelected: Boolean,
    isReminderSet: Boolean,
    isInWatchlist: Boolean = false,
    isWatched: Boolean = false,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    onLongPress: () -> Unit = {}
) {
    val context = LocalContext.current
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val card = item.card
    val isCam = item.theatreAvailability == TheatreAvailabilityStatus.STREAMING_CAM || item.isCam
    val isStreaming = item.isStreamingNow

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFF151925),
        border = BorderStroke(
            width = if (isFocused) 2.5.dp else if (isSelected) 1.5.dp else 1.dp,
            color = when {
                isFocused -> Color.White
                isSelected -> MaterialTheme.colorScheme.primary
                else -> Color.White.copy(alpha = 0.10f)
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(2f / 3.05f)
            .onFocusChanged { if (it.isFocused) onFocused() }
            .tvLongPressOk(onLongPress = onLongPress)
            .tvFocusBorderOverlay(focused = isFocused, selected = isSelected, shape = RoundedCornerShape(14.dp))
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .testTag("poster_card_${card.key}")
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            val posterUrl = card.posterAt(342)
            if (!posterUrl.isNullOrBlank()) {
                val imageRequest = remember(posterUrl) {
                    ImageRequest.Builder(context)
                        .data(posterUrl)
                        .memoryCacheKey(posterUrl)
                        .diskCacheKey(posterUrl)
                        .memoryCachePolicy(CachePolicy.ENABLED)
                        .diskCachePolicy(CachePolicy.ENABLED)
                        .crossfade(false)
                        .build()
                }
                AsyncImage(
                    model = imageRequest,
                    contentDescription = card.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF1B2030)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.LocalMovies,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.4f),
                        modifier = Modifier.size(32.dp)
                    )
                }
            }

            // Bottom gradient scrim for readable metadata overlay
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.45f)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.55f to Color(0xCC0B0E16),
                            1f to Color(0xF50B0E16)
                        )
                    )
            )

            // Prominent red CAM badge or comedy/tragedy Theatrical Masks badge on top-left
            if (isCam) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = TheatreCamRed,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(7.dp)
                        .testTag("theatre_card_cam_${card.key}")
                ) {
                    Text(
                        text = "CAM",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            } else if (!isStreaming && item.theatreAvailability == TheatreAvailabilityStatus.IN_THEATERS_ONLY) {
                com.example.ui.theme.TheatricalReleaseBadge(
                    compactIconOnly = true,
                    testTag = "theatre_card_masks_${card.key}",
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(7.dp)
                )
            }

            // Availability status badge + clean icon-only Watchlist / Watched badges on top-right
            Column(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(7.dp),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (!isStreaming) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = Color(0xDD78350F),
                        border = BorderStroke(1.dp, TheatreOnlyAmber),
                        modifier = Modifier.testTag("theatre_card_status_${card.key}")
                    ) {
                        Text(
                            text = "In Theaters Only",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                if (isInWatchlist || isWatched) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isInWatchlist) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.94f),
                                shape = CircleShape,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)),
                                modifier = Modifier
                                    .size(22.dp)
                                    .testTag("watchlist_badge_${card.key}")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.Bookmark,
                                        contentDescription = "In Watchlist",
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                            }
                        }
                        if (isWatched) {
                            Surface(
                                color = Color(0xFF16A34A),
                                shape = CircleShape,
                                modifier = Modifier
                                    .size(22.dp)
                                    .testTag("watched_badge_${card.key}")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.CheckCircle,
                                        contentDescription = "Watched",
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Bottom info strip: title, release date, IMDb, trailer & reminder indicators
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = card.title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val sub = buildString {
                        val imdb = item.imdbRating.ifBlank {
                            card.imdb?.let { String.format(java.util.Locale.US, "%.1f", it) }.orEmpty()
                        }
                        if (imdb.isNotBlank()) append("★ $imdb")
                        if (item.mpaaRating.isNotBlank()) {
                            if (isNotEmpty()) append(" • ")
                            append(item.mpaaRating)
                        }
                    }
                    Text(
                        text = sub.ifBlank { item.expectedReleaseLabel.ifBlank { card.year?.toString().orEmpty() } },
                        style = MaterialTheme.typography.labelSmall,
                        color = TheatreImdbGold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (isReminderSet) {
                            Icon(
                                Icons.Default.NotificationsActive,
                                contentDescription = "Release reminder active",
                                tint = TheatreOnlyAmber,
                                modifier = Modifier
                                    .size(14.dp)
                                    .testTag("theatre_card_reminder_${card.key}")
                            )
                        }
                        if (!item.youtubeTrailerKey.isNullOrBlank()) {
                            Surface(
                                shape = CircleShape,
                                color = TheatreTrailerRed,
                                modifier = Modifier
                                    .size(16.dp)
                                    .testTag("discover_card_trailer_${card.key}")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Default.PlayArrow,
                                        contentDescription = "Trailer available",
                                        tint = Color.White,
                                        modifier = Modifier.size(11.dp)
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

/**
 * Inline playable YouTube trailer dialog embedded directly inside Theatre Guide.
 * Uses Android WebView loading `youtube-nocookie.com/embed/{key}` on device with a safe
 * fallback surface + "Open in YouTube TV" action and D-pad Back dismissal.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun InlineYouTubeTrailerModal(
    item: CuratedDiscoverItem,
    onDismiss: () -> Unit,
    onOpenExternalYouTube: () -> Unit
) {
    val youtubeKey = remember(item.youtubeTrailerKey) {
        YouTubeEmbedConfig.sanitizeVideoId(item.youtubeTrailerKey.orEmpty())
    }
    val isInspection = LocalInspectionMode.current
    var webViewFailed by remember(youtubeKey) { mutableStateOf(false) }
    var recoveryState by remember(youtubeKey) { mutableStateOf(YouTubeError153RecoveryState()) }
    var externalFallbackTriggered by remember(youtubeKey) { mutableStateOf(false) }

    androidx.compose.runtime.LaunchedEffect(recoveryState.shouldFallbackToExternal, youtubeKey) {
        if (recoveryState.shouldFallbackToExternal && !externalFallbackTriggered && youtubeKey.isNotBlank()) {
            externalFallbackTriggered = true
            webViewFailed = true
            onOpenExternalYouTube()
        }
    }

    var activeWebView by remember { mutableStateOf<WebView?>(null) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, activeWebView) {
        val observer = LifecycleEventObserver { _, event ->
            val wv = activeWebView ?: return@LifecycleEventObserver
            when (event) {
                Lifecycle.Event.ON_RESUME -> runCatching {
                    wv.onResume()
                    wv.resumeTimers()
                }
                Lifecycle.Event.ON_PAUSE -> runCatching {
                    wv.onPause()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        BackHandler(onBack = onDismiss)
        // Unclipped opaque container so hardware WebView video surfaces render cleanly on Android 14 TV.
        Column(
            modifier = Modifier
                .fillMaxWidth(0.86f)
                .fillMaxHeight(0.84f)
                .background(Color.Black)
                .testTag("theatre_inline_trailer_modal")
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF0A0D14))
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${item.card.title} — Official Trailer",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("theatre_inline_trailer_title")
                    )
                    Text(
                        text = "YouTube Inline Player • Press Back to close",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF94A3B8)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onOpenExternalYouTube,
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .tvSelectionOutline(shape = RoundedCornerShape(10.dp))
                            .testTag("theatre_inline_trailer_external_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Open in YouTube TV", color = Color.White)
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .tvSelectionOutline(shape = CircleShape)
                            .testTag("theatre_inline_trailer_close_button")
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Close trailer", tint = Color.White)
                    }
                }
            }

            // Inline YouTube Player Viewport (unclipped over opaque black backing)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(Color.Black),
                contentAlignment = Alignment.Center
            ) {
                if (youtubeKey.isNotBlank() && !isInspection && !webViewFailed && !recoveryState.shouldFallbackToExternal) {
                    val isRobolectric = remember {
                        android.os.Build.FINGERPRINT.equals("robolectric", ignoreCase = true)
                    }
                    if (isRobolectric) {
                        InlineTrailerPreviewFallback(
                            title = item.card.title,
                            youtubeKey = youtubeKey,
                            backdropUrl = "",
                            onOpenExternalYouTube = onOpenExternalYouTube
                        )
                    } else {
                        androidx.compose.runtime.key(youtubeKey, recoveryState.attempt, recoveryState.origin) {
                            AndroidView(
                                factory = { ctx ->
                                    runCatching {
                                        WebView(ctx).apply {
                                            activeWebView = this
                                            configureAndLoadYouTubeTrailerWebView(
                                                webView = this,
                                                videoId = youtubeKey,
                                                origin = recoveryState.origin,
                                                onPlaybackError = { code ->
                                                    recoveryState = recoveryState.onPlaybackError(code)
                                                }
                                            )
                                        }
                                    }.getOrElse {
                                        recoveryState = recoveryState.onPlaybackError(YouTubeEmbedConfig.ERROR_PLAYER_CONFIG_153)
                                        android.view.View(ctx)
                                    }
                                },
                                onRelease = { view ->
                                    if (view is WebView) {
                                        if (activeWebView === view) activeWebView = null
                                        releaseYouTubeTrailerWebView(view)
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("theatre_inline_trailer_webview")
                            )
                        }
                    }
                } else {
                    InlineTrailerPreviewFallback(
                        title = item.card.title,
                        youtubeKey = youtubeKey,
                        backdropUrl = "",
                        onOpenExternalYouTube = onOpenExternalYouTube
                    )
                }
            }
        }
    }
}

@Composable
private fun InlineTrailerPreviewFallback(
    title: String,
    youtubeKey: String,
    backdropUrl: String,
    onOpenExternalYouTube: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .testTag("theatre_inline_trailer_player_surface"),
        contentAlignment = Alignment.Center
    ) {
        if (backdropUrl.isNotBlank()) {
            AsyncImage(
                model = backdropUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.65f))
            )
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(shape = CircleShape, color = TheatreTrailerRed, modifier = Modifier.size(64.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(36.dp))
                }
            }
            Text(
                text = "Playing YouTube Trailer: $title",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            if (youtubeKey.isNotBlank()) {
                Text(
                    text = "youtube.com/watch?v=$youtubeKey",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color(0xFF94A3B8)
                )
            }
            Button(
                onClick = onOpenExternalYouTube,
                colors = ButtonDefaults.buttonColors(containerColor = TheatreTrailerRed)
            ) {
                Text("Launch Fullscreen in YouTube TV")
            }
        }
    }
}

private fun formatTheatreRuntime(minutes: Int): String {
    if (minutes <= 0) return ""
    return com.example.data.repository.MetadataRepository.formatRuntimeHrMin(minutes)
}
