package com.example.ember.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tv
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.example.ui.theme.TrakrIconToken
import com.example.ui.theme.TrakrOriginatingServiceBadge
import com.example.ui.theme.TrakrStyle
import com.example.ui.theme.TrakrStyleIcon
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.repository.EpisodeCastMember
import com.example.ember.EmberCard
import com.example.ember.EmberTitleDetail
import com.example.ember.EmberUiState
import com.example.ember.PlayTarget
import com.example.ember.VodAvailability
import com.example.ui.components.TvBackButton
import com.example.ui.components.VodPlayActionButton
import com.example.ui.components.safeRequestFocusAfterFrame
import com.example.ui.components.tvSelectionOutline
import java.util.Locale

/**
 * Full-screen TV Show Overview page opened from the "Info" chip above "Trailer" on Detail-Shows.
 * Displays the complete show synopsis, Main Cast (with clickable profile links), show statistics,
 * genres, networks, visual ratings (IMDb, Rotten Tomatoes Tomatometer, Metacritic), and reviews.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ShowOverviewOverlay(
    card: EmberCard,
    detail: EmberTitleDetail?,
    state: EmberUiState,
    orderedMainCast: List<EpisodeCastMember>,
    onOpenPersonProfile: (Int, String, String?) -> Unit,
    onClose: () -> Unit,
    personalRating: Int? = null,
    onSetPersonalRating: (Int?) -> Unit = {},
    onWatchNextHeat: (() -> Unit)? = null,
    onWatchNextUltra: (() -> Unit)? = null,
    heatWatchNextEnabled: Boolean = true,
    ultraWatchNextEnabled: Boolean = true,
    selectedReview: com.example.data.repository.UserReviewItem? = null,
    onSelectReview: ((com.example.data.repository.UserReviewItem?) -> Unit)? = null,
    isOnWatchlist: Boolean = false,
    onOpenWatchlists: (() -> Unit)? = null,
    handleBack: Boolean = true,
    modifier: Modifier = Modifier
) {
    val header = state.activeImdbHeaderBar
    var localSelectedReview by remember(card.key) { mutableStateOf<com.example.data.repository.UserReviewItem?>(null) }
    val activeSelectedReview = if (onSelectReview != null) selectedReview else localSelectedReview
    val setActiveSelectedReview: (com.example.data.repository.UserReviewItem?) -> Unit = { review ->
        if (onSelectReview != null) onSelectReview(review) else localSelectedReview = review
    }

    BackHandler(enabled = handleBack) {
        if (activeSelectedReview != null) {
            setActiveSelectedReview(null)
        } else {
            onClose()
        }
    }

    val backFocusRequester = remember(card.key) { FocusRequester() }
    LaunchedEffect(card.key) {
        backFocusRequester.safeRequestFocusAfterFrame()
    }
    val yearText = header?.year?.takeIf { it.isNotBlank() } ?: card.year?.toString()
    val ratedText = header?.contentRating?.takeIf { it.isNotBlank() }
        ?: detail?.rated?.takeIf { it.isNotBlank() }
    val tvDescriptors = remember(header?.tvContentDescriptors, header?.mpaaReason, ratedText) {
        TvContentDescriptor.parseDescriptors(
            rawCodes = header?.tvContentDescriptors.orEmpty(),
            advisoryText = header?.mpaaReason.orEmpty(),
            ratingString = ratedText.orEmpty()
        )
    }
    val imdbScoreText = header?.imdbRating?.takeIf { it.isNotBlank() }
        ?: card.imdb?.takeIf { it > 0.0 }?.let { String.format(Locale.US, "%.1f", it) }
    val imdbVotesText = header?.imdbVotes?.takeIf { it.isNotBlank() }
    val rtText = header?.rottenTomatoes?.takeIf { it.isNotBlank() }
        ?: card.rt?.takeIf { it > 0.0 }?.let { "${it.toInt()}%" }
    val metascoreText = header?.metascore?.takeIf { it.isNotBlank() }
        ?: card.mc?.takeIf { it > 0.0 }?.toInt()?.toString()

    val seasonCount = remember(state.activeSeasons) {
        val regular = state.activeSeasons.count { it.number > 0 }
        if (regular > 0) regular else state.activeSeasons.size
    }
    val episodeCount = remember(state.activeSeasons) {
        state.activeSeasons.sumOf { it.episodes.size }
    }
    val runtimeText = com.example.data.repository.MetadataRepository.formatRuntimeHrMin(
        minutes = card.runtime ?: 0,
        fallbackRaw = header?.runtime.orEmpty()
    ).takeUnless { it == "N/A" }

    val fullSynopsis = detail?.overview?.takeIf { it.isNotBlank() }
        ?: detail?.blurb?.takeIf { it.isNotBlank() }
        ?: "No show overview available yet."

    val orderedGuestStars = remember(header?.guestStars) {
        header?.guestStars.orEmpty()
            .filter { !it.isCrew && it.name.isNotBlank() }
            .sortedWith(compareBy<EpisodeCastMember> { it.order }.thenBy { it.id })
    }

    val resolvedOriginatingService = remember(header?.originatingService, header?.usStreamingServices, detail?.services, card) {
        header?.originatingService?.takeIf { it.isNotBlank() }
            ?: com.example.ember.StreamingServiceCatalog.resolveOriginatingService(
                networks = card.networks,
                services = header?.usStreamingServices.orEmpty() + detail?.services.orEmpty() + card.services
            ).ifBlank { card.originatingService() }
    }

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = modifier
            .fillMaxSize()
            .testTag("show_overview_overlay")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(
                    start = 24.dp,
                    end = 24.dp,
                    top = TrakrStyle.TopBarTopPadding,
                    bottom = 16.dp
                ),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Top Bar vertically centered with GlobalClockOverlay (top=12.dp, height=38.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(TrakrStyle.TopBarHeight)
                    .tvTopBarClockSafeArea()
                    .focusGroup(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TvBackButton(
                    onClick = onClose,
                    contentDescription = "Back to show details",
                    testTag = "show_overview_back_button",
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
                        .testTag("show_overview_title")
                )
                if (resolvedOriginatingService.isNotBlank()) {
                    TrakrOriginatingServiceBadge(
                        serviceName = resolvedOriginatingService,
                        testTag = "show_overview_originating_service"
                    )
                }
                Surface(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = "Overview",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
            }

            // Hero Info Row: Poster (exact 128dp x 192dp parity) + Metadata, Ratings, Genres, and Action Chips flush with poster bottom
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                verticalAlignment = Alignment.Top
            ) {
                Box(
                    modifier = Modifier
                        .width(UiScalingConfig.HERO_POSTER_WIDTH_DP)
                        .height(UiScalingConfig.HERO_POSTER_HEIGHT_DP)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .testTag("show_overview_poster"),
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
                            imageVector = Icons.Default.Tv,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(44.dp)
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
                        // Metadata & Visual Rating Badges matching Title Detail format & sizing (exempt from global scaling)
                        UnscaledChipScope {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                var addedMeta = false
                                if (!yearText.isNullOrBlank()) {
                                    Box(Modifier.align(Alignment.CenterVertically)) { ShowOverviewMetaPill(text = yearText) }
                                    addedMeta = true
                                }
                                if (!ratedText.isNullOrBlank()) {
                                    if (addedMeta) Box(Modifier.align(Alignment.CenterVertically)) { HeaderPipeDivider() }
                                    Box(Modifier.align(Alignment.CenterVertically)) { ShowOverviewMetaPill(text = ratedText) }
                                    addedMeta = true
                                }
                                if (tvDescriptors.isNotEmpty()) {
                                    if (addedMeta) Box(Modifier.align(Alignment.CenterVertically)) { HeaderPipeDivider() }
                                    Box(Modifier.align(Alignment.CenterVertically)) {
                                        TvParentalDescriptorsStrip(descriptors = tvDescriptors)
                                    }
                                    addedMeta = true
                                }
                                if (seasonCount > 0) {
                                    if (addedMeta) Box(Modifier.align(Alignment.CenterVertically)) { HeaderPipeDivider() }
                                    Box(Modifier.align(Alignment.CenterVertically)) {
                                        ShowOverviewMetaPill(text = "$seasonCount ${if (seasonCount == 1) "Season" else "Seasons"}")
                                    }
                                    addedMeta = true
                                }
                                if (episodeCount > 0) {
                                    if (addedMeta) Box(Modifier.align(Alignment.CenterVertically)) { HeaderPipeDivider() }
                                    Box(Modifier.align(Alignment.CenterVertically)) {
                                        ShowOverviewMetaPill(text = "$episodeCount Episodes")
                                    }
                                    addedMeta = true
                                }
                                if (!runtimeText.isNullOrBlank()) {
                                    if (addedMeta) Box(Modifier.align(Alignment.CenterVertically)) { HeaderPipeDivider() }
                                    Box(Modifier.align(Alignment.CenterVertically)) { ShowOverviewMetaPill(text = runtimeText) }
                                    addedMeta = true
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
                                val overviewShowStatus = endedOrCanceledBadge ?: returningStatusLabel
                                if (!overviewShowStatus.isNullOrBlank()) {
                                    if (addedMeta) Box(Modifier.align(Alignment.CenterVertically)) { HeaderPipeDivider() }
                                    val isCanceled = overviewShowStatus == "CANCELED"
                                    val isReturning = endedOrCanceledBadge == null
                                    val statusColor = when {
                                        isCanceled -> MaterialTheme.colorScheme.error
                                        isReturning -> MaterialTheme.colorScheme.primary
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                    Surface(
                                        color = statusColor.copy(alpha = 0.22f),
                                        shape = RoundedCornerShape(8.dp),
                                        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.72f)),
                                        modifier = Modifier
                                            .align(Alignment.CenterVertically)
                                            .semantics(mergeDescendants = true) {}
                                            .testTag(
                                                if (isReturning) "show_overview_returning_status_badge" else "show_overview_status_badge"
                                            )
                                    ) {
                                        Text(
                                            text = overviewShowStatus,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = if (isCanceled) androidx.compose.ui.graphics.Color(0xFFFCA5A5) else MaterialTheme.colorScheme.onSurface,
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
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        shape = RoundedCornerShape(8.dp),
                                        border = BorderStroke(1.dp, TitleImdbGold.copy(alpha = 0.55f)),
                                        modifier = Modifier
                                            .align(Alignment.CenterVertically)
                                            .semantics(mergeDescendants = true) {}
                                            .testTag("show_overview_rating_imdb")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Star,
                                                contentDescription = "Rating",
                                                tint = TitleImdbGold,
                                                modifier = Modifier.size(13.dp)
                                            )
                                            val votesSuffix = imdbVotesText?.let { " ($it)" }.orEmpty()
                                            Text(
                                                text = "$imdbScoreText$votesSuffix",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurface,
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
                                            testTag = "show_overview_rating_rt"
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
                                            testTag = "show_overview_rating_metacritic"
                                        )
                                    }
                                }
                            }
                        }

                        // Genres & Networks
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (card.genres.isNotEmpty()) {
                                Text(
                                    text = card.genres.joinToString(" • "),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.testTag("show_overview_genres")
                                )
                            }
                            val networks = card.networks.filter { it.isNotBlank() }.distinct()
                            if (networks.isNotEmpty()) {
                                Text(
                                    text = "Network: ${networks.joinToString(" • ")}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.testTag("show_overview_networks")
                                )
                            }
                        }

                        // Synopsis directly in Hero Bar (matching Title Detail hero format/layout)
                        Text(
                            text = fullSynopsis,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("show_overview_synopsis")
                        )
                    }

                    // Action Chips Row flush with poster bottom: Watchlist icon pill BEFORE Play Next chip
                    val overviewPlayTarget = remember(
                        onWatchNextHeat,
                        heatWatchNextEnabled,
                        onWatchNextUltra,
                        ultraWatchNextEnabled
                    ) {
                        VodAvailability.resolvePlayTarget(
                            hasHeatVod = onWatchNextHeat != null && heatWatchNextEnabled,
                            hasVodUltra = onWatchNextUltra != null && ultraWatchNextEnabled
                        )
                    }
                    UnscaledChipScope {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusGroup()
                                .testTag("show_overview_action_row")
                        ) {
                            if (onOpenWatchlists != null) {
                                val watchlistPillShape = RoundedCornerShape(18.dp)
                                Surface(
                                    onClick = onOpenWatchlists,
                                    shape = watchlistPillShape,
                                    color = if (isOnWatchlist) {
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.24f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f)
                                    },
                                    border = BorderStroke(
                                        1.dp,
                                        if (isOnWatchlist) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                                    ),
                                    modifier = Modifier
                                        .height(UiScalingConfig.HERO_ACTION_CHIP_HEIGHT_DP)
                                        .tvSelectionOutline(shape = watchlistPillShape, focusScale = 1.0f)
                                        .testTag("show_overview_watchlist_pill")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        TrakrStyleIcon(
                                            token = if (isOnWatchlist) TrakrIconToken.WATCHLIST_FILLED else TrakrIconToken.WATCHLIST,
                                            contentDescription = if (isOnWatchlist) "Manage watchlists" else "Add to watchlist",
                                            tint = if (isOnWatchlist) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = if (isOnWatchlist) "Saved" else "Watchlist",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }
                            VodPlayActionButton(
                                playTarget = overviewPlayTarget,
                                label = "Play Next",
                                height = UiScalingConfig.HERO_ACTION_CHIP_HEIGHT_DP,
                                testTag = "show_overview_play_action_button",
                                onPlay = { target ->
                                    when (target) {
                                        PlayTarget.HEAT_VOD -> onWatchNextHeat?.invoke()
                                        PlayTarget.VOD_ULTRA -> onWatchNextUltra?.invoke()
                                        PlayTarget.UNAVAILABLE -> Unit
                                    }
                                }
                            )
                            PersonalRatingChip(
                                currentScore = personalRating,
                                title = card.title,
                                onSelectRating = onSetPersonalRating,
                                compact = true,
                                testTag = "show_overview_personal_rating_chip"
                            )
                        }
                    }
                }
            }

            // Main Cast Section with Portrait Headshots (matching Movie Details)
            if (orderedMainCast.isNotEmpty()) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("show_overview_cast_section")
                ) {
                    Text(
                        text = "Main Cast",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(vertical = 2.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusGroup()
                            .testTag("show_overview_cast_row")
                    ) {
                        items(
                            items = orderedMainCast.take(18),
                            key = { "overview_main_${it.id}_${it.name}_${it.order}" }
                        ) { member ->
                            val tag = "show_overview_cast_chip_${member.name.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "_")}"
                            MovieCastPortraitCard(
                                member = member,
                                testTag = tag,
                                onClick = { onOpenPersonProfile(member.id, member.name, member.profileUrl) }
                            )
                        }
                    }
                }
            }

            // Guest Stars (if present)
            if (orderedGuestStars.isNotEmpty()) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("show_overview_guest_stars_section")
                ) {
                    Text(
                        text = "Guest Stars",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(vertical = 2.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusGroup()
                    ) {
                        items(
                            items = orderedGuestStars.take(12),
                            key = { "overview_guest_${it.id}_${it.name}_${it.order}" }
                        ) { member ->
                            val tag = "show_overview_guest_chip_${member.name.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "_")}"
                            MovieCastPortraitCard(
                                member = member,
                                testTag = tag,
                                onClick = { onOpenPersonProfile(member.id, member.name, member.profileUrl) }
                            )
                        }
                    }
                }
            }

            // TMDB Reviews (when loaded)
            val showReviews = header?.reviews.orEmpty().filter { it.content.isNotBlank() }
            if (showReviews.isNotEmpty()) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("show_overview_reviews_section")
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
                            .testTag("show_overview_reviews_row")
                    ) {
                        items(
                            items = showReviews,
                            key = { "show_overview_review_${it.id}" }
                        ) { review ->
                            MovieReviewSnippetCard(
                                review = review,
                                onClick = { setActiveSelectedReview(review) }
                            )
                        }
                    }
                }
            }
        }
    }

    activeSelectedReview?.let { review ->
        MovieReviewReaderDialog(
            review = review,
            movieTitle = card.title,
            onDismiss = { setActiveSelectedReview(null) }
        )
    }
}

@Composable
private fun ShowOverviewMetaPill(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}
