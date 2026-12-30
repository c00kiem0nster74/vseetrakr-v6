package com.example.ember.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CheckCircleOutline
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.example.data.repository.EpisodeCastMember
import com.example.data.repository.MetadataRepository
import com.example.data.repository.UserReviewItem
import com.example.data.repository.WatchProgressRepository
import com.example.ember.EmberCard
import com.example.ember.EmberTitleDetail
import com.example.ember.EmberUiState
import com.example.ember.PlayTarget
import com.example.ember.StreamingServiceCatalog
import com.example.ember.VodAvailability
import com.example.ui.components.TvBackButton
import com.example.ui.components.VodPlayActionButton
import com.example.ui.components.tvFocusBorderOverlay
import com.example.ui.components.tvSelectionOutline
import com.example.ui.theme.FutureReleaseDateGold
import com.example.ui.theme.TrakrIconOnlyChip
import com.example.ui.theme.TrakrIconToken
import com.example.ui.theme.TrakrOriginatingServiceBadge
import com.example.ui.theme.TrakrStyle
import com.example.ui.theme.TrakrStyleIcon
import java.util.Locale

private val VodUltraLightBg = Color(0xFFD5DAE5)
private val VodUltraLightContent = Color(0xFF111827)

/**
 * Movie Detail Screen matching the exact Detail-Movies.jpg visual hierarchy:
 * 1. Top Header Bar: Back arrow, bold Movie Title, inline Year | MPAA | Rating Reason | Runtime |
 *    Resolution (or inert CAM) | IMDb | RT | Metascore (global clock clearance on right).
 * 2. Left 2:3 Movie Poster + Right Genres, Synopsis, Watch Progress Card (00:00 — track — 01:37),
 *    and Action Pills Row (Trailer, Bookmark, Watch on Heat VOD, Watch on VOD Ultra, Mark Watched,
 *    and conditional Remove from Continue Watching).
 * 3. Horizontal Portrait Cast Row (Main Cast sorted by billing order, crew excluded).
 * 4. Bottom TMDB Reviews Strip (hidden cleanly when empty) with D-pad scrollable Reader Dialog.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MovieReferenceDetailLayout(
    card: EmberCard,
    detail: EmberTitleDetail?,
    state: EmberUiState,
    scrollState: ScrollState,
    isCamRelease: Boolean,
    heatQuality: String?,
    ultraQuality: String?,
    canShowHeatButton: Boolean,
    canShowUltraButton: Boolean,
    containingWatchlistCount: Int,
    resolvedTrailerKey: String?,
    isInContinueWatching: Boolean,
    backFocusRequester: FocusRequester,
    primaryActionFocusRequester: FocusRequester,
    onClose: () -> Unit,
    onRetry: () -> Unit,
    onLaunchHeatVod: () -> Unit,
    onLaunchVodUltra: () -> Unit,
    onOpenTrailer: () -> Unit,
    onOpenWatchlistModal: () -> Unit,
    onToggleMovieWatched: () -> Unit,
    onRemoveFromContinueWatching: () -> Unit,
    onOpenPersonProfile: (Int, String, String?) -> Unit,
    personalRating: Int? = null,
    onSetPersonalRating: (Int?) -> Unit = {},
    selectedReviewForDialog: UserReviewItem? = null,
    onSelectReviewForDialog: ((UserReviewItem?) -> Unit)? = null,
    showMovieInfoDialog: Boolean = false,
    onSetShowMovieInfoDialog: ((Boolean) -> Unit)? = null,
    onBlockedUnreleased: (() -> Unit)? = null
) {
    val header = state.activeImdbHeaderBar
    val summary = state.activeWatchSummary
    var localSelectedReview by remember(card.key) { mutableStateOf<UserReviewItem?>(null) }
    var localShowMovieInfo by remember(card.key) { mutableStateOf(false) }
    val activeSelectedReview = if (onSelectReviewForDialog != null) selectedReviewForDialog else localSelectedReview
    val updateSelectedReview: (UserReviewItem?) -> Unit = { next ->
        if (onSelectReviewForDialog != null) onSelectReviewForDialog(next) else localSelectedReview = next
    }
    val activeShowMovieInfo = if (onSetShowMovieInfoDialog != null) showMovieInfoDialog else localShowMovieInfo
    val updateShowMovieInfo: (Boolean) -> Unit = { next ->
        if (onSetShowMovieInfoDialog != null) onSetShowMovieInfoDialog(next) else localShowMovieInfo = next
    }

    val yearText = header?.year?.takeIf { it.isNotBlank() } ?: card.year?.toString()
    val ratedText = header?.contentRating?.takeIf { it.isNotBlank() }
        ?: detail?.rated?.takeIf { it.isNotBlank() }
        ?: card.rated?.takeIf { it.isNotBlank() }
    val ratingReasonCompact = remember(header?.mpaaReason, ratedText) {
        val raw = MpaaAdvisoryFormatter.formatReason(ratedText.orEmpty(), header?.mpaaReason)
        if (raw.isBlank()) null
        else raw
            .replace(Regex("^Rated\\s+[A-Z0-9-]+\\s+for\\s+", RegexOption.IGNORE_CASE), "")
            .replace(Regex("^For\\s+", RegexOption.IGNORE_CASE), "")
            .trim()
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }
            .takeIf { it.isNotBlank() }
    }
    val runtimeMinutes = remember(header?.runtimeMinutes, header?.runtime, card.runtime) {
        val explicit = header?.runtimeMinutes?.takeIf { it > 0 }
            ?: card.runtime?.takeIf { it > 0 }
        explicit ?: Regex("(\\d+)").find(header?.runtime.orEmpty())
            ?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
    }
    val runtimeText = MetadataRepository.formatRuntimeHrMin(
        minutes = runtimeMinutes,
        fallbackRaw = header?.runtime.orEmpty()
    ).takeUnless { it == "N/A" }

    val resolutionText = remember(card.quality, heatQuality, ultraQuality, isCamRelease) {
        if (isCamRelease) null
        else listOfNotNull(card.quality, ultraQuality, heatQuality)
            .map { it.trim() }
            .firstOrNull { it.isNotBlank() && !it.equals("cam", ignoreCase = true) }
            ?.let { q ->
                when {
                    q.contains("2160", true) || q.contains("4k", true) || q.contains("uhd", true) -> "4K"
                    q.contains("1080", true) -> "1080p"
                    q.contains("720", true) -> "720p"
                    q.equals("hd", true) -> "HD"
                    else -> q.uppercase(Locale.US)
                }
            }
    }
    val imdbScoreText = header?.imdbRating?.takeIf { it.isNotBlank() }
        ?: card.imdb?.takeIf { it > 0.0 }?.let { String.format(Locale.US, "%.1f", it) }
    val imdbVotesText = header?.imdbVotes?.takeIf { it.isNotBlank() }
    val rtText = header?.rottenTomatoes?.takeIf { it.isNotBlank() }
        ?: card.rt?.takeIf { it > 0.0 }?.let { "${it.toInt()}%" }
    val metascoreText = header?.metascore?.takeIf { it.isNotBlank() }
        ?: card.mc?.takeIf { it > 0.0 }?.toInt()?.toString()

    val isMovieWatched = state.isMovieWatchedOnTrakt ||
        summary?.isWatched == true ||
        state.movieWatchedMap[card.toProgressMediaKey()] == true
    val progressPercent = when {
        isMovieWatched -> 100
        summary != null -> summary.percentComplete.coerceIn(0, 100)
        else -> 0
    }
    val progressFraction = when {
        isMovieWatched -> 1f
        summary != null -> summary.progressFraction.coerceIn(0f, 1f)
        else -> 0f
    }
    val elapsedMinutes = remember(runtimeMinutes, progressFraction) {
        if (runtimeMinutes <= 0) 0 else (runtimeMinutes * progressFraction).toInt().coerceIn(0, runtimeMinutes)
    }
    val elapsedLabel = MetadataRepository.formatRuntimeHrMin(elapsedMinutes, allowZero = true)
    val totalRuntimeLabel = MetadataRepository.formatRuntimeHrMin(runtimeMinutes)
    val originalAirText = summary?.originalAirDate?.takeIf { it.isNotBlank() }
        ?: header?.releaseDateFormatted?.takeIf { it.isNotBlank() }
        ?: card.releaseDate?.takeIf { it.isNotBlank() }
        ?: yearText?.let { "Jan 1, $it" }
        ?: "—"
    val isUnreleasedMovie = remember(card.releaseDate, card.year, header?.releaseDateFormatted, summary?.originalAirDate) {
        WatchProgressRepository.isFutureReleaseDate(
            rawDate = card.releaseDate?.takeIf { it.isNotBlank() }
                ?: header?.releaseDateFormatted?.takeIf { it.isNotBlank() }
                ?: summary?.originalAirDate.orEmpty(),
            fallbackYear = card.year
        )
    }
    val lastWatchedText = summary?.lastWatchedDate?.takeIf { it.isNotBlank() } ?: "Never"

    // Main Cast strictly sorted by TMDB billing order ascending; Crew completely excluded
    val orderedMainCast: List<EpisodeCastMember> = remember(header?.mainCast, detail?.cast) {
        val tmdbMain = header?.mainCast.orEmpty()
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
    val movieReviews: List<UserReviewItem> = remember(header?.reviews) {
        header?.reviews.orEmpty().filter { it.content.isNotBlank() }
    }

    val resolvedOriginatingService = remember(header?.originatingService, header?.usStreamingServices, detail?.services, card) {
        header?.originatingService?.takeIf { it.isNotBlank() }
            ?: StreamingServiceCatalog.resolveOriginatingService(
                networks = emptyList(),
                services = header?.usStreamingServices.orEmpty() + detail?.services.orEmpty() + card.services
            ).ifBlank { card.originatingService() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(
                start = 20.dp,
                end = 20.dp,
                top = TrakrStyle.TopBarTopPadding,
                bottom = 12.dp
            )
            .testTag("movie_detail_layout"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Top Header Bar aligned dead-inline with GlobalClockOverlay (center aligned at 12.dp + 38.dp/2)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(TrakrStyle.TopBarHeight)
                .tvTopBarClockSafeArea()
                .focusGroup()
                .testTag("title_imdb_info_row"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TvBackButton(
                onClick = onClose,
                contentDescription = "Back",
                testTag = "title_back_button",
                focusRequester = backFocusRequester
            )
            Text(
                text = card.title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .testTag("movie_detail_title")
            )
            if (resolvedOriginatingService.isNotBlank()) {
                TrakrOriginatingServiceBadge(
                    serviceName = resolvedOriginatingService,
                    testTag = "movie_detail_originating_service"
                )
            }
        }

        if (state.isDetailLoading) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
            )
        }

        state.detailError?.takeIf { it.isNotBlank() }?.let { err ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
                OutlinedButton(
                    onClick = onRetry,
                    modifier = Modifier.tvSelectionOutline(shape = RoundedCornerShape(18.dp))
                ) {
                    Text("Retry")
                }
            }
        }

        // 2. Left 2:3 Poster (exact 128dp x 192dp parity with TV Show Details) + Right Hero Column:
        //    Movie Title flush with poster top edge -> Inline Genre + Metadata Pills Row -> Synopsis ->
        //    Watch Progress Card directly above compact 36dp Action Pills Row flush with poster bottom
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("title_frozen_header"),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.Top
        ) {
            // Left Column: Exact 128dp x 192dp (2:3) Movie Poster Artwork Card
            Box(
                modifier = Modifier
                    .width(UiScalingConfig.HERO_POSTER_WIDTH_DP)
                    .height(UiScalingConfig.HERO_POSTER_HEIGHT_DP)
                    .clip(RoundedCornerShape(12.dp))
                    .background(ShowCardSurface)
                    .testTag("movie_detail_poster"),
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
                        imageVector = Icons.Default.Movie,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(36.dp)
                    )
                }
            }

            // Right Column: Title flush with poster top -> Inline Genre + Metadata Pills -> Synopsis -> Progress & Actions flush with bottom
            // heightIn(min = 192.dp) + SpaceBetween keeps bottom edge of action chips flush with 192dp poster bottom edge.
            Column(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = UiScalingConfig.HERO_POSTER_HEIGHT_DP),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    // Persistent Metadata Row aligned with poster top — matches Show Detail formatting & ordering:
                    // Release Year | MPAA (+ reason) | Runtime | Resolution | ★ Rating (votes) | RT | Metacritic
                    UnscaledChipScope {
                        FlowRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 28.dp)
                                .padding(top = 2.dp, bottom = 2.dp)
                                .testTag("movie_detail_inline_metadata_row"),
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            var addedMeta = false
                            yearText?.let {
                                if (addedMeta) Box(Modifier.align(Alignment.CenterVertically)) { HeaderPipeDivider() }
                                Box(Modifier.align(Alignment.CenterVertically)) {
                                    MetaBadge(
                                        text = it,
                                        textColor = if (isUnreleasedMovie) FutureReleaseDateGold else MaterialTheme.colorScheme.onSurfaceVariant,
                                        testTag = "header_meta_year"
                                    )
                                }
                                addedMeta = true
                            }
                            ratedText?.let {
                                if (addedMeta) Box(Modifier.align(Alignment.CenterVertically)) { HeaderPipeDivider() }
                                Box(Modifier.align(Alignment.CenterVertically)) {
                                    MetaBadge(text = it, testTag = "header_meta_mpaa")
                                }
                                addedMeta = true
                                ratingReasonCompact?.let { reason ->
                                    Box(Modifier.align(Alignment.CenterVertically)) { HeaderPipeDivider() }
                                    Surface(
                                        color = ShowPillSurface,
                                        shape = RoundedCornerShape(6.dp),
                                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
                                        modifier = Modifier
                                            .align(Alignment.CenterVertically)
                                            .semantics(mergeDescendants = true) {}
                                            .testTag("header_meta_rating_reason")
                                    ) {
                                        Text(
                                            text = reason,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Medium,
                                            color = Color(0xFFD1D5DB),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                            runtimeText?.let {
                                if (addedMeta) Box(Modifier.align(Alignment.CenterVertically)) { HeaderPipeDivider() }
                                Box(Modifier.align(Alignment.CenterVertically)) {
                                    MetaBadge(text = it, testTag = "header_meta_runtime")
                                }
                                addedMeta = true
                            }
                            if (!resolutionText.isNullOrBlank()) {
                                if (addedMeta) Box(Modifier.align(Alignment.CenterVertically)) { HeaderPipeDivider() }
                                Surface(
                                    color = ShowVioletAccent.copy(alpha = 0.28f),
                                    shape = RoundedCornerShape(6.dp),
                                    modifier = Modifier
                                        .align(Alignment.CenterVertically)
                                        .semantics(mergeDescendants = true) {}
                                        .testTag("header_meta_resolution")
                                ) {
                                    Text(
                                        text = resolutionText,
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
                            if (!imdbScoreText.isNullOrBlank()) {
                                if (addedMeta) Box(Modifier.align(Alignment.CenterVertically)) { HeaderPipeDivider() }
                                Surface(
                                    color = ShowPillSurface,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                                    modifier = Modifier
                                        .align(Alignment.CenterVertically)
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
                                            modifier = Modifier.size(13.dp)
                                        )
                                        val votesSuffix = imdbVotesText?.let { " ($it)" }.orEmpty()
                                        Text(
                                            text = "$imdbScoreText$votesSuffix",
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
                                if (addedMeta) Box(Modifier.align(Alignment.CenterVertically)) { HeaderPipeDivider() }
                                Box(Modifier.align(Alignment.CenterVertically)) {
                                    RottenTomatoesBadge(
                                        scoreText = rtText,
                                        compact = true,
                                        testTag = "header_rating_rt"
                                    )
                                }
                                addedMeta = true
                            }
                            if (!metascoreText.isNullOrBlank()) {
                                if (addedMeta) Box(Modifier.align(Alignment.CenterVertically)) { HeaderPipeDivider() }
                                Box(Modifier.align(Alignment.CenterVertically)) {
                                    MetacriticBadge(
                                        scoreText = metascoreText,
                                        compact = true,
                                        testTag = "header_rating_metascore"
                                    )
                                }
                                addedMeta = true
                            }
                            val isTheatricalOnlyMovieDetail = !card.availableOnVseeBox && !canShowHeatButton && !canShowUltraButton &&
                                com.example.ui.theme.isTheatricalOnlyMovie(
                                    isShow = false,
                                    availableOnVseeBox = false,
                                    catalogStatus = card.catalogStatus,
                                    movieStatus = if (isUnreleasedMovie) "UPCOMING" else "THEATRICAL"
                                )
                            if (isTheatricalOnlyMovieDetail) {
                                if (addedMeta) Box(Modifier.align(Alignment.CenterVertically)) { HeaderPipeDivider() }
                                Box(Modifier.align(Alignment.CenterVertically)) {
                                    com.example.ui.theme.TheatricalReleaseBadge(
                                        compactIconOnly = false,
                                        testTag = "movie_detail_theatrical_badge"
                                    )
                                }
                                addedMeta = true
                            }
                            if (isCamRelease) {
                                if (addedMeta) Box(Modifier.align(Alignment.CenterVertically)) { HeaderPipeDivider() }
                                Box(Modifier.align(Alignment.CenterVertically)) {
                                    InertCamBadgeChip()
                                }
                                addedMeta = true
                            }
                            if (!addedMeta) {
                                Box(Modifier.align(Alignment.CenterVertically)) {
                                    MetaBadge(text = "Movie", testTag = "header_meta_type_fallback")
                                }
                            }
                        }
                    }

                    if (card.genres.isNotEmpty()) {
                        Text(
                            text = card.genres.joinToString(" • "),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = ShowVioletAccent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("movie_detail_genres")
                        )
                    }

                    val synopsis = detail?.overview?.takeIf { it.isNotBlank() }
                        ?: detail?.blurb?.takeIf { it.isNotBlank() }
                    if (!synopsis.isNullOrBlank()) {
                        Text(
                            text = synopsis,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFD1D5DB),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("title_overview_text")
                        )
                    }

                    // Inert red CAM badge positioned between description and progress/action chips when CAM release
                    if (isCamRelease) {
                        InertCamBadgeChip()
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    // Movie Watch Progress Card (00:00 — progress track — 01:37) anchored directly above action chips
                    MovieWatchProgressCard(
                        progressPercent = progressPercent,
                        progressFraction = progressFraction,
                        elapsedLabel = elapsedLabel,
                        totalRuntimeLabel = totalRuntimeLabel,
                        originalAirText = originalAirText,
                        lastWatchedText = lastWatchedText
                    )

                    // Action Pills Row flush with 192dp poster bottom, matching TV Show Details 36dp sizing & UnscaledChipScope.
                    // Strict order: Info, Trailer, Watchlist, Rate, Mark as Watched, Watch on Heat, Watch on Ultra (+ Remove)
                    val actionPillShape = TrakrStyle.PillShape
                    val chipHeight = UiScalingConfig.HERO_ACTION_CHIP_HEIGHT_DP
                    UnscaledChipScope {
                        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                            FlowRow(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusGroup()
                                    .testTag("title_detail_action_row"),
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                // 1. Info pill (opens full Movie Overview/Info modal matching Show Details)
                                TrakrIconOnlyChip(
                                    iconToken = TrakrIconToken.INFO,
                                    contentDescription = "Movie Info",
                                    onClick = { updateShowMovieInfo(true) },
                                    testTag = "movie_overview_info_button",
                                    size = chipHeight,
                                    iconSize = 18.dp,
                                    shape = CircleShape,
                                    containerColor = MaterialTheme.colorScheme.surface,
                                    contentColor = MaterialTheme.colorScheme.primary,
                                    borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.65f),
                                    modifier = Modifier.focusRequester(primaryActionFocusRequester)
                                )

                                // 2. Trailer pill (icon-only @trailer matching Show Details)
                                TrakrIconOnlyChip(
                                    iconToken = TrakrIconToken.TRAILER,
                                    contentDescription = "Play Trailer",
                                    onClick = onOpenTrailer,
                                    enabled = !resolvedTrailerKey.isNullOrBlank(),
                                    testTag = "watch_trailer_button",
                                    size = chipHeight,
                                    iconSize = 18.dp,
                                    shape = CircleShape,
                                    containerColor = MaterialTheme.colorScheme.surface,
                                    contentColor = MaterialTheme.colorScheme.primary,
                                    borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)
                                )

                                // 3. Watchlist bookmark pill (matching Show Details)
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
                                        .size(chipHeight)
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

                                // 4. Rate pill (Personal 0–4 Rating Chip, compact 36dp matching Show Details)
                                PersonalRatingChip(
                                    currentScore = personalRating,
                                    title = card.title,
                                    onSelectRating = onSetPersonalRating,
                                    compact = true,
                                    testTag = "movie_personal_rating_chip"
                                )

                                // 5. Mark as Watched pill (guarded against unreleased movies)
                                val blockMovieWatched = isUnreleasedMovie && !isMovieWatched
                                OutlinedButton(
                                    onClick = {
                                        if (blockMovieWatched) {
                                            onBlockedUnreleased?.invoke()
                                        } else {
                                            onToggleMovieWatched()
                                        }
                                    },
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = if (isMovieWatched) MaterialTheme.colorScheme.tertiary.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surface,
                                        contentColor = when {
                                            isMovieWatched -> MaterialTheme.colorScheme.tertiary
                                            blockMovieWatched -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                                            else -> MaterialTheme.colorScheme.onSurface
                                        }
                                    ),
                                    border = BorderStroke(
                                        1.dp,
                                        when {
                                            isMovieWatched -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.75f)
                                            blockMovieWatched -> MaterialTheme.colorScheme.outline.copy(alpha = 0.30f)
                                            else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
                                        }
                                    ),
                                    shape = actionPillShape,
                                    contentPadding = PaddingValues(horizontal = 11.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .height(chipHeight)
                                        .tvSelectionOutline(shape = actionPillShape, focusScale = 1.0f)
                                        .testTag("movie_watched_toggle_button")
                                ) {
                                    TrakrStyleIcon(
                                        token = if (isMovieWatched) TrakrIconToken.WATCHED else TrakrIconToken.UNWATCHED,
                                        contentDescription = null,
                                        tint = when {
                                            isMovieWatched -> TitleWatchlistGreen
                                            blockMovieWatched -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                                            else -> Color(0xFFC4B5FD)
                                        },
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        text = when {
                                            isMovieWatched -> "Watched"
                                            blockMovieWatched -> "Not released yet"
                                            else -> "Mark as Watched"
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }

                                // 6. Single resolved Play action pill (Heat -> Ultra -> UNAVAILABLE)
                                val moviePlayTarget = remember(canShowHeatButton, canShowUltraButton) {
                                    VodAvailability.resolvePlayTarget(
                                        hasHeatVod = canShowHeatButton,
                                        hasVodUltra = canShowUltraButton
                                    )
                                }
                                VodPlayActionButton(
                                    playTarget = moviePlayTarget,
                                    label = "Play",
                                    height = chipHeight,
                                    testTag = "vod_play_action_button",
                                    onPlay = { target ->
                                        when (target) {
                                            PlayTarget.HEAT_VOD -> onLaunchHeatVod()
                                            PlayTarget.VOD_ULTRA -> onLaunchVodUltra()
                                            PlayTarget.UNAVAILABLE -> Unit
                                        }
                                    }
                                )

                                // 8. Conditional compact Remove from Continue Watching pill when active
                                if (isInContinueWatching) {
                                    OutlinedButton(
                                        onClick = onRemoveFromContinueWatching,
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            containerColor = ShowCardSurface,
                                            contentColor = TitleRtCoral
                                        ),
                                        border = BorderStroke(1.dp, TitleRtCoral.copy(alpha = 0.55f)),
                                        shape = actionPillShape,
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                        modifier = Modifier
                                            .height(chipHeight)
                                            .tvSelectionOutline(shape = actionPillShape, focusScale = 1.0f)
                                            .testTag("title_remove_continue_watching_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.RemoveCircleOutline,
                                            contentDescription = "Remove from Continue Watching",
                                            tint = TitleRtCoral,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            text = "Remove",
                                            style = MaterialTheme.typography.labelMedium,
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

        // 3. Horizontal Portrait Cast Row (Main Cast sorted by billing order ascending, Crew excluded)
        if (orderedMainCast.isNotEmpty()) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(vertical = 2.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusGroup()
                    .testTag("movie_cast_portrait_row")
            ) {
                items(
                    items = orderedMainCast.take(16),
                    key = { "movie_cast_${it.id}_${it.name}_${it.order}" }
                ) { member ->
                    val tag = "movie_cast_card_${member.name.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "_")}"
                    MovieCastPortraitCard(
                        member = member,
                        testTag = tag,
                        onClick = { onOpenPersonProfile(member.id, member.name, member.profileUrl) }
                    )
                }
            }
        }

        // 4. Bottom TMDB Reviews Strip (hidden cleanly when empty)
        if (movieReviews.isNotEmpty()) {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("movie_tmdb_reviews_section")
            ) {
                Text(
                    text = "TMDB Reviews",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusGroup()
                        .testTag("movie_reviews_row")
                ) {
                    items(
                        items = movieReviews,
                        key = { "review_${it.id}" }
                    ) { review ->
                        MovieReviewSnippetCard(
                            review = review,
                            onClick = { updateSelectedReview(review) }
                        )
                    }
                }
            }
        }
    }

    // Full-Text D-Pad Scrollable Movie Info / Overview Dialog (opened from the Info pill)
    if (activeShowMovieInfo) {
        MovieOverviewDialog(
            title = card.title,
            yearText = yearText,
            ratedText = ratedText,
            advisoryReason = MpaaAdvisoryFormatter.formatReason(ratedText.orEmpty(), header?.mpaaReason),
            runtimeText = runtimeText,
            releaseDateText = originalAirText,
            originatingService = resolvedOriginatingService,
            imdbScoreText = imdbScoreText,
            imdbVotesText = imdbVotesText,
            rtText = rtText,
            metascoreText = metascoreText,
            genres = card.genres,
            synopsis = detail?.overview?.takeIf { it.isNotBlank() }
                ?: detail?.blurb?.takeIf { it.isNotBlank() }
                ?: "No movie overview available yet.",
            castNames = orderedMainCast.take(8).map { it.name },
            onDismiss = { updateShowMovieInfo(false) }
        )
    }

    // Full-Text D-Pad Scrollable Review Reader Dialog
    activeSelectedReview?.let { review ->
        MovieReviewReaderDialog(
            review = review,
            movieTitle = card.title,
            onDismiss = { updateSelectedReview(null) }
        )
    }
}

@Composable
private fun MovieWatchProgressCard(
    progressPercent: Int,
    progressFraction: Float,
    elapsedLabel: String,
    totalRuntimeLabel: String,
    originalAirText: String,
    lastWatchedText: String
) {
    CompactWatchProgressCard(
        progressPercent = progressPercent,
        progressFraction = progressFraction,
        elapsedLabel = elapsedLabel,
        totalRuntimeLabel = totalRuntimeLabel,
        originalAirText = originalAirText,
        lastWatchedText = lastWatchedText,
        isShow = false,
        progressLabelTestTag = "movie_watch_progress_label",
        elapsedTestTag = "movie_watch_elapsed_time",
        totalTestTag = "movie_watch_total_time"
    )
}

@Composable
internal fun MovieCastPortraitCard(
    member: EpisodeCastMember,
    testTag: String,
    onClick: () -> Unit
) {
    var cardFocused by remember { mutableStateOf(false) }
    val cardShape = RoundedCornerShape(10.dp)
    Surface(
        onClick = onClick,
        shape = cardShape,
        color = Color.Transparent,
        modifier = Modifier
            .width(92.dp)
            .onFocusChanged { cardFocused = it.isFocused }
            .tvFocusBorderOverlay(focused = cardFocused, shape = cardShape)
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier.padding(2.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(126.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(ShowCardSurface),
                contentAlignment = Alignment.Center
            ) {
                val safeHeadshot = EmberCard.resolvePosterUrl(member.profileUrl, width = 342)
                if (!safeHeadshot.isNullOrBlank()) {
                    AsyncImage(
                        model = safeHeadshot,
                        contentDescription = member.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Person,
                        contentDescription = member.name,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(34.dp)
                    )
                }
            }
            Text(
                text = member.name,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (member.character.isNotBlank()) {
                Text(
                    text = member.character,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF9CA3AF),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
internal fun MovieReviewSnippetCard(
    review: UserReviewItem,
    onClick: () -> Unit
) {
    val initials = remember(review.author) {
        review.author.trim()
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
            .take(2)
            .joinToString("") { it.first().uppercase() }
            .ifBlank { "U" }
    }
    val scoreBadge = review.fiveStarScore.ifBlank { review.rating }

    var reviewFocused by remember { mutableStateOf(false) }
    val reviewShape = RoundedCornerShape(12.dp)
    Surface(
        onClick = onClick,
        shape = reviewShape,
        color = ShowCardSurface,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
        modifier = Modifier
            .width(268.dp)
            .heightIn(min = 122.dp)
            .onFocusChanged { reviewFocused = it.isFocused }
            .tvFocusBorderOverlay(focused = reviewFocused, shape = reviewShape)
            .testTag("movie_review_card_${review.id}")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Reviewer Avatar (TMDB-only photo or crisp initials badge)
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(ShowVioletAccent.copy(alpha = 0.25f)),
                    contentAlignment = Alignment.Center
                ) {
                    val safeAvatar = EmberCard.resolvePosterUrl(review.avatarUrl, width = 185)
                    if (!safeAvatar.isNullOrBlank()) {
                        AsyncImage(
                            model = safeAvatar,
                            contentDescription = review.author,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Text(
                            text = initials,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = review.author,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (review.createdAt.isNotBlank()) {
                        Text(
                            text = review.createdAt,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF9CA3AF),
                            maxLines = 1
                        )
                    }
                }
                if (scoreBadge.isNotBlank()) {
                    Surface(
                        color = ShowPillSurface,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f))
                    ) {
                        Text(
                            text = scoreBadge,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                }
            }
            Text(
                text = review.content,
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFD1D5DB),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun MovieReviewReaderDialog(
    review: UserReviewItem,
    movieTitle: String,
    onDismiss: () -> Unit
) {
    val readerScrollState = rememberScrollState()
    val scoreBadge = review.fiveStarScore.ifBlank { review.rating }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ShowCardSurface,
        modifier = Modifier.testTag("movie_review_reader_dialog"),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = review.author,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val subtitle = listOfNotNull(
                        movieTitle.takeIf { it.isNotBlank() },
                        review.createdAt.takeIf { it.isNotBlank() }
                    ).joinToString(" • ")
                    if (subtitle.isNotBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF9CA3AF)
                        )
                    }
                }
                if (scoreBadge.isNotBlank()) {
                    Surface(
                        color = ShowPillSurface,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, ShowVioletAccent.copy(alpha = 0.55f))
                    ) {
                        Text(
                            text = scoreBadge,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = TitleImdbGold,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(readerScrollState)
                    .testTag("movie_review_reader_body")
            ) {
                Text(
                    text = review.fullContent.ifBlank { review.content },
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFFE5E7EB)
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .tvSelectionOutline(shape = RoundedCornerShape(18.dp))
                    .testTag("movie_review_reader_close_button")
            ) {
                Text("Close")
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MovieOverviewDialog(
    title: String,
    yearText: String?,
    ratedText: String?,
    advisoryReason: String,
    runtimeText: String?,
    releaseDateText: String,
    originatingService: String,
    imdbScoreText: String?,
    imdbVotesText: String?,
    rtText: String?,
    metascoreText: String?,
    genres: List<String>,
    synopsis: String,
    castNames: List<String>,
    onDismiss: () -> Unit
) {
    val bodyScroll = rememberScrollState()
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ShowCardSurface,
        shape = TrakrStyle.DialogShape,
        modifier = Modifier.testTag("movie_overview_dialog"),
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("movie_overview_title")
                )
                Text(
                    text = "Movie Overview",
                    style = MaterialTheme.typography.labelMedium,
                    color = ShowVioletAccent
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(bodyScroll),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                UnscaledChipScope {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (originatingService.isNotBlank()) {
                            TrakrOriginatingServiceBadge(
                                serviceName = originatingService,
                                testTag = "movie_overview_originating_service"
                            )
                        }
                        yearText?.let { MetaBadge(text = it) }
                        ratedText?.let { MetaBadge(text = it) }
                        runtimeText?.let { MetaBadge(text = it) }
                        if (!imdbScoreText.isNullOrBlank()) {
                            val votes = imdbVotesText?.let { " ($it)" }.orEmpty()
                            Surface(
                                color = ShowPillSurface,
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Star,
                                        contentDescription = "Rating",
                                        tint = TitleImdbGold,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        text = "$imdbScoreText$votes",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                }
                            }
                        }
                        if (!rtText.isNullOrBlank()) {
                            RottenTomatoesBadge(scoreText = rtText, compact = true)
                        }
                        if (!metascoreText.isNullOrBlank()) {
                            MetacriticBadge(scoreText = metascoreText, compact = true)
                        }
                    }
                }
                if (releaseDateText.isNotBlank() && releaseDateText != "—") {
                    Text(
                        text = "Release Date: $releaseDateText",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFF9CA3AF)
                    )
                }
                if (advisoryReason.isNotBlank()) {
                    Text(
                        text = advisoryReason,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFD1D5DB)
                    )
                }
                if (genres.isNotEmpty()) {
                    Text(
                        text = genres.joinToString(" • "),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = ShowVioletAccent
                    )
                }
                Text(
                    text = synopsis,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFFE5E7EB),
                    modifier = Modifier.testTag("movie_overview_synopsis")
                )
                if (castNames.isNotEmpty()) {
                    Text(
                        text = "Starring: ${castNames.joinToString(", ")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF9CA3AF)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .tvSelectionOutline(shape = RoundedCornerShape(18.dp))
                    .testTag("movie_overview_close_button")
            ) {
                Text("Close")
            }
        }
    )
}

internal fun formatMinutesAsHhMm(totalMinutes: Int): String {
    return MetadataRepository.formatRuntimeHrMin(totalMinutes, allowZero = true)
}
