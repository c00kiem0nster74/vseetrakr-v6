package com.example.ember.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.diagnostics.ErrorLogStore
import com.example.ui.StyleKitIcon
import com.example.ui.StyleKitIconToken
import com.example.ui.components.safeRequestFocusAfterFrame
import com.example.ui.components.tvSelectionOutline
import kotlinx.coroutines.launch

/**
 * Dedicated Advanced Settings sub-page presenting the bounded plain-text Error Log
 * with 1-click clipboard copy, clear log action, and automatic 7-day unviewed retention timer.
 */
@Composable
internal fun SettingsErrorLogSubPage(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val backFocusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        backFocusRequester.safeRequestFocusAfterFrame()
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 18.dp)
            .testTag(SettingsSubPage.ERROR_LOG.testTag),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(bottom = 28.dp)
    ) {
        item(key = "error_log_header") {
            SettingsSubPageHeader(
                title = SettingsSubPage.ERROR_LOG.title,
                subtitle = SettingsSubPage.ERROR_LOG.subtitle,
                onBack = onBack,
                backFocusRequester = backFocusRequester
            )
        }
        item(key = "error_log_card") {
            AdvancedErrorLogCard(
                maxTextBoxHeightDp = 360,
                modifier = Modifier.testTag("settings_error_log_card")
            )
        }
    }
}

/**
 * Plain-text Error Log panel rendered under Advanced Settings.
 * - Resets the 7-day unviewed auto-clear timer whenever opened.
 * - Formats log text off the main thread via [ErrorLogStore.buildPlainTextLog].
 * - Provides 1-click Copy (with Toast confirmation) and Clear Log buttons with 48.dp TV targets.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AdvancedErrorLogCard(
    modifier: Modifier = Modifier,
    maxTextBoxHeightDp: Int = 240
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val errorEntries by ErrorLogStore.entriesFlow.collectAsStateWithLifecycle()
    var plainTextLog by remember { mutableStateOf("") }
    var autoClearedNotice by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        autoClearedNotice = ErrorLogStore.onViewerOpened(context)
    }

    LaunchedEffect(errorEntries) {
        plainTextLog = ErrorLogStore.buildPlainTextLog(errorEntries)
    }

    val approxKb = ((ErrorLogStore.approxByteSize() + 1023) / 1024).coerceAtLeast(0)

    SettingsCard(
        title = "Error Log",
        modifier = modifier
    ) {
        Text(
            text = "Captures runtime, API, sync, and parsing errors in plain text. " +
                "Capped at ${ErrorLogStore.MAX_ENTRIES} entries (~256 KB) and auto-clears if unviewed for ${ErrorLogStore.AUTO_CLEAR_DAYS} days.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${errorEntries.size} / ${ErrorLogStore.MAX_ENTRIES} entries (~$approxKb KB)",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("settings_error_log_stats")
            )
            if (autoClearedNotice) {
                Text(
                    text = "Stale log auto-cleared (>7 days unviewed)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.testTag("settings_error_log_autoclear_notice")
                )
            }
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = {
                    coroutineScope.launch {
                        val payload = if (plainTextLog.isNotEmpty() || errorEntries.isEmpty()) {
                            plainTextLog
                        } else {
                            ErrorLogStore.buildPlainTextLog(errorEntries)
                        }
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        clipboard?.setPrimaryClip(
                            ClipData.newPlainText(
                                "vSeeTrakr Error Log",
                                payload.ifBlank { "No errors logged." }
                            )
                        )
                        runCatching {
                            Toast.makeText(
                                context,
                                if (payload.isBlank()) "No errors to copy (copied status)" else "Error log copied to clipboard",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .tvSelectionOutline(shape = RoundedCornerShape(12.dp), focusScale = 1.0f)
                    .testTag("settings_error_log_copy_button")
            ) {
                StyleKitIcon(
                    token = StyleKitIconToken.CONTENT_COPY,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text("Copy Log")
            }

            OutlinedButton(
                onClick = {
                    ErrorLogStore.clear()
                    plainTextLog = ""
                    autoClearedNotice = false
                    runCatching {
                        Toast.makeText(context, "Error log cleared", Toast.LENGTH_SHORT).show()
                    }
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .tvSelectionOutline(shape = RoundedCornerShape(12.dp), focusScale = 1.0f)
                    .testTag("settings_error_log_clear_button")
            ) {
                StyleKitIcon(
                    token = StyleKitIconToken.DELETE,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text("Clear Log")
            }
        }

        Surface(
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 96.dp, max = maxTextBoxHeightDp.dp)
        ) {
            val scrollState = rememberScrollState()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(scrollState)
                    .padding(12.dp)
            ) {
                Text(
                    text = plainTextLog.ifBlank { "No errors logged." },
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = if (plainTextLog.isBlank()) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    modifier = Modifier.testTag("settings_error_log_text")
                )
            }
        }
    }
}
