package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Hd
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.model.EpisodeSummary
import com.example.model.ExternalMediaLinks
import com.example.model.MediaType
import com.example.model.MovieGenreCatalog
import com.example.model.SearchFilter
import com.example.model.SortOption
import com.example.model.UserWatchlist
import com.example.model.VodAppTarget
import com.example.model.VodAvailabilityHelper
import com.example.model.VodTitle
import com.example.ui.TraktPairingUi
import java.text.SimpleDateFormat
import java.util.Locale

fun formatShortIsoDate(raw: String): String {
    val clean = raw.trim().take(10)
    if (clean.length < 10) return raw.trim()
    return try {
        val parsed = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(clean) ?: return clean
        SimpleDateFormat("MMM d, yyyy", Locale.US).format(parsed)
    } catch (_: Exception) {
        clean
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MediaPosterCard(
    item: VodTitle,
    isWatched: Boolean,
    userRating: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badgeNote: String? = null,
    onLongClick: (() -> Unit)? = null,
    onDismiss: (() -> Unit)? = null,
    removeMode: Boolean = false
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val focusYellow = tvFocusYellow()
    val borderColor by animateColorAsState(
        targetValue = when {
            isFocused -> focusYellow
            removeMode -> MaterialTheme.colorScheme.error.copy(alpha = 0.75f)
            else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
        },
        animationSpec = tween(durationMillis = 110),
        label = "posterBorder"
    )

    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        border = BorderStroke(if (isFocused) 3.dp else if (removeMode) 2.dp else 1.dp, borderColor),
        modifier = modifier
            .clip(MaterialTheme.shapes.medium)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = if (removeMode && onDismiss != null) onDismiss else onClick,
                onLongClick = onLongClick
            )
            .testTag("media_card_${item.mediaKey}")
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(2f / 3f)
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
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                        MaterialTheme.colorScheme.surface
                                    )
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (item.mediaType == MediaType.SHOW) Icons.Default.Tv else Icons.Default.Movie,
                            contentDescription = item.title,
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                            modifier = Modifier.size(44.dp)
                        )
                    }
                }

                // Top-left TMDB / IMDb / RT / 4K badges
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (item.imdbRating > 0.0) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.92f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "IMDb ${String.format("%.1f", item.imdbRating)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 3.dp)
                            )
                        }
                    } else if (item.tmdbRating > 0.0) {
                        Surface(
                            color = MaterialTheme.colorScheme.background.copy(alpha = 0.85f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "TMDB ${String.format("%.1f", item.tmdbRating)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 3.dp)
                            )
                        }
                    }
                    if (item.rtScore > 0) {
                        Surface(
                            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.92f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "RT ${item.rtScore}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 3.dp)
                            )
                        }
                    }
                    if (item.qualityBadges.any { it.contains("4K", true) }) {
                        Surface(
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.9f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "4K",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 3.dp)
                            )
                        }
                    }
                }

                // Top-right quick-add watchlist / watched / offline pins
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (onDismiss != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.92f),
                            shape = CircleShape,
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .focusProperties { canFocus = false }
                                .clickable(onClick = onDismiss)
                                .testTag("dismiss_card_${item.mediaKey}")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Remove ${item.title}",
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                    if (onLongClick != null && !removeMode) {
                        Surface(
                            color = MaterialTheme.colorScheme.background.copy(alpha = 0.82f),
                            shape = CircleShape,
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .focusProperties { canFocus = false }
                                .clickable(onClick = onLongClick)
                                .testTag("quick_add_watchlist_${item.mediaKey}")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.BookmarkAdd,
                                    contentDescription = "Add ${item.title} to watchlist",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                    if (item.isCachedOffline) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.92f),
                            shape = CircleShape
                        ) {
                            Icon(
                                imageVector = Icons.Default.OfflinePin,
                                contentDescription = "Cached offline",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .padding(4.dp)
                                    .size(14.dp)
                            )
                        }
                    }
                    if (isWatched) {
                        Surface(
                            color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.92f),
                            shape = CircleShape
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = "Watched",
                                tint = MaterialTheme.colorScheme.onTertiary,
                                modifier = Modifier
                                    .padding(4.dp)
                                    .size(14.dp)
                            )
                        }
                    }
                }

                // Bottom gradient + VOD source chips
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, MaterialTheme.colorScheme.background.copy(alpha = 0.92f))
                            )
                        )
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val apps = item.vodApps.take(2)
                        apps.forEach { appName ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f),
                                shape = RoundedCornerShape(4.dp)
                            ) {
                                Text(
                                    text = if (appName.contains("Ultra", true)) "ULTRA" else "HEAT",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                )
                            }
                        }
                        if (removeMode) {
                            Surface(
                                color = MaterialTheme.colorScheme.error,
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = "Select to Remove",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onError,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        } else if (userRating > 0) {
                            Spacer(modifier = Modifier.weight(1f))
                            Text(
                                text = "You: $userRating★",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                }
            }

            Column(modifier = Modifier.padding(10.dp)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = badgeNote ?: item.subtitleSummary.ifBlank { item.mediaType.label },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (item.tmdbRating > 0.0 || item.imdbRating > 0.0 || item.rtScore > 0 || item.title.isNotBlank()) {
                    Spacer(modifier = Modifier.height(5.dp))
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
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RatingBadgesRow(
    tmdbRating: Double,
    imdbRating: Double,
    rtScore: Int,
    compact: Boolean = false,
    imdbId: String = "",
    title: String = "",
    imdbUrl: String? = null,
    rtUrl: String? = null,
    showExternalLinksWhenMissing: Boolean = false,
    focusableLinks: Boolean = true,
    modifier: Modifier = Modifier
) {
    val uriHandler = LocalUriHandler.current
    val resolvedImdbUrl = remember(imdbUrl, imdbId, title) {
        imdbUrl?.takeIf { it.startsWith("http") } ?: ExternalMediaLinks.buildImdbUrl(imdbId, title)
    }
    val resolvedRtUrl = remember(rtUrl, title) {
        rtUrl?.takeIf { it.startsWith("http") } ?: ExternalMediaLinks.buildRottenTomatoesUrl(title)
    }

    val showImdb = imdbRating > 0.0 || (showExternalLinksWhenMissing && resolvedImdbUrl != null)
    val showRt = rtScore > 0 || (showExternalLinksWhenMissing && resolvedRtUrl != null)

    if (tmdbRating <= 0.0 && !showImdb && !showRt) return

    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (tmdbRating > 0.0) {
            Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(6.dp)) {
                Text(
                    text = "TMDB ${String.format("%.1f", tmdbRating)}",
                    style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = if (compact) 5.dp else 8.dp, vertical = if (compact) 2.dp else 4.dp)
                )
            }
        }
        if (showImdb) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = RoundedCornerShape(6.dp),
                modifier = if (resolvedImdbUrl != null) {
                    Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .then(
                            if (focusableLinks) {
                                Modifier.tvSelectionOutline(shape = RoundedCornerShape(6.dp))
                            } else {
                                Modifier.focusProperties { canFocus = false }
                            }
                        )
                        .clickable {
                            runCatching { uriHandler.openUri(resolvedImdbUrl) }
                        }
                        .testTag("imdb_link_badge")
                } else {
                    Modifier
                }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier.padding(
                        horizontal = if (compact) 5.dp else 8.dp,
                        vertical = if (compact) 2.dp else 4.dp
                    )
                ) {
                    Text(
                        text = if (imdbRating > 0.0) "IMDb ${String.format("%.1f", imdbRating)}" else "IMDb",
                        style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    if (resolvedImdbUrl != null) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = "Open IMDb",
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(if (compact) 10.dp else 13.dp)
                        )
                    }
                }
            }
        }
        if (showRt) {
            Surface(
                color = MaterialTheme.colorScheme.tertiaryContainer,
                shape = RoundedCornerShape(6.dp),
                modifier = if (resolvedRtUrl != null) {
                    Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .then(
                            if (focusableLinks) {
                                Modifier.tvSelectionOutline(shape = RoundedCornerShape(6.dp))
                            } else {
                                Modifier.focusProperties { canFocus = false }
                            }
                        )
                        .clickable {
                            runCatching { uriHandler.openUri(resolvedRtUrl) }
                        }
                        .testTag("rt_link_badge")
                } else {
                    Modifier
                }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier.padding(
                        horizontal = if (compact) 5.dp else 8.dp,
                        vertical = if (compact) 2.dp else 4.dp
                    )
                ) {
                    Text(
                        text = if (rtScore > 0) "RT $rtScore%" else "RT",
                        style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                    if (resolvedRtUrl != null) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = "Open Rotten Tomatoes",
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(if (compact) 10.dp else 13.dp)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EpisodeDetailDialog(
    showTitle: String,
    episode: EpisodeSummary,
    isWatched: Boolean,
    onToggleWatched: () -> Unit,
    onWatchNow: () -> Unit,
    onDismiss: () -> Unit,
    lastWatchedDate: String = "",
    availableVodApps: List<String> = episode.vodApps,
    onWatchHeatVod: (() -> Unit)? = null,
    onWatchVodUltra: (() -> Unit)? = null,
    onRemoveFromUpNext: (() -> Unit)? = null,
    onPlayOnTv: (() -> Unit)? = null
) {
    val isFutureAirDate = VodAvailabilityHelper.isFutureReleaseDate(episode.airDate)
    val verifiedApps = remember(availableVodApps, isFutureAirDate) {
        if (isFutureAirDate && availableVodApps.isEmpty()) emptyList()
        else VodAvailabilityHelper.normalizeApps(availableVodApps)
    }
    val canLaunchHeatVod = verifiedApps.any { it.equals(VodAppTarget.HEAT_VOD.displayName, ignoreCase = true) }
    val canLaunchVodUltra = verifiedApps.any { it.equals(VodAppTarget.VOD_ULTRA.displayName, ignoreCase = true) }
    val canLaunchAny = canLaunchHeatVod || canLaunchVodUltra

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "$showTitle • S%02dE%02d".format(episode.seasonNumber, episode.episodeNumber),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = episode.title,
                    style = MaterialTheme.typography.titleLarge
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (!episode.stillUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = episode.stillUrl,
                        contentDescription = episode.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(10.dp))
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (episode.airDate.isNotBlank()) {
                        Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(6.dp)) {
                            Text(
                                text = if (isFutureAirDate) "Airs ${formatShortIsoDate(episode.airDate)}" else "Aired ${formatShortIsoDate(episode.airDate)}",
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                    if (lastWatchedDate.isNotBlank()) {
                        Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(6.dp)) {
                            Text(
                                text = "Last watched ${formatShortIsoDate(lastWatchedDate)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                    if (episode.runtimeMinutes > 0) {
                        Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(6.dp)) {
                            Text(
                                text = "${episode.runtimeMinutes}m",
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                    if (episode.voteAverage > 0.0) {
                        Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(6.dp)) {
                            Text(
                                text = "TMDB ${String.format("%.1f", episode.voteAverage)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                    if (verifiedApps.isNotEmpty()) {
                        verifiedApps.forEach { appName ->
                            Surface(color = MaterialTheme.colorScheme.tertiaryContainer, shape = RoundedCornerShape(6.dp)) {
                                Text(
                                    text = appName,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    } else {
                        Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(6.dp)) {
                            Text(
                                text = "Not yet on Heat VOD / VOD Ultra",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
                Text(
                    text = episode.overview.ifBlank { "No episode synopsis is available from TMDB/Trakt yet." },
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                OutlinedButton(
                    onClick = onToggleWatched,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                ) {
                    Icon(
                        imageVector = if (isWatched) Icons.Default.CheckCircle else Icons.Outlined.CheckCircle,
                        contentDescription = null
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (isWatched) "Watched ✓ (Tap to Unmark)" else "Mark Episode Watched")
                }
                if (canLaunchHeatVod && onWatchHeatVod != null) {
                    OutlinedButton(
                        onClick = {
                            onWatchHeatVod()
                            onDismiss()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                            .testTag("episode_watch_heat_vod_button")
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Watch on Heat VOD")
                    }
                }
                if (canLaunchVodUltra && onWatchVodUltra != null) {
                    OutlinedButton(
                        onClick = {
                            onWatchVodUltra()
                            onDismiss()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                            .testTag("episode_watch_vod_ultra_button")
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Watch on VOD Ultra")
                    }
                }
                if (canLaunchAny && onPlayOnTv != null) {
                    OutlinedButton(
                        onClick = {
                            onPlayOnTv()
                            onDismiss()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                            .testTag("episode_play_on_tv_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Cast,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Play on TV")
                    }
                }
                if (onRemoveFromUpNext != null) {
                    OutlinedButton(
                        onClick = {
                            onRemoveFromUpNext()
                            onDismiss()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Remove from Up Next", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            if (canLaunchAny) {
                Button(
                    onClick = {
                        onWatchNow()
                        onDismiss()
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                        .testTag("episode_watch_now_button")
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Watch Now")
                }
            } else {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .tvSelectionOutline(shape = RoundedCornerShape(20.dp))
                ) {
                    Text("Close")
                }
            }
        },
        dismissButton = {
            if (canLaunchAny) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .tvSelectionOutline(shape = RoundedCornerShape(20.dp))
                ) { Text("Close") }
            }
        }
    )
}

@Composable
fun OfflineStatusPill(
    isOnline: Boolean,
    pendingSyncCount: Int,
    modifier: Modifier = Modifier
) {
    if (isOnline && pendingSyncCount == 0) return
    val bgColor = if (!isOnline) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.primaryContainer
    }
    val contentColor = if (!isOnline) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onPrimaryContainer
    }
    Surface(
        color = bgColor,
        shape = RoundedCornerShape(999.dp),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (!isOnline) Icons.Default.CloudOff else Icons.Default.CloudSync,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = when {
                    !isOnline && pendingSyncCount > 0 -> "Offline • $pendingSyncCount queued"
                    !isOnline -> "Offline Cache Active"
                    else -> "Syncing $pendingSyncCount…"
                },
                style = MaterialTheme.typography.labelMedium,
                color = contentColor
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FilterSortDialog(
    currentFilter: SearchFilter,
    availableGenres: List<String>,
    onApply: (SearchFilter) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
    lockedMediaType: MediaType? = null
) {
    var draft by remember(currentFilter, lockedMediaType) {
        mutableStateOf(
            if (lockedMediaType != null) currentFilter.copy(mediaType = lockedMediaType) else currentFilter
        )
    }
    var expandedGroups by remember {
        mutableStateOf(
            MovieGenreCatalog.groups
                .filter { g -> g.subGenres.any { it.name in currentFilter.selectedSubGenres } }
                .map { it.name }
                .toSet()
        )
    }
    val contentRatings = listOf("G", "PG", "PG-13", "R", "TV-Y7", "TV-PG", "TV-14", "TV-MA")
    val eras = listOf(
        "All Years" to (null to null),
        "2020s" to (2020 to 2030),
        "2010s" to (2010 to 2019),
        "2000s" to (2000 to 2009),
        "Classic (<2000)" to (1920 to 1999)
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.FilterList, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Filter & Sort Catalog", style = MaterialTheme.typography.titleLarge)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text("Sort By", style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SortOption.entries.forEach { sort ->
                        val isSel = draft.sortOption == sort
                        FilterChip(
                            selected = isSel,
                            onClick = { draft = draft.copy(sortOption = sort) },
                            label = { Text(sort.label) },
                            modifier = Modifier.tvSelectionOutline(selected = isSel, shape = RoundedCornerShape(8.dp))
                        )
                    }
                }

                Text("Media Type & Quality", style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (lockedMediaType == null) {
                        val effectiveType = draft.mediaType ?: MediaType.SHOW
                        FilterChip(
                            selected = effectiveType == MediaType.SHOW,
                            onClick = { draft = draft.copy(mediaType = MediaType.SHOW, selectedSubGenres = emptySet()) },
                            label = { Text("Shows") },
                            modifier = Modifier.tvSelectionOutline(selected = effectiveType == MediaType.SHOW, shape = RoundedCornerShape(8.dp))
                        )
                        FilterChip(
                            selected = effectiveType == MediaType.MOVIE,
                            onClick = { draft = draft.copy(mediaType = MediaType.MOVIE) },
                            label = { Text("Movies") },
                            modifier = Modifier.tvSelectionOutline(selected = effectiveType == MediaType.MOVIE, shape = RoundedCornerShape(8.dp))
                        )
                    } else {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = if (lockedMediaType == MediaType.SHOW) "Shows Only" else "Movies Only",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            )
                        }
                    }
                    FilterChip(
                        selected = draft.only4k,
                        onClick = { draft = draft.copy(only4k = !draft.only4k) },
                        leadingIcon = { Icon(Icons.Default.Hd, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("4K UHD") },
                        modifier = Modifier
                            .tvSelectionOutline(selected = draft.only4k, shape = RoundedCornerShape(8.dp))
                            .testTag("filter_4k_uhd_chip")
                    )
                }

                Text("Release Year / Air Date", style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    eras.forEach { (label, range) ->
                        val selected = draft.yearFrom == range.first && draft.yearTo == range.second
                        FilterChip(
                            selected = selected,
                            onClick = { draft = draft.copy(yearFrom = range.first, yearTo = range.second) },
                            label = { Text(label) },
                            modifier = Modifier.tvSelectionOutline(selected = selected, shape = RoundedCornerShape(8.dp))
                        )
                    }
                }

                Text("Content Rating", style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    contentRatings.forEach { rating ->
                        val selected = draft.contentRating == rating
                        FilterChip(
                            selected = selected,
                            onClick = { draft = draft.copy(contentRating = if (selected) null else rating) },
                            label = { Text(rating) },
                            modifier = Modifier.tvSelectionOutline(selected = selected, shape = RoundedCornerShape(8.dp))
                        )
                    }
                }

                // Alphabetical Genres & Sub-Genres (A-Z)
                val isShowGenreMode = (lockedMediaType ?: draft.mediaType ?: MediaType.SHOW) == MediaType.SHOW
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isShowGenreMode) "Show Genres (A–Z)" else "Movie Genres & Sub-Genres (A–Z)",
                            style = MaterialTheme.typography.titleMedium
                        )
                        val totalSel = draft.selectedGenres.size + draft.selectedSubGenres.size
                        if (totalSel > 0) {
                            Text(
                                text = "$totalSel active",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    if (isShowGenreMode) {
                        val tvGenres = remember(availableGenres) {
                            availableGenres.sortedBy { it.lowercase() }
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            tvGenres.take(20).forEach { genre ->
                                val selected = genre in draft.selectedGenres
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        val next = draft.selectedGenres.toMutableSet()
                                        if (selected) next.remove(genre) else next.add(genre)
                                        draft = draft.copy(selectedGenres = next)
                                    },
                                    label = { Text(genre) },
                                    modifier = Modifier.tvSelectionOutline(selected = selected, shape = RoundedCornerShape(8.dp))
                                )
                            }
                        }
                    } else {
                        Text(
                            text = "Tap a genre or expand for alphabetical sub-genres (queries TMDB Discover).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        MovieGenreCatalog.groups.forEach { group ->
                            val isGroupSelected = group.name in draft.selectedGenres
                            val selectedSubsCount = group.subGenres.count { it.name in draft.selectedSubGenres }
                            val isExpanded = group.name in expandedGroups

                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        FilterChip(
                                            selected = isGroupSelected,
                                            onClick = {
                                                val next = draft.selectedGenres.toMutableSet()
                                                if (isGroupSelected) next.remove(group.name) else next.add(group.name)
                                                draft = draft.copy(selectedGenres = next)
                                            },
                                            label = {
                                                Text(
                                                    if (selectedSubsCount > 0) "${group.name} (+$selectedSubsCount)" else group.name
                                                )
                                            },
                                            modifier = Modifier
                                                .tvSelectionOutline(selected = isGroupSelected, shape = RoundedCornerShape(8.dp))
                                                .testTag("genre_group_${group.name.lowercase()}")
                                        )
                                        TextButton(
                                            onClick = {
                                                expandedGroups = if (isExpanded) {
                                                    expandedGroups - group.name
                                                } else {
                                                    expandedGroups + group.name
                                                }
                                            },
                                            modifier = Modifier
                                                .tvSelectionOutline(shape = RoundedCornerShape(20.dp))
                                                .testTag("expand_genre_${group.name.lowercase()}")
                                        ) {
                                            Text("${group.subGenres.size} sub-genres", style = MaterialTheme.typography.labelMedium)
                                            Spacer(modifier = Modifier.width(2.dp))
                                            Icon(
                                                imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                                contentDescription = if (isExpanded) "Collapse ${group.name}" else "Expand ${group.name}",
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                    if (isExpanded) {
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp),
                                            modifier = Modifier.padding(top = 4.dp, bottom = 4.dp)
                                        ) {
                                            group.subGenres.forEach { sub ->
                                                val subSel = sub.name in draft.selectedSubGenres
                                                FilterChip(
                                                    selected = subSel,
                                                    onClick = {
                                                        val next = draft.selectedSubGenres.toMutableSet()
                                                        if (subSel) next.remove(sub.name) else next.add(sub.name)
                                                        draft = draft.copy(selectedSubGenres = next)
                                                    },
                                                    label = { Text(sub.name, style = MaterialTheme.typography.labelMedium) },
                                                    modifier = Modifier.tvSelectionOutline(selected = subSel, shape = RoundedCornerShape(8.dp))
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
        },
        confirmButton = {
            Button(
                onClick = {
                    onApply(draft)
                    onDismiss()
                },
                modifier = Modifier
                    .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                    .testTag("apply_filters_button")
            ) {
                Text("Apply")
            }
        },
        dismissButton = {
            Row {
                TextButton(
                    onClick = {
                        onReset()
                        onDismiss()
                    },
                    modifier = Modifier.tvSelectionOutline(shape = RoundedCornerShape(20.dp))
                ) {
                    Text("Reset")
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.tvSelectionOutline(shape = RoundedCornerShape(20.dp))
                ) {
                    Text("Cancel")
                }
            }
        }
    )
}

@Composable
fun RatingPickerDialog(
    title: String,
    currentRating: Int,
    onSelectRating: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    var selected by remember(currentRating) { mutableIntStateOf(currentRating.coerceIn(1, 10)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rate $title", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "$selected / 10",
                    style = MaterialTheme.typography.displaySmall,
                    color = MaterialTheme.colorScheme.secondary
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    (1..5).forEach { star ->
                        IconButton(
                            onClick = { selected = star },
                            modifier = Modifier.tvSelectionOutline(selected = star == selected, shape = CircleShape)
                        ) {
                            Icon(
                                imageVector = if (star <= selected) Icons.Default.Star else Icons.Outlined.StarBorder,
                                contentDescription = "Rate $star",
                                tint = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    (6..10).forEach { star ->
                        IconButton(
                            onClick = { selected = star },
                            modifier = Modifier.tvSelectionOutline(selected = star == selected, shape = CircleShape)
                        ) {
                            Icon(
                                imageVector = if (star <= selected) Icons.Default.Star else Icons.Outlined.StarBorder,
                                contentDescription = "Rate $star",
                                tint = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSelectRating(selected)
                    onDismiss()
                },
                modifier = Modifier.tvSelectionOutline(shape = RoundedCornerShape(24.dp))
            ) {
                Text("Save Rating")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.tvSelectionOutline(shape = RoundedCornerShape(20.dp))
            ) { Text("Cancel") }
        }
    )
}

@Composable
fun WatchlistPickerDialog(
    title: VodTitle,
    watchlists: List<UserWatchlist>,
    onSelectWatchlist: (String) -> Unit,
    onCreateNewWatchlist: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var showCreate by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Save '${title.title}' to Watchlist", maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                watchlists.forEach { wl ->
                    OutlinedButton(
                        onClick = {
                            onSelectWatchlist(wl.id)
                            onDismiss()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                    ) {
                        Text("${wl.name} (${wl.itemCount})", modifier = Modifier.weight(1f))
                    }
                }
                if (showCreate) {
                    androidx.compose.material3.OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text("New Watchlist Name") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .tvSelectionOutline(shape = MaterialTheme.shapes.small)
                    )
                    Button(
                        onClick = {
                            if (newName.isNotBlank()) {
                                onCreateNewWatchlist(newName.trim())
                                showCreate = false
                                newName = ""
                                onDismiss()
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                    ) {
                        Text("Create & Save")
                    }
                } else {
                    TextButton(
                        onClick = { showCreate = true },
                        modifier = Modifier.tvSelectionOutline(shape = RoundedCornerShape(20.dp))
                    ) {
                        Text("+ Create New Watchlist")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.tvSelectionOutline(shape = RoundedCornerShape(20.dp))
            ) { Text("Done") }
        }
    )
}

@Composable
fun TraktPairingDialog(
    pairing: TraktPairingUi,
    onCancel: () -> Unit
) {
    if (!pairing.isPairing && pairing.statusMessage == null) return
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("Pair Trakt VIP Account", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                pairing.qrBitmap?.let { bmp ->
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Scan QR code with your phone to pair Trakt",
                        modifier = Modifier
                            .size(190.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White)
                            .padding(8.dp)
                    )
                }
                if (!pairing.userCode.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = pairing.userCode,
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                        )
                    }
                }
                Text(
                    text = pairing.statusMessage ?: "Waiting for authorization…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onCancel) { Text("Close") }
        }
    )
}
