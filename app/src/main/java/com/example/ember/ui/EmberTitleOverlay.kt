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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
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
import com.example.ember.StreamingServiceCatalog
import com.example.ui.StyleKitIcon
import com.example.ui.StyleKitIconToken
import com.example.ui.StyleKitIcons
import com.example.ui.components.TvBackButton
import com.example.ui.components.safeRequestFocusAfterFrame
import com.example.ui.components.tvSelectionOutline
import com.example.ui.theme.TrakrDropdownOption
import com.example.ui.theme.TrakrDropdownSelector
import com.example.ui.theme.TrakrIconOnlyChip
import com.example.ui.theme.TrakrIconToken
import com.example.ui.theme.TrakrOriginatingServiceBadge
import com.example.ui.theme.TrakrStyle
import com.example.ui.theme.TrakrStyleIcon
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton

internal val CamRedAccent = Color(0xFFEF4444)
internal val TitleImdbGold = Color(0xFFF59E0B)
internal val TitleRtCoral = Color(0xFFFB7185)
internal val TitleRtCrimsonBg = Color(0xFF3B1824)
internal val TitleMetaGreen = Color(0xFF34D399)
internal val TitleMetaGreenBg = Color(0xFF14532D)
internal val TitleWatchlistGreen = Color(0xFF34D399)
internal val ShowCardSurface = Color(0xFF1B202B)
internal val ShowPillSurface = Color(0xFF272E3B)
internal val ShowVioletAccent = Color(0xFF8B5CF6)

/**
 * Resolves the season chip that should receive initial selection & D-pad focus when opening Detail-Shows:
 * - If the show has partially watched progress, returns the lowest regular season (`number > 0`) that still
 *   has at least one unwatched episode.
 * - If ALL episodes are watched or NONE are watched, returns Season 1 (or the first available season).
 */
internal fun resolveInitialDetailSeasonNumber(
    seasons: List<EmberSeason>,
    watchedEpisodes: Set<Pair<Int, Int>>
): Int? {
    if (seasons.isEmpty()) return null
    val regularSeasons = seasons.filter { it.number > 0 }.sortedBy { it.number }
    val ordered = regularSeasons.ifEmpty { seasons.sortedBy { it.number } }
    val allEpisodes = ordered.flatMap { s -> s.episodes.map { s.number to it.episode } }
    val seasonOneFallback = ordered.firstOrNull { it.number == 1 }?.number ?: ordered.first().number
    if (allEpisodes.isEmpty()) return seasonOneFallback
    val watchedCount = allEpisodes.count { it in watchedEpisodes }
    if (watchedCount == 0 || watchedCount >= allEpisodes.size) {
        return seasonOneFallback
    }
    return ordered.firstOrNull { season ->
        season.episodes.any { ep -> (season.number to ep.episode) !in watchedEpisodes }
    }?.number ?: seasonOneFallback
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalComposeUiApi::class)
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
    onOpenPersonProfile: (Int, String, String?) -> Unit = { _, _, _ -> },
    onFocusEpisode: (Int, Int, Int) -> Unit = { _, _, _ -> },
    isInContinueWatching: Boolean = false,
    onRemoveFromContinueWatching: () -> Unit = {},
    onSetPersonalRating: (EmberCard, Int?) -> Unit = { _, _ -> },
    backHandlingEnabled: Boolean = true
) {
    val card = state.activeCard ?: return
    val detail = state.activeDetail
    var showWatchlistModal by remember(card.key) { mutableStateOf(false) }
    var showExtendedInfoModal by remember(card.key) { mutableStateOf(false) }
    var showInlineTrailer by remember(card.key) { mutableStateOf(false) }
    var showSeasonBatchDialog by remember(card.key) { mutableStateOf(false) }
    var selectedShowReview by remember(card.key) { mutableStateOf<com.example.data.repository.UserReviewItem?>(null) }
    var selectedShowOverviewReview by remember(card.key) { mutableStateOf<com.example.data.repository.UserReviewItem?>(null) }
    var selectedMovieReview by remember(card.key) { mutableStateOf<com.example.data.repository.UserReviewItem?>(null) }
    var showMovieInfoDialog by remember(card.key) { mutableStateOf(false) }
    var focusedEpisodePair by remember(card.key) { mutableStateOf<Pair<Int, Int>?>(null) }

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

    // Resolve next unwatched available episode per platform strictly after any completed Autopilot episode
    val lastCompletedEpisode = com.example.autopilot.WatchSessionTracker.getLastCompletedEpisode(card.key)
    val effectiveWatchedForNext = remember(state.watchedEpisodes, lastCompletedEpisode) {
        if (lastCompletedEpisode != null) state.watchedEpisodes + lastCompletedEpisode else state.watchedEpisodes
    }
    val nextHeatEpisode = remember(detail, state.activeSeasons, effectiveWatchedForNext, lastCompletedEpisode) {
        if (card.isShow && state.activeSeasons.isNotEmpty()) {
            EmberAvailability.resolveNextAvailableUnwatchedEpisode(
                detail = detail,
                seasons = state.activeSeasons,
                watchedEpisodes = effectiveWatchedForNext,
                targetApp = EmberWatchApp.HeatVod,
                afterEpisode = lastCompletedEpisode
            )
        } else null
    }
    val nextUltraEpisode = remember(detail, state.activeSeasons, effectiveWatchedForNext, lastCompletedEpisode) {
        if (card.isShow && state.activeSeasons.isNotEmpty()) {
            EmberAvailability.resolveNextAvailableUnwatchedEpisode(
                detail = detail,
                seasons = state.activeSeasons,
                watchedEpisodes = effectiveWatchedForNext,
                targetApp = EmberWatchApp.VodUltra,
                afterEpisode = lastCompletedEpisode
            )
        } else null
    }
    val heatWatchNextEnabled = !card.isShow || state.activeSeasons.isEmpty() || nextHeatEpisode != null
    val ultraWatchNextEnabled = !card.isShow || state.activeSeasons.isEmpty() || nextUltraEpisode != null

    val hasAnyAvailableEpisodeInSeasons = remember(detail, state.activeSeasons) {
        if (!card.isShow || state.activeSeasons.isEmpty()) {
            false
        } else {
            val todayIso = WatchProgressRepository.todayIsoDate()
            state.activeSeasons.any { s ->
                val seasonUltra = EmberAvailability.episodeAvailableOnVodUltra(detail, s)
                s.episodes.any { ep ->
                    val availableOnPlatform = ep.heatId.isNotBlank() || seasonUltra
                    WatchProgressRepository.isAiredAndAvailable(
                        airDate = ep.airDate.takeIf { it.isNotBlank() },
                        isAvailable = availableOnPlatform,
                        todayIso = todayIso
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
        state.combinedWatchlists,
        state.isTraktConnected
    ) {
        resolveUnifiedWatchlistsForModal(state)
    }
    val containingWatchlistIds = state.watchlistIdsContaining(card)
    val handleWatchlistActionClick: () -> Unit = {
        when (val action = resolveQuickWatchlistAction(modalWatchlists)) {
            is QuickWatchlistAction.ToggleSingle -> onToggleUnifiedWatchlist(action.watchlist.id, card)
            is QuickWatchlistAction.OpenPicker -> showWatchlistModal = true
        }
    }

    val focusedEpisode: Pair<EmberSeason, EmberEpisode>? = remember(focusedEpisodePair, state.activeSeasons) {
        val pair = focusedEpisodePair ?: return@remember null
        val s = state.activeSeasons.firstOrNull { it.number == pair.first } ?: return@remember null
        val e = s.episodes.firstOrNull { it.episode == pair.second } ?: return@remember null
        s to e
    }
    val focusedEpisodeEntity: EpisodeWatchProgressEntity? = focusedEpisodePair?.let {
        state.activeEpisodeProgressMap[it]
    }
    val focusedEpisodeSnapshot: com.example.data.repository.PreviewMetadataSnapshot? = focusedEpisodePair?.let { (sNum, eNum) ->
        if (card.tmdbId > 0) state.episodePreviewCache["tv_${card.tmdbId}_s${sNum}_e${eNum}"] else null
    }

    val backFocusRequester = remember(card.key) { FocusRequester() }
    val infoActionFocusRequester = remember(card.key) { FocusRequester() }
    var showShowOverviewPage by remember(card.key) { mutableStateOf(false) }
    var appliedInitialSeasonFocus by remember(card.key) { mutableStateOf(false) }

    val seasonNumbersKey = remember(state.activeSeasons) { state.activeSeasons.map { it.number } }
    val seasonDropdownFocusRequester = remember(card.key) { FocusRequester() }

    val isTvShow = card.isShow
    val hasVisibleInlineTrailer = showInlineTrailer && !resolvedTrailerKey.isNullOrBlank()
    val hasVisibleSeasonBatchDialog = showSeasonBatchDialog && activeSeason != null
    val hasVisibleShowOverview = showShowOverviewPage && card.isShow
    val hasVisibleExtendedInfo = showExtendedInfoModal && !card.isShow

    // Single authoritative BackHandler for EmberTitleOverlay and all its child sub-overlays:
    // Nested child overlays (ShowOverviewOverlay, EmbeddedInlineTrailerPlayer) delegate Back here
    // so there is never a competing BackHandler stack; top-most sub-dialog closes on 1 press,
    // and main detail view dismisses immediately via onClose() on 1 press.
    BackHandler(enabled = backHandlingEnabled) {
        when {
            hasVisibleInlineTrailer -> showInlineTrailer = false
            hasVisibleSeasonBatchDialog -> showSeasonBatchDialog = false
            showWatchlistModal -> showWatchlistModal = false
            selectedShowReview != null -> selectedShowReview = null
            selectedMovieReview != null -> selectedMovieReview = null
            showMovieInfoDialog -> showMovieInfoDialog = false
            hasVisibleShowOverview && selectedShowOverviewReview != null -> selectedShowOverviewReview = null
            hasVisibleShowOverview -> {
                selectedShowOverviewReview = null
                showShowOverviewPage = false
            }
            hasVisibleExtendedInfo -> showExtendedInfoModal = false
            else -> {
                showInlineTrailer = false
                showExtendedInfoModal = false
                showShowOverviewPage = false
                showWatchlistModal = false
                showSeasonBatchDialog = false
                selectedShowReview = null
                selectedShowOverviewReview = null
                selectedMovieReview = null
                showMovieInfoDialog = false
                onClose()
            }
        }
    }

    // Track overlay/dialog dismissals so focus is cleanly restored one frame later without crashing
    var wasSubOverlayOpen by remember(card.key) { mutableStateOf(false) }
    val anySubOverlayOpen = hasVisibleInlineTrailer ||
        hasVisibleShowOverview ||
        showWatchlistModal ||
        hasVisibleSeasonBatchDialog ||
        hasVisibleExtendedInfo ||
        selectedShowReview != null ||
        selectedShowOverviewReview != null ||
        selectedMovieReview != null ||
        showMovieInfoDialog
    LaunchedEffect(anySubOverlayOpen) {
        if (wasSubOverlayOpen && !anySubOverlayOpen) {
            val restored = if (isTvShow) {
                infoActionFocusRequester.safeRequestFocusAfterFrame() ||
                    seasonDropdownFocusRequester.safeRequestFocusAfterFrame(retryNextFrame = false) ||
                    backFocusRequester.safeRequestFocusAfterFrame(retryNextFrame = false)
            } else {
                infoActionFocusRequester.safeRequestFocusAfterFrame() ||
                    backFocusRequester.safeRequestFocusAfterFrame(retryNextFrame = false)
            }
            if (!restored) {
                backFocusRequester.safeRequestFocusAfterFrame(retryNextFrame = false)
            }
        }
        wasSubOverlayOpen = anySubOverlayOpen
    }

    // Always reset scroll position to the very top whenever EmberTitleOverlay opens for a title
    LaunchedEffect(card.key) {
        focusedEpisodePair = null
        showInlineTrailer = false
        showExtendedInfoModal = false
        showShowOverviewPage = false
        showWatchlistModal = false
        showSeasonBatchDialog = false
        selectedShowReview = null
        selectedShowOverviewReview = null
        selectedMovieReview = null
        showMovieInfoDialog = false
        appliedInitialSeasonFocus = false
        if (isTvShow) {
            showHeaderScrollState.scrollTo(0)
            episodeListState.scrollToItem(0)
            if (state.activeSeasons.isEmpty()) {
                val focusedInfo = infoActionFocusRequester.safeRequestFocusAfterFrame()
                if (!focusedInfo) {
                    backFocusRequester.safeRequestFocusAfterFrame(retryNextFrame = false)
                }
            }
        } else {
            movieScrollState.scrollTo(0)
            val focusedInfo = infoActionFocusRequester.safeRequestFocusAfterFrame()
            if (!focusedInfo) {
                backFocusRequester.safeRequestFocusAfterFrame(retryNextFrame = false)
            }
        }
    }

    // Detail-Shows initial season selection & D-pad focus:
    // Default selected season to the earliest season with an unwatched episode (falling back to Season 1 if all or none watched).
    LaunchedEffect(card.key, seasonNumbersKey, state.watchedEpisodes) {
        if (card.isShow && state.activeSeasons.isNotEmpty() && !appliedInitialSeasonFocus) {
            val targetSeason = resolveInitialDetailSeasonNumber(state.activeSeasons, state.watchedEpisodes)
            appliedInitialSeasonFocus = true
            if (targetSeason != null && state.selectedSeasonNumber != targetSeason) {
                onSelectSeason(targetSeason)
            }
            withFrameNanos { }
            val focusedSeason = seasonDropdownFocusRequester.safeRequestFocusAfterFrame()
            if (!focusedSeason) {
                backFocusRequester.safeRequestFocusAfterFrame(retryNextFrame = false)
            }
        }
    }

    LaunchedEffect(card.key, state.selectedSeasonNumber) {
        if (isTvShow) {
            episodeListState.scrollToItem(0)
        } else if (!state.isDetailLoading) {
            infoActionFocusRequester.safeRequestFocusAfterFrame()
        }
    }
    LaunchedEffect(card.key, state.isDetailLoading) {
        if (!state.isDetailLoading && !isTvShow) {
            val focusedInfo = infoActionFocusRequester.safeRequestFocusAfterFrame()
            if (!focusedInfo) {
                backFocusRequester.safeRequestFocusAfterFrame(retryNextFrame = false)
            }
        }
    }
    LaunchedEffect(showInlineTrailer) {
        if (showInlineTrailer && !isTvShow) {
            withFrameNanos { }
            movieScrollState.animateScrollTo(movieScrollState.maxValue)
        }
    }

    val onInfoChipClick: () -> Unit = {
        val epPair = focusedEpisode
        if (epPair != null) {
            onOpenEpisodeDetail(card, epPair.first, epPair.second)
        } else if (card.isShow) {
            showShowOverviewPage = true
        } else {
            showExtendedInfoModal = !showExtendedInfoModal
        }
    }

    val showOverviewMainCast: List<EpisodeCastMember> = remember(state.activeImdbHeaderBar?.mainCast, detail?.cast) {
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

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier
            .fillMaxSize()
            .focusProperties {
                canFocus = !anySubOverlayOpen
                enter = {
                    if (anySubOverlayOpen) FocusRequester.Cancel else FocusRequester.Default
                }
            }
            .focusGroup()
            .testTag("ember_title_overlay")
    ) {
        if (isTvShow) {
            TvShowReferenceDetailLayout(
                card = card,
                detail = detail,
                state = state,
                activeSeason = activeSeason,
                episodeListState = episodeListState,
                isCamRelease = isCamRelease,
                isShowAllCaughtUp = isShowAllCaughtUp,
                heatQuality = heatQuality,
                ultraQuality = ultraQuality,
                canShowHeatButton = canShowHeatButton,
                canShowUltraButton = canShowUltraButton,
                heatWatchNextEnabled = heatWatchNextEnabled,
                ultraWatchNextEnabled = ultraWatchNextEnabled,
                containingWatchlistCount = containingWatchlistIds.size,
                resolvedTrailerKey = resolvedTrailerKey,
                focusedEpisode = focusedEpisode,
                focusedEpisodeEntity = focusedEpisodeEntity,
                focusedEpisodeSnapshot = focusedEpisodeSnapshot,
                backFocusRequester = backFocusRequester,
                primaryActionFocusRequester = infoActionFocusRequester,
                seasonDropdownFocusRequester = seasonDropdownFocusRequester,
                onClose = onClose,
                onRetry = onRetry,
                onClearFocusedEpisode = { focusedEpisodePair = null },
                onSelectSeason = { seasonNum ->
                    focusedEpisodePair = null
                    onSelectSeason(seasonNum)
                },
                onOpenSeasonBatch = { showSeasonBatchDialog = true },
                onWatchNextHeat = {
                    onLaunchHeatVod(card, nextHeatEpisode?.first, nextHeatEpisode?.second)
                },
                onWatchNextUltra = {
                    onLaunchVodUltra(card, nextUltraEpisode?.first, nextUltraEpisode?.second)
                },
                onOpenShowOverview = { showShowOverviewPage = true },
                onOpenTrailer = {
                    if (!resolvedTrailerKey.isNullOrBlank()) {
                        showInlineTrailer = true
                    }
                },
                onOpenWatchlistModal = handleWatchlistActionClick,
                onEpisodeFocused = { sNum, eNum ->
                    focusedEpisodePair = sNum to eNum
                    if (card.tmdbId > 0) {
                        onFocusEpisode(card.tmdbId, sNum, eNum)
                    }
                },
                onLaunchEpisodeHeatVod = { s, e -> onLaunchHeatVod(card, s, e) },
                onLaunchEpisodeVodUltra = { s, e -> onLaunchVodUltra(card, s, e) },
                onToggleEpisodeWatched = { sNum, eNum -> onToggleEpisodeWatched(card, sNum, eNum) },
                personalRating = state.personalRatingFor(card),
                onSetPersonalRating = { score -> onSetPersonalRating(card, score) },
                selectedShowReview = selectedShowReview,
                onSelectShowReview = { selectedShowReview = it }
            )
        } else {
            MovieReferenceDetailLayout(
                card = card,
                detail = detail,
                state = state,
                scrollState = movieScrollState,
                isCamRelease = isCamRelease,
                heatQuality = heatQuality,
                ultraQuality = ultraQuality,
                canShowHeatButton = canShowHeatButton,
                canShowUltraButton = canShowUltraButton,
                containingWatchlistCount = containingWatchlistIds.size,
                resolvedTrailerKey = resolvedTrailerKey,
                isInContinueWatching = isInContinueWatching,
                backFocusRequester = backFocusRequester,
                primaryActionFocusRequester = infoActionFocusRequester,
                onClose = onClose,
                onRetry = onRetry,
                onLaunchHeatVod = { onLaunchHeatVod(card, null, null) },
                onLaunchVodUltra = { onLaunchVodUltra(card, null, null) },
                onOpenTrailer = {
                    if (!resolvedTrailerKey.isNullOrBlank()) {
                        showInlineTrailer = true
                    }
                },
                onOpenWatchlistModal = handleWatchlistActionClick,
                onToggleMovieWatched = { onToggleMovieWatched(card) },
                onRemoveFromContinueWatching = onRemoveFromContinueWatching,
                onOpenPersonProfile = onOpenPersonProfile,
                personalRating = state.personalRatingFor(card),
                onSetPersonalRating = { score -> onSetPersonalRating(card, score) },
                selectedReviewForDialog = selectedMovieReview,
                onSelectReviewForDialog = { selectedMovieReview = it },
                showMovieInfoDialog = showMovieInfoDialog,
                onSetShowMovieInfoDialog = { showMovieInfoDialog = it }
            )
        }
    }

    // Full-Screen Show Overview Page (opened via "Info" chip on Detail-Shows; preserves series-level Heat/Ultra launch paths)
    if (showShowOverviewPage && card.isShow) {
        ShowOverviewOverlay(
            card = card,
            detail = detail,
            state = state,
            orderedMainCast = showOverviewMainCast,
            onOpenPersonProfile = onOpenPersonProfile,
            onClose = {
                selectedShowOverviewReview = null
                showShowOverviewPage = false
            },
            personalRating = state.personalRatingFor(card),
            onSetPersonalRating = { score -> onSetPersonalRating(card, score) },
            onWatchNextHeat = if (canShowHeatButton) {
                { onLaunchHeatVod(card, nextHeatEpisode?.first, nextHeatEpisode?.second) }
            } else null,
            onWatchNextUltra = if (canShowUltraButton) {
                { onLaunchVodUltra(card, nextUltraEpisode?.first, nextUltraEpisode?.second) }
            } else null,
            heatWatchNextEnabled = heatWatchNextEnabled,
            ultraWatchNextEnabled = ultraWatchNextEnabled,
            selectedReview = selectedShowOverviewReview,
            onSelectReview = { selectedShowOverviewReview = it },
            handleBack = false
        )
    }

    // Internal Trailer Player Modal Overlay (shared across TV Show Detail & Movie Detail)
    // Uses a strictly opaque black backing beneath the player (no semi-transparent scrim or Surface clip)
    // so hardware-accelerated WebView video frames composite reliably on Android 14 TV boxes.
    if (showInlineTrailer && !resolvedTrailerKey.isNullOrBlank()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .padding(horizontal = 36.dp, vertical = 20.dp)
                .testTag("show_trailer_player_overlay"),
            contentAlignment = Alignment.Center
        ) {
            EmbeddedInlineTrailerPlayer(
                title = card.title,
                youtubeKey = resolvedTrailerKey,
                backdropUrl = card.posterAt(500),
                onClose = { showInlineTrailer = false },
                onOpenExternalYouTube = onPlayTrailer,
                handleBack = false
            )
        }
    }

    // Season & Show Batch Watched / Continue Watching Dialog
    if (showSeasonBatchDialog && activeSeason != null) {
        val seasonLabel = if (activeSeason.number == 0) "Specials" else "Season ${activeSeason.number}"
        AlertDialog(
            onDismissRequest = { showSeasonBatchDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = TrakrStyle.DialogShape,
            modifier = Modifier.testTag("season_batch_dialog"),
            title = {
                Text(
                    text = "$seasonLabel & Show Actions",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusGroup()
                ) {
                    SeasonBatchActionButton(
                        label = "Mark $seasonLabel Watched",
                        icon = StyleKitIcons.vectorFor(StyleKitIconToken.DONE_ALL),
                        tint = ShowVioletAccent,
                        testTag = "mark_season_watched_button",
                        onClick = {
                            showSeasonBatchDialog = false
                            onToggleSeasonWatched(activeSeason.number, true)
                        }
                    )
                    SeasonBatchActionButton(
                        label = "Mark $seasonLabel Unwatched",
                        icon = StyleKitIcons.vectorFor(StyleKitIconToken.REMOVE_DONE),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        testTag = "mark_season_unwatched_button",
                        onClick = {
                            showSeasonBatchDialog = false
                            onToggleSeasonWatched(activeSeason.number, false)
                        }
                    )
                    SeasonBatchActionButton(
                        label = "Mark All Seasons Watched",
                        icon = StyleKitIcons.vectorFor(StyleKitIconToken.DONE_ALL),
                        tint = TitleWatchlistGreen,
                        testTag = "mark_all_seasons_watched_button",
                        onClick = {
                            showSeasonBatchDialog = false
                            onToggleAllSeasonsWatched(true)
                        }
                    )
                    SeasonBatchActionButton(
                        label = "Mark All Seasons Unwatched",
                        icon = StyleKitIcons.vectorFor(StyleKitIconToken.REMOVE_DONE),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        testTag = "mark_all_seasons_unwatched_button",
                        onClick = {
                            showSeasonBatchDialog = false
                            onToggleAllSeasonsWatched(false)
                        }
                    )
                    if (isInContinueWatching) {
                        SeasonBatchActionButton(
                            label = "Remove from Continue Watching",
                            icon = StyleKitIcons.vectorFor(StyleKitIconToken.REMOVE_CIRCLE),
                            tint = TitleRtCoral,
                            testTag = "title_remove_continue_watching_button",
                            onClick = {
                                showSeasonBatchDialog = false
                                onRemoveFromContinueWatching()
                            }
                        )
                    }
                }
            },
            confirmButton = {
                CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                    TextButton(
                        onClick = { showSeasonBatchDialog = false },
                        shape = TrakrStyle.PillShape,
                        modifier = Modifier
                            .heightIn(min = 40.dp)
                            .tvSelectionOutline(shape = TrakrStyle.PillShape, focusScale = 1.0f)
                            .testTag("season_batch_close_button")
                    ) {
                        Text("Close", maxLines = 1, softWrap = false)
                    }
                }
            }
        )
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

/**
 * TV Show Detail Screen matching the exact reference hierarchy:
 * 1. Top Header Bar: Back arrow, bold Show Title, inline Year | Rating | Resolution | IMDb | RT pills (Clock on right)
 * 2. Left 2:3 Poster + Right Genres, Synopsis, Main Cast horizontal pills, and split Action Pills / Watch Progress card
 * 3. Aligned Trailer pill (below poster) + Watchlist Bookmark circle + Season 1..N tabs strip
 * 4. Full-width vertical scrollable Episode Cards LazyColumn
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TvShowReferenceDetailLayout(
    card: EmberCard,
    detail: EmberTitleDetail?,
    state: EmberUiState,
    activeSeason: EmberSeason?,
    episodeListState: androidx.compose.foundation.lazy.LazyListState,
    isCamRelease: Boolean,
    isShowAllCaughtUp: Boolean,
    heatQuality: String?,
    ultraQuality: String?,
    canShowHeatButton: Boolean,
    canShowUltraButton: Boolean,
    heatWatchNextEnabled: Boolean,
    ultraWatchNextEnabled: Boolean,
    containingWatchlistCount: Int,
    resolvedTrailerKey: String?,
    focusedEpisode: Pair<EmberSeason, EmberEpisode>?,
    focusedEpisodeEntity: EpisodeWatchProgressEntity?,
    focusedEpisodeSnapshot: com.example.data.repository.PreviewMetadataSnapshot? = null,
    backFocusRequester: FocusRequester,
    primaryActionFocusRequester: FocusRequester,
    seasonDropdownFocusRequester: FocusRequester,
    onClose: () -> Unit,
    onRetry: () -> Unit = {},
    onClearFocusedEpisode: () -> Unit,
    onSelectSeason: (Int) -> Unit,
    onOpenSeasonBatch: () -> Unit,
    onWatchNextHeat: () -> Unit,
    onWatchNextUltra: () -> Unit,
    onOpenShowOverview: () -> Unit,
    onOpenTrailer: () -> Unit,
    onOpenWatchlistModal: () -> Unit,
    onEpisodeFocused: (Int, Int) -> Unit,
    onLaunchEpisodeHeatVod: (EmberSeason, EmberEpisode) -> Unit,
    onLaunchEpisodeVodUltra: (EmberSeason, EmberEpisode) -> Unit,
    onToggleEpisodeWatched: (Int, Int) -> Unit,
    personalRating: Int? = null,
    onSetPersonalRating: (Int?) -> Unit = {},
    selectedShowReview: com.example.data.repository.UserReviewItem? = null,
    onSelectShowReview: (com.example.data.repository.UserReviewItem?) -> Unit = {}
) {
    val header = state.activeImdbHeaderBar
    val showReviews = remember(header?.reviews) {
        header?.reviews.orEmpty().filter { it.content.isNotBlank() }
    }
    val showYearText = header?.year?.takeIf { it.isNotBlank() } ?: card.year?.toString()
    val ratedText = header?.contentRating?.takeIf { it.isNotBlank() }
        ?: detail?.rated?.takeIf { it.isNotBlank() }
    val tvDescriptors = remember(header?.tvContentDescriptors, header?.mpaaReason, ratedText) {
        TvContentDescriptor.parseDescriptors(
            rawCodes = header?.tvContentDescriptors.orEmpty(),
            advisoryText = header?.mpaaReason.orEmpty(),
            ratingString = ratedText.orEmpty()
        )
    }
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

    // Live episode-focus overrides for header ratings & description sections
    val focusedEpCode = focusedEpisode?.let { (s, e) ->
        EpisodeCodeFormatter.format(s.number, e.episode)
    }
    val focusedEpAirDate = focusedEpisode?.let { (_, e) ->
        val raw = focusedEpisodeEntity?.airDate?.takeIf { it.isNotBlank() } ?: e.airDate
        WatchProgressRepository.formatIsoAirDate(raw).takeIf { it.isNotBlank() }
    }
    val focusedEpRuntime = (
        focusedEpisodeEntity?.runtimeMinutes?.takeIf { it > 0 }
            ?: focusedEpisodeSnapshot?.runtimeMinutes?.takeIf { it > 0 }
        )?.let { "$it min" }
    val focusedEpVote = (
        focusedEpisodeEntity?.voteAverage?.takeIf { it > 0.0 }
            ?: focusedEpisodeSnapshot?.voteAverage?.takeIf { it > 0.0 }
        )?.let { String.format(Locale.US, "%.1f", it) }

    val activeYearOrAirText = focusedEpAirDate ?: showYearText

    val resolvedOriginatingService = remember(header?.originatingService, header?.usStreamingServices, detail?.services, card) {
        header?.originatingService?.takeIf { it.isNotBlank() }
            ?: StreamingServiceCatalog.resolveOriginatingService(
                networks = emptyList(),
                services = header?.usStreamingServices.orEmpty() + detail?.services.orEmpty() + card.services
            ).ifBlank { card.originatingService() }
    }

    val posterColumnWidth = UiScalingConfig.HERO_POSTER_WIDTH_DP

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(
                start = 20.dp,
                end = 20.dp,
                top = TrakrStyle.TopBarTopPadding,
                bottom = 8.dp
            )
            .testTag("tv_show_detail_layout"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 1. Top Header Bar aligned inline with GlobalClockOverlay: Back Arrow + Show Title + Inline Metadata Pills
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = TrakrStyle.TopBarHeight)
                .tvTopBarClockSafeArea()
                .focusGroup()
                .testTag("show_detail_header_bar"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            TvBackButton(
                onClick = onClose,
                contentDescription = "Back",
                testTag = "title_back_button",
                focusRequester = backFocusRequester,
                onFocusChanged = { if (it.isFocused) onClearFocusedEpisode() }
            )
            Text(
                text = card.title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (resolvedOriginatingService.isNotBlank()) {
                TrakrOriginatingServiceBadge(
                    serviceName = resolvedOriginatingService,
                    testTag = "show_detail_originating_service"
                )
            }

            // Active focused episode badge & inline metadata pills (exempt from global scaling)
            UnscaledChipScope {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    if (!focusedEpCode.isNullOrBlank()) {
                        Surface(
                            color = ShowVioletAccent.copy(alpha = 0.28f),
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, ShowVioletAccent.copy(alpha = 0.7f)),
                            modifier = Modifier
                                .semantics(mergeDescendants = true) {}
                                .testTag("focused_episode_header_code")
                        ) {
                            Text(
                                text = focusedEpCode,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFE9D5FF),
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                            )
                        }
                    }

                    // Inline Metadata Pills separated by subtle vertical dividers
                    var addedMeta = false
                    activeYearOrAirText?.let {
                        MetaBadge(text = it, testTag = "header_meta_year")
                        addedMeta = true
                    }
                    ratedText?.let {
                        if (addedMeta) HeaderPipeDivider()
                        MetaBadge(text = it, testTag = "header_meta_mpaa")
                        addedMeta = true
                        if (tvDescriptors.isNotEmpty()) {
                            HeaderPipeDivider()
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.testTag("tv_parental_descriptors_row")
                            ) {
                                tvDescriptors.forEach { descriptor ->
                                    Surface(
                                        color = ShowPillSurface,
                                        shape = RoundedCornerShape(5.dp),
                                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                                        modifier = Modifier.testTag("tv_descriptor_badge_${descriptor.code}")
                                    ) {
                                        Text(
                                            text = descriptor.code,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = Color(0xFFE2E8F0),
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (!focusedEpRuntime.isNullOrBlank()) {
                        if (addedMeta) HeaderPipeDivider()
                        MetaBadge(text = focusedEpRuntime, testTag = "header_meta_runtime")
                        addedMeta = true
                    }
                    resolutionText?.let {
                        if (addedMeta) HeaderPipeDivider()
                        Surface(
                            color = ShowVioletAccent.copy(alpha = 0.28f),
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier
                                .semantics(mergeDescendants = true) {}
                                .testTag("header_meta_resolution")
                        ) {
                            Text(
                                text = it,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFD8B4FE),
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                        addedMeta = true
                    }
                    if (focusedEpisode != null && !focusedEpVote.isNullOrBlank()) {
                        if (addedMeta) HeaderPipeDivider()
                        Surface(
                            color = ShowPillSurface,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, TitleImdbGold.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .semantics(mergeDescendants = true) {}
                                .testTag("focused_episode_rating_pill")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                StyleKitIcon(
                                    token = StyleKitIconToken.STAR,
                                    contentDescription = "Episode rating",
                                    tint = TitleImdbGold,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "Ep $focusedEpVote",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                        addedMeta = true
                    } else {
                        if (!imdbScoreText.isNullOrBlank()) {
                            if (addedMeta) HeaderPipeDivider()
                            Surface(
                                color = ShowPillSurface,
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                                modifier = Modifier
                                    .semantics(mergeDescendants = true) {}
                                    .testTag("header_rating_imdb")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    StyleKitIcon(
                                        token = StyleKitIconToken.STAR,
                                        contentDescription = "IMDb rating",
                                        tint = TitleImdbGold,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    val votesSuffix = imdbVotesText?.let { " ($it)" }.orEmpty()
                                    Text(
                                        text = "IMDb $imdbScoreText$votesSuffix",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                            addedMeta = true
                        }
                        if (!rtText.isNullOrBlank()) {
                            if (addedMeta) HeaderPipeDivider()
                            RottenTomatoesBadge(
                                scoreText = rtText,
                                compact = true,
                                testTag = "header_rating_rt"
                            )
                            addedMeta = true
                        }
                        if (!metascoreText.isNullOrBlank()) {
                            if (addedMeta) HeaderPipeDivider()
                            MetacriticBadge(
                                scoreText = metascoreText,
                                compact = true,
                                testTag = "header_rating_metascore"
                            )
                        }
                    }
                    val endedOrCanceledBadge = remember(header?.showStatus) {
                        com.example.data.repository.EpisodeMilestoneTagger
                            .resolveShowEndedOrCanceledBadge(header?.showStatus)
                    }
                    val returningStatusLabel = remember(header?.showStatus, header?.expectedReturnDateIso, endedOrCanceledBadge) {
                        if (endedOrCanceledBadge == null) {
                            com.example.data.repository.ShowStatusFormatter.resolveReturningStatusLabel(
                                showStatus = header?.showStatus,
                                expectedReturnDateIso = header?.expectedReturnDateIso
                            )
                        } else null
                    }
                    val detailShowStatusLabel = endedOrCanceledBadge ?: returningStatusLabel
                    if (!detailShowStatusLabel.isNullOrBlank()) {
                        if (addedMeta) HeaderPipeDivider()
                        val isCanceled = detailShowStatusLabel == "CANCELED"
                        val isReturning = endedOrCanceledBadge == null
                        val statusColor = when {
                            isCanceled -> MaterialTheme.colorScheme.error
                            isReturning -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Surface(
                            color = statusColor.copy(alpha = 0.22f),
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, statusColor.copy(alpha = 0.72f)),
                            modifier = Modifier
                                .semantics(mergeDescendants = true) {}
                                .testTag(if (isReturning) "show_returning_status_badge" else "show_status_badge")
                        ) {
                            Text(
                                text = detailShowStatusLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (isCanceled) Color(0xFFFCA5A5) else Color.White,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                        addedMeta = true
                    }
                    if (isCamRelease) {
                        InertCamBadgeChip()
                    }
                }
            }
        }

        if (state.isDetailLoading) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
            )
        }

        // 2. Episode Hero Bar aligned with Movie Hero Bar structure:
        //    Left 2:3 Poster + Right Column (Genre/Episode title -> Synopsis -> Compact Watch Progress Card -> Action Chips Row)
        val showEpisodeUnitRuntime = remember(header?.runtimeMinutes, card.runtime, state.activeEpisodeProgressMap) {
            val fromEntities = state.activeEpisodeProgressMap.values
                .mapNotNull { it.runtimeMinutes.takeIf { m -> m > 0 } }
                .takeIf { it.isNotEmpty() }
                ?.average()?.toInt()
            fromEntities
                ?: header?.runtimeMinutes?.takeIf { it > 0 }
                ?: card.runtime?.takeIf { it > 0 }
                ?: 45
        }
        val showActionShape = TrakrStyle.PillShape
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("title_frozen_header"),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.Top
        ) {
            // Left Column: Exact 128dp x 192dp (2:3) Show Poster Artwork Card
            Box(
                modifier = Modifier
                    .width(posterColumnWidth)
                    .height(UiScalingConfig.HERO_POSTER_HEIGHT_DP)
                    .clip(RoundedCornerShape(12.dp))
                    .background(ShowCardSurface)
                    .testTag("show_detail_poster"),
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
                    StyleKitIcon(
                        token = StyleKitIconToken.TV_SHOW,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(36.dp)
                    )
                }
            }

            // Right Column: Top (Genres/Episode & Synopsis) + Bottom (Compact Watch Progress Card directly above Action Chips Row)
            // heightIn(min = 192.dp) + SpaceBetween anchors the action chips row flush with the 192dp poster bottom edge.
            Column(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = UiScalingConfig.HERO_POSTER_HEIGHT_DP),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (focusedEpisode != null) {
                        val (_, ep) = focusedEpisode
                        val epOverview = focusedEpisodeEntity?.overview?.takeIf { it.isNotBlank() }
                            ?: focusedEpisodeSnapshot?.overview?.takeIf { it.isNotBlank() }
                            ?: "Select Info below to view the full show overview and cast."
                        Column(
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("focused_episode_header_panel")
                        ) {
                            Text(
                                text = "${focusedEpCode.orEmpty()} • ${ep.title}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("focused_episode_title")
                            )
                            Text(
                                text = epOverview,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("title_overview_text")
                            )
                        }
                    } else {
                        if (card.genres.isNotEmpty()) {
                            Text(
                                text = card.genres.joinToString(" • "),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("show_detail_genres")
                            )
                        }

                        val synopsis = detail?.overview?.takeIf { it.isNotBlank() }
                            ?: detail?.blurb?.takeIf { it.isNotBlank() }
                        if (!synopsis.isNullOrBlank()) {
                            Text(
                                text = synopsis,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("title_overview_text")
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    // Compact Watch Progress Card anchored directly above Action Chips Row
                    state.activeWatchSummary?.let { summary ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("show_hero_watch_progress_container")
                        ) {
                            NaboWatchInfoPanel(
                                summary = summary,
                                compact = true,
                                hideCaughtUpBadge = false,
                                runtimeMinutesPerUnit = showEpisodeUnitRuntime
                            )
                        }
                    }

                    // Action Chips Row flush with 192dp poster bottom edge & exempt from global scaling:
                    // [Info | Trailer | Watchlist | Rate | Season Dropdown | Mark Season As]
                    UnscaledChipScope {
                        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                            FlowRow(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .onFocusChanged { if (it.hasFocus) onClearFocusedEpisode() }
                                    .focusGroup()
                                    .testTag("show_trailer_and_seasons_row"),
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.testTag("title_detail_action_row"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                                ) {
                                    TrakrIconOnlyChip(
                                        iconToken = TrakrIconToken.INFO,
                                        contentDescription = "Show Info",
                                        onClick = onOpenShowOverview,
                                        testTag = "show_overview_info_button",
                                        size = UiScalingConfig.HERO_ACTION_CHIP_HEIGHT_DP,
                                        iconSize = 18.dp,
                                        shape = CircleShape,
                                        containerColor = MaterialTheme.colorScheme.surface,
                                        contentColor = MaterialTheme.colorScheme.primary,
                                        borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.65f),
                                        modifier = Modifier.focusRequester(primaryActionFocusRequester)
                                    )

                                    TrakrIconOnlyChip(
                                        iconToken = TrakrIconToken.TRAILER,
                                        contentDescription = "Play Trailer",
                                        onClick = onOpenTrailer,
                                        enabled = !resolvedTrailerKey.isNullOrBlank(),
                                        testTag = "watch_trailer_button",
                                        size = UiScalingConfig.HERO_ACTION_CHIP_HEIGHT_DP,
                                        iconSize = 18.dp,
                                        shape = CircleShape,
                                        containerColor = MaterialTheme.colorScheme.surface,
                                        contentColor = MaterialTheme.colorScheme.primary,
                                        borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)
                                    )

                                    Surface(
                                        onClick = onOpenWatchlistModal,
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(
                                            1.dp,
                                            if (containingWatchlistCount > 0) MaterialTheme.colorScheme.tertiary.copy(alpha = 0.78f)
                                            else MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
                                        ),
                                        modifier = Modifier
                                            .size(UiScalingConfig.HERO_ACTION_CHIP_HEIGHT_DP)
                                            .tvSelectionOutline(shape = CircleShape, focusScale = 1.0f)
                                            .testTag("consolidated_watchlist_chip")
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            TrakrStyleIcon(
                                                token = if (containingWatchlistCount > 0) TrakrIconToken.WATCHLIST_FILLED else TrakrIconToken.WATCHLIST,
                                                contentDescription = if (containingWatchlistCount > 0) {
                                                    "In Watchlist ($containingWatchlistCount)"
                                                } else {
                                                    "Add to Watchlist"
                                                },
                                                tint = if (containingWatchlistCount > 0) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }

                                    // Show-level Personal 0–4 Rating Chip ("Rate" or "X/4 ★")
                                    PersonalRatingChip(
                                        currentScore = personalRating,
                                        title = card.title,
                                        onSelectRating = onSetPersonalRating,
                                        compact = true,
                                        testTag = "show_detail_personal_rating_chip"
                                    )

                                    // Season Dropdown Selector & Mark Season As (shown once seasons are loaded)
                                    if (state.activeSeasons.isNotEmpty()) {
                                        val seasonOptions = remember(state.activeSeasons, state.watchedEpisodes) {
                                            state.activeSeasons.map { season ->
                                                val label = if (season.number == 0) "Specials" else "Season ${season.number}"
                                                val watchedInSeason = season.episodes.count { (season.number to it.episode) in state.watchedEpisodes }
                                                val totalInSeason = season.episodes.size
                                                val subtitle = if (totalInSeason > 0) "$watchedInSeason / $totalInSeason watched" else null
                                                TrakrDropdownOption(
                                                    id = season.number.toString(),
                                                    label = label,
                                                    subtitle = subtitle,
                                                    count = totalInSeason.takeIf { it > 0 }
                                                )
                                            }
                                        }
                                        val activeSeasonLabel = activeSeason?.let { s ->
                                            if (s.number == 0) "Specials" else "Season ${s.number}"
                                        } ?: "Season 1"

                                        Box(modifier = Modifier.testTag("season_tabs_row")) {
                                            TrakrDropdownSelector(
                                                dialogTitle = "Select Season",
                                                selectedLabel = activeSeasonLabel,
                                                options = seasonOptions,
                                                selectedId = activeSeason?.number?.toString(),
                                                onSelect = { chosen ->
                                                    chosen.id.toIntOrNull()?.let { onSelectSeason(it) }
                                                },
                                                isHighlighted = true,
                                                height = UiScalingConfig.HERO_ACTION_CHIP_HEIGHT_DP,
                                                shape = TrakrStyle.ChipShape,
                                                triggerTestTag = "season_dropdown_trigger",
                                                dialogTestTag = "season_dropdown_dialog",
                                                optionTestTagPrefix = "season_chip",
                                                focusRequester = seasonDropdownFocusRequester
                                            )
                                        }

                                        // Mark Season As immediately after Season Selector
                                        OutlinedButton(
                                            onClick = onOpenSeasonBatch,
                                            colors = ButtonDefaults.outlinedButtonColors(
                                                containerColor = MaterialTheme.colorScheme.surface,
                                                contentColor = MaterialTheme.colorScheme.onSurface
                                            ),
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)),
                                            shape = showActionShape,
                                            contentPadding = PaddingValues(horizontal = 11.dp, vertical = 6.dp),
                                            modifier = Modifier
                                                .height(UiScalingConfig.HERO_ACTION_CHIP_HEIGHT_DP)
                                                .tvSelectionOutline(shape = showActionShape, focusScale = 1.0f)
                                                .testTag("mark_season_batch_button")
                                        ) {
                                            StyleKitIcon(
                                                token = StyleKitIconToken.CHECK,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Spacer(Modifier.width(5.dp))
                                            Text(
                                                text = "Mark Season As",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis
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

        // 5. Vertical Scrollable Episode Cards List (compact spacing so more episodes fit on screen)
        if (activeSeason != null) {
            val seasonHasUltra = canShowUltraButton && EmberAvailability.episodeAvailableOnVodUltra(detail, activeSeason)
            LazyColumn(
                state = episodeListState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .heightIn(min = 160.dp)
                    .testTag("episodes_lazy_list"),
                contentPadding = PaddingValues(bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                items(
                    items = activeSeason.episodes,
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
                        onFocused = { onEpisodeFocused(activeSeason.number, episode.episode) },
                        onLaunchHeatVod = { onLaunchEpisodeHeatVod(activeSeason, episode) },
                        onLaunchVodUltra = { onLaunchEpisodeVodUltra(activeSeason, episode) },
                        onToggleWatched = { onToggleEpisodeWatched(activeSeason.number, episode.episode) }
                    )
                }

                // TMDB Reviews strip on TV Show Detail screen (beneath episode list, tap to read full review)
                if (showReviews.isNotEmpty()) {
                    item(key = "show_detail_tmdb_reviews") {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp)
                                .testTag("show_detail_reviews_section")
                        ) {
                            Text(
                                text = "TMDB Reviews",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                contentPadding = PaddingValues(bottom = 8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusGroup()
                                    .testTag("show_detail_reviews_row")
                            ) {
                                items(
                                    items = showReviews,
                                    key = { "show_review_${it.id}" }
                                ) { review ->
                                    MovieReviewSnippetCard(
                                        review = review,
                                        onClick = { onSelectShowReview(review) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // In-pane loading / error / empty state so TV Show detail never flashes a different root layout
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .heightIn(min = 160.dp),
                contentAlignment = Alignment.Center
            ) {
                when {
                    state.isDetailLoading -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.testTag("show_episodes_loading_indicator")
                        ) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.primary,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = "Loading seasons & episodes…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    !state.detailError.isNullOrBlank() -> {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.testTag("show_episodes_error_state")
                        ) {
                            Text(
                                text = state.detailError,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedButton(
                                onClick = onRetry,
                                shape = showActionShape,
                                modifier = Modifier
                                    .height(UiScalingConfig.HERO_ACTION_CHIP_HEIGHT_DP)
                                    .tvSelectionOutline(shape = showActionShape, focusScale = 1.0f)
                                    .testTag("show_episodes_retry_button")
                            ) {
                                Text(
                                    text = "Retry",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                    else -> {
                        Text(
                            text = "No episodes available for this show yet.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("show_episodes_empty_state")
                        )
                    }
                }
            }
        }
    }

    selectedShowReview?.let { review ->
        MovieReviewReaderDialog(
            review = review,
            movieTitle = card.title,
            onDismiss = { onSelectShowReview(null) }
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
    onOpenPersonProfile: (Int, String, String?) -> Unit,
    isInContinueWatching: Boolean = false,
    onRemoveFromContinueWatching: () -> Unit = {}
) {
    val posterWidth = UiScalingConfig.HERO_POSTER_WIDTH_DP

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
    // TV Shows -> "Watch Next on Heat" / "Watch Next on Ultra"
    // Movies & Episodes -> "Watch on Heat" / "Watch on Ultra"
    val heatVodActionLabel = if (card.isShow) "Watch Next on Heat" else "Watch on Heat"
    val vodUltraActionLabel = if (card.isShow) "Watch Next on Ultra" else "Watch on Ultra"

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
                .tvTopBarClockSafeArea()
                .focusGroup(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TvBackButton(
                onClick = onClose,
                contentDescription = "Back",
                testTag = "title_back_button",
                focusRequester = backFocusRequester
            )
            Text(
                text = card.title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                softWrap = false,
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
                        StyleKitIcon(
                            token = StyleKitIconToken.WATCHED,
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
                    StyleKitIcon(
                        token = StyleKitIconToken.WATCHED,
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
                    .height(UiScalingConfig.HERO_POSTER_HEIGHT_DP)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .testTag("title_frozen_poster"),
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
                    StyleKitIcon(
                        token = if (card.isShow) StyleKitIconToken.TV_SHOW else StyleKitIconToken.MOVIE,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(38.dp)
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = UiScalingConfig.HERO_POSTER_HEIGHT_DP),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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

                    // Main-First Cast Section (movies only; TV show hero omits cast & links)
                    if (!card.isShow && orderedMainCast.isNotEmpty()) {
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

                    // Separate Guest Stars row (movies only; TV show hero omits cast & links)
                    if (!card.isShow && orderedGuestStars.isNotEmpty()) {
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

                }
                }

                // Bottom group anchored flush with the bottom edge of the 192dp hero poster
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    // Watch Progress Info Panel (available-only unwatched count & progress bar)
                    if (focusedEpisode == null) {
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

                // Consolidated Action Row (exempt from global scaling):
                // [ Info ] chip MUST appear BEFORE all [ Watch on... ] launcher chips and serves as default D-pad focus anchor.
                val actionPillShape = TrakrStyle.PillShape
                UnscaledChipScope {
                CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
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
                        shape = actionPillShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.8f)),
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .focusRequester(infoActionFocusRequester)
                            .tvSelectionOutline(shape = actionPillShape)
                            .testTag("detail_info_action_chip")
                    ) {
                        TrakrStyleIcon(
                            token = TrakrIconToken.INFO,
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
                            shape = actionPillShape,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .tvSelectionOutline(shape = actionPillShape)
                                .testTag("watch_heat_vod_button")
                        ) {
                            TrakrStyleIcon(TrakrIconToken.PLAY, contentDescription = null, modifier = Modifier.size(17.dp))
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
                            shape = actionPillShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.secondary,
                                contentColor = MaterialTheme.colorScheme.onSecondary
                            ),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .tvSelectionOutline(shape = actionPillShape)
                                .testTag("watch_vod_ultra_button")
                        ) {
                            TrakrStyleIcon(TrakrIconToken.PLAY, contentDescription = null, modifier = Modifier.size(17.dp))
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
                                        state.detailError ?: "Not currently available on Heat or Ultra"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            )
                        }
                        if (detail == null) {
                            OutlinedButton(
                                onClick = onRetry,
                                shape = actionPillShape,
                                modifier = Modifier
                                    .heightIn(min = 44.dp)
                                    .tvSelectionOutline(shape = actionPillShape)
                                    .testTag("title_retry_button")
                            ) {
                                Text("Retry")
                            }
                        }
                    }

                    // Single Consolidated Watchlist Status Chip
                    OutlinedButton(
                        onClick = onOpenWatchlistModal,
                        shape = actionPillShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        border = BorderStroke(
                            1.dp,
                            if (containingWatchlistCount > 0) TitleWatchlistGreen.copy(alpha = 0.7f)
                            else MaterialTheme.colorScheme.outline
                        ),
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .tvSelectionOutline(shape = actionPillShape)
                            .testTag("consolidated_watchlist_chip")
                    ) {
                        TrakrStyleIcon(
                            token = if (containingWatchlistCount > 0) TrakrIconToken.WATCHLIST_FILLED else TrakrIconToken.WATCHLIST,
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
                            shape = actionPillShape,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .tvSelectionOutline(shape = actionPillShape)
                                .testTag("trakt_movie_watched_button")
                        ) {
                            TrakrStyleIcon(
                                token = if (state.isMovieWatchedOnTrakt) TrakrIconToken.WATCHED else TrakrIconToken.UNWATCHED,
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

                    if (isInContinueWatching) {
                        OutlinedButton(
                            onClick = onRemoveFromContinueWatching,
                            shape = actionPillShape,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            border = BorderStroke(1.dp, TitleRtCoral.copy(alpha = 0.6f)),
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .tvSelectionOutline(shape = actionPillShape)
                                .testTag("title_remove_continue_watching_button")
                        ) {
                            StyleKitIcon(
                                token = StyleKitIconToken.REMOVE_CIRCLE,
                                contentDescription = null,
                                tint = TitleRtCoral,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = "Remove from Continue Watching",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }

                    if (!resolvedTrailerKey.isNullOrBlank()) {
                        OutlinedButton(
                            onClick = onToggleInlineTrailer,
                            shape = actionPillShape,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            border = BorderStroke(
                                1.dp,
                                if (showInlineTrailer) CamRedAccent else MaterialTheme.colorScheme.outline
                            ),
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .tvSelectionOutline(shape = actionPillShape)
                                .testTag("watch_trailer_button")
                        ) {
                            TrakrStyleIcon(TrakrIconToken.TRAILER, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = if (showInlineTrailer) "Hide Trailer" else "Trailer",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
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
internal fun TitleCastChip(
    member: EpisodeCastMember,
    testTag: String,
    onClick: () -> Unit
) {
    UnscaledChipScope {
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
                StyleKitIcon(
                    token = StyleKitIconToken.PERSON,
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

    val mpaaReasonText = remember(ratedText, header?.mpaaReason) {
        MpaaAdvisoryFormatter.formatReason(ratedText.orEmpty(), header?.mpaaReason)
    }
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
                            label = if (heatQualitySuffix != null) "Heat • $heatQualitySuffix" else "Heat",
                            isPrimary = true,
                            modifier = Modifier.testTag("vod_chip_heatvod")
                        )
                    }
                    if (hasVodUltra) {
                        val ultraQualitySuffix = ultraQuality?.trim()
                            ?.takeIf { it.isNotBlank() && !it.equals(resolutionText, ignoreCase = true) }
                            ?.uppercase()
                        VodAvailabilityChip(
                            label = if (ultraQualitySuffix != null) "Ultra • $ultraQualitySuffix" else "Ultra",
                            isPrimary = false,
                            modifier = Modifier.testTag("vod_chip_vodultra")
                        )
                    }
                }
            }
        }

        // ROW 2: [ IMDb Score + Votes ] | [ Rotten Tomatoes Tomatometer ] | [ Metacritic ]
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
                            StyleKitIcon(
                                token = StyleKitIconToken.STAR,
                                contentDescription = "IMDb rating",
                                tint = TitleImdbGold,
                                modifier = Modifier.size(14.dp)
                            )
                            val votesSuffix = imdbVotesText?.let { " ($it)" }.orEmpty()
                            Text(
                                text = "IMDb $imdbScoreText$votesSuffix",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                    addedRow2Item = true
                }
                if (!rtText.isNullOrBlank()) {
                    if (addedRow2Item) HeaderPipeDivider()
                    RottenTomatoesBadge(
                        scoreText = rtText,
                        testTag = "header_rating_rt"
                    )
                    addedRow2Item = true
                }
                if (!metascoreText.isNullOrBlank()) {
                    if (addedRow2Item) HeaderPipeDivider()
                    MetacriticBadge(
                        scoreText = metascoreText,
                        testTag = "header_rating_metascore"
                    )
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
internal fun HeaderPipeDivider() {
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
internal fun InertCamBadgeChip() {
    UnscaledChipScope {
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
                StyleKitIcon(
                    token = StyleKitIconToken.CANCEL,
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
    val code = EpisodeCodeFormatter.format(seasonNumber, episode.episode)
    val titleText = episode.title.ifBlank {
        episodeEntity?.title?.takeIf { it.isNotBlank() } ?: "Episode ${episode.episode}"
    }
    val overviewText = episodeEntity?.overview?.takeIf { it.isNotBlank() }
        ?: "Select Info below the poster to view the full show overview and cast."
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

/**
 * Standardized compact watch progress card shared across Movies, Episodes, and Show hero blocks:
 * - Top metadata row: `Watch Progress • X%` (with optional `(A/T available)`), `Original Air`,
 *   `Last Watched`, and on show/series contexts a right-hand cluster with `Next Ep: Sxx : Exx`
 *   plus a compact amber `N unwatched` pill.
 * - Bottom row: slim horizontal progress bar flanked by elapsed & total runtime timestamps.
 */
@Composable
internal fun CompactWatchProgressCard(
    progressPercent: Int,
    progressFraction: Float,
    elapsedLabel: String,
    totalRuntimeLabel: String,
    originalAirText: String,
    lastWatchedText: String,
    isShow: Boolean = false,
    watchedCount: Int = 0,
    totalAiredCount: Int = 0,
    unwatchedAiredCount: Int = 0,
    nextEpisodeLabel: String? = null,
    isCaughtUp: Boolean = false,
    hideCaughtUpBadge: Boolean = false,
    progressLabelTestTag: String = "watch_progress_label",
    elapsedTestTag: String = "movie_watch_elapsed_time",
    totalTestTag: String = "movie_watch_total_time",
    modifier: Modifier = Modifier
) {
    val safePercent = progressPercent.coerceIn(0, 100)
    val safeFraction = progressFraction.coerceIn(0f, 1f)
    Surface(
        color = ShowCardSurface,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, ShowVioletAccent.copy(alpha = 0.36f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("nabo_watch_info_panel")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val progressHeading = if (isShow && totalAiredCount > 0) {
                        "Watch Progress • $safePercent% ($watchedCount/$totalAiredCount available)"
                    } else {
                        "Watch Progress • $safePercent%"
                    }
                    Text(
                        text = progressHeading,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = ShowVioletAccent,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag(progressLabelTestTag)
                    )
                    if (originalAirText.isNotBlank()) {
                        Text(
                            text = "Original Air: $originalAirText",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF9CA3AF),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("watch_progress_original_air")
                        )
                    }
                    Text(
                        text = "Last Watched: ${lastWatchedText.ifBlank { "Never" }}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF9CA3AF),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("watch_progress_last_watched")
                    )
                }

                if (isShow) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.testTag("watch_progress_show_cluster")
                    ) {
                        if (!nextEpisodeLabel.isNullOrBlank()) {
                            Text(
                                text = nextEpisodeLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFFE5E7EB),
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.testTag("watch_progress_next_ep")
                            )
                        }
                        if (unwatchedAiredCount > 0) {
                            UnscaledChipScope {
                                Surface(
                                    color = TitleImdbGold,
                                    shape = RoundedCornerShape(5.dp),
                                    modifier = Modifier
                                        .semantics(mergeDescendants = true) {}
                                        .testTag("watch_progress_unwatched_pill")
                                ) {
                                    Text(
                                        text = "$unwatchedAiredCount unwatched",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF1F1300),
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.5.dp)
                                    )
                                }
                            }
                        } else if ((isCaughtUp || (totalAiredCount > 0 && unwatchedAiredCount == 0)) && !hideCaughtUpBadge) {
                            Text(
                                text = "Caught Up",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = TitleWatchlistGreen,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.testTag("watch_progress_caught_up")
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = elapsedLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFD1D5DB),
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.testTag(elapsedTestTag)
                )
                LinearProgressIndicator(
                    progress = { safeFraction },
                    color = ShowVioletAccent,
                    trackColor = ShowPillSurface,
                    modifier = Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .testTag("watch_progress_bar")
                )
                Text(
                    text = totalRuntimeLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFD1D5DB),
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.testTag(totalTestTag)
                )
            }
        }
    }
}

private fun formatWatchSummaryEpisodeCode(summary: WatchProgressSummary): String? {
    if (!summary.isShow) return null
    val formattedCode = when {
        summary.currentSeasonNumber > 0 && summary.currentEpisodeNumber > 0 ->
            EpisodeCodeFormatter.format(summary.currentSeasonNumber, summary.currentEpisodeNumber)
        summary.currentEpisode.isNotBlank() -> {
            val match = Regex("S(\\d+)\\s*[:\\s-]*E(\\d+)", RegexOption.IGNORE_CASE).find(summary.currentEpisode)
            if (match != null) {
                val s = match.groupValues[1].toIntOrNull()
                val e = match.groupValues[2].toIntOrNull()
                if (s != null && e != null) EpisodeCodeFormatter.format(s, e) else summary.currentEpisode
            } else {
                summary.currentEpisode
            }
        }
        else -> null
    } ?: return null
    val prefix = if (summary.isCaughtUp) "Last Ep" else "Next Ep"
    return "$prefix: $formattedCode"
}

@Composable
private fun NaboWatchInfoPanel(
    summary: WatchProgressSummary,
    compact: Boolean = false,
    hideCaughtUpBadge: Boolean = false,
    runtimeMinutesPerUnit: Int = 0
) {
    val totalMinutes = remember(summary.isShow, summary.totalAiredCount, runtimeMinutesPerUnit) {
        val unitMin = runtimeMinutesPerUnit.coerceAtLeast(0)
        if (unitMin <= 0) 0
        else if (summary.isShow) unitMin * summary.totalAiredCount.coerceAtLeast(1)
        else unitMin
    }
    val elapsedMinutes = remember(totalMinutes, summary.progressFraction) {
        if (totalMinutes <= 0) 0
        else (totalMinutes * summary.progressFraction.coerceIn(0f, 1f)).toInt().coerceIn(0, totalMinutes)
    }
    CompactWatchProgressCard(
        progressPercent = summary.percentComplete,
        progressFraction = summary.progressFraction,
        elapsedLabel = formatMinutesAsHhMm(elapsedMinutes),
        totalRuntimeLabel = formatMinutesAsHhMm(totalMinutes),
        originalAirText = summary.originalAirDate,
        lastWatchedText = summary.lastWatchedDate.ifBlank { "Never" },
        isShow = summary.isShow,
        watchedCount = summary.watchedCount,
        totalAiredCount = summary.totalAiredCount,
        unwatchedAiredCount = summary.unwatchedAiredCount,
        nextEpisodeLabel = formatWatchSummaryEpisodeCode(summary),
        isCaughtUp = summary.isCaughtUp,
        hideCaughtUpBadge = hideCaughtUpBadge
    )
}

@Composable
private fun SeasonBatchActionButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    testTag: String,
    onClick: () -> Unit
) {
    val batchBtnShape = TrakrStyle.PillShape
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        OutlinedButton(
            onClick = onClick,
            shape = batchBtnShape,
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                contentColor = MaterialTheme.colorScheme.onSurface
            ),
            border = BorderStroke(1.dp, tint.copy(alpha = 0.55f)),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp),
            modifier = Modifier
                .fillMaxWidth()
                .requiredHeightIn(min = 42.dp)
                .tvSelectionOutline(shape = batchBtnShape, focusScale = 1.0f)
                .testTag(testTag)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                softWrap = false,
                maxLines = 1,
                overflow = TextOverflow.Visible
            )
        }
    }
}

/**
 * Multi-Action Episode Row:
 * Left side: episode number (`S01 : E04`), title, metadata.
 * Right side: 3 individually D-pad-focusable controls in left-to-right order:
 *   1. Heat chip (active only if available on Heat)
 *   2. Ultra chip (active only if available on Ultra)
 *   3. Watched Checkmark Icon (clickable toggle)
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
    onToggleWatched: () -> Unit
) {
    val epCode = EpisodeCodeFormatter.format(seasonNumber, episode.episode)
    val runtimeMin = episodeEntity?.runtimeMinutes?.takeIf { it > 0 }
    val rawAirDate = episode.airDate.ifBlank { episodeEntity?.airDate.orEmpty() }
    val metaLine = remember(rawAirDate, runtimeMin) {
        buildList {
            if (rawAirDate.isNotBlank()) add(formatIsoDateForHeader(rawAirDate))
            if (runtimeMin != null) add("${runtimeMin}m")
        }.joinToString(" • ")
    }
    val epBtnShape = TrakrStyle.PillShape

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)),
        modifier = Modifier
            .fillMaxWidth()
            .requiredHeightIn(min = 46.dp)
            .onFocusChanged { if (it.hasFocus) onFocused() }
            .testTag("episode_row_${seasonNumber}_${episode.episode}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 5.dp)
                .focusGroup(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Left Side: S01 : E04 (violet) + bold Episode Title, Air Date • Runtime on second line
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Text(
                        text = epCode,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        softWrap = false
                    )
                    Text(
                        text = episode.title.ifBlank { "Episode ${episode.episode}" },
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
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

            // Right Side: 3 compact individually D-pad-focusable controls exempt from global scaling:
            UnscaledChipScope {
            CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                // 1. ▶ Heat (compact violet pill matching Watched badge height)
                Surface(
                    onClick = onLaunchHeatVod,
                    enabled = canLaunchHeatVod,
                    shape = epBtnShape,
                    color = if (canLaunchHeatVod) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = if (canLaunchHeatVod) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier
                        .heightIn(min = 28.dp)
                        .onFocusChanged { if (it.isFocused) onFocused() }
                        .tvSelectionOutline(shape = epBtnShape, focusScale = 1.0f)
                        .testTag("ep_heat_vod_${seasonNumber}_${episode.episode}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        TrakrStyleIcon(TrakrIconToken.PLAY, contentDescription = null, modifier = Modifier.size(12.dp))
                        Text(
                            text = "Heat",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                // 2. ▶ Ultra (compact secondary pill matching Watched badge height)
                Surface(
                    onClick = onLaunchVodUltra,
                    enabled = canLaunchVodUltra,
                    shape = epBtnShape,
                    color = if (canLaunchVodUltra) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                    contentColor = if (canLaunchVodUltra) MaterialTheme.colorScheme.onSecondary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier
                        .heightIn(min = 28.dp)
                        .onFocusChanged { if (it.isFocused) onFocused() }
                        .tvSelectionOutline(shape = epBtnShape, focusScale = 1.0f)
                        .testTag("ep_vod_ultra_${seasonNumber}_${episode.episode}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        TrakrStyleIcon(TrakrIconToken.PLAY, contentDescription = null, modifier = Modifier.size(12.dp))
                        Text(
                            text = "Ultra",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                // 3. Compact Circular Watched Toggle button
                Surface(
                    onClick = onToggleWatched,
                    shape = CircleShape,
                    color = Color.Transparent,
                    modifier = Modifier
                        .size(30.dp)
                        .onFocusChanged { if (it.isFocused) onFocused() }
                        .tvSelectionOutline(shape = CircleShape, focusScale = 1.0f)
                        .testTag("ep_watched_toggle_${seasonNumber}_${episode.episode}")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        TrakrStyleIcon(
                            token = if (isWatched) TrakrIconToken.WATCHED else TrakrIconToken.UNWATCHED,
                            contentDescription = if (isWatched) "Mark $epCode unwatched" else "Mark $epCode watched",
                            tint = if (isWatched) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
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
    UnscaledChipScope {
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
}

@Composable
internal fun MetaBadge(text: String, testTag: String? = null) {
    UnscaledChipScope {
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
}

private fun formatIsoDateForHeader(rawIso: String): String {
    val clean = rawIso.trim().take(10)
    if (clean.length < 10) return rawIso.trim()
    return runCatching {
        val parsed = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(clean)
        if (parsed != null) SimpleDateFormat("MMM d, yyyy", Locale.US).format(parsed) else clean
    }.getOrDefault(clean)
}
