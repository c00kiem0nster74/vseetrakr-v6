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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.repository.EpisodeCastMember
import com.example.data.repository.EpisodeDetailUiModel
import com.example.data.repository.UserReviewItem
import com.example.ui.components.tvSelectionOutline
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
    modifier: Modifier = Modifier
) {
    var showInlineTrailer by remember(detail.episodeCode) { mutableStateOf(false) }
    var showInfoHighlight by remember(detail.episodeCode) { mutableStateOf(false) }

    BackHandler(enabled = !showInlineTrailer, onBack = onClose)

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val infoChipFocusRequester = remember(detail.episodeCode) { FocusRequester() }

    // D-pad Focus Anchor: default TV D-pad focus ALWAYS lands on the [ Info ] chip
    // when opening or changing episodes (Previous/Next/Selection).
    LaunchedEffect(detail.episodeCode, detail.seasonNumber, detail.episodeNumber) {
        showInlineTrailer = false
        listState.scrollToItem(0)
        runCatching { infoChipFocusRequester.requestFocus() }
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
            .testTag("episode_detail_overlay")
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .testTag("episode_detail_lazy_list"),
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Top bar (padded end = 160.dp so top-right Clock/Date overlay never overlaps)
            item(key = "top_bar") {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 160.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusGroup(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        IconButton(
                            onClick = onClose,
                            modifier = Modifier
                                .size(48.dp)
                                .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                .testTag("episode_detail_back_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to show")
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = detail.episodeCode,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = detail.title.ifBlank { "Episode ${detail.episodeNumber}" },
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (detail.showTitle.isNotBlank()) {
                                Text(
                                    text = detail.showTitle,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // Age Rating Badge + TV Parental Content Descriptors (AL, AS, BN, GL, GV, MV, N, RP, SC)
                    if (detail.contentRating.isNotBlank() || tvDescriptors.isNotEmpty()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(start = 60.dp)
                        ) {
                            if (detail.contentRating.isNotBlank()) {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                                    modifier = Modifier
                                        .semantics(mergeDescendants = true) {}
                                        .testTag("episode_content_rating_badge")
                                ) {
                                    Text(
                                        text = detail.contentRating,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                            if (tvDescriptors.isNotEmpty()) {
                                TvParentalDescriptorsStrip(descriptors = tvDescriptors)
                            }
                        }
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
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(
                            modifier = Modifier
                                .width(270.dp)
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.surface),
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
                                    modifier = Modifier.size(44.dp)
                                )
                            }
                            if (detail.isWatched) {
                                Surface(
                                    color = Color(0xFF10B981).copy(alpha = 0.92f),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.CheckCircle,
                                            contentDescription = "Watched",
                                            tint = Color.White,
                                            modifier = Modifier.size(14.dp)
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

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = detail.overview.ifBlank {
                                    if (detail.isLoading) "Loading full episode overview from TMDB…"
                                    else "No episode overview available."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )

                            // Detail Action Row: [ Info ] FIRST (default D-pad focus anchor),
                            // followed by Watch on Heat VOD / VOD Ultra, Previous/Next Episode, Watched, Trailer
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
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
                                    border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.8f)),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .focusRequester(infoChipFocusRequester)
                                        .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                        .testTag("episode_detail_info_chip")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Info,
                                        contentDescription = "Episode info",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text("Info", fontWeight = FontWeight.Bold)
                                }

                                // 2. Watch on Heat VOD (Episodes use "Watch on...")
                                if (canLaunchHeatVod) {
                                    Button(
                                        onClick = onLaunchHeatVod,
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                            .testTag("episode_detail_play_heat_vod")
                                    ) {
                                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Watch on Heat VOD")
                                    }
                                }

                                // 3. Watch on VOD Ultra (Episodes use "Watch on...")
                                if (canLaunchVodUltra) {
                                    Button(
                                        onClick = onLaunchVodUltra,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.secondary,
                                            contentColor = MaterialTheme.colorScheme.onSecondary
                                        ),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                            .testTag("episode_detail_play_vod_ultra")
                                    ) {
                                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Watch on VOD Ultra")
                                    }
                                }

                                // 4. [ Previous Episode ] navigation button
                                OutlinedButton(
                                    onClick = onPreviousEpisode,
                                    enabled = detail.hasPreviousEpisode,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                        .testTag("episode_prev_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                        contentDescription = "Previous Episode",
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = if (detail.previousEpisodeCode.isNotBlank()) {
                                            "Previous Episode (${detail.previousEpisodeCode})"
                                        } else {
                                            "Previous Episode"
                                        }
                                    )
                                }

                                // 5. [ Next Episode ] navigation button
                                OutlinedButton(
                                    onClick = onNextEpisode,
                                    enabled = detail.hasNextEpisode,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                        .testTag("episode_next_button")
                                ) {
                                    Text(
                                        text = if (detail.nextEpisodeCode.isNotBlank()) {
                                            "Next Episode (${detail.nextEpisodeCode})"
                                        } else {
                                            "Next Episode"
                                        }
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                        contentDescription = "Next Episode",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }

                                // 6. Mark Watched toggle
                                OutlinedButton(
                                    onClick = onToggleWatched,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                        .testTag("episode_detail_toggle_watched")
                                ) {
                                    Icon(
                                        imageVector = if (detail.isWatched) Icons.Filled.CheckCircle else Icons.Outlined.CheckCircle,
                                        contentDescription = null,
                                        tint = if (detail.isWatched) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (detail.isWatched) "Mark Unwatched" else "Mark Watched")
                                }

                                // 7. Inline Trailer button (when trailer key available)
                                if (detail.trailerKey.isNotBlank()) {
                                    OutlinedButton(
                                        onClick = { showInlineTrailer = !showInlineTrailer },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                            .testTag("episode_detail_trailer_button")
                                    ) {
                                        Icon(Icons.Default.PlayCircleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(if (showInlineTrailer) "Hide Trailer" else "Trailer")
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
                                        text = "IMDb",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = EpisodeImdbGold
                                    )
                                }
                                val voteSuffix = detail.imdbVotes.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
                                Text(
                                    text = if (detail.imdbRating.isNotBlank()) {
                                        "IMDb ${detail.imdbRating}$voteSuffix"
                                    } else {
                                        "IMDb rating unavailable"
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
                                    text = "Rotten Tomatoes & Critics",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = EpisodeRtRed
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (detail.rottenTomatoes.isNotBlank()) {
                                        Surface(
                                            color = EpisodeRtRed.copy(alpha = 0.16f),
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Text(
                                                text = "RT ${detail.rottenTomatoes}",
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold,
                                                color = EpisodeRtRed,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                            )
                                        }
                                    } else {
                                        Text(
                                            text = "Tomatometer: N/A",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (detail.metascore.isNotBlank()) {
                                        Surface(
                                            color = EpisodeMetaGreen.copy(alpha = 0.16f),
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Text(
                                                text = "Metascore ${detail.metascore}",
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold,
                                                color = EpisodeMetaGreen,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                            )
                                        }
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

            // Section 3: Air & Watch Dates / Broadcast Details
            item(key = "section_dates") {
                EpisodeSectionCard(
                    title = "Air & Watch Dates",
                    icon = Icons.Default.CalendarMonth,
                    modifier = Modifier.testTag("episode_watch_progress_card")
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (detail.originalAirDate.isNotBlank()) {
                            EpisodeInfoPill("Original Air Date: ${detail.originalAirDate}")
                        }
                        if (detail.runtimeMinutes > 0) {
                            EpisodeInfoPill("Runtime: ${detail.runtimeMinutes} min")
                        }
                        EpisodeInfoPill(
                            if (detail.lastWatchedDate.isNotBlank()) {
                                "Last Watched: ${detail.lastWatchedDate}"
                            } else if (detail.isWatched) {
                                "Status: Watched"
                            } else {
                                "Last Watched: Never"
                            }
                        )
                        if (detail.director.isNotBlank()) {
                            EpisodeInfoPill("Directed by: ${detail.director}")
                        }
                        if (detail.writer.isNotBlank()) {
                            EpisodeInfoPill("Written by: ${detail.writer}")
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Completion: ${detail.percentComplete}%",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = if (detail.isWatched) "Watched" else "Unwatched",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (detail.isWatched) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    LinearProgressIndicator(
                        progress = { detail.progressFraction.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                    )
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
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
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
