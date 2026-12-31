package com.example.ember.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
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
import com.example.ember.PlayTarget
import com.example.ember.UnifiedWatchlistSummary
import com.example.ember.VodAvailability
import com.example.ui.BrandEmblemRole
import com.example.ui.StyleKitEmblem
import com.example.ui.StyleKitIcon
import com.example.ui.StyleKitIconToken
import com.example.ui.components.VodPlayActionButton
import com.example.ui.components.tvFocusBorderOverlay
import com.example.ui.components.safeRequestFocus
import com.example.ui.components.safeRequestFocusAfterFrame
import com.example.ui.components.tvSelectionOutline
import com.example.ui.theme.TrakrIcons
import com.example.ui.theme.TrakrStyle
import kotlinx.coroutines.delay

private val QuickActionWatchlistGreen = Color(0xFF34D399)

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
 *
 * Opens with NO option pre-selected/highlighted or pre-checked by default, holding focus on a
 * neutral anchor until the user presses a D-pad direction key. Primary order:
 * 1) "Add to Watchlist" (or "Remove from Watchlist")
 * 2) "Mark as watched" (or "Mark as unwatched")
 */
@Composable
fun GlobalWatchlistQuickActionDialog(
    card: EmberCard,
    isWatched: Boolean,
    isInWatchlist: Boolean,
    unifiedWatchlists: List<UnifiedWatchlistSummary> = emptyList(),
    onToggleDefaultWatchlist: () -> Unit,
    onToggleSpecificWatchlist: (String) -> Unit = {},
    onMarkWatched: () -> Unit,
    onWatchHeatVod: () -> Unit = {},
    onWatchVodUltra: () -> Unit = {},
    onOpenDetails: () -> Unit,
    onDismiss: () -> Unit,
    isInContinueWatching: Boolean = false,
    onResumeContinueWatching: (() -> Unit)? = null,
    onRemoveFromContinueWatching: () -> Unit = {},
    watchlistCount: Int = if (isInWatchlist) 1 else 0,
    showPlayAction: Boolean = false,
    hasHeatVod: Boolean = card.availableOnVseeBox || !card.isCam,
    hasVodUltra: Boolean = false,
    onBlockedUnreleased: (() -> Unit)? = null
) {
    val neutralFocusRequester = remember { FocusRequester() }
    val firstOptionFocusRequester = remember { FocusRequester() }
    var hasUserDpadInput by remember(card.key) { mutableStateOf(false) }
    val effectiveWatchlistCount = if (watchlistCount > 0) watchlistCount else if (isInWatchlist) 1 else 0
    val onAnyWatchlist = effectiveWatchlistCount > 0
    val watchlistLabel = if (onAnyWatchlist) "Watchlist ($effectiveWatchlistCount)" else "Watchlist"

    LaunchedEffect(card.key) {
        neutralFocusRequester.safeRequestFocusAfterFrame()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = TrakrStyle.DialogShape,
        modifier = Modifier.testTag("poster_quick_actions_dialog"),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                StyleKitEmblem(
                    role = BrandEmblemRole.SLATE_SILVER,
                    contentDescription = "vSeeTrakr emblem",
                    shape = RoundedCornerShape(8.dp),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(34.dp)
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
            Column(modifier = Modifier.fillMaxWidth()) {
                // Neutral initial focus holder so NO menu option is pre-selected or pre-highlighted on open.
                Box(
                    modifier = Modifier
                        .size(1.dp)
                        .focusRequester(neutralFocusRequester)
                        .onPreviewKeyEvent { ev ->
                            if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (ev.key) {
                                Key.DirectionDown, Key.DirectionUp, Key.DirectionLeft, Key.DirectionRight -> {
                                    hasUserDpadInput = true
                                    firstOptionFocusRequester.safeRequestFocus()
                                    true
                                }
                                Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                                    // Swallow accidental OK before any option is highlighted
                                    true
                                }
                                else -> false
                            }
                        }
                        .focusable()
                        .testTag("quick_action_neutral_focus_anchor")
                )

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .onPreviewKeyEvent { ev ->
                            if (ev.type == KeyEventType.KeyDown &&
                                (ev.key == Key.DirectionDown || ev.key == Key.DirectionUp ||
                                    ev.key == Key.DirectionLeft || ev.key == Key.DirectionRight)
                            ) {
                                hasUserDpadInput = true
                            }
                            false
                        }
                        .focusGroup()
                        .testTag("global_watchlist_quick_actions_list"),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (isInContinueWatching && onResumeContinueWatching != null) {
                        item(key = "quick_resume_continue_watching") {
                            GlobalQuickActionRow(
                                label = "Resume",
                                iconToken = StyleKitIconToken.PLAY,
                                contentTint = MaterialTheme.colorScheme.primary,
                                showFocusHighlight = hasUserDpadInput,
                                testTag = "quick_action_resume_continue_watching",
                                onClick = onResumeContinueWatching
                            )
                        }
                    }

                    // Watchlist / Watchlist (N) — green text & icon when on 1+ watchlists, always opens picker
                    item(key = "quick_toggle_primary_watchlist") {
                        val contentTint = if (onAnyWatchlist) QuickActionWatchlistGreen else MaterialTheme.colorScheme.onSurface
                        GlobalQuickActionRow(
                            label = watchlistLabel,
                            iconToken = if (onAnyWatchlist) StyleKitIconToken.WATCHLIST_FILLED else StyleKitIconToken.WATCHLIST,
                            contentTint = contentTint,
                            showFocusHighlight = hasUserDpadInput,
                            testTag = "quick_action_toggle_watchlist",
                            modifier = Modifier.focusRequester(firstOptionFocusRequester),
                            onClick = onToggleDefaultWatchlist
                        )
                    }

                    // Manual Mark as Watched / Mark as Unwatched override (guarded strictly for explicitly future dates)
                    item(key = "quick_mark_watched") {
                        val isExplicitlyUnreleased = remember(card.releaseDate, card.year) {
                            com.example.data.repository.WatchProgressRepository.isFutureReleaseDate(
                                rawDate = card.releaseDate,
                                fallbackYear = card.year
                            )
                        }
                        val blockMarkWatched = isExplicitlyUnreleased && !isWatched
                        GlobalQuickActionRow(
                            label = when {
                                isWatched -> "Mark as Unwatched"
                                blockMarkWatched -> com.example.data.repository.WatchProgressRepository.UNRELEASED_WATCHED_MESSAGE
                                else -> "Mark as Watched"
                            },
                            icon = if (isWatched) TrakrIcons.Watched else TrakrIcons.Unwatched,
                            contentTint = if (blockMarkWatched) {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            showFocusHighlight = hasUserDpadInput,
                            testTag = "quick_action_mark_watched",
                            onClick = {
                                if (blockMarkWatched) {
                                    onBlockedUnreleased?.invoke()
                                } else {
                                    onMarkWatched()
                                }
                            }
                        )
                    }

                    if (isInContinueWatching) {
                        item(key = "quick_remove_continue_watching") {
                            GlobalQuickActionRow(
                                label = "Remove from Continue Watching",
                                icon = Icons.Default.RemoveCircleOutline,
                                showFocusHighlight = hasUserDpadInput,
                                testTag = "quick_action_remove_continue_watching",
                                onClick = onRemoveFromContinueWatching
                            )
                        }
                    }

                    if (showPlayAction) {
                        item(key = "quick_resolved_play_action") {
                            val resolvedPlayTarget = remember(hasHeatVod, hasVodUltra) {
                                VodAvailability.resolvePlayTarget(
                                    hasHeatVod = hasHeatVod,
                                    hasVodUltra = hasVodUltra
                                )
                            }
                            VodPlayActionButton(
                                playTarget = resolvedPlayTarget,
                                height = 46.dp,
                                testTag = "quick_action_play",
                                modifier = Modifier.fillMaxWidth(),
                                onPlay = { target ->
                                    when (target) {
                                        PlayTarget.HEAT_VOD -> onWatchHeatVod()
                                        PlayTarget.VOD_ULTRA -> onWatchVodUltra()
                                        PlayTarget.UNAVAILABLE -> Unit
                                    }
                                }
                            )
                        }
                    }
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
    icon: ImageVector? = null,
    iconToken: StyleKitIconToken? = null,
    contentTint: Color = MaterialTheme.colorScheme.onSurface,
    testTag: String,
    onClick: () -> Unit,
    showFocusHighlight: Boolean = true,
    badgeText: String? = null,
    badgeTestTag: String? = null,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val effectiveFocused = focused && showFocusHighlight
    val shape = RoundedCornerShape(12.dp)
    Surface(
        onClick = onClick,
        interactionSource = interaction,
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(
            width = 1.dp,
            color = if (effectiveFocused) Color.Transparent else MaterialTheme.colorScheme.outline
        ),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 46.dp)
            .tvFocusBorderOverlay(focused = effectiveFocused, shape = shape, focusScale = 1.0f)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when {
                iconToken != null -> StyleKitIcon(
                    token = iconToken,
                    contentDescription = label,
                    tint = contentTint,
                    modifier = Modifier.size(18.dp)
                )
                icon != null -> Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = contentTint,
                    modifier = Modifier.size(18.dp)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = contentTint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (!badgeText.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.20f),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)),
                    modifier = if (badgeTestTag != null) Modifier.testTag(badgeTestTag) else Modifier
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}
