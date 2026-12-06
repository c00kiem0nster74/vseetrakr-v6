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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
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
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.repository.MetadataRepository
import com.example.data.repository.WatchProgressRepository
import com.example.ember.ContinueWatchingRailItem
import com.example.ember.ContinueWatchingSorter
import com.example.ember.EmberCard
import com.example.ember.EmberCardFilterEngine
import com.example.ember.EmberFilters
import com.example.ember.EmberUiState
import com.example.ember.FocusedMediaFocusMode
import com.example.ember.FocusedMediaHeroUiModel
import com.example.ui.components.tvFocusBorderOverlay
import com.example.ui.components.tvSelectionOutline
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

private val HeroImdbGold = Color(0xFFF5C518)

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
    onQuickMarkWatched: (EmberCard) -> Unit = {},
    onQuickToggleWatchlist: (EmberCard) -> Unit = {},
    onQuickWatchHeatVod: (EmberCard) -> Unit = {},
    onQuickWatchVodUltra: (EmberCard) -> Unit = {}
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    val hostView = LocalView.current
    var isSearchEditing by remember { mutableStateOf(false) }
    var hasSearchFieldFocusedOnce by remember { mutableStateOf(false) }
    var isAdvancedFiltersExpanded by remember { mutableStateOf(false) }
    var showCustomizeRailsDialog by remember { mutableStateOf(false) }
    var quickMenuCard by remember { mutableStateOf<EmberCard?>(null) }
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
                onShowMessage("Searching \"$spoken\"")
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

    // Filter Continue Watching items according to the active Shows / Movies / Media + Hide CAM filter
    val filteredContinueWatching = remember(state.continueWatchingItems, state.filters.type, state.filters.hideCam) {
        state.continueWatchingItems.filter { item ->
            val matchesType = when (state.filters.type) {
                "show" -> item.card.isShow
                "movie" -> !item.card.isShow
                else -> true
            }
            matchesType && state.filters.matchesCamPolicy(item.card)
        }
    }

    // Auto-trigger TMDB overview fetch if the Home screen opens with items before any card has received D-pad focus
    val initialAutoFocusKey = remember(
        state.focusedHomeHero?.focusKey,
        filteredContinueWatching.firstOrNull()?.card?.key,
        state.cards.firstOrNull()?.key
    ) {
        if (state.focusedHomeHero != null) null
        else filteredContinueWatching.firstOrNull()?.let { "cw:${it.card.key}" }
            ?: state.cards.firstOrNull()?.let { "card:${it.key}" }
    }
    LaunchedEffect(initialAutoFocusKey) {
        if (initialAutoFocusKey != null) {
            val firstCw = filteredContinueWatching.firstOrNull()
            if (firstCw != null) {
                onContinueWatchingFocused(firstCw)
            } else {
                state.cards.firstOrNull()?.let { onCardFocused(it) }
            }
        }
    }

    // Resolve the permanent top Hero Banner model (falling back cleanly to first Continue Watching or catalog card)
    val resolvedHero: FocusedMediaHeroUiModel? = remember(
        state.focusedHomeHero,
        state.focusedHomeCard,
        state.focusedHomeWatchSummary,
        filteredContinueWatching,
        state.cards,
        state.movieProgressMap,
        state.movieWatchedMap
    ) {
        state.focusedHomeHero ?: run {
            val focusedCard = state.focusedHomeCard
            val firstCw = filteredContinueWatching.firstOrNull()
            val fallbackCard = focusedCard ?: firstCw?.card ?: state.cards.firstOrNull()
            fallbackCard?.let { card ->
                val isCwEpisodeFallback = focusedCard == null &&
                    firstCw != null &&
                    firstCw.card.key == card.key &&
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
                    episodeCode = if (isCwEpisodeFallback) {
                        "S${firstCw!!.seasonNumber ?: 1} E${firstCw.episodeNumber}"
                    } else "",
                    episodeName = if (isCwEpisodeFallback) {
                        firstCw!!.episodeTitle.ifBlank { firstCw.subtitle.orEmpty() }
                    } else "",
                    description = if (isCwEpisodeFallback) firstCw!!.episodeOverview else "",
                    runtimeDisplay = MetadataRepository.formatRuntimeCompact(
                        if (isCwEpisodeFallback && firstCw!!.episodeRuntimeMinutes > 0) firstCw.episodeRuntimeMinutes
                        else (card.runtime ?: 0)
                    ),
                    originalAirDate = if (isCwEpisodeFallback && firstCw!!.episodeAirDate.isNotBlank()) {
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
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .testTag("ember_home_screen"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Single-Row 36.dp Top Bar: [Shows | Movies | Media] left, [Filters] + white [Search] center, [Date • Time] top-right
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp)
                .padding(end = 176.dp)
                .focusGroup()
                .testTag("ember_home_top_bar"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MediaTypeSegmentedPills(
                selectedType = state.filters.type,
                onSelectType = { chosen -> onUpdateFilters { it.copy(type = chosen) } }
            )

            Spacer(Modifier.weight(1f))

            if (onOpenTraktFilters != null) {
                val filterInteraction = remember { MutableInteractionSource() }
                val filterFocused by filterInteraction.collectIsFocusedAsState()
                val activeCount = state.filters.activeFilterCount
                Surface(
                    onClick = onOpenTraktFilters,
                    interactionSource = filterInteraction,
                    shape = RoundedCornerShape(50),
                    color = if (activeCount > 0) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(
                        1.dp,
                        if (activeCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                    ),
                    modifier = Modifier
                        .height(34.dp)
                        .tvFocusBorderOverlay(focused = filterFocused, shape = RoundedCornerShape(50))
                        .testTag("open_trakt_filters_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = "Open Filters",
                            tint = Color.White,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = if (activeCount > 0) "Filters ($activeCount)" else "Filters",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                    }
                }
            }

            if (isSearchEditing || state.query.isNotBlank()) {
                OutlinedTextField(
                    value = state.query,
                    onValueChange = onQueryChange,
                    textStyle = MaterialTheme.typography.labelMedium.copy(color = Color.White),
                    placeholder = {
                        Text(
                            "Search titles, actors…",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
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
                                if (state.query.isNotEmpty()) {
                                    onQueryChange("")
                                } else {
                                    isSearchEditing = false
                                    keyboardController?.hide()
                                }
                            },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Clear,
                                contentDescription = "Clear search",
                                tint = Color.White,
                                modifier = Modifier.size(14.dp)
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
                        .width(230.dp)
                        .height(36.dp)
                        .focusRequester(searchFocusRequester)
                        .onFocusChanged { focusState ->
                            if (focusState.isFocused || focusState.hasFocus) {
                                hasSearchFieldFocusedOnce = true
                                showTvKeyboard()
                            } else if (hasSearchFieldFocusedOnce && state.query.isBlank()) {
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
                        .tvSelectionOutline(shape = RoundedCornerShape(18.dp))
                        .testTag("ember_search_input")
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
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .height(34.dp)
                        .tvFocusBorderOverlay(focused = searchFocused, shape = RoundedCornerShape(50))
                        .testTag("ember_search_trigger")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = "Search",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Search",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }

            // Compact white Voice Search button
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
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .size(34.dp)
                    .tvFocusBorderOverlay(focused = voiceFocused, shape = CircleShape)
                    .testTag("ember_voice_search_button")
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

            // Compact white Refresh button
            val refreshInteraction = remember { MutableInteractionSource() }
            val refreshFocused by refreshInteraction.collectIsFocusedAsState()
            Surface(
                onClick = onRefresh,
                interactionSource = refreshInteraction,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .size(34.dp)
                    .tvFocusBorderOverlay(focused = refreshFocused, shape = CircleShape)
                    .testTag("ember_refresh_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Refresh catalog",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            if (state.homeRailConfigs.isNotEmpty() || state.syncedWatchlists.isNotEmpty()) {
                val railsInteraction = remember { MutableInteractionSource() }
                val railsFocused by railsInteraction.collectIsFocusedAsState()
                Surface(
                    onClick = { showCustomizeRailsDialog = true },
                    interactionSource = railsInteraction,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .size(34.dp)
                        .tvFocusBorderOverlay(focused = railsFocused, shape = CircleShape)
                        .testTag("customize_home_rails_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.DashboardCustomize,
                            contentDescription = "Home Rails",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            if (state.query.isNotBlank() || state.filters.advancedFilterCount > 0) {
                TextButton(
                    onClick = onResetFilters,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier
                        .height(34.dp)
                        .tvSelectionOutline(shape = RoundedCornerShape(18.dp))
                        .testTag("reset_filters_button")
                ) {
                    Text(
                        text = "Reset",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White
                    )
                }
            }
        }

        // Borderless Ambient Hero Zone (~32% height) fading seamlessly into #0E1014 canvas
        NaboFocusedHeroBanner(
            hero = resolvedHero,
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.32f)
                .heightIn(min = 160.dp)
        )

        if (state.isCatalogLoading) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
            )
        }

        // Lower ~75% scrollable area: Continue Watching (mandatory #1 rail) -> Customizable Watchlist Rails -> Catalog Grid
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            val isDefaultBrowseMode = state.query.isBlank() && state.filters.advancedFilterCount == 0
            val activeFilterLabel = when (state.filters.type) {
                "show" -> "Shows"
                "movie" -> "Movies"
                else -> "All Media"
            }
            val watchedKeys = remember(
                state.movieWatchedMap,
                state.showWatchedMap,
                state.traktWatchedMovieKeys,
                state.traktWatchedShowKeys
            ) { state.watchedMediaKeys() }
            val visibleCustomRails = remember(
                state.homeWatchlistRails,
                state.query,
                state.filters,
                watchedKeys,
                state.watchlistMediaKeys
            ) {
                state.homeWatchlistRails.mapNotNull { rail ->
                    val filteredItems = EmberCardFilterEngine.filterAndSort(
                        cards = rail.items,
                        query = state.query,
                        filters = state.filters,
                        watchedKeys = watchedKeys,
                        watchlistedKeys = state.watchlistMediaKeys
                    )
                    if (isDefaultBrowseMode) {
                        if (filteredItems.isEmpty() && !rail.isBuiltinCurated) null
                        else rail.copy(items = filteredItems)
                    } else {
                        // During active Search or Advanced Filters, keep curated/watchlist rails that have hits!
                        if (filteredItems.isEmpty()) null else rail.copy(items = filteredItems)
                    }
                }
            }
            val visibleCatalogCards = remember(state.cards, state.filters, watchedKeys, state.watchlistMediaKeys) {
                EmberCardFilterEngine.filterAndSort(
                    cards = state.cards,
                    query = "", // API already filtered catalog cards by state.query
                    filters = state.filters,
                    watchedKeys = watchedKeys,
                    watchlistedKeys = state.watchlistMediaKeys
                )
            }

            // Strict TV D-Pad Vertical & Horizontal Rail Focus Lock + Pinned Active Rail Header Tracking
            val railFocusScope = rememberCoroutineScope()
            val railCardRequesters = remember { mutableMapOf<String, FocusRequester>() }
            val railRowStates = remember { mutableMapOf<String, LazyListState>() }
            val railLastFocusedIndex = remember { mutableMapOf<String, Int>() }
            val firstCatalogCardRequester = remember { FocusRequester() }
            var activeRailKey by remember { mutableStateOf<String?>(null) }

            val railHeaderDescriptors = remember(
                isDefaultBrowseMode,
                activeFilterLabel,
                filteredContinueWatching.size,
                visibleCustomRails,
                visibleCatalogCards.size,
                state.query
            ) {
                buildList {
                    var gridIdx = 0
                    if (isDefaultBrowseMode) {
                        add(
                            HomeRailHeaderMeta(
                                railKey = "continue_watching",
                                title = "Continue Watching",
                                itemCount = filteredContinueWatching.size,
                                badgeLabel = activeFilterLabel,
                                isContinueWatching = true,
                                isVipList = false,
                                isBuiltinCurated = false,
                                gridIndex = gridIdx
                            )
                        )
                        gridIdx += 1
                    }
                    visibleCustomRails.forEach { rail ->
                        add(
                            HomeRailHeaderMeta(
                                railKey = rail.watchlistId,
                                title = rail.name,
                                itemCount = rail.items.size,
                                badgeLabel = if (rail.isVipList) "VIP" else null,
                                isContinueWatching = false,
                                isVipList = rail.isVipList,
                                isBuiltinCurated = rail.isBuiltinCurated,
                                gridIndex = gridIdx
                            )
                        )
                        gridIdx += 1
                    }
                    if (visibleCatalogCards.isNotEmpty() || state.catalogError != null) {
                        val catalogTitle = when {
                            state.query.isNotBlank() -> "Search Results"
                            !isDefaultBrowseMode -> "Catalog Results"
                            else -> "Watch on vSeeBox Catalog"
                        }
                        add(
                            HomeRailHeaderMeta(
                                railKey = "catalog_grid",
                                title = catalogTitle,
                                itemCount = visibleCatalogCards.size,
                                badgeLabel = activeFilterLabel,
                                isContinueWatching = false,
                                isVipList = false,
                                isBuiltinCurated = false,
                                gridIndex = gridIdx
                            )
                        )
                    }
                }
            }

            // Build ordered list of focusable rails (key -> itemCount -> gridItemIndex)
            val orderedRails = remember(
                isDefaultBrowseMode,
                filteredContinueWatching.size,
                visibleCustomRails
            ) {
                buildList {
                    var gridIdx = 0
                    if (isDefaultBrowseMode) {
                        if (filteredContinueWatching.isNotEmpty()) {
                            add(Triple("continue_watching", filteredContinueWatching.size, gridIdx))
                        }
                        gridIdx += 1
                    }
                    visibleCustomRails.forEach { rail ->
                        if (rail.items.isNotEmpty()) {
                            add(Triple(rail.watchlistId, rail.items.size, gridIdx))
                        }
                        gridIdx += 1
                    }
                }
            }
            val catalogGridStartIndex = remember(isDefaultBrowseMode, visibleCustomRails.size) {
                (if (isDefaultBrowseMode) 1 else 0) + visibleCustomRails.size + (if (isDefaultBrowseMode || visibleCustomRails.isNotEmpty()) 1 else 0)
            }

            fun moveFocusToRail(targetRailKey: String, preferredCol: Int, targetGridIndex: Int, targetCount: Int) {
                if (targetCount <= 0) return
                activeRailKey = targetRailKey
                val clampedCol = preferredCol.coerceIn(0, targetCount - 1)
                val targetCardKey = "${targetRailKey}_$clampedCol"
                railFocusScope.launch {
                    val needsScroll = gridState.firstVisibleItemIndex != targetGridIndex ||
                        gridState.firstVisibleItemScrollOffset != 0
                    if (needsScroll) {
                        runCatching { gridState.scrollToItem(targetGridIndex) }
                        withFrameNanos { }
                    }
                    railRowStates[targetRailKey]?.let { rowState ->
                        val rowVisible = rowState.layoutInfo.visibleItemsInfo.any { it.index == clampedCol }
                        if (!rowVisible) {
                            runCatching { rowState.scrollToItem(maxOf(0, clampedCol - 1)) }
                            withFrameNanos { }
                        }
                    }
                    withFrameNanos { }
                    runCatching { railCardRequesters[targetCardKey]?.requestFocus() }
                }
            }

            fun railCardFocusModifier(
                railKey: String,
                cardIdx: Int,
                railItemCount: Int
            ): Modifier {
                val cardKey = "${railKey}_$cardIdx"
                val requester = railCardRequesters.getOrPut(cardKey) { FocusRequester() }
                return Modifier
                    .focusRequester(requester)
                    .onFocusChanged { focusState ->
                        if (focusState.isFocused) {
                            activeRailKey = railKey
                            railLastFocusedIndex[railKey] = cardIdx
                        }
                    }
                    .onPreviewKeyEvent { ev ->
                        if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        val railOrderIdx = orderedRails.indexOfFirst { it.first == railKey }
                        when (ev.key) {
                            Key.DirectionDown -> {
                                val nextRail = if (railOrderIdx >= 0) orderedRails.getOrNull(railOrderIdx + 1) else null
                                if (nextRail != null) {
                                    val targetCol = railLastFocusedIndex[nextRail.first]?.coerceIn(0, nextRail.second - 1)
                                        ?: cardIdx.coerceIn(0, nextRail.second - 1)
                                    moveFocusToRail(nextRail.first, targetCol, nextRail.third, nextRail.second)
                                    true
                                } else if (visibleCatalogCards.isNotEmpty()) {
                                    activeRailKey = "catalog_grid"
                                    railFocusScope.launch {
                                        runCatching { gridState.scrollToItem(catalogGridStartIndex) }
                                        withFrameNanos { }
                                        runCatching { firstCatalogCardRequester.requestFocus() }
                                    }
                                    true
                                } else {
                                    true // Lock at bottom rail so focus never jumps randomly to top nav or sidebar
                                }
                            }
                            Key.DirectionUp -> {
                                val prevRail = if (railOrderIdx > 0) orderedRails.getOrNull(railOrderIdx - 1) else null
                                if (prevRail != null) {
                                    val targetCol = railLastFocusedIndex[prevRail.first]?.coerceIn(0, prevRail.second - 1)
                                        ?: cardIdx.coerceIn(0, prevRail.second - 1)
                                    moveFocusToRail(prevRail.first, targetCol, prevRail.third, prevRail.second)
                                    true
                                } else {
                                    // Top-most rail: allow natural D-pad Up to reach the Filter bar cleanly
                                    false
                                }
                            }
                            Key.DirectionLeft -> {
                                if (cardIdx > 0) {
                                    val prevCardKey = "${railKey}_${cardIdx - 1}"
                                    railFocusScope.launch {
                                        railRowStates[railKey]?.let { rowState ->
                                            val vis = rowState.layoutInfo.visibleItemsInfo.any { it.index == cardIdx - 1 }
                                            if (!vis) {
                                                runCatching { rowState.scrollToItem(maxOf(0, cardIdx - 2)) }
                                                withFrameNanos { }
                                            }
                                        }
                                        runCatching { railCardRequesters[prevCardKey]?.requestFocus() }
                                    }
                                    true
                                } else {
                                    // At column 0, allow intentional Left into sidebar
                                    false
                                }
                            }
                            Key.DirectionRight -> {
                                if (cardIdx < railItemCount - 1) {
                                    val nextCardKey = "${railKey}_${cardIdx + 1}"
                                    railFocusScope.launch {
                                        railRowStates[railKey]?.let { rowState ->
                                            val vis = rowState.layoutInfo.visibleItemsInfo.any { it.index == cardIdx + 1 }
                                            if (!vis) {
                                                runCatching { rowState.scrollToItem(cardIdx) }
                                                withFrameNanos { }
                                            }
                                        }
                                        runCatching { railCardRequesters[nextCardKey]?.requestFocus() }
                                    }
                                    true
                                } else {
                                    // Lock at right edge of rail so focus never wraps or jumps out
                                    true
                                }
                            }
                            else -> false
                        }
                    }
            }

            when {
                !isDefaultBrowseMode && visibleCustomRails.isEmpty() && state.catalogError != null && visibleCatalogCards.isEmpty() -> {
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
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                            ) {
                                Text("Try Again")
                            }
                        }
                    }
                }
                !isDefaultBrowseMode && visibleCustomRails.isEmpty() && !state.isCatalogLoading && visibleCatalogCards.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = "No titles matched your search or filters.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                else -> {
                    val posterScale = LocalPosterScale.current
                    val railPosterWidth = UiScalingConfig.scaledPosterWidth(
                        legacyBaseDp = 72.dp,
                        posterScale = posterScale
                    )
                    val continueWatchingLandscapeWidth = UiScalingConfig.scaledLandscapeWidth(
                        posterScale = posterScale
                    )
                    val firstVisibleIdx = gridState.firstVisibleItemIndex
                    val resolvedActiveRail = railHeaderDescriptors.firstOrNull { it.railKey == activeRailKey }
                        ?: railHeaderDescriptors.lastOrNull { it.gridIndex <= firstVisibleIdx }
                        ?: railHeaderDescriptors.firstOrNull()

                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        // Permanently Pinned Active Rail Title Header — always visible directly above posters
                        resolvedActiveRail?.let { currentRail ->
                            PinnedHomeActiveRailHeader(
                                rail = currentRail,
                                onOpenBuiltinRail = onOpenBuiltinRail
                            )
                        }

                        LazyVerticalGrid(
                            state = gridState,
                            columns = UiScalingConfig.cappedPosterGridCells(
                                legacyBaseDp = 72.dp,
                                posterScale = posterScale,
                                maxColumns = UiScalingConfig.MAX_GRID_COLUMNS
                            ),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(bottom = 20.dp),
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .testTag("home_poster_grid")
                        ) {
                        // 1. MANDATORY FIRST RAIL: Continue Watching (immediately below Top Focused Info Banner)
                        if (isDefaultBrowseMode) {
                            item(
                                key = "continue_watching_rail",
                                span = { GridItemSpan(maxLineSpan) }
                            ) {
                                val cwRowState = rememberLazyListState()
                                railRowStates["continue_watching"] = cwRowState
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 2.dp)
                                        .testTag("home_continue_watching_rail"),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (resolvedActiveRail?.railKey != "continue_watching") {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.PlayCircle,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Text(
                                                text = "Continue Watching",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onBackground
                                            )
                                            Surface(
                                                color = MaterialTheme.colorScheme.surfaceVariant,
                                                shape = RoundedCornerShape(6.dp)
                                            ) {
                                                Text(
                                                    text = activeFilterLabel,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                            if (filteredContinueWatching.isNotEmpty()) {
                                                Text(
                                                    text = "${filteredContinueWatching.size} ${if (filteredContinueWatching.size == 1) "title" else "titles"}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }

                                    if (filteredContinueWatching.isNotEmpty()) {
                                        LazyRow(
                                            state = cwRowState,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .focusGroup()
                                                .testTag("home_continue_watching_row")
                                        ) {
                                            itemsIndexed(
                                                items = filteredContinueWatching,
                                                key = { _, it -> "cw_${it.card.key}" }
                                            ) { cardIdx, item ->
                                                val mediaKey = item.card.toProgressMediaKey()
                                                val unwatched = if (item.card.isShow) {
                                                    state.unwatchedEpisodeCounts[mediaKey] ?: item.unwatchedCount
                                                } else 0
                                                val progress = if (!item.card.isShow) {
                                                    maxOf(
                                                        item.progressFraction,
                                                        state.movieProgressMap[mediaKey] ?: 0f
                                                    )
                                                } else item.progressFraction
                                                Box(modifier = Modifier.testTag("cw_item_${item.card.key}")) {
                                                    EmberPosterCard(
                                                        card = item.card,
                                                        badgeText = item.badgeText,
                                                        subtitleOverride = item.subtitle,
                                                        unwatchedCount = unwatched,
                                                        progressFraction = progress,
                                                        isWatched = false,
                                                        compact = true,
                                                        landscapeMode = true,
                                                        landscapeImageUrl = item.episodeStillUrl.ifBlank { null },
                                                        onFocused = { onContinueWatchingFocused(item) },
                                                        onClick = { onOpenTitle(item.card) },
                                                        onLongPress = { quickMenuCard = item.card },
                                                        modifier = Modifier
                                                            .width(continueWatchingLandscapeWidth)
                                                            .then(
                                                                railCardFocusModifier(
                                                                    railKey = "continue_watching",
                                                                    cardIdx = cardIdx,
                                                                    railItemCount = filteredContinueWatching.size
                                                                )
                                                            )
                                                    )
                                                }
                                            }
                                        }
                                    } else {
                                        Surface(
                                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                            shape = RoundedCornerShape(10.dp),
                                            border = BorderStroke(
                                                1.dp,
                                                MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("home_continue_watching_empty")
                                        ) {
                                            Text(
                                                text = ContinueWatchingSorter.EMPTY_STATE_MESSAGE,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // 2. ALL 11 NABO-STYLE CURATED RAILS + CUSTOMIZABLE WATCHLIST RAILS
                        visibleCustomRails.forEach { rail ->
                            item(
                                key = "rail_${rail.watchlistId}",
                                span = { GridItemSpan(maxLineSpan) }
                            ) {
                                val rowState = rememberLazyListState()
                                railRowStates[rail.watchlistId] = rowState
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 2.dp)
                                        .testTag("home_rail_${rail.watchlistId}"),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (resolvedActiveRail?.railKey != rail.watchlistId) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = rail.name,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onBackground
                                            )
                                            if (rail.isVipList) {
                                                Surface(
                                                    color = Color(0xFFF59E0B).copy(alpha = 0.22f),
                                                    shape = RoundedCornerShape(6.dp)
                                                ) {
                                                    Text(
                                                        text = "VIP",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.Bold,
                                                        color = Color(0xFFF59E0B),
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                            Text(
                                                text = "${rail.items.size} ${if (rail.items.size == 1) "title" else "titles"}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            if (rail.isBuiltinCurated) {
                                                val openInteraction = remember { MutableInteractionSource() }
                                                val openFocused by openInteraction.collectIsFocusedAsState()
                                                val openShape = RoundedCornerShape(7.dp)
                                                Surface(
                                                    onClick = { onOpenBuiltinRail(rail.watchlistId) },
                                                    interactionSource = openInteraction,
                                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                                                    shape = openShape,
                                                    modifier = Modifier
                                                        .heightIn(min = 26.dp)
                                                        .tvFocusBorderOverlay(focused = openFocused, shape = openShape)
                                                        .testTag("home_rail_open_${rail.watchlistId}")
                                                ) {
                                                    Text(
                                                        text = "Search & Filter",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    if (rail.items.isNotEmpty()) {
                                        LazyRow(
                                            state = rowState,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .focusGroup()
                                                .testTag("home_rail_row_${rail.watchlistId}")
                                        ) {
                                            itemsIndexed(
                                                items = rail.items,
                                                key = { _, it -> "${rail.watchlistId}_${it.key}" }
                                            ) { cardIdx, railCard ->
                                                val mediaKey = railCard.toProgressMediaKey()
                                                EmberPosterCard(
                                                    card = railCard,
                                                    unwatchedCount = state.unwatchedEpisodeCounts[mediaKey] ?: 0,
                                                    progressFraction = state.movieProgressMap[mediaKey] ?: 0f,
                                                    isWatched = mediaKey in watchedKeys || railCard.key in watchedKeys,
                                                    compact = true,
                                                    onFocused = { onCardFocused(railCard) },
                                                    onClick = { onOpenTitle(railCard) },
                                                    onLongPress = { quickMenuCard = railCard },
                                                    modifier = Modifier
                                                        .width(railPosterWidth)
                                                        .then(
                                                            railCardFocusModifier(
                                                                railKey = rail.watchlistId,
                                                                cardIdx = cardIdx,
                                                                railItemCount = rail.items.size
                                                            )
                                                        )
                                                )
                                            }
                                        }
                                    } else {
                                        Surface(
                                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                            shape = RoundedCornerShape(8.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = "No ${activeFilterLabel.lowercase(Locale.US)} currently in ${rail.name} — switch Media filter or tap Search & Filter.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if ((isDefaultBrowseMode || visibleCustomRails.isNotEmpty()) && resolvedActiveRail?.railKey != "catalog_grid") {
                            item(
                                key = "catalog_divider_header",
                                span = { GridItemSpan(maxLineSpan) }
                            ) {
                                Text(
                                    text = if (isDefaultBrowseMode) "Watch on vSeeBox Catalog" else "Catalog Results",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                            }
                        }

                        if (state.catalogError != null && visibleCatalogCards.isEmpty()) {
                            item(
                                key = "catalog_error_inline",
                                span = { GridItemSpan(maxLineSpan) }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Text(
                                        text = state.catalogError,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Button(
                                        onClick = onRefresh,
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                    ) {
                                        Text("Try Again")
                                    }
                                }
                            }
                        } else {
                            itemsIndexed(visibleCatalogCards, key = { _, it -> it.key }) { idx, card ->
                                val mediaKey = card.toProgressMediaKey()
                                EmberPosterCard(
                                    card = card,
                                    unwatchedCount = state.unwatchedEpisodeCounts[mediaKey] ?: 0,
                                    progressFraction = state.movieProgressMap[mediaKey] ?: 0f,
                                    isWatched = mediaKey in watchedKeys || card.key in watchedKeys,
                                    compact = true,
                                    onFocused = {
                                        activeRailKey = "catalog_grid"
                                        onCardFocused(card)
                                    },
                                    onClick = { onOpenTitle(card) },
                                    onLongPress = { quickMenuCard = card },
                                    modifier = if (idx == 0) {
                                        Modifier
                                            .focusRequester(firstCatalogCardRequester)
                                            .onPreviewKeyEvent { ev ->
                                                if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionUp && orderedRails.isNotEmpty()) {
                                                    val lastRail = orderedRails.last()
                                                    val targetCol = railLastFocusedIndex[lastRail.first]?.coerceIn(0, lastRail.second - 1) ?: 0
                                                    moveFocusToRail(lastRail.first, targetCol, lastRail.third, lastRail.second)
                                                    true
                                                } else false
                                            }
                                    } else {
                                        Modifier
                                    }
                                )
                            }
                        }

                        if (state.hasMore) {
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
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                                .testTag("load_more_button")
                                        ) {
                                            Text("Load More (${state.cards.size} of ${state.totalResults})")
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

    if (showCustomizeRailsDialog) {
        CustomizeHomeRailsOverlayDialog(
            configs = state.homeRailConfigs,
            onMoveRail = onMoveHomeWatchlistRail,
            onToggleRail = onToggleWatchlistOnHome,
            onResetDefaults = onResetHomeRails,
            onDismiss = { showCustomizeRailsDialog = false }
        )
    }

    quickMenuCard?.let { selectedCard ->
        val watchedKeys = state.watchedMediaKeys()
        val mediaKey = selectedCard.toProgressMediaKey()
        val isWatched = mediaKey in watchedKeys || selectedCard.key in watchedKeys
        val isInWatchlist = mediaKey in state.watchlistMediaKeys || selectedCard.key in state.watchlistMediaKeys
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
                    label = if (isWatched) "Mark Unwatched" else "Mark Watched",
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
                    label = "Watch on Heat VOD",
                    icon = Icons.Default.PlayArrow,
                    accent = true,
                    testTag = "quick_action_watch_heat_vod",
                    onClick = onWatchHeatVod
                )
                QuickActionMenuRow(
                    label = "Watch on VOD Ultra",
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
                modifier = Modifier
                    .tvSelectionOutline(shape = RoundedCornerShape(18.dp))
                    .testTag("quick_action_close")
            ) {
                Text("Cancel")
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
            .tvFocusBorderOverlay(focused = focused, shape = shape)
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
                tint = Color.White,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Focus-locked Home Rails Manager Overlay Dialog:
 * - Lists all 11 Nabo-style curated rails + user watchlists with ON/OFF Switches and Up/Down reorder buttons.
 * - Keeps Move Up / Move Down buttons ALWAYS focusable (muted when at boundary) and strictly locks D-pad
 *   focus onto the active button across list reorders and Up/Down navigation so focus never jumps randomly.
 */
@Composable
private fun CustomizeHomeRailsOverlayDialog(
    configs: List<com.example.ember.HomeRailConfigItem>,
    onMoveRail: (String, Boolean) -> Unit,
    onToggleRail: (String, Boolean) -> Unit,
    onResetDefaults: () -> Unit,
    onDismiss: () -> Unit
) {
    val enabledConfigs = remember(configs) { configs.filter { it.isEnabled } }
    val disabledConfigs = remember(configs) { configs.filter { !it.isEnabled } }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val requesters = remember { mutableMapOf<String, FocusRequester>() }
    val doneButtonRequester = remember { FocusRequester() }
    var pendingFocusKey by remember { mutableStateOf<String?>(null) }
    var pendingRailId by remember { mutableStateOf<String?>(null) }
    var pendingScrollToTop by remember { mutableStateOf(false) }
    var pendingBeforeSig by remember { mutableStateOf<String?>(null) }
    var pendingTick by remember { mutableIntStateOf(0) }
    val enabledSig = remember(enabledConfigs) { enabledConfigs.joinToString(",") { it.railId } }
    val disabledSig = remember(disabledConfigs) { disabledConfigs.joinToString(",") { it.railId } }
    val combinedSig = "$enabledSig|$disabledSig"

    fun isDialogIndexVisible(index: Int): Boolean {
        val layoutInfo = listState.layoutInfo
        val itemInfo = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index } ?: return false
        return itemInfo.offset >= layoutInfo.viewportStartOffset &&
            (itemInfo.offset + itemInfo.size) <= layoutInfo.viewportEndOffset
    }

    LaunchedEffect(combinedSig, pendingTick) {
        val targetKey = pendingFocusKey ?: return@LaunchedEffect
        val beforeSig = pendingBeforeSig
        if (beforeSig != null && combinedSig == beforeSig) {
            return@LaunchedEffect
        }
        val railId = pendingRailId
        if (pendingScrollToTop) {
            if (!isDialogIndexVisible(0)) {
                runCatching { listState.scrollToItem(0) }
            }
        } else if (railId != null) {
            val newIdx = enabledConfigs.indexOfFirst { it.railId == railId }
            if (newIdx >= 0 && !isDialogIndexVisible(newIdx)) {
                runCatching { listState.scrollToItem(maxOf(0, newIdx - 1)) }
            }
        }
        withFrameNanos { }
        val focused = runCatching {
            requesters[targetKey]?.requestFocus()
            true
        }.getOrDefault(false)
        if (!focused) {
            withFrameNanos { }
            runCatching { requesters[targetKey]?.requestFocus() }
        }
        pendingFocusKey = null
        pendingRailId = null
        pendingScrollToTop = false
        pendingBeforeSig = null
    }

    fun navigateToDialogRow(targetKey: String, targetIndex: Int) {
        scope.launch {
            if (!isDialogIndexVisible(targetIndex)) {
                runCatching { listState.scrollToItem(maxOf(0, targetIndex - 1)) }
                withFrameNanos { }
            }
            runCatching { requesters[targetKey]?.requestFocus() }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Home Screen Rails") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .testTag("customize_home_rails_dialog"),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Continue Watching is always Rail #1. Toggle all 11 curated rails & watchlists ON/OFF and reorder via D-pad.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .focusGroup(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(enabledConfigs, key = { _, r -> "dlg_on_${r.railId}" }) { idx, rail ->
                        val upKey = "dlg_up_${rail.railId}"
                        val downKey = "dlg_down_${rail.railId}"
                        val swKey = "dlg_sw_${rail.railId}"
                        val upReq = remember(upKey) { requesters.getOrPut(upKey) { FocusRequester() } }
                        val downReq = remember(downKey) { requesters.getOrPut(downKey) { FocusRequester() } }
                        val swReq = remember(swKey) { requesters.getOrPut(swKey) { FocusRequester() } }
                        val canMoveUp = idx > 0
                        val canMoveDown = idx < enabledConfigs.lastIndex

                        fun colNav(prefix: String): Modifier = Modifier.onPreviewKeyEvent { ev ->
                            if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (ev.key) {
                                Key.DirectionUp -> {
                                    val prev = enabledConfigs.getOrNull(idx - 1)
                                    if (prev != null) {
                                        navigateToDialogRow("${prefix}_${prev.railId}", idx - 1)
                                    }
                                    true // Strictly locked inside dialog at row 0
                                }
                                Key.DirectionDown -> {
                                    val next = enabledConfigs.getOrNull(idx + 1)
                                    val firstOff = disabledConfigs.firstOrNull()
                                    when {
                                        next != null -> navigateToDialogRow("${prefix}_${next.railId}", idx + 1)
                                        firstOff != null -> navigateToDialogRow("dlg_sw_${firstOff.railId}", enabledConfigs.size)
                                        else -> runCatching { doneButtonRequester.requestFocus() }
                                    }
                                    true
                                }
                                else -> false
                            }
                        }

                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("dlg_rail_row_${rail.railId}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                    .focusGroup(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "#${idx + 2}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = rail.name,
                                        style = MaterialTheme.typography.labelLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${rail.itemCount} titles • ${rail.sourceLabel}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        if (canMoveUp) {
                                            pendingFocusKey = upKey
                                            pendingRailId = rail.railId
                                            pendingScrollToTop = false
                                            pendingBeforeSig = combinedSig
                                            pendingTick++
                                            onMoveRail(rail.railId, true)
                                        }
                                    },
                                    enabled = true,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .focusRequester(upReq)
                                        .then(colNav("dlg_up"))
                                        .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                        .testTag("dlg_rail_up_${rail.railId}")
                                ) {
                                    Icon(
                                        Icons.Default.ArrowUpward,
                                        contentDescription = "Move ${rail.name} up",
                                        tint = if (canMoveUp) Color.White else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f)
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        if (canMoveDown) {
                                            pendingFocusKey = downKey
                                            pendingRailId = rail.railId
                                            pendingScrollToTop = false
                                            pendingBeforeSig = combinedSig
                                            pendingTick++
                                            onMoveRail(rail.railId, false)
                                        }
                                    },
                                    enabled = true,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .focusRequester(downReq)
                                        .then(colNav("dlg_down"))
                                        .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                        .testTag("dlg_rail_down_${rail.railId}")
                                ) {
                                    Icon(
                                        Icons.Default.ArrowDownward,
                                        contentDescription = "Move ${rail.name} down",
                                        tint = if (canMoveDown) Color.White else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f)
                                    )
                                }
                                Switch(
                                    checked = true,
                                    onCheckedChange = { enabled ->
                                        if (!enabled) {
                                            val firstRemaining = enabledConfigs.firstOrNull { it.railId != rail.railId }
                                            if (firstRemaining != null) {
                                                pendingFocusKey = "dlg_sw_${firstRemaining.railId}"
                                                pendingRailId = firstRemaining.railId
                                                pendingScrollToTop = true
                                            } else {
                                                pendingFocusKey = swKey
                                                pendingRailId = rail.railId
                                                pendingScrollToTop = false
                                            }
                                        } else {
                                            pendingFocusKey = swKey
                                            pendingRailId = rail.railId
                                            pendingScrollToTop = false
                                        }
                                        pendingBeforeSig = combinedSig
                                        pendingTick++
                                        onToggleRail(rail.railId, enabled)
                                    },
                                    modifier = Modifier
                                        .focusRequester(swReq)
                                        .then(colNav("dlg_sw"))
                                        .tvSelectionOutline(shape = RoundedCornerShape(18.dp))
                                        .testTag("dlg_rail_toggle_${rail.railId}")
                                )
                            }
                        }
                    }
                    itemsIndexed(disabledConfigs, key = { _, r -> "dlg_off_${r.railId}" }) { offIdx, rail ->
                        val swKey = "dlg_sw_${rail.railId}"
                        val swReq = remember(swKey) { requesters.getOrPut(swKey) { FocusRequester() } }
                        val absIndex = enabledConfigs.size + offIdx
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("dlg_rail_row_${rail.railId}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                    .focusGroup(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = rail.name,
                                        style = MaterialTheme.typography.labelLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${rail.itemCount} titles • ${rail.sourceLabel}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = false,
                                    onCheckedChange = {
                                        pendingFocusKey = swKey
                                        pendingRailId = rail.railId
                                        pendingScrollToTop = false
                                        pendingBeforeSig = combinedSig
                                        pendingTick++
                                        onToggleRail(rail.railId, it)
                                    },
                                    modifier = Modifier
                                        .focusRequester(swReq)
                                        .onPreviewKeyEvent { ev ->
                                            if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                            when (ev.key) {
                                                Key.DirectionUp -> {
                                                    val prevOff = disabledConfigs.getOrNull(offIdx - 1)
                                                    val lastOn = enabledConfigs.lastOrNull()
                                                    when {
                                                        prevOff != null -> navigateToDialogRow("dlg_sw_${prevOff.railId}", absIndex - 1)
                                                        lastOn != null -> navigateToDialogRow("dlg_sw_${lastOn.railId}", enabledConfigs.lastIndex)
                                                    }
                                                    true
                                                }
                                                Key.DirectionDown -> {
                                                    val nextOff = disabledConfigs.getOrNull(offIdx + 1)
                                                    if (nextOff != null) {
                                                        navigateToDialogRow("dlg_sw_${nextOff.railId}", absIndex + 1)
                                                    } else {
                                                        runCatching { doneButtonRequester.requestFocus() }
                                                    }
                                                    true
                                                }
                                                else -> false
                                            }
                                        }
                                        .tvSelectionOutline(shape = RoundedCornerShape(18.dp))
                                        .testTag("dlg_rail_toggle_${rail.railId}")
                                )
                            }
                        }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onResetDefaults,
                modifier = Modifier
                    .tvSelectionOutline(shape = RoundedCornerShape(20.dp))
                    .testTag("dlg_reset_11_rails_button")
            ) { Text("Reset 11 Rails") }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .focusRequester(doneButtonRequester)
                    .tvSelectionOutline(shape = RoundedCornerShape(20.dp))
                    .testTag("dlg_done_rails_button")
            ) { Text("Done") }
        }
    )
}

/**
 * Borderless Ambient Hero Zone (~32% height):
 * Seamlessly blends backdrop art into the Charcoal Canvas (#0E1014) with zero rectangular borders
 * around descriptions, dynamically showing Episode details when an episode is focused or
 * Show/Movie overview otherwise.
 */
@Composable
internal fun NaboFocusedHeroBanner(
    hero: FocusedMediaHeroUiModel?,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val canvasBg = MaterialTheme.colorScheme.background

    Box(
        modifier = modifier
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

        // Seamless ambient backdrop fading directly into #0E1014 canvas (no rectangular frame or borders)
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
        // Horizontal scrim from solid #0E1014 on left for ultra-clean text contrast
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        colorStops = arrayOf(
                            0.0f to canvasBg.copy(alpha = 0.96f),
                            0.48f to canvasBg.copy(alpha = 0.78f),
                            0.85f to canvasBg.copy(alpha = 0.52f),
                            1.0f to canvasBg.copy(alpha = 0.90f)
                        )
                    )
                )
        )
        // Bottom vertical scrim seamlessly melting hero into the rails below
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to canvasBg.copy(alpha = 0.35f),
                            0.65f to Color.Transparent,
                            1.0f to canvasBg
                        )
                    )
                )
        )

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Crisp borderless 2:3 mini poster thumbnail on the far left
            val posterUrl = remember(hero.posterUrl) {
                EmberCard.resolvePosterUrl(hero.posterUrl, width = 342)
            }
            var posterError by remember(posterUrl) { mutableStateOf(false) }
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(10.dp))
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

            // Center-Left Main Info Column: 24.sp Bold Hero Title, Metadata, Episode Details, Borderless Description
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
                                    color = Color.White,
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
                                    color = Color.White
                                )
                            }
                        }
                    }

                    // Specific TV Episode ONLY (e.g., Continue Watching / Up Next): Episode badge ("S4 E8") + Episode Name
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
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            if (hero.episodeName.isNotBlank()) {
                                Text(
                                    text = hero.episodeName,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // Dynamic multi-line description: Series overview (Top-Level Show), Episode overview (Specific Episode), or Movie overview
                    val descText = hero.description.ifBlank {
                        if (hero.isLoadingDetails) "Loading description…" else "Select to view full details, cast, and streaming options."
                    }
                    Text(
                        text = descText,
                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 19.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = if (showEpisodeHeader) 4 else 5,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("hero_description")
                    )
                }

                // Right Column: Runtime, Original Air/Release Date, Last Watched Date, and Progress Bar
                Column(
                    modifier = Modifier
                        .width(248.dp)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically)
                ) {
                    // Runtime + Original Air/Release Date row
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
                                    tint = Color.White.copy(alpha = 0.85f),
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = hero.runtimeDisplay,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White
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

                    // Last Watched Date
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

                    // Watch Progress Bar & rounded whole-number percentage label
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
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .testTag("hero_progress_bar")
                        )
                    }
                }
            }
        }
}

private data class HomeRailHeaderMeta(
    val railKey: String,
    val title: String,
    val itemCount: Int,
    val badgeLabel: String? = null,
    val isContinueWatching: Boolean = false,
    val isVipList: Boolean = false,
    val isBuiltinCurated: Boolean = false,
    val gridIndex: Int = 0
)

/**
 * Permanently pinned Active Rail Title Header directly above the Home poster rails.
 * Stays visible at all times while navigating vertically across Continue Watching,
 * curated rails, watchlists, and catalog results so the current rail name never scrolls
 * out of view or hides behind the top hero info box.
 */
@Composable
private fun PinnedHomeActiveRailHeader(
    rail: HomeRailHeaderMeta,
    onOpenBuiltinRail: (String) -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("home_pinned_active_rail_header")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(18.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(MaterialTheme.colorScheme.primary)
            )
            if (rail.isContinueWatching) {
                Icon(
                    imageVector = Icons.Default.PlayCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
            Text(
                text = rail.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("home_pinned_active_rail_title")
            )
            if (!rail.badgeLabel.isNullOrBlank()) {
                Surface(
                    color = if (rail.isVipList) {
                        Color(0xFFF59E0B).copy(alpha = 0.22f)
                    } else {
                        MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
                    },
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = rail.badgeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (rail.isVipList) FontWeight.Bold else FontWeight.Medium,
                        color = if (rail.isVipList) Color(0xFFF59E0B) else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            if (rail.itemCount > 0) {
                Text(
                    text = "${rail.itemCount} ${if (rail.itemCount == 1) "title" else "titles"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.weight(1f))
            if (rail.isBuiltinCurated) {
                val openInteraction = remember { MutableInteractionSource() }
                val openFocused by openInteraction.collectIsFocusedAsState()
                val openShape = RoundedCornerShape(7.dp)
                Surface(
                    onClick = { onOpenBuiltinRail(rail.railKey) },
                    interactionSource = openInteraction,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                    shape = openShape,
                    modifier = Modifier
                        .heightIn(min = 26.dp)
                        .tvFocusBorderOverlay(focused = openFocused, shape = openShape)
                        .testTag("home_rail_open_${rail.railKey}")
                ) {
                    Text(
                        text = "Search & Filter",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
        }
    }
}

