package com.example.ember.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.RemoveDone
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.local.EpisodeWatchProgressEntity
import com.example.data.repository.EpisodeCastMember
import com.example.data.repository.ImdbHeaderBarUiModel
import com.example.data.repository.WatchProgressRepository
import com.example.data.repository.WatchProgressSummary
import com.example.ember.EmberAvailability
import com.example.ember.EmberCard
import com.example.ember.EmberEpisode
import com.example.ember.EmberSeason
import com.example.ember.EmberTitleDetail
import com.example.ember.EmberUiState
import com.example.ember.EmberWatchApp
import com.example.ui.components.tvSelectionOutline
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val CamRedAccent = Color(0xFFEF4444)
private val TitleImdbGold = Color(0xFFF59E0B)
private val TitleRtCoral = Color(0xFFFB7185)
private val TitleMetaGreen = Color(0xFF34D399)
private val TitleWatchlistGreen = Color(0xFF22C55E)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EmberTitleOverlay(
    state: EmberUiState,
    onClose: () -> Unit,
    onRetry: () -> Unit = {},
    onSelectSeason: (Int) -> Unit,
    onLaunchHeatVod: (EmberCard, EmberSeason?, EmberEpisode?) -> Unit,
    onSearchHeatVod: (EmberCard) -> Unit = {},
    onLaunchVodUltra: (EmberCard, EmberSeason?, EmberEpisode?) -> Unit,
    onPlayTrailer: (String) -> Unit,
    onToggleMovieWatched: (EmberCard) -> Unit,
    onToggleEpisodeWatched: (EmberCard, Int, Int) -> Unit,
    onToggleTraktWatchlist: (EmberCard) -> Unit = {},
    onToggleVseeList: (Int, EmberCard) -> Unit = { _, _ -> },
    onToggleSeasonWatched: (Int, Boolean) -> Unit = { _, _ -> },
    onToggleAllSeasonsWatched: (Boolean) -> Unit = {},
    onOpenEpisodeDetail: (EmberCard, EmberSeason, EmberEpisode) -> Unit = { _, _, _ -> },
    onToggleSyncedWatchlist: (String, EmberCard) -> Unit = { _, _ -> },
    onToggleUnifiedWatchlist: (String, EmberCard) -> Unit = { id, c -> onToggleSyncedWatchlist(id, c) },
    onOpenPersonProfile: (Int, String, String?) -> Unit = { _, _, _ -> }
) {
    val card = state.activeCard ?: return
    val detail = state.activeDetail
    var showWatchlistModal by remember(card.key) { mutableStateOf(false) }
    var showExtendedInfoModal by remember(card.key) { mutableStateOf(false) }
    var showInlineTrailer by remember(card.key) { mutableStateOf(false) }
    var focusedEpisodePair by remember(card.key) { mutableStateOf<Pair<Int, Int>?>(null) }

    BackHandler(enabled = !showInlineTrailer && !showExtendedInfoModal && !showWatchlistModal, onBack = onClose)

    val episodeListState = rememberLazyListState()
    val showHeaderScrollState = rememberScrollState()
    val movieScrollState = rememberScrollState()

    val hasHeatVod = !state.isDetailLoading && EmberAvailability.hasHeatVod(detail)
    val hasVodUltra = !state.isDetailLoading && EmberAvailability.hasVodUltra(detail)
    val heatQuality = EmberAvailability.qualityFor(detail, EmberWatchApp.HeatVod)
    val ultraQuality = EmberAvailability.qualityFor(detail, EmberWatchApp.VodUltra)
    val boxHasAnyVodApp = state.isHeatVodInstalled || state.isVodUltraInstalled
    val canShowHeatButton = hasHeatVod && (!boxHasAnyVodApp || state.isHeatVodInstalled)
    val canShowUltraButton = hasVodUltra && (!boxHasAnyVodApp || state.isVodUltraInstalled)
    val missingBoxAppsLabel = if (boxHasAnyVodApp && !state.isDetailLoading) {
        EmberAvailability.missingInstalledAppsLabel(
            detail = detail,
            heatVodInstalled = state.isHeatVodInstalled,
            vodUltraInstalled = state.isVodUltraInstalled
        )
    } else null

    val activeSeason = state.activeSeasons.firstOrNull { it.number == state.selectedSeasonNumber }
        ?: state.activeSeasons.firstOrNull()

    val isCamRelease = card.isCamRelease || detail?.isCamRelease == true

    // Resolve next unwatched available episode per platform for Autopilot Watch Next chips
    val nextHeatEpisode = remember(detail, state.activeSeasons, state.watchedEpisodes) {
        if (card.isShow && state.activeSeasons.isNotEmpty()) {
            EmberAvailability.resolveNextAvailableUnwatchedEpisode(
                detail = detail,
                seasons = state.activeSeasons,
                watchedEpisodes = state.watchedEpisodes,
                targetApp = EmberWatchApp.HeatVod
            )
        } else null
    }
    val nextUltraEpisode = remember(detail, state.activeSeasons, state.watchedEpisodes) {
        if (card.isShow && state.activeSeasons.isNotEmpty()) {
            EmberAvailability.resolveNextAvailableUnwatchedEpisode(
                detail = detail,
                seasons = state.activeSeasons,
                watchedEpisodes = state.watchedEpisodes,
                targetApp = EmberWatchApp.VodUltra
            )
        } else null
    }
    val heatWatchNextEnabled = !card.isShow || state.activeSeasons.isEmpty() || nextHeatEpisode != null
    val ultraWatchNextEnabled = !card.isShow || state.activeSeasons.isEmpty() || nextUltraEpisode != null

    val hasAnyAvailableEpisodeInSeasons = remember(detail, state.activeSeasons) {
        if (!card.isShow || state.activeSeasons.isEmpty()) {
            false
        } else {
            state.activeSeasons.any { s ->
                val seasonUltra = EmberAvailability.episodeAvailableOnVodUltra(detail, s)
                s.episodes.any { ep ->
                    val availableOnPlatform = ep.heatId.isNotBlank() || seasonUltra
                    WatchProgressRepository.isAiredAndAvailable(
                        airDate = ep.airDate.takeIf { it.isNotBlank() },
                        isAvailable = availableOnPlatform
                    )
                }
            }
        }
    }

    val isShowAllCaughtUp = card.isShow && (
        (state.activeWatchSummary != null &&
            state.activeWatchSummary.isShow &&
            state.activeWatchSummary.totalAiredCount > 0 &&
            state.activeWatchSummary.unwatchedAiredCount == 0) ||
            (hasAnyAvailableEpisodeInSeasons && nextHeatEpisode == null && nextUltraEpisode == null)
    )

    val resolvedTrailerKey = remember(detail?.trailer, state.activeImdbHeaderBar?.trailerKey, card.trailerKey) {
        detail?.trailer?.takeIf { it.isNotBlank() }
            ?: state.activeImdbHeaderBar?.trailerKey?.takeIf { it.isNotBlank() }
            ?: card.trailerKey?.takeIf { it.isNotBlank() }
    }

    val modalWatchlists = remember(
        state.unifiedWatchlists,
        state.syncedWatchlists,
        state.vseeLists,
        state.isTraktConnected
    ) {
        resolveUnifiedWatchlistsForModal(state)
    }
    val containingWatchlistIds = state.watchlistIdsContaining(card)

    val focusedEpisode: Pair<EmberSeason, EmberEpisode>? = remember(focusedEpisodePair, state.activeSeasons) {
        val pair = focusedEpisodePair ?: return@remember null
        val s = state.activeSeasons.firstOrNull { it.number == pair.first } ?: return@remember null
        val e = s.episodes.firstOrNull { it.episode == pair.second } ?: return@remember null
        s to e
    }
    val focusedEpisodeEntity: EpisodeWatchProgressEntity? = focusedEpisodePair?.let {
        state.activeEpisodeProgressMap[it]
    }

    val backFocusRequester = remember(card.key) { FocusRequester() }
    val infoActionFocusRequester = remember(card.key) { FocusRequester() }

    val isShowWithEpisodes = card.isShow && state.activeSeasons.isNotEmpty()

    // Always reset scroll position to the very top whenever EmberTitleOverlay opens for a title
    LaunchedEffect(card.key) {
        focusedEpisodePair = null
        showInlineTrailer = false
        showExtendedInfoModal = false
        if (isShowWithEpisodes) {
            showHeaderScrollState.scrollTo(0)
            episodeListState.scrollToItem(0)
        } else {
            movieScrollState.scrollTo(0)
        }
        withFrameNanos { }
        val focusedInfo = runCatching { infoActionFocusRequester.requestFocus() }.isSuccess
        if (!focusedInfo) {
            runCatching { backFocusRequester.requestFocus() }
        }
    }
    LaunchedEffect(card.key, state.selectedSeasonNumber) {
        if (isShowWithEpisodes) {
            episodeListState.scrollToItem(0)
        }
        if (!state.isDetailLoading) {
            withFrameNanos { }
            runCatching { infoActionFocusRequester.requestFocus() }
        }
    }
    LaunchedEffect(card.key, state.isDetailLoading) {
        if (!state.isDetailLoading) {
            withFrameNanos { }
            val focusedInfo = runCatching { infoActionFocusRequester.requestFocus() }.isSuccess
            if (!focusedInfo) {
                runCatching { backFocusRequester.requestFocus() }
            }
        }
    }
    LaunchedEffect(showInlineTrailer) {
        if (showInlineTrailer && !isShowWithEpisodes) {
            withFrameNanos { }
            movieScrollState.animateScrollTo(movieScrollState.maxValue)
        }
    }

    val onInfoChipClick: () -> Unit = {
        val epPair = focusedEpisode
        if (epPair != null) {
            onOpenEpisodeDetail(card, epPair.first, epPair.second)
        } else {
            showExtendedInfoModal = !showExtendedInfoModal
        }
    }

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier
            .fillMaxSize()
            .testTag("ember_title_overlay")
    ) {
        if (isShowWithEpisodes) {
            // TV Show layout: Bounded top header above the "Episodes" pane so Season Tabs,
            // Season Batch Controls, and the scrollable Episode list NEVER collapse or hide —
            // even on 540dp TV viewports or when all episodes/seasons/shows are marked watched.
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val heroMaxHeight = (maxHeight - 310.dp)
                    .coerceIn(130.dp, (maxHeight * 0.44f).coerceAtLeast(130.dp))

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TitleFrozenHeaderSection(
                        card = card,
                        detail = detail,
                        state = state,
                        isCompactForShow = true,
                        heroMaxHeight = heroMaxHeight,
                        heroScrollState = showHeaderScrollState,
                        isCamRelease = isCamRelease,
                        isShowAllCaughtUp = isShowAllCaughtUp,
                        hasHeatVod = hasHeatVod,
                        hasVodUltra = hasVodUltra,
                        heatQuality = heatQuality,
                        ultraQuality = ultraQuality,
                        canShowHeatButton = canShowHeatButton,
                        canShowUltraButton = canShowUltraButton,
                        heatWatchNextEnabled = heatWatchNextEnabled,
                        ultraWatchNextEnabled = ultraWatchNextEnabled,
                        missingBoxAppsLabel = missingBoxAppsLabel,
                        containingWatchlistCount = containingWatchlistIds.size,
                        focusedEpisode = focusedEpisode,
                        focusedEpisodeEntity = focusedEpisodeEntity,
                        resolvedTrailerKey = resolvedTrailerKey,
                        showInlineTrailer = showInlineTrailer,
                        showExtendedInfoBanner = showExtendedInfoModal,
                        backFocusRequester = backFocusRequester,
                        infoActionFocusRequester = infoActionFocusRequester,
                        onHeaderFocused = { focusedEpisodePair = null },
                        onClose = onClose,
                        onRetry = onRetry,
                        onInfoClick = onInfoChipClick,
                        onWatchNextHeat = {
                            onLaunchHeatVod(card, nextHeatEpisode?.first, nextHeatEpisode?.second)
                        },
                        onWatchNextUltra = {
                            onLaunchVodUltra(card, nextUltraEpisode?.first, nextUltraEpisode?.second)
                        },
                        onToggleInlineTrailer = { showInlineTrailer = !showInlineTrailer },
                        onOpenExternalTrailer = onPlayTrailer,
                        onToggleMovieWatched = { onToggleMovieWatched(card) },
                        onOpenWatchlistModal = { showWatchlistModal = true },
                        onOpenPersonProfile = onOpenPersonProfile
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))

                    // Lower Scrollable Section starting at "Episodes"
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .testTag("episodes_scrollable_pane"),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Episodes",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.testTag("episodes_section_header")
                        )

                        // Horizontal Row of Season Tabs
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .requiredHeightIn(min = 40.dp)
                                .focusGroup()
                                .onFocusChanged { if (it.hasFocus) focusedEpisodePair = null }
                                .testTag("season_tabs_row")
                        ) {
                            items(state.activeSeasons, key = { it.number }) { season ->
                                val selected = season.number == activeSeason?.number
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        focusedEpisodePair = null
                                        onSelectSeason(season.number)
                                    },
                                    label = {
                                        Text(
                                            text = if (season.number == 0) "Specials" else "Season ${season.number}",
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    },
                                    modifier = Modifier
                                        .requiredHeightIn(min = 40.dp)
                                        .tvSelectionOutline(shape = RoundedCornerShape(10.dp))
                                        .testTag("season_chip_${season.number}")
                                )
                            }
                        }

                        // Season Batch Controls BELOW Season tabs and ABOVE the first episode.
                        // Enforced non-collapsible height so buttons never squash when all episodes/seasons are watched.
                        if (activeSeason != null) {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .requiredHeightIn(min = 42.dp)
                                    .focusGroup()
                                    .onFocusChanged { if (it.hasFocus) focusedEpisodePair = null }
                                    .testTag("season_batch_controls_row")
                            ) {
                                item(key = "mark_season_watched") {
                                    SeasonBatchActionButton(
                                        label = "Mark Season Watched",
                                        icon = Icons.Default.DoneAll,
                                        tint = MaterialTheme.colorScheme.primary,
                                        testTag = "mark_season_watched_button",
                                        onClick = { onToggleSeasonWatched(activeSeason.number, true) }
                                    )
                                }
                                item(key = "mark_season_unwatched") {
                                    SeasonBatchActionButton(
                                        label = "Mark Season Unwatched",
                                        icon = Icons.Default.RemoveDone,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        testTag = "mark_season_unwatched_button",
                                        onClick = { onToggleSeasonWatched(activeSeason.number, false) }
                                    )
                                }
                                item(key = "mark_all_seasons_watched") {
                                    SeasonBatchActionButton(
                                        label = "Mark All Seasons Watched",
                                        icon = Icons.Default.DoneAll,
                                        tint = TitleWatchlistGreen,
                                        testTag = "mark_all_seasons_watched_button",
                                        onClick = { onToggleAllSeasonsWatched(true) }
                                    )
                                }
                                item(key = "mark_all_seasons_unwatched") {
                                    SeasonBatchActionButton(
                                        label = "Mark All Seasons Unwatched",
                                        icon = Icons.Default.RemoveDone,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        testTag = "mark_all_seasons_unwatched_button",
                                        onClick = { onToggleAllSeasonsWatched(false) }
                                    )
                                }
                            }

                            val seasonHasUltra = canShowUltraButton && EmberAvailability.episodeAvailableOnVodUltra(detail, activeSeason)
                            // Hide Watched / Show Only Watched is strictly scoped to top-level poster cards.
                            // Inside TV Show drill-down, ALWAYS render 100% of the selected season's episodes
                            // with the green watched checkmark icon so users can review, replay, or toggle watched status.
                            val allSeasonEpisodes = activeSeason.episodes
                            LazyColumn(
                                state = episodeListState,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .heightIn(min = 120.dp)
                                    .testTag("episodes_lazy_list"),
                                contentPadding = PaddingValues(bottom = 20.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(
                                    items = allSeasonEpisodes,
                                    key = { "${activeSeason.number}_${it.episode}" }
                                ) { episode ->
                                    val epHeatAvailable = canShowHeatButton && EmberAvailability.episodeAvailableOnHeatVod(detail, episode)
                                    val isWatched = (activeSeason.number to episode.episode) in state.watchedEpisodes
                                    val epEntity = state.activeEpisodeProgressMap[activeSeason.number to episode.episode]
                                    EmberEpisodeRow(
                                        seasonNumber = activeSeason.number,
                                        episode = episode,
                                        episodeEntity = epEntity,
                                        isWatched = isWatched,
                                        canLaunchHeatVod = epHeatAvailable,
                                        canLaunchVodUltra = seasonHasUltra,
                                        onFocused = { focusedEpisodePair = activeSeason.number to episode.episode },
                                        onLaunchHeatVod = { onLaunchHeatVod(card, activeSeason, episode) },
                                        onLaunchVodUltra = { onLaunchVodUltra(card, activeSeason, episode) },
                                        onToggleWatched = { onToggleEpisodeWatched(card, activeSeason.number, episode.episode) },
                                        onOpenDetails = { onOpenEpisodeDetail(card, activeSeason, episode) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // Movie (or TV Show before seasons load): Scrollable from top (reset to 0 on open)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(movieScrollState)
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                TitleFrozenHeaderSection(
                    card = card,
                    detail = detail,
                    state = state,
                    isCompactForShow = false,
                    isCamRelease = isCamRelease,
                    isShowAllCaughtUp = isShowAllCaughtUp,
                    hasHeatVod = hasHeatVod,
                    hasVodUltra = hasVodUltra,
                    heatQuality = heatQuality,
                    ultraQuality = ultraQuality,
                    canShowHeatButton = canShowHeatButton,
                    canShowUltraButton = canShowUltraButton,
                    heatWatchNextEnabled = heatWatchNextEnabled,
                    ultraWatchNextEnabled = ultraWatchNextEnabled,
                    missingBoxAppsLabel = missingBoxAppsLabel,
                    containingWatchlistCount = containingWatchlistIds.size,
                    focusedEpisode = null,
                    focusedEpisodeEntity = null,
                    resolvedTrailerKey = resolvedTrailerKey,
                    showInlineTrailer = showInlineTrailer,
                    showExtendedInfoBanner = showExtendedInfoModal,
                    backFocusRequester = backFocusRequester,
                    infoActionFocusRequester = infoActionFocusRequester,
                    onHeaderFocused = {},
                    onClose = onClose,
                    onRetry = onRetry,
                    onInfoClick = onInfoChipClick,
                    onWatchNextHeat = { onLaunchHeatVod(card, null, null) },
                    onWatchNextUltra = { onLaunchVodUltra(card, null, null) },
                    onToggleInlineTrailer = { showInlineTrailer = !showInlineTrailer },
                    onOpenExternalTrailer = onPlayTrailer,
                    onToggleMovieWatched = { onToggleMovieWatched(card) },
                    onOpenWatchlistModal = { showWatchlistModal = true },
                    onOpenPersonProfile = onOpenPersonProfile
                )
            }
        }
    }

    // Unified Watchlists Selector Modal (clean names, NO item counts, green checkmark on right, immediate toggle)
    if (showWatchlistModal) {
        WatchlistsSelectorModal(
            card = card,
            watchlists = modalWatchlists,
            containingWatchlistIds = containingWatchlistIds,
            onToggleWatchlist = { wlId -> onToggleUnifiedWatchlist(wlId, card) },
            onDismiss = { showWatchlistModal = false }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TitleFrozenHeaderSection(
    card: EmberCard,
    detail: EmberTitleDetail?,
    state: EmberUiState,
    isCompactForShow: Boolean,
    heroMaxHeight: Dp? = null,
    heroScrollState: ScrollState? = null,
    isCamRelease: Boolean,
    isShowAllCaughtUp: Boolean,
    hasHeatVod: Boolean,
    hasVodUltra: Boolean,
    heatQuality: String?,
    ultraQuality: String?,
    canShowHeatButton: Boolean,
    canShowUltraButton: Boolean,
    heatWatchNextEnabled: Boolean,
    ultraWatchNextEnabled: Boolean,
    missingBoxAppsLabel: String?,
    containingWatchlistCount: Int,
    focusedEpisode: Pair<EmberSeason, EmberEpisode>?,
    focusedEpisodeEntity: EpisodeWatchProgressEntity?,
    resolvedTrailerKey: String?,
    showInlineTrailer: Boolean,
    showExtendedInfoBanner: Boolean,
    backFocusRequester: FocusRequester,
    infoActionFocusRequester: FocusRequester,
    onHeaderFocused: () -> Unit,
    onClose: () -> Unit,
    onRetry: () -> Unit,
    onInfoClick: () -> Unit,
    onWatchNextHeat: () -> Unit,
    onWatchNextUltra: () -> Unit,
    onToggleInlineTrailer: () -> Unit,
    onOpenExternalTrailer: (String) -> Unit,
    onToggleMovieWatched: () -> Unit,
    onOpenWatchlistModal: () -> Unit,
    onOpenPersonProfile: (Int, String, String?) -> Unit
) {
    val posterWidth = if (isCompactForShow) 108.dp else 168.dp

    // Main-First Cast sorted strictly by billing order ascending (0..N), excluding all crew
    val orderedMainCast: List<EpisodeCastMember> = remember(state.activeImdbHeaderBar?.mainCast, detail?.cast) {
        val tmdbMain = state.activeImdbHeaderBar?.mainCast.orEmpty()
            .filter { !it.isCrew && !it.isGuestStar && it.name.isNotBlank() }
            .sortedWith(compareBy<EpisodeCastMember> { it.order }.thenBy { it.id })
        if (tmdbMain.isNotEmpty()) {
            tmdbMain
        } else {
            detail?.cast.orEmpty()
                .filter { it.isNotBlank() }
                .mapIndexed { idx, actorName ->
                    EpisodeCastMember(
                        id = 0,
                        name = actorName,
                        character = "",
                        profileUrl = null,
                        isGuestStar = false,
                        isCrew = false,
                        order = idx
                    )
                }
        }
    }

    val orderedGuestStars: List<EpisodeCastMember> = remember(state.activeImdbHeaderBar?.guestStars) {
        state.activeImdbHeaderBar?.guestStars.orEmpty()
            .filter { !it.isCrew && it.name.isNotBlank() }
            .sortedWith(compareBy<EpisodeCastMember> { it.order }.thenBy { it.id })
    }

    // Watch action naming convention:
    // TV Shows -> "Watch Next on Heat VOD" / "Watch Next on VOD Ultra"
    // Movies & Episodes -> "Watch on Heat VOD" / "Watch on VOD Ultra"
    val heatVodActionLabel = if (card.isShow) "Watch Next on Heat VOD" else "Watch on Heat VOD"
    val vodUltraActionLabel = if (card.isShow) "Watch Next on VOD Ultra" else "Watch on VOD Ultra"

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { if (it.hasFocus) onHeaderFocused() }
            .testTag("title_frozen_header"),
        verticalArrangement = Arrangement.spacedBy(if (isCompactForShow) 8.dp else 12.dp)
    ) {
        // Deduplicated Top Bar (NO separate top IMDb bar; leaves end=160.dp clear for top-right Clock/Date overlay)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(end = 160.dp)
                .focusGroup(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            IconButton(
                onClick = onClose,
                modifier = Modifier
                    .size(48.dp)
                    .focusRequester(backFocusRequester)
                    .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                    .testTag("title_back_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Text(
                text = card.title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            // Compact inline All-Watched badge when showing TV Show episodes so header height NEVER expands
            if (isShowAllCaughtUp && isCompactForShow) {
                Surface(
                    color = TitleWatchlistGreen.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.2.dp, TitleWatchlistGreen.copy(alpha = 0.78f)),
                    modifier = Modifier.testTag("show_all_caught_up_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = "All caught up",
                            tint = TitleWatchlistGreen,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "You are all caught up!",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = TitleWatchlistGreen,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }

        if (state.isDetailLoading) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
            )
        }

        // Full-width All-Watched Splash Banner for non-compact layout
        if (isShowAllCaughtUp && !isCompactForShow) {
            Surface(
                color = TitleWatchlistGreen.copy(alpha = 0.16f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.5.dp, TitleWatchlistGreen.copy(alpha = 0.78f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("show_all_caught_up_banner")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = "All caught up",
                        tint = TitleWatchlistGreen,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = "You are all caught up!",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = TitleWatchlistGreen
                    )
                }
            }
        }

        // Hero Row: Poster + 3-Row Header / Reactive Episode Info + CAM Badge + Action Row.
        // For TV shows with episodes, bound height & scroll ONLY this hero body so the Top Bar
        // (Back, Title, inline All Caught Up badge) stays pinned and the Episodes pane never collapses.
        val heroRowModifier = if (heroMaxHeight != null && heroScrollState != null) {
            Modifier
                .fillMaxWidth()
                .heightIn(max = heroMaxHeight)
                .verticalScroll(heroScrollState)
        } else {
            Modifier.fillMaxWidth()
        }
        Row(
            modifier = heroRowModifier,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .width(posterWidth)
                    .aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                val poster = card.posterAt(500)
                if (!poster.isNullOrBlank()) {
                    AsyncImage(
                        model = poster,
                        contentDescription = card.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = if (card.isShow) Icons.Default.Tv else Icons.Default.Movie,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(38.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(if (isCompactForShow) 6.dp else 10.dp)
            ) {
                // Strict 3-Row Header Information Section:
                // Row 1: [ Release Year ] | [ MPAA Rating (+ TV Descriptors) ] | [ Runtime ] | [ Video Resolution ]
                // Row 2: [ IMDb Score + Votes ] | [ Rotten Tomatoes % ] | [ Metascore ]
                // Row 3: Full MPAA Content Advisory Reason string
                ConsolidatedTitleImdbInfoRow(
                    card = card,
                    detail = detail,
                    header = state.activeImdbHeaderBar,
                    showVodChips = !state.isDetailLoading && (hasHeatVod || hasVodUltra),
                    hasHeatVod = hasHeatVod,
                    hasVodUltra = hasVodUltra,
                    heatQuality = heatQuality,
                    ultraQuality = ultraQuality
                )

                // Reactive Info Block: switches between Focused Episode Info and Overall Show/Movie Info
                if (focusedEpisode != null) {
                    val (epSeason, ep) = focusedEpisode
                    val isEpWatched = (epSeason.number to ep.episode) in state.watchedEpisodes ||
                        (focusedEpisodeEntity?.isWatched == true)
                    FocusedEpisodeHeaderPanel(
                        seasonNumber = epSeason.number,
                        episode = ep,
                        episodeEntity = focusedEpisodeEntity,
                        isWatched = isEpWatched
                    )
                } else {
                    if (card.genres.isNotEmpty()) {
                        Text(
                            text = card.genres.joinToString(" • "),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    val synopsis = detail?.overview?.takeIf { it.isNotBlank() }
                        ?: detail?.blurb?.takeIf { it.isNotBlank() }
                    if (!synopsis.isNullOrBlank()) {
                        Text(
                            text = synopsis,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = if (showExtendedInfoBanner) 12 else if (isCompactForShow) 2 else 5,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("title_overview_text")
                        )
                    }

                    // Main-First Cast Section (ONLY Main Cast upfront sorted by billing order 0..N; crew excluded)
                    if (orderedMainCast.isNotEmpty()) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("title_main_cast_section")
                        ) {
                            Text(
                                text = "Main Cast",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusGroup()
                                    .testTag("title_cast_chips_row")
                            ) {
                                items(
                                    items = orderedMainCast.take(12),
                                    key = { "main_${it.id}_${it.name}_${it.order}" }
                                ) { member ->
                                    val tag = "title_cast_chip_${member.name.lowercase().replace(Regex("[^a-z0-9]+"), "_")}"
                                    TitleCastChip(
                                        member = member,
                                        testTag = tag,
                                        onClick = { onOpenPersonProfile(member.id, member.name, member.profileUrl) }
                                    )
                                }
                            }
                        }
                    }

                    // Separate Guest Stars row (when guest stars are present)
                    if (orderedGuestStars.isNotEmpty()) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("title_guest_stars_section")
                        ) {
                            Text(
                                text = "Guest Stars",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusGroup()
                                    .testTag("title_guest_stars_row")
                            ) {
                                items(
                                    items = orderedGuestStars.take(12),
                                    key = { "guest_${it.id}_${it.name}_${it.order}" }
                                ) { member ->
                                    val tag = "title_guest_chip_${member.name.lowercase().replace(Regex("[^a-z0-9]+"), "_")}"
                                    TitleCastChip(
                                        member = member,
                                        testTag = tag,
                                        onClick = { onOpenPersonProfile(member.id, member.name, member.profileUrl) }
                                    )
                                }
                            }
                        }
                    }

                    // Watch Progress Info Panel (available-only unwatched count & progress bar)
                    state.activeWatchSummary?.let { summary ->
                        NaboWatchInfoPanel(
                            summary = summary,
                            compact = isCompactForShow,
                            hideCaughtUpBadge = isShowAllCaughtUp
                        )
                    }
                }

                // Inert Red-Outline CAM Badge Chip directly below description and above Watch chips
                if (isCamRelease) {
                    InertCamBadgeChip()
                }

                // Consolidated Action Row:
                // [ Info ] chip MUST appear BEFORE all [ Watch on... ] launcher chips and serves as default D-pad focus anchor.
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .focusGroup()
                        .testTag("title_detail_action_row")
                ) {
                    // 1. [ Info ] chip FIRST (default D-pad focus anchor)
                    OutlinedButton(
                        onClick = onInfoClick,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.8f)),
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .focusRequester(infoActionFocusRequester)
                            .tvSelectionOutline(shape = RoundedCornerShape(22.dp))
                            .testTag("detail_info_action_chip")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = "Info",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "Info",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    // 2. Heat VOD launcher chip
                    if (canShowHeatButton) {
                        Button(
                            onClick = onWatchNextHeat,
                            enabled = heatWatchNextEnabled,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .tvSelectionOutline(shape = RoundedCornerShape(22.dp))
                                .testTag("watch_heat_vod_button")
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = heatVodActionLabel,
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }

                    // 3. VOD Ultra launcher chip
                    if (canShowUltraButton) {
                        Button(
                            onClick = onWatchNextUltra,
                            enabled = ultraWatchNextEnabled,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.secondary,
                                contentColor = MaterialTheme.colorScheme.onSecondary
                            ),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .tvSelectionOutline(shape = RoundedCornerShape(22.dp))
                                .testTag("watch_vod_ultra_button")
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = vodUltraActionLabel,
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }

                    if (!state.isDetailLoading && !canShowHeatButton && !canShowUltraButton) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                text = when {
                                    missingBoxAppsLabel != null ->
                                        "Available on $missingBoxAppsLabel (not installed on this box)"
                                    else ->
                                        state.detailError ?: "Not currently available on Heat VOD or VOD Ultra"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            )
                        }
                        if (detail == null) {
                            OutlinedButton(
                                onClick = onRetry,
                                modifier = Modifier
                                    .heightIn(min = 44.dp)
                                    .tvSelectionOutline(shape = RoundedCornerShape(22.dp))
                                    .testTag("title_retry_button")
                            ) {
                                Text("Retry")
                            }
                        }
                    }

                    // Single Consolidated Watchlist Status Chip
                    OutlinedButton(
                        onClick = onOpenWatchlistModal,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        border = BorderStroke(
                            1.dp,
                            if (containingWatchlistCount > 0) TitleWatchlistGreen.copy(alpha = 0.7f)
                            else MaterialTheme.colorScheme.outline
                        ),
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .tvSelectionOutline(shape = RoundedCornerShape(22.dp))
                            .testTag("consolidated_watchlist_chip")
                    ) {
                        Icon(
                            imageVector = if (containingWatchlistCount > 0) Icons.Filled.Bookmark else Icons.Default.BookmarkBorder,
                            contentDescription = null,
                            tint = if (containingWatchlistCount > 0) TitleWatchlistGreen else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = if (containingWatchlistCount > 0) {
                                "In Watchlist ($containingWatchlistCount)"
                            } else {
                                "Add to Watchlist"
                            },
                            style = MaterialTheme.typography.labelLarge
                        )
                    }

                    if (!card.isShow) {
                        OutlinedButton(
                            onClick = onToggleMovieWatched,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .tvSelectionOutline(shape = RoundedCornerShape(22.dp))
                                .testTag("trakt_movie_watched_button")
                        ) {
                            Icon(
                                imageVector = if (state.isMovieWatchedOnTrakt) Icons.Filled.CheckCircle else Icons.Outlined.CheckCircle,
                                contentDescription = null,
                                tint = if (state.isMovieWatchedOnTrakt) TitleWatchlistGreen else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = when {
                                    state.isMovieWatchedOnTrakt && state.isTraktConnected -> "Watched (Synced)"
                                    state.isMovieWatchedOnTrakt -> "Watched"
                                    else -> "Mark Watched"
                                },
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }

                    if (!resolvedTrailerKey.isNullOrBlank()) {
                        OutlinedButton(
                            onClick = onToggleInlineTrailer,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            border = BorderStroke(
                                1.dp,
                                if (showInlineTrailer) CamRedAccent else MaterialTheme.colorScheme.outline
                            ),
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .tvSelectionOutline(shape = RoundedCornerShape(22.dp))
                                .testTag("watch_trailer_button")
                        ) {
                            Icon(Icons.Default.PlayCircleOutline, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = if (showInlineTrailer) "Hide Trailer" else "Trailer",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }

                // Embedded Inline YouTube Trailer Player directly within the detail screen
                if (showInlineTrailer && !resolvedTrailerKey.isNullOrBlank()) {
                    EmbeddedInlineTrailerPlayer(
                        title = card.title,
                        youtubeKey = resolvedTrailerKey,
                        backdropUrl = card.posterAt(500),
                        onClose = onToggleInlineTrailer,
                        onOpenExternalYouTube = onOpenExternalTrailer
                    )
                }
            }
        }
    }
}

@Composable
private fun TitleCastChip(
    member: EpisodeCastMember,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.78f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)),
        modifier = Modifier
            .heightIn(min = 34.dp)
            .tvSelectionOutline(shape = RoundedCornerShape(10.dp))
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Person,
                contentDescription = null,
                tint = if (member.isGuestStar) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = if (member.character.isNotBlank()) "${member.name} (${member.character})" else member.name,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Restructured Detail Header Information laid out strictly into 3 consecutive rows:
 * - Row 1: [ Release Year ] | [ MPAA Rating (+ TV Descriptors) ] | [ Runtime ] | [ Video Resolution (4K / 1080p) ]
 * - Row 2: [ IMDb Score + Votes ] | [ Rotten Tomatoes % ] | [ Metascore ]
 * - Row 3: Full MPAA Content Advisory Reason string
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ConsolidatedTitleImdbInfoRow(
    card: EmberCard,
    detail: EmberTitleDetail?,
    header: ImdbHeaderBarUiModel?,
    showVodChips: Boolean,
    hasHeatVod: Boolean,
    hasVodUltra: Boolean,
    heatQuality: String?,
    ultraQuality: String?
) {
    val yearText = header?.year?.takeIf { it.isNotBlank() } ?: card.year?.toString()
    val ratedText = header?.contentRating?.takeIf { it.isNotBlank() }
        ?: detail?.rated?.takeIf { it.isNotBlank() }
    val runtimeText = header?.runtime?.takeIf { it.isNotBlank() }
        ?: card.runtime?.takeIf { it > 0 }?.let { "${it} min" }
    val resolutionText = remember(card.quality, heatQuality, ultraQuality) {
        listOfNotNull(card.quality, ultraQuality, heatQuality)
            .map { it.trim() }
            .firstOrNull { it.isNotBlank() && !it.equals("cam", ignoreCase = true) }
            ?.let { q ->
                when {
                    q.contains("2160", true) || q.contains("4k", true) || q.contains("uhd", true) -> "4K"
                    q.contains("1080", true) -> "1080p"
                    q.contains("720", true) -> "720p"
                    else -> q.uppercase()
                }
            }
    }

    val imdbScoreText = header?.imdbRating?.takeIf { it.isNotBlank() }
        ?: card.imdb?.takeIf { it > 0.0 }?.let { "%.1f".format(it) }
    val imdbVotesText = header?.imdbVotes?.takeIf { it.isNotBlank() }
    val rtText = header?.rottenTomatoes?.takeIf { it.isNotBlank() }
        ?: card.rt?.takeIf { it > 0.0 }?.let { "${it.toInt()}%" }
    val metascoreText = header?.metascore?.takeIf { it.isNotBlank() }
        ?: card.mc?.takeIf { it > 0.0 }?.toInt()?.toString()

    val mpaaReasonText = header?.mpaaReason?.trim().orEmpty()
    val tvDescriptors = remember(card.isShow, header?.tvContentDescriptors, ratedText, mpaaReasonText) {
        if (card.isShow) {
            TvContentDescriptor.parseDescriptors(
                rawCodes = header?.tvContentDescriptors.orEmpty(),
                advisoryText = mpaaReasonText,
                ratingString = ratedText.orEmpty()
            )
        } else {
            emptyList()
        }
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("title_imdb_info_row")
    ) {
        // ROW 1: [ Release Year ] | [ MPAA Rating (+ TV Descriptors) ] | [ Runtime ] | [ Video Resolution (4K / 1080p) ]
        if (!yearText.isNullOrBlank() || !ratedText.isNullOrBlank() || !runtimeText.isNullOrBlank() || !resolutionText.isNullOrBlank() || (showVodChips && (hasHeatVod || hasVodUltra))) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("header_row_1_meta")
            ) {
                var addedRow1Item = false
                yearText?.let {
                    MetaBadge(text = it, testTag = "header_meta_year")
                    addedRow1Item = true
                }
                ratedText?.let {
                    if (addedRow1Item) HeaderPipeDivider()
                    MetaBadge(text = it, testTag = "header_meta_mpaa")
                    if (tvDescriptors.isNotEmpty()) {
                        TvParentalDescriptorsStrip(descriptors = tvDescriptors)
                    }
                    addedRow1Item = true
                }
                runtimeText?.let {
                    if (addedRow1Item) HeaderPipeDivider()
                    MetaBadge(text = it, testTag = "header_meta_runtime")
                    addedRow1Item = true
                }
                resolutionText?.let {
                    if (addedRow1Item) HeaderPipeDivider()
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .semantics(mergeDescendants = true) {}
                            .testTag("header_meta_resolution")
                    ) {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    addedRow1Item = true
                }
                if (showVodChips && (hasHeatVod || hasVodUltra)) {
                    if (addedRow1Item) HeaderPipeDivider()
                    if (hasHeatVod) {
                        val heatQualitySuffix = heatQuality?.trim()
                            ?.takeIf { it.isNotBlank() && !it.equals(resolutionText, ignoreCase = true) }
                            ?.uppercase()
                        VodAvailabilityChip(
                            label = if (heatQualitySuffix != null) "Heat VOD • $heatQualitySuffix" else "Heat VOD",
                            isPrimary = true,
                            modifier = Modifier.testTag("vod_chip_heatvod")
                        )
                    }
                    if (hasVodUltra) {
                        val ultraQualitySuffix = ultraQuality?.trim()
                            ?.takeIf { it.isNotBlank() && !it.equals(resolutionText, ignoreCase = true) }
                            ?.uppercase()
                        VodAvailabilityChip(
                            label = if (ultraQualitySuffix != null) "VOD Ultra • $ultraQualitySuffix" else "VOD Ultra",
                            isPrimary = false,
                            modifier = Modifier.testTag("vod_chip_vodultra")
                        )
                    }
                }
            }
        }

        // ROW 2: [ IMDb Score + Votes ] | [ Rotten Tomatoes % ] | [ Metascore ]
        if (!imdbScoreText.isNullOrBlank() || !rtText.isNullOrBlank() || !metascoreText.isNullOrBlank()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("header_row_2_ratings")
            ) {
                var addedRow2Item = false
                if (!imdbScoreText.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.9f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .semantics(mergeDescendants = true) {}
                            .testTag("header_rating_imdb")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Star,
                                contentDescription = "IMDb rating",
                                tint = TitleImdbGold,
                                modifier = Modifier.size(14.dp)
                            )
                            val votesSuffix = imdbVotesText?.let { " ($it)" }.orEmpty()
                            Text(
                                text = "IMDb $imdbScoreText$votesSuffix",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                    addedRow2Item = true
                }
                if (!rtText.isNullOrBlank()) {
                    if (addedRow2Item) HeaderPipeDivider()
                    Surface(
                        color = TitleRtCoral.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .semantics(mergeDescendants = true) {}
                            .testTag("header_rating_rt")
                    ) {
                        Text(
                            text = "RT $rtText",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = TitleRtCoral,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    addedRow2Item = true
                }
                if (!metascoreText.isNullOrBlank()) {
                    if (addedRow2Item) HeaderPipeDivider()
                    Surface(
                        color = TitleMetaGreen.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .semantics(mergeDescendants = true) {}
                            .testTag("header_rating_metascore")
                    ) {
                        Text(
                            text = "Metascore $metascoreText",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = TitleMetaGreen,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        // ROW 3: Full MPAA Content Advisory Reason string
        if (mpaaReasonText.isNotBlank()) {
            Text(
                text = mpaaReasonText,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("header_row_3_mpaa_reason")
            )
        }
    }
}

@Composable
private fun HeaderPipeDivider() {
    Text(
        text = "|",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f),
        modifier = Modifier.padding(vertical = 3.dp)
    )
}

/**
 * Inert red-outline CAM badge chip placed directly below the item description and above
 * the "Watch Next on..." chips whenever `isCam == true`. Non-clickable and non-focusable.
 */
@Composable
private fun InertCamBadgeChip() {
    Surface(
        color = CamRedAccent.copy(alpha = 0.12f),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.5.dp, CamRedAccent),
        modifier = Modifier.testTag("title_cam_badge")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Cancel,
                contentDescription = "CAM quality warning",
                tint = CamRedAccent,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = "CAM",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = CamRedAccent
            )
        }
    }
}

/**
 * Displays the currently focused episode's SxxExx code, title, description, runtime,
 * original air date, and last watched date inside the frozen top header.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FocusedEpisodeHeaderPanel(
    seasonNumber: Int,
    episode: EmberEpisode,
    episodeEntity: EpisodeWatchProgressEntity?,
    isWatched: Boolean
) {
    val code = "S%02dE%02d".format(seasonNumber, episode.episode)
    val titleText = episode.title.ifBlank {
        episodeEntity?.title?.takeIf { it.isNotBlank() } ?: "Episode ${episode.episode}"
    }
    val overviewText = episodeEntity?.overview?.takeIf { it.isNotBlank() }
        ?: "Select the info (i) icon on this episode for full synopsis, IMDb & Rotten Tomatoes reviews, and cast."
    val runtimeMin = episodeEntity?.runtimeMinutes?.takeIf { it > 0 }
    val rawAirDate = episode.airDate.ifBlank { episodeEntity?.airDate.orEmpty() }
    val formattedAirDate = remember(rawAirDate) { formatIsoDateForHeader(rawAirDate) }
    val formattedLastWatched = remember(episodeEntity?.lastWatchedAtMs, isWatched) {
        val ts = episodeEntity?.lastWatchedAtMs
        when {
            ts != null && ts > 0L -> SimpleDateFormat("MMM d, yyyy", Locale.US).format(Date(ts))
            isWatched -> "Watched"
            else -> "Never"
        }
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.88f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("focused_episode_header_panel")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = code,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
                Text(
                    text = titleText,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (isWatched) {
                    Surface(
                        color = TitleWatchlistGreen.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = "Watched",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = TitleWatchlistGreen,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            Text(
                text = overviewText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("focused_episode_overview_text")
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (runtimeMin != null) {
                    Text(
                        text = "Runtime: ${runtimeMin}m",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (formattedAirDate.isNotBlank()) {
                    Text(
                        text = "Original Air: $formattedAirDate",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = "Last Watched: $formattedLastWatched",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NaboWatchInfoPanel(
    summary: WatchProgressSummary,
    compact: Boolean = false,
    hideCaughtUpBadge: Boolean = false
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.86f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("nabo_watch_info_panel")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = if (compact) 8.dp else 11.dp),
            verticalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 7.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (summary.isShow) {
                        "Watch Progress • ${summary.percentComplete}% (${summary.watchedCount}/${summary.totalAiredCount} available)"
                    } else {
                        "Watch Progress • ${summary.percentComplete}%"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                if (summary.isShow && summary.unwatchedAiredCount > 0) {
                    Surface(
                        color = TitleImdbGold,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = "${summary.unwatchedAiredCount} unwatched",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF1F1300),
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                } else if (summary.isCaughtUp && !hideCaughtUpBadge) {
                    Text(
                        text = if (summary.isShow) "Caught Up" else "Watched",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = TitleWatchlistGreen
                    )
                }
            }
            LinearProgressIndicator(
                progress = { summary.progressFraction.coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(3.dp))
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (summary.isShow && summary.currentEpisode.isNotBlank()) {
                    val epPrefix = if (summary.isCaughtUp) "Last Ep" else "Next Ep"
                    Text(
                        text = "$epPrefix: ${summary.currentEpisode}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                if (summary.originalAirDate.isNotBlank()) {
                    Text(
                        text = "Original Air: ${summary.originalAirDate}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = "Last Watched: ${summary.lastWatchedDate.ifBlank { "Never" }}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SeasonBatchActionButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    testTag: String,
    onClick: () -> Unit
) {
    OutlinedButton(
        onClick = onClick,
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
            contentColor = MaterialTheme.colorScheme.onSurface
        ),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.55f)),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        modifier = Modifier
            .requiredHeightIn(min = 40.dp)
            .tvSelectionOutline(shape = RoundedCornerShape(20.dp))
            .testTag(testTag)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            softWrap = false,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Multi-Action Episode Row:
 * Left side: episode number, title, metadata.
 * Right side: 4 individually D-pad-focusable controls in this exact order:
 *   1. Heat VOD chip (active only if available on Heat VOD)
 *   2. VOD Ultra chip (active only if available on VOD Ultra)
 *   3. Watched Checkmark Icon (clickable toggle)
 *   4. Info (i) Icon (opens Episode Detail Screen)
 */
@Composable
private fun EmberEpisodeRow(
    seasonNumber: Int,
    episode: EmberEpisode,
    episodeEntity: EpisodeWatchProgressEntity?,
    isWatched: Boolean,
    canLaunchHeatVod: Boolean,
    canLaunchVodUltra: Boolean,
    onFocused: () -> Unit,
    onLaunchHeatVod: () -> Unit,
    onLaunchVodUltra: () -> Unit,
    onToggleWatched: () -> Unit,
    onOpenDetails: () -> Unit
) {
    val epCode = "S%02dE%02d".format(seasonNumber, episode.episode)
    val runtimeMin = episodeEntity?.runtimeMinutes?.takeIf { it > 0 }
    val rawAirDate = episode.airDate.ifBlank { episodeEntity?.airDate.orEmpty() }
    val metaLine = remember(rawAirDate, runtimeMin) {
        buildList {
            if (rawAirDate.isNotBlank()) add(formatIsoDateForHeader(rawAirDate))
            if (runtimeMin != null) add("${runtimeMin}m")
        }.joinToString(" • ")
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
        modifier = Modifier
            .fillMaxWidth()
            .requiredHeightIn(min = 64.dp)
            .onFocusChanged { if (it.hasFocus) onFocused() }
            .testTag("episode_row_${seasonNumber}_${episode.episode}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .focusGroup(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Left Side: Episode Number + Title + Metadata
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = epCode,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = episode.title.ifBlank { "Episode ${episode.episode}" },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }
                if (metaLine.isNotBlank()) {
                    Text(
                        text = metaLine,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Right Side: Exact 4 individually D-pad-focusable controls in order:
            // 1. Heat VOD chip
            Button(
                onClick = onLaunchHeatVod,
                enabled = canLaunchHeatVod,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .onFocusChanged { if (it.isFocused) onFocused() }
                    .tvSelectionOutline(shape = RoundedCornerShape(18.dp))
                    .testTag("ep_heat_vod_${seasonNumber}_${episode.episode}")
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(3.dp))
                Text("Heat VOD", style = MaterialTheme.typography.labelMedium)
            }

            // 2. VOD Ultra chip
            Button(
                onClick = onLaunchVodUltra,
                enabled = canLaunchVodUltra,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary
                ),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .onFocusChanged { if (it.isFocused) onFocused() }
                    .tvSelectionOutline(shape = RoundedCornerShape(18.dp))
                    .testTag("ep_vod_ultra_${seasonNumber}_${episode.episode}")
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(3.dp))
                Text("VOD Ultra", style = MaterialTheme.typography.labelMedium)
            }

            // 3. Watched Checkmark Icon (clickable toggle)
            IconButton(
                onClick = onToggleWatched,
                modifier = Modifier
                    .size(48.dp)
                    .onFocusChanged { if (it.isFocused) onFocused() }
                    .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                    .testTag("ep_watched_toggle_${seasonNumber}_${episode.episode}")
            ) {
                Icon(
                    imageVector = if (isWatched) Icons.Filled.CheckCircle else Icons.Outlined.CheckCircle,
                    contentDescription = if (isWatched) "Mark $epCode unwatched" else "Mark $epCode watched",
                    tint = if (isWatched) TitleWatchlistGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
            }

            // 4. Info (i) Icon (opens Episode Detail Screen)
            IconButton(
                onClick = onOpenDetails,
                modifier = Modifier
                    .size(48.dp)
                    .onFocusChanged { if (it.isFocused) onFocused() }
                    .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                    .testTag("ep_details_${seasonNumber}_${episode.episode}")
            ) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = "Episode details for $epCode",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@Composable
private fun VodAvailabilityChip(
    label: String,
    isPrimary: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (isPrimary) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.secondaryContainer
        },
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(
            1.dp,
            if (isPrimary) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
            else MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f)
        ),
        modifier = modifier
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = if (isPrimary) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSecondaryContainer
            },
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun MetaBadge(text: String, testTag: String? = null) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier
            .semantics(mergeDescendants = true) {}
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

private fun formatIsoDateForHeader(rawIso: String): String {
    val clean = rawIso.trim().take(10)
    if (clean.length < 10) return rawIso.trim()
    return runCatching {
        val parsed = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(clean)
        if (parsed != null) SimpleDateFormat("MMM d, yyyy", Locale.US).format(parsed) else clean
    }.getOrDefault(clean)
}
