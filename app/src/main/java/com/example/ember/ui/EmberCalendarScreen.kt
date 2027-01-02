package com.example.ember.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.repository.CamVideoDetector
import com.example.data.repository.EpisodeMilestoneTagger
import com.example.data.repository.EpisodeCastMember
import com.example.data.repository.PreviewMetadataSnapshot
import com.example.ember.DrillDownReturnTarget
import com.example.ember.EmberCard
import com.example.ember.EmberScreen
import com.example.ember.EmberUiState
import com.example.ember.EmberWatchList
import com.example.ember.PlayTarget
import com.example.ember.StreamingServiceCatalog
import com.example.ember.UnifiedWatchlistSummary
import com.example.ember.VodAvailability
import com.example.ember.WatchedFilterMode
import com.example.ember.resolveReturnFocusIndex
import com.example.model.CalendarEntry
import com.example.model.MediaType
import kotlinx.coroutines.delay
import com.example.ui.StyleKitIcon
import com.example.ui.StyleKitIconToken
import com.example.ui.StyleKitIcons
import com.example.ui.components.AttachedFocusRequester
import com.example.ui.components.TvSelectableChip
import com.example.ui.components.attachMainPaneEntryFocus
import com.example.ui.components.attachSafeFocusRequester
import com.example.ui.components.requestFocusForKeyAfterFrames
import com.example.ui.components.safeRequestFocus
import com.example.ui.components.safeRequestFocusAfterFrame
import com.example.ui.components.tvFocusBorderOverlay
import com.example.ui.components.tvSelectionOutline
import com.example.ui.theme.EmeraldWatched
import com.example.ui.theme.TraktViolet
import com.example.ui.theme.TrakrDropdownOption
import com.example.ui.theme.TrakrDropdownSelector
import com.example.ui.theme.TrakrIconOnlyChip
import com.example.ui.theme.TrakrIconToken
import com.example.ui.theme.TrakrOriginatingServiceBadge
import com.example.ui.theme.TrakrStyle
import com.example.ui.theme.TrakrStyleIcon
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

private val PremiereGold = Color(0xFFF59E0B)
private val FinaleMagenta = Color(0xFFEC4899)

internal val CalendarCompactHeroPosterWidth: Dp = 104.dp
internal val CalendarCompactHeroPosterHeight: Dp = 156.dp
internal val CalendarCompactHeroFixedHeight: Dp = 164.dp

internal val CalendarToolbarActiveFill: Color = TraktViolet.copy(alpha = 0.22f)
internal val CalendarToolbarActiveBorder: Color = TraktViolet.copy(alpha = 0.85f)
internal val CalendarToolbarInactiveFill: Color = Color(0xFF151C27).copy(alpha = 0.72f)

/**
 * Pure Calendar hero metadata formatter for year-span (`startYear - endYear` / `startYear - ?`),
 * seasons-available count, and concise `ENDED` / `CANCELED` status badges.
 */
internal object CalendarHeroMetadataFormatter {
    fun resolveEndedOrCanceledBadge(
        entry: CalendarEntry,
        previewSnapshot: PreviewMetadataSnapshot?
    ): String? {
        if (entry.mediaType != MediaType.SHOW) return null
        val rawStatus = previewSnapshot?.showStatus?.takeIf { it.isNotBlank() } ?: entry.showStatus
        return EpisodeMilestoneTagger.resolveShowEndedOrCanceledBadge(rawStatus)
    }

    fun formatYearSpan(
        entry: CalendarEntry,
        previewSnapshot: PreviewMetadataSnapshot?
    ): String? {
        val fallbackYear = entry.airDate.trim().take(4).toIntOrNull()
        val startYear = previewSnapshot?.firstAirYear ?: fallbackYear ?: return null
        if (entry.mediaType == MediaType.MOVIE) {
            return startYear.toString()
        }
        val endedOrCanceled = resolveEndedOrCanceledBadge(entry, previewSnapshot)
        return if (endedOrCanceled != null) {
            val endYear = previewSnapshot?.lastAirYear?.takeIf { it >= startYear }
                ?: fallbackYear?.takeIf { it >= startYear }
                ?: startYear
            "$startYear - $endYear"
        } else {
            "$startYear - ?"
        }
    }

    fun formatSeasonsAvailable(
        entry: CalendarEntry,
        previewSnapshot: PreviewMetadataSnapshot?
    ): String? {
        if (entry.mediaType != MediaType.SHOW) return null
        val count = maxOf(previewSnapshot?.airedSeasonsCount ?: 0, entry.seasonNumber ?: 0)
        return com.example.data.repository.ShowStatusFormatter.formatAiredSeasonsLabel(count)
    }
}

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
            CamVideoDetector.isCam(title = entry.episodeTitle) ||
            CamVideoDetector.isCam(title = entry.overview) ||
            CamVideoDetector.isCamQuality(entry.network) ||
            CamVideoDetector.isCamQuality(entry.airTimeLabel)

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

    /**
     * Returns true when [entry] belongs to ANY watchlist (local, synced, vSeeBox, or Trakt).
     */
    fun isEntryOnAnyWatchlist(
        entry: CalendarEntry,
        watchlistMediaKeys: Set<String>,
        watchlistMembershipByKey: Map<String, Set<String>> = emptyMap(),
        vseeLists: List<EmberWatchList> = emptyList(),
        traktWatchlistKeys: Set<String> = emptySet()
    ): Boolean {
        val aliases = entryAliasKeys(entry)
        if (aliases.any { it in watchlistMediaKeys }) return true
        if (aliases.any { !watchlistMembershipByKey[it].isNullOrEmpty() }) return true
        if (aliases.any { it in traktWatchlistKeys }) return true
        if (vseeLists.any { wl -> aliases.any { it in wl.items } }) return true
        return false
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
            return isEntryOnAnyWatchlist(
                entry = entry,
                watchlistMediaKeys = watchlistMediaKeys,
                watchlistMembershipByKey = watchlistMembershipByKey,
                vseeLists = vseeLists,
                traktWatchlistKeys = traktWatchlistKeys
            )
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

    /**
     * Returns true when [entry] is present in the user's Continue Watching queue or Watch History.
     */
    fun isEntryInContinueWatchingOrHistory(
        entry: CalendarEntry,
        continueWatchingKeys: Set<String> = emptySet(),
        watchedEpisodeKeys: Set<String> = emptySet(),
        movieWatchedMap: Map<String, Boolean> = emptyMap(),
        showWatchedKeys: Set<String> = emptySet()
    ): Boolean {
        if (entry.isWatched) return true
        if (isEntryWatched(entry, watchedEpisodeKeys, movieWatchedMap)) return true
        val aliases = entryAliasKeys(entry)
        if (continueWatchingKeys.isNotEmpty() && aliases.any { it in continueWatchingKeys }) return true
        if (showWatchedKeys.isNotEmpty() && aliases.any { it in showWatchedKeys }) return true
        if (entry.mediaType == MediaType.SHOW && entry.tmdbId > 0) {
            val tvPrefix = "tv_${entry.tmdbId}_"
            val showPrefix = "show_${entry.tmdbId}_"
            if (watchedEpisodeKeys.any { it.startsWith(tvPrefix) || it.startsWith(showPrefix) }) {
                return true
            }
        }
        return false
    }

    /**
     * Returns true when [entry] belongs to a Movie theatrical/upcoming release window that is
     * exempt from the Heat VOD / VOD Ultra availability gate.
     *
     * TV Shows are NEVER exempt purely for airing in the future (so unavailable future-airing shows
     * like uncataloged foreign/niche series do not leak past the VOD availability gate); TV Shows
     * must either be on a Watchlist, in Continue Watching / Watch History, or matched in Heat VOD /
     * VOD Ultra.
     */
    fun isVodGateExemptReleaseWindow(
        entry: CalendarEntry,
        today: LocalDate = LocalDate.now()
    ): Boolean {
        if (entry.mediaType != MediaType.MOVIE) {
            return false
        }
        if (!entry.isReleased) return true
        val parsedAirDate = parseAirDate(entry.airDate)
        if (parsedAirDate != null && parsedAirDate.isAfter(today)) return true
        val typeNorm = entry.episodeType.trim().lowercase(Locale.US)
        if (typeNorm == "upcoming" || typeNorm == "coming_soon" || typeNorm == "theatrical" || typeNorm == "in_theatre") {
            return true
        }
        val netNorm = entry.network.trim().lowercase(Locale.US)
        val timeNorm = entry.airTimeLabel.trim().lowercase(Locale.US)
        if (netNorm.contains("theater") || netNorm.contains("theatre") ||
            timeNorm.contains("theater") || timeNorm.contains("theatre") ||
            timeNorm.contains("coming soon")
        ) {
            return true
        }
        return false
    }

    /**
     * Calendar Heat VOD (`com.google.heatvod`) / VOD Ultra (`com.google.heatvodultra`) availability gate:
     * - Always preserves Upcoming, Coming Soon, and In Theatre MOVIE release-window entries with full TMDB metadata.
     * - Always preserves entries in user-saved Watchlists or Continue Watching / Watch History.
     * - Requires Heat VOD / VOD Ultra availability match (flag, Room availability, or catalog title/ID cross-reference)
     *   for all other entries including future-airing TV shows.
     */
    fun passesVodAvailabilityGate(
        entry: CalendarEntry,
        today: LocalDate = LocalDate.now(),
        roomVodAvailabilityKeys: Set<Pair<Int, Boolean>> = emptySet(),
        vodCatalogIndex: com.example.data.repository.VSeeBoxCatalogCrossReferencer.CatalogIndex? = null,
        watchlistMediaKeys: Set<String> = emptySet(),
        watchlistMembershipByKey: Map<String, Set<String>> = emptyMap(),
        vseeLists: List<EmberWatchList> = emptyList(),
        traktWatchlistKeys: Set<String> = emptySet(),
        continueWatchingKeys: Set<String> = emptySet(),
        watchedEpisodeKeys: Set<String> = emptySet(),
        movieWatchedMap: Map<String, Boolean> = emptyMap(),
        showWatchedKeys: Set<String> = emptySet()
    ): Boolean {
        // 1. Movie Upcoming / Coming Soon / In Theatre release-window exception (full TMDB metadata preserved)
        if (isVodGateExemptReleaseWindow(entry, today)) return true
        // 2. Never drop user-saved Watchlists
        if (isEntryOnAnyWatchlist(
                entry = entry,
                watchlistMediaKeys = watchlistMediaKeys,
                watchlistMembershipByKey = watchlistMembershipByKey,
                vseeLists = vseeLists,
                traktWatchlistKeys = traktWatchlistKeys
            )
        ) return true
        // 3. Never drop Continue Watching or Watch History items
        if (isEntryInContinueWatchingOrHistory(
                entry = entry,
                continueWatchingKeys = continueWatchingKeys,
                watchedEpisodeKeys = watchedEpisodeKeys,
                movieWatchedMap = movieWatchedMap,
                showWatchedKeys = showWatchedKeys
            )
        ) return true
        // 4. Require Heat VOD / VOD Ultra availability match (explicit flags, Room table, or catalog index alias match)
        if (entry.hasHeatVod || entry.hasVodUltra || entry.resolvedHasHeatVod || entry.resolvedHasVodUltra) {
            return true
        }
        val isShow = entry.mediaType == MediaType.SHOW
        if (entry.tmdbId > 0 && (entry.tmdbId to isShow) in roomVodAvailabilityKeys) {
            return true
        }
        if (vodCatalogIndex != null) {
            val imdb = entry.imdbId.trim().lowercase(Locale.US)
            if (imdb.startsWith("tt") && imdb in vodCatalogIndex.byImdbId) return true
            val year = entry.airDate.take(4).toIntOrNull()
            if (com.example.data.repository.VSeeBoxCatalogCrossReferencer.findMatchByTitle(
                    title = entry.title,
                    isShow = isShow,
                    year = year,
                    index = vodCatalogIndex
                ) != null
            ) {
                return true
            }
        }
        return false
    }

    fun filterForWeek(
        entries: List<CalendarEntry>,
        weekMonday: LocalDate,
        mediaTypeFilter: String,
        showWatched: Boolean = true,
        premieresFinalesOnly: Boolean = false,
        @Suppress("UNUSED_PARAMETER") hideCam: Boolean = true,
        watchedEpisodeKeys: Set<String> = emptySet(),
        movieWatchedMap: Map<String, Boolean> = emptyMap(),
        watchedFilter: WatchedFilterMode? = null,
        watchlistFilterEnabled: Boolean = false,
        selectedWatchlistIds: Set<String> = emptySet(),
        watchlistMembershipByKey: Map<String, Set<String>> = emptyMap(),
        watchlistMediaKeys: Set<String> = emptySet(),
        vseeLists: List<EmberWatchList> = emptyList(),
        traktWatchlistKeys: Set<String> = emptySet(),
        selectedStreamingServices: List<String> = emptyList(),
        serviceCacheByKey: Map<String, com.example.ember.CachedCardServiceInfo> = emptyMap(),
        enforceVodAvailabilityGate: Boolean = false,
        roomVodAvailabilityKeys: Set<Pair<Int, Boolean>> = emptySet(),
        vodCatalogIndex: com.example.data.repository.VSeeBoxCatalogCrossReferencer.CatalogIndex? = null,
        continueWatchingKeys: Set<String> = emptySet(),
        showWatchedKeys: Set<String> = emptySet(),
        today: LocalDate = LocalDate.now()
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
            // Calendar ALWAYS excludes CAM items unconditionally
            .filter { entry -> !isEntryCam(entry) }
            .filter { entry ->
                if (!enforceVodAvailabilityGate) true
                else passesVodAvailabilityGate(
                    entry = entry,
                    today = today,
                    roomVodAvailabilityKeys = roomVodAvailabilityKeys,
                    vodCatalogIndex = vodCatalogIndex,
                    watchlistMediaKeys = watchlistMediaKeys,
                    watchlistMembershipByKey = watchlistMembershipByKey,
                    vseeLists = vseeLists,
                    traktWatchlistKeys = traktWatchlistKeys,
                    continueWatchingKeys = continueWatchingKeys,
                    watchedEpisodeKeys = watchedEpisodeKeys,
                    movieWatchedMap = movieWatchedMap,
                    showWatchedKeys = showWatchedKeys
                )
            }
            .filter { entry ->
                when (mediaTypeFilter.trim().lowercase(Locale.US)) {
                    "movies", "movie" -> entry.mediaType == MediaType.MOVIE
                    else -> entry.mediaType == MediaType.SHOW
                }
            }
            .filter { entry ->
                val watched = isEntryWatched(entry, watchedEpisodeKeys, movieWatchedMap)
                when (effectiveWatchedMode) {
                    WatchedFilterMode.DIM_WATCHED, WatchedFilterMode.SHOW_WATCHED -> true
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
                else {
                    val mediaKey = if (entry.mediaType == MediaType.SHOW) "show/${entry.tmdbId}" else "movie/${entry.tmdbId}"
                    val previewKey = if (entry.mediaType == MediaType.SHOW) "tv_${entry.tmdbId}" else "movie_${entry.tmdbId}"
                    val cachedService = if (entry.tmdbId > 0) {
                        serviceCacheByKey[mediaKey] ?: serviceCacheByKey[previewKey]
                    } else null
                    StreamingServiceCatalog.matchesAny(
                        itemServices = cachedService?.usStreamingServices.orEmpty(),
                        itemNetworks = listOfNotNull(entry.network.takeIf { it.isNotBlank() }),
                        selectedServices = selectedStreamingServices,
                        originatingService = entry.network.takeIf { it.isNotBlank() }
                            ?: cachedService?.originatingService
                    )
                }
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
    onOpenCalendarEntryWithIndex: ((CalendarEntry, Int) -> Unit)? = null,
    onLongPressCard: (EmberCard) -> Unit = {},
    onLongPressEntryWithContext: ((entryKey: String, itemIndex: Int, card: EmberCard) -> Unit)? = null,
    pendingReturnTarget: DrillDownReturnTarget? = state.pendingDrillDownReturn,
    onConsumeReturnTarget: () -> Unit = {},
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
    onQuickToggleWatchlist: ((EmberCard) -> Unit)? = null,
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
        if (!state.calendarShowWatched &&
            (state.calendarWatchedFilter == WatchedFilterMode.DIM_WATCHED ||
                state.calendarWatchedFilter == WatchedFilterMode.SHOW_WATCHED)
        ) {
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
    val rawMediaType = if (onMediaTypeChange != null) {
        if (state.activeMediaType == MediaType.MOVIE || state.calendarMediaType.equals("movies", ignoreCase = true) || state.calendarMediaType.equals("movie", ignoreCase = true)) {
            "movies"
        } else {
            "shows"
        }
    } else {
        if (localMediaType.equals("movies", ignoreCase = true) || localMediaType.equals("movie", ignoreCase = true)) {
            "movies"
        } else {
            "shows"
        }
    }
    val mediaType = rawMediaType
    val rawWatchedFilter = if (onWatchedFilterChange != null || onCycleWatchedFilter != null) {
        state.calendarWatchedFilter
    } else if (onShowWatchedChange != null) {
        if (state.calendarShowWatched) WatchedFilterMode.DIM_WATCHED else WatchedFilterMode.HIDE_WATCHED
    } else {
        localWatchedFilter
    }
    val watchedFilter = when (rawWatchedFilter) {
        WatchedFilterMode.HIDE_WATCHED -> WatchedFilterMode.HIDE_WATCHED
        WatchedFilterMode.SHOW_WATCHED -> WatchedFilterMode.SHOW_WATCHED
        else -> WatchedFilterMode.DIM_WATCHED
    }
    val premieresOnly = if (onPremieresFinalesOnlyChange != null) state.calendarPremieresFinalesOnly else localPremieresOnly
    val watchlistFilterEnabled = if (onToggleWatchlistFilter != null) state.calendarWatchlistFilterEnabled else localWatchlistEnabled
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
    val activeRangeLabel = remember(weekMonday) { CalendarWeekEngine.formatActiveWeekRange(weekMonday) }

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

    // Union of ALL watchlists for active profile (local, synced, Trakt custom lists & watchlist)
    val allProfileWatchlistKeys = remember(
        state.watchlistMediaKeys,
        state.watchlistMembershipByKey,
        state.vseeLists,
        state.traktWatchlist,
        state.traktCustomLists,
        traktWatchlistKeys
    ) {
        buildSet {
            addAll(state.allWatchlistMediaKeys())
            addAll(traktWatchlistKeys)
        }
    }

    val continueWatchingAliasKeys = remember(state.continueWatchingItems) {
        buildSet {
            state.continueWatchingItems.forEach { cw ->
                add(cw.card.key)
                add(cw.card.toProgressMediaKey())
                val tmdb = cw.card.tmdbId
                if (tmdb > 0) {
                    if (cw.card.isShow) {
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
        watchlistFilterEnabled,
        state.watchlistMembershipByKey,
        allProfileWatchlistKeys,
        state.vseeLists,
        traktWatchlistKeys,
        activeStreamingServices,
        state.serviceEnrichmentByKey,
        state.watchedEpisodeKeys,
        state.movieWatchedMap,
        state.showWatchedMap,
        state.roomVodAvailabilityKeys,
        continueWatchingAliasKeys,
        today
    ) {
        CalendarWeekEngine.filterForWeek(
            entries = state.traktCalendar,
            weekMonday = weekMonday,
            mediaTypeFilter = mediaType,
            showWatched = watchedFilter != WatchedFilterMode.HIDE_WATCHED,
            premieresFinalesOnly = premieresOnly,
            hideCam = true,
            watchedEpisodeKeys = state.watchedEpisodeKeys,
            movieWatchedMap = state.movieWatchedMap,
            watchedFilter = watchedFilter,
            watchlistFilterEnabled = watchlistFilterEnabled,
            selectedWatchlistIds = emptySet(),
            watchlistMembershipByKey = state.watchlistMembershipByKey,
            watchlistMediaKeys = allProfileWatchlistKeys,
            vseeLists = state.vseeLists,
            traktWatchlistKeys = traktWatchlistKeys,
            selectedStreamingServices = activeStreamingServices,
            serviceCacheByKey = state.serviceEnrichmentByKey,
            enforceVodAvailabilityGate = true,
            roomVodAvailabilityKeys = state.roomVodAvailabilityKeys,
            continueWatchingKeys = continueWatchingAliasKeys,
            showWatchedKeys = state.showWatchedMap.keys,
            today = today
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

    val visibleOrderedEntries = remember(weekDays, groupsByDate) {
        weekDays.flatMap { day -> groupsByDate[day.toString()].orEmpty().map { it.primaryEntry } }
    }
    val firstVisibleEntryId = visibleOrderedEntries.firstOrNull()?.id
    val entryFocusRequesters = remember { mutableMapOf<String, FocusRequester>() }
    val todayButtonFocusRequester = remember { FocusRequester() }
    val activeCalendarReturnTarget = pendingReturnTarget?.takeIf { it.screen == EmberScreen.Calendar }
    var recentCalendarActionGuard by remember { mutableStateOf<Pair<String, Int>?>(null) }
    var wasFiltersDrawerOpen by remember { mutableStateOf(state.showTraktFiltersDrawer) }

    // Automatically refresh the visible TMDB-backed week when Calendar appears or week changes (cached/debounced in ViewModel)
    LaunchedEffect(weekMonday) {
        onAutoRefreshCalendar(weekMonday.toString())
    }

    // Hydrate Main Cast + episode overview lazily when focused entry changes
    LaunchedEffect(focusedEntry?.id) {
        focusedEntry?.let { onFocusCalendarEntry?.invoke(it) }
    }

    // Restore focus cleanly if Filters drawer was closed on Calendar
    LaunchedEffect(state.showTraktFiltersDrawer) {
        if (wasFiltersDrawerOpen && !state.showTraktFiltersDrawer) {
            val targetId = focusedEntry?.id ?: firstVisibleEntryId
            val restored = targetId?.let {
                requestFocusForKeyAfterFrames(key = it, requesters = entryFocusRequesters, maxFrames = 6)
            } ?: false
            if (!restored) {
                todayButtonFocusRequester.safeRequestFocusAfterFrame(retryNextFrame = false)
            }
        }
        wasFiltersDrawerOpen = state.showTraktFiltersDrawer
    }

    // Restore D-pad focus after closing Quick Action / Watchlists modals or returning from Details
    LaunchedEffect(activeCalendarReturnTarget?.token, visibleOrderedEntries.map { it.id }, state.isCalendarLoading) {
        val target = activeCalendarReturnTarget ?: return@LaunchedEffect
        val keys = visibleOrderedEntries.map { it.id }
        if (keys.isEmpty() && state.isCalendarLoading) {
            return@LaunchedEffect
        }
        val resolvedIdx = resolveReturnFocusIndex(
            cardKeys = keys,
            targetCardKey = target.cardKey,
            previousIndex = target.itemIndex,
            preferNextOnRemoval = target.preferNextOnRemoval
        )
        if (resolvedIdx >= 0 && resolvedIdx < visibleOrderedEntries.size) {
            val resolvedId = visibleOrderedEntries[resolvedIdx].id
            focusedEntryId = resolvedId
            val focused = requestFocusForKeyAfterFrames(
                key = resolvedId,
                requesters = entryFocusRequesters,
                maxFrames = 8
            )
            if (focused && target.preferNextOnRemoval) {
                recentCalendarActionGuard = target.cardKey to target.itemIndex
            }
            if (!focused) {
                todayButtonFocusRequester.safeRequestFocusAfterFrame(retryNextFrame = false)
            }
        } else {
            todayButtonFocusRequester.safeRequestFocusAfterFrame()
        }
        onConsumeReturnTarget()
    }

    var longPressedEntry by remember { mutableStateOf<CalendarEntry?>(null) }
    var pendingMenuDismissFocusTarget by remember { mutableStateOf<Pair<String, Int>?>(null) }

    LaunchedEffect(longPressedEntry, pendingMenuDismissFocusTarget, visibleOrderedEntries.map { it.id }) {
        if (longPressedEntry == null && pendingMenuDismissFocusTarget != null) {
            val (restoreId, restoreIdx) = pendingMenuDismissFocusTarget ?: return@LaunchedEffect
            pendingMenuDismissFocusTarget = null
            val keys = visibleOrderedEntries.map { it.id }
            val resolvedIdx = resolveReturnFocusIndex(
                cardKeys = keys,
                targetCardKey = restoreId,
                previousIndex = restoreIdx,
                preferNextOnRemoval = true
            )
            val resolvedId = keys.getOrNull(resolvedIdx)
            val restored = resolvedId?.let { id ->
                focusedEntryId = id
                requestFocusForKeyAfterFrames(
                    key = id,
                    requesters = entryFocusRequesters,
                    maxFrames = 8
                )
            } ?: false
            if (restored) {
                recentCalendarActionGuard = restoreId to restoreIdx
            } else {
                todayButtonFocusRequester.safeRequestFocusAfterFrame(retryNextFrame = false)
            }
        }
    }

    // Async removal guard: if toggling Watched/Watchlist from Calendar's action menu removes/hides
    // the entry asynchronously shortly after closing the menu, focus the next visible calendar title.
    LaunchedEffect(recentCalendarActionGuard, visibleOrderedEntries.map { it.id }) {
        val guard = recentCalendarActionGuard ?: return@LaunchedEffect
        val keys = visibleOrderedEntries.map { it.id }
        if (guard.first !in keys) {
            recentCalendarActionGuard = null
            val resolvedIdx = resolveReturnFocusIndex(
                cardKeys = keys,
                targetCardKey = guard.first,
                previousIndex = guard.second,
                preferNextOnRemoval = true
            )
            val resolvedId = keys.getOrNull(resolvedIdx)
            val restored = resolvedId?.let { id ->
                focusedEntryId = id
                requestFocusForKeyAfterFrames(
                    key = id,
                    requesters = entryFocusRequesters,
                    maxFrames = 8
                )
            } ?: false
            if (!restored) {
                todayButtonFocusRequester.safeRequestFocusAfterFrame(retryNextFrame = false)
            }
        }
    }
    LaunchedEffect(recentCalendarActionGuard) {
        if (recentCalendarActionGuard != null) {
            kotlinx.coroutines.delay(2_000L)
            recentCalendarActionGuard = null
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(
                start = TrakrStyle.ScreenHorizontalPadding,
                end = TrakrStyle.ScreenHorizontalPadding,
                top = TrakrStyle.TopBarTopPadding,
                bottom = 4.dp
            )
            .testTag("ember_calendar_section"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        val calendarFilterResetKey = remember(
            weekMonday,
            mediaType,
            watchedFilter,
            watchlistFilterEnabled,
            state.calendarSelectedWatchlistIds,
            premieresOnly,
            activeStreamingServices
        ) {
            "$weekMonday|$mediaType|$watchedFilter|$watchlistFilterEnabled|${state.calendarSelectedWatchlistIds?.sorted()?.joinToString(",").orEmpty()}|$premieresOnly|${activeStreamingServices.joinToString(",")}"
        }

        // 1. FIXED-HEIGHT TOP FOCUSED PREVIEW PANEL (3-line hierarchy: Title / Episode or Release Date / Home-Discover Metadata)
        val matchedFocusedCard = remember(focusedEntry?.id, state.cards) {
            val target = focusedEntry ?: return@remember null
            val kind = if (target.mediaType == MediaType.SHOW) "show" else "movie"
            val targetKey = if (target.tmdbId > 0) "$kind/${target.tmdbId}" else target.mediaKey
            state.cards.firstOrNull { card ->
                card.key.equals(targetKey, ignoreCase = true) ||
                    (target.tmdbId > 0 && card.tmdbId == target.tmdbId && card.isShow == (target.mediaType == MediaType.SHOW))
            }
        }
        CalendarFocusedPreviewPanel(
            entry = focusedEntry,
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
            matchedCard = matchedFocusedCard
        )

        // 2. FIXED-HEIGHT CONTROL STRIP (Today circle -> < Range > -> Icon-Only Shows/Movies -> View Dropdown -> Watchlist -> Watched -> Key Episodes -> Sync circle)
        CalendarControlStrip(
            activeRangeLabel = activeRangeLabel,
            visibleCount = filteredEntries.size,
            viewMode = viewMode,
            mediaType = mediaType,
            watchedFilter = watchedFilter,
            watchlistFilterEnabled = watchlistFilterEnabled,
            premieresFinalesOnly = premieresOnly,
            isSyncing = state.isTraktSyncing || state.isCalendarLoading,
            todayFocusRequester = todayButtonFocusRequester,
            attachEntryFocusToToday = firstVisibleEntryId == null,
            onSelectMediaType = { type ->
                if (onMediaTypeChange != null) onMediaTypeChange(type)
                else localMediaType = type
            },
            onSelectViewMode = { chosenMode ->
                if (onViewModeChange != null) onViewModeChange(chosenMode)
                else localViewMode = chosenMode
            },
            onToggleWatchlistFilter = {
                if (onToggleWatchlistFilter != null) onToggleWatchlistFilter()
                else localWatchlistEnabled = !localWatchlistEnabled
            },
            onToggleWatchedFilter = {
                val nextMode = when (watchedFilter) {
                    WatchedFilterMode.DIM_WATCHED -> WatchedFilterMode.HIDE_WATCHED
                    WatchedFilterMode.HIDE_WATCHED -> WatchedFilterMode.SHOW_WATCHED
                    else -> WatchedFilterMode.DIM_WATCHED
                }
                when {
                    onCycleWatchedFilter != null -> onCycleWatchedFilter()
                    onWatchedFilterChange != null -> onWatchedFilterChange(nextMode)
                    onShowWatchedChange != null -> onShowWatchedChange(nextMode != WatchedFilterMode.HIDE_WATCHED)
                    else -> localWatchedFilter = nextMode
                }
            },
            onTogglePremieresFinales = {
                val next = !premieresOnly
                if (onPremieresFinalesOnlyChange != null) onPremieresFinalesOnlyChange(next)
                else localPremieresOnly = next
            },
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

        val openEntryDetails: (CalendarEntry) -> Unit = { entry ->
            val idx = visibleOrderedEntries.indexOfFirst { it.id == entry.id }
            if (onOpenCalendarEntryWithIndex != null) {
                onOpenCalendarEntryWithIndex(entry, idx)
            } else {
                onOpenCalendarEntry(entry)
            }
        }

        val handleShortPressEntry: (CalendarEntry) -> Unit = { entry ->
            val resolvedTarget = VodAvailability.resolvePlayTarget(
                hasHeatVod = entry.hasHeatVod || entry.resolvedHasHeatVod,
                hasVodUltra = entry.hasVodUltra || entry.resolvedHasVodUltra
            )
            when {
                resolvedTarget == PlayTarget.HEAT_VOD && onWatchHeatVod != null -> onWatchHeatVod(entry)
                resolvedTarget == PlayTarget.VOD_ULTRA && onWatchVodUltra != null -> onWatchVodUltra(entry)
                onWatchHeatVod != null -> onWatchHeatVod(entry)
                onWatchVodUltra != null -> onWatchVodUltra(entry)
                else -> openEntryDetails(entry)
            }
        }

        val handleLongPressEntry: (CalendarEntry) -> Unit = { entry ->
            focusedEntryId = entry.id
            longPressedEntry = entry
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
                    filterResetKey = calendarFilterResetKey,
                    watchedEpisodeKeys = state.watchedEpisodeKeys,
                    movieWatchedMap = state.movieWatchedMap,
                    watchlistMediaKeys = allProfileWatchlistKeys,
                    watchlistMembershipByKey = state.watchlistMembershipByKey,
                    vseeLists = state.vseeLists,
                    traktWatchlistKeys = traktWatchlistKeys,
                    entryFocusRequesters = entryFocusRequesters,
                    firstEntryId = firstVisibleEntryId,
                    onFocusEntry = { entry -> focusedEntryId = entry.id },
                    onOpenEntry = handleShortPressEntry,
                    onLongPressEntry = handleLongPressEntry
                )
            } else {
                WeeklyCalendarGridView(
                    weekDays = weekDays,
                    groupsByDate = groupsByDate,
                    today = today,
                    watchedFilter = watchedFilter,
                    filterResetKey = calendarFilterResetKey,
                    watchedEpisodeKeys = state.watchedEpisodeKeys,
                    movieWatchedMap = state.movieWatchedMap,
                    watchlistMediaKeys = allProfileWatchlistKeys,
                    watchlistMembershipByKey = state.watchlistMembershipByKey,
                    vseeLists = state.vseeLists,
                    traktWatchlistKeys = traktWatchlistKeys,
                    entryFocusRequesters = entryFocusRequesters,
                    firstEntryId = firstVisibleEntryId,
                    onFocusEntry = { entry -> focusedEntryId = entry.id },
                    onOpenEntry = handleShortPressEntry,
                    onLongPressEntry = handleLongPressEntry
                )
            }
        }
    }

    // Compact Long-Press Sub-Menu (Watchlist, Smart Mark as Watched/Unwatched, Chip-Styled Open Details)
    longPressedEntry?.let { menuEntry ->
        val menuEntryIndex = visibleOrderedEntries.indexOfFirst { it.id == menuEntry.id }.coerceAtLeast(0)
        val isMenuEntryWatched = CalendarWeekEngine.isEntryWatched(
            entry = menuEntry,
            watchedEpisodeKeys = state.watchedEpisodeKeys,
            movieWatchedMap = state.movieWatchedMap
        )
        val isMenuEntryOnWatchlist = CalendarWeekEngine.isEntryOnAnyWatchlist(
            entry = menuEntry,
            watchlistMediaKeys = allProfileWatchlistKeys,
            watchlistMembershipByKey = state.watchlistMembershipByKey,
            vseeLists = state.vseeLists,
            traktWatchlistKeys = traktWatchlistKeys
        )
        CalendarItemActionMenuDialog(
            entry = menuEntry,
            isWatched = isMenuEntryWatched,
            isInWatchlist = isMenuEntryOnWatchlist,
            onToggleWatchlist = {
                val card = menuEntry.toQuickActionEmberCard()
                if (onQuickToggleWatchlist != null) {
                    onQuickToggleWatchlist(card)
                } else {
                    if (onLongPressEntryWithContext != null) {
                        onLongPressEntryWithContext(menuEntry.id, menuEntryIndex, card)
                    } else {
                        onLongPressCard(card)
                    }
                }
                pendingMenuDismissFocusTarget = menuEntry.id to menuEntryIndex
                longPressedEntry = null
            },
            onToggleWatched = {
                onToggleEntryWatched?.invoke(menuEntry)
                pendingMenuDismissFocusTarget = menuEntry.id to menuEntryIndex
                longPressedEntry = null
            },
            onOpenDetails = {
                longPressedEntry = null
                if (onOpenCalendarEntryWithIndex != null) {
                    onOpenCalendarEntryWithIndex(menuEntry, menuEntryIndex)
                } else {
                    onOpenCalendarEntry(menuEntry)
                }
            },
            onDismiss = {
                pendingMenuDismissFocusTarget = menuEntry.id to menuEntryIndex
                longPressedEntry = null
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CalendarFocusedPreviewPanel(
    entry: CalendarEntry?,
    previewSnapshot: PreviewMetadataSnapshot?,
    episodeSnapshot: PreviewMetadataSnapshot?,
    matchedCard: EmberCard? = null
) {
    Surface(
        color = Color.Transparent,
        shape = TrakrStyle.CardShape,
        border = null,
        modifier = Modifier
            .fillMaxWidth()
            .height(CalendarCompactHeroFixedHeight)
            .testTag("calendar_focused_preview_panel")
    ) {
        if (entry == null) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 6.dp, top = 6.dp, bottom = 6.dp)
                    .tvTopBarClockSafeArea(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StyleKitIcon(
                    token = StyleKitIconToken.CALENDAR,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Release Calendar",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Focus any episode or movie below to preview air time, originating service, and synopsis.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            return@Surface
        }

        val posterUrl = remember(entry.posterUrl, previewSnapshot?.posterUrl, entry.stillUrl, entry.backdropUrl) {
            val raw = entry.posterUrl?.takeIf { it.isNotBlank() }
                ?: previewSnapshot?.posterUrl?.takeIf { it.isNotBlank() }
                ?: entry.stillUrl?.takeIf { it.isNotBlank() }
                ?: entry.backdropUrl?.takeIf { it.isNotBlank() }
            EmberCard.resolvePosterUrl(raw, width = 342) ?: raw
        }
        val endedOrCanceledBadge = remember(entry.mediaType, entry.showStatus, previewSnapshot?.showStatus) {
            CalendarHeroMetadataFormatter.resolveEndedOrCanceledBadge(entry, previewSnapshot)
        }
        val yearSpanLabel = remember(entry, previewSnapshot) {
            CalendarHeroMetadataFormatter.formatYearSpan(entry, previewSnapshot)
        }
        val seasonsAvailableLabel = remember(entry, previewSnapshot) {
            CalendarHeroMetadataFormatter.formatSeasonsAvailable(entry, previewSnapshot)
        }
        val milestoneTag = remember(entry.episodeType, entry.isPremiere, entry.isFinale, entry.seasonNumber, entry.episodeNumber) {
            entry.premiereOrFinaleLabel?.takeIf { it.isNotBlank() }
        }
        val formattedAirTime = remember(entry.airDate, entry.airTimeLabel) {
            val parsedDate = CalendarWeekEngine.parseAirDate(entry.airDate)
            val datePart = parsedDate?.let { "${CalendarWeekEngine.formatColDay(it)} ${CalendarWeekEngine.formatColDate(it)}" }
                ?: entry.airDate.take(10)
            val timePart = entry.airTimeLabel.trim()
            when {
                datePart.isNotBlank() && timePart.isNotBlank() -> "$datePart • $timePart"
                timePart.isNotBlank() -> timePart
                else -> datePart
            }
        }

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
                ?: "Synced from TMDB release calendar. Press OK to play, or hold OK for Watchlist, Watched & Details."
        }

        val resolvedOriginatingService = remember(entry.network, previewSnapshot?.originatingService, previewSnapshot?.usStreamingServices) {
            previewSnapshot?.originatingService?.takeIf { it.isNotBlank() }
                ?: StreamingServiceCatalog.resolveOriginatingService(
                    services = previewSnapshot?.usStreamingServices.orEmpty(),
                    networks = listOfNotNull(entry.network.takeIf { it.isNotBlank() })
                ).ifBlank {
                    entry.network.trim().takeIf { StreamingServiceCatalog.isEnglishPrimaryService(it) }
                        ?.let { StreamingServiceCatalog.canonicalize(it) }
                        .orEmpty()
                }
        }

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 4.dp, end = 4.dp, top = 0.dp, bottom = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            // Compact 104dp x 156dp (2:3) Calendar hero poster so toolbar & weekly grid sit higher
            Box(
                modifier = Modifier
                    .width(CalendarCompactHeroPosterWidth)
                    .height(CalendarCompactHeroPosterHeight)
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
                    StyleKitIcon(
                        token = if (entry.mediaType == MediaType.SHOW) StyleKitIconToken.TV_SHOW else StyleKitIconToken.MOVIE,
                        contentDescription = entry.title,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(30.dp)
                    )
                }
            }

            // Right Details: Strictly 3-line hierarchy aligned with Home & Discover metadata
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // Line 1: Media Title ONLY (clock-cleared)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(TrakrStyle.TopBarHeight)
                        .tvTopBarClockSafeArea()
                        .testTag("calendar_preview_line_1"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = entry.title,
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontSize = 26.sp,
                            lineHeight = 30.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .testTag("calendar_preview_parent_title")
                    )
                }

                // Line 2: Shows -> S## : E## · Episode Name | Movies -> Release Date
                val line2Text = remember(entry) {
                    if (entry.mediaType == MediaType.SHOW) {
                        val code = entry.codeLabel?.trim().orEmpty()
                        val epName = entry.episodeTitle.trim()
                        when {
                            code.isNotBlank() && epName.isNotBlank() -> "$code · $epName"
                            code.isNotBlank() -> code
                            epName.isNotBlank() -> epName
                            else -> com.example.data.repository.WatchProgressRepository.formatIsoAirDate(entry.airDate)
                                .ifBlank { entry.airDate.take(10) }
                        }
                    } else {
                        com.example.data.repository.WatchProgressRepository.formatIsoAirDate(entry.airDate)
                            .ifBlank { entry.airDate.take(10) }
                    }
                }
                val isFutureDate = remember(entry.airDate) {
                    com.example.data.repository.WatchProgressRepository.isFutureReleaseDate(entry.airDate)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .tvTopBarClockSafeArea()
                        .testTag("calendar_preview_line_2"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (line2Text.isNotBlank()) {
                        Text(
                            text = line2Text,
                            style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.sp),
                            fontWeight = FontWeight.SemiBold,
                            color = if (entry.mediaType == MediaType.MOVIE && isFutureDate) {
                                com.example.ui.theme.FutureReleaseDateGold
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .testTag("calendar_preview_headline")
                        )
                    }
                }

                // Line 3: Home & Discover-aligned metadata (plain purple Genre text, Service, Theatrical Masks,
                // Year Span, Seasons, Status, Runtime, IMDb star + score + (votes), RT, MC, Milestone)
                val genreLine = remember(matchedCard?.genres) {
                    matchedCard?.genres.orEmpty().map { it.trim() }.filter { it.isNotBlank() }.take(3).joinToString(" • ")
                }
                val isTheatricalOnly = remember(entry, matchedCard) {
                    val hasVod = entry.hasHeatVod || entry.hasVodUltra || entry.resolvedHasHeatVod || entry.resolvedHasVodUltra ||
                        (matchedCard?.availableOnVseeBox == true)
                    com.example.ui.theme.isTheatricalOnlyMovie(
                        isShow = entry.mediaType == MediaType.SHOW,
                        availableOnVseeBox = hasVod,
                        catalogStatus = matchedCard?.catalogStatus,
                        movieStatus = entry.episodeType.ifBlank { if (!entry.isReleased) "UPCOMING" else "THEATRICAL" }
                    )
                }
                val runtimeLabel = remember(entry.runtimeMinutes, matchedCard?.runtime) {
                    val mins = entry.runtimeMinutes.takeIf { it > 0 } ?: (matchedCard?.runtime ?: 0)
                    com.example.data.repository.MetadataRepository.formatRuntimeHrMin(mins)
                        .takeUnless { it == "N/A" }
                }
                val resolvedImdbScore = remember(entry.imdbRating, matchedCard?.imdb) {
                    val score = entry.imdbRating.takeIf { it > 0.0 } ?: (matchedCard?.imdb ?: 0.0)
                    if (score > 0.0) String.format(Locale.US, "%.1f", score) else ""
                }
                val resolvedImdbVotes = remember(matchedCard?.votes) {
                    com.example.ui.theme.formatCompactVoteCount(matchedCard?.votes)
                }
                val resolvedRt = remember(entry.rtScore, matchedCard?.rt) {
                    val score = entry.rtScore.takeIf { it > 0 } ?: matchedCard?.rt?.toInt()
                    score?.takeIf { it > 0 }?.let { "RT $it%" }.orEmpty()
                }
                val resolvedMc = remember(matchedCard?.mc) {
                    matchedCard?.mc?.toInt()?.takeIf { it > 0 }?.let { "MC $it" }.orEmpty()
                }
                UnscaledChipScope {
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("calendar_preview_line_3"),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (genreLine.isNotBlank()) {
                            Text(
                                text = genreLine,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .align(Alignment.CenterVertically)
                                    .testTag("calendar_preview_genres")
                            )
                        }
                        if (resolvedOriginatingService.isNotBlank()) {
                            TrakrOriginatingServiceBadge(
                                serviceName = resolvedOriginatingService,
                                testTag = "calendar_preview_originating_service",
                                modifier = Modifier.align(Alignment.CenterVertically)
                            )
                        }
                        if (isTheatricalOnly) {
                            com.example.ui.theme.TheatricalReleaseBadge(
                                compactIconOnly = false,
                                testTag = "calendar_preview_theatrical_badge",
                                modifier = Modifier.align(Alignment.CenterVertically)
                            )
                        }
                        if (!yearSpanLabel.isNullOrBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = TrakrStyle.BadgeShape,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
                                modifier = Modifier
                                    .height(TrakrStyle.MetadataChipHeight)
                                    .align(Alignment.CenterVertically)
                                    .semantics(mergeDescendants = true) {}
                                    .testTag("calendar_preview_year_span")
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 6.dp)
                                ) {
                                    Text(
                                        text = yearSpanLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                        if (!seasonsAvailableLabel.isNullOrBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = TrakrStyle.BadgeShape,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
                                modifier = Modifier
                                    .height(TrakrStyle.MetadataChipHeight)
                                    .align(Alignment.CenterVertically)
                                    .semantics(mergeDescendants = true) {}
                                    .testTag("calendar_preview_seasons_available")
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 6.dp)
                                ) {
                                    Text(
                                        text = seasonsAvailableLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                        if (endedOrCanceledBadge != null) {
                            val isCanceled = endedOrCanceledBadge == "CANCELED"
                            val statusColor = if (isCanceled) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                            Surface(
                                color = statusColor.copy(alpha = 0.22f),
                                shape = TrakrStyle.BadgeShape,
                                border = BorderStroke(0.8.dp, statusColor.copy(alpha = 0.72f)),
                                modifier = Modifier
                                    .height(TrakrStyle.MetadataChipHeight)
                                    .align(Alignment.CenterVertically)
                                    .semantics(mergeDescendants = true) {}
                                    .testTag("calendar_preview_show_status_badge")
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 6.dp)
                                ) {
                                    Text(
                                        text = endedOrCanceledBadge,
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, letterSpacing = 0.5.sp),
                                        fontWeight = FontWeight.ExtraBold,
                                        color = if (isCanceled) Color(0xFFFCA5A5) else Color.White,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                        if (!runtimeLabel.isNullOrBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = TrakrStyle.BadgeShape,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
                                modifier = Modifier
                                    .height(TrakrStyle.MetadataChipHeight)
                                    .align(Alignment.CenterVertically)
                                    .semantics(mergeDescendants = true) {}
                                    .testTag("calendar_preview_runtime")
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 6.dp)
                                ) {
                                    Text(
                                        text = runtimeLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                        if (resolvedImdbScore.isNotBlank()) {
                            com.example.ui.theme.TrakrImdbRatingChip(
                                rating = resolvedImdbScore,
                                votes = resolvedImdbVotes,
                                testTag = "calendar_preview_rating",
                                modifier = Modifier.align(Alignment.CenterVertically)
                            )
                        }
                        if (resolvedRt.isNotBlank()) {
                            Surface(
                                color = Color(0xFFEF4444).copy(alpha = 0.16f),
                                shape = TrakrStyle.BadgeShape,
                                border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.65f)),
                                modifier = Modifier
                                    .height(TrakrStyle.MetadataChipHeight)
                                    .align(Alignment.CenterVertically)
                                    .semantics(mergeDescendants = true) {}
                                    .testTag("calendar_preview_rt_rating")
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 6.dp)
                                ) {
                                    Text(
                                        text = resolvedRt,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                        if (resolvedMc.isNotBlank()) {
                            Surface(
                                color = EmeraldWatched.copy(alpha = 0.18f),
                                shape = TrakrStyle.BadgeShape,
                                border = BorderStroke(1.dp, EmeraldWatched.copy(alpha = 0.65f)),
                                modifier = Modifier
                                    .height(TrakrStyle.MetadataChipHeight)
                                    .align(Alignment.CenterVertically)
                                    .semantics(mergeDescendants = true) {}
                                    .testTag("calendar_preview_mc_rating")
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 6.dp)
                                ) {
                                    Text(
                                        text = resolvedMc,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                        if (!milestoneTag.isNullOrBlank()) {
                            val milestoneColor = when {
                                milestoneTag.contains("SERIES PREMIERE", ignoreCase = true) -> Color(0xFF059669)
                                milestoneTag.contains("PREMIERE", ignoreCase = true) -> Color(0xFF0284C7)
                                milestoneTag.contains("SERIES FINALE", ignoreCase = true) -> Color(0xFFDC2626)
                                else -> Color(0xFFD97706)
                            }
                            Surface(
                                color = milestoneColor.copy(alpha = 0.24f),
                                shape = TrakrStyle.BadgeShape,
                                border = BorderStroke(0.8.dp, milestoneColor.copy(alpha = 0.78f)),
                                modifier = Modifier
                                    .height(TrakrStyle.MetadataChipHeight)
                                    .align(Alignment.CenterVertically)
                                    .testTag("calendar_preview_milestone_badge")
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 6.dp)
                                ) {
                                    Text(
                                        text = milestoneTag,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 10.sp,
                                            letterSpacing = 0.5.sp
                                        ),
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color.White,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                }

                // Concise Plot Synopsis (compact 2 lines prevents layout shift and clipping)
                Text(
                    text = synopsis,
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 15.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    minLines = 1,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("calendar_preview_synopsis")
                )
            }
        }
    }
}

@Composable
private fun CalendarCircularArrowButton(
    iconToken: StyleKitIconToken,
    contentDescription: String,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconSize: Dp = 18.dp
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        shape = CircleShape,
        color = if (focused) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
        } else {
            MaterialTheme.colorScheme.surface.copy(alpha = 0.55f)
        },
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(
            width = 1.dp,
            color = if (focused) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
            }
        ),
        modifier = modifier
            .size(32.dp)
            .tvFocusBorderOverlay(
                focused = focused,
                shape = CircleShape,
                focusScale = 1.0f
            )
            .testTag(testTag)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.fillMaxSize()
        ) {
            StyleKitIcon(
                token = iconToken,
                contentDescription = contentDescription,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun CalendarControlStrip(
    activeRangeLabel: String,
    visibleCount: Int,
    viewMode: String,
    mediaType: String,
    watchedFilter: WatchedFilterMode,
    watchlistFilterEnabled: Boolean,
    premieresFinalesOnly: Boolean,
    isSyncing: Boolean,
    todayFocusRequester: FocusRequester,
    attachEntryFocusToToday: Boolean = false,
    onSelectMediaType: (String) -> Unit,
    onSelectViewMode: (String) -> Unit,
    onToggleWatchlistFilter: () -> Unit,
    onToggleWatchedFilter: () -> Unit,
    onTogglePremieresFinales: () -> Unit,
    onSync: () -> Unit,
    onPreviousWeek: () -> Unit,
    onToday: () -> Unit,
    onNextWeek: () -> Unit
) {
    val controlChipShape = TrakrStyle.ChipShape
    val isAgenda = viewMode == "agenda"
    val viewDropdownOptions = remember {
        listOf(
            TrakrDropdownOption(id = "grid", label = "Grid", leadingIcon = StyleKitIcons.vectorFor(StyleKitIconToken.GRID_VIEW)),
            TrakrDropdownOption(id = "agenda", label = "Agenda", leadingIcon = StyleKitIcons.vectorFor(StyleKitIconToken.AGENDA_VIEW))
        )
    }

    val todayAttachedRequester = remember { AttachedFocusRequester() }

    // Locked fixed height, strict single-row viewport-bounded toolbar (never spills or clips off edges)
    UnscaledChipScope {
        Surface(
            color = Color.Transparent,
            shape = TrakrStyle.CardShape,
            border = null,
            modifier = Modifier
                .fillMaxWidth()
                .height(TrakrStyle.CalendarControlStripFixedHeight)
                .testTag("calendar_control_top_bar")
        ) {
            CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 2.dp)
                        .focusProperties {
                            enter = {
                                if (todayAttachedRequester.isAttached) todayAttachedRequester.requester
                                else FocusRequester.Default
                            }
                        }
                        .focusGroup(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Left group: Today + Seamless Joined Week Stepper (< | Date Range | >)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // 1. Circular icon-only Today button FIRST (fallback entry focus only when calendar is empty)
                        CalendarCircularArrowButton(
                            iconToken = StyleKitIconToken.TODAY,
                            contentDescription = "Today",
                            testTag = "calendar_today",
                            onClick = onToday,
                            iconSize = 16.dp,
                            modifier = Modifier
                                .then(if (attachEntryFocusToToday) Modifier.attachMainPaneEntryFocus() else Modifier)
                                .attachSafeFocusRequester(todayAttachedRequester)
                                .focusRequester(todayFocusRequester)
                        )

                        // 2–4. Seamless Joined Week Stepper: [<] [Date Range (no count, narrower)] [>]
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(1.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.testTag("calendar_week_stepper")
                        ) {
                            CalendarWeekStepperSegmentButton(
                                iconToken = StyleKitIconToken.CHEVRON_LEFT,
                                contentDescription = "Previous Week",
                                testTag = "calendar_prev_week",
                                shape = RoundedCornerShape(
                                    topStart = 10.dp,
                                    bottomStart = 10.dp,
                                    topEnd = 2.dp,
                                    bottomEnd = 2.dp
                                ),
                                onClick = onPreviousWeek
                            )

                            Surface(
                                color = CalendarToolbarActiveFill,
                                shape = RoundedCornerShape(2.dp),
                                border = BorderStroke(1.dp, CalendarToolbarActiveBorder),
                                modifier = Modifier
                                    .height(32.dp)
                                    .widthIn(min = 144.dp, max = 176.dp)
                                    .testTag("calendar_active_range")
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 10.dp)
                                ) {
                                    Text(
                                        text = activeRangeLabel,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            CalendarWeekStepperSegmentButton(
                                iconToken = StyleKitIconToken.CHEVRON_RIGHT,
                                contentDescription = "Next Week",
                                testTag = "calendar_next_week",
                                shape = RoundedCornerShape(
                                    topStart = 2.dp,
                                    bottomStart = 2.dp,
                                    topEnd = 10.dp,
                                    bottomEnd = 10.dp
                                ),
                                onClick = onNextWeek
                            )
                        }
                    }

                    // Center/Right single-row balanced controls (bounded cleanly inside viewport)
                    val isMoviesMode = mediaType.equals("movies", ignoreCase = true) ||
                        mediaType.equals("movie", ignoreCase = true)
                    val mediaToggleInteraction = remember { MutableInteractionSource() }
                    val mediaToggleFocused by mediaToggleInteraction.collectIsFocusedAsState()
                    val mediaToggleShape = RoundedCornerShape(9.dp)
                    Surface(
                        onClick = { onSelectMediaType(if (isMoviesMode) "shows" else "movies") },
                        interactionSource = mediaToggleInteraction,
                        color = CalendarToolbarInactiveFill,
                        shape = mediaToggleShape,
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (mediaToggleFocused) {
                                Color.Transparent
                            } else {
                                MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                            }
                        ),
                        modifier = Modifier
                            .tvFocusBorderOverlay(
                                focused = mediaToggleFocused,
                                shape = mediaToggleShape,
                                focusScale = 1.0f
                            )
                            .semantics {
                                contentDescription = if (isMoviesMode) {
                                    "Movies selected. Activate to switch to Shows."
                                } else {
                                    "Shows selected. Activate to switch to Movies."
                                }
                            }
                            .testTag("calendar_media_toggle")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CalendarIconOnlyMediaSegmentIndicator(
                                iconToken = StyleKitIconToken.TV_SHOW,
                                selected = !isMoviesMode,
                                tag = "calendar_media_shows"
                            )
                            CalendarIconOnlyMediaSegmentIndicator(
                                iconToken = StyleKitIconToken.MOVIE,
                                selected = isMoviesMode,
                                tag = "calendar_media_movies"
                            )
                        }
                    }

                    // 6. Calendar Layout Dropdown: Grid / Agenda
                    CalendarViewDropdownChip(
                        selectedLabel = if (isAgenda) "Agenda" else "Grid",
                        selectedId = if (isAgenda) "agenda" else "grid",
                        leadingIcon = if (isAgenda) StyleKitIconToken.AGENDA_VIEW else StyleKitIconToken.GRID_VIEW,
                        options = viewDropdownOptions,
                        shape = controlChipShape,
                        onSelect = { chosen -> onSelectViewMode(chosen.id) }
                    )

                    // 7. Watchlist 2-State Toggle
                    TvSelectableChip(
                        label = "Watchlist",
                        selected = watchlistFilterEnabled,
                        onClick = onToggleWatchlistFilter,
                        shape = controlChipShape,
                        minHeight = 32.dp,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        selectedContainerColor = CalendarToolbarActiveFill,
                        selectedContentColor = MaterialTheme.colorScheme.onSurface,
                        selectedBorderColor = CalendarToolbarActiveBorder,
                        unselectedContainerColor = CalendarToolbarInactiveFill,
                        unselectedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                        leadingIcon = {
                            StyleKitIcon(
                                token = if (watchlistFilterEnabled) StyleKitIconToken.WATCHLIST_FILLED else StyleKitIconToken.WATCHLIST,
                                contentDescription = null,
                                tint = if (watchlistFilterEnabled) TraktViolet else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(13.dp)
                            )
                        },
                        modifier = Modifier.testTag("calendar_toggle_watchlist")
                    )

                    // 8. Watched Filter Toggle: Dim Watched (default) -> Hide Watched -> Show Watched
                    val isHideWatched = watchedFilter == WatchedFilterMode.HIDE_WATCHED
                    TvSelectableChip(
                        label = watchedFilter.label,
                        selected = isHideWatched,
                        onClick = onToggleWatchedFilter,
                        shape = controlChipShape,
                        minHeight = 32.dp,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        selectedContainerColor = CalendarToolbarActiveFill,
                        selectedContentColor = MaterialTheme.colorScheme.onSurface,
                        selectedBorderColor = CalendarToolbarActiveBorder,
                        unselectedContainerColor = CalendarToolbarInactiveFill,
                        unselectedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                        leadingIcon = {
                            StyleKitIcon(
                                token = if (isHideWatched) StyleKitIconToken.VISIBLE_OFF else StyleKitIconToken.VISIBLE,
                                contentDescription = null,
                                tint = if (isHideWatched) TraktViolet else EmeraldWatched,
                                modifier = Modifier.size(13.dp)
                            )
                        },
                        modifier = Modifier.testTag("calendar_toggle_watched")
                    )

                    // 9. Key Episodes Toggle (Premieres & Finales)
                    TvSelectableChip(
                        label = "Key Episodes",
                        selected = premieresFinalesOnly,
                        onClick = onTogglePremieresFinales,
                        shape = controlChipShape,
                        minHeight = 32.dp,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        selectedContainerColor = CalendarToolbarActiveFill,
                        selectedContentColor = MaterialTheme.colorScheme.onSurface,
                        selectedBorderColor = CalendarToolbarActiveBorder,
                        unselectedContainerColor = CalendarToolbarInactiveFill,
                        unselectedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                        leadingIcon = {
                            StyleKitIcon(
                                token = StyleKitIconToken.SMART_LISTS,
                                contentDescription = null,
                                tint = if (premieresFinalesOnly) TraktViolet else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(13.dp)
                            )
                        },
                        modifier = Modifier.testTag("calendar_toggle_premieres_finales")
                    )

                    // 10. Circular icon-only Sync button
                    TrakrIconOnlyChip(
                        styleToken = StyleKitIconToken.SYNC,
                        contentDescription = "Sync calendar",
                        onClick = onSync,
                        testTag = "calendar_sync_button",
                        isLoading = isSyncing,
                        size = 32.dp,
                        iconSize = 15.dp,
                        shape = CircleShape,
                        containerColor = CalendarToolbarInactiveFill,
                        borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                    )
                }
            }
        }
    }
}

@Composable
private fun CalendarWeekStepperSegmentButton(
    iconToken: StyleKitIconToken,
    contentDescription: String,
    testTag: String,
    shape: RoundedCornerShape,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        shape = shape,
        color = if (focused) TraktViolet.copy(alpha = 0.30f) else CalendarToolbarActiveFill,
        border = BorderStroke(
            width = 1.dp,
            color = if (focused) Color.Transparent else CalendarToolbarActiveBorder
        ),
        modifier = modifier
            .width(30.dp)
            .height(32.dp)
            .tvFocusBorderOverlay(
                focused = focused,
                shape = shape,
                focusScale = 1.0f
            )
            .testTag(testTag)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.fillMaxSize()
        ) {
            StyleKitIcon(
                token = iconToken,
                contentDescription = contentDescription,
                tint = Color.White,
                modifier = Modifier.size(17.dp)
            )
        }
    }
}

@Composable
private fun CalendarViewDropdownChip(
    selectedLabel: String,
    selectedId: String,
    leadingIcon: StyleKitIconToken,
    options: List<TrakrDropdownOption>,
    shape: RoundedCornerShape,
    onSelect: (TrakrDropdownOption) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()

    Surface(
        onClick = { expanded = true },
        interactionSource = interaction,
        shape = shape,
        color = CalendarToolbarActiveFill,
        border = BorderStroke(
            width = 1.dp,
            color = if (focused) Color.Transparent else CalendarToolbarActiveBorder
        ),
        modifier = Modifier
            .height(32.dp)
            .tvFocusBorderOverlay(focused = focused, shape = shape, focusScale = 1.0f)
            .testTag("calendar_view_dropdown_trigger")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
        ) {
            StyleKitIcon(
                token = leadingIcon,
                contentDescription = null,
                tint = TraktViolet,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = selectedLabel,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false
            )
            StyleKitIcon(
                token = StyleKitIconToken.DROPDOWN,
                contentDescription = "Open Calendar View",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
        }
    }

    if (expanded) {
        AlertDialog(
            onDismissRequest = { expanded = false },
            modifier = Modifier.testTag("calendar_view_dropdown_dialog"),
            title = {
                Text(
                    text = "Calendar View",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    options.forEach { option ->
                        val isOptionSelected = option.id == selectedId
                        CalendarMenuActionChip(
                            label = option.label,
                            iconToken = if (option.id == "agenda") StyleKitIconToken.AGENDA_VIEW else StyleKitIconToken.GRID_VIEW,
                            highlighted = isOptionSelected,
                            onClick = {
                                expanded = false
                                onSelect(option)
                            },
                            modifier = Modifier.testTag("calendar_view_${option.id}")
                        )
                    }
                }
            },
            confirmButton = {}
        )
    }
}

@Composable
private fun CalendarIconOnlyMediaSegmentIndicator(
    iconToken: StyleKitIconToken,
    selected: Boolean,
    tag: String
) {
    val segmentShape = RoundedCornerShape(7.dp)
    val bgColor = if (selected) CalendarToolbarActiveFill else Color.Transparent
    val fgColor = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        shape = segmentShape,
        color = bgColor,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) CalendarToolbarActiveBorder else Color.Transparent
        ),
        modifier = Modifier
            .size(28.dp)
            .testTag(tag)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.fillMaxSize()
        ) {
            StyleKitIcon(
                token = iconToken,
                contentDescription = null,
                tint = fgColor,
                modifier = Modifier.size(16.dp)
            )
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

private data class PreparedCalendarGroupItem(
    val group: CalendarDayGroup,
    val allWatched: Boolean,
    val isInWatchlist: Boolean
)

/**
 * 7-Column Weekly Grid (Monday through Sunday) with same-show daily grouping and overflow badges.
 */
@Composable
private fun WeeklyCalendarGridView(
    weekDays: List<LocalDate>,
    groupsByDate: Map<String, List<CalendarDayGroup>>,
    today: LocalDate,
    watchedFilter: WatchedFilterMode,
    filterResetKey: String = "",
    watchedEpisodeKeys: Set<String>,
    movieWatchedMap: Map<String, Boolean>,
    watchlistMediaKeys: Set<String> = emptySet(),
    watchlistMembershipByKey: Map<String, Set<String>> = emptyMap(),
    vseeLists: List<EmberWatchList> = emptyList(),
    traktWatchlistKeys: Set<String> = emptySet(),
    entryFocusRequesters: MutableMap<String, FocusRequester> = mutableMapOf(),
    firstEntryId: String? = null,
    onFocusEntry: (CalendarEntry) -> Unit,
    onOpenEntry: (CalendarEntry) -> Unit,
    onLongPressEntry: (CalendarEntry) -> Unit = {}
) {
    // Dedicated LazyListState per day column (MON..SUN) so toggling any calendar filter immediately
    // resets every day column's vertical scroll position back to the top (index 0).
    val dayListStates: List<LazyListState> = List(7) { rememberLazyListState() }
    LaunchedEffect(filterResetKey) {
        dayListStates.forEach { columnState ->
            runCatching { columnState.scrollToItem(0) }
        }
    }

    val preparedGroupsByDate = remember(
        groupsByDate,
        watchedEpisodeKeys,
        movieWatchedMap,
        watchlistMediaKeys,
        watchlistMembershipByKey,
        vseeLists,
        traktWatchlistKeys
    ) {
        groupsByDate.mapValues { (_, dayGroups) ->
            dayGroups.map { group ->
                PreparedCalendarGroupItem(
                    group = group,
                    allWatched = group.entries.all {
                        CalendarWeekEngine.isEntryWatched(it, watchedEpisodeKeys, movieWatchedMap)
                    },
                    isInWatchlist = group.entries.any {
                        CalendarWeekEngine.isEntryOnAnyWatchlist(
                            entry = it,
                            watchlistMediaKeys = watchlistMediaKeys,
                            watchlistMembershipByKey = watchlistMembershipByKey,
                            vseeLists = vseeLists,
                            traktWatchlistKeys = traktWatchlistKeys
                        )
                    }
                )
            }
        }
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .testTag("calendar_weekly_grid"),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        weekDays.forEachIndexed { dayIndex, day ->
            val iso = day.toString()
            val preparedDayGroups = preparedGroupsByDate[iso].orEmpty()
            val totalDayCount = preparedDayGroups.sumOf { it.group.count }
            val isToday = day == today
            val columnListState = dayListStates[dayIndex.coerceIn(0, dayListStates.lastIndex)]

            val colShape = RoundedCornerShape(12.dp)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(colShape)
                    .background(
                        if (isToday) TraktViolet.copy(alpha = 0.16f)
                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.36f)
                    )
                    .then(
                        if (isToday) Modifier.border(1.dp, TraktViolet.copy(alpha = 0.55f), colShape)
                        else Modifier
                    )
                    .padding(6.dp)
                    .testTag(CalendarWeekEngine.dayColumnTag(day)),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Day Column Header (Today highlighted with app purple accent)
                Surface(
                    color = if (isToday) TraktViolet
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
                                color = if (isToday) Color.White else Color.White
                            )
                            Text(
                                text = CalendarWeekEngine.formatColDate(day),
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = if (isToday) Color.White.copy(alpha = 0.92f)
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (totalDayCount > 0) {
                            Surface(
                                color = if (isToday) Color.Black.copy(alpha = 0.25f)
                                else TraktViolet.copy(alpha = 0.22f),
                                shape = CircleShape
                            ) {
                                Text(
                                    text = "$totalDayCount",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    fontWeight = FontWeight.Bold,
                                    color = if (isToday) Color.White else TraktViolet,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                }

                // Day Entries List with generous top & horizontal contentPadding so the first card's
                // bright-green focus outline is never clipped beneath the date header.
                if (preparedDayGroups.isEmpty()) {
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
                        state = columnListState,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("calendar_day_list_${day.dayOfWeek.name.lowercase(Locale.US)}"),
                        contentPadding = PaddingValues(top = 8.dp, bottom = 8.dp, start = 3.dp, end = 3.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(preparedDayGroups, key = { it.group.groupKey }) { prepared ->
                            val entry = prepared.group.primaryEntry
                            val entryFocusRequester = remember(entry.id) {
                                entryFocusRequesters.getOrPut(entry.id) { FocusRequester() }
                            }
                            WeeklyGridCellCard(
                                entry = entry,
                                isWatched = prepared.allWatched,
                                isInWatchlist = prepared.isInWatchlist,
                                dimWatchedCard = watchedFilter == WatchedFilterMode.DIM_WATCHED,
                                isMainPaneEntry = firstEntryId != null && entry.id == firstEntryId,
                                focusRequester = entryFocusRequester,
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
    isWatched: Boolean,
    isInWatchlist: Boolean,
    dimWatchedCard: Boolean,
    isMainPaneEntry: Boolean = false,
    focusRequester: FocusRequester = remember { FocusRequester() },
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
            .then(if (isMainPaneEntry) Modifier.attachMainPaneEntryFocus() else Modifier)
            .focusRequester(focusRequester)
            .onFocusChanged { if (it.isFocused) onFocused() }
            .tvFocusBorderOverlay(
                focused = focused,
                shape = shape,
                focusedStrokeWidth = 2.5.dp,
                focusScale = 1.0f
            )
            .clip(shape)
            .tvLongPressOk(onLongPress = onLongPress)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .testTag("trakt_calendar_${entry.id}")
    ) {
        // Strictly text-only card: no poster thumbnails, no unwatched episode count pills, no HEAT/ULTRA tags
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .alpha(if (dimForWatched) 0.50f else 1f)
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            // Top Row: Watchlist Bookmark + Theatrical Masks (non-VOD movies only) — air time ("TBA") and streaming service badges omitted from calendar show chips
            val isTheatricalOnlyMovieCard = remember(entry) {
                val hasVod = entry.hasHeatVod || entry.hasVodUltra || entry.resolvedHasHeatVod || entry.resolvedHasVodUltra
                com.example.ui.theme.isTheatricalOnlyMovie(
                    isShow = entry.mediaType == MediaType.SHOW,
                    availableOnVseeBox = hasVod,
                    movieStatus = entry.episodeType.ifBlank { if (!entry.isReleased) "UPCOMING" else "THEATRICAL" }
                )
            }
            if (isInWatchlist || isTheatricalOnlyMovieCard) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (isTheatricalOnlyMovieCard) {
                        com.example.ui.theme.TheatricalReleaseBadge(
                            compactIconOnly = true,
                            testTag = "calendar_theatrical_badge_${entry.id}"
                        )
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    if (isInWatchlist) {
                        Surface(
                            color = TraktViolet.copy(alpha = 0.92f),
                            shape = RoundedCornerShape(4.dp),
                            modifier = Modifier.testTag("calendar_watchlist_badge_${entry.id}")
                        ) {
                            StyleKitIcon(
                                token = StyleKitIconToken.WATCHLIST_FILLED,
                                contentDescription = "In Watchlist",
                                tint = Color.White,
                                modifier = Modifier
                                    .padding(2.5.dp)
                                    .size(10.dp)
                            )
                        }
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
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                        fontWeight = FontWeight.ExtraBold,
                        color = flagColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                }
            }

            // Show/Movie Title (enlarged for TV legibility with freed card space)
            Text(
                text = entry.title,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 13.sp,
                    lineHeight = 16.sp
                ),
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )

            // S01 : E04 + Episode Title (enlarged for crisp legibility)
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
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 11.5.sp,
                        lineHeight = 15.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Green Watched checkmark badge inset cleanly inside card padding (never collides with outer green focus outline)
            if (isWatched) {
                Box(modifier = Modifier.padding(top = 2.dp)) {
                    Surface(
                        color = EmeraldWatched.copy(alpha = 0.22f),
                        shape = TrakrStyle.BadgeShape,
                        border = BorderStroke(0.8.dp, EmeraldWatched.copy(alpha = 0.80f)),
                        modifier = Modifier.testTag("calendar_watched_badge_${entry.id}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            StyleKitIcon(
                                token = StyleKitIconToken.WATCHED,
                                contentDescription = "Watched",
                                tint = EmeraldWatched,
                                modifier = Modifier.size(11.dp)
                            )
                            Text(
                                text = "Watched",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                fontWeight = FontWeight.ExtraBold,
                                color = EmeraldWatched,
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

/**
 * Day-Grouped Agenda view: vertical list grouped by day headers with grouped show count badges.
 */
@Composable
private fun DayGroupedAgendaView(
    weekDays: List<LocalDate>,
    groupsByDate: Map<String, List<CalendarDayGroup>>,
    today: LocalDate,
    watchedFilter: WatchedFilterMode,
    filterResetKey: String = "",
    watchedEpisodeKeys: Set<String>,
    movieWatchedMap: Map<String, Boolean>,
    watchlistMediaKeys: Set<String> = emptySet(),
    watchlistMembershipByKey: Map<String, Set<String>> = emptyMap(),
    vseeLists: List<EmberWatchList> = emptyList(),
    traktWatchlistKeys: Set<String> = emptySet(),
    entryFocusRequesters: MutableMap<String, FocusRequester> = mutableMapOf(),
    firstEntryId: String? = null,
    onFocusEntry: (CalendarEntry) -> Unit,
    onOpenEntry: (CalendarEntry) -> Unit,
    onLongPressEntry: (CalendarEntry) -> Unit = {}
) {
    val agendaListState = rememberLazyListState()
    LaunchedEffect(filterResetKey) {
        runCatching { agendaListState.scrollToItem(0) }
    }
    val activeDays = remember(weekDays, groupsByDate) {
        weekDays.filter { !groupsByDate[it.toString()].isNullOrEmpty() }
    }

    LazyColumn(
        state = agendaListState,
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
                val isInWatchlist = group.entries.any {
                    CalendarWeekEngine.isEntryOnAnyWatchlist(
                        entry = it,
                        watchlistMediaKeys = watchlistMediaKeys,
                        watchlistMembershipByKey = watchlistMembershipByKey,
                        vseeLists = vseeLists,
                        traktWatchlistKeys = traktWatchlistKeys
                    )
                }
                val entryFocusRequester = remember(entry.id) {
                    entryFocusRequesters.getOrPut(entry.id) { FocusRequester() }
                }
                AgendaTextOnlyCard(
                    entry = entry,
                    groupCount = group.count,
                    isWatched = allWatched,
                    isInWatchlist = isInWatchlist,
                    dimWatchedCard = watchedFilter == WatchedFilterMode.DIM_WATCHED,
                    isMainPaneEntry = firstEntryId != null && entry.id == firstEntryId,
                    focusRequester = entryFocusRequester,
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
    isInWatchlist: Boolean,
    dimWatchedCard: Boolean,
    isMainPaneEntry: Boolean = false,
    focusRequester: FocusRequester = remember { FocusRequester() },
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
            .then(if (isMainPaneEntry) Modifier.attachMainPaneEntryFocus() else Modifier)
            .focusRequester(focusRequester)
            .onFocusChanged { if (it.isFocused) onFocused() }
            .tvFocusBorderOverlay(
                focused = focused,
                shape = shape,
                focusedStrokeWidth = 2.5.dp,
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
                    .alpha(if (dimForWatched) 0.50f else 1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                val isTheatricalOnlyAgendaMovie = remember(entry) {
                    val hasVod = entry.hasHeatVod || entry.hasVodUltra || entry.resolvedHasHeatVod || entry.resolvedHasVodUltra
                    com.example.ui.theme.isTheatricalOnlyMovie(
                        isShow = entry.mediaType == MediaType.SHOW,
                        availableOnVseeBox = hasVod,
                        movieStatus = entry.episodeType.ifBlank { if (!entry.isReleased) "UPCOMING" else "THEATRICAL" }
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CalendarBadgePill(
                        text = if (entry.mediaType == MediaType.SHOW) "SHOW" else "MOVIE",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (isTheatricalOnlyAgendaMovie) {
                        com.example.ui.theme.TheatricalReleaseBadge(
                            compactIconOnly = true,
                            testTag = "calendar_agenda_theatrical_badge_${entry.id}"
                        )
                    }
                    entry.premiereOrFinaleLabel?.let { flag ->
                        CalendarBadgePill(
                            text = flag,
                            color = if (entry.isFinale) FinaleMagenta else PremiereGold
                        )
                    }
                    if (isInWatchlist) {
                        Surface(
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.92f),
                            shape = TrakrStyle.BadgeShape,
                            modifier = Modifier.testTag("calendar_watchlist_badge_${entry.id}")
                        ) {
                            StyleKitIcon(
                                token = StyleKitIconToken.WATCHLIST_FILLED,
                                contentDescription = "In Watchlist",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier
                                    .padding(3.dp)
                                    .size(11.dp)
                            )
                        }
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
                        text = com.example.data.repository.MetadataRepository.formatRuntimeHrMin(entry.runtimeMinutes),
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
                        StyleKitIcon(
                            token = StyleKitIconToken.WATCHED,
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
    val isAvailable = entry.resolvedHasHeatVod || entry.resolvedHasVodUltra
    val fontSize = if (compact) 8.sp else 10.sp
    val padH = if (compact) 4.dp else 6.dp
    val padV = if (compact) 1.dp else 2.dp
    val statusText = when {
        isAvailable -> "Available"
        entry.isReleased -> "Aired"
        else -> "Coming Soon"
    }
    val statusColor = when {
        isAvailable -> MaterialTheme.colorScheme.primary
        entry.isReleased -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            color = statusColor.copy(alpha = 0.16f),
            shape = RoundedCornerShape(4.dp),
            modifier = Modifier.testTag("${tagPrefix}_availability_${entry.id}")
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
                StyleKitIcon(
                    token = StyleKitIconToken.CALENDAR,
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
                    if (watchedFilter != WatchedFilterMode.DIM_WATCHED && watchedFilter != WatchedFilterMode.SHOW_WATCHED) add(watchedFilter.label)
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

/**
 * Compact Calendar long-press OK sub-menu with uniformly chip-styled options:
 * Watchlist, smart Mark as Watched / Mark as Unwatched, and chip-styled Open Details.
 */
@Composable
internal fun CalendarItemActionMenuDialog(
    entry: CalendarEntry,
    isWatched: Boolean,
    isInWatchlist: Boolean,
    onToggleWatchlist: () -> Unit,
    onToggleWatched: () -> Unit,
    onOpenDetails: () -> Unit,
    onDismiss: () -> Unit
) {
    // Neutral initial focus sink: when long-pressing OK opens this dialog, NO menu action button is
    // pre-focused (so releasing/tapping OK never accidentally triggers Watchlist/Watched/Details).
    // Pressing D-pad Down/Right moves to the first option; Up/Left moves to the last option.
    val neutralSinkFocusRequester = remember { FocusRequester() }
    val firstChipFocusRequester = remember { FocusRequester() }
    val lastChipFocusRequester = remember { FocusRequester() }
    LaunchedEffect(entry.id) {
        neutralSinkFocusRequester.safeRequestFocusAfterFrame()
    }

    val subtitleText = remember(entry) {
        if (entry.mediaType == MediaType.SHOW) {
            buildString {
                entry.codeLabel?.let { append(it) }
                if (entry.episodeTitle.isNotBlank()) {
                    if (isNotEmpty()) append(" • ")
                    append(entry.episodeTitle)
                }
            }
        } else {
            entry.airDate.take(10)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = TrakrStyle.DialogShape,
        modifier = Modifier.testTag("calendar_item_action_menu"),
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitleText.isNotBlank()) {
                    Text(
                        text = subtitleText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .focusGroup(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(1.dp)
                        .focusRequester(neutralSinkFocusRequester)
                        .onPreviewKeyEvent { keyEvent ->
                            if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (keyEvent.key) {
                                Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> true
                                Key.DirectionDown, Key.DirectionRight -> {
                                    runCatching { firstChipFocusRequester.requestFocus() }
                                    true
                                }
                                Key.DirectionUp, Key.DirectionLeft -> {
                                    runCatching { lastChipFocusRequester.requestFocus() }
                                    true
                                }
                                else -> false
                            }
                        }
                        .focusable()
                        .testTag("calendar_menu_neutral_focus_sink")
                )
                CalendarMenuActionChip(
                    label = if (isInWatchlist) "Remove from Watchlist" else "Add to Watchlist",
                    iconToken = if (isInWatchlist) StyleKitIconToken.WATCHLIST_FILLED else StyleKitIconToken.WATCHLIST,
                    highlighted = isInWatchlist,
                    onClick = onToggleWatchlist,
                    modifier = Modifier
                        .focusRequester(firstChipFocusRequester)
                        .testTag("calendar_menu_watchlist")
                )
                CalendarMenuActionChip(
                    label = if (isWatched) "Mark as Unwatched" else "Mark as Watched",
                    iconToken = if (isWatched) StyleKitIconToken.WATCHED else StyleKitIconToken.UNWATCHED,
                    highlighted = isWatched,
                    accentColor = if (isWatched) EmeraldWatched else TraktViolet,
                    onClick = onToggleWatched,
                    modifier = Modifier.testTag("calendar_menu_toggle_watched")
                )
                CalendarMenuActionChip(
                    label = "Open Details",
                    iconToken = StyleKitIconToken.INFO,
                    highlighted = false,
                    onClick = onOpenDetails,
                    modifier = Modifier
                        .focusRequester(lastChipFocusRequester)
                        .testTag("calendar_menu_open_details")
                )
            }
        },
        confirmButton = {}
    )
}

@Composable
private fun CalendarMenuActionChip(
    label: String,
    iconToken: StyleKitIconToken,
    highlighted: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accentColor: Color = TraktViolet
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val chipShape = TrakrStyle.ChipShape
    val containerColor = when {
        highlighted -> accentColor.copy(alpha = 0.22f)
        focused -> TraktViolet.copy(alpha = 0.16f)
        else -> CalendarToolbarInactiveFill
    }
    val borderColor = when {
        focused -> Color.Transparent
        highlighted -> accentColor.copy(alpha = 0.85f)
        else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.42f)
    }

    Surface(
        onClick = onClick,
        interactionSource = interaction,
        shape = chipShape,
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .tvFocusBorderOverlay(focused = focused, shape = chipShape, focusScale = 1.0f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            StyleKitIcon(
                token = iconToken,
                contentDescription = null,
                tint = if (highlighted) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
