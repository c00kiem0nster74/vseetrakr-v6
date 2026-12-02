package com.example.ui.screens

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.model.EpisodeSummary
import com.example.model.MediaType
import com.example.model.UpNextItem
import com.example.model.UpNextViewMode
import com.example.model.VodAppTarget
import com.example.model.VodTitle
import com.example.model.WatchedRecord
import com.example.ui.components.EpisodeDetailDialog
import com.example.ui.components.RatingBadgesRow
import com.example.ui.components.formatShortIsoDate
import com.example.ui.components.tvFocusBorderOverlay
import com.example.ui.components.tvSelectionOutline

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UpNextHistoryScreen(
    activeProfileId: String,
    traktUpNext: List<UpNextItem>,
    watchedHistory: List<WatchedRecord>,
    pinnedOfflineTitles: List<VodTitle>,
    isTraktConnected: Boolean,
    viewMode: UpNextViewMode,
    onChangeViewMode: (UpNextViewMode) -> Unit,
    onRefreshUpNext: () -> Unit,
    onDismissUpNext: (String, String) -> Unit,
    onOpenDetail: (VodTitle) -> Unit,
    onLaunchAutoVod: (VodTitle, Int?, Int?) -> Unit,
    onLaunchVod: (VodAppTarget, VodTitle, Int?, Int?) -> Unit,
    onPlayOnTv: (VodTitle, Int?, Int?, String?) -> Unit,
    onToggleEpisodeWatched: (VodTitle, Int, Int, String, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Up Next", "History & Ratings", "Offline Saved")
    var selectedEpisodeForDialog by remember { mutableStateOf<UpNextItem?>(null) }
    var removeUpNextMode by remember { mutableStateOf(false) }

    selectedEpisodeForDialog?.let { up ->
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
            onDismiss = { selectedEpisodeForDialog = null }
        )
    }

    val profileHistory = remember(watchedHistory, activeProfileId) {
        watchedHistory.filter { it.profileId == activeProfileId }
    }
    val inProgressShows = remember(profileHistory) {
        profileHistory.filter { MediaType.fromRaw(it.mediaType) == MediaType.SHOW && !it.watchedCompleted }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val posterColumns = when {
            maxWidth >= 1000.dp -> 4
            maxWidth >= 680.dp -> 3
            else -> 2
        }

        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Progress & Up Next", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        text = if (isTraktConnected) "Trakt VIP & Cloud Sync Active" else "Cloud & Offline Progress",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onRefreshUpNext,
                    modifier = Modifier
                        .size(48.dp)
                        .tvSelectionOutline(shape = CircleShape)
                        .testTag("upnext_refresh_button")
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh Up Next")
                }
            }

            Row(
                modifier = Modifier.padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                tabs.forEachIndexed { idx, label ->
                    val isTabSel = selectedTab == idx
                    FilterChip(
                        selected = isTabSel,
                        onClick = { selectedTab = idx },
                        label = { Text(label) },
                        modifier = Modifier.tvSelectionOutline(selected = isTabSel, shape = RoundedCornerShape(8.dp))
                    )
                }
            }

            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                when (selectedTab) {
                    0 -> {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    UpNextViewMode.entries.forEach { mode ->
                                        val icon = when (mode) {
                                            UpNextViewMode.POSTERS -> Icons.Default.GridView
                                            UpNextViewMode.LIST -> Icons.AutoMirrored.Filled.ViewList
                                            UpNextViewMode.BOTH -> Icons.Default.ViewAgenda
                                        }
                                        val isModeSel = viewMode == mode
                                        FilterChip(
                                            selected = isModeSel,
                                            onClick = { onChangeViewMode(mode) },
                                            leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                            label = { Text(mode.label) },
                                            modifier = Modifier
                                                .tvSelectionOutline(selected = isModeSel, shape = RoundedCornerShape(8.dp))
                                                .testTag("upnext_mode_${mode.key.lowercase()}")
                                        )
                                    }
                                    if (traktUpNext.isNotEmpty()) {
                                        FilterChip(
                                            selected = removeUpNextMode,
                                            onClick = { removeUpNextMode = !removeUpNextMode },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = Icons.Default.Close,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            },
                                            label = { Text(if (removeUpNextMode) "Done Removing" else "Remove Items") },
                                            modifier = Modifier
                                                .tvSelectionOutline(selected = removeUpNextMode, shape = RoundedCornerShape(8.dp))
                                                .testTag("upnext_toggle_remove_mode")
                                        )
                                    }
                                }
                                if (removeUpNextMode) {
                                    Text(
                                        text = "Select any Up Next show below to remove it from your queue.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }

                        if (traktUpNext.isNotEmpty()) {
                            if (viewMode == UpNextViewMode.POSTERS) {
                                item {
                                    Text("Up Next Posters", style = MaterialTheme.typography.titleLarge)
                                }
                                val rows = traktUpNext.chunked(posterColumns)
                                items(rows, key = { chunk -> "poster_row_${chunk.first().showMediaKey}" }) { chunk ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        chunk.forEach { up ->
                                            val vod = up.toVodTitle()
                                            UpNextPosterCard(
                                                item = up,
                                                removeMode = removeUpNextMode,
                                                onOpenDetail = { onOpenDetail(vod) },
                                                onOpenEpisodeDesc = { selectedEpisodeForDialog = up },
                                                onWatchNow = { onLaunchAutoVod(vod, up.seasonNumber, up.episodeNumber) },
                                                onRemove = { onDismissUpNext(up.showMediaKey, up.title) },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        repeat(posterColumns - chunk.size) {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                }
                            } else if (viewMode == UpNextViewMode.BOTH) {
                                item {
                                    Text("Up Next Posters", style = MaterialTheme.typography.titleLarge)
                                }
                                item {
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        items(traktUpNext, key = { "both_poster_${it.showMediaKey}" }) { up ->
                                            val vod = up.toVodTitle()
                                            UpNextPosterCard(
                                                item = up,
                                                removeMode = removeUpNextMode,
                                                onOpenDetail = { onOpenDetail(vod) },
                                                onOpenEpisodeDesc = { selectedEpisodeForDialog = up },
                                                onWatchNow = { onLaunchAutoVod(vod, up.seasonNumber, up.episodeNumber) },
                                                onRemove = { onDismissUpNext(up.showMediaKey, up.title) },
                                                modifier = Modifier.width(184.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            if (viewMode == UpNextViewMode.LIST || viewMode == UpNextViewMode.BOTH) {
                                item {
                                    Text("Up Next Queue", style = MaterialTheme.typography.titleLarge)
                                }
                                items(traktUpNext, key = { "list_${it.showMediaKey}" }) { up ->
                                    val vod = up.toVodTitle()
                                    UpNextListCard(
                                        item = up,
                                        removeMode = removeUpNextMode,
                                        onOpenDetail = { onOpenDetail(vod) },
                                        onOpenEpisodeDesc = { selectedEpisodeForDialog = up },
                                        onWatchNow = { onLaunchAutoVod(vod, up.seasonNumber, up.episodeNumber) },
                                        onRemove = { onDismissUpNext(up.showMediaKey, up.title) }
                                    )
                                }
                            }
                        }

                        if (inProgressShows.isNotEmpty()) {
                            item {
                                Text("Show Completion", style = MaterialTheme.typography.titleLarge)
                            }
                            items(inProgressShows, key = { "prog_${it.id}" }) { rec ->
                                val vod = rec.toVodTitle()
                                val progInteraction = remember { MutableInteractionSource() }
                                val isProgFocused by progInteraction.collectIsFocusedAsState()
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                                    shape = MaterialTheme.shapes.medium,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(MaterialTheme.shapes.medium)
                                        .tvFocusBorderOverlay(focused = isProgFocused, shape = MaterialTheme.shapes.medium)
                                        .clickable(
                                            interactionSource = progInteraction,
                                            indication = LocalIndication.current
                                        ) { onOpenDetail(vod) }
                                ) {
                                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(rec.title, style = MaterialTheme.typography.titleMedium)
                                                val lastEp = if (rec.lastSeason > 0) "Last watched S%02dE%02d".format(rec.lastSeason, rec.lastEpisode) else "Started"
                                                Text(lastEp, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            Text("${rec.progressPercent}%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                        }
                                        LinearProgressIndicator(
                                            progress = { (rec.progressPercent / 100f).coerceIn(0f, 1f) },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }
                            }
                        }

                        if (traktUpNext.isEmpty() && inProgressShows.isEmpty()) {
                            item {
                                Text(
                                    text = "Start watching a show or connect Trakt VIP in Profiles to track upcoming episodes.",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    1 -> {
                        if (profileHistory.isEmpty()) {
                            item {
                                Text(
                                    text = "No watched movies or rated shows yet.",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            items(profileHistory, key = { "hist_${it.id}" }) { rec ->
                                val vod = rec.toVodTitle()
                                val histInteraction = remember { MutableInteractionSource() }
                                val isHistFocused by histInteraction.collectIsFocusedAsState()
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                                    shape = MaterialTheme.shapes.medium,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(MaterialTheme.shapes.medium)
                                        .tvFocusBorderOverlay(focused = isHistFocused, shape = MaterialTheme.shapes.medium)
                                        .clickable(
                                            interactionSource = histInteraction,
                                            indication = LocalIndication.current
                                        ) { onOpenDetail(vod) }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        if (!rec.posterUrl.isNullOrBlank()) {
                                            AsyncImage(
                                                model = rec.posterUrl,
                                                contentDescription = rec.title,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .size(50.dp, 72.dp)
                                                    .clip(RoundedCornerShape(8.dp))
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(rec.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(
                                                text = "${MediaType.fromRaw(rec.mediaType).label} • ${rec.progressPercent}%",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (rec.userRating > 0) {
                                            Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(6.dp)) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Icon(Icons.Default.Star, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(14.dp))
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text("${rec.userRating}/10", style = MaterialTheme.typography.labelMedium)
                                                }
                                            }
                                        }
                                        if (rec.watchedCompleted) {
                                            Icon(Icons.Default.CheckCircle, contentDescription = "Watched", tint = MaterialTheme.colorScheme.tertiary)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    2 -> {
                        if (pinnedOfflineTitles.isEmpty()) {
                            item {
                                Text(
                                    text = "Pin titles or tap Travel Pack in a Watchlist to cache metadata and episodes for offline viewing.",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            items(pinnedOfflineTitles, key = { "off_${it.mediaKey}" }) { vod ->
                                val offInteraction = remember { MutableInteractionSource() }
                                val isOffFocused by offInteraction.collectIsFocusedAsState()
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                                    shape = MaterialTheme.shapes.medium,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(MaterialTheme.shapes.medium)
                                        .tvFocusBorderOverlay(focused = isOffFocused, shape = MaterialTheme.shapes.medium)
                                        .clickable(
                                            interactionSource = offInteraction,
                                            indication = LocalIndication.current
                                        ) { onOpenDetail(vod) }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Icon(Icons.Default.OfflinePin, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text(vod.title, style = MaterialTheme.typography.titleMedium)
                                            Text(vod.subtitleSummary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            RatingBadgesRow(
                                                tmdbRating = vod.tmdbRating,
                                                imdbRating = vod.imdbRating,
                                                rtScore = vod.rtScore,
                                                compact = true,
                                                imdbId = vod.imdbId,
                                                title = vod.title,
                                                imdbUrl = vod.imdbUrl,
                                                rtUrl = vod.rtUrl,
                                                showExternalLinksWhenMissing = true,
                                                focusableLinks = false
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
    }
}

@Composable
private fun UpNextPosterCard(
    item: UpNextItem,
    removeMode: Boolean,
    onOpenDetail: () -> Unit,
    onOpenEpisodeDesc: () -> Unit,
    onWatchNow: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = MaterialTheme.shapes.medium,
        modifier = modifier
            .clip(MaterialTheme.shapes.medium)
            .tvFocusBorderOverlay(focused = isFocused, shape = MaterialTheme.shapes.medium)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = if (removeMode) onRemove else onOpenDetail
            )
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
                    Icon(
                        imageVector = Icons.Default.Tv,
                        contentDescription = item.title,
                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                        modifier = Modifier
                            .size(44.dp)
                            .align(Alignment.Center)
                    )
                }

                // Top-left unwatched released episodes count badge
                Surface(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.92f),
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                ) {
                    Text(
                        text = "${item.unwatchedReleasedCount} released",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                    )
                }

                // Top-right SxxExx badge + touch remove badge
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.background.copy(alpha = 0.85f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = item.codeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                        )
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.92f),
                        shape = CircleShape,
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .focusProperties { canFocus = false }
                            .clickable(onClick = onRemove)
                            .testTag("remove_upnext_poster_${item.showMediaKey}")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Remove ${item.title} from Up Next",
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }

                // Bottom quick Play or Remove Mode overlay
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, MaterialTheme.colorScheme.background.copy(alpha = 0.9f))
                            )
                        )
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = if (removeMode) Arrangement.Center else Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (removeMode) {
                            Surface(
                                color = MaterialTheme.colorScheme.error,
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = "Select to Remove",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onError,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        } else {
                            IconButton(
                                onClick = onWatchNow,
                                modifier = Modifier
                                    .size(40.dp)
                                    .focusProperties { canFocus = false }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = "Watch ${item.codeLabel}",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }

            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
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
                    text = item.episodeOverview.ifBlank { "No episode description yet." },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Aired: ${if (item.airDate.isNotBlank()) formatShortIsoDate(item.airDate) else "TBD"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Last watched: ${if (item.lastWatchedDate.isNotBlank()) formatShortIsoDate(item.lastWatchedDate) else "Not yet"}",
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
        }
    }
}

@Composable
private fun UpNextListCard(
    item: UpNextItem,
    removeMode: Boolean,
    onOpenDetail: () -> Unit,
    onOpenEpisodeDesc: () -> Unit,
    onWatchNow: () -> Unit,
    onRemove: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .tvFocusBorderOverlay(focused = isFocused, shape = MaterialTheme.shapes.medium)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = if (removeMode) onRemove else onOpenDetail
            )
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!item.posterUrl.isNullOrBlank()) {
                AsyncImage(
                    model = item.posterUrl,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(60.dp, 90.dp)
                        .clip(RoundedCornerShape(8.dp))
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(4.dp)) {
                        Text(
                            text = item.codeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(4.dp)) {
                        Text(
                            text = "${item.unwatchedReleasedCount} unwatched released",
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
                    text = "${item.episodeTitle} • Tap for full details",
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
                    text = item.episodeOverview.ifBlank { "No episode description available yet." },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Aired: ${if (item.airDate.isNotBlank()) formatShortIsoDate(item.airDate) else "TBD"} • Last watched: ${if (item.lastWatchedDate.isNotBlank()) formatShortIsoDate(item.lastWatchedDate) else "Not yet"}",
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
                    onClick = onWatchNow,
                    modifier = Modifier
                        .size(48.dp)
                        .tvSelectionOutline(shape = CircleShape)
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = "Launch Episode", tint = MaterialTheme.colorScheme.primary)
                }
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier
                        .size(48.dp)
                        .tvSelectionOutline(shape = CircleShape)
                        .testTag("remove_upnext_list_${item.showMediaKey}")
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Remove ${item.title} from Up Next", tint = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

private fun WatchedRecord.toVodTitle(): VodTitle = VodTitle(
    mediaKey = mediaKey,
    title = title,
    mediaType = MediaType.fromRaw(mediaType),
    tmdbId = tmdbId.toInt(),
    traktId = traktId.toInt(),
    posterUrl = posterUrl,
    releaseYear = releaseYear.toInt(),
    genres = genresCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() },
    runtimeMinutes = runtimeMinutes.toInt()
)
