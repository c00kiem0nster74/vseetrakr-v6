package com.example.ember.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.view.inputmethod.InputMethodManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.example.data.repository.CuratedDiscoverItem
import com.example.data.repository.EpisodeMilestoneTagger
import com.example.data.repository.MetadataRepository
import com.example.data.repository.ShowStatusFormatter
import com.example.data.repository.VoiceSearchNormalizer
import com.example.data.repository.WatchProgressRepository
import com.example.ember.ContinueWatchingRailItem
import com.example.ember.EmberCard
import com.example.ember.EmberFilters
import com.example.ember.EmberSortOption
import com.example.ember.FocusedMediaFocusMode
import com.example.ember.FocusedMediaHeroUiModel
import com.example.ember.LocalPreferredVoiceAppPackage
import com.example.ember.VoiceSearchHelper
import com.example.model.CalendarEntry
import com.example.model.MediaType
import com.example.ui.StyleKitIcon
import com.example.ui.StyleKitIconToken
import com.example.ui.components.AttachedFocusRequester
import com.example.ui.components.LocalMainPaneEntryRequester
import com.example.ui.components.attachSafeFocusRequester
import com.example.ui.components.rememberAttachedFocusRequester
import com.example.ui.components.safeDirectionalFocus
import com.example.ui.components.tvFocusBorderOverlay
import com.example.ui.components.tvLongPressOk
import com.example.ui.theme.EmeraldWatched
import com.example.ui.theme.FutureReleaseDateGold
import com.example.ui.theme.TraktViolet
import com.example.ui.theme.TrakrDropdownOption
import com.example.ui.theme.TrakrDropdownSelector
import com.example.ui.theme.TrakrIconOnlyChip
import com.example.ui.theme.TrakrIconToken
import com.example.ui.theme.TrakrIcons
import com.example.ui.theme.TrakrOriginatingServiceBadge
import com.example.ui.theme.TrakrStyle
import com.example.ui.theme.TrakrStyleIcon
import java.util.Locale
import kotlin.math.roundToInt

private val SplitHeroImdbGold = Color(0xFFF5C518)
private val SplitProgressCardSurface = Color(0xFF151923)
private val SplitUnwatchedGold = Color(0xFFF59E0B)
private val SplitUnwatchedInk = Color(0xFF1F1300)
private val SplitKeyEpSeriesPremiere = Color(0xFF059669)
private val SplitKeyEpSeasonPremiere = Color(0xFF0284C7)
private val SplitKeyEpSeriesFinale = Color(0xFFDC2626)
private val SplitKeyEpSeasonFinale = Color(0xFFEC4899)
private const val HOME_CARD_LONG_PRESS_MS = 450L

/**
 * Resolves compact Key Episode milestone badges (Series/Season Premiere, Series/Season Finale,
 * or Key Episode) for TV show cards on the Home 2-column vertical poster list using existing
 * milestone flags from [CalendarEntry], [CuratedDiscoverItem], [ContinueWatchingRailItem],
 * and [EmberCard]. Returns null for movies or standard non-milestone episodes.
 */
internal object HomeKeyEpisodeBadgeResolver {
    fun buildMilestoneLookup(
        calendarEntries: List<CalendarEntry>,
        discoverItems: List<CuratedDiscoverItem>
    ): Map<String, String> {
        val lookup = LinkedHashMap<String, String>()
        calendarEntries.forEach { entry ->
            if (entry.mediaType != MediaType.SHOW) return@forEach
            val label = entry.premiereOrFinaleLabel?.trim()?.takeIf { it.isNotBlank() }
                ?: when {
                    entry.isPremiere && entry.seasonNumber == 1 && entry.episodeNumber == 1 -> "SERIES PREMIERE"
                    entry.isPremiere -> "SEASON PREMIERE"
                    entry.isFinale -> "SEASON FINALE"
                    else -> null
                }
                ?: return@forEach
            val normalized = normalizeBadgeLabel(label) ?: return@forEach
            if (entry.tmdbId > 0) {
                lookup.putIfAbsent("show/${entry.tmdbId}", normalized)
                lookup.putIfAbsent("tv_${entry.tmdbId}", normalized)
            }
        }
        discoverItems.forEach { item ->
            if (!item.card.isShow) return@forEach
            val label = normalizeBadgeLabel(item.milestoneBadgeLabel) ?: return@forEach
            lookup.putIfAbsent(item.card.key, label)
            lookup.putIfAbsent(item.card.toProgressMediaKey(), label)
        }
        return lookup
    }

    fun resolveForCard(
        card: EmberCard,
        continueWatchingItem: ContinueWatchingRailItem?,
        milestoneLookup: Map<String, String>
    ): String? {
        if (!card.isShow) return null
        milestoneLookup[card.key]?.let { return it }
        milestoneLookup[card.toProgressMediaKey()]?.let { return it }

        if (continueWatchingItem != null) {
            normalizeBadgeLabel(continueWatchingItem.badgeText)?.let { return it }
            val s = continueWatchingItem.seasonNumber ?: 0
            val e = continueWatchingItem.episodeNumber ?: 0
            if (s == 1 && e == 1) return "SERIES PREMIERE"
            if (s > 1 && e == 1) return "SEASON PREMIERE"
        }

        normalizeBadgeLabel(card.catalogStatus)?.let { return it }
        return null
    }

    internal fun normalizeBadgeLabel(raw: String?): String? {
        val upper = raw?.trim()?.uppercase(Locale.US).orEmpty()
        if (upper.isBlank()) return null
        return when {
            upper.contains("SERIES PREMIERE") -> "SERIES PREMIERE"
            upper.contains("SEASON PREMIERE") -> "SEASON PREMIERE"
            upper.contains("SERIES FINALE") -> "SERIES FINALE"
            upper.contains("SEASON FINALE") || upper.contains("MID-SEASON FINALE") -> "SEASON FINALE"
            upper.contains("KEY EPISODE") -> "KEY EPISODE"
            upper.contains("PREMIERE") -> "PREMIERE"
            upper.contains("FINALE") -> "FINALE"
            else -> null
        }
    }

    fun badgeColor(label: String): Color = when {
        label.contains("SERIES PREMIERE", ignoreCase = true) -> SplitKeyEpSeriesPremiere
        label.contains("SEASON PREMIERE", ignoreCase = true) -> SplitKeyEpSeasonPremiere
        label.contains("SERIES FINALE", ignoreCase = true) -> SplitKeyEpSeriesFinale
        label.contains("SEASON FINALE", ignoreCase = true) -> SplitKeyEpSeasonFinale
        label.contains("PREMIERE", ignoreCase = true) -> SplitKeyEpSeasonPremiere
        label.contains("FINALE", ignoreCase = true) -> SplitKeyEpSeasonFinale
        else -> TraktViolet
    }
}

/**
 * Formats next unwatched TV episodes strictly as `S## : E##` (e.g., `S02 : E03`)
 * and resolves show caught-up state for the 2-column vertical poster list.
 */
internal object HomeEpisodeFormatHelper {
    private val epCodeRegex = Regex("S(\\d{1,2})\\s*[:·\\-xE]?\\s*E?(\\d{1,3})", RegexOption.IGNORE_CASE)

    fun formatPadded(seasonNumber: Int?, episodeNumber: Int?): String? {
        val s = seasonNumber ?: return null
        val e = episodeNumber ?: return null
        if (s < 0 || e <= 0) return null
        return String.format(Locale.US, "S%02d : E%02d", s, e)
    }

    fun formatFromRawCode(raw: String?): String? {
        val clean = raw?.trim().orEmpty()
        if (clean.isBlank()) return null
        val match = epCodeRegex.find(clean) ?: return null
        val s = match.groupValues.getOrNull(1)?.toIntOrNull() ?: return null
        val e = match.groupValues.getOrNull(2)?.toIntOrNull() ?: return null
        return formatPadded(s, e)
    }

    fun resolveNextEpisodeForShowCard(
        card: EmberCard,
        continueWatchingItem: ContinueWatchingRailItem?
    ): String? {
        if (!card.isShow) return null
        if (continueWatchingItem != null) {
            formatPadded(continueWatchingItem.seasonNumber, continueWatchingItem.episodeNumber)?.let { return it }
            formatFromRawCode(continueWatchingItem.badgeText)?.let { return it }
            formatFromRawCode(continueWatchingItem.subtitle)?.let { return it }
        }
        return null
    }

    private val leadingEpCodePrefixRegex =
        Regex("^S\\d{1,2}\\s*[:·\\-xE]?\\s*E?\\d{1,3}\\s*(?:[·•\\-–—:]\\s*)?", RegexOption.IGNORE_CASE)

    fun parseSeasonEpisode(label: String?): Pair<Int, Int>? {
        val clean = label?.trim().orEmpty()
        if (clean.isBlank()) return null
        val match = epCodeRegex.find(clean) ?: return null
        val s = match.groupValues.getOrNull(1)?.toIntOrNull() ?: return null
        val e = match.groupValues.getOrNull(2)?.toIntOrNull() ?: return null
        return if (s >= 0 && e > 0) s to e else null
    }

    fun cleanEpisodeTitle(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isBlank()) return null
        val stripped = trimmed.replace(leadingEpCodePrefixRegex, "").trim()
        if (stripped.isBlank()) return null
        val lower = stripped.lowercase(Locale.US)
        if (lower == "continue watching" || lower == "resume movie" || lower == "up next" || lower == "caught up") {
            return null
        }
        return stripped
    }

    fun resolveEpisodeTitleForShowCard(
        card: EmberCard,
        continueWatchingItem: ContinueWatchingRailItem?,
        nextEpisodeLabel: String?,
        calendarEntries: List<com.example.model.CalendarEntry> = emptyList(),
        focusedHero: FocusedMediaHeroUiModel? = null
    ): String? {
        if (!card.isShow) return null
        cleanEpisodeTitle(continueWatchingItem?.episodeTitle)?.let { return it }
        cleanEpisodeTitle(continueWatchingItem?.subtitle)?.let { return it }

        val targetPair = parseSeasonEpisode(nextEpisodeLabel)
            ?: if (continueWatchingItem?.seasonNumber != null && continueWatchingItem.episodeNumber != null) {
                continueWatchingItem.seasonNumber to continueWatchingItem.episodeNumber
            } else null

        if (calendarEntries.isNotEmpty()) {
            val matchingEntry = calendarEntries.firstOrNull { entry ->
                entry.mediaType == com.example.model.MediaType.SHOW &&
                    ((card.tmdbId > 0 && entry.tmdbId == card.tmdbId) ||
                        entry.title.equals(card.title, ignoreCase = true)) &&
                    (targetPair == null ||
                        (entry.seasonNumber == targetPair.first && entry.episodeNumber == targetPair.second))
            }
            cleanEpisodeTitle(matchingEntry?.episodeTitle)?.let { return it }
        }

        if (focusedHero != null && focusedHero.cardKey == card.key) {
            val heroPair = parseSeasonEpisode(focusedHero.episodeCode)
            if (targetPair == null || heroPair == null || heroPair == targetPair) {
                cleanEpisodeTitle(focusedHero.episodeName)?.let { return it }
            }
        }
        return null
    }

    fun resolveShowCaughtUp(
        card: EmberCard,
        nextEpisodeLabel: String?,
        isWatched: Boolean,
        trackedUnwatchedCount: Int?,
        showWatchedFlag: Boolean?
    ): Boolean {
        if (!card.isShow) return false
        if (!nextEpisodeLabel.isNullOrBlank()) return false
        if (isWatched || showWatchedFlag == true) return true
        return trackedUnwatchedCount != null && trackedUnwatchedCount <= 0
    }
}

/**
 * Shared top focused-title bar spanning above the 50/50 split workspace while keeping the
 * upper-right `Date • Time` clock pill completely untouched and clear via [tvTopBarClockSafeArea].
 */
@Composable
internal fun SplitFocusedTitleBar(
    title: String,
    fallbackTitle: String,
    modifier: Modifier = Modifier,
    rowTestTag: String = "unified_top_header_row",
    titleTestTag: String = "hero_title"
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(TrakrStyle.TopBarHeight)
            .tvTopBarClockSafeArea()
            .testTag(rowTestTag),
        contentAlignment = Alignment.CenterStart
    ) {
        Text(
            text = title.ifBlank { fallbackTitle.ifBlank { "Shows" } },
            style = MaterialTheme.typography.headlineMedium.copy(
                fontSize = 27.sp,
                lineHeight = 32.sp,
                fontWeight = FontWeight.Bold
            ),
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(titleTestTag)
        )
    }
}

/**
 * Left-column Hero Metadata, Progress & Synopsis panel for the equal 50/50 split workspace:
 * - Starts flush at the top baseline of the 50/50 split row (aligned horizontally with the top of
 *   the right 2-column poster list).
 * - Standardized Calendar-height (`24.dp`, `RoundedCornerShape(6.dp)`) metadata chips stacked in
 *   two explicit rows:
 *   - Row 1: Genre, Streaming Service, Release Year, Status, and `# of Seasons` (Shows only).
 *   - Row 2: MPAA rating, IMDb rating, RT rating, and Metascore rating.
 * - Compact watch-progress bar placed directly BETWEEN Metadata Row 2 and Synopsis text.
 * - Synopsis text sized 2 typography steps larger (`18.sp`, `lineHeight = 24.sp`) with clean
 *   ellipsis overflow.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HomeSplitHeroPanel(
    hero: FocusedMediaHeroUiModel?,
    fallbackTitle: String,
    modifier: Modifier = Modifier,
    bannerTestTag: String = "home_focused_hero_banner"
) {
    val context = LocalContext.current
    val canvasBg = MaterialTheme.colorScheme.background
    val heroShape = RoundedCornerShape(14.dp)

    Box(
        modifier = modifier
            .clip(heroShape)
            .background(canvasBg)
            .testTag(bannerTestTag)
    ) {
        if (hero == null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 4.dp, vertical = 0.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Highlight any ${if (fallbackTitle.equals("Movies", ignoreCase = true)) "movie" else "show"} on the right to preview genres, streaming service, ratings, release status, and watch progress.",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 18.sp,
                        lineHeight = 24.sp,
                        fontWeight = FontWeight.Normal
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("hero_description")
                )
            }
            return
        }

        // Subtle ambient backdrop melting seamlessly into the dark charcoal canvas
        val backdropUrl = remember(hero.backdropUrl, hero.posterUrl) {
            EmberCard.resolvePosterUrl(
                hero.backdropUrl?.takeIf { it.isNotBlank() } ?: hero.posterUrl,
                width = 780
            )
        }
        if (!backdropUrl.isNullOrBlank()) {
            val backdropReq = remember(context, backdropUrl) {
                ImageRequest.Builder(context)
                    .data(backdropUrl)
                    .crossfade(true)
                    .build()
            }
            AsyncImage(
                model = backdropReq,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alpha = 0.22f,
                modifier = Modifier.fillMaxSize()
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        colorStops = arrayOf(
                            0.0f to canvasBg.copy(alpha = 0.96f),
                            0.55f to canvasBg.copy(alpha = 0.80f),
                            1.0f to canvasBg.copy(alpha = 0.95f)
                        )
                    )
                )
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to canvasBg.copy(alpha = 0.40f),
                            0.62f to Color.Transparent,
                            1.0f to canvasBg
                        )
                    )
                )
        )

        val isMovieHero = !hero.isShow || hero.focusMode == FocusedMediaFocusMode.MOVIE
        val genreSummary = remember(hero.genres) {
            hero.genres
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .distinct()
                .take(3)
                .joinToString(" • ")
        }
        val cleanMpaa = remember(hero.contentRating) {
            hero.contentRating.trim()
                .takeIf { it.isNotBlank() && !it.equals("N/A", ignoreCase = true) }
                .orEmpty()
        }
        val cleanImdb = remember(hero.imdbRating) {
            hero.imdbRating.trim()
                .takeIf { it.isNotBlank() && !it.equals("N/A", ignoreCase = true) && it != "0.0" }
                .orEmpty()
        }
        val cleanRt = remember(hero.rottenTomatoes) {
            hero.rottenTomatoes.trim()
                .takeIf { it.isNotBlank() && !it.equals("N/A", ignoreCase = true) }
                .orEmpty()
        }
        val cleanMetascore = remember(hero.metascore) {
            hero.metascore.trim()
                .takeIf { it.isNotBlank() && !it.equals("N/A", ignoreCase = true) }
                .orEmpty()
        }

        // Row 2 content: Genre on the left + SERVICE pill (TV) or IN THEATRES badge (Movies) on the same row
        val showRow2ServicePill = !isMovieHero && hero.originatingService.isNotBlank()
        val showRow2InTheatresBadge = isMovieHero && hero.isTheatricalRelease
        val hasRow2Content = genreSummary.isNotBlank() || showRow2ServicePill || showRow2InTheatresBadge

        // Row 4 content (strictly omitting any missing/null/empty/N/A values)
        val movieYear = remember(isMovieHero, hero.yearDisplay) {
            if (isMovieHero) HomeHeroMetadataFormatter.formatMovieYear(hero.yearDisplay) else ""
        }
        val movieRuntime = remember(isMovieHero, hero.runtimeDisplay, hero.runtimeMinutes) {
            if (!isMovieHero) ""
            else hero.runtimeDisplay.trim()
                .takeIf { it.isNotBlank() && !it.equals("N/A", ignoreCase = true) }
                ?: hero.runtimeMinutes.takeIf { it > 0 }?.let { mins ->
                    MetadataRepository.formatMovieRuntimeStrict(mins)
                        .takeUnless { it.equals("N/A", ignoreCase = true) }
                }.orEmpty()
        }
        val showMovieWatchedBadge = isMovieHero && (hero.isWatched || hero.progressFraction >= 0.96f)

        val airedSeasonsLabel = remember(isMovieHero, hero.airedSeasonsCount) {
            if (isMovieHero) null else ShowStatusFormatter.formatAiredSeasonsLabel(hero.airedSeasonsCount)
        }
        val showYearSpan = remember(isMovieHero, hero.yearDisplay, hero.showStatus) {
            if (isMovieHero) ""
            else HomeHeroMetadataFormatter.formatShowYearSpan(
                rawYearDisplay = hero.yearDisplay,
                showStatus = hero.showStatus
            )
        }
        val endedOrCanceledBadge = remember(isMovieHero, hero.showStatus) {
            if (isMovieHero) null else EpisodeMilestoneTagger.resolveShowEndedOrCanceledBadge(hero.showStatus)
        }
        val returningStatusBadge = remember(isMovieHero, hero.showStatus, hero.expectedReturnDateIso, endedOrCanceledBadge) {
            if (!isMovieHero && endedOrCanceledBadge == null) {
                ShowStatusFormatter.resolveReturningStatusLabel(
                    showStatus = hero.showStatus,
                    expectedReturnDateIso = hero.expectedReturnDateIso
                )
            } else null
        }
        val showStatusBadge = remember(endedOrCanceledBadge, returningStatusBadge) {
            val raw = endedOrCanceledBadge ?: returningStatusBadge ?: return@remember null
            if (raw.equals("Returning", ignoreCase = true)) "RETURNING" else raw.uppercase(Locale.US)
        }

        val hasRow4Chips = cleanMpaa.isNotBlank() || if (isMovieHero) {
            movieYear.isNotBlank() || movieRuntime.isNotBlank() || showMovieWatchedBadge
        } else {
            !airedSeasonsLabel.isNullOrBlank() || showYearSpan.isNotBlank() || showStatusBadge != null
        }

        val hasRow5Ratings = cleanImdb.isNotBlank() ||
            cleanRt.isNotBlank() ||
            cleanMetascore.isNotBlank() ||
            hero.personalRating != null

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 4.dp, vertical = 0.dp)
        ) {
            // Hero Top Rows (Rows 2–5 below Title Row 1):
            // - Row 2: Genre on left + SERVICE pill (TV) or IN THEATRES badge (Movies) on same row
            // - Row 3: Fixed 10.dp vertical spacer
            // - Row 4: TV (MPAA, Season Count, Release Range, Status) | Movies (MPAA, Year, Runtime, Watched)
            // - Row 5: IMDb, RT, Meta Score, My Rating (tightly stacked below Row 4)
            // - Row 6: Fixed 10.dp vertical spacer before untouched progress bar
            UnscaledChipScope {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(if (isMovieHero) "hero_movie_metadata_row" else "hero_show_metadata_row")
                ) {
                    // Row 2: Genre data on the left, followed by SERVICE (TV) or IN THEATRES (Movies) on the same row.
                    // Always reserve fixed minimum height so vertical spacing never shifts when metadata is missing.
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = TrakrStyle.MetadataChipHeight)
                            .testTag("hero_genre_service_row"),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (hasRow2Content) {
                            if (genreSummary.isNotBlank()) {
                                Text(
                                    text = genreSummary,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .weight(1f, fill = false)
                                        .testTag("hero_genres")
                                )
                            }
                            if (showRow2ServicePill) {
                                TrakrOriginatingServiceBadge(
                                    serviceName = hero.originatingService,
                                    testTag = "hero_originating_service_badge"
                                )
                            } else if (showRow2InTheatresBadge) {
                                com.example.ui.theme.TheatricalReleaseBadge(
                                    compactIconOnly = false,
                                    testTag = "hero_theatrical_badge"
                                )
                            }
                        }
                    }

                    // Row 3: Fixed 10.dp vertical spacer (always preserved for consistent layout rhythm)
                    Spacer(
                        modifier = Modifier
                            .height(10.dp)
                            .testTag("hero_top_spacer")
                    )

                    // Row 4:
                    // - TV Shows: MPAA, Season Count, release range ("2020 - 2023" or "2019 - ?"), Status
                    // - Movies: MPAA, Release Year, Run Time, Watched badge (when applicable)
                    // Always reserve fixed minimum height via Box wrapper (FlowRow collapses to 0dp when childless).
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = TrakrStyle.MetadataChipHeight)
                            .testTag("hero_metadata_row_1"),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (hasRow4Chips) {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                            if (cleanMpaa.isNotBlank()) {
                                HomeCompactMetaBadge(
                                    text = cleanMpaa,
                                    testTag = "hero_content_rating"
                                )
                            }
                            if (isMovieHero) {
                                if (movieYear.isNotBlank()) {
                                    HomeCompactMetaBadge(
                                        text = movieYear,
                                        testTag = "hero_meta_year"
                                    )
                                }
                                if (movieRuntime.isNotBlank()) {
                                    HomeCompactMetaBadge(
                                        text = movieRuntime,
                                        testTag = "hero_movie_runtime"
                                    )
                                }
                                if (showMovieWatchedBadge) {
                                    HomeCompactMetaBadge(
                                        text = "WATCHED",
                                        containerColor = EmeraldWatched.copy(alpha = 0.22f),
                                        contentColor = EmeraldWatched,
                                        borderColor = EmeraldWatched.copy(alpha = 0.72f),
                                        leadingIconToken = StyleKitIconToken.WATCHED,
                                        leadingIconTint = EmeraldWatched,
                                        fontWeight = FontWeight.ExtraBold,
                                        testTag = "hero_movie_watched_badge"
                                    )
                                }
                            } else {
                                if (!airedSeasonsLabel.isNullOrBlank()) {
                                    HomeCompactMetaBadge(
                                        text = airedSeasonsLabel,
                                        fontWeight = FontWeight.ExtraBold,
                                        testTag = "hero_aired_seasons_badge"
                                    )
                                }
                                if (showYearSpan.isNotBlank()) {
                                    HomeCompactMetaBadge(
                                        text = showYearSpan,
                                        testTag = "hero_meta_year"
                                    )
                                }
                                if (showStatusBadge != null) {
                                    val isCanceled = showStatusBadge == "CANCELED"
                                    val isReturning = endedOrCanceledBadge == null
                                    val badgeColor = when {
                                        isCanceled -> MaterialTheme.colorScheme.error
                                        isReturning -> MaterialTheme.colorScheme.primary
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                    HomeCompactMetaBadge(
                                        text = showStatusBadge,
                                        containerColor = badgeColor.copy(alpha = 0.22f),
                                        contentColor = if (isCanceled) Color(0xFFFCA5A5) else MaterialTheme.colorScheme.onSurface,
                                        borderColor = badgeColor.copy(alpha = 0.72f),
                                        fontWeight = FontWeight.ExtraBold,
                                        testTag = "hero_show_status_badge"
                                    )
                                }
                            }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(5.dp))

                    // Row 5: IMDb rating, RT rating, Meta Score, and My Rating
                    // Always reserve fixed minimum height via Box wrapper so missing ratings keep a blank row.
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = TrakrStyle.MetadataChipHeight)
                            .testTag("hero_metadata_row_2"),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (hasRow5Ratings) {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                            if (cleanImdb.isNotBlank()) {
                                com.example.ui.theme.TrakrImdbRatingChip(
                                    rating = cleanImdb,
                                    votes = hero.imdbVotes,
                                    testTag = "hero_imdb_rating",
                                    modifier = Modifier.align(Alignment.CenterVertically)
                                )
                            }
                            if (cleanRt.isNotBlank()) {
                                val rtDisplay = if (cleanRt.startsWith("RT", ignoreCase = true)) cleanRt else "RT $cleanRt"
                                HomeCompactMetaBadge(
                                    text = rtDisplay,
                                    containerColor = Color(0xFFEF4444).copy(alpha = 0.16f),
                                    borderColor = Color(0xFFEF4444).copy(alpha = 0.65f),
                                    testTag = "hero_rt_rating"
                                )
                            }
                            if (cleanMetascore.isNotBlank()) {
                                val mcNumeric = cleanMetascore.substringBefore('/').trim().toIntOrNull()
                                val mcAccent = when {
                                    mcNumeric != null && mcNumeric >= 61 -> EmeraldWatched
                                    mcNumeric != null && mcNumeric >= 40 -> SplitUnwatchedGold
                                    else -> Color(0xFFEF4444)
                                }
                                val mcDisplay = if (cleanMetascore.startsWith("MC", ignoreCase = true)) cleanMetascore else "MC $cleanMetascore"
                                HomeCompactMetaBadge(
                                    text = mcDisplay,
                                    containerColor = mcAccent.copy(alpha = 0.18f),
                                    borderColor = mcAccent.copy(alpha = 0.65f),
                                    testTag = "hero_metascore_rating"
                                )
                            }
                            val personalScore = hero.personalRating
                            if (personalScore != null) {
                                val ratingLevel = com.example.ember.PersonalRatingLevel.fromScore(personalScore)
                                val ratingAccent = when (ratingLevel) {
                                    com.example.ember.PersonalRatingLevel.LOVED_IT -> Color(0xFF34D399)
                                    com.example.ember.PersonalRatingLevel.LIKED_IT -> MaterialTheme.colorScheme.primary
                                    com.example.ember.PersonalRatingLevel.IT_WAS_OKAY -> SplitUnwatchedGold
                                    com.example.ember.PersonalRatingLevel.DISLIKED_IT -> Color(0xFFF97316)
                                    com.example.ember.PersonalRatingLevel.HATED_IT -> Color(0xFFEF4444)
                                    null -> MaterialTheme.colorScheme.primary
                                }
                                HomeCompactMetaBadge(
                                    text = "My $personalScore/4 ★",
                                    containerColor = ratingAccent.copy(alpha = 0.20f),
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                    borderColor = ratingAccent.copy(alpha = 0.72f),
                                    fontWeight = FontWeight.Bold,
                                    testTag = "hero_personal_rating"
                                )
                            }
                            }
                        }
                    }
                }
            }

            // Row 6: Fixed 10.dp vertical spacer before the untouched progress bar
            Spacer(
                modifier = Modifier
                    .height(10.dp)
                    .testTag("hero_bottom_spacer")
            )

            // 2. Compact Watch-Progress Bar placed directly BETWEEN Metadata Row 2 and Synopsis
            val endBound = remember(isMovieHero, hero.runtimeMinutes, hero.runtimeDisplay) {
                if (isMovieHero) {
                    MetadataRepository.formatMovieRuntimeStrict(hero.runtimeMinutes, hero.runtimeDisplay)
                } else {
                    hero.runtimeDisplay.trim().ifBlank { "N/A" }
                }
            }
            val startBound = remember(hero.runtimeMinutes, hero.progressFraction, endBound) {
                if (endBound.equals("N/A", ignoreCase = true)) {
                    "N/A"
                } else if (hero.runtimeMinutes > 0 && hero.progressFraction > 0.01f) {
                    val elapsed = (hero.runtimeMinutes * hero.progressFraction.coerceIn(0f, 1f)).roundToInt()
                    MetadataRepository.formatRuntimeHrMin(elapsed, allowZero = true)
                } else {
                    "0 hr 00 min"
                }
            }
            val unwatchedCount = remember(
                hero.unwatchedAvailableCount,
                hero.totalAiredEpisodes,
                hero.watchedEpisodes
            ) {
                when {
                    hero.unwatchedAvailableCount > 0 -> hero.unwatchedAvailableCount
                    hero.totalAiredEpisodes > 0 -> (hero.totalAiredEpisodes - hero.watchedEpisodes).coerceAtLeast(0)
                    else -> 0
                }
            }
            val nextEpLabel = remember(isMovieHero, hero.nextEpisodeCode, hero.episodeCode) {
                if (isMovieHero) null
                else {
                    val raw = hero.nextEpisodeCode.trim().ifBlank { hero.episodeCode.trim() }
                    val formatted = HomeEpisodeFormatHelper.formatFromRawCode(raw) ?: raw
                    if (formatted.isNotBlank()) "Next Ep: $formatted" else null
                }
            }

            HomeSplitWatchProgressCard(
                progressPercent = hero.progressPercent,
                progressFraction = hero.progressFraction,
                elapsedLabel = startBound,
                totalRuntimeLabel = endBound,
                originalAirText = hero.originalAirDate.ifBlank { "TBA" },
                lastWatchedText = hero.lastWatchedDate.ifBlank { "Never" },
                isShow = !isMovieHero,
                watchedCount = hero.watchedEpisodes,
                totalAiredCount = hero.totalAiredEpisodes,
                unwatchedAiredCount = unwatchedCount,
                nextEpisodeLabel = nextEpLabel,
                isCaughtUp = !isMovieHero && hero.totalAiredEpisodes > 0 && hero.watchedEpisodes >= hero.totalAiredEpisodes,
                modifier = Modifier.testTag("hero_progress_card")
            )

            Spacer(modifier = Modifier.height(10.dp))

            // 3. Synopsis Text (increased 2 typography steps to 18.sp / 24.sp line height, below Progress Bar)
            val descText = hero.description.ifBlank {
                if (hero.isLoadingDetails) "Loading description…" else "Select to view full details, cast, and streaming options."
            }
            Text(
                text = descText,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 18.sp,
                    lineHeight = 24.sp,
                    fontWeight = FontWeight.Normal
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = true)
                    .testTag("hero_description")
            )
        }
    }
}

@Composable
private fun HomeCompactMetaBadge(
    text: String,
    testTag: String,
    containerColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    borderColor: Color = MaterialTheme.colorScheme.outline.copy(alpha = 0.72f),
    leadingIconToken: StyleKitIconToken? = null,
    leadingIconTint: Color = contentColor,
    fontWeight: FontWeight = FontWeight.Bold
) {
    Surface(
        color = containerColor,
        shape = TrakrStyle.BadgeShape,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .height(TrakrStyle.MetadataChipHeight)
            .semantics(mergeDescendants = true) {}
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (leadingIconToken != null) {
                StyleKitIcon(
                    token = leadingIconToken,
                    contentDescription = null,
                    tint = leadingIconTint,
                    modifier = Modifier.size(12.dp)
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = fontWeight,
                color = contentColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Compact 2-row watch-progress card designed specifically for the ~60%-width Left Column
 * so every status string remains legible and unclipped:
 * - Shows: Watch Progress + Next Ep + Unwatched badge, Original Air + Last Watched, progress bar.
 * - Movies: Movie-only progress + runtime + Released/Last Watched with zero episode/season strings.
 */
@Composable
internal fun HomeSplitWatchProgressCard(
    progressPercent: Int,
    progressFraction: Float,
    elapsedLabel: String,
    totalRuntimeLabel: String,
    originalAirText: String,
    lastWatchedText: String,
    isShow: Boolean,
    watchedCount: Int = 0,
    totalAiredCount: Int = 0,
    unwatchedAiredCount: Int = 0,
    nextEpisodeLabel: String? = null,
    isCaughtUp: Boolean = false,
    modifier: Modifier = Modifier
) {
    val safePercent = progressPercent.coerceIn(0, 100)
    val safeFraction = progressFraction.coerceIn(0f, 1f)

    UnscaledChipScope {
        Surface(
            color = SplitProgressCardSurface,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, TraktViolet.copy(alpha = 0.36f)),
            modifier = modifier
                .fillMaxWidth()
                .testTag("nabo_watch_info_panel")
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                // Row 1: Watch Progress heading + (Shows only) Next Ep & Unwatched pill
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val progressHeading = if (isShow && totalAiredCount > 0) {
                        "Watch Progress • $safePercent% ($watchedCount/$totalAiredCount)"
                    } else {
                        "Watch Progress • $safePercent%"
                    }
                    Text(
                        text = progressHeading,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = TraktViolet,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .testTag("hero_progress_label")
                    )

                    if (isShow) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.testTag("watch_progress_show_cluster")
                        ) {
                            if (!nextEpisodeLabel.isNullOrBlank()) {
                                Text(
                                    text = nextEpisodeLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFFE5E7EB),
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.testTag("watch_progress_next_ep")
                                )
                            }
                            if (unwatchedAiredCount > 0) {
                                Surface(
                                    color = SplitUnwatchedGold,
                                    shape = RoundedCornerShape(5.dp),
                                    modifier = Modifier
                                        .semantics(mergeDescendants = true) {}
                                        .testTag("watch_progress_unwatched_pill")
                                ) {
                                    Text(
                                        text = "$unwatchedAiredCount unwatched",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = SplitUnwatchedInk,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.5.dp)
                                    )
                                }
                            } else if (isCaughtUp) {
                                Surface(
                                    color = EmeraldWatched.copy(alpha = 0.22f),
                                    shape = RoundedCornerShape(5.dp),
                                    border = BorderStroke(1.dp, EmeraldWatched.copy(alpha = 0.70f)),
                                    modifier = Modifier.testTag("watch_progress_caught_up_pill")
                                ) {
                                    Text(
                                        text = "Caught Up",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = EmeraldWatched,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.5.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Row 2: Original Air / Release Date + Last Watched
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (originalAirText.isNotBlank()) {
                        val isFutureDate = WatchProgressRepository.isFutureReleaseDate(originalAirText)
                        val datePrefix = if (isShow) "Original Air:" else "Released:"
                        Text(
                            text = "$datePrefix $originalAirText",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isFutureDate) FutureReleaseDateGold else Color(0xFF9CA3AF),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("watch_progress_original_air")
                        )
                    }
                    Text(
                        text = "Last Watched: ${lastWatchedText.ifBlank { "Never" }}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF9CA3AF),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("watch_progress_last_watched")
                    )
                }

                // Row 3: Slim Progress Bar flanked by elapsed and total runtime
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = elapsedLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFD1D5DB),
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.testTag("hero_runtime_bound_start")
                    )
                    LinearProgressIndicator(
                        progress = { safeFraction },
                        color = TraktViolet,
                        trackColor = Color.White.copy(alpha = 0.14f),
                        modifier = Modifier
                            .weight(1f)
                            .height(5.dp)
                            .clip(RoundedCornerShape(3.dp))
                    )
                    Text(
                        text = totalRuntimeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFD1D5DB),
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.testTag("hero_runtime_bound_end")
                    )
                }
            }
        }
    }
}

/**
 * Stacked 3-row Left-Column Controls Panel constrained strictly to the 50% Left Column width:
 * - Row 1 (`home_controls_row_1`): Icon-only `[Shows | Movies]` toggle (never "All") + Watchlist
 *   selector dropdown.
 * - Row 2 (`home_controls_row_2`): Sort picker, Filter button (with badge + optional Reset), and
 *   Refresh button (`@sync`).
 * - Row 3: Full-width inline Search bar with clear (`✕`) and white-tinted mic icons, aligned at
 *   its bottom edge with the top of the sidebar's bottom Settings/Profile button.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun HomeSplitControlsPanel(
    watchlistDropdownOptions: List<TrakrDropdownOption>,
    activeWatchlistId: String?,
    activeWatchlistLabel: String,
    activeWatchlistIsContinueWatching: Boolean,
    onSelectWatchlist: (TrakrDropdownOption) -> Unit,
    onOpenConfigureHomeWatchlists: () -> Unit,
    watchlistDropdownFocusRequester: FocusRequester,
    selectedMediaType: String,
    onSelectMediaType: (String) -> Unit,
    filters: EmberFilters,
    onOpenTraktFilters: (() -> Unit)?,
    isInlineAdvancedFiltersExpanded: Boolean,
    onToggleInlineAdvancedFilters: () -> Unit,
    onToggleSort: (EmberSortOption) -> Unit,
    onClearSort: () -> Unit,
    onResetFilters: () -> Unit,
    onRefresh: () -> Unit,
    isRefreshing: Boolean,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onSubmitSearch: (String) -> Unit,
    onVoiceMessage: (String) -> Unit,
    resolveRightGridFocusRequester: () -> FocusRequester?,
    searchBarIdleRequester: AttachedFocusRequester,
    suppressEntryFocus: Boolean,
    modifier: Modifier = Modifier,
    showManageAction: Boolean = true,
    watchlistHelperText: String? = null,
    watchlistHelperTextTestTag: String = "home_continue_watching_helper_text",
    hideWatchlistOptionChipsInDialog: Boolean = false,
    watchlistLeadingIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    watchlistDialogTitle: String = "Select List",
    watchlistTriggerTestTag: String = "home_watchlist_dropdown_trigger",
    watchlistDialogTestTag: String = "home_watchlist_dropdown_dialog",
    watchlistOptionTestTagPrefix: String = "home_rail_pill",
    manageChipTestTag: String = "select_list_manage_chip",
    searchPlaceholder: String = "Search shows and movies",
    searchVoicePrompt: String = "Say a movie or TV show title",
    filterButtonFocusRequester: AttachedFocusRequester? = null,
    hasUnsortedAppendedItems: Boolean = false,
    searchBarInputRequester: AttachedFocusRequester = rememberAttachedFocusRequester(),
    onSearchEditingChanged: ((Boolean) -> Unit)? = null,
    searchBarTestTag: String = "home_search_icon_button",
    searchInputTestTag: String = "ember_search_input",
    searchClearTestTag: String = "ember_search_clear_button",
    searchMicTestTag: String = "ember_voice_search_button"
) {
    val activeFilterCount = filters.activeFilterCount.coerceAtLeast(0)
    var showClearFiltersDialog by remember { mutableStateOf(false) }

    val mainPaneEntry = LocalMainPaneEntryRequester.current
    val internalEntryLeaf = remember { AttachedFocusRequester() }
    val activeEntryLeaf = mainPaneEntry ?: internalEntryLeaf

    val fallbackFilterRequester = rememberAttachedFocusRequester()
    val filterButtonRequester = filterButtonFocusRequester ?: fallbackFilterRequester
    var isSearchBarFocusPinned by remember { mutableStateOf(false) }
    var isSearchBarEditing by remember { mutableStateOf(false) }
    val hasWatchlistTrigger = watchlistDropdownOptions.isNotEmpty() ||
        !watchlistHelperText.isNullOrBlank() ||
        showManageAction

    val downToRow2Modifier = Modifier.safeDirectionalFocus(
        downTarget = {
            if (hasWatchlistTrigger) watchlistDropdownFocusRequester
            else searchBarIdleRequester.takeIf { it.isAttached }?.requester
        }
    )
    val upToRow1Modifier = Modifier.safeDirectionalFocus(
        upTarget = {
            activeEntryLeaf.takeIf { it.isAttached }?.requester
                ?: filterButtonRequester.takeIf { it.isAttached }?.requester
        }
    )
    val downToSearchModifier = Modifier.safeDirectionalFocus(
        downTarget = { searchBarIdleRequester.takeIf { it.isAttached }?.requester }
    )
    val rightToGridModifier = Modifier.safeDirectionalFocus(
        rightTarget = { resolveRightGridFocusRequester() }
    )

    UnscaledChipScope {
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
            Column(
                modifier = modifier
                    .fillMaxWidth()
                    .focusProperties {
                        enter = { direction ->
                            when {
                                isSearchBarFocusPinned && isSearchBarEditing && searchBarInputRequester.isAttached ->
                                    searchBarInputRequester.requester
                                isSearchBarFocusPinned && !isSearchBarEditing && searchBarIdleRequester.isAttached ->
                                    searchBarIdleRequester.requester
                                isSearchBarFocusPinned -> FocusRequester.Default
                                suppressEntryFocus -> FocusRequester.Cancel
                                direction == FocusDirection.Right && activeEntryLeaf.isAttached ->
                                    activeEntryLeaf.requester
                                else -> FocusRequester.Default
                            }
                        }
                    }
                    .focusGroup()
                    .testTag("ember_home_top_bar"),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Row 1: Icon-only [Shows | Movies] toggle + Filter, Sort, (+ optional Reset), and Refresh (@sync)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(TrakrStyle.TopBarControlHeight)
                        .testTag("home_controls_row_1"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)
                ) {
                    // Media toggle strictly limited to [Shows | Movies] (never "All")
                    // Attach activeEntryLeaf to the Shows pill for deterministic Sidebar -> Main Pane focus.
                    MediaTypeSegmentedPills(
                        selectedType = selectedMediaType,
                        onSelectType = { chosen ->
                            val normalized = if (
                                chosen.equals("movie", ignoreCase = true) ||
                                chosen.equals("movies", ignoreCase = true)
                            ) "movie" else "show"
                            onSelectMediaType(normalized)
                        },
                        iconOnly = true,
                        firstPillFocusRequester = activeEntryLeaf,
                        pillDownModifier = downToRow2Modifier
                    )

                    // Filter icon chip with badge + long-press reset dialog
                    val filterLongPressMod = Modifier.tvLongPressOk { showClearFiltersDialog = true }
                    if (onOpenTraktFilters != null) {
                        TrakrIconOnlyChip(
                            iconToken = TrakrIconToken.FILTER,
                            contentDescription = "Open Filters",
                            onClick = onOpenTraktFilters,
                            badgeCount = activeFilterCount,
                            badgeTestTag = "home_filter_count_badge",
                            isActive = activeFilterCount > 0,
                            testTag = "open_trakt_filters_button",
                            modifier = Modifier
                                .attachSafeFocusRequester(filterButtonRequester)
                                .then(downToRow2Modifier)
                                .then(filterLongPressMod)
                        )
                    } else {
                        TrakrIconOnlyChip(
                            iconToken = TrakrIconToken.FILTER,
                            contentDescription = if (isInlineAdvancedFiltersExpanded) "Hide filters" else "Show filters",
                            onClick = onToggleInlineAdvancedFilters,
                            badgeCount = activeFilterCount,
                            badgeTestTag = "home_filter_count_badge",
                            isActive = isInlineAdvancedFiltersExpanded || activeFilterCount > 0,
                            testTag = "filter_slider_toggle_button",
                            modifier = Modifier
                                .attachSafeFocusRequester(filterButtonRequester)
                                .then(downToRow2Modifier)
                                .then(filterLongPressMod)
                        )
                    }

                    // Sort picker
                    EmberSortPickerButton(
                        filters = filters,
                        onToggleSort = onToggleSort,
                        onClearSort = onClearSort,
                        testTag = "home_sort_picker_button",
                        modifier = downToRow2Modifier
                    )

                    // Compact Reset action when advanced filters are active
                    if (activeFilterCount > 0) {
                        val resetInteraction = remember { MutableInteractionSource() }
                        val resetFocused by resetInteraction.collectIsFocusedAsState()
                        Surface(
                            onClick = onResetFilters,
                            interactionSource = resetInteraction,
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (resetFocused) Color.Transparent else MaterialTheme.colorScheme.outline
                            ),
                            modifier = Modifier
                                .size(TrakrStyle.TopBarControlHeight)
                                .then(downToRow2Modifier)
                                .tvFocusBorderOverlay(focused = resetFocused, shape = CircleShape, focusScale = 1.0f)
                                .testTag("home_reset_filters_chip")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = TrakrIcons.Clear,
                                    contentDescription = "Reset filters",
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }

                    // Refresh button using @sync icon with white tint; D-pad Right enters poster grid cleanly.
                    // When LOAD MORE appended unsorted items, surface a subtle refresh indicator.
                    Box(contentAlignment = Alignment.Center) {
                        TrakrIconOnlyChip(
                            iconToken = TrakrIconToken.SYNC,
                            contentDescription = if (hasUnsortedAppendedItems) {
                                "Refresh to re-apply sort order"
                            } else {
                                "Refresh catalog"
                            },
                            onClick = onRefresh,
                            isLoading = isRefreshing,
                            isActive = hasUnsortedAppendedItems,
                            contentColor = if (hasUnsortedAppendedItems) FutureReleaseDateGold else Color.White,
                            testTag = "ember_refresh_button",
                            modifier = downToRow2Modifier.then(rightToGridModifier)
                        )
                        if (hasUnsortedAppendedItems && !isRefreshing) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(top = 3.dp, end = 3.dp)
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(FutureReleaseDateGold)
                                    .semantics { contentDescription = "New titles appended — refresh to sort" }
                                    .testTag("unsorted_refresh_indicator")
                            )
                        }
                    }
                }

                // Row 2: Full-width Watchlist selector dropdown (matches Discover's clean pill template)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(TrakrStyle.TopBarControlHeight)
                        .testTag("home_controls_row_2"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (hasWatchlistTrigger) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .widthIn(min = 140.dp)
                                .testTag("home_rail_selector_strip")
                        ) {
                            TrakrDropdownSelector(
                                dialogTitle = watchlistDialogTitle,
                                selectedLabel = activeWatchlistLabel,
                                options = watchlistDropdownOptions,
                                selectedId = activeWatchlistId,
                                onSelect = onSelectWatchlist,
                                leadingIcon = watchlistLeadingIcon,
                                isHighlighted = true,
                                height = TrakrStyle.TopBarControlHeight,
                                shape = TrakrStyle.PillShape,
                                triggerTestTag = watchlistTriggerTestTag,
                                dialogTestTag = watchlistDialogTestTag,
                                optionTestTagPrefix = watchlistOptionTestTagPrefix,
                                focusRequester = watchlistDropdownFocusRequester,
                                secondaryActionLabel = if (showManageAction) "Manage" else null,
                                secondaryActionTestTag = manageChipTestTag,
                                onSecondaryAction = if (showManageAction) onOpenConfigureHomeWatchlists else null,
                                dialogMessage = watchlistHelperText,
                                dialogMessageTestTag = watchlistHelperTextTestTag,
                                hideOptionChipsInDialog = hideWatchlistOptionChipsInDialog,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(upToRow1Modifier)
                                    .then(downToSearchModifier)
                                    .then(rightToGridModifier)
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }

                // Row 3: Full-width inline Search bar (bottom edge aligned with top of sidebar Settings/Profile button)
                HomeFullWidthSearchBar(
                    query = searchQuery,
                    onQueryChange = onSearchQueryChange,
                    onVoiceMessage = onVoiceMessage,
                    onSubmitSearch = onSubmitSearch,
                    placeholder = searchPlaceholder,
                    voicePrompt = searchVoicePrompt,
                    onClearWhenEmpty = {
                        if (filters.advancedFilterCount > 0) onResetFilters()
                    },
                    barTestTag = searchBarTestTag,
                    inputTestTag = searchInputTestTag,
                    clearTestTag = searchClearTestTag,
                    micTestTag = searchMicTestTag,
                    idleFocusRequester = searchBarIdleRequester,
                    inputFocusRequester = searchBarInputRequester,
                    onSearchFocusHoldChanged = { pinned -> isSearchBarFocusPinned = pinned },
                    onEditingStateChanged = { editing ->
                        isSearchBarEditing = editing
                        onSearchEditingChanged?.invoke(editing)
                    },
                    upFocusTarget = {
                        if (hasWatchlistTrigger) {
                            watchlistDropdownFocusRequester
                        } else {
                            activeEntryLeaf.takeIf { it.isAttached }?.requester
                                ?: filterButtonRequester.takeIf { it.isAttached }?.requester
                        }
                    },
                    rightFocusTarget = resolveRightGridFocusRequester,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    if (showClearFiltersDialog) {
        ClearFiltersConfirmDialog(
            onDismiss = { showClearFiltersDialog = false },
            onConfirm = {
                showClearFiltersDialog = false
                onResetFilters()
            }
        )
    }
}

/**
 * Full-width inline Search bar for Home's left column:
 * - Spans 100% of the left column width (no 300dp cap).
 * - D-pad OK opens IME keyboard cleanly; Back or IME Search/Done dismisses keyboard and
 *   restores focus directly onto the search bar without jumping to [Shows | Movies].
 * - Clear (`✕`) and white-tinted Mic icons embedded cleanly on the right; voice search
 *   uses [VoiceSearchHelper.launchWithFallback] for automatic system recognizer fallback.
 */
@Composable
internal fun HomeFullWidthSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onVoiceMessage: (String) -> Unit,
    onSubmitSearch: (String) -> Unit = onQueryChange,
    placeholder: String = "Search",
    voicePrompt: String = "Say a movie or TV show title",
    onClearWhenEmpty: (() -> Unit)? = null,
    barTestTag: String = "home_search_icon_button",
    inputTestTag: String = "ember_search_input",
    clearTestTag: String = "ember_search_clear_button",
    micTestTag: String = "ember_voice_search_button",
    idleFocusRequester: AttachedFocusRequester = rememberAttachedFocusRequester(),
    inputFocusRequester: AttachedFocusRequester = rememberAttachedFocusRequester(),
    onSearchFocusHoldChanged: ((Boolean) -> Unit)? = null,
    onEditingStateChanged: ((Boolean) -> Unit)? = null,
    upFocusTarget: (() -> FocusRequester?)? = null,
    rightFocusTarget: (() -> FocusRequester?)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val view = LocalView.current
    val keyboardController = LocalSoftwareKeyboardController.current
    var isEditing by remember { mutableStateOf(false) }
    var hasInputReceivedFocus by remember { mutableStateOf(false) }
    var pendingRestoreIdleFocus by remember { mutableStateOf(false) }
    var keyboardLaunchToken by remember { mutableIntStateOf(0) }
    var restoreIdleFocusToken by remember { mutableIntStateOf(0) }

    fun hideTvKeyboard() {
        keyboardController?.hide()
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(view.windowToken, 0)
    }

    fun showTvKeyboardExplicitly() {
        keyboardController?.show()
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.showSoftInput(view, InputMethodManager.SHOW_IMPLICIT)
    }

    fun beginEditing() {
        pendingRestoreIdleFocus = false
        onSearchFocusHoldChanged?.invoke(true)
        onEditingStateChanged?.invoke(true)
        if (!isEditing) {
            hasInputReceivedFocus = false
            isEditing = true
        }
        keyboardLaunchToken++
    }

    fun exitEditing(restoreFocusToBar: Boolean) {
        hideTvKeyboard()
        onEditingStateChanged?.invoke(false)
        if (isEditing) {
            if (restoreFocusToBar) {
                pendingRestoreIdleFocus = true
                onSearchFocusHoldChanged?.invoke(true)
            } else {
                pendingRestoreIdleFocus = false
                onSearchFocusHoldChanged?.invoke(false)
            }
            isEditing = false
            hasInputReceivedFocus = false
            if (restoreFocusToBar) {
                restoreIdleFocusToken++
            }
        } else if (restoreFocusToBar) {
            pendingRestoreIdleFocus = true
            onSearchFocusHoldChanged?.invoke(true)
            restoreIdleFocusToken++
        }
    }

    val preferredVoiceAppPackage = LocalPreferredVoiceAppPackage.current

    val voiceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val normalized = VoiceSearchHelper.extractSpokenQuery(result.data)
        if (normalized.isNotBlank()) {
            exitEditing(restoreFocusToBar = false)
            onQueryChange(normalized)
            onSubmitSearch(normalized)
        } else if (result.resultCode == Activity.RESULT_OK) {
            onVoiceMessage("Didn't catch that. Try speaking the title again.")
        }
    }

    fun launchVoiceRecognition() {
        exitEditing(restoreFocusToBar = false)
        val launched = VoiceSearchHelper.launchWithFallback(
            context = context,
            prompt = voicePrompt,
            preferredPackage = preferredVoiceAppPackage,
            launcher = { intent ->
                if (!VoiceSearchHelper.resolveActivityExists(context, intent)) {
                    throw ActivityNotFoundException("No speech recognizer activity resolved")
                }
                voiceLauncher.launch(intent)
            }
        )
        if (!launched) {
            onVoiceMessage("Voice search is not available on this device.")
        }
    }

    BackHandler(enabled = isEditing) {
        exitEditing(restoreFocusToBar = true)
    }

    LaunchedEffect(keyboardLaunchToken) {
        if (keyboardLaunchToken > 0 && isEditing) {
            var focused = false
            repeat(4) {
                withFrameNanos { }
                if (!focused && inputFocusRequester.isAttached) {
                    focused = runCatching { inputFocusRequester.safeRequestFocus() }.getOrDefault(false)
                }
            }
            if (isEditing) {
                runCatching { showTvKeyboardExplicitly() }
            }
            withFrameNanos { }
            if (!pendingRestoreIdleFocus) {
                onSearchFocusHoldChanged?.invoke(false)
            }
        }
    }

    LaunchedEffect(restoreIdleFocusToken) {
        if (restoreIdleFocusToken > 0 && !isEditing) {
            var restored = false
            repeat(4) {
                withFrameNanos { }
                if (!restored && idleFocusRequester.isAttached) {
                    restored = runCatching { idleFocusRequester.safeRequestFocus() }.getOrDefault(false)
                }
            }
            pendingRestoreIdleFocus = false
            onSearchFocusHoldChanged?.invoke(false)
        }
    }

    val idleInteraction = remember { MutableInteractionSource() }
    val idleFocused by idleInteraction.collectIsFocusedAsState()
    val inputInteraction = remember { MutableInteractionSource() }
    val inputFocused by inputInteraction.collectIsFocusedAsState()
    val isFieldFocused = if (isEditing) inputFocused else idleFocused
    val searchShape = RoundedCornerShape(18.dp)
    val upNavMod = if (upFocusTarget != null) {
        Modifier.safeDirectionalFocus(upTarget = upFocusTarget)
    } else {
        Modifier
    }
    val rightNavMod = if (rightFocusTarget != null) {
        Modifier.safeDirectionalFocus(rightTarget = rightFocusTarget)
    } else {
        Modifier
    }

    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        Surface(
            shape = searchShape,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(
                width = 1.dp,
                color = if (isFieldFocused) Color.Transparent else MaterialTheme.colorScheme.outline
            ),
            modifier = modifier
                .fillMaxWidth()
                .height(38.dp)
                .tvFocusBorderOverlay(focused = isFieldFocused, shape = searchShape, focusScale = 1.0f)
                .testTag(barTestTag)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 12.dp, end = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val searchIconInteraction = remember { MutableInteractionSource() }
                Icon(
                    imageVector = TrakrIcons.Search,
                    contentDescription = null,
                    tint = if (isFieldFocused) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.85f),
                    modifier = Modifier
                        .size(16.dp)
                        .then(
                            if (!isEditing) {
                                Modifier
                                    .focusProperties { canFocus = false }
                                    .clickable(
                                        interactionSource = searchIconInteraction,
                                        indication = null,
                                        onClick = { beginEditing() }
                                    )
                            } else {
                                Modifier
                            }
                        )
                )

                if (!isEditing) {
                    Box(
                        contentAlignment = Alignment.CenterStart,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .attachSafeFocusRequester(idleFocusRequester)
                            .then(upNavMod)
                            .onPreviewKeyEvent { ev ->
                                if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when (ev.key) {
                                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                                        beginEditing()
                                        true
                                    }
                                    Key.Search, Key.VoiceAssist -> {
                                        launchVoiceRecognition()
                                        true
                                    }
                                    else -> false
                                }
                            }
                            .clickable(
                                interactionSource = idleInteraction,
                                indication = null,
                                onClick = { beginEditing() }
                            )
                            .semantics { contentDescription = placeholder }
                            .testTag(inputTestTag)
                    ) {
                        Text(
                            text = query.ifEmpty { placeholder },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (query.isEmpty()) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    BasicTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        interactionSource = inputInteraction,
                        textStyle = MaterialTheme.typography.bodySmall.copy(
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                val normalized = VoiceSearchNormalizer.normalize(query)
                                if (normalized != query) onQueryChange(normalized)
                                onSubmitSearch(normalized)
                                exitEditing(restoreFocusToBar = true)
                            },
                            onDone = {
                                val normalized = VoiceSearchNormalizer.normalize(query)
                                if (normalized != query) onQueryChange(normalized)
                                onSubmitSearch(normalized)
                                exitEditing(restoreFocusToBar = true)
                            }
                        ),
                        decorationBox = { innerTextField ->
                            Box(
                                contentAlignment = Alignment.CenterStart,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                if (query.isEmpty()) {
                                    Text(
                                        text = placeholder,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                innerTextField()
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .attachSafeFocusRequester(inputFocusRequester)
                            .onFocusChanged { focusState ->
                                if (focusState.isFocused) {
                                    hasInputReceivedFocus = true
                                } else if (hasInputReceivedFocus && isEditing && !pendingRestoreIdleFocus) {
                                    exitEditing(restoreFocusToBar = false)
                                }
                            }
                            .onPreviewKeyEvent { ev ->
                                when {
                                    ev.type == KeyEventType.KeyDown &&
                                        (ev.key == Key.Search || ev.key == Key.VoiceAssist) -> {
                                        launchVoiceRecognition()
                                        true
                                    }
                                    ev.type == KeyEventType.KeyDown && ev.key == Key.Back -> {
                                        exitEditing(restoreFocusToBar = true)
                                        true
                                    }
                                    ev.type == KeyEventType.KeyDown &&
                                        (ev.key == Key.DirectionCenter || ev.key == Key.Enter || ev.key == Key.NumPadEnter) -> {
                                        showTvKeyboardExplicitly()
                                        true
                                    }
                                    else -> false
                                }
                            }
                            .testTag(inputTestTag)
                    )
                }

                // Embedded Clear (✕) icon
                val clearInteraction = remember { MutableInteractionSource() }
                val clearFocused by clearInteraction.collectIsFocusedAsState()
                Surface(
                    onClick = {
                        exitEditing(restoreFocusToBar = false)
                        if (query.isNotEmpty()) {
                            onQueryChange("")
                            onSubmitSearch("")
                        } else {
                            onClearWhenEmpty?.invoke()
                        }
                    },
                    interactionSource = clearInteraction,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .size(28.dp)
                        .then(upNavMod)
                        .tvFocusBorderOverlay(focused = clearFocused, shape = CircleShape, focusScale = 1.0f)
                        .testTag(clearTestTag)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = TrakrIcons.Clear,
                            contentDescription = "Clear search",
                            tint = Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }

                // Embedded white-tinted Microphone (STT) icon
                val micInteraction = remember { MutableInteractionSource() }
                val micFocused by micInteraction.collectIsFocusedAsState()
                Surface(
                    onClick = { launchVoiceRecognition() },
                    interactionSource = micInteraction,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .size(28.dp)
                        .then(upNavMod)
                        .then(rightNavMod)
                        .tvFocusBorderOverlay(focused = micFocused, shape = CircleShape, focusScale = 1.0f)
                        .testTag(micTestTag)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = TrakrIcons.Mic,
                            contentDescription = "Voice search",
                            tint = Color.White,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Horizontal split poster list card for the Right 50% Column's strictly 2-column vertical list:
 * - Proportionately larger for 50% width: `70.dp x 105.dp` 2:3 portrait thumbnail inside a `118.dp` card.
 * - ZERO top-left count badges.
 * - Top-right watchlist bookmark badge and/or watched badge as applicable.
 * - Movies: release date/year subtitle (zero episode/season strings).
 * - Shows: next unwatched episode (`S## : E##`, e.g., `S02 : E03`) when available, or a compact
 *   `Caught Up` badge when no aired episodes remain unwatched (falling back to year if unstarted).
 * - Compact, non-overlapping Key Episode badge when flagged as premiere/finale.
 * - Exact-shape bright green (`#00E676`) focus outline with zero neighbor jitter (`focusScale = 1.0f`).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun HomeSplitPosterListCard(
    card: EmberCard,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    progressFraction: Float = 0f,
    isWatched: Boolean = false,
    dimWatched: Boolean = false,
    isInWatchlist: Boolean = false,
    nextEpisodeLabel: String? = null,
    episodeName: String? = null,
    isCaughtUp: Boolean = false,
    keyEpisodeBadge: String? = null,
    isUpcomingContext: Boolean = false,
    isTheatreCategory: Boolean = false,
    onFocused: (() -> Unit)? = null,
    onLongPress: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val cardShape = RoundedCornerShape(10.dp)
    val thumbShape = RoundedCornerShape(7.dp)

    val artworkUrl = remember(card.poster) {
        EmberCard.resolvePosterUrl(card.poster, width = 342)
    }
    var imageFailed by remember(artworkUrl) { mutableStateOf(false) }

    var okDownTimeMs by remember { mutableLongStateOf(0L) }
    var okLongPressFired by remember { mutableStateOf(false) }
    var wasFocused by remember { mutableStateOf(false) }

    val keyModifier = if (onLongPress != null) {
        Modifier.onPreviewKeyEvent { ev ->
            val isOk = ev.key == Key.DirectionCenter || ev.key == Key.Enter || ev.key == Key.NumPadEnter
            if (!isOk) return@onPreviewKeyEvent false
            when (ev.type) {
                KeyEventType.KeyDown -> {
                    val nativeRepeat = ev.nativeKeyEvent.repeatCount
                    if (nativeRepeat == 0) {
                        okDownTimeMs = System.currentTimeMillis()
                        okLongPressFired = false
                        false
                    } else if (
                        !okLongPressFired &&
                        (nativeRepeat >= 2 || (System.currentTimeMillis() - okDownTimeMs) >= HOME_CARD_LONG_PRESS_MS)
                    ) {
                        okLongPressFired = true
                        if (!wasFocused && !isFocused) {
                            onFocused?.invoke()
                        }
                        onLongPress()
                        true
                    } else {
                        okLongPressFired
                    }
                }
                KeyEventType.KeyUp -> {
                    val wasLong = okLongPressFired
                    okDownTimeMs = 0L
                    okLongPressFired = false
                    wasLong
                }
                else -> false
            }
        }
    } else {
        Modifier
    }

    val showWatchedBadge = isWatched
    val topRightBadgeCount = (if (isInWatchlist) 1 else 0) + (if (showWatchedBadge) 1 else 0)
    val titleEndClearance = when (topRightBadgeCount) {
        0 -> 0.dp
        1 -> 24.dp
        else -> 46.dp
    }
    val formattedNextEp = remember(card.isShow, nextEpisodeLabel) {
        if (!card.isShow) null
        else nextEpisodeLabel?.trim()?.takeIf { it.isNotBlank() }
    }
    val cleanEpisodeName = remember(card.isShow, episodeName) {
        if (!card.isShow) null
        else episodeName?.trim()?.takeIf { it.isNotBlank() }
    }
    val isDimmedWatched = dimWatched && isWatched
    val chipDimAlpha = if (isDimmedWatched) 0.50f else 1f

    // Outer container renders the D-pad focus outline at full 100% contrast while dimming
    // the entire watched poster chip (artwork, text, badges, and non-focus outline) to 50%.
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(118.dp)
            .then(keyModifier)
            .onFocusChanged { focusState ->
                val nowFocused = focusState.isFocused
                if (nowFocused && !wasFocused) {
                    onFocused?.invoke()
                }
                wasFocused = nowFocused
            }
            .tvFocusBorderOverlay(
                focused = isFocused,
                shape = cardShape,
                focusedStrokeWidth = 2.5.dp,
                focusScale = 1.0f
            )
            .clip(cardShape)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = {
                    if (!wasFocused && !isFocused) {
                        onFocused?.invoke()
                    }
                    onClick()
                },
                onLongClick = onLongPress?.let { handler ->
                    {
                        if (!wasFocused && !isFocused) {
                            onFocused?.invoke()
                        }
                        handler()
                    }
                }
            )
            .testTag("poster_card_${card.key}")
    ) {
        Surface(
            shape = cardShape,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(
                width = 1.dp,
                color = if (isFocused) Color.Transparent else MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)
            ),
            modifier = Modifier
                .fillMaxSize()
                .alpha(chipDimAlpha)
                .testTag("poster_card_content_${card.key}")
        ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Left: Proportionately larger 2:3 portrait poster thumbnail (ZERO top-left count badges)
                Box(
                    modifier = Modifier
                        .width(70.dp)
                        .height(105.dp)
                        .clip(thumbShape)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.surfaceVariant,
                                    MaterialTheme.colorScheme.surface
                                )
                            )
                        )
                        .testTag("poster_card_portrait_${card.key}"),
                    contentAlignment = Alignment.Center
                ) {
                    if (!artworkUrl.isNullOrBlank() && !imageFailed) {
                        val request = remember(context, artworkUrl) {
                            ImageRequest.Builder(context)
                                .data(artworkUrl)
                                .size(width = 240, height = 360)
                                .memoryCacheKey(artworkUrl)
                                .diskCacheKey(artworkUrl)
                                .memoryCachePolicy(CachePolicy.ENABLED)
                                .diskCachePolicy(CachePolicy.ENABLED)
                                .crossfade(120)
                                .build()
                        }
                        AsyncImage(
                            model = request,
                            contentDescription = card.title,
                            contentScale = ContentScale.Crop,
                            onError = { imageFailed = true },
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("poster_fallback_${card.key}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (card.isShow) TrakrIcons.TvShow else TrakrIcons.Movie,
                                contentDescription = card.title,
                                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }

                    // Compact comedy/tragedy theatrical masks badge strictly on non-VOD theatrical movies
                    val showTheatricalBadge = remember(
                        card.isShow,
                        card.availableOnVseeBox,
                        card.catalogStatus,
                        isTheatreCategory
                    ) {
                        com.example.ui.theme.isTheatricalOnlyMovie(
                            isShow = card.isShow,
                            availableOnVseeBox = card.availableOnVseeBox,
                            catalogStatus = card.catalogStatus,
                            isTheatreCategory = isTheatreCategory
                        )
                    }
                    if (showTheatricalBadge) {
                        com.example.ui.theme.TheatricalReleaseBadge(
                            compactIconOnly = true,
                            testTag = "home_card_theatrical_badge_${card.key}",
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(3.dp)
                        )
                    }

                    // Bottom slim watch progress bar on thumbnail when partially watched
                    if (!isWatched && progressFraction > 0.01f && progressFraction < 0.995f) {
                        LinearProgressIndicator(
                            progress = { progressFraction.coerceIn(0f, 1f) },
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = Color.Black.copy(alpha = 0.65f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .align(Alignment.BottomCenter)
                                .testTag("progress_bar_${card.key}")
                        )
                    }
                }

                // Right: Metadata stack aligned strictly to poster top & bottom edges (105.dp)
                // - Title flush with top edge of poster
                // - Shows: S## : E## + episode name below it (or Caught Up / year)
                // - KEY EPISODE badge flush with bottom edge of poster
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .height(105.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = card.title,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontSize = 13.sp,
                                lineHeight = 15.5.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(end = titleEndClearance)
                                .testTag("home_card_title_${card.key}")
                        )

                        if (card.isShow) {
                            when {
                                formattedNextEp != null -> {
                                    Text(
                                        text = formattedNextEp,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontSize = 11.sp,
                                            lineHeight = 13.sp,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.testTag("home_card_next_ep_${card.key}")
                                    )
                                    if (!cleanEpisodeName.isNullOrBlank()) {
                                        Text(
                                            text = cleanEpisodeName,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 10.5.sp,
                                                lineHeight = 12.5.sp,
                                                fontWeight = FontWeight.Normal
                                            ),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            softWrap = true,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.testTag("home_card_ep_name_${card.key}")
                                        )
                                    }
                                }
                                isCaughtUp -> {
                                    UnscaledChipScope {
                                        Surface(
                                            color = EmeraldWatched.copy(alpha = 0.22f),
                                            shape = RoundedCornerShape(5.dp),
                                            border = BorderStroke(1.dp, EmeraldWatched.copy(alpha = 0.72f)),
                                            modifier = Modifier
                                                .semantics(mergeDescendants = true) {}
                                                .testTag("home_card_caught_up_${card.key}")
                                        ) {
                                            Text(
                                                text = "Caught Up",
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold
                                                ),
                                                color = EmeraldWatched,
                                                maxLines = 1,
                                                softWrap = false,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                else -> {
                                    val showDateLabel = remember(card.releaseDate, card.year, card.catalogStatus, isUpcomingContext) {
                                        WatchProgressRepository.formatPosterReleaseDate(
                                            isShow = true,
                                            releaseDate = card.releaseDate,
                                            year = card.year,
                                            isUpcomingOrComingSoon = isUpcomingContext ||
                                                card.catalogStatus.equals("Coming Soon", ignoreCase = true)
                                        )
                                    }
                                    if (!showDateLabel.isNullOrBlank()) {
                                        val isFutureYear = remember(card.releaseDate, card.year) {
                                            WatchProgressRepository.isFutureReleaseDate(
                                                rawDate = card.releaseDate,
                                                fallbackYear = card.year
                                            )
                                        }
                                        Text(
                                            text = showDateLabel,
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                                            color = if (isFutureYear) FutureReleaseDateGold else MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.testTag("home_card_year_${card.key}")
                                        )
                                    }
                                }
                            }
                        } else {
                            // Movies: strict date formatting (upcoming MMM DD, YYYY; >1yr YYYY; unknown TBA)
                            val movieReleaseLabel = remember(card.releaseDate, card.year, card.catalogStatus, isUpcomingContext) {
                                WatchProgressRepository.formatPosterReleaseDate(
                                    isShow = false,
                                    releaseDate = card.releaseDate,
                                    year = card.year,
                                    isUpcomingOrComingSoon = isUpcomingContext ||
                                        card.catalogStatus.equals("Coming Soon", ignoreCase = true)
                                ) ?: "TBA"
                            }
                            val isFutureMovie = remember(card.releaseDate, card.year) {
                                WatchProgressRepository.isFutureReleaseDate(
                                    rawDate = card.releaseDate,
                                    fallbackYear = card.year
                                )
                            }
                            Text(
                                text = movieReleaseLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                                color = if (isFutureMovie) FutureReleaseDateGold else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("home_card_year_${card.key}")
                            )
                        }
                    }

                    if (!keyEpisodeBadge.isNullOrBlank()) {
                        val badgeBg = remember(keyEpisodeBadge) {
                            HomeKeyEpisodeBadgeResolver.badgeColor(keyEpisodeBadge)
                        }
                        UnscaledChipScope {
                            Surface(
                                color = badgeBg.copy(alpha = 0.92f),
                                shape = RoundedCornerShape(4.dp),
                                modifier = Modifier
                                    .semantics(mergeDescendants = true) {
                                        contentDescription = "Key Episode: $keyEpisodeBadge"
                                    }
                                    .testTag("home_key_episode_badge_${card.key}")
                            ) {
                                Text(
                                    text = keyEpisodeBadge,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 8.5.sp,
                                        lineHeight = 10.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    ),
                                    color = Color.White,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Top-Right Badges: Watchlist Bookmark Badge and/or Watched Checkmark where applicable
            if (isInWatchlist || showWatchedBadge) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                ) {
                    UnscaledChipScope {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (isInWatchlist) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.94f),
                                    shape = RoundedCornerShape(5.dp),
                                    shadowElevation = 2.dp,
                                    modifier = Modifier
                                        .size(20.dp)
                                        .testTag("watchlist_badge_${card.key}")
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                        TrakrStyleIcon(
                                            token = TrakrIconToken.WATCHLIST_FILLED,
                                            contentDescription = "In Watchlist",
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(12.dp)
                                        )
                                    }
                                }
                            }
                            if (showWatchedBadge) {
                                Surface(
                                    color = EmeraldWatched.copy(alpha = 0.94f),
                                    shape = RoundedCornerShape(5.dp),
                                    shadowElevation = 2.dp,
                                    modifier = Modifier
                                        .size(20.dp)
                                        .testTag("watched_badge_${card.key}")
                                ) {
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                        TrakrStyleIcon(
                                            token = TrakrIconToken.WATCHED,
                                            contentDescription = "Watched",
                                            tint = Color.White,
                                            modifier = Modifier.size(12.dp)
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
