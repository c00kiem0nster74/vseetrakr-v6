package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import com.example.ui.components.TvClickOnlyOutlinedTextField as OutlinedTextField
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.model.MediaType
import com.example.model.SortOption
import com.example.model.UserWatchlist
import com.example.model.VodTitle
import com.example.model.WatchlistEntry
import com.example.ui.components.RatingBadgesRow
import com.example.ui.components.tvFocusBorderOverlay
import com.example.ui.components.tvSelectionOutline

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WatchlistsScreen(
    activeProfileId: String,
    watchlists: List<UserWatchlist>,
    watchlistEntries: List<WatchlistEntry>,
    homeWatchlistIds: Set<String>,
    onRefresh: () -> Unit,
    onToggleShowOnHome: (watchlistId: String, showOnHome: Boolean) -> Unit,
    onCreateWatchlist: (name: String, description: String?, iconKey: String) -> Unit,
    onDeleteWatchlist: (String) -> Unit,
    onRemoveEntry: (entryId: String, watchlistId: String) -> Unit,
    onCacheWatchlistOffline: (List<WatchlistEntry>) -> Unit,
    onOpenDetail: (VodTitle) -> Unit,
    onLaunchAutoVod: (VodTitle, Int?, Int?) -> Unit,
    modifier: Modifier = Modifier
) {
    val profileLists = remember(watchlists, activeProfileId) {
        watchlists.filter { it.profileId == activeProfileId }.ifEmpty { watchlists }
    }
    var selectedWatchlistId by remember(profileLists) {
        mutableStateOf(profileLists.firstOrNull()?.id.orEmpty())
    }
    val activeWatchlist = profileLists.firstOrNull { it.id == selectedWatchlistId } ?: profileLists.firstOrNull()

    var typeFilter by remember { mutableStateOf<MediaType?>(MediaType.SHOW) }
    var sortOption by remember { mutableStateOf(SortOption.NEWEST) }
    var showCreateDialog by remember { mutableStateOf(false) }

    val filteredEntries = remember(watchlistEntries, activeWatchlist, typeFilter, sortOption) {
        val base = watchlistEntries.filter { it.watchlistId == activeWatchlist?.id }
            .filter { typeFilter == null || MediaType.fromRaw(it.mediaType) == typeFilter }
        when (sortOption) {
            SortOption.IMDB_RATING -> base.sortedByDescending { it.ratingScore }
            SortOption.NEWEST -> base.sortedByDescending { it.releaseYear }
            SortOption.TITLE_AZ -> base.sortedBy { it.title.lowercase() }
            else -> base
        }
    }

    if (showCreateDialog) {
        CreateWatchlistDialog(
            onCreate = { name, desc ->
                onCreateWatchlist(name, desc, "bookmark")
                showCreateDialog = false
            },
            onDismiss = { showCreateDialog = false }
        )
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
                Text("Personalized Watchlists", style = MaterialTheme.typography.headlineMedium)
                Text(
                    text = "${profileLists.size} synced list(s)",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier
                        .size(48.dp)
                        .tvSelectionOutline(shape = CircleShape)
                        .testTag("watchlists_refresh_button")
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh Watchlists")
                }
                Button(
                    onClick = { showCreateDialog = true },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                        .testTag("create_watchlist_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("New List")
                }
            }
        }

        // Watchlist Selector Chips (with Home indicator and live item counts)
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(profileLists, key = { it.id }) { wl ->
                val liveCount = watchlistEntries.count { it.watchlistId == wl.id }
                val isOnHome = wl.id in homeWatchlistIds
                val isListSel = wl.id == activeWatchlist?.id
                FilterChip(
                    selected = isListSel,
                    onClick = { selectedWatchlistId = wl.id },
                    leadingIcon = if (isOnHome) {
                        {
                            Icon(
                                imageVector = Icons.Filled.Home,
                                contentDescription = "Shown on Home",
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    } else null,
                    label = { Text("${wl.name} ($liveCount)") },
                    modifier = Modifier.tvSelectionOutline(selected = isListSel, shape = RoundedCornerShape(8.dp))
                )
            }
        }

        // Show on Home Toggle + Filter, Sort & Travel Cache Actions
        if (activeWatchlist != null) {
            val isOnHome = activeWatchlist.id in homeWatchlistIds
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = isOnHome,
                    onClick = { onToggleShowOnHome(activeWatchlist.id, !isOnHome) },
                    leadingIcon = {
                        Icon(
                            imageVector = if (isOnHome) Icons.Filled.Home else Icons.Outlined.Home,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    label = { Text(if (isOnHome) "Showing on Home ✓" else "Show on Home") },
                    modifier = Modifier
                        .tvSelectionOutline(selected = isOnHome, shape = RoundedCornerShape(8.dp))
                        .testTag("toggle_watchlist_show_on_home")
                )
                Spacer(modifier = Modifier.weight(1f))
                if (filteredEntries.isNotEmpty()) {
                    OutlinedButton(
                        onClick = { onCacheWatchlistOffline(filteredEntries) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                    ) {
                        Icon(Icons.Default.DownloadForOffline, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Travel Pack")
                    }
                }
                if (profileLists.size > 1) {
                    IconButton(
                        onClick = { onDeleteWatchlist(activeWatchlist.id) },
                        modifier = Modifier
                            .size(48.dp)
                            .tvSelectionOutline(shape = CircleShape)
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete Watchlist", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = typeFilter == MediaType.SHOW,
                onClick = { typeFilter = MediaType.SHOW },
                label = { Text("Shows") },
                modifier = Modifier.tvSelectionOutline(selected = typeFilter == MediaType.SHOW, shape = RoundedCornerShape(8.dp))
            )
            FilterChip(
                selected = typeFilter == MediaType.MOVIE,
                onClick = { typeFilter = MediaType.MOVIE },
                label = { Text("Movies") },
                modifier = Modifier.tvSelectionOutline(selected = typeFilter == MediaType.MOVIE, shape = RoundedCornerShape(8.dp))
            )
            FilterChip(
                selected = typeFilter == null,
                onClick = { typeFilter = null },
                label = { Text("All") },
                modifier = Modifier.tvSelectionOutline(selected = typeFilter == null, shape = RoundedCornerShape(8.dp))
            )
        }

        // Sort Chips
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val sorts = listOf(SortOption.NEWEST, SortOption.IMDB_RATING, SortOption.TITLE_AZ)
            items(sorts) { s ->
                val isSortSel = sortOption == s
                FilterChip(
                    selected = isSortSel,
                    onClick = { sortOption = s },
                    label = { Text("Sort: ${s.label}") },
                    modifier = Modifier.tvSelectionOutline(selected = isSortSel, shape = RoundedCornerShape(8.dp))
                )
            }
        }

        if (filteredEntries.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(
                        painter = painterResource(id = R.drawable.img_empty_watchlist),
                        contentDescription = "Empty watchlist illustration",
                        modifier = Modifier
                            .height(170.dp)
                            .clip(MaterialTheme.shapes.medium)
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Text("This watchlist is empty", style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = "Search movies or shows on Discover and tap Watchlist to add them here.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(filteredEntries, key = { it.id }) { entry ->
                    val dismissState = rememberSwipeToDismissBoxState(
                        confirmValueChange = { valDismiss ->
                            if (valDismiss == SwipeToDismissBoxValue.EndToStart) {
                                onRemoveEntry(entry.id, entry.watchlistId)
                                true
                            } else {
                                false
                            }
                        }
                    )
                    SwipeToDismissBox(
                        state = dismissState,
                        enableDismissFromStartToEnd = false,
                        backgroundContent = {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 16.dp),
                                contentAlignment = Alignment.CenterEnd
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = "Remove", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    ) {
                        val vod = entry.toVodTitle()
                        val cardInteraction = remember { MutableInteractionSource() }
                        val isCardFocused by cardInteraction.collectIsFocusedAsState()
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.medium)
                                .tvFocusBorderOverlay(focused = isCardFocused, shape = MaterialTheme.shapes.medium)
                                .clickable(
                                    interactionSource = cardInteraction,
                                    indication = LocalIndication.current
                                ) { onOpenDetail(vod) }
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(56.dp, 82.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                ) {
                                    if (!entry.posterUrl.isNullOrBlank()) {
                                        AsyncImage(
                                            model = entry.posterUrl,
                                            contentDescription = entry.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(entry.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        text = "${MediaType.fromRaw(entry.mediaType).label} • ${if (entry.releaseYear > 0) entry.releaseYear else ""} ${entry.contentRating}".trim(),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (entry.genresCsv.isNotBlank()) {
                                        Text(
                                            text = entry.genresCsv,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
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
                                IconButton(
                                    onClick = { onLaunchAutoVod(vod, null, null) },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .tvSelectionOutline(shape = CircleShape)
                                ) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = "Watch in VOD app", tint = MaterialTheme.colorScheme.primary)
                                }
                                IconButton(
                                    onClick = { onRemoveEntry(entry.id, entry.watchlistId) },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .tvSelectionOutline(shape = CircleShape)
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = "Remove from watchlist", tint = MaterialTheme.colorScheme.onSurfaceVariant)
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
private fun CreateWatchlistDialog(
    onCreate: (String, String?) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Personalized Watchlist") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Watchlist Name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .tvSelectionOutline(shape = MaterialTheme.shapes.small)
                )
                OutlinedTextField(
                    value = desc,
                    onValueChange = { desc = it },
                    label = { Text("Description (optional)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .tvSelectionOutline(shape = MaterialTheme.shapes.small)
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank()) onCreate(name.trim(), desc.trim().ifBlank { null })
                },
                modifier = Modifier.tvSelectionOutline(shape = RoundedCornerShape(24.dp))
            ) {
                Text("Create")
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
