package com.example.ember.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import com.example.ui.components.TvClickOnlyOutlinedTextField as OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.remote.QrCodeGenerator
import com.example.data.repository.WatchlistImportSource
import com.example.data.repository.WatchlistNameSanitizer
import com.example.ember.EmberUiState
import com.example.ember.UnifiedWatchlistSummary
import com.example.ui.components.TvBackButton
import com.example.ui.components.tvSelectionOutline

internal const val MAX_WATCHLIST_NAME_LENGTH = 25

internal data class ManageListOriginMeta(
    val groupKey: String,
    val groupTitle: String,
    val pillLabel: String,
    val sortOrder: Int,
    val accentColor: Color
)

internal data class ManageListOriginGroup(
    val key: String,
    val title: String,
    val accentColor: Color,
    val lists: List<UnifiedWatchlistSummary>
)

internal fun resolveManageListOriginMeta(
    list: UnifiedWatchlistSummary,
    primaryColor: Color,
    secondaryColor: Color
): ManageListOriginMeta {
    val src = list.source.trim().lowercase()
    return when {
        list.isCombined || src == com.example.ember.CombinedWatchlistDefinition.SOURCE_COMBINED ->
            ManageListOriginMeta(
                groupKey = "combined",
                groupTitle = "Combined Lists",
                pillLabel = "COMBINED",
                sortOrder = 1,
                accentColor = primaryColor
            )
        list.isVseeBoxList || src == "vseebox" || list.id.startsWith("vsee_list_") ->
            ManageListOriginMeta(
                groupKey = "vseebox",
                groupTitle = "Watch on vSeeBox",
                pillLabel = "VSEEBOX",
                sortOrder = 3,
                accentColor = Color(0xFF38BDF8)
            )
        src.startsWith("trakt") || list.id.startsWith("trakt_") ->
            ManageListOriginMeta(
                groupKey = "trakt",
                groupTitle = "Trakt",
                pillLabel = if (list.id == "trakt_watchlist") "TRAKT WATCHLIST" else "TRAKT",
                sortOrder = 2,
                accentColor = Color(0xFFEF4444)
            )
        src.contains("imdb") ->
            ManageListOriginMeta(
                groupKey = "imdb",
                groupTitle = "IMDb Imports",
                pillLabel = "IMDB IMPORT",
                sortOrder = 4,
                accentColor = Color(0xFFF5C518)
            )
        src.contains("letterboxd") ->
            ManageListOriginMeta(
                groupKey = "letterboxd",
                groupTitle = "Letterboxd",
                pillLabel = "LETTERBOXD",
                sortOrder = 5,
                accentColor = Color(0xFF10B981)
            )
        src.isBlank() || src == "local" || src == "user" || src == "personal" || src == "cloud" || src == "firestore" ->
            ManageListOriginMeta(
                groupKey = "local",
                groupTitle = "Local Lists",
                pillLabel = "LOCAL",
                sortOrder = 0,
                accentColor = primaryColor
            )
        else -> {
            val badge = com.example.ember.CombinedWatchlistEngine.formatSourceOriginBadge(
                source = list.source,
                isVseeBoxList = list.isVseeBoxList,
                watchlistId = list.id
            ).uppercase()
            ManageListOriginMeta(
                groupKey = "imported",
                groupTitle = "Imported Lists",
                pillLabel = badge.ifBlank { "IMPORTED" },
                sortOrder = 6,
                accentColor = secondaryColor
            )
        }
    }
}

internal fun groupManageListsByOrigin(
    lists: List<UnifiedWatchlistSummary>,
    primaryColor: Color = Color(0xFFA855F7),
    secondaryColor: Color = Color(0xFF94A3B8)
): List<ManageListOriginGroup> {
    if (lists.isEmpty()) return emptyList()
    val grouped = linkedMapOf<String, MutableList<Pair<ManageListOriginMeta, UnifiedWatchlistSummary>>>()
    lists.forEach { list ->
        val meta = resolveManageListOriginMeta(list, primaryColor, secondaryColor)
        grouped.getOrPut(meta.groupKey) { mutableListOf() }.add(meta to list)
    }
    return grouped.values
        .sortedBy { entries -> entries.first().first.sortOrder }
        .map { entries ->
            val firstMeta = entries.first().first
            ManageListOriginGroup(
                key = firstMeta.groupKey,
                title = firstMeta.groupTitle,
                accentColor = firstMeta.accentColor,
                lists = entries.map { it.second }
            )
        }
}

/**
 * Full-screen Android TV Manage Lists overlay unifying:
 * - Manage Lists (view clean list names, quick export, safe delete with export prompt)
 * - Add a New List (saved to Room + Cloud Firestore + Trakt when connected)
 * - Import Watchlists (5-source importer + QR/HTTP server, add to existing OR create new list)
 * - Export Watchlists (JSON / CSV via local QR/HTTP download AND device storage)
 */
@Composable
fun ManageListsOverlay(
    state: EmberUiState,
    onClose: () -> Unit,
    onCreateList: (String) -> Unit,
    onExportWatchlist: (watchlistId: String, format: String) -> Unit,
    onDeleteWatchlist: (watchlistId: String, exportFirst: Boolean, exportFormat: String) -> Unit,
    onPreviewTrakt: (String?) -> Unit,
    onPreviewVseeBox: () -> Unit,
    onPreviewRawText: (WatchlistImportSource, String, String) -> Unit,
    onCommitImport: (targetWatchlistId: String?, newListName: String?, showOnHome: Boolean) -> Unit,
    onClearImportPreview: () -> Unit,
    modifier: Modifier = Modifier,
    onSaveCombinedWatchlist: (
        existingId: String?,
        name: String,
        memberListIds: List<String>,
        defaultSourceListId: String,
        showOnHome: Boolean
    ) -> Unit = { _, _, _, _, _ -> },
    onMoveAndDeleteWatchlist: (
        sourceId: String,
        targetId: String,
        exportFirst: Boolean,
        exportFormat: String
    ) -> Unit = { id, _, exp, fmt -> onDeleteWatchlist(id, exp, fmt) },
    onExportToGoogleDrive: (watchlistId: String, format: String) -> Unit = { id, fmt ->
        onExportWatchlist(id, fmt)
    },
    onImportFromGoogleDrive: () -> Unit = {}
) {
    BackHandler { onClose() }

    val resolvedUnifiedLists = remember(
        state.unifiedWatchlists,
        state.syncedWatchlists,
        state.vseeLists,
        state.combinedWatchlists
    ) {
        if (state.unifiedWatchlists.isNotEmpty()) {
            state.unifiedWatchlists
        } else {
            buildList {
                state.syncedWatchlists.forEach { wl ->
                    add(
                        UnifiedWatchlistSummary(
                            id = wl.watchlistId,
                            cleanName = WatchlistNameSanitizer.clean(wl.name),
                            rawName = wl.name,
                            itemCount = wl.itemCount,
                            source = wl.source,
                            isVseeBoxList = false,
                            traktSlug = wl.traktSlug,
                            isDeletable = wl.watchlistId != "trakt_watchlist"
                        )
                    )
                }
                state.vseeLists.forEach { wl ->
                    add(
                        UnifiedWatchlistSummary(
                            id = "vsee_list_${wl.id}",
                            cleanName = WatchlistNameSanitizer.clean(wl.name.ifBlank { "List #${wl.id}" }),
                            rawName = wl.name,
                            itemCount = wl.items.size,
                            source = "vseebox",
                            isVseeBoxList = true,
                            vseeListId = wl.id,
                            isDeletable = true
                        )
                    )
                }
                state.combinedWatchlists.forEach { def ->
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

    var activeTab by remember(state.manageListsInitialTab) {
        mutableStateOf(state.manageListsInitialTab.ifBlank { "manage" })
    }
    var pendingDeleteList by remember { mutableStateOf<UnifiedWatchlistSummary?>(null) }
    var deleteExportFormat by remember { mutableStateOf("json") }
    var showCombineDialog by remember { mutableStateOf(false) }
    var editingCombinedTarget by remember { mutableStateOf<UnifiedWatchlistSummary?>(null) }
    val combinableSourceLists = remember(resolvedUnifiedLists) {
        com.example.ember.CombinedWatchlistEngine.filterCombinableSourceWatchlists(resolvedUnifiedLists)
    }

    // Add New List tab state
    var newListName by remember { mutableStateOf("") }

    // Export tab state
    var selectedExportListId by remember(resolvedUnifiedLists) {
        mutableStateOf(resolvedUnifiedLists.firstOrNull()?.id)
    }
    var selectedExportFormat by remember { mutableStateOf("json") }

    // Import tab state
    var selectedImportSource by remember { mutableStateOf(WatchlistImportSource.IMDB_CSV) }
    var rawPasteText by remember { mutableStateOf("") }
    var suggestedListName by remember { mutableStateOf("") }
    var importIntoExisting by remember { mutableStateOf(false) }
    var selectedTargetWatchlistId by remember(resolvedUnifiedLists) {
        mutableStateOf(resolvedUnifiedLists.firstOrNull()?.id)
    }
    var newImportListName by remember(state.importPreview) {
        mutableStateOf(
            WatchlistNameSanitizer.clean(
                state.importPreview?.suggestedListName.orEmpty(),
                fallback = "Imported Watchlist"
            ).take(MAX_WATCHLIST_NAME_LENGTH)
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("manage_lists_overlay")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header row (padded end=156.dp to stay clear of upper-right Clock/Date overlay)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .tvTopBarClockSafeArea()
                    .focusGroup(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TvBackButton(
                    onClick = onClose,
                    contentDescription = "Back",
                    testTag = "manage_lists_close_button"
                )

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Manage Lists",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Add new lists, import from 5 sources, export JSON/CSV via QR or device storage, or safely delete lists.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Compact 4-section tab strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .focusGroup(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = activeTab == "manage",
                    onClick = { activeTab = "manage" },
                    shape = RoundedCornerShape(8.dp),
                    leadingIcon = {
                        Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(14.dp))
                    },
                    label = {
                        Text(
                            "My Lists (${resolvedUnifiedLists.size})",
                            style = MaterialTheme.typography.labelSmall
                        )
                    },
                    modifier = Modifier
                        .heightIn(min = 34.dp)
                        .tvSelectionOutline(shape = RoundedCornerShape(8.dp))
                        .testTag("manage_lists_tab_manage")
                )
                FilterChip(
                    selected = activeTab == "add",
                    onClick = { activeTab = "add" },
                    shape = RoundedCornerShape(8.dp),
                    leadingIcon = {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(14.dp))
                    },
                    label = { Text("Add New List", style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier
                        .heightIn(min = 34.dp)
                        .tvSelectionOutline(shape = RoundedCornerShape(8.dp))
                        .testTag("manage_lists_tab_add")
                )
                FilterChip(
                    selected = activeTab == "import",
                    onClick = { activeTab = "import" },
                    shape = RoundedCornerShape(8.dp),
                    leadingIcon = {
                        Icon(Icons.Default.FileUpload, contentDescription = null, modifier = Modifier.size(14.dp))
                    },
                    label = { Text("Import", style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier
                        .heightIn(min = 34.dp)
                        .tvSelectionOutline(shape = RoundedCornerShape(8.dp))
                        .testTag("manage_lists_tab_import")
                )
                FilterChip(
                    selected = activeTab == "export",
                    onClick = { activeTab = "export" },
                    shape = RoundedCornerShape(8.dp),
                    leadingIcon = {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(14.dp))
                    },
                    label = { Text("Export", style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier
                        .heightIn(min = 34.dp)
                        .tvSelectionOutline(shape = RoundedCornerShape(8.dp))
                        .testTag("manage_lists_tab_export")
                )
                Spacer(Modifier.weight(1f))
                Button(
                    onClick = {
                        editingCombinedTarget = null
                        showCombineDialog = true
                    },
                    shape = RoundedCornerShape(18.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                        .heightIn(min = 36.dp)
                        .tvSelectionOutline(shape = RoundedCornerShape(18.dp))
                        .testTag("manage_lists_combine_button")
                ) {
                    Icon(Icons.Default.Layers, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Combine Watchlists",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                when (activeTab) {
                    "add" -> ManageListsAddTab(
                        newListName = newListName,
                        onNameChange = { newListName = it.take(MAX_WATCHLIST_NAME_LENGTH) },
                        isCloudSignedIn = state.googleUser != null,
                        isTraktConnected = state.isTraktConnected,
                        onCreate = {
                            val trimmed = newListName.trim().take(MAX_WATCHLIST_NAME_LENGTH)
                            if (trimmed.isNotBlank()) {
                                onCreateList(trimmed)
                                newListName = ""
                                activeTab = "manage"
                            }
                        }
                    )

                    "import" -> ManageListsImportTab(
                        state = state,
                        unifiedLists = resolvedUnifiedLists,
                        selectedSource = selectedImportSource,
                        onSelectSource = { selectedImportSource = it },
                        rawPasteText = rawPasteText,
                        onRawPasteChange = { rawPasteText = it },
                        suggestedListName = suggestedListName,
                        onSuggestedListNameChange = { suggestedListName = it.take(MAX_WATCHLIST_NAME_LENGTH) },
                        importIntoExisting = importIntoExisting,
                        onImportIntoExistingChange = { importIntoExisting = it },
                        selectedTargetWatchlistId = selectedTargetWatchlistId,
                        onSelectTargetWatchlistId = { selectedTargetWatchlistId = it },
                        newImportListName = newImportListName,
                        onNewImportListNameChange = { newImportListName = it.take(MAX_WATCHLIST_NAME_LENGTH) },
                        onPreviewTrakt = onPreviewTrakt,
                        onPreviewVseeBox = onPreviewVseeBox,
                        onPreviewRawText = onPreviewRawText,
                        onCommitImport = onCommitImport,
                        onClearPreview = onClearImportPreview,
                        onImportFromGoogleDrive = onImportFromGoogleDrive
                    )

                    "export" -> ManageListsExportTab(
                        state = state,
                        unifiedLists = resolvedUnifiedLists,
                        selectedListId = selectedExportListId,
                        onSelectListId = { selectedExportListId = it },
                        selectedFormat = selectedExportFormat,
                        onSelectFormat = { selectedExportFormat = it },
                        onExport = { id, fmt -> onExportWatchlist(id, fmt) },
                        onExportToGoogleDrive = { id, fmt -> onExportToGoogleDrive(id, fmt) }
                    )

                    else -> ManageListsOverviewTab(
                        lists = resolvedUnifiedLists,
                        onExportQuick = { list, fmt ->
                            selectedExportListId = list.id
                            selectedExportFormat = fmt
                            onExportWatchlist(list.id, fmt)
                            activeTab = "export"
                        },
                        onEditCombined = { list ->
                            editingCombinedTarget = list
                            showCombineDialog = true
                        },
                        onRequestDelete = { list ->
                            pendingDeleteList = list
                        },
                        onJumpToAdd = { activeTab = "add" },
                        onJumpToImport = { activeTab = "import" }
                    )
                }
            }
        }
    }

    // Delete Confirmation Dialog with Move-Titles-Before-Delete Picker & Export Option
    pendingDeleteList?.let { target ->
        val moveTargetCandidates = remember(resolvedUnifiedLists, target.id) {
            if (target.isCombined) {
                emptyList()
            } else {
                resolvedUnifiedLists.filter { candidate ->
                    candidate.id != target.id &&
                        !candidate.isCombined &&
                        !com.example.ember.CombinedWatchlistEngine.isGuardedReadOnlySource(
                            watchlistId = candidate.id,
                            summary = candidate,
                            isTraktActive = state.isTraktConnected
                        )
                }
            }
        }
        var moveBeforeDelete by remember(target.id) { mutableStateOf(false) }
        var selectedMoveTargetId by remember(target.id, moveTargetCandidates) {
            mutableStateOf(moveTargetCandidates.firstOrNull()?.id)
        }

        AlertDialog(
            onDismissRequest = { pendingDeleteList = null },
            icon = {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = null,
                    tint = Color(0xFFF59E0B)
                )
            },
            title = {
                Text(
                    text = "Delete \"${target.cleanName}\"?",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    if (target.isCombined) {
                        Text(
                            text = "Deleting this combined watchlist removes only the combined view and will NOT delete any of its underlying member source watchlists.",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("delete_combined_safe_note")
                        )
                    } else if (moveTargetCandidates.isNotEmpty()) {
                        Text(
                            text = "Move titles to another watchlist before deleting?",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.testTag("delete_move_prompt_text")
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilterChip(
                                selected = moveBeforeDelete,
                                onClick = { moveBeforeDelete = true },
                                shape = RoundedCornerShape(8.dp),
                                label = { Text("Yes, Move Titles", style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier
                                    .heightIn(min = 34.dp)
                                    .tvSelectionOutline(shape = RoundedCornerShape(8.dp), focusScale = 1.0f)
                                    .testTag("delete_move_yes_chip")
                            )
                            FilterChip(
                                selected = !moveBeforeDelete,
                                onClick = { moveBeforeDelete = false },
                                shape = RoundedCornerShape(8.dp),
                                label = { Text("No, Delete Only", style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier
                                    .heightIn(min = 34.dp)
                                    .tvSelectionOutline(shape = RoundedCornerShape(8.dp), focusScale = 1.0f)
                                    .testTag("delete_move_no_chip")
                            )
                        }
                        if (moveBeforeDelete) {
                            Text(
                                text = "Choose destination watchlist:",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusGroup()
                            ) {
                                items(moveTargetCandidates, key = { it.id }) { dest ->
                                    FilterChip(
                                        selected = selectedMoveTargetId == dest.id,
                                        onClick = { selectedMoveTargetId = dest.id },
                                        shape = RoundedCornerShape(8.dp),
                                        label = {
                                            Text(
                                                text = "${dest.cleanName} (${dest.itemCount})",
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        },
                                        modifier = Modifier
                                            .heightIn(min = 34.dp)
                                            .tvSelectionOutline(shape = RoundedCornerShape(8.dp), focusScale = 1.0f)
                                            .testTag("delete_move_target_${dest.id}")
                                    )
                                }
                            }
                        }
                    }

                    Text(
                        text = "Would you like to export this list first?",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.testTag("delete_confirm_prompt_text")
                    )
                    Text(
                        text = "Exporting saves a backup file to device storage and stages a QR download before removing \"${target.cleanName}\".",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Export Format:",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FilterChip(
                            selected = deleteExportFormat == "json",
                            onClick = { deleteExportFormat = "json" },
                            shape = RoundedCornerShape(8.dp),
                            label = { Text("JSON", style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier
                                .heightIn(min = 32.dp)
                                .tvSelectionOutline(shape = RoundedCornerShape(8.dp), focusScale = 1.0f)
                                .testTag("delete_export_format_json")
                        )
                        FilterChip(
                            selected = deleteExportFormat == "csv",
                            onClick = { deleteExportFormat = "csv" },
                            shape = RoundedCornerShape(8.dp),
                            label = { Text("CSV", style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier
                                .heightIn(min = 32.dp)
                                .tvSelectionOutline(shape = RoundedCornerShape(8.dp), focusScale = 1.0f)
                                .testTag("delete_export_format_csv")
                        )
                    }
                    // Stacked clearly labeled D-pad-focusable action buttons inside dialog
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp)
                            .focusGroup()
                    ) {
                        if (moveBeforeDelete && !selectedMoveTargetId.isNullOrBlank()) {
                            val moveDestId = selectedMoveTargetId!!
                            Button(
                                onClick = {
                                    val id = target.id
                                    pendingDeleteList = null
                                    onMoveAndDeleteWatchlist(id, moveDestId, false, deleteExportFormat)
                                },
                                shape = RoundedCornerShape(22.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 44.dp)
                                    .tvSelectionOutline(shape = RoundedCornerShape(22.dp), focusScale = 1.0f)
                                    .testTag("delete_confirm_move_and_delete")
                            ) {
                                Icon(Icons.Default.DriveFileMove, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Move Titles & Delete")
                            }
                            OutlinedButton(
                                onClick = {
                                    val id = target.id
                                    pendingDeleteList = null
                                    onMoveAndDeleteWatchlist(id, moveDestId, true, deleteExportFormat)
                                },
                                shape = RoundedCornerShape(22.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 44.dp)
                                    .tvSelectionOutline(shape = RoundedCornerShape(22.dp), focusScale = 1.0f)
                                    .testTag("delete_confirm_move_export_and_delete")
                            ) {
                                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Move Titles, Export & Delete")
                            }
                        } else {
                            Button(
                                onClick = {
                                    val id = target.id
                                    pendingDeleteList = null
                                    onDeleteWatchlist(id, true, deleteExportFormat)
                                },
                                shape = RoundedCornerShape(22.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 44.dp)
                                    .tvSelectionOutline(shape = RoundedCornerShape(22.dp), focusScale = 1.0f)
                                    .testTag("delete_confirm_export_and_delete")
                            ) {
                                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Export & Delete")
                            }
                            OutlinedButton(
                                onClick = {
                                    val id = target.id
                                    pendingDeleteList = null
                                    onDeleteWatchlist(id, false, deleteExportFormat)
                                },
                                shape = RoundedCornerShape(22.dp),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error
                                ),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.7f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 44.dp)
                                    .tvSelectionOutline(shape = RoundedCornerShape(22.dp), focusScale = 1.0f)
                                    .testTag("delete_confirm_without_export")
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Delete Without Exporting")
                            }
                        }
                        TextButton(
                            onClick = { pendingDeleteList = null },
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 42.dp)
                                .tvSelectionOutline(shape = RoundedCornerShape(20.dp), focusScale = 1.0f)
                                .testTag("delete_confirm_cancel")
                        ) {
                            Text("Cancel")
                        }
                    }
                }
            },
            confirmButton = {},
            modifier = Modifier.testTag("delete_watchlist_confirm_dialog")
        )
    }

    if (showCombineDialog) {
        val initialShowOnHome = remember(editingCombinedTarget?.id, state.combinedWatchlists, state.homeRailConfigs) {
            val targetId = editingCombinedTarget?.id
            if (targetId == null) {
                true
            } else {
                state.homeRailConfigs.firstOrNull { it.railId == targetId }?.isEnabled
                    ?: state.combinedWatchlists.firstOrNull { it.id == targetId }?.showOnHome
                    ?: true
            }
        }
        CombineWatchlistsDialog(
            sourceLists = combinableSourceLists,
            editingTarget = editingCombinedTarget,
            initialShowOnHome = initialShowOnHome,
            onDismiss = {
                showCombineDialog = false
                editingCombinedTarget = null
            },
            onSave = { existingId, name, memberIds, defaultSourceId, showOnHome ->
                onSaveCombinedWatchlist(existingId, name, memberIds, defaultSourceId, showOnHome)
                showCombineDialog = false
                editingCombinedTarget = null
                activeTab = "manage"
            }
        )
    }
}

@Composable
private fun CombineWatchlistsDialog(
    sourceLists: List<UnifiedWatchlistSummary>,
    editingTarget: UnifiedWatchlistSummary?,
    initialShowOnHome: Boolean = true,
    onDismiss: () -> Unit,
    onSave: (
        existingId: String?,
        name: String,
        memberListIds: List<String>,
        defaultSourceListId: String,
        showOnHome: Boolean
    ) -> Unit
) {
    var selectedIds by remember(editingTarget?.id, sourceLists) {
        mutableStateOf(
            if (editingTarget != null) {
                editingTarget.memberListIds.filter { mid -> sourceLists.any { it.id == mid } }.toSet()
            } else {
                emptySet()
            }
        )
    }
    var saveAsName by remember(editingTarget?.id) {
        mutableStateOf(editingTarget?.cleanName.orEmpty().take(MAX_WATCHLIST_NAME_LENGTH))
    }
    var defaultSourceId by remember(editingTarget?.id, sourceLists) {
        mutableStateOf(
            editingTarget?.defaultSourceListId
                ?.takeIf { it in selectedIds }
                ?: selectedIds.firstOrNull().orEmpty()
        )
    }
    var addToHomeScreen by remember(editingTarget?.id, initialShowOnHome) {
        mutableStateOf(initialShowOnHome)
    }

    val selectedLists = remember(sourceLists, selectedIds) {
        sourceLists.filter { it.id in selectedIds }
    }
    val effectiveDefaultSourceId = remember(defaultSourceId, selectedLists) {
        defaultSourceId.takeIf { id -> selectedLists.any { it.id == id } }
            ?: selectedLists.firstOrNull()?.id.orEmpty()
    }
    val canSave = selectedLists.size >= 2 &&
        saveAsName.trim().isNotBlank() &&
        effectiveDefaultSourceId.isNotBlank()

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Default.Layers,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(
                text = if (editingTarget != null) "Edit Combined Watchlist" else "Combine Watchlists",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState())
                    .focusGroup(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (sourceLists.size < 2) {
                    Text(
                        text = "You need at least 2 non-combined watchlists to create a combined watchlist. Add or import another list first.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("combine_insufficient_lists_message")
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "1. Select Watchlists (2+ required)",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${selectedLists.size} selected",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (selectedLists.size >= 2) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                            modifier = Modifier.testTag("combine_selected_count")
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        sourceLists.forEach { list ->
                            val isChecked = list.id in selectedIds
                            val sourceBadgeLabel = com.example.ember.CombinedWatchlistEngine.formatSourceOriginBadge(
                                source = list.source,
                                isVseeBoxList = list.isVseeBoxList,
                                watchlistId = list.id
                            )
                            Surface(
                                onClick = {
                                    val next = if (isChecked) selectedIds - list.id else selectedIds + list.id
                                    selectedIds = next
                                    if (defaultSourceId !in next) {
                                        defaultSourceId = sourceLists.firstOrNull { it.id in next }?.id.orEmpty()
                                    }
                                },
                                color = if (isChecked) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(
                                    width = 1.dp,
                                    color = if (isChecked) {
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
                                    } else {
                                        MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)
                                    }
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .tvSelectionOutline(shape = RoundedCornerShape(10.dp), focusScale = 1.0f)
                                    .testTag("combine_member_checkbox_${list.id}")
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
                                        onCheckedChange = null
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = list.cleanName,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            CombineSourceOriginBadgePill(
                                                label = sourceBadgeLabel,
                                                testTag = "combine_member_source_badge_${list.id}"
                                            )
                                        }
                                        Text(
                                            text = "${list.itemCount} ${if (list.itemCount == 1) "title" else "titles"}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Text(
                        text = "2. Save As",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    OutlinedTextField(
                        value = saveAsName,
                        onValueChange = { saveAsName = it.take(MAX_WATCHLIST_NAME_LENGTH) },
                        singleLine = true,
                        label = { Text("Save As (Combined Watchlist Name)") },
                        placeholder = { Text("e.g., Weekend Watchlist") },
                        supportingText = {
                            Text(
                                text = "${saveAsName.length}/$MAX_WATCHLIST_NAME_LENGTH characters max",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("combine_save_as_input")
                    )

                    Text(
                        text = "3. Default Target Source List (One-Way Sync)",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Direct additions or removals inside this COMBINED list propagate ONLY to the default source list below. Read-only / Trakt sources are guarded against unintended writes.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (selectedLists.isEmpty()) {
                        Text(
                            text = "Select 2 or more watchlists above to choose a default source list.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            selectedLists.forEach { member ->
                                val isDefault = member.id == effectiveDefaultSourceId
                                val isGuardedReadOnly = com.example.ember.CombinedWatchlistEngine.isGuardedReadOnlySource(
                                    watchlistId = member.id,
                                    summary = member
                                )
                                val sourceBadgeLabel = com.example.ember.CombinedWatchlistEngine.formatSourceOriginBadge(
                                    source = member.source,
                                    isVseeBoxList = member.isVseeBoxList,
                                    watchlistId = member.id
                                )
                                Surface(
                                    onClick = { defaultSourceId = member.id },
                                    color = if (isDefault) {
                                        MaterialTheme.colorScheme.secondary.copy(alpha = 0.22f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(
                                        width = 1.dp,
                                        color = if (isDefault) {
                                            MaterialTheme.colorScheme.secondary
                                        } else {
                                            MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                                        }
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .tvSelectionOutline(shape = RoundedCornerShape(10.dp), focusScale = 1.0f)
                                        .testTag("combine_default_source_${member.id}")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        RadioButton(
                                            selected = isDefault,
                                            onClick = null
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = member.cleanName,
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = if (isDefault) FontWeight.Bold else FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (isGuardedReadOnly) {
                                                Text(
                                                    text = "Read-only / Trakt guarded source",
                                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                                    color = Color(0xFFF59E0B),
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                        CombineSourceOriginBadgePill(
                                            label = sourceBadgeLabel,
                                            testTag = "combine_default_source_badge_${member.id}"
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 4. Add to Home Screen? option
                    Surface(
                        onClick = { addToHomeScreen = !addToHomeScreen },
                        color = if (addToHomeScreen) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                        },
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (addToHomeScreen) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                            } else {
                                MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .tvSelectionOutline(shape = RoundedCornerShape(10.dp), focusScale = 1.0f)
                            .testTag("combine_add_to_home_toggle")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Checkbox(
                                checked = addToHomeScreen,
                                onCheckedChange = null
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Add to Home Screen?",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Pin this combined watchlist as a Home screen rail",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val orderedMemberIds = selectedLists.map { it.id }
                    onSave(
                        editingTarget?.id,
                        saveAsName.trim().take(MAX_WATCHLIST_NAME_LENGTH),
                        orderedMemberIds,
                        effectiveDefaultSourceId,
                        addToHomeScreen
                    )
                },
                enabled = canSave,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .heightIn(min = 40.dp)
                    .tvSelectionOutline(shape = RoundedCornerShape(20.dp), focusScale = 1.0f)
                    .testTag("combine_save_button")
            ) {
                Text(if (editingTarget != null) "Save Changes" else "Save As Combined List")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .heightIn(min = 40.dp)
                    .tvSelectionOutline(shape = RoundedCornerShape(20.dp), focusScale = 1.0f)
                    .testTag("combine_cancel_button")
            ) {
                Text("Cancel")
            }
        },
        modifier = Modifier.testTag("combine_watchlists_dialog")
    )
}

@Composable
private fun CombineSourceOriginBadgePill(
    label: String,
    testTag: String
) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier
                .padding(horizontal = 6.dp, vertical = 2.dp)
                .testTag(testTag)
        )
    }
}

@Composable
private fun ManageListsOverviewTab(
    lists: List<UnifiedWatchlistSummary>,
    onExportQuick: (UnifiedWatchlistSummary, String) -> Unit,
    onEditCombined: (UnifiedWatchlistSummary) -> Unit,
    onRequestDelete: (UnifiedWatchlistSummary) -> Unit,
    onJumpToAdd: () -> Unit,
    onJumpToImport: () -> Unit
) {
    if (lists.isEmpty()) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "No watchlists yet",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Create a new watchlist or import existing lists from Trakt, IMDb, Letterboxd, Watch on vSeeBox, or CSV/JSON.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onJumpToAdd,
                        modifier = Modifier
                            .heightIn(min = 42.dp)
                            .tvSelectionOutline(shape = RoundedCornerShape(20.dp))
                    ) {
                        Text("Add New List")
                    }
                    OutlinedButton(
                        onClick = onJumpToImport,
                        modifier = Modifier
                            .heightIn(min = 42.dp)
                            .tvSelectionOutline(shape = RoundedCornerShape(20.dp))
                    ) {
                        Text("Import Watchlists")
                    }
                }
            }
        }
        return
    }

    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val originGroups = remember(lists, primaryColor, secondaryColor) {
        groupManageListsByOrigin(
            lists = lists,
            primaryColor = primaryColor,
            secondaryColor = secondaryColor
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("manage_lists_list_column"),
        contentPadding = PaddingValues(bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        originGroups.forEach { group ->
            item(key = "group_header_${group.key}") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 2.dp, start = 2.dp)
                        .testTag("manage_lists_group_header_${group.key}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = group.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Surface(
                        color = group.accentColor.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = "${group.lists.size}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = group.accentColor,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            items(group.lists, key = { it.id }) { list ->
                val originMeta = remember(list.id, list.source, list.isVseeBoxList, list.isCombined, primaryColor, secondaryColor) {
                    resolveManageListOriginMeta(list, primaryColor, secondaryColor)
                }
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.78f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("manage_list_row_${list.id}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                            .focusGroup(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            // Origin pill rendered directly ABOVE list name (matching Configure Lists styling)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Surface(
                                    color = originMeta.accentColor.copy(alpha = 0.18f),
                                    shape = RoundedCornerShape(6.dp),
                                    modifier = Modifier.testTag("manage_list_origin_pill_${list.id}")
                                ) {
                                    Text(
                                        text = originMeta.pillLabel,
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                        fontWeight = FontWeight.Bold,
                                        color = originMeta.accentColor,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                                if (list.isCombined) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                                        shape = RoundedCornerShape(6.dp),
                                        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)),
                                        modifier = Modifier.testTag("manage_list_combined_badge_${list.id}")
                                    ) {
                                        Text(
                                            text = "COMBINED • ${list.memberListIds.size} LISTS",
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                            fontWeight = FontWeight.ExtraBold,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            Text(
                                text = list.cleanName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val defaultSourceName = if (list.isCombined && !list.defaultSourceListId.isNullOrBlank()) {
                                lists.firstOrNull { it.id == list.defaultSourceListId }?.cleanName
                            } else null
                            val provenanceText = if (list.isCombined) {
                                com.example.ember.CombinedWatchlistEngine.formatProvenanceLabel(
                                    memberListIds = list.memberListIds,
                                    namesById = lists.associate { it.id to it.cleanName }
                                )
                            } else {
                                null
                            }
                            Text(
                                text = buildString {
                                    append("${list.itemCount} ${if (list.itemCount == 1) "title" else "titles"}")
                                    if (!provenanceText.isNullOrBlank()) {
                                        append(" • $provenanceText")
                                    }
                                    if (!defaultSourceName.isNullOrBlank()) {
                                        append(" • Default target: $defaultSourceName")
                                    }
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("manage_list_provenance_${list.id}")
                            )
                        }

                        if (list.isCombined) {
                            OutlinedButton(
                                onClick = { onEditCombined(list) },
                                shape = RoundedCornerShape(18.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier
                                    .heightIn(min = 36.dp)
                                    .tvSelectionOutline(shape = RoundedCornerShape(18.dp))
                                    .testTag("manage_list_edit_${list.id}")
                            ) {
                                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Edit", style = MaterialTheme.typography.labelSmall)
                            }
                        }

                        OutlinedButton(
                            onClick = { onExportQuick(list, "json") },
                            shape = RoundedCornerShape(18.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier
                                .heightIn(min = 36.dp)
                                .tvSelectionOutline(shape = RoundedCornerShape(18.dp))
                                .testTag("manage_list_export_json_${list.id}")
                        ) {
                            Text("Export JSON", style = MaterialTheme.typography.labelSmall)
                        }

                        OutlinedButton(
                            onClick = { onExportQuick(list, "csv") },
                            shape = RoundedCornerShape(18.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier
                                .heightIn(min = 36.dp)
                                .tvSelectionOutline(shape = RoundedCornerShape(18.dp))
                                .testTag("manage_list_export_csv_${list.id}")
                        ) {
                            Text("Export CSV", style = MaterialTheme.typography.labelSmall)
                        }

                        if (list.isDeletable) {
                            OutlinedButton(
                                onClick = { onRequestDelete(list) },
                                shape = RoundedCornerShape(18.dp),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error
                                ),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.65f)),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier
                                    .heightIn(min = 36.dp)
                                    .tvSelectionOutline(shape = RoundedCornerShape(18.dp))
                                    .testTag("manage_list_delete_${list.id}")
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Delete", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ManageListsAddTab(
    newListName: String,
    onNameChange: (String) -> Unit,
    isCloudSignedIn: Boolean,
    isTraktConnected: Boolean,
    onCreate: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("manage_lists_add_section")
    ) {
        Column(
            modifier = Modifier
                .padding(18.dp)
                .focusGroup(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Create a New Watchlist",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            val syncTargets = buildList {
                add("Local Room Database")
                if (isCloudSignedIn) add("Cloud Firestore")
                if (isTraktConnected) add("Trakt.tv Personal Lists")
            }.joinToString(" • ")
            Text(
                text = "Automatically saved to: $syncTargets",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedTextField(
                value = newListName,
                onValueChange = { onNameChange(it.take(MAX_WATCHLIST_NAME_LENGTH)) },
                singleLine = true,
                label = { Text("Watchlist Name") },
                placeholder = { Text("e.g., Weekend Thrillers") },
                supportingText = {
                    Text(
                        text = "${newListName.length}/$MAX_WATCHLIST_NAME_LENGTH characters max",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("manage_lists_new_name_counter")
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .tvSelectionOutline(shape = RoundedCornerShape(8.dp))
                    .testTag("manage_lists_new_name_input")
            )
            Button(
                onClick = onCreate,
                enabled = newListName.trim().isNotEmpty(),
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .tvSelectionOutline(shape = RoundedCornerShape(22.dp))
                    .testTag("manage_lists_create_button")
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Create Watchlist")
            }
        }
    }
}

@Composable
private fun ManageListsImportTab(
    state: EmberUiState,
    unifiedLists: List<UnifiedWatchlistSummary>,
    selectedSource: WatchlistImportSource,
    onSelectSource: (WatchlistImportSource) -> Unit,
    rawPasteText: String,
    onRawPasteChange: (String) -> Unit,
    suggestedListName: String,
    onSuggestedListNameChange: (String) -> Unit,
    importIntoExisting: Boolean,
    onImportIntoExistingChange: (Boolean) -> Unit,
    selectedTargetWatchlistId: String?,
    onSelectTargetWatchlistId: (String) -> Unit,
    newImportListName: String,
    onNewImportListNameChange: (String) -> Unit,
    onPreviewTrakt: (String?) -> Unit,
    onPreviewVseeBox: () -> Unit,
    onPreviewRawText: (WatchlistImportSource, String, String) -> Unit,
    onCommitImport: (targetWatchlistId: String?, newListName: String?, showOnHome: Boolean) -> Unit,
    onClearPreview: () -> Unit,
    onImportFromGoogleDrive: () -> Unit = {}
) {
    val server = state.importServerState
    val qrBitmap = remember(server.url) {
        if (server.isRunning && server.url.isNotBlank()) {
            QrCodeGenerator.generateQrBitmap(server.url, sizePx = 280)
        } else null
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .testTag("manage_lists_import_section"),
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Left column: Source selector + Google Drive Import + Preview / Destination
        Column(
            modifier = Modifier
                .weight(1.25f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "1. Choose Import Source",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                OutlinedButton(
                    onClick = onImportFromGoogleDrive,
                    enabled = !state.isImportLoading && !state.isGoogleDriveBusy,
                    shape = RoundedCornerShape(18.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                        .heightIn(min = 36.dp)
                        .tvSelectionOutline(shape = RoundedCornerShape(18.dp))
                        .testTag("import_google_drive_button")
                ) {
                    Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (state.isGoogleDriveBusy) "Checking Drive…" else "Import from Google Drive",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
            if (!state.googleDriveStatusMessage.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("import_google_drive_status")
                ) {
                    Text(
                        text = state.googleDriveStatusMessage,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.focusGroup()
            ) {
                items(WatchlistImportSource.entries, key = { it.name }) { source ->
                    FilterChip(
                        selected = selectedSource == source,
                        onClick = { onSelectSource(source) },
                        shape = RoundedCornerShape(8.dp),
                        label = { Text(source.label, style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier
                            .heightIn(min = 34.dp)
                            .tvSelectionOutline(shape = RoundedCornerShape(8.dp))
                            .testTag("import_source_${source.name.lowercase()}")
                    )
                }
            }

            if (state.importError != null) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = state.importError,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            if (state.importSuccessMessage != null) {
                Surface(
                    color = Color(0xFF14532D),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color(0xFF86EFAC))
                        Text(
                            text = state.importSuccessMessage,
                            color = Color.White,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            val preview = state.importPreview
            if (preview != null) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("import_preview_card")
                ) {
                    Column(
                        modifier = Modifier
                            .padding(14.dp)
                            .focusGroup(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "2. Choose Destination (${preview.uniqueItems.size} unique titles)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = !importIntoExisting,
                                onClick = { onImportIntoExistingChange(false) },
                                label = { Text("Create New Watchlist", style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier
                                    .heightIn(min = 34.dp)
                                    .tvSelectionOutline(shape = RoundedCornerShape(8.dp))
                                    .testTag("import_dest_new")
                            )
                            if (unifiedLists.isNotEmpty()) {
                                FilterChip(
                                    selected = importIntoExisting,
                                    onClick = { onImportIntoExistingChange(true) },
                                    label = { Text("Add to Existing Watchlist", style = MaterialTheme.typography.labelSmall) },
                                    modifier = Modifier
                                        .heightIn(min = 34.dp)
                                        .tvSelectionOutline(shape = RoundedCornerShape(8.dp))
                                        .testTag("import_dest_existing")
                                )
                            }
                        }

                        if (!importIntoExisting) {
                            OutlinedTextField(
                                value = newImportListName,
                                onValueChange = { onNewImportListNameChange(it.take(MAX_WATCHLIST_NAME_LENGTH)) },
                                singleLine = true,
                                label = { Text("New Watchlist Name") },
                                supportingText = {
                                    Text(
                                        text = "${newImportListName.length}/$MAX_WATCHLIST_NAME_LENGTH characters max",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .tvSelectionOutline(shape = RoundedCornerShape(8.dp))
                                    .testTag("import_new_list_name_input")
                            )
                        } else {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(unifiedLists, key = { it.id }) { wl ->
                                    FilterChip(
                                        selected = selectedTargetWatchlistId == wl.id,
                                        onClick = { onSelectTargetWatchlistId(wl.id) },
                                        label = {
                                            Text(
                                                "${wl.cleanName} (${wl.itemCount})",
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        },
                                        modifier = Modifier
                                            .heightIn(min = 34.dp)
                                            .tvSelectionOutline(shape = RoundedCornerShape(8.dp))
                                            .testTag("import_target_list_${wl.id}")
                                    )
                                }
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = {
                                    onCommitImport(
                                        if (importIntoExisting) selectedTargetWatchlistId else null,
                                        if (importIntoExisting) null else newImportListName.trim().ifBlank { preview.suggestedListName }.take(MAX_WATCHLIST_NAME_LENGTH),
                                        true
                                    )
                                },
                                enabled = !state.isImportLoading,
                                modifier = Modifier
                                    .heightIn(min = 42.dp)
                                    .tvSelectionOutline(shape = RoundedCornerShape(20.dp))
                                    .testTag("import_confirm_commit_button")
                            ) {
                                Text("Confirm Import")
                            }
                            OutlinedButton(
                                onClick = onClearPreview,
                                modifier = Modifier
                                    .heightIn(min = 42.dp)
                                    .tvSelectionOutline(shape = RoundedCornerShape(20.dp))
                            ) {
                                Text("Cancel")
                            }
                        }
                    }
                }
            } else {
                when (selectedSource) {
                    WatchlistImportSource.TRAKT -> {
                        Button(
                            onClick = { onPreviewTrakt(null) },
                            enabled = state.isTraktActive && !state.isImportLoading,
                            modifier = Modifier
                                .heightIn(min = 42.dp)
                                .tvSelectionOutline(shape = RoundedCornerShape(20.dp))
                                .testTag("import_fetch_trakt_button")
                        ) {
                            Text(if (state.isTraktActive) "Preview Trakt Watchlist" else "Enable Trakt in Settings First")
                        }
                    }

                    WatchlistImportSource.VSEEBOX -> {
                        Button(
                            onClick = onPreviewVseeBox,
                            enabled = !state.isImportLoading,
                            modifier = Modifier
                                .heightIn(min = 42.dp)
                                .tvSelectionOutline(shape = RoundedCornerShape(20.dp))
                                .testTag("import_fetch_vseebox_button")
                        ) {
                            Text("Preview Watch on vSeeBox Lists")
                        }
                    }

                    else -> {
                        OutlinedTextField(
                            value = suggestedListName,
                            onValueChange = { onSuggestedListNameChange(it.take(MAX_WATCHLIST_NAME_LENGTH)) },
                            singleLine = true,
                            label = { Text("List Name (optional)") },
                            supportingText = {
                                Text(
                                    text = "${suggestedListName.length}/$MAX_WATCHLIST_NAME_LENGTH characters max",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .tvSelectionOutline(shape = RoundedCornerShape(8.dp))
                        )
                        OutlinedTextField(
                            value = rawPasteText,
                            onValueChange = onRawPasteChange,
                            minLines = 3,
                            maxLines = 5,
                            label = { Text("Paste CSV / JSON or upload via QR on the right") },
                            modifier = Modifier
                                .fillMaxWidth()
                                .tvSelectionOutline(shape = RoundedCornerShape(8.dp))
                                .testTag("import_raw_paste_input")
                        )
                        Button(
                            onClick = { onPreviewRawText(selectedSource, rawPasteText, suggestedListName) },
                            enabled = rawPasteText.isNotBlank() && !state.isImportLoading,
                            modifier = Modifier
                                .heightIn(min = 42.dp)
                                .tvSelectionOutline(shape = RoundedCornerShape(20.dp))
                                .testTag("import_parse_raw_button")
                        ) {
                            Text("Preview Pasted Data")
                        }
                    }
                }
            }

            if (state.isImportLoading) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text("Parsing & resolving TMDB IDs…", style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        // Right column: Local Wi-Fi QR/HTTP Port 8080 Phone Uploader
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
            modifier = Modifier
                .weight(0.75f)
                .fillMaxHeight()
                .testTag("import_qr_server_card")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Default.QrCode2, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = "Phone Wi-Fi Uploader",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
                if (server.isRunning && qrBitmap != null) {
                    Image(
                        bitmap = qrBitmap.asImageBitmap(),
                        contentDescription = "QR code to upload watchlist from phone",
                        modifier = Modifier
                            .size(150.dp)
                            .background(Color.White, RoundedCornerShape(8.dp))
                            .padding(6.dp)
                    )
                    Text(
                        text = server.url,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = "PIN: ${server.pin}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier
                                .padding(horizontal = 12.dp, vertical = 4.dp)
                                .testTag("import_server_pin")
                        )
                    }
                } else {
                    Text(
                        text = server.errorMessage ?: "Starting local port 8080 server…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = "Scan on your phone (same Wi-Fi) to upload IMDb CSV, Letterboxd CSV, or JSON/CSV.",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ManageListsExportTab(
    state: EmberUiState,
    unifiedLists: List<UnifiedWatchlistSummary>,
    selectedListId: String?,
    onSelectListId: (String) -> Unit,
    selectedFormat: String,
    onSelectFormat: (String) -> Unit,
    onExport: (String, String) -> Unit,
    onExportToGoogleDrive: (String, String) -> Unit = onExport
) {
    val downloadUrl = state.activeExportDownloadUrl
    val exportQrBitmap = remember(downloadUrl) {
        if (!downloadUrl.isNullOrBlank()) {
            QrCodeGenerator.generateQrBitmap(downloadUrl, sizePx = 280)
        } else null
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .testTag("manage_lists_export_section"),
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(
            modifier = Modifier
                .weight(1.2f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "1. Select Watchlist to Export",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            if (unifiedLists.isEmpty()) {
                Text(
                    text = "No watchlists available to export yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.focusGroup()
                ) {
                    items(unifiedLists, key = { it.id }) { wl ->
                        FilterChip(
                            selected = selectedListId == wl.id,
                            onClick = { onSelectListId(wl.id) },
                            shape = RoundedCornerShape(8.dp),
                            label = {
                                Text(
                                    "${wl.cleanName} (${wl.itemCount})",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            },
                            modifier = Modifier
                                .heightIn(min = 34.dp)
                                .tvSelectionOutline(shape = RoundedCornerShape(8.dp))
                                .testTag("export_select_list_${wl.id}")
                        )
                    }
                }
            }

            Text(
                text = "2. Choose Export Format",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.focusGroup()
            ) {
                FilterChip(
                    selected = selectedFormat == "json",
                    onClick = { onSelectFormat("json") },
                    shape = RoundedCornerShape(8.dp),
                    label = { Text("JSON (.json)", style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier
                        .heightIn(min = 34.dp)
                        .tvSelectionOutline(shape = RoundedCornerShape(8.dp))
                        .testTag("export_format_json")
                )
                FilterChip(
                    selected = selectedFormat == "csv",
                    onClick = { onSelectFormat("csv") },
                    shape = RoundedCornerShape(8.dp),
                    label = { Text("CSV (.csv)", style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier
                        .heightIn(min = 34.dp)
                        .tvSelectionOutline(shape = RoundedCornerShape(8.dp))
                        .testTag("export_format_csv")
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.focusGroup()
            ) {
                Button(
                    onClick = {
                        val id = selectedListId ?: return@Button
                        onExport(id, selectedFormat)
                    },
                    enabled = !selectedListId.isNullOrBlank() && !state.isExportingWatchlist,
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .tvSelectionOutline(shape = RoundedCornerShape(22.dp))
                        .testTag("manage_lists_export_trigger")
                ) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Export to Device & QR")
                }

                OutlinedButton(
                    onClick = {
                        val id = selectedListId ?: return@OutlinedButton
                        onExportToGoogleDrive(id, selectedFormat)
                    },
                    enabled = !selectedListId.isNullOrBlank() && !state.isExportingWatchlist && !state.isGoogleDriveBusy,
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .tvSelectionOutline(shape = RoundedCornerShape(22.dp))
                        .testTag("export_google_drive_button")
                ) {
                    Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (state.isGoogleDriveBusy) "Uploading…" else "Export to Google Drive")
                }
            }

            if (!state.googleDriveStatusMessage.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("export_google_drive_status")
                ) {
                    Text(
                        text = state.googleDriveStatusMessage,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            if (state.activeExportError != null) {
                Text(
                    text = state.activeExportError,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            if (!state.activeExportFileName.isNullOrBlank()) {
                Surface(
                    color = Color(0xFF14532D).copy(alpha = 0.85f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("export_success_banner")
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Export Ready: ${state.activeExportFileName}",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        if (!state.activeExportSavedPath.isNullOrBlank()) {
                            Text(
                                text = "Saved to device: ${state.activeExportSavedPath}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFDCFCE7)
                            )
                        }
                    }
                }
            }
        }

        // Right column: QR code for instant phone download via LocalImportHttpServer /export
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
            modifier = Modifier
                .weight(0.8f)
                .fillMaxHeight()
                .testTag("export_qr_download_card")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Default.QrCode2, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = "Phone QR Download",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
                if (exportQrBitmap != null && !downloadUrl.isNullOrBlank()) {
                    Image(
                        bitmap = exportQrBitmap.asImageBitmap(),
                        contentDescription = "QR code to download exported watchlist",
                        modifier = Modifier
                            .size(150.dp)
                            .background(Color.White, RoundedCornerShape(8.dp))
                            .padding(6.dp)
                    )
                    Text(
                        text = downloadUrl,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                } else {
                    Text(
                        text = "Click \"Export to Device & QR Download\" to save your watchlist and generate a direct phone download QR code.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
