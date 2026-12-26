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
import com.example.ui.components.TvBackButton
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
    val runtimeText = header?.runtime?.takeIf { it.isNotBlank() }
        ?: card.runtime?.takeIf { it > 0 }?.let { "$it min" }

    val fullSynopsis = detail?.overview?.takeIf { it.isNotBlank() }
        ?: detail?.blurb?.takeIf { it.isNotBlank() }
        ?: "No show overview available yet."

    val orderedGuestStars = remember(header?.guestStars) {
        header?.guestStars.orEmpty()
            .filter { !it.isCrew && it.name.isNotBlank() }
            .sortedWith(compareBy<EpisodeCastMember> { it.order }.thenBy { it.id })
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
                .padding(horizontal = 24.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Top Bar: Back + Show Title + Ratings (clear of top-right clock)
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
                    contentDescription = "Back to show details",
                    testTag = "show_overview_back_button",
                    focusRequester = backFocusRequester
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = card.title,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("show_overview_title")
                    )
                    Text(
                        text = "Show Overview",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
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
                        // Metadata & Visual Rating Badges (exempt from global scaling)
                        UnscaledChipScope {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (!yearText.isNullOrBlank()) {
                                    ShowOverviewMetaPill(text = yearText)
                                }
                                if (!ratedText.isNullOrBlank()) {
                                    ShowOverviewMetaPill(text = ratedText)
                                }
                                if (tvDescriptors.isNotEmpty()) {
                                    TvParentalDescriptorsStrip(descriptors = tvDescriptors)
                                }
                                if (seasonCount > 0) {
                                    ShowOverviewMetaPill(text = "$seasonCount ${if (seasonCount == 1) "Season" else "Seasons"}")
                                }
                                if (episodeCount > 0) {
                                    ShowOverviewMetaPill(text = "$episodeCount Episodes")
                                }
                                if (!runtimeText.isNullOrBlank()) {
                                    ShowOverviewMetaPill(text = runtimeText)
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
                                    val isCanceled = overviewShowStatus == "CANCELED"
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
                                }
                                if (!imdbScoreText.isNullOrBlank()) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        shape = RoundedCornerShape(6.dp),
                                        border = BorderStroke(1.dp, TitleImdbGold.copy(alpha = 0.55f)),
                                        modifier = Modifier.testTag("show_overview_rating_imdb")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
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
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }
                                if (!rtText.isNullOrBlank()) {
                                    RottenTomatoesBadge(
                                        scoreText = rtText,
                                        testTag = "show_overview_rating_rt"
                                    )
                                }
                                if (!metascoreText.isNullOrBlank()) {
                                    MetacriticBadge(
                                        scoreText = metascoreText,
                                        testTag = "show_overview_rating_metacritic"
                                    )
                                }
                            }
                        }

                        // Genres & Networks
                        if (card.genres.isNotEmpty()) {
                            Text(
                                text = card.genres.joinToString(" • "),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.testTag("show_overview_genres")
                            )
                        }
                        val networks = card.networks.filter { it.isNotBlank() }.distinct()
                        if (networks.isNotEmpty()) {
                            Text(
                                text = "Network: ${networks.joinToString(" • ")}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("show_overview_networks")
                            )
                        }
                    }

                    // Series-Level Launch Controls (Watch Next on Heat / Ultra) + Personal Rating Chip
                    UnscaledChipScope {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusGroup()
                        ) {
                            if (onWatchNextHeat != null) {
                                Button(
                                    onClick = onWatchNextHeat,
                                    enabled = heatWatchNextEnabled,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary
                                    ),
                                    shape = TrakrStyle.PillShape,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .height(UiScalingConfig.HERO_ACTION_CHIP_HEIGHT_DP)
                                        .tvSelectionOutline(shape = TrakrStyle.PillShape, focusScale = 1.0f)
                                        .testTag("show_overview_watch_heat_vod_button")
                                ) {
                                    TrakrStyleIcon(
                                        token = TrakrIconToken.PLAY,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        text = "Watch Next on Heat",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                            if (onWatchNextUltra != null) {
                                Button(
                                    onClick = onWatchNextUltra,
                                    enabled = ultraWatchNextEnabled,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.secondary,
                                        contentColor = MaterialTheme.colorScheme.onSecondary
                                    ),
                                    shape = TrakrStyle.PillShape,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .height(UiScalingConfig.HERO_ACTION_CHIP_HEIGHT_DP)
                                        .tvSelectionOutline(shape = TrakrStyle.PillShape, focusScale = 1.0f)
                                        .testTag("show_overview_watch_vod_ultra_button")
                                ) {
                                    TrakrStyleIcon(
                                        token = TrakrIconToken.PLAY,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        text = "Watch Next on Ultra",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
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

            // Full Synopsis Card (below hero bar so hero action chips align flush with 192dp poster bottom)
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Synopsis",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = fullSynopsis,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag("show_overview_synopsis")
                    )
                }
            }

            // Main Cast Section (clickable cast profile chips moved here from Detail-Shows hero)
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
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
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
                            TitleCastChip(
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
                            TitleCastChip(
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
        shape = RoundedCornerShape(6.dp),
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
