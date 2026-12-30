package com.example.ui.screens

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SportsScore
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import com.example.ui.components.TvClickOnlyOutlinedTextField as OutlinedTextField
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.LiveSlot
import com.example.ui.components.attachMainPaneEntryFocus
import com.example.ui.components.safeRequestFocusAfterFrame
import com.example.ui.components.tvFocusBorderOverlay
import com.example.ui.components.tvSelectionOutline
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

private data class LiveCategoryOption(val key: String, val label: String)

private val LIVE_CATEGORIES = listOf(
    LiveCategoryOption("all", "All Channels"),
    LiveCategoryOption("starred", "Starred"),
    LiveCategoryOption("sports", "Sports"),
    LiveCategoryOption("news", "News"),
    LiveCategoryOption("entertainment", "Entertainment"),
    LiveCategoryOption("movies", "Movies"),
    LiveCategoryOption("kids", "Kids"),
    LiveCategoryOption("local", "Local"),
    LiveCategoryOption("latino", "Latino"),
    LiveCategoryOption("music", "Music")
)

@Composable
fun LiveTvScreen(
    slots: List<LiveSlot>,
    isLoading: Boolean,
    errorMessage: String?,
    selectedCategory: String,
    searchQuery: String,
    starredSlugs: Set<String>,
    isAutopilotEnabled: Boolean,
    onSelectCategory: (String) -> Unit,
    onQueryChange: (String) -> Unit,
    onRefresh: () -> Unit,
    onToggleStar: (String, String) -> Unit,
    onTuneChannel: (LiveSlot) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    LaunchedEffect(Unit) {
        if (slots.isEmpty() && !isLoading) {
            onRefresh()
        }
    }

    val keyboardController = LocalSoftwareKeyboardController.current
    var isSearchEditing by remember { mutableStateOf(false) }
    val searchFocusRequester = remember { FocusRequester() }

    val voiceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
            if (!spoken.isNullOrBlank()) {
                onQueryChange(spoken)
                onShowMessage("Live TV search: \"$spoken\"")
            }
        }
    }

    LaunchedEffect(isSearchEditing) {
        if (isSearchEditing) {
            searchFocusRequester.safeRequestFocusAfterFrame()
            keyboardController?.show()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 14.dp)
            .testTag("live_tv_screen"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header + Search + Voice + Refresh (clipped clear of persistent top-right clock pill)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(end = com.example.ember.ui.GlobalClockHeaderClearanceEnd)
                .clipToBounds()
                .focusGroup(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Default.LiveTv,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp)
            )
            Column(modifier = Modifier.weight(1f, fill = false)) {
                Text(
                    text = "Live TV Guide",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (isAutopilotEnabled) {
                        "Auto-tune active • Select any channel to switch directly"
                    } else {
                        "Select a channel to launch Heat Live / Live Ultra"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.weight(1f))

            if (isSearchEditing) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onQueryChange,
                    placeholder = { Text("Channel, number, or game…") },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                if (searchQuery.isNotEmpty()) {
                                    onQueryChange("")
                                } else {
                                    isSearchEditing = false
                                    keyboardController?.hide()
                                }
                            },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Default.Clear, contentDescription = "Clear Live TV search")
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            isSearchEditing = false
                            keyboardController?.hide()
                        }
                    ),
                    modifier = Modifier
                        .width(280.dp)
                        .attachMainPaneEntryFocus()
                        .focusRequester(searchFocusRequester)
                        .onFocusChanged { if (!it.hasFocus) isSearchEditing = false }
                        .onPreviewKeyEvent { ev ->
                            if (ev.type == KeyEventType.KeyDown && ev.key == Key.Back) {
                                isSearchEditing = false
                                keyboardController?.hide()
                                true
                            } else false
                        }
                        .tvSelectionOutline(shape = RoundedCornerShape(10.dp))
                        .testTag("live_search_input")
                )
            } else {
                val searchInteraction = remember { MutableInteractionSource() }
                val searchFocused by searchInteraction.collectIsFocusedAsState()
                Surface(
                    onClick = { isSearchEditing = true },
                    interactionSource = searchInteraction,
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .width(240.dp)
                        .heightIn(min = 48.dp)
                        .attachMainPaneEntryFocus()
                        .tvFocusBorderOverlay(focused = searchFocused, shape = RoundedCornerShape(12.dp))
                        .testTag("live_search_trigger")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = "Search Live TV",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = searchQuery.ifBlank { "Search channels or sports…" },
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (searchQuery.isBlank()) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            IconButton(
                onClick = {
                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        putExtra(RecognizerIntent.EXTRA_PROMPT, "Say a channel name, network, or team")
                    }
                    try {
                        voiceLauncher.launch(intent)
                    } catch (_: ActivityNotFoundException) {
                        onShowMessage("Voice search is not available on this device")
                    }
                },
                modifier = Modifier
                    .size(48.dp)
                    .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                    .testTag("live_voice_search_button")
            ) {
                Icon(Icons.Default.Mic, contentDescription = "Voice search Live TV")
            }

            IconButton(
                onClick = onRefresh,
                modifier = Modifier
                    .size(48.dp)
                    .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                    .testTag("live_refresh_button")
            ) {
                Icon(Icons.Default.Refresh, contentDescription = "Refresh Live TV guide")
            }
        }

        // Category filter chips
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .focusGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 2.dp)
        ) {
            items(LIVE_CATEGORIES, key = { it.key }) { cat ->
                val selected = selectedCategory == cat.key
                val label = if (cat.key == "starred" && starredSlugs.isNotEmpty()) {
                    "${cat.label} (${starredSlugs.size})"
                } else {
                    cat.label
                }
                FilterChip(
                    selected = selected,
                    onClick = { onSelectCategory(cat.key) },
                    label = { Text(label) },
                    leadingIcon = if (cat.key == "starred") {
                        {
                            Icon(
                                imageVector = Icons.Filled.Star,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    } else null,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .tvSelectionOutline(selected = selected, shape = RoundedCornerShape(10.dp))
                        .testTag("live_cat_${cat.key}")
                )
            }
        }

        if (isLoading) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
            )
        }

        if (errorMessage != null && slots.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = onRefresh,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                    ) {
                        Text("Retry")
                    }
                }
            }
        } else if (!isLoading && slots.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (selectedCategory == "starred") {
                        "No starred channels yet. Long-press OK or tap the star on any channel to pin it here."
                    } else {
                        "No live channels matched this filter."
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 300.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                itemsIndexed(slots, key = { idx, slot -> "${slot.channel.app}_${slot.channel.slug}_$idx" }) { _, slot ->
                    LiveChannelCard(
                        slot = slot,
                        isStarred = slot.channel.slug in starredSlugs,
                        onTune = { onTuneChannel(slot) },
                        onToggleStar = { onToggleStar(slot.channel.slug, slot.channel.name) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LiveChannelCard(
    slot: LiveSlot,
    isStarred: Boolean,
    onTune: () -> Unit,
    onToggleStar: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val ch = slot.channel
    val appBadge = when (ch.app) {
        "liveultraplus" -> "Live Ultra+"
        "liveultra" -> "Live Ultra"
        else -> "Heat Live"
    }

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .tvFocusBorderOverlay(focused = isFocused, shape = RoundedCornerShape(14.dp))
            .combinedClickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onTune,
                onLongClick = onToggleStar
            )
            .testTag("live_channel_${ch.slug}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ch.number?.let { num ->
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = "CH $num",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = ch.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val meta = listOfNotNull(
                        appBadge,
                        ch.callSign?.takeIf { it.isNotBlank() },
                        ch.market?.takeIf { it.isNotBlank() }
                    ).joinToString(" • ")
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = onToggleStar,
                    modifier = Modifier
                        .size(48.dp)
                        .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                        .testTag("live_star_${ch.slug}")
                ) {
                    Icon(
                        imageVector = if (isStarred) Icons.Filled.Star else Icons.Outlined.StarBorder,
                        contentDescription = if (isStarred) "Unstar ${ch.name}" else "Star ${ch.name}",
                        tint = if (isStarred) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // On Now
            slot.onNow?.let { nowProg ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.7f))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (nowProg.sports) {
                        Icon(
                            imageVector = Icons.Default.SportsScore,
                            contentDescription = "Live sports",
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "ON NOW • ${formatLiveTimeRange(nowProg.start, nowProg.end)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = nowProg.title,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            } ?: Text(
                text = "Live stream available",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Up Next
            slot.next?.let { nextProg ->
                Text(
                    text = "Next (${formatLiveStartTime(nextProg.start)}): ${nextProg.title}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private fun formatLiveStartTime(isoUtc: String): String {
    if (isoUtc.isBlank()) return ""
    return try {
        val parser = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val date = parser.parse(isoUtc) ?: return ""
        SimpleDateFormat("h:mm a", Locale.getDefault()).format(date)
    } catch (_: Exception) {
        ""
    }
}

private fun formatLiveTimeRange(startIso: String, endIso: String): String {
    val s = formatLiveStartTime(startIso)
    val e = formatLiveStartTime(endIso)
    return when {
        s.isNotBlank() && e.isNotBlank() -> "$s – $e"
        s.isNotBlank() -> s
        else -> "Live"
    }
}
