package com.example.ember.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CheckCircleOutline
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Today
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.repository.CamVideoDetector
import com.example.data.repository.EpisodeCastMember
import com.example.data.repository.PreviewMetadataSnapshot
import com.example.ember.EmberCard
import com.example.ember.EmberUiState
import com.example.ember.EmberWatchList
import com.example.ember.StreamingServiceCatalog
import com.example.ember.UnifiedWatchlistSummary
import com.example.ember.WatchedFilterMode
import com.example.model.CalendarEntry
import com.example.model.MediaType
import com.example.ui.components.TvSelectableChip
import com.example.ui.components.tvFocusBorderOverlay
import com.example.ui.components.tvSelectionOutline
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

private val PremiereGold = Color(0xFFF59E0B)
private val FinaleMagenta = Color(0xFFEC4899)

/**
 * Grouped calendar slot for a single day column. Multiple episodes of the same show
 * airing on the same date collapse into a single card with a numeric count badge.
 */
data class CalendarDayGroup(
    val groupKey: String,
    val primaryEntry: CalendarEntry,
    val entries: List<CalendarEntry>
) {
    val count: Int get() = entries.size
    val hasOverflow: Boolean get() = entries.size > 1
}

/**
 * Pure Kotlin date, grouping & filtering engine for the Trakt.tv Weekly Grid
 * and Day-Grouped Agenda calendar.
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

    /** Formats compact range e.g. `"Mon, Dec 7-Sun, Dec 13"`. */
    fun formatCompactWeekRange(weekMonday: LocalDate): String {
        val sunday = weekMonday.plusDays(6)
        return "${shortRangeFmt.format(weekMonday)}-${shortRangeFmt.format(sunday)}"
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
            val altKey = if (entry.tmdbId > 0) "movie/${entry.tmdbId}" else entry.mediaKey
            movieWatchedMap[movieKey] == true ||
                movieWatchedMap[altKey] == true ||
                movieWatchedMap[entry.mediaKey] == true
        }
    }

    fun isEntryCam(entry: CalendarEntry): Boolean =
        entry.isCam ||
            CamVideoDetector.isCam(title = entry.title) ||
            CamVideoDetector.isCam(title = entry.episodeTitle)

    fun entryAliasKeys(entry: CalendarEntry): Set<String> = buildSet {
        if (entry.mediaKey.isNotBlank()) add(entry.mediaKey)
        val isShow = entry.mediaType == MediaType.SHOW
        if (entry.tmdbId > 0) {
            if (isShow) {
                add("show/${entry.tmdbId}")
                add("tv_${entry.tmdbId}")
                add("show_${entry.tmdbId}")
            } else {
                add("movie/${entry.tmdbId}")
                add("movie_${entry.tmdbId}")
            }
        }
        if (entry.traktId > 0) {
            add("${if (isShow) "show" else "movie"}_trakt_${entry.traktId}")
        }
    }

    fun isEntryInSelectedWatchlists(
        entry: CalendarEntry,
        selectedWatchlistIds: Set<String>,
        watchlistMembershipByKey: Map<String, Set<String>>,
        watchlistMediaKeys: Set<String>,
        vseeLists: List<EmberWatchList> = emptyList(),
        traktWatchlistKeys: Set<String> = emptySet()
    ): Boolean {
        val aliases = entryAliasKeys(entry)
        if (selectedWatchlistIds.isEmpty()) {
            return aliases.any { it in watchlistMediaKeys } || entry.isTracked
        }
        val memberLists = buildSet {
            aliases.forEach { key ->
                watchlistMembershipByKey[key]?.let { addAll(it) }
            }
            vseeLists.forEach { wl ->
                val wlId = "vsee_list_${wl.id}"
                if (wlId in selectedWatchlistIds && aliases.any { it in wl.items }) {
                    add(wlId)
                }
            }
            if ("trakt_watchlist" in selectedWatchlistIds && aliases.any { it in traktWatchlistKeys }) {
                add("trakt_watchlist")
            }
        }
        return memberLists.any { it in selectedWatchlistIds }
    }

    /**
     * Collapses multiple episodes of the same show airing on the same date into a single
     * [CalendarDayGroup] with a numeric count badge (`2`, `3`, etc.). Movies stay individual.
     */
    fun groupDayEntriesByShow(
        dayEntries: List<CalendarEntry>,
        watchedEpisodeKeys: Set<String> = emptySet(),
        movieWatchedMap: Map<String, Boolean> = emptyMap()
    ): List<CalendarDayGroup> {
        if (dayEntries.isEmpty()) return emptyList()
        val buckets = LinkedHashMap<String, MutableList<CalendarEntry>>()
        dayEntries.forEach { entry ->
            val key = if (entry.mediaType == MediaType.SHOW) {
                when {
                    entry.tmdbId > 0 -> "show_tmdb_${entry.tmdbId}_${entry.airDate.take(10)}"
                    entry.traktId > 0 -> "show_trakt_${entry.traktId}_${entry.airDate.take(10)}"
                    else -> "show_title_${entry.title.trim().lowercase(Locale.US)}_${entry.airDate.take(10)}"
                }
            } else {
                "movie_${entry.id}"
            }
            buckets.getOrPut(key) { mutableListOf() }.add(entry)
        }
        return buckets.map { (groupKey, items) ->
            val ordered = items.sortedWith(
                compareBy<CalendarEntry> { it.seasonNumber ?: Int.MAX_VALUE }
                    .thenBy { it.episodeNumber ?: Int.MAX_VALUE }
                    .thenBy { it.firstAiredIso.ifBlank { "9999" } }
            )
            val lead = ordered.firstOrNull { !isEntryWatched(it, watchedEpisodeKeys, movieWatchedMap) }
                ?: ordered.first()
            CalendarDayGroup(
                groupKey = groupKey,
                primaryEntry = lead,
                entries = ordered
            )
        }
    }

    fun filterForWeek(
        entries: List<CalendarEntry>,
        weekMonday: LocalDate,
        mediaTypeFilter: String,
        showWatched: Boolean = true,
        premieresFinalesOnly: Boolean = false,
        hideCam: Boolean = false,
        watchedEpisodeKeys: Set<String> = emptySet(),
        movieWatchedMap: Map<String, Boolean> = emptyMap(),
        watchedFilter: WatchedFilterMode? = null,
        watchlistFilterEnabled: Boolean = false,
        selectedWatchlistIds: Set<String> = emptySet(),
        watchlistMembershipByKey: Map<String, Set<String>> = emptyMap(),
        watchlistMediaKeys: Set<String> = emptySet(),
        vseeLists: List<EmberWatchList> = emptyList(),
        traktWatchlistKeys: Set<String> = emptySet(),
        selectedStreamingServices: List<String> = emptyList()
    ): List<CalendarEntry> {
        val weekSunday = weekMonday.plusDays(6)
        val effectiveWatchedMode = watchedFilter ?: if (showWatched) {
            WatchedFilterMode.SHOW_WATCHED
        } else {
            WatchedFilterMode.HIDE_WATCHED
        }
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
                val watched = isEntryWatched(entry, watchedEpisodeKeys, movieWatchedMap)
                when (effectiveWatchedMode) {
                    WatchedFilterMode.SHOW_WATCHED -> true
                    WatchedFilterMode.HIDE_WATCHED -> !watched
                    WatchedFilterMode.SHOW_ONLY_WATCHED -> watched
                }
            }
            .filter { entry ->
                if (!premieresFinalesOnly) true else entry.isPremiereOrFinale
            }
            .filter { entry ->
                if (!watchlistFilterEnabled) true
                else isEntryInSelectedWatchlists(
                    entry = entry,
                    selectedWatchlistIds = selectedWatchlistIds,
                    watchlistMembershipByKey = watchlistMembershipByKey,
                    watchlistMediaKeys = watchlistMediaKeys,
                    vseeLists = vseeLists,
                    traktWatchlistKeys = traktWatchlistKeys
                )
            }
            .filter { entry ->
                if (selectedStreamingServices.isEmpty()) true
                else StreamingServiceCatalog.matchesAny(
                    itemServices = emptyList(),
                    itemNetworks = listOfNotNull(entry.network.takeIf { it.isNotBlank() }),
                    selectedServices = selectedStreamingServices
                )
            }
            .sortedWith(
                compareBy<CalendarEntry> { it.airDate }
                    .thenBy { it.firstAiredIso.ifBlank { "9999" } }
                    .thenBy { it.title.lowercase(Locale.US) }
            )
            .toList()
    }
}

private fun CalendarEntry.toQuickActionEmberCard(): EmberCard {
    val typeStr = if (mediaType == MediaType.SHOW) "show" else "movie"
    val idPart = if (tmdbId > 0) tmdbId.toString() else id
    return EmberCard(
        key = "$typeStr/$idPart",
        type = typeStr,
        title = title,
        poster = posterUrl,
        runtime = runtimeMinutes.takeIf { it > 0 },
        imdb = imdbRating.takeIf { it > 0.0 },
        networks = listOfNotNull(network.takeIf { it.isNotBlank() })
    )
}

/**
 * Full Android TV Release Calendar screen:
 * 1. Top Focused Preview Panel (compact 2:3 poster, episode/movie details, Main Cast chips,
 *    and Heat VOD / VOD Ultra / Mark Watched quick actions — with top-right clock clearance).
 * 2. Compact Single-Row Control & Filter Strip directly below preview panel (2-row fallback
 *    only when fontScale > 1.15f or width is constrained).
 * 3. Spacious 7-Column Weekly Grid (MON–SUN) with same-show daily grouping + count badges,
 *    or Day-Grouped Agenda view.
 */
@Composable
internal fun EmberCalendarSection(
    state: EmberUiState,
    onConnectTrakt: () -> Unit,
    onCancelPairing: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onRefreshTrakt: () -> Unit,
    onOpenCalendarEntry: (CalendarEntry) -> Unit = {},
    onLongPressCard: (EmberCard) -> Unit = {},
    onPreviousWeek: (() -> Unit)? = null,
    onToday: (() -> Unit)? = null,
    onNextWeek: (() -> Unit)? = null,
    onViewModeChange: ((String) -> Unit)? = null,
    onMediaTypeChange: ((String) -> Unit)? = null,
    onShowWatchedChange: ((Boolean) -> Unit)? = null,
    onWatchedFilterChange: ((WatchedFilterMode) -> Unit)? = null,
    onCycleWatchedFilter: (() -> Unit)? = null,
    onToggleWatchlistFilter: (() -> Unit)? = null,
    onApplyWatchlistSelection: ((Set<String>) -> Unit)? = null,
    onPremieresFinalesOnlyChange: ((Boolean) -> Unit)? = null,
    onOpenTraktFilters: (() -> Unit)? = null,
    onFocusCalendarEntry: ((CalendarEntry) -> Unit)? = null,
    onToggleEntryWatched: ((CalendarEntry) -> Unit)? = null,
    onWatchHeatVod: ((CalendarEntry) -> Unit)? = null,
    onWatchVodUltra: ((CalendarEntry) -> Unit)? = null,
    onOpenPersonProfile: ((Int, String, String?) -> Unit)? = null,
    onAutoRefreshCalendar: (String) -> Unit = {},
    modifier: Modifier = Modifier,
    todayOverride: LocalDate? = null
) {
    val today = todayOverride ?: remember { LocalDate.now() }

    // Support both ViewModel-driven state and standalone local state (for isolated tests/previews)
    var localWeekStartIso by remember(state.calendarWeekStartIso) {
        mutableStateOf(state.calendarWeekStartIso)
    }
    var localViewMode by remember(state.calendarViewMode) { mutableStateOf(state.calendarViewMode) }
    var localMediaType by remember(state.calendarMediaType) { mutableStateOf(state.calendarMediaType) }
    val initialWatchedMode = remember(state.calendarWatchedFilter, state.calendarShowWatched) {
        if (!state.calendarShowWatched && state.calendarWatchedFilter == WatchedFilterMode.SHOW_WATCHED) {
            WatchedFilterMode.HIDE_WATCHED
        } else {
            state.calendarWatchedFilter
        }
    }
    var localWatchedFilter by remember(initialWatchedMode) { mutableStateOf(initialWatchedMode) }
    var localPremieresOnly by remember(state.calendarPremieresFinalesOnly) {
        mutableStateOf(state.calendarPremieresFinalesOnly)
    }
    var localWatchlistEnabled by remember(state.calendarWatchlistFilterEnabled) {
        mutableStateOf(state.calendarWatchlistFilterEnabled)
    }
    var localSelectedWatchlistIds by remember(state.calendarSelectedWatchlistIds) {
        mutableStateOf(state.calendarSelectedWatchlistIds)
    }
    var showWatchlistPickerDialog by remember { mutableStateOf(false) }

    val effectiveWeekStartIso = if (onPreviousWeek != null) state.calendarWeekStartIso else localWeekStartIso
    val viewMode = if (onViewModeChange != null) state.calendarViewMode else localViewMode
    val mediaType = if (onMediaTypeChange != null) state.calendarMediaType else localMediaType
    val watchedFilter = if (onWatchedFilterChange != null || onCycleWatchedFilter != null) {
        state.calendarWatchedFilter
    } else if (onShowWatchedChange != null) {
        if (state.calendarShowWatched) WatchedFilterMode.SHOW_WATCHED else WatchedFilterMode.HIDE_WATCHED
    } else {
        localWatchedFilter
    }
    val premieresOnly = if (onPremieresFinalesOnlyChange != null) state.calendarPremieresFinalesOnly else localPremieresOnly
    val watchlistFilterEnabled = if (onToggleWatchlistFilter != null) state.calendarWatchlistFilterEnabled else localWatchlistEnabled
    val homeWatchlistIds = remember(state.homeRailConfigs, state.homeWatchlistRails) {
        state.homeEnabledWatchlistIds()
    }
    val effectiveSelectedWatchlistIds = remember(
        state.calendarSelectedWatchlistIds,
        localSelectedWatchlistIds,
        homeWatchlistIds,
        onApplyWatchlistSelection
    ) {
        val chosen = if (onApplyWatchlistSelection != null) state.calendarSelectedWatchlistIds else localSelectedWatchlistIds
        chosen ?: homeWatchlistIds
    }
    val hideCam = state.filters.hideCam
    val activeStreamingServices = remember(state.globalStreamingServices, state.filters.services) {
        if (state.globalStreamingServices.isNotEmpty()) state.globalStreamingServices
        else state.filters.services
    }

    val weekMonday = remember(effectiveWeekStartIso, state.traktCalendar, today) {
        CalendarWeekEngine.resolveEffectiveWeekMonday(
            explicitWeekStartIso = effectiveWeekStartIso,
            entries = state.traktCalendar,
            today = today
        )
    }
    val weekDays = remember(weekMonday) { CalendarWeekEngine.weekDates(weekMonday) }
    val activeRangeLabel = remember(weekMonday) { CalendarWeekEngine.formatCompactWeekRange(weekMonday) }

    val traktWatchlistKeys = remember(state.traktWatchlist) {
        buildSet {
            state.traktWatchlist.forEach { item ->
                add(item.emberCard.key)
                val tmdb = item.media.tmdbId
                if (tmdb > 0) {
                    if (item.media.isShow) {
                        add("tv_$tmdb")
                        add("show_$tmdb")
                        add("show/$tmdb")
                    } else {
                        add("movie_$tmdb")
                        add("movie/$tmdb")
                    }
                }
            }
        }
    }

    val filteredEntries = remember(
        state.traktCalendar,
        weekMonday,
        mediaType,
        watchedFilter,
        premieresOnly,
        hideCam,
        watchlistFilterEnabled,
        effectiveSelectedWatchlistIds,
        state.watchlistMembershipByKey,
        state.watchlistMediaKeys,
        state.vseeLists,
        traktWatchlistKeys,
        activeStreamingServices,
        state.watchedEpisodeKeys,
        state.movieWatchedMap
    ) {
        CalendarWeekEngine.filterForWeek(
            entries = state.traktCalendar,
            weekMonday = weekMonday,
            mediaTypeFilter = mediaType,
            showWatched = watchedFilter != WatchedFilterMode.HIDE_WATCHED,
            premieresFinalesOnly = premieresOnly,
            hideCam = hideCam,
            watchedEpisodeKeys = state.watchedEpisodeKeys,
            movieWatchedMap = state.movieWatchedMap,
            watchedFilter = watchedFilter,
            watchlistFilterEnabled = watchlistFilterEnabled,
            selectedWatchlistIds = effectiveSelectedWatchlistIds,
            watchlistMembershipByKey = state.watchlistMembershipByKey,
            watchlistMediaKeys = state.watchlistMediaKeys,
            vseeLists = state.vseeLists,
            traktWatchlistKeys = traktWatchlistKeys,
            selectedStreamingServices = activeStreamingServices
        )
    }

    val entriesByDate = remember(filteredEntries) {
        filteredEntries.groupBy { it.airDate.take(10) }
    }

    val groupsByDate = remember(entriesByDate, state.watchedEpisodeKeys, state.movieWatchedMap) {
        entriesByDate.mapValues { (_, dayEntries) ->
            CalendarWeekEngine.groupDayEntriesByShow(
                dayEntries = dayEntries,
                watchedEpisodeKeys = state.watchedEpisodeKeys,
                movieWatchedMap = state.movieWatchedMap
            )
        }
    }

    // Track focused calendar entry for the top preview panel (defaults to Today's lead grouped entry or week's first)
    val defaultPreviewEntry = remember(groupsByDate, weekDays, today) {
        val todayIso = today.toString()
        groupsByDate[todayIso]?.firstOrNull()?.primaryEntry
            ?: weekDays.firstNotNullOfOrNull { day -> groupsByDate[day.toString()]?.firstOrNull()?.primaryEntry }
    }
    var focusedEntryId by remember { mutableStateOf<String?>(null) }
    val focusedEntry = remember(focusedEntryId, filteredEntries, defaultPreviewEntry) {
        filteredEntries.firstOrNull { it.id == focusedEntryId } ?: defaultPreviewEntry
    }
    val focusedGroup = remember(focusedEntry, groupsByDate) {
        val entry = focusedEntry ?: return@remember null
        groupsByDate[entry.airDate.take(10)]?.firstOrNull { grp ->
            grp.entries.any { it.id == entry.id }
        }
    }

    // Automatically refresh the visible week when Calendar appears or week changes (cached/debounced in ViewModel)
    LaunchedEffect(weekMonday, state.isTraktConnected) {
        if (state.isTraktConnected) {
            onAutoRefreshCalendar(weekMonday.toString())
        }
    }

    // Hydrate Main Cast + episode overview lazily when focused entry changes
    LaunchedEffect(focusedEntry?.id) {
        focusedEntry?.let { onFocusCalendarEntry?.invoke(it) }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 4.dp)
            .testTag("ember_calendar_section"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (!state.isTraktConnected) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(end = GlobalClockHeaderClearanceEnd)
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

        // 1. TOP FOCUSED PREVIEW PANEL (Episode/Movie Details + Main Cast + Quick Actions)
        CalendarFocusedPreviewPanel(
            entry = focusedEntry,
            groupedCount = focusedGroup?.count ?: 1,
            isWatched = focusedEntry != null && CalendarWeekEngine.isEntryWatched(
                focusedEntry,
                state.watchedEpisodeKeys,
                state.movieWatchedMap
            ),
            previewSnapshot = focusedEntry?.let { entry ->
                if (entry.tmdbId > 0) {
                    val key = if (entry.mediaType == MediaType.SHOW) "tv_${entry.tmdbId}" else "movie_${entry.tmdbId}"
                    state.previewCastCache[key]
                } else null
            },
            episodeSnapshot = focusedEntry?.let { entry ->
                if (entry.mediaType == MediaType.SHOW && entry.tmdbId > 0 && entry.seasonNumber != null && entry.episodeNumber != null) {
                    state.episodePreviewCache["tv_${entry.tmdbId}_s${entry.seasonNumber}_e${entry.episodeNumber}"]
                } else null
            },
            onWatchHeatVod = { entry ->
                if (onWatchHeatVod != null) onWatchHeatVod(entry) else onOpenCalendarEntry(entry)
            },
            onWatchVodUltra = { entry ->
                if (onWatchVodUltra != null) onWatchVodUltra(entry) else onOpenCalendarEntry(entry)
            },
            onToggleWatched = { entry ->
                onToggleEntryWatched?.invoke(entry)
            },
            onOpenPersonProfile = { person ->
                onOpenPersonProfile?.invoke(person.id, person.name, person.profileUrl)
            }
        )

        // 2. COMPACT CONTROL & FILTER STRIP (Directly beneath preview panel, above grid)
        CalendarControlStrip(
            activeRangeLabel = activeRangeLabel,
            visibleCount = filteredEntries.size,
            viewMode = viewMode,
            mediaType = mediaType,
            watchedFilter = watchedFilter,
            watchlistFilterEnabled = watchlistFilterEnabled,
            selectedWatchlistCount = effectiveSelectedWatchlistIds.size,
            premieresFinalesOnly = premieresOnly,
            activeStreamingServices = activeStreamingServices,
            hideCamActive = hideCam,
            onSelectMediaType = { type ->
                if (onMediaTypeChange != null) onMediaTypeChange(type)
                else localMediaType = type
            },
            onToggleViewMode = {
                val next = if (viewMode == "agenda") "grid" else "agenda"
                if (onViewModeChange != null) onViewModeChange(next)
                else localViewMode = next
            },
            onToggleWatchlistFilter = {
                if (onToggleWatchlistFilter != null) onToggleWatchlistFilter()
                else localWatchlistEnabled = !localWatchlistEnabled
            },
            onLongPressWatchlistFilter = {
                showWatchlistPickerDialog = true
            },
            onCycleWatchedFilter = {
                when {
                    onCycleWatchedFilter != null -> onCycleWatchedFilter()
                    onWatchedFilterChange != null -> onWatchedFilterChange(watchedFilter.next())
                    onShowWatchedChange != null -> onShowWatchedChange(watchedFilter == WatchedFilterMode.HIDE_WATCHED)
                    else -> localWatchedFilter = localWatchedFilter.next()
                }
            },
            onTogglePremieresFinales = {
                val next = !premieresOnly
                if (onPremieresFinalesOnlyChange != null) onPremieresFinalesOnlyChange(next)
                else localPremieresOnly = next
            },
            onOpenTraktFilters = onOpenTraktFilters,
            onSync = onRefreshTrakt,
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
            }
        )

        if (state.isTraktSyncing || state.isCalendarLoading) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .testTag("calendar_loading_bar")
            )
        }

        // 3. 7-COLUMN WEEKLY CALENDAR GRID (MON–SUN) OR DAY-GROUPED AGENDA
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (filteredEntries.isEmpty() && !state.isTraktSyncing && !state.isCalendarLoading) {
                CalendarEmptyState(
                    activeRangeLabel = activeRangeLabel,
                    mediaType = mediaType,
                    premieresOnly = premieresOnly,
                    watchedFilter = watchedFilter,
                    watchlistFilterEnabled = watchlistFilterEnabled,
                    activeStreamingServices = activeStreamingServices
                )
            } else if (viewMode == "agenda") {
                DayGroupedAgendaView(
                    weekDays = weekDays,
                    groupsByDate = groupsByDate,
                    today = today,
                    watchedFilter = watchedFilter,
                    watchedEpisodeKeys = state.watchedEpisodeKeys,
                    movieWatchedMap = state.movieWatchedMap,
                    onFocusEntry = { entry -> focusedEntryId = entry.id },
                    onOpenEntry = onOpenCalendarEntry,
                    onLongPressEntry = { onLongPressCard(it.toQuickActionEmberCard()) }
                )
            } else {
                WeeklyCalendarGridView(
                    weekDays = weekDays,
                    groupsByDate = groupsByDate,
                    today = today,
                    watchedFilter = watchedFilter,
                    watchedEpisodeKeys = state.watchedEpisodeKeys,
                    movieWatchedMap = state.movieWatchedMap,
                    onFocusEntry = { entry -> focusedEntryId = entry.id },
                    onOpenEntry = onOpenCalendarEntry,
                    onLongPressEntry = { onLongPressCard(it.toQuickActionEmberCard()) }
                )
            }
        }
    }

    if (showWatchlistPickerDialog) {
        CalendarWatchlistPickerDialog(
            watchlists = state.unifiedWatchlists,
            homeEnabledIds = homeWatchlistIds,
            initialSelectedIds = effectiveSelectedWatchlistIds,
            onApply = { selectedIds ->
                showWatchlistPickerDialog = false
                if (onApplyWatchlistSelection != null) {
                    onApplyWatchlistSelection(selectedIds)
                } else {
                    localSelectedWatchlistIds = selectedIds
                    localWatchlistEnabled = selectedIds.isNotEmpty()
                }
            },
            onDismiss = { showWatchlistPickerDialog = false }
        )
    }
}

@Composable
private fun CalendarFocusedPreviewPanel(
    entry: CalendarEntry?,
    groupedCount: Int,
    isWatched: Boolean,
    previewSnapshot: PreviewMetadataSnapshot?,
    episodeSnapshot: PreviewMetadataSnapshot?,
    onWatchHeatVod: (CalendarEntry) -> Unit,
    onWatchVodUltra: (CalendarEntry) -> Unit,
    onToggleWatched: (CalendarEntry) -> Unit,
    onOpenPersonProfile: (EpisodeCastMember) -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.30f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("calendar_focused_preview_panel")
    ) {
        if (entry == null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = GlobalClockHeaderClearanceEnd),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.CalendarMonth,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Column {
                    Text(
                        text = "Release Calendar",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Text(
                        text = "Focus any episode or movie below to preview plot, Main Cast, and quick-play actions.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            return@Surface
        }

        val posterUrl = entry.posterUrl?.takeIf { it.isNotBlank() }
            ?: previewSnapshot?.posterUrl?.takeIf { it.isNotBlank() }
            ?: entry.stillUrl?.takeIf { it.isNotBlank() }
            ?: entry.backdropUrl?.takeIf { it.isNotBlank() }

        val headline = remember(entry) {
            if (entry.mediaType == MediaType.SHOW) {
                buildString {
                    entry.codeLabel?.let { append(it) }
                    if (entry.episodeTitle.isNotBlank()) {
                        if (isNotEmpty()) append(" ")
                        append(entry.episodeTitle)
                    }
                    if (isEmpty()) append(entry.title)
                }
            } else {
                entry.title
            }
        }

        val synopsis = remember(entry, episodeSnapshot, previewSnapshot) {
            episodeSnapshot?.overview?.takeIf { it.isNotBlank() }
                ?: entry.overview.takeIf { it.isNotBlank() }
                ?: previewSnapshot?.overview?.takeIf { it.isNotBlank() }
                ?: "Synced from your Trakt.tv schedule. Press OK on any calendar entry to open full details."
        }

        // Main Cast first, crew excluded (billing-ordered from TMDB credits)
        val mainCast = remember(previewSnapshot, episodeSnapshot) {
            val showCast = previewSnapshot?.mainCast.orEmpty()
            val epCast = episodeSnapshot?.mainCast.orEmpty()
            if (showCast.isNotEmpty()) showCast else epCast
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Compact 2:3 Poster Thumbnail
            Box(
                modifier = Modifier
                    .width(86.dp)
                    .aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .testTag("calendar_preview_poster"),
                contentAlignment = Alignment.Center
            ) {
                if (!posterUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = posterUrl,
                        contentDescription = entry.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = if (entry.mediaType == MediaType.SHOW) Icons.Default.Tv else Icons.Default.Movie,
                        contentDescription = entry.title,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(30.dp)
                    )
                }
            }

            // Right Details + Main Cast + Quick Actions
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // Eyebrow Row (clear of persistent top-right Date & Time pill)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = GlobalClockHeaderClearanceEnd),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (entry.mediaType == MediaType.SHOW) {
                            entry.title.uppercase(Locale.US)
                        } else {
                            "MOVIE"
                        },
                        style = MaterialTheme.typography.labelSmall.copy(
                            letterSpacing = 1.sp,
                            fontWeight = FontWeight.ExtraBold
                        ),
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("calendar_preview_parent_title")
                    )

                    if (entry.airTimeLabel.isNotBlank()) {
                        CalendarBadgePill(text = entry.airTimeLabel, color = MaterialTheme.colorScheme.primary)
                    }
                    if (entry.network.isNotBlank()) {
                        CalendarBadgePill(text = entry.network, color = MaterialTheme.colorScheme.secondary)
                    }
                    entry.premiereOrFinaleLabel?.let { flag ->
                        CalendarBadgePill(
                            text = flag,
                            color = if (entry.isFinale) FinaleMagenta else PremiereGold
                        )
                    }
                    if (groupedCount > 1) {
                        CalendarBadgePill(
                            text = "$groupedCount episodes today",
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                // Episode Code & Title (or Movie Title)
                Text(
                    text = headline,
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp),
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .padding(end = GlobalClockHeaderClearanceEnd)
                        .testTag("calendar_preview_headline")
                )

                // Multi-line Plot Synopsis
                Text(
                    text = synopsis,
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 16.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("calendar_preview_synopsis")
                )

                // Main Cast Horizontal Row (clickable actor chips)
                if (mainCast.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusGroup(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Main Cast",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("calendar_preview_cast_row")
                        ) {
                            items(
                                items = mainCast.take(8),
                                key = { "${it.id}_${it.name}_${it.order}" }
                            ) { member ->
                                val chipLabel = if (member.character.isNotBlank()) {
                                    "${member.name} (${member.character})"
                                } else {
                                    member.name
                                }
                                val castShape = RoundedCornerShape(14.dp)
                                Surface(
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                                    shape = castShape,
                                    border = BorderStroke(
                                        1.dp,
                                        MaterialTheme.colorScheme.outline.copy(alpha = 0.32f)
                                    ),
                                    modifier = Modifier
                                        .tvSelectionOutline(shape = castShape, focusScale = 1.0f)
                                        .clickable { onOpenPersonProfile(member) }
                                        .testTag("calendar_preview_cast_chip_${member.id}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Person,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(12.dp)
                                        )
                                        Text(
                                            text = chipLabel,
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Quick-Action Controls Row: Heat | Ultra | Mark Watched / Watched
                val actionBtnShape = RoundedCornerShape(18.dp)
                CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp)
                        .focusGroup(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = { onWatchHeatVod(entry) },
                        shape = actionBtnShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier
                            .heightIn(min = 34.dp)
                            .tvSelectionOutline(shape = actionBtnShape, focusScale = 1.0f)
                            .testTag("calendar_preview_watch_heat_vod")
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "Watch on Heat",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }

                    Button(
                        onClick = { onWatchVodUltra(entry) },
                        shape = actionBtnShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.secondary,
                            contentColor = MaterialTheme.colorScheme.onSecondary
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier
                            .heightIn(min = 34.dp)
                            .tvSelectionOutline(shape = actionBtnShape, focusScale = 1.0f)
                            .testTag("calendar_preview_watch_vod_ultra")
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "Watch on Ultra",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }

                    OutlinedButton(
                        onClick = { onToggleWatched(entry) },
                        shape = actionBtnShape,
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (isWatched) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
                        ),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = if (isWatched) MaterialTheme.colorScheme.tertiary.copy(alpha = 0.22f) else Color.Transparent,
                            contentColor = if (isWatched) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier
                            .heightIn(min = 34.dp)
                            .tvSelectionOutline(shape = actionBtnShape, focusScale = 1.0f)
                            .testTag("calendar_preview_mark_watched")
                    ) {
                        Icon(
                            imageVector = if (isWatched) Icons.Default.CheckCircle else Icons.Default.CheckCircleOutline,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (isWatched) "Watched" else "Mark Watched",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CalendarControlStrip(
    activeRangeLabel: String,
    visibleCount: Int,
    viewMode: String,
    mediaType: String,
    watchedFilter: WatchedFilterMode,
    watchlistFilterEnabled: Boolean,
    selectedWatchlistCount: Int,
    premieresFinalesOnly: Boolean,
    activeStreamingServices: List<String>,
    hideCamActive: Boolean,
    onSelectMediaType: (String) -> Unit,
    onToggleViewMode: () -> Unit,
    onToggleWatchlistFilter: () -> Unit,
    onLongPressWatchlistFilter: () -> Unit,
    onCycleWatchedFilter: () -> Unit,
    onTogglePremieresFinales: () -> Unit,
    onOpenTraktFilters: (() -> Unit)?,
    onSync: () -> Unit,
    onPreviousWeek: () -> Unit,
    onToday: () -> Unit,
    onNextWeek: () -> Unit
) {
    val fontScale = LocalDensity.current.fontScale

    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("calendar_control_top_bar")
    ) {
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            val useTwoRowFallback = fontScale > 1.15f || maxWidth < 860.dp

            val controlsContent: @Composable () -> Unit = {
                // 1. Media Type chips: All | Shows | Movies
                Surface(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(9.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 2.dp, vertical = 1.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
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

                // 2. Layout Toggle Chip: Grid / Agenda
                val controlChipShape = RoundedCornerShape(9.dp)
                val controlBtnShape = RoundedCornerShape(15.dp)
                val isAgenda = viewMode == "agenda"
                TvSelectableChip(
                    label = if (isAgenda) "Agenda" else "Grid",
                    selected = true,
                    onClick = onToggleViewMode,
                    shape = controlChipShape,
                    minHeight = 30.dp,
                    contentPadding = PaddingValues(horizontal = 9.dp, vertical = 5.dp),
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    selectedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.65f),
                    leadingIcon = {
                        Icon(
                            imageVector = if (isAgenda) Icons.Default.ViewAgenda else Icons.Default.GridView,
                            contentDescription = null,
                            modifier = Modifier.size(13.dp)
                        )
                    },
                    modifier = Modifier.testTag(if (isAgenda) "calendar_view_grid" else "calendar_view_agenda")
                )

                // 3. Watchlist Chip (Short-Press toggles Home rails; Long-Press opens checklist)
                TvSelectableChip(
                    label = if (watchlistFilterEnabled && selectedWatchlistCount > 0) {
                        "Watchlist ($selectedWatchlistCount)"
                    } else {
                        "Watchlist"
                    },
                    selected = watchlistFilterEnabled,
                    onClick = onToggleWatchlistFilter,
                    shape = controlChipShape,
                    minHeight = 30.dp,
                    contentPadding = PaddingValues(horizontal = 9.dp, vertical = 5.dp),
                    selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f),
                    selectedContentColor = MaterialTheme.colorScheme.onSurface,
                    selectedBorderColor = MaterialTheme.colorScheme.primary,
                    leadingIcon = {
                        Icon(
                            imageVector = if (watchlistFilterEnabled) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                            contentDescription = null,
                            tint = if (watchlistFilterEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(13.dp)
                        )
                    },
                    modifier = Modifier
                        .tvLongPressOk(onLongPress = onLongPressWatchlistFilter)
                        .testTag("calendar_toggle_watchlist")
                )

                // 4. 3-Option Watched Filter Cycler: Show Watched | Hide Watched | Show Only Watched
                val watchedTint = when (watchedFilter) {
                    WatchedFilterMode.SHOW_WATCHED -> MaterialTheme.colorScheme.onSurfaceVariant
                    WatchedFilterMode.HIDE_WATCHED -> PremiereGold
                    WatchedFilterMode.SHOW_ONLY_WATCHED -> MaterialTheme.colorScheme.tertiary
                }
                TvSelectableChip(
                    label = watchedFilter.label,
                    selected = watchedFilter != WatchedFilterMode.SHOW_WATCHED,
                    onClick = onCycleWatchedFilter,
                    shape = controlChipShape,
                    minHeight = 30.dp,
                    contentPadding = PaddingValues(horizontal = 9.dp, vertical = 5.dp),
                    selectedContainerColor = watchedTint.copy(alpha = 0.22f),
                    selectedContentColor = MaterialTheme.colorScheme.onSurface,
                    selectedBorderColor = watchedTint.copy(alpha = 0.75f),
                    leadingIcon = {
                        Icon(
                            imageVector = when (watchedFilter) {
                                WatchedFilterMode.HIDE_WATCHED -> Icons.Default.VisibilityOff
                                WatchedFilterMode.SHOW_ONLY_WATCHED -> Icons.Default.CheckCircle
                                WatchedFilterMode.SHOW_WATCHED -> Icons.Default.Visibility
                            },
                            contentDescription = null,
                            tint = watchedTint,
                            modifier = Modifier.size(13.dp)
                        )
                    },
                    modifier = Modifier.testTag("calendar_toggle_watched")
                )

                // 5. Key Episodes Chip (Premieres & Finales)
                TvSelectableChip(
                    label = "Key Episodes",
                    selected = premieresFinalesOnly,
                    onClick = onTogglePremieresFinales,
                    shape = controlChipShape,
                    minHeight = 30.dp,
                    contentPadding = PaddingValues(horizontal = 9.dp, vertical = 5.dp),
                    selectedContainerColor = PremiereGold.copy(alpha = 0.22f),
                    selectedContentColor = MaterialTheme.colorScheme.onSurface,
                    selectedBorderColor = PremiereGold.copy(alpha = 0.75f),
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = if (premieresFinalesOnly) PremiereGold else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(13.dp)
                        )
                    },
                    modifier = Modifier.testTag("calendar_toggle_premieres_finales")
                )

                // 6. Global Services / Filters Drawer Trigger
                if (onOpenTraktFilters != null) {
                    val hasServices = activeStreamingServices.isNotEmpty()
                    TvSelectableChip(
                        label = if (hasServices) "Services (${activeStreamingServices.size})" else "Filters",
                        selected = hasServices,
                        onClick = onOpenTraktFilters,
                        shape = controlChipShape,
                        minHeight = 30.dp,
                        contentPadding = PaddingValues(horizontal = 9.dp, vertical = 5.dp),
                        selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f),
                        selectedContentColor = MaterialTheme.colorScheme.onSurface,
                        selectedBorderColor = MaterialTheme.colorScheme.primary,
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Tune,
                                contentDescription = "Open Filters",
                                tint = if (hasServices) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(13.dp)
                            )
                        },
                        modifier = Modifier.testTag("calendar_open_filters_button")
                    )
                }

                // 7. Sync Chip
                OutlinedButton(
                    onClick = onSync,
                    shape = controlBtnShape,
                    contentPadding = PaddingValues(horizontal = 9.dp, vertical = 2.dp),
                    modifier = Modifier
                        .heightIn(min = 30.dp)
                        .tvSelectionOutline(shape = controlBtnShape, focusScale = 1.0f)
                        .testTag("calendar_sync_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Sync,
                        contentDescription = "Sync calendar",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(Modifier.width(3.dp))
                    Text(
                        text = "Sync",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                // 8. Week Navigation (<, Today, >) + Active Range & Count
                OutlinedButton(
                    onClick = onPreviousWeek,
                    shape = controlBtnShape,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                    modifier = Modifier
                        .heightIn(min = 30.dp)
                        .tvSelectionOutline(shape = controlBtnShape, focusScale = 1.0f)
                        .testTag("calendar_prev_week")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = "Previous Week",
                        modifier = Modifier.size(15.dp)
                    )
                }

                OutlinedButton(
                    onClick = onToday,
                    shape = controlBtnShape,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier
                        .heightIn(min = 30.dp)
                        .tvSelectionOutline(shape = controlBtnShape, focusScale = 1.0f)
                        .testTag("calendar_today")
                ) {
                    Icon(
                        imageVector = Icons.Default.Today,
                        contentDescription = null,
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(Modifier.width(3.dp))
                    Text("Today", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                }

                OutlinedButton(
                    onClick = onNextWeek,
                    shape = controlBtnShape,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                    modifier = Modifier
                        .heightIn(min = 30.dp)
                        .tvSelectionOutline(shape = controlBtnShape, focusScale = 1.0f)
                        .testTag("calendar_next_week")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "Next Week",
                        modifier = Modifier.size(15.dp)
                    )
                }

                Surface(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                    modifier = Modifier.testTag("calendar_active_range")
                ) {
                    Text(
                        text = "$activeRangeLabel ($visibleCount)",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                    )
                }

                if (hideCamActive) {
                    Surface(
                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                        modifier = Modifier.testTag("calendar_cam_filtered_badge")
                    ) {
                        Text(
                            text = "No CAM",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            if (useTwoRowFallback) {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp)
                        .focusGroup(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    controlsContent()
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(vertical = 2.dp)
                        .focusGroup(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    controlsContent()
                }
            }
        }
        }
    }
}

@Composable
private fun CalendarWatchlistPickerDialog(
    watchlists: List<UnifiedWatchlistSummary>,
    homeEnabledIds: Set<String>,
    initialSelectedIds: Set<String>,
    onApply: (Set<String>) -> Unit,
    onDismiss: () -> Unit
) {
    var selected by remember(initialSelectedIds, homeEnabledIds) {
        mutableStateOf(if (initialSelectedIds.isNotEmpty()) initialSelectedIds else homeEnabledIds)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("calendar_watchlist_picker_dialog"),
        title = {
            Text(
                text = "Filter Calendar by Watchlists",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Watchlists enabled as Home rails are pre-checked. Toggle any list below:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (watchlists.isEmpty()) {
                    Text(
                        text = "No watchlists available yet. Create or sync a watchlist under Lists.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 280.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(watchlists, key = { it.id }) { wl ->
                            val isChecked = wl.id in selected
                            val isHomeRail = wl.id in homeEnabledIds
                            Surface(
                                color = if (isChecked) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .tvSelectionOutline(shape = RoundedCornerShape(10.dp), focusScale = 1.0f)
                                    .clickable {
                                        selected = if (isChecked) selected - wl.id else selected + wl.id
                                    }
                                    .testTag("calendar_watchlist_option_${wl.id}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Checkbox(
                                        checked = isChecked,
                                        onCheckedChange = { checked ->
                                            selected = if (checked) selected + wl.id else selected - wl.id
                                        }
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = wl.cleanName,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = buildString {
                                                append("${wl.itemCount} titles")
                                                if (isHomeRail) append(" • Home Rail")
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(
                    onClick = { selected = homeEnabledIds },
                    modifier = Modifier
                        .tvSelectionOutline(shape = RoundedCornerShape(18.dp))
                        .testTag("calendar_watchlist_reset_home")
                ) {
                    Text("Home Rails")
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .tvSelectionOutline(shape = RoundedCornerShape(18.dp))
                        .testTag("calendar_watchlist_cancel")
                ) {
                    Text("Cancel")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onApply(selected) },
                modifier = Modifier
                    .tvSelectionOutline(shape = RoundedCornerShape(18.dp))
                    .testTag("calendar_watchlist_apply")
            ) {
                Text(if (selected.isEmpty()) "Show All" else "Apply (${selected.size})")
            }
        }
    )
}

@Composable
private fun CalendarSegmentChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    tag: String,
    icon: ImageVector? = null
) {
    TvSelectableChip(
        label = label,
        selected = selected,
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        minHeight = 28.dp,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
        selectedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        selectedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
        unselectedContainerColor = Color.Transparent,
        unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        unselectedBorderColor = Color.Transparent,
        leadingIcon = if (icon != null) {
            {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(12.dp)
                )
            }
        } else null,
        modifier = Modifier.testTag(tag)
    )
}

/**
 * 7-Column Weekly Grid (Monday through Sunday) with same-show daily grouping and overflow badges.
 */
@Composable
private fun WeeklyCalendarGridView(
    weekDays: List<LocalDate>,
    groupsByDate: Map<String, List<CalendarDayGroup>>,
    today: LocalDate,
    watchedFilter: WatchedFilterMode,
    watchedEpisodeKeys: Set<String>,
    movieWatchedMap: Map<String, Boolean>,
    onFocusEntry: (CalendarEntry) -> Unit,
    onOpenEntry: (CalendarEntry) -> Unit,
    onLongPressEntry: (CalendarEntry) -> Unit = {}
) {
    Row(
        modifier = Modifier
            .fillMaxSize()
            .testTag("calendar_weekly_grid"),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        weekDays.forEach { day ->
            val iso = day.toString()
            val dayGroups = groupsByDate[iso].orEmpty()
            val totalDayCount = dayGroups.sumOf { it.count }
            val isToday = day == today

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (isToday) MaterialTheme.colorScheme.primary.copy(alpha = 0.13f)
                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.38f)
                    )
                    .padding(6.dp)
                    .testTag(CalendarWeekEngine.dayColumnTag(day)),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Day Column Header (e.g. MON Dec 7 .. TUE Dec 8 highlighted .. SUN Dec 13)
                Surface(
                    color = if (isToday) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("calendar_day_header_$iso")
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
                        if (totalDayCount > 0) {
                            Surface(
                                color = if (isToday) Color.Black.copy(alpha = 0.25f)
                                else MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                                shape = CircleShape
                            ) {
                                Text(
                                    text = "$totalDayCount",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    fontWeight = FontWeight.Bold,
                                    color = if (isToday) Color.White else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                }

                // Day Entries List with generous top & horizontal contentPadding so the first card's
                // focus outline is never clipped beneath the date header.
                if (dayGroups.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        Text(
                            text = "No airings",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.48f),
                            modifier = Modifier.padding(top = 12.dp)
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = 8.dp, bottom = 8.dp, start = 3.dp, end = 3.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(dayGroups, key = { it.groupKey }) { group ->
                            val entry = group.primaryEntry
                            val allWatched = group.entries.all {
                                CalendarWeekEngine.isEntryWatched(it, watchedEpisodeKeys, movieWatchedMap)
                            }
                            WeeklyGridCellCard(
                                entry = entry,
                                groupCount = group.count,
                                isWatched = allWatched,
                                dimWatchedCard = watchedFilter == WatchedFilterMode.SHOW_WATCHED,
                                onFocused = { onFocusEntry(entry) },
                                onClick = { onOpenEntry(entry) },
                                onLongPress = { onLongPressEntry(entry) }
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
    groupCount: Int,
    isWatched: Boolean,
    dimWatchedCard: Boolean,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    onLongPress: () -> Unit = {}
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val dimForWatched = isWatched && dimWatchedCard
    val shape = RoundedCornerShape(10.dp)

    Surface(
        color = if (focused) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
        shape = shape,
        border = BorderStroke(
            width = 1.dp,
            color = when {
                focused -> Color.Transparent
                entry.isPremiereOrFinale -> (if (entry.isFinale) FinaleMagenta else PremiereGold).copy(alpha = 0.65f)
                else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { if (it.isFocused) onFocused() }
            .tvFocusBorderOverlay(
                focused = focused,
                shape = shape,
                focusedStrokeWidth = 2.dp,
                focusScale = 1.0f
            )
            .clip(shape)
            .tvLongPressOk(onLongPress = onLongPress)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .testTag("trakt_calendar_${entry.id}")
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(if (dimForWatched) 0.52f else 1f)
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
                            color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.22f),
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

                // Premiere / Finale Tag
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

                // Show/Movie Title + Overflow Count Badge when multiple same-show episodes air on this day
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = entry.title,
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp),
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (groupCount > 1) {
                        Spacer(Modifier.width(4.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.primary,
                            shape = CircleShape,
                            modifier = Modifier.testTag("calendar_group_count_${entry.id}")
                        ) {
                            Text(
                                text = "$groupCount",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                }

                // S01 : E04 + Episode Title (Heat / Ultra chips intentionally omitted from calendar grid)
                val epLine = buildString {
                    entry.codeLabel?.let { append(it) }
                    if (entry.episodeTitle.isNotBlank()) {
                        if (isNotEmpty()) append(" ")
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
            }

            // Watched Green Checkmark Badge
            if (isWatched) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .size(17.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.80f))
                        .testTag("calendar_watched_badge_${entry.id}"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = "Watched",
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }
    }
}

/**
 * Day-Grouped Agenda view: vertical list grouped by day headers with grouped show count badges.
 */
@Composable
private fun DayGroupedAgendaView(
    weekDays: List<LocalDate>,
    groupsByDate: Map<String, List<CalendarDayGroup>>,
    today: LocalDate,
    watchedFilter: WatchedFilterMode,
    watchedEpisodeKeys: Set<String>,
    movieWatchedMap: Map<String, Boolean>,
    onFocusEntry: (CalendarEntry) -> Unit,
    onOpenEntry: (CalendarEntry) -> Unit,
    onLongPressEntry: (CalendarEntry) -> Unit = {}
) {
    val activeDays = remember(weekDays, groupsByDate) {
        weekDays.filter { !groupsByDate[it.toString()].isNullOrEmpty() }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("calendar_agenda_list"),
        contentPadding = PaddingValues(top = 8.dp, bottom = 10.dp, start = 3.dp, end = 3.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        activeDays.forEach { day ->
            val iso = day.toString()
            val dayGroups = groupsByDate[iso].orEmpty()
            val totalReleases = dayGroups.sumOf { it.count }
            val isToday = day == today

            item(key = "header_$iso") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 4.dp)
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
                        text = "$totalReleases ${if (totalReleases == 1) "release" else "releases"}",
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

            items(dayGroups, key = { it.groupKey }) { group ->
                val entry = group.primaryEntry
                val allWatched = group.entries.all {
                    CalendarWeekEngine.isEntryWatched(it, watchedEpisodeKeys, movieWatchedMap)
                }
                AgendaTextOnlyCard(
                    entry = entry,
                    groupCount = group.count,
                    isWatched = allWatched,
                    dimWatchedCard = watchedFilter == WatchedFilterMode.SHOW_WATCHED,
                    onFocused = { onFocusEntry(entry) },
                    onClick = { onOpenEntry(entry) },
                    onLongPress = { onLongPressEntry(entry) }
                )
            }
        }
    }
}

@Composable
private fun AgendaTextOnlyCard(
    entry: CalendarEntry,
    groupCount: Int,
    isWatched: Boolean,
    dimWatchedCard: Boolean,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    onLongPress: () -> Unit = {}
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val dimForWatched = isWatched && dimWatchedCard
    val shape = RoundedCornerShape(12.dp)

    Surface(
        color = if (focused) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
        shape = shape,
        border = BorderStroke(
            width = 1.dp,
            color = if (focused) Color.Transparent else MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { if (it.isFocused) onFocused() }
            .tvFocusBorderOverlay(
                focused = focused,
                shape = shape,
                focusedStrokeWidth = 2.dp,
                focusScale = 1.0f
            )
            .clip(shape)
            .tvLongPressOk(onLongPress = onLongPress)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .testTag("trakt_calendar_${entry.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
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
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    entry.premiereOrFinaleLabel?.let { flag ->
                        CalendarBadgePill(
                            text = flag,
                            color = if (entry.isFinale) FinaleMagenta else PremiereGold
                        )
                    }
                    if (groupCount > 1) {
                        Surface(
                            color = MaterialTheme.colorScheme.primary,
                            shape = CircleShape,
                            modifier = Modifier.testTag("calendar_group_count_${entry.id}")
                        ) {
                            Text(
                                text = "$groupCount",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }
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
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val epSubtitle = buildString {
                        entry.codeLabel?.let { append(it) }
                        if (entry.episodeTitle.isNotBlank()) {
                            if (isNotEmpty()) append(" ")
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
                    text = entry.overview.ifBlank { "Synced from your Trakt.tv calendar • Press OK to open details." },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.width(120.dp)
            ) {
                AvailabilityBadgeRow(entry = entry)
                if (entry.runtimeMinutes > 0) {
                    Text(
                        text = "${entry.runtimeMinutes} min",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (isWatched) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.testTag("calendar_watched_badge_${entry.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = "Watched",
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Watched",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    }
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
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                shape = RoundedCornerShape(4.dp),
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)),
                modifier = Modifier.testTag("${tagPrefix}_heat_vod_${entry.id}")
            ) {
                Text(
                    text = "Heat",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = fontSize),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = padH, vertical = padV)
                )
            }
        }
        if (hasUltra) {
            Surface(
                color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.24f),
                shape = RoundedCornerShape(4.dp),
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.7f)),
                modifier = Modifier.testTag("${tagPrefix}_vod_ultra_${entry.id}")
            ) {
                Text(
                    text = "Ultra",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = fontSize),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = padH, vertical = padV)
                )
            }
        }
        if (!hasHeat && !hasUltra) {
            val statusText = if (entry.isReleased) "Aired" else "Coming Soon"
            val statusColor = if (entry.isReleased) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
            Surface(
                color = statusColor.copy(alpha = 0.16f),
                shape = RoundedCornerShape(4.dp)
            ) {
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = fontSize),
                    fontWeight = FontWeight.SemiBold,
                    color = statusColor,
                    maxLines = 1,
                    softWrap = false,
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
    watchedFilter: WatchedFilterMode,
    watchlistFilterEnabled: Boolean,
    activeStreamingServices: List<String>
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
                    if (premieresOnly) add("Key Episodes")
                    if (watchedFilter != WatchedFilterMode.SHOW_WATCHED) add(watchedFilter.label)
                    if (watchlistFilterEnabled) add("Watchlist Only")
                    if (activeStreamingServices.isNotEmpty()) add("Services: ${activeStreamingServices.joinToString(", ")}")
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
