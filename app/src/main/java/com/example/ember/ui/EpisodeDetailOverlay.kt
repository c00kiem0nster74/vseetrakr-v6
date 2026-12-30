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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.RateReview
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.repository.EpisodeCastMember
import com.example.data.repository.EpisodeDetailUiModel
import com.example.data.repository.MetadataRepository
import com.example.data.repository.UserReviewItem
import com.example.data.repository.WatchProgressRepository
import com.example.ember.PlayTarget
import com.example.ember.VodAvailability
import com.example.ui.components.TvBackButton
import com.example.ui.components.VodPlayActionButton
import com.example.ui.components.safeRequestFocusAfterFrame
import com.example.ui.components.tvSelectionOutline
import com.example.ui.theme.FutureReleaseDateGold
import kotlinx.coroutines.launch

private val EpisodeImdbGold = Color(0xFFF59E0B)
private val EpisodeRtRed = Color(0xFFFB7185)
private val EpisodeMetaGreen = Color(0xFF34D399)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EpisodeDetailOverlay(
    detail: EpisodeDetailUiModel,
    canLaunchHeatVod: Boolean,
    canLaunchVodUltra: Boolean,
    onClose: () -> Unit,
    onLaunchHeatVod: () -> Unit,
    onLaunchVodUltra: () -> Unit,
    onToggleWatched: () -> Unit,
    onOpenPersonProfile: (EpisodeCastMember) -> Unit = {},
    onPreviousEpisode: () -> Unit = {},
    onNextEpisode: () -> Unit = {},
    onPlayTrailer: (String) -> Unit = {},
    onBlockedUnreleased: (() -> Unit)? = null,
    showGenres: List<String> = emptyList(),
    modifier: Modifier = Modifier
) {
    var showInlineTrailer by remember(detail.episodeCode) { mutableStateOf(false) }
    var showInfoHighlight by remember(detail.episodeCode) { mutableStateOf(false) }

    BackHandler(enabled = !showInlineTrailer, onBack = onClose)

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val backFocusRequester = remember(detail.episodeCode) { FocusRequester() }
    val infoChipFocusRequester = remember(detail.episodeCode) { FocusRequester() }
    val isEpisodeUnreleased = remember(detail.originalAirDate) {
        WatchProgressRepository.isFutureReleaseDate(detail.originalAirDate)
    }
    val formattedRuntime = remember(detail.runtimeMinutes) {
        MetadataRepository.formatRuntimeHrMin(detail.runtimeMinutes)
    }

    // D-pad Focus Anchor: default TV D-pad focus ALWAYS lands on the [ Info ] chip
    // when opening or changing episodes (Previous/Next/Selection).
    LaunchedEffect(detail.episodeCode, detail.seasonNumber, detail.episodeNumber) {
        showInlineTrailer = false
        listState.scrollToItem(0)
        infoChipFocusRequester.safeRequestFocusAfterFrame()
    }
    LaunchedEffect(showInlineTrailer) {
        if (!showInlineTrailer) {
            infoChipFocusRequester.safeRequestFocusAfterFrame()
        }
    }

    // Main-First Cast sorted strictly by billing order ascending (0..N); crew completely excluded
    val mainCastList = remember(detail.cast) {
        detail.cast
            .filter { !it.isCrew && !it.isGuestStar && it.name.isNotBlank() }
            .sortedWith(compareBy<EpisodeCastMember> { it.order }.thenBy { it.id })
            .distinctBy { "${it.id}_${it.name}" }
    }
    // Separate Guest Stars row (excluding crew)
    val guestStarsList = remember(detail.guestStars) {
        detail.guestStars
            .filter { !it.isCrew && it.name.isNotBlank() }
            .sortedWith(compareBy<EpisodeCastMember> { it.order }.thenBy { it.id })
            .distinctBy { "${it.id}_${it.name}" }
    }

    val tvDescriptors = remember(detail.tvContentDescriptors, detail.contentRating) {
        TvContentDescriptor.parseDescriptors(
            rawCodes = detail.tvContentDescriptors,
            ratingString = detail.contentRating
        )
    }

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = modifier
            .fillMaxSize()
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type == KeyEventType.KeyDown && !showInlineTrailer) {
                    when (keyEvent.key) {
                        Key.MediaNext, Key.ChannelUp -> {
                            onNextEpisode()
                            true
                        }
                        Key.MediaPrevious, Key.ChannelDown -> {
                            onPreviousEpisode()
                            true
                        }
                        else -> false
                    }
                } else {
                    false
                }
            }
            .testTag("episode_detail_overlay")
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .testTag("episode_detail_lazy_list"),
            contentPadding = PaddingValues(
                start = 24.dp,
                end = 24.dp,
                top = com.example.ui.theme.TrakrStyle.TopBarTopPadding,
                bottom = 36.dp
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Top bar vertically centered with GlobalClockOverlay (top=12.dp, height=38.dp)
            item(key = "top_bar") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(com.example.ui.theme.TrakrStyle.TopBarHeight)
                        .tvTopBarClockSafeArea()
                        .focusGroup()
                        .testTag("episode_detail_header_title_row"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TvBackButton(
                        onClick = onClose,
                        contentDescription = "Back to show",
                        testTag = "episode_detail_back_button",
                        focusRequester = backFocusRequester
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = detail.episodeCode,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                    Text(
                        text = detail.title.ifBlank { "Episode ${detail.episodeNumber}" },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .testTag("episode_detail_header_title")
                    )
                    if (detail.showTitle.isNotBlank()) {
                        Text(
                            text = "• ${detail.showTitle}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (detail.isLoading) {
                item(key = "loading_bar") {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                    )
                }
            }

            // Section 1: Episode Overview & Actions
            item(key = "section_overview") {
                EpisodeSectionCard(
                    title = "Episode Overview",
                    modifier = Modifier.testTag("episode_section_overview")
                ) {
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
                                .testTag("episode_detail_poster"),
                            contentAlignment = Alignment.Center
                        ) {
                            if (!detail.stillUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = detail.stillUrl,
                                    contentDescription = detail.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Tv,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(40.dp)
                                )
                            }
                            if (detail.isWatched) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(6.dp)
                                ) {
                                    UnscaledChipScope {
                                        Surface(
                                            color = Color(0xFF10B981).copy(alpha = 0.92f),
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.CheckCircle,
                                                    contentDescription = "Watched",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(13.dp)
                                                )
                                                Text(
                                                    text = "Watched",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color.White
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = UiScalingConfig.HERO_POSTER_HEIGHT_DP),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                // Episode Metadata aligned flush with the top of the poster (above genres & description)
                                UnscaledChipScope {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("episode_detail_header_meta_row")
                                    ) {
                                        var addedEpMeta = false
                                        if (detail.originalAirDate.isNotBlank()) {
                                            Box(modifier = Modifier.align(Alignment.CenterVertically)) {
                                                MetaBadge(
                                                    text = detail.originalAirDate,
                                                    textColor = if (isEpisodeUnreleased) FutureReleaseDateGold else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    testTag = "episode_detail_header_air_date"
                                                )
                                            }
                                            addedEpMeta = true
                                        }
                                        if (addedEpMeta) Box(Modifier.align(Alignment.CenterVertically)) { HeaderPipeDivider() }
                                        Box(modifier = Modifier.align(Alignment.CenterVertically)) {
                                            MetaBadge(
                                                text = formattedRuntime,
                                                testTag = "episode_detail_header_runtime"
                                            )
                                        }
                                        addedEpMeta = true
                                        if (detail.contentRating.isNotBlank()) {
                                            Box(Modifier.align(Alignment.CenterVertically)) { HeaderPipeDivider() }
                                            Box(modifier = Modifier.align(Alignment.CenterVertically)) {
                                                MetaBadge(
                                                    text = detail.contentRating,
                                                    textColor = MaterialTheme.colorScheme.onSurface,
                                                    testTag = "episode_content_rating_badge"
                                                )
                                            }
                                        }
                                        if (tvDescriptors.isNotEmpty()) {
                                            Box(Modifier.align(Alignment.CenterVertically)) { HeaderPipeDivider() }
                                            Box(modifier = Modifier.align(Alignment.CenterVertically)) {
                                                TvParentalDescriptorsStrip(descriptors = tvDescriptors)
                                            }
                                        }
                                        if (detail.imdbRating.isNotBlank()) {
                                            Box(Modifier.align(Alignment.CenterVertically)) { HeaderPipeDivider() }
                                            val voteSuffix = detail.imdbVotes.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
                                            Surface(
                                                color = MaterialTheme.colorScheme.surfaceVariant,
                                                shape = RoundedCornerShape(8.dp),
                                                border = BorderStroke(1.dp, EpisodeImdbGold.copy(alpha = 0.5f)),
                                                modifier = Modifier
                                                    .align(Alignment.CenterVertically)
                                                    .semantics(mergeDescendants = true) {}
                                                    .testTag("episode_detail_hero_rating")
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Star,
                                                        contentDescription = "Rating",
                                                        tint = EpisodeImdbGold,
                                                        modifier = Modifier.size(13.dp)
                                                    )
                                                    Text(
                                                        text = "${detail.imdbRating}$voteSuffix",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        maxLines = 1,
                                                        softWrap = false
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                // Genres shifted cleanly below episode metadata
                                if (showGenres.isNotEmpty()) {
                                    Text(
                                        text = showGenres.joinToString(" • "),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.testTag("episode_detail_genres")
                                    )
                                }

                                // Description shifted cleanly below genres
                                Text(
                                    text = detail.overview.ifBlank {
                                        if (detail.isLoading) "Loading full episode overview from TMDB…"
                                        else "No episode overview available."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 4,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.testTag("episode_detail_description")
                                )
                            }

                            // Compact Detail Action Row flush with bottom edge of 192dp hero poster
                            val actionChipHeight = UiScalingConfig.HERO_ACTION_CHIP_HEIGHT_DP
                            val actionChipShape = RoundedCornerShape(18.dp)
                            val actionChipPadding = PaddingValues(horizontal = 11.dp, vertical = 4.dp)
                            UnscaledChipScope {
                                CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier
                                            .focusGroup()
                                            .testTag("episode_detail_action_row")
                                    ) {
                                        // 1. [ Info ] chip FIRST (default TV D-pad focus anchor)
                                        OutlinedButton(
                                            onClick = {
                                                showInfoHighlight = !showInfoHighlight
                                                scope.launch { listState.animateScrollToItem(1) }
                                            },
                                            shape = actionChipShape,
                                            contentPadding = actionChipPadding,
                                            border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.8f)),
                                            modifier = Modifier
                                                .height(actionChipHeight)
                                                .focusRequester(infoChipFocusRequester)
                                                .tvSelectionOutline(shape = actionChipShape, focusScale = 1.0f)
                                                .testTag("episode_detail_info_chip")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Info,
                                                contentDescription = "Episode info",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(Modifier.width(5.dp))
                                            Text("Info", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                        }

                                        // 2. Single resolved Play action (Heat -> Ultra -> UNAVAILABLE)
                                        val episodePlayTarget = remember(canLaunchHeatVod, canLaunchVodUltra) {
                                            VodAvailability.resolvePlayTarget(
                                                hasHeatVod = canLaunchHeatVod,
                                                hasVodUltra = canLaunchVodUltra
                                            )
                                        }
                                        VodPlayActionButton(
                                            playTarget = episodePlayTarget,
                                            label = "Play",
                                            height = actionChipHeight,
                                            testTag = "episode_detail_play_action_button",
                                            onPlay = { target ->
                                                when (target) {
                                                    PlayTarget.HEAT_VOD -> onLaunchHeatVod()
                                                    PlayTarget.VOD_ULTRA -> onLaunchVodUltra()
                                                    PlayTarget.UNAVAILABLE -> Unit
                                                }
                                            }
                                        )

                                        // 4. [ Previous Episode ] navigation button
                                        OutlinedButton(
                                            onClick = onPreviousEpisode,
                                            enabled = detail.hasPreviousEpisode,
                                            shape = actionChipShape,
                                            contentPadding = actionChipPadding,
                                            modifier = Modifier
                                                .height(actionChipHeight)
                                                .tvSelectionOutline(shape = actionChipShape, focusScale = 1.0f)
                                                .testTag("episode_prev_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                                contentDescription = "Previous Episode",
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(Modifier.width(3.dp))
                                            Text(
                                                text = if (detail.previousEpisodeCode.isNotBlank()) {
                                                    "Previous Episode (${detail.previousEpisodeCode})"
                                                } else {
                                                    "Previous Episode"
                                                },
                                                style = MaterialTheme.typography.labelMedium
                                            )
                                        }

                                        // 5. [ Next Episode ] navigation button
                                        OutlinedButton(
                                            onClick = onNextEpisode,
                                            enabled = detail.hasNextEpisode,
                                            shape = actionChipShape,
                                            contentPadding = actionChipPadding,
                                            modifier = Modifier
                                                .height(actionChipHeight)
                                                .tvSelectionOutline(shape = actionChipShape, focusScale = 1.0f)
                                                .testTag("episode_next_button")
                                        ) {
                                            Text(
                                                text = if (detail.nextEpisodeCode.isNotBlank()) {
                                                    "Next Episode (${detail.nextEpisodeCode})"
                                                } else {
                                                    "Next Episode"
                                                },
                                                style = MaterialTheme.typography.labelMedium
                                            )
                                            Spacer(Modifier.width(3.dp))
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                                contentDescription = "Next Episode",
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }

                                        // 6. Mark Watched toggle (guarded against unreleased episodes)
                                        val blockEpisodeWatched = isEpisodeUnreleased && !detail.isWatched
                                        OutlinedButton(
                                            onClick = {
                                                if (blockEpisodeWatched) {
                                                    onBlockedUnreleased?.invoke()
                                                } else {
                                                    onToggleWatched()
                                                }
                                            },
                                            shape = actionChipShape,
                                            contentPadding = actionChipPadding,
                                            colors = ButtonDefaults.outlinedButtonColors(
                                                contentColor = if (blockEpisodeWatched) {
                                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                                                } else {
                                                    MaterialTheme.colorScheme.onSurface
                                                }
                                            ),
                                            modifier = Modifier
                                                .height(actionChipHeight)
                                                .tvSelectionOutline(shape = actionChipShape, focusScale = 1.0f)
                                                .testTag("episode_detail_toggle_watched")
                                        ) {
                                            Icon(
                                                imageVector = if (detail.isWatched) Icons.Filled.CheckCircle else Icons.Outlined.CheckCircle,
                                                contentDescription = null,
                                                tint = when {
                                                    detail.isWatched -> MaterialTheme.colorScheme.tertiary
                                                    blockEpisodeWatched -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                                                    else -> MaterialTheme.colorScheme.onSurface
                                                },
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(Modifier.width(5.dp))
                                            Text(
                                                text = when {
                                                    detail.isWatched -> "Watched"
                                                    blockEpisodeWatched -> "Not released yet"
                                                    else -> "Mark Watched"
                                                },
                                                style = MaterialTheme.typography.labelMedium
                                            )
                                        }

                                        // 7. Inline Trailer button (when trailer key available)
                                        if (detail.trailerKey.isNotBlank()) {
                                            OutlinedButton(
                                                onClick = { showInlineTrailer = !showInlineTrailer },
                                                shape = actionChipShape,
                                                contentPadding = actionChipPadding,
                                                modifier = Modifier
                                                    .height(actionChipHeight)
                                                    .tvSelectionOutline(shape = actionChipShape, focusScale = 1.0f)
                                                    .testTag("episode_detail_trailer_button")
                                            ) {
                                                Icon(Icons.Default.PlayCircleOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(5.dp))
                                                Text(
                                                    text = if (showInlineTrailer) "Hide Trailer" else "Trailer",
                                                    style = MaterialTheme.typography.labelMedium
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            if (showInlineTrailer && detail.trailerKey.isNotBlank()) {
                                EmbeddedInlineTrailerPlayer(
                                    title = "${detail.showTitle} ${detail.episodeCode}",
                                    youtubeKey = detail.trailerKey,
                                    backdropUrl = detail.stillUrl,
                                    onClose = { showInlineTrailer = false },
                                    onOpenExternalYouTube = onPlayTrailer
                                )
                            }
                        }
                    }
                }
            }

            // Section 2: Ratings & Reception (IMDb + Rotten Tomatoes / Critics Subsections)
            item(key = "section_ratings") {
                EpisodeSectionCard(
                    title = "Ratings & Reception",
                    modifier = Modifier.testTag("episode_section_ratings")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        // IMDb Subsection
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, EpisodeImdbGold.copy(alpha = 0.4f)),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("episode_subsection_imdb")
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Star,
                                        contentDescription = "IMDb rating",
                                        tint = EpisodeImdbGold,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "Audience Score",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = EpisodeImdbGold
                                    )
                                }
                                val voteSuffix = detail.imdbVotes.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
                                Text(
                                    text = if (detail.imdbRating.isNotBlank()) {
                                        "${detail.imdbRating}$voteSuffix"
                                    } else {
                                        "Rating unavailable"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    if (detail.tmdbRating.isNotBlank()) {
                                        EpisodeInfoPill("TMDB ${detail.tmdbRating}")
                                    }
                                    if (detail.episodeImdbId.isNotBlank()) {
                                        EpisodeInfoPill(detail.episodeImdbId)
                                    }
                                }
                            }
                        }

                        // Rotten Tomatoes & Critics Subsection
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, EpisodeRtRed.copy(alpha = 0.4f)),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("episode_subsection_rotten_tomatoes")
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Critics Ratings",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (detail.rottenTomatoes.isNotBlank()) {
                                        RottenTomatoesBadge(
                                            scoreText = detail.rottenTomatoes,
                                            testTag = "episode_detail_rating_rt"
                                        )
                                    } else {
                                        Text(
                                            text = "Tomatometer: N/A",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (detail.metascore.isNotBlank()) {
                                        MetacriticBadge(
                                            scoreText = detail.metascore,
                                            testTag = "episode_detail_rating_metacritic"
                                        )
                                    }
                                }
                                if (detail.rottenTomatoesConsensus.isNotBlank()) {
                                    Text(
                                        text = detail.rottenTomatoesConsensus,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (detail.awards.isNotBlank()) {
                                    Text(
                                        text = "Awards: ${detail.awards}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Section 3: Air & Watch Dates / Broadcast Details (using shared CompactWatchProgressCard)
            item(key = "section_dates") {
                val safeFraction = if (detail.isWatched) 1f else detail.progressFraction.coerceIn(0f, 1f)
                val safePercent = if (detail.isWatched) 100 else detail.percentComplete.coerceIn(0, 100)
                val elapsedMinutes = if (detail.runtimeMinutes > 0) {
                    (detail.runtimeMinutes * safeFraction).toInt().coerceIn(0, detail.runtimeMinutes)
                } else {
                    0
                }
                val elapsedLabel = MetadataRepository.formatRuntimeHrMin(elapsedMinutes, allowZero = true)
                val totalLabel = MetadataRepository.formatRuntimeHrMin(detail.runtimeMinutes)
                EpisodeSectionCard(
                    title = "Air & Watch Dates",
                    icon = Icons.Default.CalendarMonth,
                    modifier = Modifier.testTag("episode_watch_progress_card")
                ) {
                    CompactWatchProgressCard(
                        progressPercent = safePercent,
                        progressFraction = safeFraction,
                        elapsedLabel = elapsedLabel,
                        totalRuntimeLabel = totalLabel,
                        originalAirText = detail.originalAirDate.ifBlank { "—" },
                        lastWatchedText = detail.lastWatchedDate.ifBlank { "Never" },
                        isShow = false,
                        progressLabelTestTag = "episode_watch_progress_label",
                        elapsedTestTag = "episode_watch_elapsed_time",
                        totalTestTag = "episode_watch_total_time"
                    )
                    val extraPills = buildList {
                        if (detail.runtimeMinutes > 0) add("Runtime: ${MetadataRepository.formatRuntimeHrMin(detail.runtimeMinutes)}")
                        if (detail.director.isNotBlank()) add("Directed by: ${detail.director}")
                        if (detail.writer.isNotBlank()) add("Written by: ${detail.writer}")
                    }
                    if (extraPills.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            extraPills.forEach { pill ->
                                EpisodeInfoPill(pill)
                            }
                        }
                    }
                }
            }

            // Section 4: Main-First Cast (billing order ascending, zero crew) + separate Guest Stars row
            if (mainCastList.isNotEmpty() || guestStarsList.isNotEmpty()) {
                item(key = "section_cast_crew") {
                    EpisodeSectionCard(
                        title = "Cast",
                        subtitle = "Billed in order • Select any cast member for profile & filmography",
                        icon = Icons.Default.Groups,
                        modifier = Modifier.testTag("episode_section_cast_crew")
                    ) {
                        if (mainCastList.isNotEmpty()) {
                            Text(
                                text = "Main Cast",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusGroup()
                                    .testTag("episode_main_cast_row")
                            ) {
                                mainCastList.forEach { person ->
                                    ClickablePersonChip(
                                        person = person,
                                        onClick = { onOpenPersonProfile(person) }
                                    )
                                }
                            }
                        }

                        if (guestStarsList.isNotEmpty()) {
                            if (mainCastList.isNotEmpty()) Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Guest Stars",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusGroup()
                                    .testTag("episode_guest_stars_row")
                            ) {
                                guestStarsList.forEach { person ->
                                    ClickablePersonChip(
                                        person = person,
                                        onClick = { onOpenPersonProfile(person) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Section 5: Viewer & Critic Reviews
            if (detail.reviews.isNotEmpty()) {
                item(key = "reviews_header") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.testTag("episode_section_reviews")
                    ) {
                        Icon(
                            imageVector = Icons.Default.RateReview,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Reviews (${detail.reviews.size})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }
                }
                items(detail.reviews, key = { it.id }) { review ->
                    ReviewCard(review)
                }
            }
        }
    }
}

@Composable
private fun EpisodeSectionCard(
    title: String,
    subtitle: String? = null,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            content()
        }
    }
}

@Composable
private fun EpisodeInfoPill(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(7.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun ClickablePersonChip(
    person: EpisodeCastMember,
    onClick: () -> Unit
) {
    val safeTag = remember(person.id, person.name) {
        "episode_person_chip_${person.id}_${person.name.lowercase().replace(Regex("[^a-z0-9]+"), "_")}"
    }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
        modifier = Modifier
            .heightIn(min = 52.dp)
            .tvSelectionOutline(shape = RoundedCornerShape(12.dp))
            .testTag(safeTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                if (!person.profileUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = person.profileUrl,
                        contentDescription = person.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Person,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = person.name,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val roleText = when {
                    person.isGuestStar && person.character.isNotBlank() -> "${person.character} • Guest Star"
                    person.roleLabel.isNotBlank() -> person.roleLabel
                    else -> ""
                }
                if (roleText.isNotBlank()) {
                    Text(
                        text = roleText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun ReviewCard(review: UserReviewItem) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = review.author,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (review.rating.isNotBlank()) {
                        Text(
                            text = "★ ${review.rating}",
                            style = MaterialTheme.typography.labelMedium,
                            color = EpisodeImdbGold,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (review.createdAt.isNotBlank()) {
                        Text(
                            text = review.createdAt,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            Text(
                text = review.content,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
