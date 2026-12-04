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
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.BookmarkAdded
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.repository.CuratedDiscoverItem
import com.example.data.repository.DiscoverCategory
import com.example.data.repository.MetadataRepository
import com.example.data.repository.WatchProgressRepository
import com.example.ember.EmberCard
import com.example.ember.EmberFilters
import com.example.ember.EmberUiState
import com.example.ember.FocusedMediaFocusMode
import com.example.ember.FocusedMediaHeroUiModel
import com.example.ui.components.tvFocusBorderOverlay
import com.example.ui.components.tvSelectionOutline
import kotlinx.coroutines.delay
import java.util.Locale

private val DiscoverImdbGold = Color(0xFFF5C518)
private val DiscoverTrailerRed = Color(0xFFE11D48)

@Composable
fun EmberDiscoverScreen(
    state: EmberUiState,
    onSelectCategory: (String, DiscoverCategory) -> Unit,
    onQueryChange: (String) -> Unit,
    onUpdateFilters: ((EmberFilters) -> EmberFilters) -> Unit,
    onResetFilters: () -> Unit,
    onRefresh: () -> Unit,
    onOpenTitle: (EmberCard) -> Unit,
    onItemFocused: (CuratedDiscoverItem) -> Unit,
    onQuickToggleWatchlist: (EmberCard) -> Unit,
    onPlayTrailer: (CuratedDiscoverItem) -> Unit,
    onShowMessage: (String) -> Unit,
    onOpenTraktFilters: (() -> Unit)? = null,
    onSelectTheatreFilter: (String) -> Unit = {},
    onToggleReleaseReminder: (CuratedDiscoverItem) -> Unit = {},
    onOpenInlineTrailer: (CuratedDiscoverItem) -> Unit = onPlayTrailer,
    onCloseInlineTrailer: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isBuiltinCollection = state.discoverCategory.isBuiltinCollection
    val isShowMode = !state.discoverMediaType.equals("movie", ignoreCase = true)

    // Render dedicated Nabo-style Theatre Guide for Discover -> Movies -> In Theatres Now
    if (state.discoverCategory == DiscoverCategory.IN_THEATRES_NOW && !isShowMode) {
        EmberTheatreGuideScreen(
            state = state,
            onSelectFilter = onSelectTheatreFilter,
            onQueryChange = onQueryChange,
            onRefresh = onRefresh,
            onOpenTitle = onOpenTitle,
            onItemFocused = onItemFocused,
            onQuickToggleWatchlist = onQuickToggleWatchlist,
            onToggleReleaseReminder = onToggleReleaseReminder,
            onOpenInlineTrailer = onOpenInlineTrailer,
            onCloseInlineTrailer = onCloseInlineTrailer,
            onPlayExternalTrailer = onPlayTrailer,
            onOpenTraktFilters = onOpenTraktFilters,
            modifier = modifier
        )
        return
    }

    val isComingSoonOrInTheatres = state.discoverCategory == DiscoverCategory.COMING_SOON ||
        state.discoverCategory == DiscoverCategory.IN_THEATRES_NOW
    val availableCategories = remember(isShowMode, isBuiltinCollection) {
        if (isBuiltinCollection) {
            listOf(DiscoverCategory.SEASONAL_PICKS, DiscoverCategory.HALLMARK)
        } else {
            DiscoverCategory.categoriesFor(isShowMode)
        }
    }

    val keyboardController = LocalSoftwareKeyboardController.current
    val hostView = LocalView.current
    var isSearchEditing by remember { mutableStateOf(false) }
    var hasSearchFieldFocusedOnce by remember { mutableStateOf(false) }
    var isAdvancedFiltersExpanded by remember { mutableStateOf(false) }
    val searchFocusRequester = remember { FocusRequester() }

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
                onShowMessage("Filtering Discover for \"$spoken\"")
            }
        }
    }

    LaunchedEffect(isSearchEditing) {
        if (isSearchEditing) {
            hasSearchFieldFocusedOnce = false
            delay(60L)
            runCatching { searchFocusRequester.requestFocus() }
            showTvKeyboard()
        }
    }

    // Unified Search & Filter pipeline across Recommended for You and all Discover views
    val watchedKeys = remember(
        state.movieWatchedMap,
        state.showWatchedMap,
        state.traktWatchedMovieKeys,
        state.traktWatchedShowKeys
    ) { state.watchedMediaKeys() }
    val filteredItems = remember(
        state.discoverItems,
        state.discoverQuery,
        state.discoverFilters,
        watchedKeys,
        state.watchlistMediaKeys
    ) {
        com.example.ember.EmberCardFilterEngine.filterDiscoverItems(
            items = state.discoverItems,
            query = state.discoverQuery,
            filters = state.discoverFilters,
            watchedKeys = watchedKeys,
            watchlistedKeys = state.watchlistMediaKeys
        )
    }

    val focusedItem = remember(state.focusedDiscoverItem, filteredItems) {
        state.focusedDiscoverItem?.takeIf { f -> filteredItems.any { it.card.key == f.card.key } }
            ?: filteredItems.firstOrNull()
    }

    LaunchedEffect(filteredItems.firstOrNull()?.card?.key, state.focusedDiscoverItem?.card?.key) {
        if (state.focusedDiscoverItem == null && filteredItems.isNotEmpty()) {
            onItemFocused(filteredItems.first())
        }
    }

    val resolvedHero: FocusedMediaHeroUiModel? = remember(state.focusedDiscoverHero, focusedItem) {
        val existing = state.focusedDiscoverHero
        if (existing != null && (focusedItem == null || existing.cardKey == focusedItem.card.key)) {
            existing
        } else {
            focusedItem?.let { item ->
                val card = item.card
                FocusedMediaHeroUiModel(
                    cardKey = card.key,
                    title = card.title,
                    isShow = card.isShow,
                    yearDisplay = card.year?.toString().orEmpty(),
                    imdbRating = item.imdbRating.ifBlank {
                        card.imdb?.takeIf { it > 0.0 }?.let { String.format(Locale.US, "%.1f", it) }.orEmpty()
                    },
                    description = item.overview,
                    runtimeDisplay = MetadataRepository.formatRuntimeCompact(card.runtime ?: 0),
                    originalAirDate = item.expectedReleaseLabel.ifBlank {
                        WatchProgressRepository.formatIsoAirDate(item.releaseDate)
                    },
                    posterUrl = card.posterAt(342),
                    focusMode = if (card.isShow) FocusedMediaFocusMode.TOP_LEVEL_SHOW else FocusedMediaFocusMode.MOVIE,
                    focusKey = "discover:${card.key}"
                )
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .testTag("ember_discover_screen"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // 1. Compact Header + Full Search Bar + Voice Search + Refresh (padded end=152.dp for Clock/Date)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(end = 152.dp)
                .focusGroup(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(9.dp),
                modifier = Modifier.testTag("discover_header_badge")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Explore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = if (isBuiltinCollection) {
                            state.discoverCategory.label
                        } else {
                            "${if (isShowMode) "TV Shows" else "Movies"} • ${state.discoverCategory.displayLabel(isShowMode)}"
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1
                    )
                }
            }

            if (isSearchEditing) {
                OutlinedTextField(
                    value = state.discoverQuery,
                    onValueChange = onQueryChange,
                    textStyle = MaterialTheme.typography.bodySmall.copy(color = Color.White),
                    placeholder = {
                        Text(
                            "Search Discover titles…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f),
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f),
                        cursorColor = MaterialTheme.colorScheme.primary
                    ),
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(15.dp)
                        )
                    },
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                if (state.discoverQuery.isNotEmpty()) {
                                    onQueryChange("")
                                } else {
                                    isSearchEditing = false
                                    keyboardController?.hide()
                                }
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Clear,
                                contentDescription = "Clear search",
                                tint = Color.White,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            isSearchEditing = false
                            keyboardController?.hide()
                        }
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(searchFocusRequester)
                        .onFocusChanged { focusState ->
                            if (focusState.isFocused || focusState.hasFocus) {
                                hasSearchFieldFocusedOnce = true
                                showTvKeyboard()
                            } else if (hasSearchFieldFocusedOnce) {
                                isSearchEditing = false
                            }
                        }
                        .onPreviewKeyEvent { ev ->
                            when {
                                ev.type == KeyEventType.KeyDown && ev.key == Key.Back -> {
                                    isSearchEditing = false
                                    keyboardController?.hide()
                                    true
                                }
                                ev.type == KeyEventType.KeyDown &&
                                    (ev.key == Key.DirectionCenter || ev.key == Key.Enter) -> {
                                    showTvKeyboard()
                                    false
                                }
                                else -> false
                            }
                        }
                        .tvSelectionOutline(shape = RoundedCornerShape(9.dp))
                        .testTag("discover_search_input")
                )
            } else {
                val searchInteraction = remember { MutableInteractionSource() }
                val searchFocused by searchInteraction.collectIsFocusedAsState()
                Surface(
                    onClick = {
                        hasSearchFieldFocusedOnce = false
                        isSearchEditing = true
                        showTvKeyboard()
                    },
                    interactionSource = searchInteraction,
                    shape = RoundedCornerShape(9.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 32.dp)
                        .tvFocusBorderOverlay(focused = searchFocused, shape = RoundedCornerShape(9.dp))
                        .testTag("discover_search_trigger")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = "Search Discover",
                            tint = Color.White,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = state.discoverQuery.ifBlank { "Search Discover titles…" },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (state.discoverQuery.isBlank()) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                Color.White
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            val voiceInteraction = remember { MutableInteractionSource() }
            val voiceFocused by voiceInteraction.collectIsFocusedAsState()
            Surface(
                onClick = {
                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        putExtra(RecognizerIntent.EXTRA_PROMPT, "Say a title to filter Discover")
                    }
                    try {
                        voiceLauncher.launch(intent)
                    } catch (_: ActivityNotFoundException) {
                        onShowMessage("Voice search is not available on this device.")
                    }
                },
                interactionSource = voiceInteraction,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                modifier = Modifier
                    .size(32.dp)
                    .tvFocusBorderOverlay(focused = voiceFocused, shape = CircleShape)
                    .testTag("discover_voice_search_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Mic,
                        contentDescription = "Voice search",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            val refreshInteraction = remember { MutableInteractionSource() }
            val refreshFocused by refreshInteraction.collectIsFocusedAsState()
            Surface(
                onClick = onRefresh,
                interactionSource = refreshInteraction,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                modifier = Modifier
                    .size(32.dp)
                    .tvFocusBorderOverlay(focused = refreshFocused, shape = CircleShape)
                    .testTag("discover_refresh_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Refresh Discover",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            if (onOpenTraktFilters != null) {
                OutlinedButton(
                    onClick = onOpenTraktFilters,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 3.dp),
                    modifier = Modifier
                        .heightIn(min = 32.dp)
                        .tvSelectionOutline(shape = RoundedCornerShape(18.dp))
                        .testTag("open_trakt_filters_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Tune,
                        contentDescription = "Open Filters",
                        tint = Color.White,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = if (state.discoverFilters.activeFilterCount > 0) {
                            "Filters (${state.discoverFilters.activeFilterCount})"
                        } else {
                            "Filters"
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = Color.White
                    )
                }
            }
        }

        // 2. Discover Category Chips + inline Filters fallback (no redundant media pills or duplicate Filters button)
        EmberBasicAndAdvancedFilterBar(
            filters = state.discoverFilters,
            facets = state.facets,
            isAdvancedExpanded = isAdvancedFiltersExpanded,
            onToggleAdvanced = {
                if (onOpenTraktFilters != null) onOpenTraktFilters()
                else isAdvancedFiltersExpanded = !isAdvancedFiltersExpanded
            },
            onUpdateFilters = onUpdateFilters,
            onResetFilters = onResetFilters,
            showResetAction = state.discoverQuery.isNotBlank() || state.discoverFilters.advancedFilterCount > 0,
            showMediaPills = isBuiltinCollection,
            showSliderButton = onOpenTraktFilters == null,
            trailingActions = {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    items(availableCategories, key = { it.key }) { cat ->
                        val selected = state.discoverCategory == cat
                        val catInteraction = remember { MutableInteractionSource() }
                        val catFocused by catInteraction.collectIsFocusedAsState()
                        val chipShape = RoundedCornerShape(14.dp)
                        Surface(
                            onClick = { onSelectCategory(state.discoverMediaType, cat) },
                            interactionSource = catInteraction,
                            shape = chipShape,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(
                                1.dp,
                                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                            ),
                            modifier = Modifier
                                .heightIn(min = 28.dp)
                                .tvFocusBorderOverlay(focused = catFocused, shape = chipShape)
                                .testTag("discover_category_chip_${cat.key}")
                        ) {
                            Text(
                                text = cat.displayLabel(isShowMode),
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) MaterialTheme.colorScheme.onPrimary else Color.White,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }
        )

        // 3. Permanent Top Focused-Item Info Banner (reusing NaboFocusedHeroBanner)
        NaboFocusedHeroBanner(
            hero = resolvedHero,
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.24f)
                .heightIn(min = 128.dp, max = 166.dp)
        )

        // 4. Focused-Item Quick Action Strip: Add to Watchlist, Milestone Badge, Coming Soon / In Theatres IMDb + Release Date + Play Trailer
        focusedItem?.let { item ->
            val mediaKey = item.card.toProgressMediaKey()
            val isInWatchlist = mediaKey in state.watchlistMediaKeys
            val resolvedMilestone = item.milestoneBadgeLabel
                ?: state.episodeMilestonesByShowKey[mediaKey]?.primaryLabel

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .focusGroup()
                    .testTag("discover_focused_action_bar"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val wlInteraction = remember { MutableInteractionSource() }
                val wlFocused by wlInteraction.collectIsFocusedAsState()
                Button(
                    onClick = { onQuickToggleWatchlist(item.card) },
                    interactionSource = wlInteraction,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier
                        .heightIn(min = 34.dp)
                        .tvFocusBorderOverlay(focused = wlFocused, shape = RoundedCornerShape(18.dp))
                        .testTag("discover_quick_watchlist_button")
                ) {
                    Icon(
                        imageVector = if (isInWatchlist) Icons.Default.BookmarkAdded else Icons.Default.BookmarkAdd,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = if (isInWatchlist) "In Watchlist" else "Add to Watchlist",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                val openInteraction = remember { MutableInteractionSource() }
                val openFocused by openInteraction.collectIsFocusedAsState()
                OutlinedButton(
                    onClick = { onOpenTitle(item.card) },
                    interactionSource = openInteraction,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier
                        .heightIn(min = 34.dp)
                        .tvFocusBorderOverlay(focused = openFocused, shape = RoundedCornerShape(18.dp))
                        .testTag("discover_open_details_button")
                ) {
                    Icon(Icons.Default.Info, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "Details",
                        style = MaterialTheme.typography.labelSmall
                    )
                }

                if (isComingSoonOrInTheatres) {
                    val trailerInteraction = remember { MutableInteractionSource() }
                    val trailerFocused by trailerInteraction.collectIsFocusedAsState()
                    Surface(
                        onClick = { onPlayTrailer(item) },
                        interactionSource = trailerInteraction,
                        shape = RoundedCornerShape(18.dp),
                        color = DiscoverTrailerRed,
                        modifier = Modifier
                            .heightIn(min = 34.dp)
                            .tvFocusBorderOverlay(focused = trailerFocused, shape = RoundedCornerShape(18.dp))
                            .testTag("discover_play_trailer_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = "Play Trailer",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Play Trailer",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }

                    val releaseLabel = item.expectedReleaseLabel.ifBlank {
                        WatchProgressRepository.formatIsoAirDate(item.releaseDate)
                    }.ifBlank { "TBA" }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                        modifier = Modifier.testTag("discover_release_date_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CalendarMonth,
                                contentDescription = "Expected release date",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = if (state.discoverCategory == DiscoverCategory.IN_THEATRES_NOW) {
                                    "In Theatres • $releaseLabel"
                                } else {
                                    "Expected: $releaseLabel"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                maxLines = 1
                            )
                        }
                    }

                    val imdbScore = item.imdbRating.ifBlank {
                        item.card.imdb?.takeIf { it > 0.0 }?.let { String.format(Locale.US, "%.1f", it) }.orEmpty()
                    }
                    if (imdbScore.isNotBlank() || item.imdbId.isNotBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, DiscoverImdbGold.copy(alpha = 0.55f)),
                            modifier = Modifier.testTag("discover_imdb_info_pill")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Star,
                                    contentDescription = "IMDb rating",
                                    tint = DiscoverImdbGold,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = buildString {
                                        append("IMDb ")
                                        if (imdbScore.isNotBlank()) append(imdbScore)
                                        if (item.imdbId.isNotBlank()) {
                                            if (imdbScore.isNotBlank()) append(" • ")
                                            append(item.imdbId)
                                        }
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                if (!resolvedMilestone.isNullOrBlank()) {
                    val milestoneColor = when {
                        resolvedMilestone.contains("SERIES PREMIERE", true) -> Color(0xFF059669)
                        resolvedMilestone.contains("SEASON PREMIERE", true) -> Color(0xFF0284C7)
                        resolvedMilestone.contains("SERIES FINALE", true) -> Color(0xFFDC2626)
                        else -> Color(0xFFD97706)
                    }
                    Surface(
                        color = milestoneColor,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.testTag("discover_focused_milestone_pill")
                    ) {
                        Text(
                            text = resolvedMilestone,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                Spacer(Modifier.weight(1f))
                Text(
                    text = "${filteredItems.size} titles",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // 5. Compact 20%-Reduced 2:3 Poster Grid with Available-Only Unwatched Badges, Premiere/Finale Badges, and Quick Watchlist Actions
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                state.isDiscoverLoading && filteredItems.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(32.dp))
                            Text(
                                text = "Loading ${state.discoverCategory.displayLabel(isShowMode)}…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                filteredItems.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = state.discoverError
                                    ?: "No titles match your current Discover search and filters.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = onRefresh,
                                modifier = Modifier
                                    .heightIn(min = 44.dp)
                                    .tvSelectionOutline(shape = RoundedCornerShape(22.dp))
                            ) {
                                Text("Refresh")
                            }
                        }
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
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 20.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("discover_poster_grid")
                    ) {
                        items(filteredItems, key = { it.card.key }) { item ->
                            val mediaKey = item.card.toProgressMediaKey()
                            val isSaved = mediaKey in state.watchlistMediaKeys
                            val milestoneLabel = item.milestoneBadgeLabel
                                ?: state.episodeMilestonesByShowKey[mediaKey]?.primaryLabel
                            val subtitleOverride = if (isComingSoonOrInTheatres) {
                                item.expectedReleaseLabel.ifBlank {
                                    WatchProgressRepository.formatIsoAirDate(item.releaseDate)
                                }.ifBlank { null }
                            } else {
                                null
                            }

                            Column(
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                EmberPosterCard(
                                    card = item.card,
                                    unwatchedCount = state.unwatchedEpisodeCounts[mediaKey] ?: 0,
                                    progressFraction = state.movieProgressMap[mediaKey] ?: 0f,
                                    isWatched = mediaKey in watchedKeys || item.card.key in watchedKeys,
                                    compact = true,
                                    milestoneBadgeText = milestoneLabel,
                                    subtitleOverride = subtitleOverride,
                                    onFocused = { onItemFocused(item) },
                                    onClick = { onOpenTitle(item.card) }
                                )

                                // Quick per-item "+ Watchlist" / "Saved" action (plus Trailer icon on Coming Soon / In Theatres)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    val cardWlInteraction = remember { MutableInteractionSource() }
                                    val cardWlFocused by cardWlInteraction.collectIsFocusedAsState()
                                    val btnShape = RoundedCornerShape(6.dp)
                                    Surface(
                                        onClick = {
                                            onItemFocused(item)
                                            onQuickToggleWatchlist(item.card)
                                        },
                                        interactionSource = cardWlInteraction,
                                        shape = btnShape,
                                        color = if (isSaved) {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surfaceVariant
                                        },
                                        border = BorderStroke(
                                            1.dp,
                                            if (isSaved) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 24.dp)
                                            .tvFocusBorderOverlay(focused = cardWlFocused, shape = btnShape)
                                            .testTag("discover_card_watchlist_${item.card.key}")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 3.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.Center
                                        ) {
                                            Icon(
                                                imageVector = if (isSaved) Icons.Default.BookmarkAdded else Icons.Default.BookmarkAdd,
                                                contentDescription = if (isSaved) "Remove ${item.card.title} from watchlist" else "Add ${item.card.title} to watchlist",
                                                tint = if (isSaved) MaterialTheme.colorScheme.onPrimaryContainer else Color.White,
                                                modifier = Modifier.size(11.dp)
                                            )
                                            Spacer(Modifier.width(2.dp))
                                            Text(
                                                text = if (isSaved) "Saved" else "List",
                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 7.5.sp),
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (isSaved) MaterialTheme.colorScheme.onPrimaryContainer else Color.White,
                                                maxLines = 1
                                            )
                                        }
                                    }

                                    if (isComingSoonOrInTheatres) {
                                        val cardTrInteraction = remember { MutableInteractionSource() }
                                        val cardTrFocused by cardTrInteraction.collectIsFocusedAsState()
                                        Surface(
                                            onClick = {
                                                onItemFocused(item)
                                                onPlayTrailer(item)
                                            },
                                            interactionSource = cardTrInteraction,
                                            shape = btnShape,
                                            color = DiscoverTrailerRed.copy(alpha = 0.9f),
                                            modifier = Modifier
                                                .size(24.dp)
                                                .tvFocusBorderOverlay(focused = cardTrFocused, shape = btnShape)
                                                .testTag("discover_card_trailer_${item.card.key}")
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Default.PlayArrow,
                                                    contentDescription = "Play trailer for ${item.card.title}",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(13.dp)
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
        }
    }
}
