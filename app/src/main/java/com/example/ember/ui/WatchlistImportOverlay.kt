package com.example.ember.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.remote.QrCodeGenerator
import com.example.data.repository.WatchlistImportSource
import com.example.ember.EmberUiState
import com.example.ui.components.tvSelectionOutline

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WatchlistImportOverlay(
    state: EmberUiState,
    onClose: () -> Unit,
    onPreviewTrakt: (String?) -> Unit,
    onPreviewVseeBox: () -> Unit,
    onPreviewRawText: (WatchlistImportSource, String, String) -> Unit,
    onCommitImport: (targetWatchlistId: String?, newListName: String?, showOnHome: Boolean) -> Unit,
    onClearPreview: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onClose)

    var selectedSource by remember { mutableStateOf(WatchlistImportSource.IMDB_CSV) }
    var pastedContent by remember { mutableStateOf("") }
    var targetWatchlistId by remember { mutableStateOf<String?>(null) }
    var newListName by remember { mutableStateOf("") }
    var showOnHome by remember { mutableStateOf(true) }

    val backFocusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { backFocusRequester.requestFocus() }
    }

    LaunchedEffect(state.importPreview) {
        val p = state.importPreview
        if (p != null) {
            newListName = p.suggestedListName
            targetWatchlistId = null
        }
    }

    val serverState = state.importServerState
    val qrBitmap = remember(serverState.url) {
        serverState.url.takeIf { it.isNotBlank() }?.let { url ->
            QrCodeGenerator.generateQrBitmap(url, sizePx = 420)?.asImageBitmap()
        }
    }

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = modifier
            .fillMaxSize()
            .testTag("watchlist_import_overlay")
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 18.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .tvTopBarClockSafeArea()
                        .focusGroup(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .size(48.dp)
                            .focusRequester(backFocusRequester)
                            .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                            .testTag("import_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close importer")
                    }
                    Icon(
                        imageVector = Icons.Default.UploadFile,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(28.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Import Watchlists (5 Sources)",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Trakt.tv, IMDb CSV, Letterboxd CSV, Watch on vSeeBox, or Custom JSON/CSV",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (state.isImportLoading) {
                item {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                    )
                }
            }

            // Success / Error banners
            state.importSuccessMessage?.let { msg ->
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("import_success_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text(msg, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                    }
                }
            }

            state.importError?.let { err ->
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("import_error_banner")
                    ) {
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }

            // Preview Panel (shown once any source or phone upload produces candidates)
            val preview = state.importPreview
            if (preview != null) {
                item {
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("import_preview_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "Import Preview — ${preview.source.label}",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                PreviewStatChip("Parsed: ${preview.totalParsed}")
                                PreviewStatChip("Unique Ready: ${preview.uniqueItems.size}")
                                PreviewStatChip("Duplicates Skipped: ${preview.duplicateCount}")
                                if (preview.watchedCount > 0) {
                                    PreviewStatChip("Watched Flags: ${preview.watchedCount}")
                                }
                                if (preview.resolvedCount > 0) {
                                    PreviewStatChip("TMDB/IMDb Matched: ${preview.resolvedCount}")
                                }
                            }

                            Text(
                                text = "Choose Destination Watchlist",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusGroup()
                            ) {
                                item {
                                    FilterChip(
                                        selected = targetWatchlistId == null,
                                        onClick = { targetWatchlistId = null },
                                        label = { Text("+ Create New List") },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .tvSelectionOutline(shape = RoundedCornerShape(10.dp))
                                            .testTag("import_target_new")
                                    )
                                }
                                items(state.syncedWatchlists, key = { it.watchlistId }) { existing ->
                                    FilterChip(
                                        selected = targetWatchlistId == existing.watchlistId,
                                        onClick = { targetWatchlistId = existing.watchlistId },
                                        label = { Text("${existing.name} (${existing.itemCount})") },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .tvSelectionOutline(shape = RoundedCornerShape(10.dp))
                                    )
                                }
                            }

                            if (targetWatchlistId == null) {
                                OutlinedTextField(
                                    value = newListName,
                                    onValueChange = { newListName = it },
                                    label = { Text("New Watchlist Name") },
                                    singleLine = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("import_new_list_name_input")
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Pin this watchlist rail on Home screen",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Switch(
                                        checked = showOnHome,
                                        onCheckedChange = { showOnHome = it },
                                        modifier = Modifier.tvSelectionOutline(shape = RoundedCornerShape(18.dp))
                                    )
                                }
                            }

                            // Sample first few items
                            val sampleTitles = preview.uniqueItems.take(6).joinToString(" • ") { item ->
                                if (item.year > 1900) "${item.title} (${item.year})" else item.title
                            }
                            if (sampleTitles.isNotBlank()) {
                                Text(
                                    text = "Sample: $sampleTitles${if (preview.uniqueItems.size > 6) " …" else ""}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.focusGroup()
                            ) {
                                Button(
                                    onClick = {
                                        onCommitImport(
                                            targetWatchlistId,
                                            if (targetWatchlistId == null) newListName else null,
                                            showOnHome
                                        )
                                    },
                                    enabled = !state.isImportLoading,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                        .testTag("import_confirm_button")
                                ) {
                                    Text("Confirm Import (${preview.uniqueItems.size})")
                                }
                                OutlinedButton(
                                    onClick = onClearPreview,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                ) {
                                    Text("Discard")
                                }
                            }
                        }
                    }
                }
            }

            // Local Port 8080 QR Phone Upload Server Card (Always active while screen is open)
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("local_http_upload_server_card")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.QrCode2, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text(
                                    text = "Phone Wi-Fi File Transfer (Port ${serverState.port})",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Text(
                                text = "Scan the QR code from a phone or laptop on the same Wi-Fi to upload IMDb CSV, Letterboxd CSV, or Custom JSON/CSV exports directly to your TV. Stops automatically when you exit this screen.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (serverState.isRunning) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.surface,
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Text(
                                            text = serverState.url,
                                            style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.SansSerif),
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier
                                                .padding(horizontal = 12.dp, vertical = 8.dp)
                                                .testTag("local_server_url_text")
                                        )
                                    }
                                    Surface(
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Text(
                                            text = "PIN: ${serverState.pin}",
                                            style = MaterialTheme.typography.titleMedium.copy(
                                                fontFamily = FontFamily.SansSerif,
                                                letterSpacing = 2.sp
                                            ),
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier
                                                .padding(horizontal = 14.dp, vertical = 6.dp)
                                                .testTag("local_server_pin_text")
                                        )
                                    }
                                }
                            } else {
                                Text(
                                    text = serverState.errorMessage ?: "Starting local upload server on port 8080…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }

                        if (serverState.isRunning && qrBitmap != null) {
                            Surface(
                                color = Color.White,
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Image(
                                    bitmap = qrBitmap,
                                    contentDescription = "Local TV upload QR code",
                                    modifier = Modifier
                                        .padding(10.dp)
                                        .size(144.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 5-Source Selector Chips
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Direct Cloud & Paste Sources",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusGroup()
                    ) {
                        items(WatchlistImportSource.entries) { src ->
                            FilterChip(
                                selected = selectedSource == src,
                                onClick = { selectedSource = src },
                                label = { Text(src.label) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .tvSelectionOutline(shape = RoundedCornerShape(10.dp))
                                    .testTag("import_source_${src.sourceKey}")
                            )
                        }
                    }
                }
            }

            // Source-specific Action Panel
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        when (selectedSource) {
                            WatchlistImportSource.TRAKT -> {
                                Text(
                                    text = "Import directly from your connected Trakt.tv Watchlist or Personal/VIP lists.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.focusGroup()
                                ) {
                                    Button(
                                        onClick = { onPreviewTrakt("watchlist") },
                                        enabled = state.isTraktConnected && !state.isImportLoading,
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                            .testTag("import_trakt_watchlist_button")
                                    ) {
                                        Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Fetch Trakt Watchlist")
                                    }
                                    state.traktCustomLists.forEach { custom ->
                                        OutlinedButton(
                                            onClick = { onPreviewTrakt(custom.id) },
                                            enabled = state.isTraktConnected && !state.isImportLoading,
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                        ) {
                                            Text("Import \"${custom.name}\" (${custom.items.size})")
                                        }
                                    }
                                }
                                if (!state.isTraktConnected) {
                                    Text(
                                        text = "Connect Trakt.tv in the Trakt tab or Settings first.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                }
                            }

                            WatchlistImportSource.VSEEBOX -> {
                                Text(
                                    text = "Fetch watchlists directly from Watch on vSeeBox (watchonvseebox.com/api/v1/...) and map them to TMDB/IMDb IDs.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Button(
                                    onClick = onPreviewVseeBox,
                                    enabled = !state.isImportLoading,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                        .testTag("import_vseebox_fetch_button")
                                ) {
                                    Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Fetch Watch on vSeeBox Lists")
                                }
                            }

                            WatchlistImportSource.IMDB_CSV,
                            WatchlistImportSource.LETTERBOXD_CSV,
                            WatchlistImportSource.CUSTOM_JSON_CSV -> {
                                val hint = when (selectedSource) {
                                    WatchlistImportSource.IMDB_CSV ->
                                        "Upload via the QR card above, or paste IMDb CSV (Const,Title,Title Type,IMDb Rating,Year,...):"
                                    WatchlistImportSource.LETTERBOXD_CSV ->
                                        "Upload via the QR card above, or paste Letterboxd CSV (Date,Name,Year,Letterboxd URI):"
                                    else ->
                                        "Upload via the QR card above, or paste Custom JSON / CSV (title,year,imdbId,tmdbId,mediaType,season,episode,watched):"
                                }
                                Text(
                                    text = hint,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                OutlinedTextField(
                                    value = pastedContent,
                                    onValueChange = { pastedContent = it },
                                    label = { Text("Paste CSV or JSON payload") },
                                    minLines = 3,
                                    maxLines = 6,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("import_paste_input")
                                )
                                Button(
                                    onClick = { onPreviewRawText(selectedSource, pastedContent, selectedSource.label) },
                                    enabled = pastedContent.isNotBlank() && !state.isImportLoading,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                                        .testTag("import_parse_pasted_button")
                                ) {
                                    Text("Parse & Preview")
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
private fun PreviewStatChip(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(8.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}
