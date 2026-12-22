package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RemoveDone
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.OfflinePin
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.model.EpisodeProgress
import com.example.model.EpisodeSummary
import com.example.model.MediaType
import com.example.model.UserWatchlist
import com.example.model.VodAppTarget
import com.example.model.VodTitle
import com.example.model.WatchedRecord
import com.example.ui.MediaDetailState
import com.example.ui.components.EpisodeDetailDialog
import com.example.ui.components.RatingBadgesRow
import com.example.ui.components.RatingPickerDialog
import com.example.ui.components.WatchlistPickerDialog
import com.example.ui.components.tvFocusBorderOverlay
import com.example.ui.components.tvSelectionOutline

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MediaDetailScreen(
    detailState: MediaDetailState,
    watchlists: List<UserWatchlist>,
    watchedRecord: WatchedRecord?,
    episodeProgress: List<EpisodeProgress>,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onLaunchAutoVod: (VodTitle, Int?, Int?) -> Unit,
    onLaunchVod: (VodAppTarget, VodTitle, Int?, Int?) -> Unit,
    onPlayOnTv: (VodTitle, Int?, Int?, String?) -> Unit,
    onToggleWatched: (VodTitle, Boolean) -> Unit,
    onRateTitle: (VodTitle, Int) -> Unit,
    onAddToWatchlist: (String, VodTitle) -> Unit,
    onCreateWatchlist: (String) -> Unit,
    onToggleOfflinePin: (VodTitle) -> Unit,
    onSelectSeason: (Int) -> Unit,
    onToggleEpisodeWatched: (VodTitle, Int, Int, String, Boolean) -> Unit,
    onMarkSeasonWatched: (VodTitle, Int, List<EpisodeSummary>) -> Unit,
    onMarkSeasonUnwatched: (VodTitle, Int, List<EpisodeSummary>) -> Unit,
    modifier: Modifier = Modifier
) {
    val item = detailState.title
    if (item == null) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    var showRatingDialog by remember { mutableStateOf(false) }
    var showWatchlistDialog by remember { mutableStateOf(false) }
    var selectedEpisodeForDialog by remember { mutableStateOf<EpisodeSummary?>(null) }

    val watchedEpKeys = remember(episodeProgress, item.mediaKey) {
        episodeProgress
            .filter { it.showMediaKey == item.mediaKey && it.watched }
            .map { "${it.seasonNumber}_${it.episodeNumber}" }
            .toSet()
    }

    if (showRatingDialog) {
        RatingPickerDialog(
            title = item.title,
            currentRating = (watchedRecord?.userRating ?: 0L).toInt(),
            onSelectRating = { rating -> onRateTitle(item, rating) },
            onDismiss = { showRatingDialog = false }
        )
    }
    if (showWatchlistDialog) {
        WatchlistPickerDialog(
            title = item,
            watchlists = watchlists,
            onSelectWatchlist = { wlId -> onAddToWatchlist(wlId, item) },
            onCreateNewWatchlist = onCreateWatchlist,
            onDismiss = { showWatchlistDialog = false }
        )
    }
    selectedEpisodeForDialog?.let { ep ->
        val isEpWatched = "${ep.seasonNumber}_${ep.episodeNumber}" in watchedEpKeys
        val epVodApps = remember(item, ep) {
            ep.vodApps.ifEmpty { item.vodAppsFor(ep.seasonNumber, ep.episodeNumber, ep.airDate) }
        }
        EpisodeDetailDialog(
            showTitle = item.title,
            episode = ep,
            isWatched = isEpWatched,
            availableVodApps = epVodApps,
            onToggleWatched = {
                onToggleEpisodeWatched(item, ep.seasonNumber, ep.episodeNumber, ep.title, !isEpWatched)
            },
            onWatchNow = {
                onLaunchAutoVod(item, ep.seasonNumber, ep.episodeNumber)
            },
            onWatchHeatVod = {
                onLaunchVod(VodAppTarget.HEAT_VOD, item, ep.seasonNumber, ep.episodeNumber)
            },
            onWatchVodUltra = {
                onLaunchVod(VodAppTarget.VOD_ULTRA, item, ep.seasonNumber, ep.episodeNumber)
            },
            onPlayOnTv = {
                onPlayOnTv(item, ep.seasonNumber, ep.episodeNumber, ep.title)
            },
            onDismiss = { selectedEpisodeForDialog = null }
        )
    }

    val currentSeason = detailState.seasons.firstOrNull { it.seasonNumber == detailState.selectedSeason }
    val nextEpisode = remember(detailState.seasons, watchedEpKeys) {
        val ordered = detailState.seasons
            .filter { it.seasonNumber > 0 }
            .sortedBy { it.seasonNumber }
            .flatMap { season ->
                season.episodes
                    .filter { it.episodeNumber > 0 }
                    .distinctBy { it.episodeNumber }
                    .sortedBy { it.episodeNumber }
            }
        val availableUnwatched = ordered.filter { ep ->
            "${ep.seasonNumber}_${ep.episodeNumber}" !in watchedEpKeys &&
                !com.example.model.VodAvailabilityHelper.isFutureReleaseDate(ep.airDate)
        }
        val highestWatched = ordered
            .filter { "${it.seasonNumber}_${it.episodeNumber}" in watchedEpKeys }
            .maxWithOrNull(compareBy<com.example.model.EpisodeSummary> { it.seasonNumber }.thenBy { it.episodeNumber })
        if (highestWatched != null) {
            availableUnwatched.firstOrNull { ep ->
                ep.seasonNumber > highestWatched.seasonNumber ||
                    (ep.seasonNumber == highestWatched.seasonNumber && ep.episodeNumber > highestWatched.episodeNumber)
            }
        } else {
            availableUnwatched.firstOrNull()
        }
    }
    val canLaunchHeatVod = remember(item, nextEpisode) {
        item.isAvailableOn(
            VodAppTarget.HEAT_VOD,
            nextEpisode?.seasonNumber,
            nextEpisode?.episodeNumber,
            nextEpisode?.airDate
        )
    }
    val canLaunchVodUltra = remember(item, nextEpisode) {
        item.isAvailableOn(
            VodAppTarget.VOD_ULTRA,
            nextEpisode?.seasonNumber,
            nextEpisode?.episodeNumber,
            nextEpisode?.airDate
        )
    }
    val canLaunchAnyVod = canLaunchHeatVod || canLaunchVodUltra

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isWide = maxWidth >= 840.dp

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            item {
                // Hero Backdrop Header
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (isWide) 290.dp else 245.dp)
                ) {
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
                                Brush.verticalGradient(
                                    listOf(
                                        MaterialTheme.colorScheme.background.copy(alpha = 0.35f),
                                        MaterialTheme.colorScheme.background
                                    )
                                )
                            )
                    )

                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(12.dp)
                            .size(48.dp)
                            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                            .tvSelectionOutline(shape = RoundedCornerShape(12.dp))
                            .testTag("detail_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }

                    IconButton(
                        onClick = onRefresh,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(12.dp)
                            .size(48.dp)
                            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                            .tvSelectionOutline(shape = RoundedCornerShape(12.dp))
                            .testTag("detail_refresh_button")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh details")
                    }

                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        if (!item.posterUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = item.posterUrl,
                                contentDescription = item.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .width(if (isWide) 124.dp else 94.dp)
                                    .aspectRatio(2f / 3f)
                                    .clip(MaterialTheme.shapes.medium)
                                    .border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.medium)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = item.subtitleSummary.ifBlank { item.mediaType.label },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                RatingBadgesRow(
                                    tmdbRating = item.tmdbRating,
                                    imdbRating = item.imdbRating,
                                    rtScore = item.rtScore,
                                    compact = false,
                                    imdbId = item.imdbId,
                                    title = item.title,
                                    imdbUrl = item.imdbUrl,
                                    rtUrl = item.rtUrl,
                                    showExternalLinksWhenMissing = true
                                )
                                item.verifiedVodApps.forEach { appName ->
                                    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(6.dp)) {
                                        Text(
                                            text = appName,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (detailState.isLoading) {
                item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
            }

            // Launch & Action Controls
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (canLaunchAnyVod) {
                            Button(
                                onClick = {
                                    onLaunchAutoVod(
                                        item,
                                        nextEpisode?.seasonNumber,
                                        nextEpisode?.episodeNumber
                                    )
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                    .testTag("launch_auto_vod_button")
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    if (nextEpisode != null) {
                                        "Watch Now (S%02dE%02d)".format(nextEpisode.seasonNumber, nextEpisode.episodeNumber)
                                    } else {
                                        "Watch Now"
                                    }
                                )
                            }

                            FilledTonalButton(
                                onClick = {
                                    onPlayOnTv(
                                        item,
                                        nextEpisode?.seasonNumber,
                                        nextEpisode?.episodeNumber,
                                        nextEpisode?.title
                                    )
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                    .testTag("play_on_tv_button")
                            ) {
                                Icon(Icons.Default.Cast, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.play_on_tv))
                            }
                        } else if (!detailState.isLoading) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.testTag("vod_unavailable_badge")
                            ) {
                                Text(
                                    text = stringResource(R.string.unavailable_on_vod),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                                )
                            }
                        }

                        if (canLaunchHeatVod) {
                            OutlinedButton(
                                onClick = {
                                    onLaunchVod(
                                        VodAppTarget.HEAT_VOD,
                                        item,
                                        nextEpisode?.seasonNumber,
                                        nextEpisode?.episodeNumber
                                    )
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                    .testTag("launch_heat_vod_button")
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.watch_heat_vod))
                            }
                        }

                        if (canLaunchVodUltra) {
                            OutlinedButton(
                                onClick = {
                                    onLaunchVod(
                                        VodAppTarget.VOD_ULTRA,
                                        item,
                                        nextEpisode?.seasonNumber,
                                        nextEpisode?.episodeNumber
                                    )
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                    .testTag("launch_vod_ultra_button")
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.watch_vod_ultra))
                            }
                        }

                        val isWatched = watchedRecord?.watchedCompleted == true
                        OutlinedButton(
                            onClick = { onToggleWatched(item, !isWatched) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .tvSelectionOutline(selected = isWatched, shape = RoundedCornerShape(24.dp))
                                .testTag("toggle_watched_button")
                        ) {
                            Icon(
                                imageVector = if (isWatched) Icons.Default.CheckCircle else Icons.Outlined.CheckCircle,
                                contentDescription = null,
                                tint = if (isWatched) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (isWatched) "Watched ✓" else stringResource(R.string.mark_watched))
                        }

                        OutlinedButton(
                            onClick = { showWatchlistDialog = true },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                .testTag("add_to_watchlist_button")
                        ) {
                            Icon(Icons.Default.BookmarkAdd, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Watchlist")
                        }

                        OutlinedButton(
                            onClick = { showRatingDialog = true },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                .testTag("rate_title_button")
                        ) {
                            Icon(Icons.Default.Star, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                            Spacer(modifier = Modifier.width(6.dp))
                            val myRating = (watchedRecord?.userRating ?: 0L).toInt()
                            Text(if (myRating > 0) "Rated $myRating/10" else "Rate")
                        }

                        OutlinedButton(
                            onClick = { onToggleOfflinePin(item) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .tvSelectionOutline(selected = item.isCachedOffline, shape = RoundedCornerShape(24.dp))
                                .testTag("pin_offline_button")
                        ) {
                            Icon(
                                imageVector = if (item.isCachedOffline) Icons.Default.OfflinePin else Icons.Outlined.OfflinePin,
                                contentDescription = null,
                                tint = if (item.isCachedOffline) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (item.isCachedOffline) "Cached Offline" else "Save Offline")
                        }
                    }

                    if (!item.nextEpisodeLabel.isNullOrBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = MaterialTheme.shapes.small
                        ) {
                            Text(
                                text = "${item.nextEpisodeLabel}${item.nextAirDate?.let { " • Airs $it" }.orEmpty()}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }

                    if (item.overview.isNotBlank()) {
                        Text(
                            text = item.overview,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // TV Show Seasons & Episode Progress Tracker
            if (item.mediaType == MediaType.SHOW && detailState.seasons.isNotEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Seasons & Episode Progress", style = MaterialTheme.typography.headlineSmall)

                        if (currentSeason != null && currentSeason.episodes.isNotEmpty()) {
                            val watchedInSeason = currentSeason.episodes.count {
                                "${it.seasonNumber}_${it.episodeNumber}" in watchedEpKeys
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                TextButton(
                                    onClick = {
                                        onMarkSeasonWatched(item, currentSeason.seasonNumber, currentSeason.episodes)
                                    },
                                    modifier = Modifier
                                        .tvSelectionOutline(shape = RoundedCornerShape(20.dp))
                                        .testTag("mark_season_watched_button")
                                ) {
                                    Icon(Icons.Default.DoneAll, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Mark Season Watched")
                                }
                                if (watchedInSeason > 0) {
                                    TextButton(
                                        onClick = {
                                            onMarkSeasonUnwatched(item, currentSeason.seasonNumber, currentSeason.episodes)
                                        },
                                        modifier = Modifier
                                            .tvSelectionOutline(shape = RoundedCornerShape(20.dp))
                                            .testTag("mark_season_unwatched_button")
                                    ) {
                                        Icon(
                                            Icons.Default.RemoveDone,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = stringResource(R.string.mark_season_unwatched),
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }

                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(detailState.seasons, key = { it.seasonNumber }) { season ->
                                val isSeasonSel = season.seasonNumber == detailState.selectedSeason
                                FilterChip(
                                    selected = isSeasonSel,
                                    onClick = { onSelectSeason(season.seasonNumber) },
                                    label = { Text("S${season.seasonNumber} (${season.episodeCount})") },
                                    modifier = Modifier.tvSelectionOutline(selected = isSeasonSel, shape = RoundedCornerShape(8.dp))
                                )
                            }
                        }

                        if (detailState.episodesLoading) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    }
                }

                val eps = currentSeason?.episodes.orEmpty()
                items(eps, key = { "s${it.seasonNumber}_e${it.episodeNumber}" }) { ep ->
                    val watched = "${ep.seasonNumber}_${ep.episodeNumber}" in watchedEpKeys
                    val epVodApps = remember(item, ep) {
                        ep.vodApps.ifEmpty { item.vodAppsFor(ep.seasonNumber, ep.episodeNumber, ep.airDate) }
                    }
                    EpisodeProgressRow(
                        episode = ep,
                        availableVodApps = epVodApps,
                        isWatched = watched,
                        onOpenFullDescription = { selectedEpisodeForDialog = ep },
                        onToggle = {
                            onToggleEpisodeWatched(item, ep.seasonNumber, ep.episodeNumber, ep.title, !watched)
                        },
                        onPlayEpisode = {
                            onLaunchAutoVod(item, ep.seasonNumber, ep.episodeNumber)
                        },
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 5.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun EpisodeProgressRow(
    episode: EpisodeSummary,
    availableVodApps: List<String>,
    isWatched: Boolean,
    onOpenFullDescription: () -> Unit,
    onToggle: () -> Unit,
    onPlayEpisode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val canPlay = availableVodApps.isNotEmpty()

    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (isWatched) {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            }
        ),
        shape = MaterialTheme.shapes.medium,
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .tvFocusBorderOverlay(focused = isFocused, shape = MaterialTheme.shapes.medium)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onOpenFullDescription
            )
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (!episode.stillUrl.isNullOrBlank()) {
                AsyncImage(
                    model = episode.stillUrl,
                    contentDescription = episode.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(92.dp, 54.dp)
                        .clip(RoundedCornerShape(8.dp))
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "E%02d • %s".format(episode.episodeNumber, episode.title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val meta = buildList {
                    if (episode.airDate.isNotBlank()) add(episode.airDate)
                    if (episode.runtimeMinutes > 0) add("${episode.runtimeMinutes}m")
                    if (episode.voteAverage > 0.0) add("TMDB ${String.format("%.1f", episode.voteAverage)}")
                    if (availableVodApps.isNotEmpty()) {
                        add(availableVodApps.joinToString(" / "))
                    } else {
                        add("Not on VOD")
                    }
                }.joinToString(" · ")
                if (meta.isNotBlank()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (canPlay) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.secondary
                    )
                }
                if (episode.overview.isNotBlank()) {
                    Text(
                        text = episode.overview,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Select for full description",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f)
                    )
                }
            }
            if (canPlay) {
                IconButton(
                    onClick = onPlayEpisode,
                    modifier = Modifier
                        .size(48.dp)
                        .tvSelectionOutline(shape = CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = "Watch E%02d".format(episode.episodeNumber),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Checkbox(
                checked = isWatched,
                onCheckedChange = { onToggle() },
                modifier = Modifier.tvSelectionOutline(shape = RoundedCornerShape(6.dp))
            )
        }
    }
}
