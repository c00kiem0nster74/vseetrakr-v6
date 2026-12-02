package com.example.ui.screens

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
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
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.model.EpisodeSummary
import com.example.model.GenreAffinityProfile
import com.example.model.MediaType
import com.example.model.RecommendationPick
import com.example.model.SearchFilter
import com.example.model.UpNextItem
import com.example.model.UserWatchlist
import com.example.model.VodAppTarget
import com.example.model.VodTitle
import com.example.model.WatchedRecord
import com.example.model.WatchlistEntry
import com.example.ui.ActiveWatchSession
import com.example.ui.components.EpisodeDetailDialog
import com.example.ui.components.FilterSortDialog
import com.example.ui.components.MediaPosterCard
import com.example.ui.components.OfflineStatusPill
import com.example.ui.components.RatingBadgesRow
import com.example.ui.components.WatchlistPickerDialog
import com.example.ui.components.formatShortIsoDate
import com.example.ui.components.tvFocusBorderOverlay
import com.example.ui.components.tvSelectionOutline

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiscoverScreen(
    activeProfileId: String,
    filter: SearchFilter,
    catalogResults: List<VodTitle>,
    isCatalogLoading: Boolean,
    catalogWarning: String?,
    availableGenres: List<String>,
    recommendations: List<RecommendationPick>,
    affinityProfile: GenreAffinityProfile?,
    upNextItems: List<UpNextItem>,
    watchlists: List<UserWatchlist>,
    watchlistEntries: List<WatchlistEntry>,
    homeWatchlistIds: Set<String>,
    watchedRecords: List<WatchedRecord>,
    isOnline: Boolean,
    pendingSyncCount: Int,
    isTmdbConfigured: Boolean,
    activeSession: ActiveWatchSession?,
    onQueryChange: (String) -> Unit,
    onUpdateFilter: ((SearchFilter) -> SearchFilter) -> Unit,
    onResetFilters: (MediaType?) -> Unit,
    onRefresh: () -> Unit,
    onOpenDetail: (VodTitle) -> Unit,
    onAddToWatchlist: (String, VodTitle) -> Unit,
    onCreateWatchlistAndAdd: (String, VodTitle) -> Unit,
    onNavigateToWatchlists: () -> Unit,
    onLaunchAutoVod: (VodTitle, Int?, Int?) -> Unit,
    onLaunchVod: (VodAppTarget, VodTitle, Int?, Int?) -> Unit,
    onPlayOnTv: (VodTitle, Int?, Int?, String?) -> Unit,
    onToggleEpisodeWatched: (VodTitle, Int, Int, String, Boolean) -> Unit,
    onDismissUpNext: (String, String) -> Unit,
    onDismissRecommended: (String, String) -> Unit,
    onShowMessage: (String) -> Unit,
    onStopActiveSession: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showFilterDialog by remember { mutableStateOf(false) }
    var selectedUpNextForDialog by remember { mutableStateOf<UpNextItem?>(null) }
    var selectedTitleForWatchlist by remember { mutableStateOf<VodTitle?>(null) }

    val profileWatchlists = remember(watchlists, activeProfileId) {
        watchlists.filter { it.profileId == activeProfileId }.ifEmpty { watchlists }
    }

    selectedUpNextForDialog?.let { up ->
        val vod = up.toVodTitle()
        EpisodeDetailDialog(
            showTitle = up.title,
            episode = EpisodeSummary(
                seasonNumber = up.seasonNumber,
                episodeNumber = up.episodeNumber,
                title = up.episodeTitle,
                overview = up.episodeOverview,
                airDate = up.airDate,
                runtimeMinutes = up.runtimeMinutes,
                stillUrl = up.stillUrl ?: up.posterUrl,
                voteAverage = up.tmdbRating,
                vodApps = up.vodApps
            ),
            isWatched = false,
            lastWatchedDate = up.lastWatchedDate,
            availableVodApps = up.vodApps,
            onWatchHeatVod = {
                onLaunchVod(VodAppTarget.HEAT_VOD, vod, up.seasonNumber, up.episodeNumber)
            },
            onWatchVodUltra = {
                onLaunchVod(VodAppTarget.VOD_ULTRA, vod, up.seasonNumber, up.episodeNumber)
            },
            onRemoveFromUpNext = { onDismissUpNext(up.showMediaKey, up.title) },
            onToggleWatched = {
                onToggleEpisodeWatched(vod, up.seasonNumber, up.episodeNumber, up.episodeTitle, true)
            },
            onWatchNow = {
                onLaunchAutoVod(vod, up.seasonNumber, up.episodeNumber)
            },
            onPlayOnTv = {
                onPlayOnTv(vod, up.seasonNumber, up.episodeNumber, up.episodeTitle)
            },
            onDismiss = { selectedUpNextForDialog = null }
        )
    }

    selectedTitleForWatchlist?.let { targetTitle ->
        WatchlistPickerDialog(
            title = targetTitle,
            watchlists = profileWatchlists,
            onSelectWatchlist = { wlId -> onAddToWatchlist(wlId, targetTitle) },
            onCreateNewWatchlist = { newName -> onCreateWatchlistAndAdd(newName, targetTitle) },
            onDismiss = { selectedTitleForWatchlist = null }
        )
    }

    // Top menu tabs: Home | Shows | Movies | Discover (Shows first & selected by default on Discover)
    val pagerTabs = listOf(
        stringResource(R.string.tab_home),
        stringResource(R.string.tab_tv_shows),
        stringResource(R.string.tab_movies),
        stringResource(R.string.tab_discover)
    )
    var selectedTabIndex by rememberSaveable { mutableIntStateOf(0) }

    var discoverMediaTypeName by rememberSaveable { mutableStateOf(MediaType.SHOW.name) }
    val discoverMediaType = remember(discoverMediaTypeName) { MediaType.fromRaw(discoverMediaTypeName) }

    // TV-safe search bar edit state: focusing with D-pad never opens keyboard until explicitly selected
    var isSearchEditing by remember { mutableStateOf(false) }
    var hasSearchFieldEverFocused by remember { mutableStateOf(false) }
    val searchFieldFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    BackHandler(enabled = isSearchEditing) {
        isSearchEditing = false
        keyboardController?.hide()
    }

    LaunchedEffect(isSearchEditing) {
        if (isSearchEditing) {
            hasSearchFieldEverFocused = false
            runCatching { searchFieldFocusRequester.requestFocus() }
            keyboardController?.show()
        } else {
            keyboardController?.hide()
        }
    }

    val voiceSearchLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (spoken.isNotBlank()) {
                isSearchEditing = false
                onQueryChange(spoken)
                if (selectedTabIndex == 0) {
                    selectedTabIndex = 3
                }
            }
        }
    }

    // Initial left-most focus when moving down into a newly selected main section for the first time
    val firstSectionFocusRequester = remember(selectedTabIndex) { FocusRequester() }
    var hasEnteredSectionOnce by remember(selectedTabIndex) { mutableStateOf(false) }

    val currentLockedMediaType = when (selectedTabIndex) {
        1 -> MediaType.SHOW
        2 -> MediaType.MOVIE
        3 -> discoverMediaType
        else -> null
    }

    LaunchedEffect(selectedTabIndex, discoverMediaType) {
        when (selectedTabIndex) {
            1 -> if (filter.mediaType != MediaType.SHOW) {
                onUpdateFilter { it.copy(mediaType = MediaType.SHOW, selectedSubGenres = emptySet()) }
            }
            2 -> if (filter.mediaType != MediaType.MOVIE) {
                onUpdateFilter { it.copy(mediaType = MediaType.MOVIE) }
            }
            3 -> if (filter.mediaType != discoverMediaType) {
                onUpdateFilter {
                    it.copy(
                        mediaType = discoverMediaType,
                        selectedSubGenres = if (discoverMediaType == MediaType.SHOW) emptySet() else it.selectedSubGenres
                    )
                }
            }
        }
    }

    if (showFilterDialog) {
        FilterSortDialog(
            currentFilter = filter,
            availableGenres = availableGenres,
            lockedMediaType = currentLockedMediaType,
            onApply = { updated ->
                val enforcedType = currentLockedMediaType ?: updated.mediaType ?: discoverMediaType
                val enforced = updated.copy(
                    mediaType = enforcedType,
                    selectedSubGenres = if (enforcedType == MediaType.SHOW) emptySet() else updated.selectedSubGenres
                )
                if (selectedTabIndex == 0 || selectedTabIndex == 3) {
                    discoverMediaTypeName = enforcedType.name
                }
                onUpdateFilter { enforced }
                if (selectedTabIndex == 0) {
                    selectedTabIndex = 3
                }
            },
            onReset = { onResetFilters(currentLockedMediaType ?: discoverMediaType) },
            onDismiss = { showFilterDialog = false }
        )
    }

    val watchedMap = remember(watchedRecords) { watchedRecords.associateBy { it.mediaKey } }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val columns = when {
            maxWidth >= 1100.dp -> 5
            maxWidth >= 840.dp -> 4
            maxWidth >= 600.dp -> 3
            else -> 2
        }

        Column(modifier = Modifier.fillMaxSize()) {
            // Top Centralized Search (Select-to-Edit) + Voice Search + Filter + Refresh Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .focusGroup()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (isSearchEditing) {
                    OutlinedTextField(
                        value = filter.query,
                        onValueChange = { q ->
                            onQueryChange(q)
                            if (q.isNotBlank() && selectedTabIndex == 0) {
                                selectedTabIndex = 3
                            }
                        },
                        placeholder = { Text(stringResource(R.string.search_hint), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        trailingIcon = {
                            if (filter.query.isNotEmpty()) {
                                IconButton(
                                    onClick = { onQueryChange("") },
                                    modifier = Modifier.tvSelectionOutline(shape = CircleShape)
                                ) {
                                    Icon(Icons.Default.Clear, contentDescription = "Clear search")
                                }
                            }
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                isSearchEditing = false
                                keyboardController?.hide()
                            }
                        ),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(searchFieldFocusRequester)
                            .onFocusChanged { state ->
                                if (state.isFocused) {
                                    hasSearchFieldEverFocused = true
                                } else if (hasSearchFieldEverFocused) {
                                    isSearchEditing = false
                                    keyboardController?.hide()
                                }
                            }
                            .tvSelectionOutline(shape = MaterialTheme.shapes.medium)
                            .testTag("central_search_input")
                    )
                } else {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 56.dp)
                            .clip(MaterialTheme.shapes.medium)
                            .tvSelectionOutline(shape = MaterialTheme.shapes.medium)
                            .clickable { isSearchEditing = true }
                            .testTag("central_search_input")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = "Select to search",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = filter.query.ifBlank { stringResource(R.string.search_hint) },
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (filter.query.isBlank()) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (filter.query.isNotEmpty()) {
                                IconButton(
                                    onClick = { onQueryChange("") },
                                    modifier = Modifier
                                        .size(36.dp)
                                        .focusProperties { canFocus = false }
                                ) {
                                    Icon(Icons.Default.Clear, contentDescription = "Clear search")
                                }
                            }
                        }
                    }
                }

                IconButton(
                    onClick = {
                        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak a show, movie, or actor name")
                        }
                        try {
                            voiceSearchLauncher.launch(intent)
                        } catch (_: ActivityNotFoundException) {
                            onShowMessage("Voice search is not installed on this device")
                        }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .tvSelectionOutline(shape = CircleShape)
                        .testTag("voice_search_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Mic,
                        contentDescription = stringResource(R.string.voice_search_desc),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }

                BadgedBox(
                    badge = {
                        if (filter.activeFilterCount > 0) {
                            Badge { Text(filter.activeFilterCount.toString()) }
                        }
                    }
                ) {
                    OutlinedButton(
                        onClick = { showFilterDialog = true },
                        modifier = Modifier
                            .heightIn(min = 52.dp)
                            .tvSelectionOutline(shape = RoundedCornerShape(26.dp))
                            .testTag("open_filters_button")
                    ) {
                        Icon(Icons.Default.FilterList, contentDescription = "Filters")
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Filter")
                    }
                }

                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier
                        .size(48.dp)
                        .tvSelectionOutline(shape = CircleShape)
                        .testTag("discover_refresh_button")
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh VOD catalog")
                }
            }

            // Offline / Secrets notice strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OfflineStatusPill(isOnline = isOnline, pendingSyncCount = pendingSyncCount)
                if (!isTmdbConfigured) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Add TMDB_API_KEY in Secrets for full episode art",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }
            }

            if (activeSession != null) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Scrobbling: ${activeSession.title.title}",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = "Auto-logs watched at 90% (${(activeSession.runtimeMinutes * 0.9).toInt()}m)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                            )
                        }
                        OutlinedButton(
                            onClick = onStopActiveSession,
                            modifier = Modifier.tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                        ) {
                            Text("Stop")
                        }
                    }
                }
            }

            // Top Menu Tabs: Home | Shows | Movies | Discover (direct switching, left-most initial section focus)
            TabRow(
                selectedTabIndex = selectedTabIndex,
                containerColor = MaterialTheme.colorScheme.background,
                modifier = Modifier
                    .focusGroup()
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown &&
                            event.key == Key.DirectionDown &&
                            !hasEnteredSectionOnce
                        ) {
                            val moved = runCatching {
                                firstSectionFocusRequester.requestFocus()
                                true
                            }.getOrDefault(false)
                            if (moved) {
                                hasEnteredSectionOnce = true
                                return@onPreviewKeyEvent true
                            }
                        }
                        false
                    }
            ) {
                pagerTabs.forEachIndexed { idx, label ->
                    val isTabSelected = selectedTabIndex == idx
                    Tab(
                        selected = isTabSelected,
                        onClick = { selectedTabIndex = idx },
                        text = { Text(label, style = MaterialTheme.typography.labelLarge) },
                        modifier = Modifier
                            .padding(horizontal = 4.dp, vertical = 4.dp)
                            .tvSelectionOutline(
                                selected = isTabSelected,
                                shape = RoundedCornerShape(10.dp)
                            )
                            .testTag("top_tab_${label.lowercase().replace(" ", "_")}")
                    )
                }
            }

            // Fixed-height progress bar slot so loading never shifts D-pad focus vertically
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
            ) {
                if (isCatalogLoading && selectedTabIndex != 0) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxSize())
                }
            }

            // Direct tab content host — eliminates Android TV HorizontalPager focus scroll loops
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                if (selectedTabIndex == 0) {
                    HomeDashboardPage(
                        upNextItems = upNextItems,
                        profileWatchlists = profileWatchlists,
                        watchlistEntries = watchlistEntries,
                        homeWatchlistIds = homeWatchlistIds,
                        watchedMap = watchedMap,
                        firstFocusRequester = firstSectionFocusRequester,
                        onOpenDetail = onOpenDetail,
                        onOpenEpisodeDesc = { selectedUpNextForDialog = it },
                        onLaunchAutoVod = onLaunchAutoVod,
                        onDismissUpNext = onDismissUpNext,
                        onQuickAddWatchlist = { selectedTitleForWatchlist = it },
                        onNavigateToWatchlists = onNavigateToWatchlists,
                        onGoToDiscover = { selectedTabIndex = 3 }
                    )
                } else {
                    val page = selectedTabIndex
                    val pageMediaType = when (page) {
                        1 -> MediaType.SHOW
                        2 -> MediaType.MOVIE
                        else -> discoverMediaType
                    }
                    val pageCatalog = remember(catalogResults, pageMediaType) {
                        catalogResults.filter { it.mediaType == pageMediaType }
                    }
                    val pageRecommendations = remember(recommendations, pageMediaType) {
                        recommendations.filter { it.item.mediaType == pageMediaType }
                    }

                    key(page) {
                        CatalogBrowseGrid(
                            page = page,
                            activeMediaType = pageMediaType,
                            columns = columns,
                            filter = filter,
                            catalogResults = pageCatalog,
                            isCatalogLoading = isCatalogLoading,
                            catalogWarning = catalogWarning,
                            recommendations = pageRecommendations,
                            affinityProfile = affinityProfile,
                            watchedMap = watchedMap,
                            firstFocusRequester = firstSectionFocusRequester,
                            onSelectDiscoverMediaType = if (page == 3) {
                                { chosen ->
                                    discoverMediaTypeName = chosen.name
                                    onUpdateFilter {
                                        it.copy(
                                            mediaType = chosen,
                                            selectedSubGenres = if (chosen == MediaType.SHOW) emptySet() else it.selectedSubGenres
                                        )
                                    }
                                }
                            } else null,
                            onOpenFilterDialog = { showFilterDialog = true },
                            onUpdateFilter = onUpdateFilter,
                            onOpenDetail = onOpenDetail,
                            onLongPressWatchlist = { selectedTitleForWatchlist = it },
                            onDismissRecommended = onDismissRecommended,
                            onLaunchAutoVod = onLaunchAutoVod
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeDashboardPage(
    upNextItems: List<UpNextItem>,
    profileWatchlists: List<UserWatchlist>,
    watchlistEntries: List<WatchlistEntry>,
    homeWatchlistIds: Set<String>,
    watchedMap: Map<String, WatchedRecord>,
    firstFocusRequester: FocusRequester,
    onOpenDetail: (VodTitle) -> Unit,
    onOpenEpisodeDesc: (UpNextItem) -> Unit,
    onLaunchAutoVod: (VodTitle, Int?, Int?) -> Unit,
    onDismissUpNext: (String, String) -> Unit,
    onQuickAddWatchlist: (VodTitle) -> Unit,
    onNavigateToWatchlists: () -> Unit,
    onGoToDiscover: () -> Unit
) {
    val homeWatchlists = remember(profileWatchlists, homeWatchlistIds) {
        profileWatchlists.filter { it.id in homeWatchlistIds }
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        modifier = Modifier
            .fillMaxSize()
            .testTag("home_dashboard_list")
    ) {
        // Section 1: Up Next
        item(key = "home_up_next_section") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Up Next",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground
                )
                if (upNextItems.isEmpty()) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Nothing queued in Up Next yet", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "Track shows or pair Trakt in Profiles to see upcoming episodes here.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            OutlinedButton(
                                onClick = onGoToDiscover,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .focusRequester(firstFocusRequester)
                                    .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                            ) {
                                Text("Discover")
                            }
                        }
                    }
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        itemsIndexed(upNextItems, key = { _, it -> it.showMediaKey }) { index, up ->
                            val vod = up.toVodTitle()
                            UpNextCard(
                                item = up,
                                onClick = { onOpenDetail(vod) },
                                onOpenEpisodeDesc = { onOpenEpisodeDesc(up) },
                                onLaunch = { onLaunchAutoVod(vod, up.seasonNumber, up.episodeNumber) },
                                onRemove = { onDismissUpNext(up.showMediaKey, up.title) },
                                modifier = if (index == 0) Modifier.focusRequester(firstFocusRequester) else Modifier
                            )
                        }
                    }
                }
            }
        }

        // Section 2: Watchlists Header
        item(key = "home_watchlists_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Bookmarks,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Watchlists on Home",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
                TextButton(
                    onClick = onNavigateToWatchlists,
                    modifier = Modifier
                        .tvSelectionOutline(shape = RoundedCornerShape(20.dp))
                        .testTag("manage_home_watchlists_button")
                ) {
                    Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Choose Lists")
                }
            }
        }

        if (homeWatchlists.isEmpty()) {
            item(key = "home_watchlists_empty") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("No watchlists pinned to Home", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Open Watchlists in the sidebar and toggle \"Show on Home\" on any list you want displayed here.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = onNavigateToWatchlists,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                        ) {
                            Text("Open Watchlists")
                        }
                    }
                }
            }
        } else {
            items(homeWatchlists, key = { "home_wl_${it.id}" }) { wl ->
                val entries = remember(watchlistEntries, wl.id) {
                    watchlistEntries.filter { it.watchlistId == wl.id }
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${wl.name} (${entries.size})",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        TextButton(
                            onClick = onNavigateToWatchlists,
                            modifier = Modifier.tvSelectionOutline(shape = RoundedCornerShape(20.dp))
                        ) {
                            Text("View All")
                        }
                    }
                    if (entries.isEmpty()) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "This list is empty. Long-press or tap + on any title in Discover, Shows, or Movies to add it.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    } else {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(entries, key = { "home_entry_${it.id}" }) { entry ->
                                val vod = entry.toVodTitle()
                                val rec = watchedMap[vod.mediaKey]
                                MediaPosterCard(
                                    item = vod,
                                    isWatched = rec?.watchedCompleted == true,
                                    userRating = (rec?.userRating ?: 0L).toInt(),
                                    onClick = { onOpenDetail(vod) },
                                    onLongClick = { onQuickAddWatchlist(vod) },
                                    modifier = Modifier.width(156.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CatalogBrowseGrid(
    page: Int,
    activeMediaType: MediaType,
    columns: Int,
    filter: SearchFilter,
    catalogResults: List<VodTitle>,
    isCatalogLoading: Boolean,
    catalogWarning: String?,
    recommendations: List<RecommendationPick>,
    affinityProfile: GenreAffinityProfile?,
    watchedMap: Map<String, WatchedRecord>,
    firstFocusRequester: FocusRequester,
    onSelectDiscoverMediaType: ((MediaType) -> Unit)?,
    onOpenFilterDialog: () -> Unit,
    onUpdateFilter: ((SearchFilter) -> SearchFilter) -> Unit,
    onOpenDetail: (VodTitle) -> Unit,
    onLongPressWatchlist: (VodTitle) -> Unit,
    onDismissRecommended: (String, String) -> Unit,
    onLaunchAutoVod: (VodTitle, Int?, Int?) -> Unit
) {
    var removeRecommendedMode by remember(page, activeMediaType) { mutableStateOf(false) }

    val sectionTitle = when (page) {
        1 -> "Shows Catalog"
        2 -> "Movies Catalog"
        else -> if (activeMediaType == MediaType.SHOW) "Discover Shows" else "Discover Movies"
    }

    val showHeroSpotlight = filter.query.isBlank() && catalogResults.isNotEmpty()

    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        // Discover strict toggle: Shows OR Movies (Shows first & selected by default)
        if (onSelectDiscoverMediaType != null) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("discover_media_type_toggle")
                ) {
                    val showsShape = SegmentedButtonDefaults.itemShape(index = 0, count = 2)
                    val moviesShape = SegmentedButtonDefaults.itemShape(index = 1, count = 2)
                    SegmentedButton(
                        selected = activeMediaType == MediaType.SHOW,
                        onClick = { onSelectDiscoverMediaType(MediaType.SHOW) },
                        shape = showsShape,
                        icon = {
                            Icon(
                                imageVector = Icons.Default.Tv,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        modifier = Modifier
                            .focusRequester(firstFocusRequester)
                            .tvSelectionOutline(
                                selected = activeMediaType == MediaType.SHOW,
                                shape = showsShape
                            )
                            .testTag("discover_mode_shows")
                    ) {
                        Text("Shows")
                    }
                    SegmentedButton(
                        selected = activeMediaType == MediaType.MOVIE,
                        onClick = { onSelectDiscoverMediaType(MediaType.MOVIE) },
                        shape = moviesShape,
                        icon = {
                            Icon(
                                imageVector = Icons.Default.Movie,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        modifier = Modifier
                            .tvSelectionOutline(
                                selected = activeMediaType == MediaType.MOVIE,
                                shape = moviesShape
                            )
                            .testTag("discover_mode_movies")
                    ) {
                        Text("Movies")
                    }
                }
            }
        }
        // Active Movie Genre & Sub-Genre chips bar
        if (filter.selectedGenres.isNotEmpty() || filter.selectedSubGenres.isNotEmpty() || filter.only4k) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (filter.only4k) {
                        FilterChip(
                            selected = true,
                            onClick = { onUpdateFilter { it.copy(only4k = false) } },
                            label = { Text("4K UHD ✕") },
                            modifier = Modifier.tvSelectionOutline(selected = true, shape = RoundedCornerShape(8.dp))
                        )
                    }
                    filter.selectedGenres.sorted().forEach { genre ->
                        FilterChip(
                            selected = true,
                            onClick = {
                                onUpdateFilter { it.copy(selectedGenres = it.selectedGenres - genre) }
                            },
                            label = { Text("$genre ✕") },
                            modifier = Modifier.tvSelectionOutline(selected = true, shape = RoundedCornerShape(8.dp))
                        )
                    }
                    filter.selectedSubGenres.sorted().forEach { sub ->
                        FilterChip(
                            selected = true,
                            onClick = {
                                onUpdateFilter { it.copy(selectedSubGenres = it.selectedSubGenres - sub) }
                            },
                            label = { Text("$sub ✕") },
                            modifier = Modifier.tvSelectionOutline(selected = true, shape = RoundedCornerShape(8.dp))
                        )
                    }
                }
            }
        }

        // Hero Spotlight when not actively searching
        if (showHeroSpotlight) {
            val hero = catalogResults.first()
            item(span = { GridItemSpan(maxLineSpan) }) {
                HeroSpotlightBanner(
                    item = hero,
                    onOpenDetail = { onOpenDetail(hero) },
                    onLaunchVod = { onLaunchAutoVod(hero, null, null) },
                    primaryButtonFocusRequester = if (onSelectDiscoverMediaType == null) firstFocusRequester else null
                )
            }
        }

        // Personalized Recommendation Engine Row (strictly filtered by page media type, excludes watchlist & completed)
        if (filter.query.isBlank() && recommendations.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (activeMediaType == MediaType.SHOW) "Recommended Shows" else "Recommended Movies",
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                        }
                        FilterChip(
                            selected = removeRecommendedMode,
                            onClick = { removeRecommendedMode = !removeRecommendedMode },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = { Text(if (removeRecommendedMode) "Done" else "Remove") },
                            modifier = Modifier
                                .tvSelectionOutline(selected = removeRecommendedMode, shape = RoundedCornerShape(8.dp))
                                .testTag("toggle_remove_recommended_mode")
                        )
                    }
                    if (removeRecommendedMode) {
                        Text(
                            text = "Select any recommended title below to remove it from recommendations.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    if (affinityProfile != null && affinityProfile.topGenres.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            affinityProfile.topGenres.take(3).forEach { (g, _) ->
                                val isGenreSelected = g in filter.selectedGenres
                                FilterChip(
                                    selected = isGenreSelected,
                                    onClick = {
                                        onUpdateFilter { it.copy(selectedGenres = setOf(g)) }
                                    },
                                    label = { Text(g) },
                                    modifier = Modifier.tvSelectionOutline(
                                        selected = isGenreSelected,
                                        shape = RoundedCornerShape(8.dp)
                                    )
                                )
                            }
                        }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(recommendations.take(10), key = { "rec_${page}_${it.item.mediaKey}" }) { pick ->
                            val recRecord = watchedMap[pick.item.mediaKey]
                            MediaPosterCard(
                                item = pick.item,
                                isWatched = recRecord?.watchedCompleted == true,
                                userRating = (recRecord?.userRating ?: 0L).toInt(),
                                badgeNote = pick.reason,
                                onClick = { onOpenDetail(pick.item) },
                                onLongClick = { onLongPressWatchlist(pick.item) },
                                onDismiss = { onDismissRecommended(pick.item.mediaKey, pick.item.title) },
                                removeMode = removeRecommendedMode,
                                modifier = Modifier.width(154.dp)
                            )
                        }
                    }
                }
            }
        }

        // Main Catalog Header + Genre/Sub-Genre shortcut for Movies & Discover
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (filter.query.isNotBlank()) {
                            "Results for \"${filter.query}\" (${catalogResults.size})"
                        } else {
                            "$sectionTitle (${catalogResults.size})"
                        },
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Long-press or tap + on any card to add to a watchlist",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (activeMediaType == MediaType.MOVIE) {
                    TextButton(
                        onClick = onOpenFilterDialog,
                        modifier = Modifier.tvSelectionOutline(shape = RoundedCornerShape(20.dp))
                    ) {
                        Text("Genres A–Z")
                    }
                } else {
                    Text(
                        text = filter.sortOption.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        if (!catalogWarning.isNullOrBlank()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.small
                ) {
                    Text(
                        text = catalogWarning,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }

        if (catalogResults.isEmpty() && !isCatalogLoading) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_empty_watchlist),
                        contentDescription = "No results illustration",
                        modifier = Modifier
                            .height(160.dp)
                            .clip(MaterialTheme.shapes.medium)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "No matching titles found",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = "Try clearing filters or searching another movie, show, or actor.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            itemsIndexed(catalogResults, key = { _, it -> "${page}_${it.mediaKey}" }) { index, item ->
                val record = watchedMap[item.mediaKey]
                val attachFirstFocus = onSelectDiscoverMediaType == null && !showHeroSpotlight && index == 0
                MediaPosterCard(
                    item = item,
                    isWatched = record?.watchedCompleted == true,
                    userRating = (record?.userRating ?: 0L).toInt(),
                    onClick = { onOpenDetail(item) },
                    onLongClick = { onLongPressWatchlist(item) },
                    modifier = if (attachFirstFocus) Modifier.focusRequester(firstFocusRequester) else Modifier
                )
            }
        }
    }
}

@Composable
private fun HeroSpotlightBanner(
    item: VodTitle,
    onOpenDetail: () -> Unit,
    onLaunchVod: () -> Unit,
    primaryButtonFocusRequester: FocusRequester? = null
) {
    Card(
        shape = MaterialTheme.shapes.large,
        modifier = Modifier
            .fillMaxWidth()
            .height(210.dp)
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), MaterialTheme.shapes.large)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            val backdrop = item.backdropUrl ?: item.posterUrl
            if (!backdrop.isNullOrBlank()) {
                AsyncImage(
                    model = backdrop,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Image(
                    painter = painterResource(id = R.drawable.img_hero_cinema),
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                MaterialTheme.colorScheme.background.copy(alpha = 0.95f),
                                MaterialTheme.colorScheme.background.copy(alpha = 0.65f),
                                Color.Transparent
                            )
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(20.dp)
                    .fillMaxWidth(0.75f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val verifiedApps = item.verifiedVodApps
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.9f),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = if (verifiedApps.isNotEmpty()) {
                            "SPOTLIGHT • ${verifiedApps.joinToString(" / ")}"
                        } else {
                            "SPOTLIGHT"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (item.subtitleSummary.isNotBlank()) {
                    Text(
                        text = item.subtitleSummary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (verifiedApps.isNotEmpty()) {
                        Button(
                            onClick = onLaunchVod,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .then(
                                    if (primaryButtonFocusRequester != null) {
                                        Modifier.focusRequester(primaryButtonFocusRequester)
                                    } else Modifier
                                )
                                .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Watch Now")
                        }
                    }
                    OutlinedButton(
                        onClick = onOpenDetail,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .then(
                                if (verifiedApps.isEmpty() && primaryButtonFocusRequester != null) {
                                    Modifier.focusRequester(primaryButtonFocusRequester)
                                } else Modifier
                            )
                            .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                    ) {
                        Text("Details")
                    }
                }
            }
        }
    }
}

@Composable
private fun UpNextCard(
    item: UpNextItem,
    onClick: () -> Unit,
    onOpenEpisodeDesc: () -> Unit,
    onLaunch: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = MaterialTheme.shapes.medium,
        modifier = modifier
            .width(326.dp)
            .clip(MaterialTheme.shapes.medium)
            .tvFocusBorderOverlay(focused = isFocused, shape = MaterialTheme.shapes.medium)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onClick
            )
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(60.dp, 90.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surface)
            ) {
                if (!item.posterUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = item.posterUrl,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(4.dp)
                    ) {
                        Text(
                            text = item.codeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(4.dp)
                    ) {
                        Text(
                            text = "${item.unwatchedReleasedCount} avail",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = item.episodeTitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .focusProperties { canFocus = false }
                        .clickable(onClick = onOpenEpisodeDesc)
                )
                Text(
                    text = item.episodeOverview.ifBlank { "Tap episode title for full synopsis." },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Aired: ${if (item.airDate.isNotBlank()) formatShortIsoDate(item.airDate) else "TBD"} • Watched: ${if (item.lastWatchedDate.isNotBlank()) formatShortIsoDate(item.lastWatchedDate) else "Not yet"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                RatingBadgesRow(
                    tmdbRating = item.tmdbRating,
                    imdbRating = item.imdbRating,
                    rtScore = item.rtScore,
                    compact = true,
                    imdbId = item.imdbId,
                    title = item.title,
                    imdbUrl = item.imdbUrl,
                    rtUrl = item.rtUrl,
                    showExternalLinksWhenMissing = true,
                    focusableLinks = false
                )
            }
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                IconButton(
                    onClick = onLaunch,
                    modifier = Modifier
                        .size(44.dp)
                        .tvSelectionOutline(shape = CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = "Launch ${item.codeLabel}",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier
                        .size(44.dp)
                        .tvSelectionOutline(shape = CircleShape)
                        .testTag("remove_upnext_home_${item.showMediaKey}")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Remove ${item.title} from Up Next",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}
