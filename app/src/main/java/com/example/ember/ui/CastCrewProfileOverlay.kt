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
import android.content.Intent
import android.net.Uri
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.repository.CastCrewProfileUiModel
import com.example.data.repository.PersonFilmographyCredit
import com.example.data.repository.WatchlistNameSanitizer
import com.example.ember.EmberCard
import com.example.ember.EmberUiState
import com.example.ember.UnifiedWatchlistSummary
import com.example.ui.components.TvBackButton
import com.example.ui.components.safeRequestFocusAfterFrame
import com.example.ui.components.tvSelectionOutline

private val WatchlistGreenCheck = Color(0xFF22C55E)
private val ProfileImdbGold = Color(0xFFF5C518)

sealed interface QuickWatchlistAction {
    data class ToggleSingle(val watchlist: UnifiedWatchlistSummary) : QuickWatchlistAction
    data class OpenPicker(val watchlists: List<UnifiedWatchlistSummary>) : QuickWatchlistAction
}

/**
 * Resolves single-list direct toggle vs. multi-list picker behavior when the user triggers
 * a quick Watchlist action:
 * - If exactly 1 user watchlist exists (excluding built-in curated rails such as Seasonal Picks),
 *   toggles membership directly on that watchlist without opening a picker dialog.
 * - If multiple watchlists exist (or none yet), opens [WatchlistsSelectorModal].
 */
fun resolveQuickWatchlistAction(
    watchlists: List<UnifiedWatchlistSummary>
): QuickWatchlistAction {
    val userWatchlists = watchlists.filterNot { wl ->
        com.example.ember.HomeRailConfigItem.isBuiltinRailId(wl.id) ||
            wl.source.equals(com.example.data.local.SyncedWatchlistEntity.SOURCE_SEASONAL, ignoreCase = true)
    }
    return if (userWatchlists.size == 1) {
        QuickWatchlistAction.ToggleSingle(userWatchlists.first())
    } else {
        QuickWatchlistAction.OpenPicker(watchlists)
    }
}

/**
 * Resolves the unified watchlist collection for the Watchlists Selector Modal,
 * falling back cleanly to syncedWatchlists + vseeLists + combinedWatchlists + Trakt Watchlist when needed.
 */
fun resolveUnifiedWatchlistsForModal(state: EmberUiState): List<UnifiedWatchlistSummary> {
    if (state.unifiedWatchlists.isNotEmpty()) return state.unifiedWatchlists
    return buildList {
        val seenIds = HashSet<String>()
        state.syncedWatchlists.forEach { wl ->
            seenIds.add(wl.watchlistId)
            add(
                UnifiedWatchlistSummary(
                    id = wl.watchlistId,
                    cleanName = WatchlistNameSanitizer.clean(wl.name),
                    rawName = wl.name,
                    itemCount = wl.itemCount,
                    source = wl.source,
                    isVseeBoxList = false,
                    traktSlug = wl.traktSlug
                )
            )
        }
        if (state.isTraktConnected && "trakt_watchlist" !in seenIds) {
            seenIds.add("trakt_watchlist")
            add(
                UnifiedWatchlistSummary(
                    id = "trakt_watchlist",
                    cleanName = "Watchlist",
                    rawName = "Trakt Watchlist",
                    itemCount = state.traktWatchlist.size,
                    source = "trakt",
                    isVseeBoxList = false,
                    traktSlug = "watchlist",
                    isDeletable = false
                )
            )
        }
        state.vseeLists.forEach { wl ->
            val id = "vsee_list_${wl.id}"
            if (seenIds.add(id)) {
                add(
                    UnifiedWatchlistSummary(
                        id = id,
                        cleanName = WatchlistNameSanitizer.clean(wl.name.ifBlank { "List #${wl.id}" }),
                        rawName = wl.name,
                        itemCount = wl.items.size,
                        source = "vseebox",
                        isVseeBoxList = true,
                        vseeListId = wl.id
                    )
                )
            }
        }
        state.combinedWatchlists.forEach { def ->
            if (seenIds.add(def.id)) {
                add(
                    UnifiedWatchlistSummary(
                        id = def.id,
                        cleanName = WatchlistNameSanitizer.clean(def.name, fallback = "Combined Watchlist"),
                        rawName = def.name,
                        itemCount = 0,
                        source = com.example.ember.CombinedWatchlistDefinition.SOURCE_COMBINED,
                        isVseeBoxList = false,
                        isDeletable = true,
                        isCombined = true,
                        memberListIds = def.memberListIds,
                        defaultSourceListId = def.defaultSourceListId
                    )
                )
            }
        }
    }
}

/**
 * Shared Watchlists Selector Modal listing every unified watchlist without item counts.
 * Shows a green checkmark icon (✓) on the right side of each watchlist containing [card],
 * and immediately toggles membership when clicked.
 */
@Composable
fun WatchlistsSelectorModal(
    card: EmberCard,
    watchlists: List<UnifiedWatchlistSummary>,
    containingWatchlistIds: Set<String>,
    onToggleWatchlist: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("watchlists_selector_modal"),
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Watchlists",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = card.title,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        text = {
            if (watchlists.isEmpty()) {
                Text(
                    text = "No watchlists yet. Open Lists → Manage Lists to create or import a watchlist.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                ) {
                    items(watchlists, key = { it.id }) { wl ->
                        val isInList = wl.id in containingWatchlistIds
                        Surface(
                            onClick = { onToggleWatchlist(wl.id) },
                            shape = RoundedCornerShape(12.dp),
                            color = if (isInList) {
                                WatchlistGreenCheck.copy(alpha = 0.14f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (isInList) {
                                    WatchlistGreenCheck.copy(alpha = 0.7f)
                                } else {
                                    MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .tvSelectionOutline(shape = RoundedCornerShape(12.dp))
                                .testTag("watchlist_modal_item_${wl.id}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = wl.cleanName,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = if (isInList) FontWeight.SemiBold else FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (wl.isCombined) {
                                            Surface(
                                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.20f),
                                                shape = RoundedCornerShape(6.dp),
                                                border = BorderStroke(
                                                    width = 0.75.dp,
                                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                                                )
                                            ) {
                                                Text(
                                                    text = "Combined",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    modifier = Modifier
                                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                                        .testTag("watchlist_modal_combined_badge_${wl.id}")
                                                )
                                            }
                                        }
                                    }
                                    if (wl.isCombined) {
                                        val defaultName = watchlists
                                            .firstOrNull { it.id == wl.defaultSourceListId }
                                            ?.cleanName
                                        Text(
                                            text = buildString {
                                                append("Combines ${wl.memberListIds.size} lists")
                                                if (!defaultName.isNullOrBlank()) {
                                                    append(" • Default: $defaultName")
                                                }
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                if (isInList) {
                                    Spacer(Modifier.width(10.dp))
                                    Icon(
                                        imageVector = Icons.Filled.CheckCircle,
                                        contentDescription = "In ${wl.cleanName}",
                                        tint = WatchlistGreenCheck,
                                        modifier = Modifier
                                            .size(22.dp)
                                            .testTag("watchlist_modal_check_${wl.id}")
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .tvSelectionOutline(shape = RoundedCornerShape(20.dp))
                    .testTag("watchlists_selector_done_button")
            ) {
                Text("Done")
            }
        }
    )
}

/**
 * Dedicated Cast / Crew IMDb Profile Screen displaying IMDb bio/profile info and
 * scrollable Filmography with poster thumbnails and ability to open or add titles to watchlists.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CastCrewProfileOverlay(
    profile: CastCrewProfileUiModel,
    state: EmberUiState,
    onClose: () -> Unit,
    onOpenTitle: (EmberCard) -> Unit,
    onToggleWatchlist: (String, EmberCard) -> Unit,
    onLongPressCard: (EmberCard) -> Unit = {},
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onClose)

    val listState = rememberLazyListState()
    val backFocusRequester = remember(profile.personId, profile.name) { FocusRequester() }
    var filmographyFilter by remember(profile.personId, profile.name) { mutableStateOf("all") }
    var watchlistModalCard by remember { mutableStateOf<EmberCard?>(null) }

    LaunchedEffect(profile.personId, profile.name) {
        listState.scrollToItem(0)
        backFocusRequester.safeRequestFocusAfterFrame()
    }
    LaunchedEffect(watchlistModalCard) {
        if (watchlistModalCard == null) {
            backFocusRequester.safeRequestFocusAfterFrame()
        }
    }

    val filteredFilmography = remember(profile.filmography, filmographyFilter) {
        when (filmographyFilter) {
            "movie" -> profile.filmography.filter { !it.isShow }
            "show" -> profile.filmography.filter { it.isShow }
            else -> profile.filmography
        }
    }
    val movieCount = remember(profile.filmography) { profile.filmography.count { !it.isShow } }
    val showCount = remember(profile.filmography) { profile.filmography.count { it.isShow } }
    val modalWatchlists = remember(
        state.unifiedWatchlists,
        state.syncedWatchlists,
        state.vseeLists,
        state.combinedWatchlists,
        state.isTraktConnected
    ) {
        resolveUnifiedWatchlistsForModal(state)
    }

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = modifier
            .fillMaxSize()
            .testTag("cast_crew_profile_overlay")
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Top Header
            item(key = "header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .tvTopBarClockSafeArea()
                        .focusGroup(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TvBackButton(
                        onClick = onClose,
                        contentDescription = "Back",
                        testTag = "person_profile_back_button",
                        focusRequester = backFocusRequester
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = profile.name.ifBlank { "Cast / Crew Profile" },
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                        val ageSummary = profile.age?.let { years ->
                            if (profile.isDeceased) "Age $years (deceased)" else "Age $years"
                        }
                        val subtitle = listOfNotNull(
                            profile.knownForDepartment.takeIf { it.isNotBlank() },
                            ageSummary,
                            profile.imdbId.takeIf { it.isNotBlank() }?.let { "IMDb $it" }
                        ).joinToString(" • ")
                        if (subtitle.isNotBlank()) {
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.labelMedium,
                                color = ProfileImdbGold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            if (profile.isLoading) {
                item(key = "loading") {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                    )
                }
            }

            // Bio & IMDb Profile Section
            item(key = "bio") {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("person_profile_bio_section")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(
                            modifier = Modifier
                                .size(116.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surface),
                            contentAlignment = Alignment.Center
                        ) {
                            if (!profile.profileUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = profile.profileUrl,
                                    contentDescription = profile.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Person,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(52.dp)
                                )
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val context = LocalContext.current
                            Text(
                                text = "Biography & Profile",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (profile.knownForDepartment.isNotBlank()) {
                                    ProfileMetaPill("Known For: ${profile.knownForDepartment}")
                                }
                                profile.age?.let { years ->
                                    val ageText = if (profile.isDeceased) "Age: $years (deceased)" else "Age: $years"
                                    Box(modifier = Modifier.testTag("person_profile_age_pill")) {
                                        ProfileMetaPill(ageText)
                                    }
                                }
                                if (profile.birthday.isNotBlank()) {
                                    ProfileMetaPill("Born: ${profile.birthday}")
                                }
                                if (profile.deathday.isNotBlank()) {
                                    ProfileMetaPill("Died: ${profile.deathday}")
                                }
                                if (profile.placeOfBirth.isNotBlank()) {
                                    ProfileMetaPill(profile.placeOfBirth)
                                }
                                val imdbUrl = profile.imdbProfileUrl
                                if (imdbUrl != null) {
                                    OutlinedButton(
                                        onClick = {
                                            runCatching {
                                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(imdbUrl)).apply {
                                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                }
                                                context.startActivity(intent)
                                            }
                                        },
                                        shape = RoundedCornerShape(8.dp),
                                        border = BorderStroke(1.dp, ProfileImdbGold.copy(alpha = 0.78f)),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        modifier = Modifier
                                            .heightIn(min = 34.dp)
                                            .tvSelectionOutline(shape = RoundedCornerShape(8.dp), focusScale = 1.0f)
                                            .testTag("person_profile_imdb_link_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                            contentDescription = "Open on IMDb",
                                            tint = ProfileImdbGold,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(Modifier.width(5.dp))
                                        Text(
                                            text = "IMDb ${profile.imdbId}",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = ProfileImdbGold,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }
                            Text(
                                text = profile.biography.ifBlank {
                                    if (profile.isLoading) "Loading biography & filmography…"
                                    else "No biography available for ${profile.name}."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Filmography Section Header + Filter Pills
            item(key = "filmography_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusGroup()
                        .testTag("person_filmography_section"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Filmography (${filteredFilmography.size})",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = filmographyFilter == "all",
                            onClick = { filmographyFilter = "all" },
                            label = { Text("All (${profile.filmography.size})") },
                            modifier = Modifier
                                .heightIn(min = 40.dp)
                                .tvSelectionOutline(shape = RoundedCornerShape(10.dp))
                                .testTag("filmography_filter_all")
                        )
                        if (showCount > 0) {
                            FilterChip(
                                selected = filmographyFilter == "show",
                                onClick = { filmographyFilter = "show" },
                                label = { Text("Shows ($showCount)") },
                                modifier = Modifier
                                    .heightIn(min = 40.dp)
                                    .tvSelectionOutline(shape = RoundedCornerShape(10.dp))
                                    .testTag("filmography_filter_shows")
                            )
                        }
                        if (movieCount > 0) {
                            FilterChip(
                                selected = filmographyFilter == "movie",
                                onClick = { filmographyFilter = "movie" },
                                label = { Text("Movies ($movieCount)") },
                                modifier = Modifier
                                    .heightIn(min = 40.dp)
                                    .tvSelectionOutline(shape = RoundedCornerShape(10.dp))
                                    .testTag("filmography_filter_movies")
                            )
                        }
                    }
                }
            }

            if (!profile.isLoading && filteredFilmography.isEmpty()) {
                item(key = "filmography_empty") {
                    Text(
                        text = profile.error ?: "No filmography titles found.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Scrollable Filmography Credit Cards
            items(
                items = filteredFilmography,
                key = { "${it.mediaType}_${it.tmdbId}_${it.roleOrJob}" }
            ) { credit ->
                val creditCard = remember(credit) { credit.toEmberCard() }
                val inWatchlistCount = state.watchlistIdsContaining(creditCard).size
                FilmographyCreditRow(
                    credit = credit,
                    inWatchlistCount = inWatchlistCount,
                    onOpenTitle = { onOpenTitle(creditCard) },
                    onOpenWatchlistSelector = {
                        when (val action = resolveQuickWatchlistAction(modalWatchlists)) {
                            is QuickWatchlistAction.ToggleSingle -> onToggleWatchlist(action.watchlist.id, creditCard)
                            is QuickWatchlistAction.OpenPicker -> watchlistModalCard = creditCard
                        }
                    },
                    onLongPress = { onLongPressCard(creditCard) }
                )
            }
        }
    }

    watchlistModalCard?.let { modalCard ->
        WatchlistsSelectorModal(
            card = modalCard,
            watchlists = modalWatchlists,
            containingWatchlistIds = state.watchlistIdsContaining(modalCard),
            onToggleWatchlist = { wlId -> onToggleWatchlist(wlId, modalCard) },
            onDismiss = { watchlistModalCard = null }
        )
    }
}

@Composable
private fun ProfileMetaPill(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun FilmographyCreditRow(
    credit: PersonFilmographyCredit,
    inWatchlistCount: Int,
    onOpenTitle: () -> Unit,
    onOpenWatchlistSelector: () -> Unit,
    onLongPress: () -> Unit = onOpenWatchlistSelector
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
        modifier = Modifier
            .fillMaxWidth()
            .tvLongPressOk(onLongPress = onLongPress)
            .testTag("filmography_card_${credit.mediaType}_${credit.tmdbId}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
                .focusGroup(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 2:3 Poster Thumbnail
            Box(
                modifier = Modifier
                    .width(56.dp)
                    .aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surface),
                contentAlignment = Alignment.Center
            ) {
                if (!credit.posterUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = credit.posterUrl,
                        contentDescription = credit.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = if (credit.isShow) Icons.Default.Tv else Icons.Default.Movie,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = credit.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = if (credit.isShow) "TV" else "Movie",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    if (credit.rating > 0.0) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Star,
                                contentDescription = "Rating",
                                tint = ProfileImdbGold,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "%.1f".format(credit.rating),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
                val meta = listOfNotNull(
                    credit.year?.takeIf { it > 1900 }?.toString(),
                    credit.roleOrJob.takeIf { it.isNotBlank() }?.let {
                        if (credit.isCrew) it else "as $it"
                    }
                ).joinToString(" • ")
                if (meta.isNotBlank()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (credit.overview.isNotBlank()) {
                    Text(
                        text = credit.overview,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Open Title Button
            OutlinedButton(
                onClick = onOpenTitle,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .tvSelectionOutline(shape = RoundedCornerShape(22.dp))
                    .testTag("filmography_open_${credit.mediaType}_${credit.tmdbId}")
            ) {
                Text("Open", style = MaterialTheme.typography.labelMedium)
            }

            // Add / In Watchlist Button
            OutlinedButton(
                onClick = onOpenWatchlistSelector,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .tvSelectionOutline(shape = RoundedCornerShape(22.dp))
                    .testTag("filmography_watchlist_${credit.mediaType}_${credit.tmdbId}")
            ) {
                Icon(
                    imageVector = if (inWatchlistCount > 0) Icons.Filled.Bookmark else Icons.Default.BookmarkBorder,
                    contentDescription = null,
                    tint = if (inWatchlistCount > 0) WatchlistGreenCheck else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = if (inWatchlistCount > 0) "In Watchlist ($inWatchlistCount)" else "Watchlist",
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
    }
}
