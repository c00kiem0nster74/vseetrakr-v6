package com.example.ember.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.remote.QrCodeGenerator
import com.example.ember.EmberCard
import com.example.ember.EmberUiState
import com.example.ember.TraktUpNextCard
import com.example.model.CalendarEntry
import com.example.ui.components.tvFocusBorderOverlay
import com.example.ui.components.tvSelectionOutline

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EmberTraktScreen(
    state: EmberUiState,
    onConnectTrakt: () -> Unit,
    onCancelPairing: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onRefreshTrakt: () -> Unit,
    onSelectTab: (String) -> Unit,
    onOpenUpNext: (TraktUpNextCard) -> Unit,
    onMarkUpNextWatched: (TraktUpNextCard) -> Unit,
    onOpenCalendarEntry: (CalendarEntry) -> Unit = {},
    onOpenCard: (EmberCard, Int) -> Unit,
    onPreviousCalendarWeek: (() -> Unit)? = null,
    onTodayCalendarWeek: (() -> Unit)? = null,
    onNextCalendarWeek: (() -> Unit)? = null,
    onCalendarViewModeChange: ((String) -> Unit)? = null,
    onCalendarMediaTypeChange: ((String) -> Unit)? = null,
    onCalendarShowWatchedChange: ((Boolean) -> Unit)? = null,
    onCalendarCycleWatchedFilter: (() -> Unit)? = null,
    onCalendarToggleWatchlistFilter: (() -> Unit)? = null,
    onCalendarApplyWatchlistSelection: ((Set<String>) -> Unit)? = null,
    onCalendarPremieresFinalesChange: ((Boolean) -> Unit)? = null,
    onOpenTraktFilters: (() -> Unit)? = null,
    onFocusCalendarEntry: ((CalendarEntry) -> Unit)? = null,
    onToggleCalendarEntryWatched: ((CalendarEntry) -> Unit)? = null,
    onWatchCalendarHeatVod: ((CalendarEntry) -> Unit)? = null,
    onWatchCalendarVodUltra: ((CalendarEntry) -> Unit)? = null,
    onOpenPersonProfile: ((Int, String, String?) -> Unit)? = null,
    onLongPressCard: (EmberCard) -> Unit = {},
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 14.dp)
            .testTag("ember_trakt_screen"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header row (padded end=152.dp for top-right Clock/Date overlay)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .tvTopBarClockSafeArea()
                .focusGroup(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Sync,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Trakt.tv Hub",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (state.isTraktConnected && !state.traktUsername.isNullOrBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = "@${state.traktUsername}" + if (state.traktIsVip) " • VIP" else "",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
                Text(
                    text = if (state.isTraktConnected) {
                        "Synced Up Next episodes, Calendar, Watchlist, Custom Lists, and Heat / Ultra availability"
                    } else {
                        "Scan the QR code or enter the activation code at trakt.tv/activate to link your Trakt.tv account"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (state.isTraktConnected) {
                IconButton(
                    onClick = onRefreshTrakt,
                    modifier = Modifier
                        .size(48.dp)
                        .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                        .testTag("trakt_refresh_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Sync Trakt now",
                        tint = Color.White
                    )
                }
            }
        }

        if (!state.isTraktConnected) {
            var autoRequested by remember { mutableStateOf(false) }
            LaunchedEffect(state.isTraktConfigured, state.isTraktConnected) {
                if (
                    !autoRequested &&
                    state.isTraktConfigured &&
                    state.traktDeviceCode == null &&
                    !state.isTraktPairingLoading &&
                    state.traktPairingError == null
                ) {
                    autoRequested = true
                    onConnectTrakt()
                }
            }

            TraktInlinePairingPanel(
                state = state,
                onConnectTrakt = onConnectTrakt,
                onCancelPairing = onCancelPairing,
                onOpenSettings = onOpenSettings
            )
            return@Column
        }

        // Connected Sub-tabs: Up Next, Calendar, Watchlist, Custom Lists
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .focusGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                FilterChip(
                    selected = state.selectedTraktTab == "up_next",
                    onClick = { onSelectTab("up_next") },
                    label = { Text("Up Next (${state.traktUpNext.size})") },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .tvSelectionOutline(shape = RoundedCornerShape(10.dp))
                        .testTag("trakt_tab_up_next")
                )
            }
            item {
                FilterChip(
                    selected = state.selectedTraktTab == "calendar",
                    onClick = { onSelectTab("calendar") },
                    label = { Text("Calendar (${state.traktCalendar.size})") },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .tvSelectionOutline(shape = RoundedCornerShape(10.dp))
                        .testTag("trakt_tab_calendar")
                )
            }
            item {
                FilterChip(
                    selected = state.selectedTraktTab == "watchlist",
                    onClick = { onSelectTab("watchlist") },
                    label = { Text("Watchlist (${state.traktWatchlist.size})") },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .tvSelectionOutline(shape = RoundedCornerShape(10.dp))
                        .testTag("trakt_tab_watchlist")
                )
            }
            items(state.traktCustomLists, key = { it.id }) { customList ->
                val tabKey = "list_${customList.id}"
                FilterChip(
                    selected = state.selectedTraktTab == tabKey,
                    onClick = { onSelectTab(tabKey) },
                    label = { Text("${customList.name} (${customList.items.size})") },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .tvSelectionOutline(shape = RoundedCornerShape(10.dp))
                        .testTag("trakt_tab_$tabKey")
                )
            }
        }

        if (state.isTraktSyncing) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
            )
        }

        when {
            state.selectedTraktTab == "up_next" -> {
                if (!state.isTraktSyncing && state.traktUpNext.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = "You are all caught up! No unwatched episodes in your Trakt Up Next queue.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 330.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        contentPadding = PaddingValues(bottom = 24.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(state.traktUpNext, key = { "${it.upNext.traktId}_s${it.upNext.seasonNumber}e${it.upNext.episodeNumber}" }) { row ->
                            TraktUpNextItemCard(
                                row = row,
                                onOpen = { onOpenUpNext(row) },
                                onMarkWatched = { onMarkUpNextWatched(row) }
                            )
                        }
                    }
                }
            }
            state.selectedTraktTab == "calendar" -> {
                EmberCalendarSection(
                    state = state,
                    onConnectTrakt = onConnectTrakt,
                    onCancelPairing = onCancelPairing,
                    onOpenSettings = onOpenSettings,
                    onRefreshTrakt = onRefreshTrakt,
                    onOpenCalendarEntry = onOpenCalendarEntry,
                    onPreviousWeek = onPreviousCalendarWeek,
                    onToday = onTodayCalendarWeek,
                    onNextWeek = onNextCalendarWeek,
                    onViewModeChange = onCalendarViewModeChange,
                    onMediaTypeChange = onCalendarMediaTypeChange,
                    onShowWatchedChange = onCalendarShowWatchedChange,
                    onCycleWatchedFilter = onCalendarCycleWatchedFilter,
                    onToggleWatchlistFilter = onCalendarToggleWatchlistFilter,
                    onApplyWatchlistSelection = onCalendarApplyWatchlistSelection,
                    onPremieresFinalesOnlyChange = onCalendarPremieresFinalesChange,
                    onOpenTraktFilters = onOpenTraktFilters,
                    onFocusCalendarEntry = onFocusCalendarEntry,
                    onToggleEntryWatched = onToggleCalendarEntryWatched,
                    onWatchHeatVod = onWatchCalendarHeatVod,
                    onWatchVodUltra = onWatchCalendarVodUltra,
                    onOpenPersonProfile = onOpenPersonProfile,
                    onLongPressCard = onLongPressCard
                )
            }
            state.selectedTraktTab == "watchlist" -> {
                if (!state.isTraktSyncing && state.traktWatchlist.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = "Your Trakt Watchlist is empty. Open any title from Home to add it to Trakt.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    val posterScale = LocalPosterScale.current
                    LazyVerticalGrid(
                        columns = UiScalingConfig.cappedPosterGridCells(
                            legacyBaseDp = 152.dp,
                            posterScale = posterScale,
                            maxColumns = UiScalingConfig.MAX_GRID_COLUMNS
                        ),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        contentPadding = PaddingValues(bottom = 24.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(state.traktWatchlist, key = { "${it.media.isShow}_${it.media.traktId}_${it.media.tmdbId}" }) { item ->
                            val badge = when {
                                item.hasHeatVod && item.hasVodUltra -> "Heat + Ultra"
                                item.hasHeatVod -> "Heat"
                                item.hasVodUltra -> "Ultra"
                                else -> null
                            }
                            val mediaKey = item.emberCard.toProgressMediaKey()
                            EmberPosterCard(
                                card = item.emberCard,
                                posterUrlOverride = item.posterUrl,
                                badgeText = badge,
                                unwatchedCount = state.unwatchedEpisodeCounts[mediaKey] ?: 0,
                                progressFraction = state.movieProgressMap[mediaKey] ?: 0f,
                                isWatched = state.isCardWatched(item.emberCard),
                                isInWatchlist = true,
                                onClick = { onOpenCard(item.emberCard, item.media.traktId) },
                                onLongPress = { onLongPressCard(item.emberCard) }
                            )
                        }
                    }
                }
            }
            else -> {
                val activeList = state.traktCustomLists.firstOrNull { "list_${it.id}" == state.selectedTraktTab }
                if (activeList == null || (!state.isTraktSyncing && activeList.items.isEmpty())) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = "No titles in this Trakt list.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    val posterScale = LocalPosterScale.current
                    LazyVerticalGrid(
                        columns = UiScalingConfig.cappedPosterGridCells(
                            legacyBaseDp = 152.dp,
                            posterScale = posterScale,
                            maxColumns = UiScalingConfig.MAX_GRID_COLUMNS
                        ),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        contentPadding = PaddingValues(bottom = 24.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(activeList.items, key = { "${activeList.id}_${it.media.traktId}_${it.media.tmdbId}" }) { item ->
                            val badge = when {
                                item.hasHeatVod && item.hasVodUltra -> "Heat + Ultra"
                                item.hasHeatVod -> "Heat"
                                item.hasVodUltra -> "Ultra"
                                else -> null
                            }
                            val mediaKey = item.emberCard.toProgressMediaKey()
                            EmberPosterCard(
                                card = item.emberCard,
                                posterUrlOverride = item.posterUrl,
                                badgeText = badge,
                                unwatchedCount = state.unwatchedEpisodeCounts[mediaKey] ?: 0,
                                progressFraction = state.movieProgressMap[mediaKey] ?: 0f,
                                isWatched = state.isCardWatched(item.emberCard),
                                isInWatchlist = true,
                                onClick = { onOpenCard(item.emberCard, item.media.traktId) },
                                onLongPress = { onLongPressCard(item.emberCard) }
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
internal fun TraktInlinePairingPanel(
    state: EmberUiState,
    onConnectTrakt: () -> Unit,
    onCancelPairing: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val deviceCode = state.traktDeviceCode
    val qrBitmap = remember(deviceCode?.activationQrUrl) {
        deviceCode?.activationQrUrl?.let { url ->
            QrCodeGenerator.generateQrBitmap(url, sizePx = 480)?.asImageBitmap()
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        contentAlignment = Alignment.Center
    ) {
        val isWide = maxWidth >= 680.dp
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
            modifier = Modifier
                .fillMaxWidth(if (isWide) 0.92f else 1f)
                .padding(vertical = 4.dp)
        ) {
            if (isWide) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TraktPairingInstructionsColumn(
                        state = state,
                        onConnectTrakt = onConnectTrakt,
                        onCancelPairing = onCancelPairing,
                        onOpenSettings = onOpenSettings,
                        modifier = Modifier.weight(1.15f)
                    )
                    TraktInlineQrCard(
                        state = state,
                        qrBitmap = qrBitmap,
                        modifier = Modifier.weight(0.85f)
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    TraktPairingInstructionsColumn(
                        state = state,
                        onConnectTrakt = onConnectTrakt,
                        onCancelPairing = onCancelPairing,
                        onOpenSettings = onOpenSettings,
                        modifier = Modifier.fillMaxWidth()
                    )
                    TraktInlineQrCard(
                        state = state,
                        qrBitmap = qrBitmap,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TraktPairingInstructionsColumn(
    state: EmberUiState,
    onConnectTrakt: () -> Unit,
    onCancelPairing: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Connect Trakt.tv to vSeeTrakr",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = "1. Scan the QR code with your phone camera (or visit trakt.tv/activate).\n2. Approve vSeeTrakr to sync your Up Next episodes, Calendar, Watchlist, Custom Lists, and auto-scrobbling.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SecretReadinessBadge("TRAKT_CLIENT_ID", state.isTraktConfigured)
            SecretReadinessBadge("PKCE (No Secret Needed)", true)
        }

        if (!state.isTraktConfigured) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(
                    text = "TRAKT_CLIENT_ID is missing. Add it in the AI Studio Secrets panel and click Apply changes before exporting.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        state.traktPairingError?.let { errorMsg ->
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.testTag("trakt_pairing_error_banner")
            ) {
                Text(
                    text = errorMsg,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.focusGroup()
        ) {
            Button(
                onClick = onConnectTrakt,
                enabled = state.isTraktConfigured && !state.isTraktPairingLoading,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                    .testTag("connect_trakt_button")
            ) {
                Icon(
                    imageVector = if (state.traktDeviceCode != null) Icons.Default.Refresh else Icons.Default.QrCode2,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(if (state.traktDeviceCode != null) "Refresh QR Code" else "Show QR Code")
            }

            if (state.isTraktPairingLoading || state.traktDeviceCode != null) {
                OutlinedButton(
                    onClick = onCancelPairing,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                        .testTag("trakt_cancel_pairing_button")
                ) {
                    Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Cancel")
                }
            }
        }
    }
}

@Composable
private fun TraktInlineQrCard(
    state: EmberUiState,
    qrBitmap: androidx.compose.ui.graphics.ImageBitmap?,
    modifier: Modifier = Modifier
) {
    val deviceCode = state.traktDeviceCode
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
        modifier = modifier.testTag("trakt_inline_qr_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when {
                state.isTraktPairingLoading -> {
                    CircularProgressIndicator(modifier = Modifier.size(44.dp))
                    Text(
                        text = "Requesting QR code from Trakt.tv…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
                deviceCode != null -> {
                    qrBitmap?.let { bmp ->
                        Surface(
                            color = Color.White,
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Image(
                                bitmap = bmp,
                                contentDescription = "Trakt activation QR code",
                                modifier = Modifier
                                    .padding(16.dp)
                                    .size(212.dp)
                            )
                        }
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("trakt_inline_user_code")
                    ) {
                        Text(
                            text = deviceCode.userCode,
                            style = MaterialTheme.typography.headlineMedium.copy(
                                fontFamily = FontFamily.SansSerif,
                                letterSpacing = 3.sp
                            ),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 22.dp, vertical = 8.dp)
                        )
                    }
                    Text(
                        text = deviceCode.verificationUrl,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.Center
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Waiting for approval on Trakt.tv…",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                else -> {
                    Icon(
                        imageVector = Icons.Default.QrCode2,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.75f),
                        modifier = Modifier.size(72.dp)
                    )
                    Text(
                        text = if (state.isTraktConfigured) {
                            "Select \"Show QR Code\" to display your Trakt.tv activation QR code."
                        } else {
                            "Add TRAKT_CLIENT_ID in the AI Studio Secrets panel and click Apply changes."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
private fun SecretReadinessBadge(
    label: String,
    active: Boolean
) {
    val bg = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer
    val fg = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onErrorContainer
    val status = if (active) "Ready" else "Missing"
    Surface(color = bg, shape = RoundedCornerShape(8.dp)) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = if (active) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = "$label: $status",
                style = MaterialTheme.typography.labelSmall,
                color = fg
            )
        }
    }
}

@Composable
private fun TraktUpNextItemCard(
    row: TraktUpNextCard,
    onOpen: () -> Unit,
    onMarkWatched: () -> Unit
) {
    val ep = row.upNext
    val shape = RoundedCornerShape(16.dp)
    val openInteraction = remember { MutableInteractionSource() }
    val openFocused by openInteraction.collectIsFocusedAsState()

    Card(
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("trakt_upnext_${ep.traktId}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(84.dp)
                    .aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surface),
                contentAlignment = Alignment.Center
            ) {
                if (!row.posterUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = row.posterUrl,
                        contentDescription = ep.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Tv,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = ep.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "S%02d : E%02d • %s".format(ep.seasonNumber, ep.episodeNumber, ep.episodeTitle),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (row.hasHeatVod) {
                        AvailabilityPill("Heat")
                    }
                    if (row.hasVodUltra) {
                        AvailabilityPill("Ultra")
                    }
                    if (!row.hasHeatVod && !row.hasVodUltra) {
                        Text(
                            text = "${ep.unwatchedReleasedCount} unwatched",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    Button(
                        onClick = onOpen,
                        interactionSource = openInteraction,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .tvFocusBorderOverlay(focused = openFocused, shape = RoundedCornerShape(24.dp))
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Open")
                    }
                    OutlinedButton(
                        onClick = onMarkWatched,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                    ) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Mark Watched")
                    }
                }
            }
        }
    }
}

@Composable
private fun AvailabilityPill(label: String) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        shape = RoundedCornerShape(6.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}
