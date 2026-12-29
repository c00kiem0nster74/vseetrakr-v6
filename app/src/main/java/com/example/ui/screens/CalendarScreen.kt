package com.example.ui.screens

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Today
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.model.CalendarEntry
import com.example.model.EpisodeSummary
import com.example.model.MediaType
import com.example.model.VodAppTarget
import com.example.model.VodTitle
import com.example.ui.components.EpisodeDetailDialog
import com.example.ui.components.RatingBadgesRow
import com.example.ui.components.tvFocusBorderOverlay
import com.example.ui.components.tvSelectionOutline
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CalendarScreen(
    entries: List<CalendarEntry>,
    isLoading: Boolean,
    onRefresh: () -> Unit,
    onOpenDetail: (VodTitle) -> Unit,
    onLaunchAutoVod: (VodTitle, Int?, Int?) -> Unit,
    onLaunchVod: (VodAppTarget, VodTitle, Int?, Int?) -> Unit,
    onPlayOnTv: (VodTitle, Int?, Int?, String?) -> Unit,
    onToggleEpisodeWatched: (VodTitle, Int, Int, String, Boolean) -> Unit,
    modifier: Modifier = Modifier,
    roomVodAvailabilityKeys: Set<Pair<Int, Boolean>> = emptySet(),
    watchlistMediaKeys: Set<String> = emptySet(),
    continueWatchingKeys: Set<String> = emptySet()
) {
    var selectedMediaTypeName by rememberSaveable { mutableStateOf(MediaType.SHOW.name) }
    val selectedMediaType = remember(selectedMediaTypeName) { MediaType.fromRaw(selectedMediaTypeName) }
    var windowFilter by remember { mutableIntStateOf(0) } // 0 = All ±3w, 1 = Released (-3w), 2 = Upcoming (+3w)
    var onlyTracked by rememberSaveable { mutableStateOf(true) }
    var selectedEpisodeModal by remember { mutableStateOf<CalendarEntry?>(null) }

    selectedEpisodeModal?.let { entry ->
        val sNum = entry.seasonNumber ?: 1
        val eNum = entry.episodeNumber ?: 1
        val vod = entry.toVodTitle()
        val verifiedEpisodeApps = if (entry.isReleased) entry.vodApps else emptyList()
        EpisodeDetailDialog(
            showTitle = entry.title,
            episode = EpisodeSummary(
                seasonNumber = sNum,
                episodeNumber = eNum,
                title = entry.episodeTitle.ifBlank { entry.title },
                overview = entry.overview,
                airDate = entry.airDate,
                runtimeMinutes = entry.runtimeMinutes,
                stillUrl = entry.stillUrl ?: entry.posterUrl,
                voteAverage = entry.tmdbRating,
                vodApps = verifiedEpisodeApps
            ),
            isWatched = entry.isWatched,
            availableVodApps = verifiedEpisodeApps,
            onWatchHeatVod = {
                onLaunchVod(VodAppTarget.HEAT_VOD, vod, entry.seasonNumber, entry.episodeNumber)
            },
            onWatchVodUltra = {
                onLaunchVod(VodAppTarget.VOD_ULTRA, vod, entry.seasonNumber, entry.episodeNumber)
            },
            onToggleWatched = {
                if (entry.mediaType == MediaType.SHOW && entry.seasonNumber != null && entry.episodeNumber != null) {
                    onToggleEpisodeWatched(
                        vod,
                        entry.seasonNumber,
                        entry.episodeNumber,
                        entry.episodeTitle.ifBlank { "Episode ${entry.episodeNumber}" },
                        !entry.isWatched
                    )
                }
            },
            onWatchNow = {
                onLaunchAutoVod(vod, entry.seasonNumber, entry.episodeNumber)
            },
            onPlayOnTv = {
                onPlayOnTv(
                    vod,
                    entry.seasonNumber,
                    entry.episodeNumber,
                    entry.episodeTitle.takeIf { it.isNotBlank() }
                )
            },
            onDismiss = { selectedEpisodeModal = null }
        )
    }

    val todayIso = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var lastScrolledKey by remember { mutableStateOf<String?>(null) }

    val movieCount = remember(entries) { entries.count { it.mediaType == MediaType.MOVIE } }
    val showCount = remember(entries) { entries.count { it.mediaType == MediaType.SHOW } }

    val filtered = remember(
        entries,
        selectedMediaType,
        windowFilter,
        onlyTracked,
        roomVodAvailabilityKeys,
        watchlistMediaKeys,
        continueWatchingKeys
    ) {
        entries.filter { e ->
            val notCam = !(e.isCam ||
                com.example.data.repository.CamVideoDetector.isCam(title = e.title) ||
                com.example.data.repository.CamVideoDetector.isCam(title = e.episodeTitle) ||
                com.example.data.repository.CamVideoDetector.isCam(title = e.overview) ||
                com.example.data.repository.CamVideoDetector.isCamQuality(e.network) ||
                com.example.data.repository.CamVideoDetector.isCamQuality(e.airTimeLabel))
            val typeOk = e.mediaType == selectedMediaType
            val windowOk = when (windowFilter) {
                1 -> e.isReleased
                2 -> !e.isReleased
                else -> true
            }
            val trackedOk = !onlyTracked || e.isTracked
            val vodGateOk = e.isTracked ||
                com.example.ember.ui.CalendarWeekEngine.passesVodAvailabilityGate(
                    entry = e,
                    roomVodAvailabilityKeys = roomVodAvailabilityKeys,
                    watchlistMediaKeys = watchlistMediaKeys,
                    continueWatchingKeys = continueWatchingKeys
                )
            notCam && typeOk && windowOk && trackedOk && vodGateOk
        }.let { list ->
            if (windowFilter == 1) list.sortedByDescending { it.airDate } else list.sortedBy { it.airDate }
        }
    }

    val groupedByDate = remember(filtered) {
        filtered.groupBy { it.airDate }
    }

    val todayScrollIndex = remember(groupedByDate, todayIso) {
        if (groupedByDate.isEmpty()) return@remember null
        var runningIndex = 0
        var lastHeaderIndex = 0
        for ((dateIso, dayEntries) in groupedByDate) {
            lastHeaderIndex = runningIndex
            if (dateIso >= todayIso) {
                return@remember runningIndex
            }
            runningIndex += 1 + dayEntries.size
        }
        lastHeaderIndex
    }

    val scrollAnchorKey = "${selectedMediaType.name}_${windowFilter}_${onlyTracked}_${groupedByDate.keys.firstOrNull()}_${groupedByDate.size}"
    LaunchedEffect(windowFilter, todayScrollIndex, isLoading, scrollAnchorKey) {
        if (windowFilter == 0 && todayScrollIndex != null && !isLoading && lastScrolledKey != scrollAnchorKey) {
            listState.scrollToItem(todayScrollIndex)
            lastScrolledKey = scrollAnchorKey
        } else if (windowFilter != 0) {
            lastScrolledKey = null
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Release Calendar", style = MaterialTheme.typography.headlineMedium)
                Text(
                    text = "Starts at Today • Scroll up for past 3 wks",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(
                onClick = onRefresh,
                modifier = Modifier
                    .size(48.dp)
                    .tvSelectionOutline(shape = CircleShape)
                    .testTag("calendar_refresh_button")
            ) {
                Icon(Icons.Default.Refresh, contentDescription = "Refresh Calendar")
            }
        }

        // Strict Calendar toggle: Shows OR Movies (Shows first & selected by default)
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .testTag("calendar_media_type_toggle")
        ) {
            val showsShape = SegmentedButtonDefaults.itemShape(index = 0, count = 2)
            val moviesShape = SegmentedButtonDefaults.itemShape(index = 1, count = 2)
            SegmentedButton(
                selected = selectedMediaType == MediaType.SHOW,
                onClick = { selectedMediaTypeName = MediaType.SHOW.name },
                shape = showsShape,
                icon = {
                    Icon(
                        imageVector = Icons.Default.Tv,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                },
                modifier = Modifier
                    .tvSelectionOutline(
                        selected = selectedMediaType == MediaType.SHOW,
                        shape = showsShape
                    )
                    .testTag("calendar_mode_shows")
            ) {
                Text("Shows ($showCount)")
            }
            SegmentedButton(
                selected = selectedMediaType == MediaType.MOVIE,
                onClick = { selectedMediaTypeName = MediaType.MOVIE.name },
                shape = moviesShape,
                icon = {
                    Icon(
                        imageVector = Icons.Default.Movie,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                },
                modifier = Modifier
                    .tvSelectionOutline(
                        selected = selectedMediaType == MediaType.MOVIE,
                        shape = moviesShape
                    )
                    .testTag("calendar_mode_movies")
            ) {
                Text("Movies ($movieCount)")
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        FlowRow(
            modifier = Modifier.padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChip(
                selected = onlyTracked,
                onClick = { onlyTracked = !onlyTracked },
                label = { Text("My Tracked") },
                modifier = Modifier
                    .tvSelectionOutline(selected = onlyTracked, shape = RoundedCornerShape(8.dp))
                    .testTag("calendar_my_tracked_chip")
            )
            FilterChip(
                selected = windowFilter == 0,
                onClick = { windowFilter = 0 },
                label = { Text("All (±3 Wks)") },
                modifier = Modifier.tvSelectionOutline(selected = windowFilter == 0, shape = RoundedCornerShape(8.dp))
            )
            FilterChip(
                selected = windowFilter == 1,
                onClick = { windowFilter = 1 },
                label = { Text("Recently Released") },
                modifier = Modifier.tvSelectionOutline(selected = windowFilter == 1, shape = RoundedCornerShape(8.dp))
            )
            FilterChip(
                selected = windowFilter == 2,
                onClick = { windowFilter = 2 },
                label = { Text("Upcoming") },
                modifier = Modifier.tvSelectionOutline(selected = windowFilter == 2, shape = RoundedCornerShape(8.dp))
            )
            if (todayScrollIndex != null || (windowFilter != 0 && entries.isNotEmpty())) {
                AssistChip(
                    onClick = {
                        if (windowFilter != 0) {
                            windowFilter = 0
                        } else if (todayScrollIndex != null) {
                            scope.launch { listState.animateScrollToItem(todayScrollIndex) }
                        }
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Today,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    },
                    label = { Text(stringResource(R.string.jump_to_today)) },
                    modifier = Modifier
                        .tvSelectionOutline(shape = RoundedCornerShape(8.dp))
                        .testTag("calendar_jump_today_chip")
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp)
                .height(4.dp)
        ) {
            if (isLoading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxSize())
            }
        }

        if (groupedByDate.isEmpty() && !isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(28.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(
                        imageVector = Icons.Default.CalendarMonth,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(48.dp)
                    )
                    Text(
                        text = if (selectedMediaType == MediaType.MOVIE) {
                            "No movie releases in this 3-week window"
                        } else {
                            "No show episodes in this 3-week window"
                        },
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = if (selectedMediaType == MediaType.MOVIE) {
                            "Add upcoming movies to Watchlists or turn off My Tracked to view all cinema and VOD releases."
                        } else {
                            "Track shows in Watchlists, connect Trakt VIP, or toggle off My Tracked to view all episodes."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                groupedByDate.forEach { (dateIso, dayEntries) ->
                    item(key = "header_$dateIso") {
                        DateSectionHeader(
                            dateIso = dateIso,
                            count = dayEntries.size,
                            isToday = dateIso == todayIso
                        )
                    }
                    items(dayEntries, key = { it.id }) { entry ->
                        CalendarEntryCard(
                            entry = entry,
                            onOpenShowDetail = { onOpenDetail(entry.toVodTitle()) },
                            onOpenEpisodeDescription = { selectedEpisodeModal = entry },
                            onLaunchVod = { onLaunchAutoVod(entry.toVodTitle(), entry.seasonNumber, entry.episodeNumber) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DateSectionHeader(dateIso: String, count: Int, isToday: Boolean) {
    val label = remember(dateIso) { formatFriendlyDate(dateIso) }
    Column(modifier = Modifier.fillMaxWidth()) {
        if (isToday) {
            HorizontalDivider(
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                modifier = Modifier.padding(bottom = 6.dp)
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp, bottom = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isToday) {
                    Surface(
                        color = MaterialTheme.colorScheme.primary,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = "TODAY",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (isToday) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.primary
                )
            }
            Text(
                text = "$count release${if (count == 1) "" else "s"}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun CalendarEntryCard(
    entry: CalendarEntry,
    onOpenShowDetail: () -> Unit,
    onOpenEpisodeDescription: () -> Unit,
    onLaunchVod: () -> Unit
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
                onClick = onOpenShowDetail
            )
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val imgUrl = entry.posterUrl ?: entry.stillUrl
            if (!imgUrl.isNullOrBlank()) {
                AsyncImage(
                    model = imgUrl,
                    contentDescription = entry.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(56.dp, 82.dp)
                        .clip(RoundedCornerShape(8.dp))
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = if (entry.isReleased) {
                            MaterialTheme.colorScheme.tertiaryContainer
                        } else {
                            MaterialTheme.colorScheme.secondaryContainer
                        },
                        shape = RoundedCornerShape(4.dp)
                    ) {
                        Text(
                            text = if (entry.isReleased) "RELEASED" else "UPCOMING",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (entry.isReleased) {
                                MaterialTheme.colorScheme.onTertiaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            },
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    entry.codeLabel?.let { code ->
                        Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(4.dp)) {
                            Text(
                                text = code,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    if (entry.isTracked) {
                        Text(
                            text = "Tracked",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (entry.episodeTitle.isNotBlank()) {
                    Text(
                        text = "${entry.episodeTitle} • Tap for description",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .focusProperties { canFocus = false }
                        .clickable(onClick = onOpenEpisodeDescription)
                    )
                }

                RatingBadgesRow(
                    tmdbRating = entry.tmdbRating,
                    imdbRating = entry.imdbRating,
                    rtScore = entry.rtScore,
                    compact = true,
                    imdbId = entry.imdbId,
                    title = entry.title,
                    imdbUrl = entry.imdbUrl,
                    rtUrl = entry.rtUrl,
                    showExternalLinksWhenMissing = true,
                    focusableLinks = false
                )
            }

            if (entry.isWatched) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = "Watched",
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(22.dp)
                )
            }
            if (entry.isReleased && entry.vodApps.isNotEmpty()) {
                IconButton(
                    onClick = onLaunchVod,
                    modifier = Modifier
                        .size(48.dp)
                        .tvSelectionOutline(shape = CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = "Open in VOD app",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

private fun formatFriendlyDate(dateIso: String): String {
    return try {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val parsed = sdf.parse(dateIso) ?: return dateIso
        val todayCal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        val targetCal = Calendar.getInstance().apply {
            time = parsed
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        val diffDays = ((targetCal.timeInMillis - todayCal.timeInMillis) / (24 * 60 * 60 * 1000L)).toInt()
        val pretty = SimpleDateFormat("EEE, MMM d", Locale.US).format(Date(parsed.time))
        when (diffDays) {
            0 -> "Today • $pretty"
            -1 -> "Yesterday • $pretty"
            1 -> "Tomorrow • $pretty"
            in -21..-2 -> "${-diffDays}d ago • $pretty"
            in 2..21 -> "In ${diffDays}d • $pretty"
            else -> pretty
        }
    } catch (_: Exception) {
        dateIso
    }
}
