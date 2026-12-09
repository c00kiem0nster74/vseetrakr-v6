package com.example.ember.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.BookmarkAdded
import androidx.compose.material.icons.filled.BookmarkRemove
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ember.EmberCard
import com.example.ember.UnifiedWatchlistSummary
import com.example.ui.components.tvFocusBorderOverlay
import com.example.ui.components.tvSelectionOutline

private const val GLOBAL_OK_LONG_PRESS_THRESHOLD_MS = 450L

/**
 * Attaches Android TV D-pad OK/Enter long-press detection (`repeatCount >= 2` or hold >= 450ms)
 * to any focusable media item so users can add shows or movies to a watchlist from any screen.
 */
fun Modifier.tvLongPressOk(
    enabled: Boolean = true,
    onLongPress: (() -> Unit)?
): Modifier = if (!enabled || onLongPress == null) {
    this
} else {
    composed {
        var okDownAtMs by remember { mutableLongStateOf(0L) }
        var longPressHandled by remember { mutableStateOf(false) }

        this.onPreviewKeyEvent { keyEvent ->
            val isOk = keyEvent.key == Key.DirectionCenter ||
                keyEvent.key == Key.Enter ||
                keyEvent.key == Key.NumPadEnter
            if (!isOk) return@onPreviewKeyEvent false

            when (keyEvent.type) {
                KeyEventType.KeyDown -> {
                    val repeat = keyEvent.nativeKeyEvent.repeatCount
                    if (repeat == 0) {
                        okDownAtMs = android.os.SystemClock.uptimeMillis()
                        longPressHandled = false
                        false
                    } else if (!longPressHandled &&
                        (repeat >= 2 || (android.os.SystemClock.uptimeMillis() - okDownAtMs) >= GLOBAL_OK_LONG_PRESS_THRESHOLD_MS)
                    ) {
                        longPressHandled = true
                        onLongPress()
                        true
                    } else {
                        longPressHandled
                    }
                }
                KeyEventType.KeyUp -> {
                    val elapsed = if (okDownAtMs > 0L) android.os.SystemClock.uptimeMillis() - okDownAtMs else 0L
                    val shouldTrigger = !longPressHandled && elapsed >= GLOBAL_OK_LONG_PRESS_THRESHOLD_MS
                    val consumed = longPressHandled || shouldTrigger
                    okDownAtMs = 0L
                    longPressHandled = false
                    if (shouldTrigger) {
                        onLongPress()
                    }
                    consumed
                }
                else -> false
            }
        }
    }
}

/**
 * Global D-pad Quick-Action & Watchlist Picker Dialog invoked by long-pressing OK on any
 * media item across Home, Watchlists, Smart Lists, Calendar, Discover, Theatre Guide, Trakt,
 * or Cast & Crew filmography screens.
 */
@Composable
fun GlobalWatchlistQuickActionDialog(
    card: EmberCard,
    isWatched: Boolean,
    isInWatchlist: Boolean,
    unifiedWatchlists: List<UnifiedWatchlistSummary>,
    onToggleDefaultWatchlist: () -> Unit,
    onToggleSpecificWatchlist: (String) -> Unit,
    onMarkWatched: () -> Unit,
    onWatchHeatVod: () -> Unit,
    onWatchVodUltra: () -> Unit,
    onOpenDetails: () -> Unit,
    onDismiss: () -> Unit,
    isInContinueWatching: Boolean = false,
    onRemoveFromContinueWatching: () -> Unit = {}
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.testTag("poster_quick_actions_dialog"),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_emblem_slate_silver),
                    contentDescription = "vSeeTrakr emblem",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                )
                Column(
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = card.title,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = listOfNotNull(
                            card.year?.toString(),
                            if (card.isShow) "TV Show" else "Movie",
                            "Quick Watchlist & Actions"
                        ).joinToString(" • "),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        text = {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .focusGroup()
                    .testTag("global_watchlist_quick_actions_list"),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item(key = "quick_toggle_primary_watchlist") {
                    GlobalQuickActionRow(
                        label = if (isInWatchlist) "Remove from Watchlist" else "Add to Watchlist",
                        icon = if (isInWatchlist) Icons.Default.BookmarkRemove else Icons.Default.BookmarkAdd,
                        accent = !isInWatchlist,
                        testTag = "quick_action_toggle_watchlist",
                        onClick = onToggleDefaultWatchlist
                    )
                }

                if (unifiedWatchlists.isNotEmpty()) {
                    item(key = "watchlist_picker_header") {
                        Text(
                            text = "ADD / TOGGLE IN SPECIFIC WATCHLIST",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    items(unifiedWatchlists, key = { "wl_pick_${it.id}" }) { wl ->
                        GlobalQuickActionRow(
                            label = "${wl.cleanName} (${wl.itemCount})",
                            icon = Icons.Default.BookmarkAdded,
                            accent = false,
                            testTag = "quick_action_watchlist_${wl.id}",
                            onClick = { onToggleSpecificWatchlist(wl.id) }
                        )
                    }
                }

                item(key = "quick_actions_divider") {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.padding(vertical = 2.dp)
                    )
                }

                item(key = "quick_mark_watched") {
                    GlobalQuickActionRow(
                        label = if (isWatched) "Watched" else "Mark Watched",
                        icon = Icons.Default.CheckCircle,
                        testTag = "quick_action_mark_watched",
                        onClick = onMarkWatched
                    )
                }
                if (isInContinueWatching) {
                    item(key = "quick_remove_continue_watching") {
                        GlobalQuickActionRow(
                            label = "Remove from Continue Watching",
                            icon = Icons.Default.RemoveCircleOutline,
                            accent = false,
                            testTag = "quick_action_remove_continue_watching",
                            onClick = onRemoveFromContinueWatching
                        )
                    }
                }
                item(key = "quick_heat_vod") {
                    GlobalQuickActionRow(
                        label = "Watch on Heat",
                        icon = Icons.Default.PlayArrow,
                        accent = true,
                        testTag = "quick_action_watch_heat_vod",
                        onClick = onWatchHeatVod
                    )
                }
                item(key = "quick_vod_ultra") {
                    GlobalQuickActionRow(
                        label = "Watch on Ultra",
                        icon = Icons.Default.LiveTv,
                        accent = true,
                        testTag = "quick_action_watch_vod_ultra",
                        onClick = onWatchVodUltra
                    )
                }
            }
        },
        dismissButton = {
            val btnShape = RoundedCornerShape(18.dp)
            TextButton(
                onClick = onOpenDetails,
                shape = btnShape,
                modifier = Modifier
                    .tvSelectionOutline(shape = btnShape, focusScale = 1.0f)
                    .testTag("quick_action_open_details")
            ) {
                Text("Open Details", maxLines = 1, softWrap = false)
            }
        },
        confirmButton = {
            val btnShape = RoundedCornerShape(18.dp)
            TextButton(
                onClick = onDismiss,
                shape = btnShape,
                modifier = Modifier
                    .tvSelectionOutline(shape = btnShape, focusScale = 1.0f)
                    .testTag("quick_action_close")
            ) {
                Text("Close", maxLines = 1, softWrap = false)
            }
        }
    )
}

@Composable
private fun GlobalQuickActionRow(
    label: String,
    icon: ImageVector,
    testTag: String,
    onClick: () -> Unit,
    accent: Boolean = false
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(12.dp)
    Surface(
        onClick = onClick,
        interactionSource = interaction,
        shape = shape,
        color = if (accent) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(
            width = 1.dp,
            color = if (accent) MaterialTheme.colorScheme.primary.copy(alpha = 0.72f) else MaterialTheme.colorScheme.outline
        ),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 46.dp)
            .tvFocusBorderOverlay(focused = focused, shape = shape)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = Color.White,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
