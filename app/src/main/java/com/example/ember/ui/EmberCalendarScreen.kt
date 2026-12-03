package com.example.ember.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Today
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.repository.CamVideoDetector
import com.example.ember.EmberUiState
import com.example.model.CalendarEntry
import com.example.model.MediaType
import com.example.ui.components.tvSelectionOutline
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

private val HeatVodAccent = Color(0xFFF97316)
private val VodUltraAccent = Color(0xFF38BDF8)
private val WatchedGreen = Color(0xFF22C55E)
private val PremiereGold = Color(0xFFF59E0B)
private val FinaleMagenta = Color(0xFFEC4899)
private val ComingSoonSlate = Color(0xFF94A3B8)

/**
 * Pure Kotlin date & filtering engine for the Trakt.tv Weekly Grid and Day-Grouped Agenda calendar.
 */
object CalendarWeekEngine {
    private val shortRangeFmt = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)
    private val dayHeaderFmt = DateTimeFormatter.ofPattern("EEEE, MMM d", Locale.US)
    private val colDayShortFmt = DateTimeFormatter.ofPattern("EEE", Locale.US)
    private val colDateShortFmt = DateTimeFormatter.ofPattern("MMM d", Locale.US)

    fun mondayOf(date: LocalDate): LocalDate =
        date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    fun weekDates(weekMonday: LocalDate): List<LocalDate> =
        (0L..6L).map { weekMonday.plusDays(it) }

    /** Formats e.g. `"Mon, Oct 14 - Sun, Oct 20"`. */
    fun formatActiveWeekRange(weekMonday: LocalDate): String {
        val sunday = weekMonday.plusDays(6)
        return "${shortRangeFmt.format(weekMonday)} - ${shortRangeFmt.format(sunday)}"
    }

    fun formatAgendaDayHeader(date: LocalDate, today: LocalDate): String {
        val base = dayHeaderFmt.format(date)
        return when (date) {
            today -> "$base • Today"
            today.plusDays(1) -> "$base • Tomorrow"
            today.minusDays(1) -> "$base • Yesterday"
            else -> base
        }
    }

    fun formatColDay(date: LocalDate): String = colDayShortFmt.format(date).uppercase(Locale.US)

    fun formatColDate(date: LocalDate): String = colDateShortFmt.format(date)

    fun dayColumnTag(date: LocalDate): String =
        "calendar_grid_col_${date.dayOfWeek.name.take(3).lowercase(Locale.US)}"

    fun resolveEffectiveWeekMonday(
        explicitWeekStartIso: String,
        entries: List<CalendarEntry>,
        today: LocalDate = LocalDate.now()
    ): LocalDate {
        val parsedExplicit = explicitWeekStartIso.trim().take(10)
            .takeIf { it.length == 10 }
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        if (parsedExplicit != null) return mondayOf(parsedExplicit)

        val currentMonday = mondayOf(today)
        val currentSunday = currentMonday.plusDays(6)
        val hasCurrentWeekEntry = entries.any { entry ->
            val d = parseAirDate(entry.airDate)
            d != null && !d.isBefore(currentMonday) && !d.isAfter(currentSunday)
        }
        if (hasCurrentWeekEntry || entries.isEmpty()) return currentMonday

        val firstValid = entries.firstNotNullOfOrNull { parseAirDate(it.airDate) }
        return if (firstValid != null) mondayOf(firstValid) else currentMonday
    }

    fun parseAirDate(raw: String): LocalDate? {
        val clean = raw.trim().take(10)
        if (clean.length < 10) return null
        return runCatching { LocalDate.parse(clean) }.getOrNull()
    }

    fun isEntryWatched(
        entry: CalendarEntry,
        watchedEpisodeKeys: Set<String>,
        movieWatchedMap: Map<String, Boolean>
    ): Boolean {
        if (entry.isWatched) return true
        return if (entry.mediaType == MediaType.SHOW && entry.seasonNumber != null && entry.episodeNumber != null) {
            val k1 = "${entry.mediaKey}_s${entry.seasonNumber}_e${entry.episodeNumber}"
            val k2 = if (entry.tmdbId > 0) "tv_${entry.tmdbId}_s${entry.seasonNumber}_e${entry.episodeNumber}" else ""
            val k3 = if (entry.tmdbId > 0) "show_${entry.tmdbId}_s${entry.seasonNumber}_e${entry.episodeNumber}" else ""
            k1 in watchedEpisodeKeys ||
                (k2.isNotEmpty() && k2 in watchedEpisodeKeys) ||
                (k3.isNotEmpty() && k3 in watchedEpisodeKeys)
        } else {
            val movieKey = if (entry.tmdbId > 0) "movie_${entry.tmdbId}" else entry.mediaKey
            movieWatchedMap[movieKey] == true || movieWatchedMap[entry.mediaKey] == true
        }
    }

    fun isEntryCam(entry: CalendarEntry): Boolean =
        entry.isCam ||
            CamVideoDetector.isCam(title = entry.title) ||
            CamVideoDetector.isCam(title = entry.episodeTitle)

    fun filterForWeek(
        entries: List<CalendarEntry>,
        weekMonday: LocalDate,
        mediaTypeFilter: String,
        showWatched: Boolean,
        premieresFinalesOnly: Boolean,
        hideCam: Boolean,
        watchedEpisodeKeys: Set<String> = emptySet(),
        movieWatchedMap: Map<String, Boolean> = emptyMap()
    ): List<CalendarEntry> {
        val weekSunday = weekMonday.plusDays(6)
        return entries
            .asSequence()
            .filter { entry ->
                val date = parseAirDate(entry.airDate) ?: return@filter false
                !date.isBefore(weekMonday) && !date.isAfter(weekSunday)
            }
            .filter { entry ->
                if (!hideCam) true else !isEntryCam(entry)
            }
            .filter { entry ->
                when (mediaTypeFilter.lowercase(Locale.US)) {
                    "shows", "show" -> entry.mediaType == MediaType.SHOW
                    "movies", "movie" -> entry.mediaType == MediaType.MOVIE
                    else -> true
                }
            }
            .filter { entry ->
                if (showWatched) true
                else !isEntryWatched(entry, watchedEpisodeKeys, movieWatchedMap)
            }
            .filter { entry ->
                if (!premieresFinalesOnly) true else entry.isPremiereOrFinale
            }
            .sortedWith(
                compareBy<CalendarEntry> { it.airDate }
                    .thenBy { it.firstAiredIso.ifBlank { "9999" } }
                    .thenBy { it.title.lowercase(Locale.US) }
            )
            .toList()
    }
}

/**
 * Full Android TV Trakt.tv Calendar screen featuring:
 * - Calendar Control Top Bar (Previous Week / Today / Next Week, Active Range, 7-Column Grid vs
 *   Day-Grouped Agenda, All/Shows/Movies segmented control, Show/Hide Watched, Premieres/Finales Only,
 *   and automatic global CAM filtering)
 * - Real-time TV D-pad Preview Panel updating immediately as focus moves across calendar cards
 * - 7-Column Weekly Grid (Mon–Sun) and wide-card Day-Grouped Agenda with high-res fanart/backdrops
 */
@Composable
internal fun EmberCalendarSection(
    state: EmberUiState,
    onConnectTrakt: () -> Unit,
    onCancelPairing: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onRefreshTrakt: () -> Unit,
    onOpenCalendarEntry: (CalendarEntry) -> Unit = {},
    onPreviousWeek: (() -> Unit)? = null,
    onToday: (() -> Unit)? = null,
    onNextWeek: (() -> Unit)? = null,
    onViewModeChange: ((String) -> Unit)? = null,
    onMediaTypeChange: ((String) -> Unit)? = null,
    onShowWatchedChange: ((Boolean) -> Unit)? = null,
    onPremieresFinalesOnlyChange: ((Boolean) -> Unit)? = null,
    modifier: Modifier = Modifier,
    todayOverride: LocalDate? = null
) {
    val today = todayOverride ?: remember { LocalDate.now() }

    // Support both ViewModel-driven state and standalone local state (for previews/isolated tests)
    var localWeekStartIso by remember(state.calendarWeekStartIso) {
        mutableStateOf(state.calendarWeekStartIso)
    }
    var localViewMode by remember(state.calendarViewMode) { mutableStateOf(state.calendarViewMode) }
    var localMediaType by remember(state.calendarMediaType) { mutableStateOf(state.calendarMediaType) }
    var localShowWatched by remember(state.calendarShowWatched) { mutableStateOf(state.calendarShowWatched) }
    var localPremieresOnly by remember(state.calendarPremieresFinalesOnly) {
        mutableStateOf(state.calendarPremieresFinalesOnly)
    }

    val effectiveWeekStartIso = if (onPreviousWeek != null) state.calendarWeekStartIso else localWeekStartIso
    val viewMode = if (onViewModeChange != null) state.calendarViewMode else localViewMode
    val mediaType = if (onMediaTypeChange != null) state.calendarMediaType else localMediaType
    val showWatched = if (onShowWatchedChange != null) state.calendarShowWatched else localShowWatched
    val premieresOnly = if (onPremieresFinalesOnlyChange != null) state.calendarPremieresFinalesOnly else localPremieresOnly
    val hideCam = state.filters.hideCam

    val weekMonday = remember(effectiveWeekStartIso, state.traktCalendar, today) {
        CalendarWeekEngine.resolveEffectiveWeekMonday(
            explicitWeekStartIso = effectiveWeekStartIso,
            entries = state.traktCalendar,
            today = today
        )
    }
    val weekDays = remember(weekMonday) { CalendarWeekEngine.weekDates(weekMonday) }
    val activeRangeLabel = remember(weekMonday) { CalendarWeekEngine.formatActiveWeekRange(weekMonday) }

    val filteredEntries = remember(
        state.traktCalendar,
        weekMonday,
        mediaType,
        showWatched,
        premieresOnly,
        hideCam,
        state.watchedEpisodeKeys,
        state.movieWatchedMap
    ) {
        CalendarWeekEngine.filterForWeek(
            entries = state.traktCalendar,
            weekMonday = weekMonday,
            mediaTypeFilter = mediaType,
            showWatched = showWatched,
            premieresFinalesOnly = premieresOnly,
            hideCam = hideCam,
            watchedEpisodeKeys = state.watchedEpisodeKeys,
            movieWatchedMap = state.movieWatchedMap
        )
    }

    val entriesByDate = remember(filteredEntries) {
        filteredEntries.groupBy { it.airDate.take(10) }
    }

    var focusedEntry by remember { mutableStateOf<CalendarEntry?>(null) }
    LaunchedEffect(filteredEntries) {
        if (focusedEntry == null || filteredEntries.none { it.id == focusedEntry?.id }) {
            focusedEntry = filteredEntries.firstOrNull()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .testTag("ember_calendar_section"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (!state.isTraktConnected) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.CalendarMonth,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
                Text(
                    text = "Trakt.tv Release Calendar",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
            TraktInlinePairingPanel(
                state = state,
                onConnectTrakt = onConnectTrakt,
                onCancelPairing = onCancelPairing,
                onOpenSettings = onOpenSettings
            )
            return@Column
        }

        // 1. CALENDAR CONTROL TOP BAR
        CalendarControlTopBar(
            activeRangeLabel = activeRangeLabel,
            visibleCount = filteredEntries.size,
            viewMode = viewMode,
            mediaType = mediaType,
            showWatched = showWatched,
            premieresFinalesOnly = premieresOnly,
            hideCamActive = hideCam,
            onPreviousWeek = {
                if (onPreviousWeek != null) onPreviousWeek()
                else localWeekStartIso = weekMonday.minusWeeks(1).toString()
            },
            onToday = {
                if (onToday != null) onToday()
                else localWeekStartIso = CalendarWeekEngine.mondayOf(today).toString()
            },
            onNextWeek = {
                if (onNextWeek != null) onNextWeek()
                else localWeekStartIso = weekMonday.plusWeeks(1).toString()
            },
            onSelectViewMode = { mode ->
                if (onViewModeChange != null) onViewModeChange(mode)
                else localViewMode = mode
            },
            onSelectMediaType = { type ->
                if (onMediaTypeChange != null) onMediaTypeChange(type)
                else localMediaType = type
            },
            onToggleShowWatched = {
                val next = !showWatched
                if (onShowWatchedChange != null) onShowWatchedChange(next)
                else localShowWatched = next
            },
            onTogglePremieresFinales = {
                val next = !premieresOnly
                if (onPremieresFinalesOnlyChange != null) onPremieresFinalesOnlyChange(next)
                else localPremieresOnly = next
            },
            onRefresh = onRefreshTrakt
        )

        if (state.isTraktSyncing || state.isCalendarLoading) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .testTag("calendar_loading_bar")
            )
        }

        // 2. REAL-TIME TV D-PAD PREVIEW PANEL
        focusedEntry?.let { previewEntry ->
            val previewWatched = CalendarWeekEngine.isEntryWatched(
                previewEntry,
                state.watchedEpisodeKeys,
                state.movieWatchedMap
            )
            CalendarLivePreviewPanel(
                entry = previewEntry,
                isWatched = previewWatched,
                showWatchedOverlay = showWatched,
                today = today,
                onOpen = { onOpenCalendarEntry(previewEntry) }
            )
        }

        // 3. VIEW MODES: 7-Column Weekly Grid vs Day-Grouped Agenda
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (filteredEntries.isEmpty() && !state.isTraktSyncing && !state.isCalendarLoading) {
                CalendarEmptyState(
                    activeRangeLabel = activeRangeLabel,
                    mediaType = mediaType,
                    premieresOnly = premieresOnly,
                    showWatched = showWatched
                )
            } else if (viewMode == "agenda") {
                DayGroupedAgendaView(
                    weekDays = weekDays,
                    entriesByDate = entriesByDate,
                    today = today,
                    showWatched = showWatched,
                    watchedEpisodeKeys = state.watchedEpisodeKeys,
                    movieWatchedMap = state.movieWatchedMap,
                    onFocusEntry = { focusedEntry = it },
                    onOpenEntry = onOpenCalendarEntry
                )
            } else {
                WeeklyCalendarGridView(
                    weekDays = weekDays,
                    entriesByDate = entriesByDate,
                    today = today,
                    showWatched = showWatched,
                    watchedEpisodeKeys = state.watchedEpisodeKeys,
                    movieWatchedMap = state.movieWatchedMap,
                    onFocusEntry = { focusedEntry = it },
                    onOpenEntry = onOpenCalendarEntry
                )
            }
        }
    }
}

@Composable
private fun CalendarControlTopBar(
    activeRangeLabel: String,
    visibleCount: Int,
    viewMode: String,
    mediaType: String,
    showWatched: Boolean,
    premieresFinalesOnly: Boolean,
    hideCamActive: Boolean,
    onPreviousWeek: () -> Unit,
    onToday: () -> Unit,
    onNextWeek: () -> Unit,
    onSelectViewMode: (String) -> Unit,
    onSelectMediaType: (String) -> Unit,
    onToggleShowWatched: () -> Unit,
    onTogglePremieresFinales: () -> Unit,
    onRefresh: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("calendar_control_top_bar")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Row 1: Week Navigation + Active Range Display + View Mode Toggle + Refresh
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .focusGroup(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedButton(
                    onClick = onPreviousWeek,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier
                        .heightIn(min = 36.dp)
                        .tvSelectionOutline(shape = RoundedCornerShape(18.dp))
                        .testTag("calendar_prev_week")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = "Previous Week",
                        modifier = Modifier.size(16.dp)
                    )
                    Text("Previous Week", style = MaterialTheme.typography.labelSmall)
                }

                OutlinedButton(
                    onClick = onToday,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier
                        .heightIn(min = 36.dp)
                        .tvSelectionOutline(shape = RoundedCornerShape(18.dp))
                        .testTag("calendar_today")
                ) {
                    Icon(
                        imageVector = Icons.Default.Today,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("Today", style = MaterialTheme.typography.labelSmall)
                }

                OutlinedButton(
                    onClick = onNextWeek,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier
                        .heightIn(min = 36.dp)
                        .tvSelectionOutline(shape = RoundedCornerShape(18.dp))
                        .testTag("calendar_next_week")
                ) {
                    Text("Next Week", style = MaterialTheme.typography.labelSmall)
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "Next Week",
                        modifier = Modifier.size(16.dp)
                    )
                }

                Surface(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                    modifier = Modifier.testTag("calendar_active_range")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CalendarMonth,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = activeRangeLabel,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1
                        )
                        Text(
                            text = "($visibleCount)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                Spacer(Modifier.weight(1f))

                // View Mode Toggle: 7-Column Grid vs Day-Grouped Agenda
                FilterChip(
                    selected = viewMode != "agenda",
                    onClick = { onSelectViewMode("grid") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.GridView,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp)
                        )
                    },
                    label = { Text("7-Column Grid", style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier
                        .heightIn(min = 34.dp)
                        .tvSelectionOutline(shape = RoundedCornerShape(8.dp))
                        .testTag("calendar_view_grid")
                )

                FilterChip(
                    selected = viewMode == "agenda",
                    onClick = { onSelectViewMode("agenda") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.ViewAgenda,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp)
                        )
                    },
                    label = { Text("Day-Grouped Agenda", style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier
                        .heightIn(min = 34.dp)
                        .tvSelectionOutline(shape = RoundedCornerShape(8.dp))
                        .testTag("calendar_view_agenda")
                )

                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier
                        .size(40.dp)
                        .tvSelectionOutline(shape = RoundedCornerShape(20.dp))
                        .testTag("calendar_refresh_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Refresh calendar",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Row 2: Media Type Segmented Control + Show/Hide Watched + Premieres/Finales Only + CAM indicator
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .focusGroup(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Media Type Segmented Control: All | Shows | Movies
                Surface(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CalendarSegmentChip(
                            label = "All",
                            selected = mediaType == "all",
                            onClick = { onSelectMediaType("all") },
                            tag = "calendar_media_all"
                        )
                        CalendarSegmentChip(
                            label = "Shows",
                            selected = mediaType == "shows",
                            onClick = { onSelectMediaType("shows") },
                            icon = Icons.Default.Tv,
                            tag = "calendar_media_shows"
                        )
                        CalendarSegmentChip(
                            label = "Movies",
                            selected = mediaType == "movies",
                            onClick = { onSelectMediaType("movies") },
                            icon = Icons.Default.Movie,
                            tag = "calendar_media_movies"
                        )
                    }
                }

                // Filter Option: Show Watched vs Hide Watched
                FilterChip(
                    selected = showWatched,
                    onClick = onToggleShowWatched,
                    leadingIcon = {
                        Icon(
                            imageVector = if (showWatched) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                            contentDescription = null,
                            tint = if (showWatched) WatchedGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                    },
                    label = {
                        Text(
                            text = if (showWatched) "Show Watched" else "Hide Watched",
                            style = MaterialTheme.typography.labelSmall
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = WatchedGreen.copy(alpha = 0.18f),
                        selectedLabelColor = Color.White
                    ),
                    modifier = Modifier
                        .heightIn(min = 32.dp)
                        .tvSelectionOutline(shape = RoundedCornerShape(8.dp))
                        .testTag("calendar_toggle_watched")
                )

                // Premieres/Finales Only toggle
                FilterChip(
                    selected = premieresFinalesOnly,
                    onClick = onTogglePremieresFinales,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = if (premieresFinalesOnly) PremiereGold else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                    },
                    label = {
                        Text(
                            text = "Premieres/Finales Only",
                            style = MaterialTheme.typography.labelSmall
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = PremiereGold.copy(alpha = 0.22f),
                        selectedLabelColor = Color.White
                    ),
                    modifier = Modifier
                        .heightIn(min = 32.dp)
                        .tvSelectionOutline(shape = RoundedCornerShape(8.dp))
                        .testTag("calendar_toggle_premieres_finales")
                )

                Spacer(Modifier.weight(1f))

                if (hideCamActive) {
                    Surface(
                        color = Color(0xFFEF4444).copy(alpha = 0.14f),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.45f)),
                        modifier = Modifier.testTag("calendar_cam_filtered_badge")
                    ) {
                        Text(
                            text = "CAM Filtered",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFFFCA5A5),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarSegmentChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    tag: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        leadingIcon = if (icon != null) {
            {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(13.dp)
                )
            }
        } else null,
        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
        modifier = Modifier
            .heightIn(min = 30.dp)
            .tvSelectionOutline(shape = RoundedCornerShape(8.dp))
            .testTag(tag)
    )
}

@Composable
private fun CalendarLivePreviewPanel(
    entry: CalendarEntry,
    isWatched: Boolean,
    showWatchedOverlay: Boolean,
    today: LocalDate,
    onOpen: () -> Unit
) {
    val airDateParsed = remember(entry.airDate) { CalendarWeekEngine.parseAirDate(entry.airDate) }
    val datePretty = remember(airDateParsed, today) {
        airDateParsed?.let { CalendarWeekEngine.formatAgendaDayHeader(it, today) } ?: entry.airDate
    }
    val rating = entry.imdbRating.takeIf { it > 0.0 } ?: entry.tmdbRating.takeIf { it > 0.0 }

    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.42f)),
        modifier = Modifier
            .fillMaxWidth()
            .height(106.dp)
            .testTag("calendar_live_preview_panel")
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // High-resolution fanart/backdrop thumbnail
            Box(
                modifier = Modifier
                    .width(168.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surface)
            ) {
                val artUrl = entry.fanartUrl
                if (!artUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = artUrl,
                        contentDescription = "${entry.title} artwork",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .alpha(if (isWatched && showWatchedOverlay) 0.48f else 1f)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                                        MaterialTheme.colorScheme.surfaceVariant
                                    )
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (entry.mediaType == MediaType.SHOW) Icons.Default.Tv else Icons.Default.Movie,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.65f),
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.65f))
                            )
                        )
                )
                entry.codeLabel?.let { code ->
                    Surface(
                        color = Color.Black.copy(alpha = 0.78f),
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(6.dp)
                    ) {
                        Text(
                            text = code,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                if (isWatched && showWatchedOverlay) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.75f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = "Watched",
                            tint = WatchedGreen,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // Preview metadata
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = entry.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .testTag("calendar_preview_title")
                    )
                    if (entry.network.isNotBlank()) {
                        CalendarBadgePill(
                            text = entry.network,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    entry.premiereOrFinaleLabel?.let { flag ->
                        CalendarBadgePill(
                            text = flag,
                            color = if (entry.isFinale) FinaleMagenta else PremiereGold
                        )
                    }
                }

                val subLine = buildString {
                    entry.codeLabel?.let { append(it) }
                    if (entry.episodeTitle.isNotBlank()) {
                        if (isNotEmpty()) append(" • ")
                        append(entry.episodeTitle)
                    }
                    if (datePretty.isNotBlank()) {
                        if (isNotEmpty()) append("  |  ")
                        append(datePretty)
                    }
                    if (entry.airTimeLabel.isNotBlank()) {
                        append(" • ${entry.airTimeLabel}")
                    }
                    if (entry.runtimeMinutes > 0) {
                        append(" • ${entry.runtimeMinutes}m")
                    }
                }
                Text(
                    text = subLine,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("calendar_preview_meta")
                )

                Text(
                    text = entry.overview.ifBlank {
                        if (entry.mediaType == MediaType.SHOW) {
                            "Press OK on this episode to inspect season details, watch progress, or launch playback on vSeeBox."
                        } else {
                            "Press OK on this movie release to inspect ratings, trailers, or launch playback on vSeeBox."
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Availability Badges & Open action
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.width(156.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (rating != null && rating > 0.0) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Star,
                                contentDescription = null,
                                tint = Color(0xFFF5C518),
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = String.format(Locale.US, "%.1f", rating),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }
                    AvailabilityBadgeRow(entry = entry, tagPrefix = "calendar_preview")
                }

                Surface(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .tvSelectionOutline(shape = RoundedCornerShape(10.dp))
                        .clickable(onClick = onOpen)
                        .testTag("calendar_preview_open_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "OK • Open Title",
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

/**
 * 7-Column Weekly Grid (Monday through Sunday) designed for TV D-pad scanning.
 */
@Composable
private fun WeeklyCalendarGridView(
    weekDays: List<LocalDate>,
    entriesByDate: Map<String, List<CalendarEntry>>,
    today: LocalDate,
    showWatched: Boolean,
    watchedEpisodeKeys: Set<String>,
    movieWatchedMap: Map<String, Boolean>,
    onFocusEntry: (CalendarEntry) -> Unit,
    onOpenEntry: (CalendarEntry) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxSize()
            .testTag("calendar_weekly_grid"),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        weekDays.forEach { day ->
            val iso = day.toString()
            val dayEntries = entriesByDate[iso].orEmpty()
            val isToday = day == today

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (isToday) MaterialTheme.colorScheme.primary.copy(alpha = 0.11f)
                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.38f)
                    )
                    .padding(5.dp)
                    .testTag(CalendarWeekEngine.dayColumnTag(day)),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Day Column Header
                Surface(
                    color = if (isToday) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 7.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = CalendarWeekEngine.formatColDay(day),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (isToday) MaterialTheme.colorScheme.onPrimary else Color.White
                            )
                            Text(
                                text = CalendarWeekEngine.formatColDate(day),
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = if (isToday) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.9f)
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (dayEntries.isNotEmpty()) {
                            Surface(
                                color = if (isToday) Color.Black.copy(alpha = 0.25f)
                                else MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                                shape = CircleShape
                            ) {
                                Text(
                                    text = "${dayEntries.size}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    fontWeight = FontWeight.Bold,
                                    color = if (isToday) Color.White else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                }

                // Day Entries List
                if (dayEntries.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        Text(
                            text = "No airings",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier.padding(top = 12.dp)
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(dayEntries, key = { it.id }) { entry ->
                            val isWatched = CalendarWeekEngine.isEntryWatched(
                                entry,
                                watchedEpisodeKeys,
                                movieWatchedMap
                            )
                            WeeklyGridCellCard(
                                entry = entry,
                                isWatched = isWatched,
                                showWatchedOverlay = showWatched,
                                onFocused = { onFocusEntry(entry) },
                                onClick = { onOpenEntry(entry) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WeeklyGridCellCard(
    entry: CalendarEntry,
    isWatched: Boolean,
    showWatchedOverlay: Boolean,
    onFocused: () -> Unit,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val dimForWatched = isWatched && showWatchedOverlay
    val shape = RoundedCornerShape(10.dp)

    Surface(
        color = if (focused) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
        shape = shape,
        border = BorderStroke(
            width = if (focused) 2.dp else 1.dp,
            color = when {
                focused -> Color.White
                entry.isPremiereOrFinale -> (if (entry.isFinale) FinaleMagenta else PremiereGold).copy(alpha = 0.65f)
                else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { if (it.isFocused) onFocused() }
            .tvSelectionOutline(shape = shape)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .testTag("trakt_calendar_${entry.id}")
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(if (dimForWatched) 0.50f else 1f)
                    .padding(7.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                // Air Time + Network Badge
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Schedule,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(10.dp)
                        )
                        Text(
                            text = entry.airTimeLabel.ifBlank {
                                if (entry.mediaType == MediaType.MOVIE) "Release" else "TBA"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1
                        )
                    }
                    if (entry.network.isNotBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.20f),
                            shape = RoundedCornerShape(4.dp)
                        ) {
                            Text(
                                text = entry.network,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    }
                }

                // Premiere / Finale Flag
                entry.premiereOrFinaleLabel?.let { flag ->
                    val flagColor = if (entry.isFinale) FinaleMagenta else PremiereGold
                    Surface(
                        color = flagColor.copy(alpha = 0.24f),
                        shape = RoundedCornerShape(4.dp),
                        border = BorderStroke(0.5.dp, flagColor.copy(alpha = 0.7f)),
                        modifier = Modifier.testTag("calendar_flag_${entry.id}")
                    ) {
                        Text(
                            text = flag,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
                            fontWeight = FontWeight.ExtraBold,
                            color = flagColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                }

                // Show/Movie Title
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp),
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                // SxxExx + Episode Title
                val epLine = buildString {
                    entry.codeLabel?.let { append(it) }
                    if (entry.episodeTitle.isNotBlank()) {
                        if (isNotEmpty()) append(" · ")
                        append(entry.episodeTitle)
                    }
                }
                if (epLine.isNotBlank()) {
                    Text(
                        text = epLine,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Availability Status (Heat VOD / VOD Ultra / Coming Soon)
                AvailabilityBadgeRow(entry = entry, compact = true)
            }

            // Watched Green Checkmark Badge (remains full opacity on top of dimmed card)
            if (dimForWatched) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.80f))
                        .testTag("calendar_watched_badge_${entry.id}"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = "Watched",
                        tint = WatchedGreen,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

/**
 * Day-Grouped Agenda: vertical list grouped by day headers with wide fanart/backdrop cards.
 */
@Composable
private fun DayGroupedAgendaView(
    weekDays: List<LocalDate>,
    entriesByDate: Map<String, List<CalendarEntry>>,
    today: LocalDate,
    showWatched: Boolean,
    watchedEpisodeKeys: Set<String>,
    movieWatchedMap: Map<String, Boolean>,
    onFocusEntry: (CalendarEntry) -> Unit,
    onOpenEntry: (CalendarEntry) -> Unit
) {
    val activeDays = remember(weekDays, entriesByDate) {
        weekDays.filter { !entriesByDate[it.toString()].isNullOrEmpty() }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("calendar_agenda_list"),
        contentPadding = PaddingValues(bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        activeDays.forEach { day ->
            val iso = day.toString()
            val dayEntries = entriesByDate[iso].orEmpty()
            val isToday = day == today

            item(key = "header_$iso") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                        .testTag("calendar_agenda_header_$iso"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = CalendarWeekEngine.formatAgendaDayHeader(day, today),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (isToday) MaterialTheme.colorScheme.onPrimary else Color.White,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                    Text(
                        text = "${dayEntries.size} ${if (dayEntries.size == 1) "release" else "releases"}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(1.dp)
                            .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                    )
                }
            }

            items(dayEntries, key = { it.id }) { entry ->
                val isWatched = CalendarWeekEngine.isEntryWatched(
                    entry,
                    watchedEpisodeKeys,
                    movieWatchedMap
                )
                AgendaWideBackdropCard(
                    entry = entry,
                    isWatched = isWatched,
                    showWatchedOverlay = showWatched,
                    onFocused = { onFocusEntry(entry) },
                    onClick = { onOpenEntry(entry) }
                )
            }
        }
    }
}

@Composable
private fun AgendaWideBackdropCard(
    entry: CalendarEntry,
    isWatched: Boolean,
    showWatchedOverlay: Boolean,
    onFocused: () -> Unit,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val dimForWatched = isWatched && showWatchedOverlay
    val shape = RoundedCornerShape(14.dp)

    Surface(
        color = if (focused) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
        shape = shape,
        border = BorderStroke(
            width = if (focused) 2.dp else 1.dp,
            color = if (focused) Color.White else MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .height(114.dp)
            .onFocusChanged { if (it.isFocused) onFocused() }
            .tvSelectionOutline(shape = shape)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .testTag("trakt_calendar_${entry.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // High-Resolution 16:9 Fanart/Backdrop Thumbnail
            Box(
                modifier = Modifier
                    .width(184.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .testTag("calendar_agenda_backdrop_${entry.id}")
            ) {
                val artUrl = entry.fanartUrl
                if (!artUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = artUrl,
                        contentDescription = "${entry.title} backdrop",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .alpha(if (dimForWatched) 0.45f else 1f)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .alpha(if (dimForWatched) 0.45f else 1f)
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.40f),
                                        MaterialTheme.colorScheme.surface
                                    )
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (entry.mediaType == MediaType.SHOW) Icons.Default.Tv else Icons.Default.Movie,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.65f),
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.65f))
                            )
                        )
                )
                entry.codeLabel?.let { code ->
                    Surface(
                        color = Color.Black.copy(alpha = 0.78f),
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(6.dp)
                    ) {
                        Text(
                            text = code,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                if (dimForWatched) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.80f))
                            .testTag("calendar_watched_badge_${entry.id}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = "Watched",
                            tint = WatchedGreen,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Wide Card Details
            Column(
                modifier = Modifier
                    .weight(1f)
                    .alpha(if (dimForWatched) 0.68f else 1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (entry.airTimeLabel.isNotBlank()) {
                        CalendarBadgePill(
                            text = entry.airTimeLabel,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    if (entry.network.isNotBlank()) {
                        CalendarBadgePill(
                            text = entry.network,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    CalendarBadgePill(
                        text = if (entry.mediaType == MediaType.SHOW) "SHOW" else "MOVIE",
                        color = ComingSoonSlate
                    )
                    entry.premiereOrFinaleLabel?.let { flag ->
                        CalendarBadgePill(
                            text = flag,
                            color = if (entry.isFinale) FinaleMagenta else PremiereGold
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = entry.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val epSubtitle = buildString {
                        entry.codeLabel?.let { append(it) }
                        if (entry.episodeTitle.isNotBlank()) {
                            if (isNotEmpty()) append(" • ")
                            append(entry.episodeTitle)
                        }
                    }
                    if (epSubtitle.isNotBlank()) {
                        Text(
                            text = epSubtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }
                }

                Text(
                    text = entry.overview.ifBlank { "Synced from your Trakt.tv calendar • Press OK to view details or launch." },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Availability Status & Runtime Stack
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.width(146.dp)
            ) {
                AvailabilityBadgeRow(entry = entry)
                if (entry.runtimeMinutes > 0) {
                    Text(
                        text = "${entry.runtimeMinutes} min",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (isWatched && showWatchedOverlay) {
                    Text(
                        text = "Watched",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = WatchedGreen
                    )
                }
            }
        }
    }
}

@Composable
private fun AvailabilityBadgeRow(
    entry: CalendarEntry,
    compact: Boolean = false,
    tagPrefix: String = "calendar"
) {
    val hasHeat = entry.resolvedHasHeatVod
    val hasUltra = entry.resolvedHasVodUltra
    val fontSize = if (compact) 8.sp else 10.sp
    val padH = if (compact) 4.dp else 6.dp
    val padV = if (compact) 1.dp else 2.dp

    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (hasHeat) {
            Surface(
                color = HeatVodAccent.copy(alpha = 0.22f),
                shape = RoundedCornerShape(4.dp),
                border = BorderStroke(0.5.dp, HeatVodAccent.copy(alpha = 0.7f)),
                modifier = Modifier.testTag("${tagPrefix}_heat_vod_${entry.id}")
            ) {
                Text(
                    text = if (compact) "Heat" else "Heat VOD",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = fontSize),
                    fontWeight = FontWeight.Bold,
                    color = HeatVodAccent,
                    modifier = Modifier.padding(horizontal = padH, vertical = padV)
                )
            }
        }
        if (hasUltra) {
            Surface(
                color = VodUltraAccent.copy(alpha = 0.22f),
                shape = RoundedCornerShape(4.dp),
                border = BorderStroke(0.5.dp, VodUltraAccent.copy(alpha = 0.7f)),
                modifier = Modifier.testTag("${tagPrefix}_vod_ultra_${entry.id}")
            ) {
                Text(
                    text = if (compact) "Ultra" else "VOD Ultra",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = fontSize),
                    fontWeight = FontWeight.Bold,
                    color = VodUltraAccent,
                    modifier = Modifier.padding(horizontal = padH, vertical = padV)
                )
            }
        }
        if (!hasHeat && !hasUltra) {
            val statusText = if (entry.isReleased) "Aired" else "Coming Soon"
            val statusColor = if (entry.isReleased) WatchedGreen else ComingSoonSlate
            Surface(
                color = statusColor.copy(alpha = 0.16f),
                shape = RoundedCornerShape(4.dp)
            ) {
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = fontSize),
                    fontWeight = FontWeight.SemiBold,
                    color = statusColor,
                    modifier = Modifier.padding(horizontal = padH, vertical = padV)
                )
            }
        }
    }
}

@Composable
private fun CalendarBadgePill(
    text: String,
    color: Color
) {
    Surface(
        color = color.copy(alpha = 0.20f),
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(0.5.dp, color.copy(alpha = 0.65f))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            fontWeight = FontWeight.Bold,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun CalendarEmptyState(
    activeRangeLabel: String,
    mediaType: String,
    premieresOnly: Boolean,
    showWatched: Boolean
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .testTag("calendar_empty_state"),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 28.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.CalendarMonth,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(34.dp)
                )
                Text(
                    text = "No calendar releases for $activeRangeLabel",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                val hint = buildList {
                    if (mediaType != "all") add("Media: ${mediaType.replaceFirstChar { it.uppercase() }}")
                    if (premieresOnly) add("Premieres/Finales Only")
                    if (!showWatched) add("Hiding Watched")
                }.joinToString(" • ")
                Text(
                    text = if (hint.isNotBlank()) "Active filters: $hint — try switching weeks or relaxing filters."
                    else "Use Previous Week or Next Week above to browse another Trakt schedule window.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
