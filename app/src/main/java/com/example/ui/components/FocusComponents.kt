package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.runtime.compositionLocalOf
import com.example.ui.theme.FocusBrightGreen
import java.util.concurrent.atomic.AtomicInteger

/**
 * Returns the high-contrast bright green TV focus ring color (`#00E676`), visually distinct from
 * muted emerald (`#34D399`) watched badges and consistent across pills, circles, cards, and chips.
 */
@Composable
fun tvFocusGreen(): Color = FocusBrightGreen

/**
 * Backward-compatible alias retained for callers migrating from legacy focus highlight helpers.
 * Always resolves to bright green (`#00E676`) so no yellow selector ever overrides the focus ring.
 */
@Composable
fun tvFocusYellow(): Color = tvFocusGreen()

/**
 * Safely draws a focus outline matching [shape] inside the current [DrawScope] bounds.
 * Guards against zero, negative, non-finite, or collapsing dimensions and clamps stroke width
 * to half of the smaller dimension so `CanvasDrawScope.inset(...)` never computes negative
 * width or height and never throws `IllegalArgumentException: Width and height must be greater than or equal to zero`.
 */
internal fun DrawScope.drawSafeFocusOutline(
    shape: Shape,
    color: Color,
    strokeWidth: Dp
) {
    if (color.alpha <= 0.01f) return
    val width = size.width
    val height = size.height
    if (!width.isFinite() || !height.isFinite() || width <= 0f || height <= 0f) return

    val minDim = minOf(width, height)
    val requestedStrokePx = strokeWidth.toPx()
    if (!requestedStrokePx.isFinite() || requestedStrokePx <= 0f) return

    // Clamp stroke strictly to half of the smaller dimension so inset bounds remain positive.
    val maxStrokePx = minDim / 2f
    val safeStrokePx = requestedStrokePx.coerceAtMost(maxStrokePx)
    if (!safeStrokePx.isFinite() || safeStrokePx <= 0f) return

    val halfStroke = safeStrokePx / 2f
    val insetWidth = width - safeStrokePx
    val insetHeight = height - safeStrokePx
    if (!halfStroke.isFinite() || halfStroke <= 0f || insetWidth <= 0f || insetHeight <= 0f) return

    inset(horizontal = halfStroke, vertical = halfStroke) {
        if (size.width > 0f && size.height > 0f) {
            val outline = shape.createOutline(size, layoutDirection, this)
            drawOutline(
                outline = outline,
                color = color,
                style = Stroke(width = safeStrokePx)
            )
        }
    }
}

/**
 * Exact-shape, zero-shift TV focus outline: draws a crisp high-contrast bright green (`#00E676`)
 * outline strictly matching the focused item's exact shape, corner radius, and bounds without
 * scaling overflow, clipping, or layout shift during D-pad navigation.
 */
fun Modifier.tvSelectionOutline(
    selected: Boolean = false,
    shape: Shape = RoundedCornerShape(12.dp),
    focusedStrokeWidth: Dp = 2.5.dp,
    selectedStrokeWidth: Dp = 2.dp,
    observeChildFocus: Boolean = true,
    focusScale: Float = 1.0f
): Modifier = composed {
    var isFocused by remember { mutableStateOf(false) }
    val focusRingColor = tvFocusGreen()
    val targetColor = if (isFocused) focusRingColor else Color.Transparent
    val animatedColor by animateColorAsState(
        targetValue = targetColor,
        animationSpec = tween(durationMillis = 110),
        label = "tvSelectionOutlineColor"
    )
    val scaleModifier = if (focusScale != 1.0f) {
        val animatedScale by animateFloatAsState(
            targetValue = if (isFocused) focusScale else 1.0f,
            animationSpec = tween(durationMillis = 110),
            label = "tvSelectionOutlineScale"
        )
        Modifier.graphicsLayer {
            scaleX = animatedScale
            scaleY = animatedScale
        }
    } else {
        Modifier
    }

    this
        .zIndex(if (isFocused) 2f else 0f)
        .onFocusChanged { state ->
            isFocused = if (observeChildFocus) state.hasFocus else state.isFocused
        }
        .then(scaleModifier)
        .drawWithContent {
            drawContent()
            drawSafeFocusOutline(
                shape = shape,
                color = animatedColor,
                strokeWidth = focusedStrokeWidth
            )
        }
}

/**
 * Exact-shape explicit TV focus outline for cards and chips using a shared MutableInteractionSource.
 * Draws a crisp bright green (`#00E676`) outline matching the item's exact shape, corner radius,
 * and size with zero layout shift or clipping. Any `focusScale` animation is applied uniformly
 * to both the control and its focus outline.
 */
fun Modifier.tvFocusBorderOverlay(
    focused: Boolean,
    selected: Boolean = false,
    shape: Shape = RoundedCornerShape(14.dp),
    focusedStrokeWidth: Dp = 2.5.dp,
    selectedStrokeWidth: Dp = 2.dp,
    focusScale: Float = 1.0f
): Modifier = composed {
    val focusRingColor = tvFocusGreen()
    val targetColor = if (focused) focusRingColor else Color.Transparent
    val animatedColor by animateColorAsState(
        targetValue = targetColor,
        animationSpec = tween(durationMillis = 110),
        label = "tvFocusBorderOverlayColor"
    )
    val scaleModifier = if (focusScale != 1.0f) {
        val animatedScale by animateFloatAsState(
            targetValue = if (focused) focusScale else 1.0f,
            animationSpec = tween(durationMillis = 110),
            label = "tvFocusBorderOverlayScale"
        )
        Modifier.graphicsLayer {
            scaleX = animatedScale
            scaleY = animatedScale
        }
    } else {
        Modifier
    }

    this
        .zIndex(if (focused) 2f else 0f)
        .then(scaleModifier)
        .drawWithContent {
            drawContent()
            drawSafeFocusOutline(
                shape = shape,
                color = animatedColor,
                strokeWidth = focusedStrokeWidth
            )
        }
}

/**
 * Exact-shape TV pill chip built directly on Material 3 [Surface] without FilterChip's invisible
 * 48dp touch-target padding wrapper, ensuring focus highlights always match the chip's visible
 * size and shape 1:1 with zero label clipping or seepage.
 */
@Composable
fun TvSelectableChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = RoundedCornerShape(18.dp),
    minHeight: Dp = 36.dp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
    selectedContainerColor: Color = MaterialTheme.colorScheme.primary,
    selectedContentColor: Color = MaterialTheme.colorScheme.onPrimary,
    unselectedContainerColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    unselectedContentColor: Color = MaterialTheme.colorScheme.onSurface,
    selectedBorderColor: Color = selectedContainerColor,
    unselectedBorderColor: Color = MaterialTheme.colorScheme.outline.copy(alpha = 0.7f),
    leadingIcon: (@Composable RowScope.() -> Unit)? = null,
    trailingContent: (@Composable RowScope.() -> Unit)? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val containerColor = when {
        !enabled -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        selected -> selectedContainerColor
        else -> unselectedContainerColor
    }
    val contentColor = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
        selected -> selectedContentColor
        else -> unselectedContentColor
    }
    val borderColor = when {
        isFocused -> Color.Transparent // Focus overlay draws crisp 2dp white ring on exact bounds
        !enabled -> MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
        selected -> selectedBorderColor
        else -> unselectedBorderColor
    }

    com.example.ember.ui.UnscaledChipScope {
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
            Surface(
                onClick = onClick,
                enabled = enabled,
                interactionSource = interactionSource,
                shape = shape,
                color = containerColor,
                contentColor = contentColor,
                border = BorderStroke(1.dp, borderColor),
                modifier = modifier
                    .defaultMinSize(minHeight = minHeight)
                    .tvFocusBorderOverlay(
                        focused = isFocused,
                        selected = selected,
                        shape = shape,
                        focusScale = 1.0f
                    )
            ) {
                Row(
                    modifier = Modifier.padding(contentPadding),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (leadingIcon != null) {
                        leadingIcon()
                    }
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected || isFocused) FontWeight.Bold else FontWeight.SemiBold,
                        color = contentColor,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (trailingContent != null) {
                        trailingContent()
                    }
                }
            }
        }
    }
}

/**
 * Safely requests focus on a [FocusRequester] without ever throwing
 * `IllegalStateException: FocusRequester is not initialized`.
 */
fun FocusRequester?.safeRequestFocus(): Boolean {
    if (this == null) return false
    return runCatching {
        requestFocus()
        true
    }.getOrDefault(false)
}

/**
 * Defers focus restoration by a Compose frame (`withFrameNanos`) so newly composed or
 * restored targets after dialog/overlay dismissal are attached before requesting focus,
 * optionally retrying once on the following frame.
 */
suspend fun FocusRequester?.safeRequestFocusAfterFrame(retryNextFrame: Boolean = true): Boolean {
    if (this == null) return false
    withFrameNanos { }
    if (safeRequestFocus()) return true
    if (!retryNextFrame) return false
    withFrameNanos { }
    return safeRequestFocus()
}

/**
 * Lifecycle-aware wrapper around [FocusRequester] that tracks whether it is currently
 * attached to a mounted composable node. Used with [safeDirectionalFocus] so Compose
 * `focusProperties` D-pad links never reference a detached or uninitialized requester.
 */
class AttachedFocusRequester(
    val requester: FocusRequester = FocusRequester()
) {
    private val attachCount = AtomicInteger(0)

    val isAttached: Boolean
        get() = attachCount.get() > 0

    internal fun markAttached() {
        attachCount.incrementAndGet()
    }

    internal fun markDetached() {
        attachCount.updateAndGet { current -> (current - 1).coerceAtLeast(0) }
    }

    fun safeTargetOrDefault(): FocusRequester =
        if (isAttached) requester else FocusRequester.Default

    fun safeRequestFocus(): Boolean =
        if (isAttached) requester.safeRequestFocus() else false

    suspend fun safeRequestFocusAfterFrame(retryNextFrame: Boolean = true): Boolean {
        withFrameNanos { }
        if (isAttached && requester.safeRequestFocus()) return true
        if (!retryNextFrame) return false
        withFrameNanos { }
        return isAttached && requester.safeRequestFocus()
    }
}

/**
 * CompositionLocal carrying the current screen's primary main-pane entry focus requester
 * (attached to the top/left-most live chip or pill) so D-pad Right from the sidebar lands
 * deterministically on a live, attached leaf control with zero extra OK press.
 */
val LocalMainPaneEntryRequester = compositionLocalOf<AttachedFocusRequester?> { null }

@Composable
fun rememberAttachedFocusRequester(vararg keys: Any?): AttachedFocusRequester =
    remember(*keys) { AttachedFocusRequester() }

fun Modifier.attachSafeFocusRequester(holder: AttachedFocusRequester): Modifier = composed {
    DisposableEffect(holder) {
        holder.markAttached()
        onDispose {
            holder.markDetached()
        }
    }
    this.focusRequester(holder.requester)
}

fun Modifier.attachMainPaneEntryFocus(): Modifier = composed {
    val holder = LocalMainPaneEntryRequester.current
    if (holder != null) {
        this.attachSafeFocusRequester(holder)
    } else {
        this
    }
}

/**
 * Waits frame-by-frame (up to [maxFrames]) for the [AttachedFocusRequester] mapped to [key]
 * to compose and attach (for instance after `gridState.scrollToItem(...)` or re-mounting a screen
 * on detail overlay dismissal), then requests focus safely without throwing.
 */
suspend fun requestAttachedFocusForKey(
    key: String,
    requesters: Map<String, AttachedFocusRequester>,
    maxFrames: Int = 8
): Boolean {
    repeat(maxFrames) {
        withFrameNanos { }
        val target = requesters[key]
        if (target != null && target.isAttached && target.safeRequestFocus()) {
            return true
        }
    }
    return false
}

/**
 * Overload for legacy `Map<String, FocusRequester>` grids/lists (such as Calendar) that waits
 * frame-by-frame for composition/attachment after scrolling before requesting focus.
 */
suspend fun requestFocusForKeyAfterFrames(
    key: String,
    requesters: Map<String, FocusRequester>,
    maxFrames: Int = 8
): Boolean {
    repeat(maxFrames) {
        withFrameNanos { }
        if (requesters[key].safeRequestFocus()) {
            return true
        }
    }
    return false
}

/**
 * Safely attaches directional D-pad focus links inside `focusProperties`, resolving to
 * [FocusRequester.Default] if a target is null or not yet attached so key events never
 * crash with `IllegalStateException: FocusRequester is not initialized`.
 */
fun Modifier.safeDirectionalFocus(
    upTarget: (() -> FocusRequester?)? = null,
    downTarget: (() -> FocusRequester?)? = null,
    leftTarget: (() -> FocusRequester?)? = null,
    rightTarget: (() -> FocusRequester?)? = null
): Modifier = this.focusProperties {
    upTarget?.let { resolver ->
        up = runCatching { resolver() }.getOrNull() ?: FocusRequester.Default
    }
    downTarget?.let { resolver ->
        down = runCatching { resolver() }.getOrNull() ?: FocusRequester.Default
    }
    leftTarget?.let { resolver ->
        left = runCatching { resolver() }.getOrNull() ?: FocusRequester.Default
    }
    rightTarget?.let { resolver ->
        right = runCatching { resolver() }.getOrNull() ?: FocusRequester.Default
    }
}

/**
 * Circular upper-left back arrow button sized cleanly (`34.dp`) inside a padded outer container
 * (`start = 5.dp, top = 4.dp, bottom = 4.dp, end = 2.dp`) so its bright-green circular focus
 * ring renders completely unbroken with zero clipping on the left, top, or bottom edges.
 */
@Composable
fun TvBackButton(
    onClick: () -> Unit,
    contentDescription: String = "Back",
    testTag: String = "title_back_button",
    focusRequester: FocusRequester? = null,
    onFocusChanged: ((FocusState) -> Unit)? = null,
    tint: Color = MaterialTheme.colorScheme.onBackground,
    buttonSize: Dp = 36.dp,
    iconSize: Dp = 20.dp,
    outerPadding: PaddingValues = PaddingValues(start = 6.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .padding(outerPadding)
            .testTag("${testTag}_container")
    ) {
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
            Surface(
                onClick = onClick,
                interactionSource = interactionSource,
                shape = CircleShape,
                color = if (isFocused) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.62f) else Color.Transparent,
                contentColor = tint,
                modifier = Modifier
                    .size(buttonSize)
                    .focusProperties { canFocus = true }
                    .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                    .then(if (onFocusChanged != null) Modifier.onFocusChanged(onFocusChanged) else Modifier)
                    .tvFocusBorderOverlay(
                        focused = isFocused,
                        shape = CircleShape,
                        focusedStrokeWidth = 2.5.dp,
                        focusScale = 1.0f
                    )
                    .testTag(testTag)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = contentDescription,
                        tint = tint,
                        modifier = Modifier.size(iconSize)
                    )
                }
            }
        }
    }
}

/**
 * Pure time-gated D-pad long-press state machine preventing accidental key-repeat jumps:
 * - Quick taps (released before [holdThresholdMs]) are never intercepted.
 * - Holding past [holdThresholdMs] fires exactly ONCE per press, consuming
 *   subsequent repeat events and the matching KeyUp so focus never bounces.
 */
class TvLongPressKeyGate(
    private val holdThresholdMs: Long = DEFAULT_HOLD_THRESHOLD_MS
) {
    private var pressStartMs: Long = -1L
    private var triggeredForCurrentPress: Boolean = false

    fun onKeyDown(nowMs: Long, repeatCount: Int): Boolean {
        if (pressStartMs < 0L || repeatCount == 0) {
            pressStartMs = nowMs
            triggeredForCurrentPress = false
            return false
        }
        if (triggeredForCurrentPress) {
            return true
        }
        if (nowMs - pressStartMs >= holdThresholdMs) {
            triggeredForCurrentPress = true
            return true
        }
        return false
    }

    fun shouldFireNow(nowMs: Long, repeatCount: Int): Boolean {
        val wasTriggered = triggeredForCurrentPress
        val consumed = onKeyDown(nowMs, repeatCount)
        return consumed && !wasTriggered && triggeredForCurrentPress
    }

    fun onKeyUp(): Boolean {
        val consumeRelease = triggeredForCurrentPress
        pressStartMs = -1L
        triggeredForCurrentPress = false
        return consumeRelease
    }

    fun reset() {
        pressStartMs = -1L
        triggeredForCurrentPress = false
    }

    companion object {
        const val DEFAULT_HOLD_THRESHOLD_MS: Long = 450L
    }
}

/**
 * Time-gated long-press Up-arrow modifier for Title Lists: holding Up-arrow returns focus
 * directly to the menu line above the list without accidental short-press or repeat jumps.
 */
fun Modifier.tvLongPressUpToMenu(
    holdThresholdMs: Long = TvLongPressKeyGate.DEFAULT_HOLD_THRESHOLD_MS,
    onLongPressUp: () -> Unit
): Modifier = composed {
    val gate = remember(holdThresholdMs) { TvLongPressKeyGate(holdThresholdMs) }
    this.onPreviewKeyEvent { keyEvent ->
        if (keyEvent.key != Key.DirectionUp) return@onPreviewKeyEvent false
        val native = keyEvent.nativeKeyEvent
        when (keyEvent.type) {
            KeyEventType.KeyDown -> {
                val now = native.eventTime.takeIf { it > 0L } ?: android.os.SystemClock.uptimeMillis()
                val fired = gate.shouldFireNow(now, native.repeatCount)
                if (fired) {
                    onLongPressUp()
                    true
                } else {
                    false
                }
            }
            KeyEventType.KeyUp -> gate.onKeyUp()
            else -> false
        }
    }
}

fun Modifier.tvLongPressUpToMenu(
    targetFocusRequester: FocusRequester,
    holdThresholdMs: Long = TvLongPressKeyGate.DEFAULT_HOLD_THRESHOLD_MS
): Modifier = tvLongPressUpToMenu(holdThresholdMs = holdThresholdMs) {
    targetFocusRequester.safeRequestFocus()
}

/**
 * Time-gated long-press OK/Enter modifier (used on Filters chips to open "Clear Filters? YES / NO").
 */
fun Modifier.tvLongPressOk(
    holdThresholdMs: Long = TvLongPressKeyGate.DEFAULT_HOLD_THRESHOLD_MS,
    onLongPressOk: () -> Unit
): Modifier = composed {
    val gate = remember(holdThresholdMs) { TvLongPressKeyGate(holdThresholdMs) }
    this.onPreviewKeyEvent { keyEvent ->
        val isOk = keyEvent.key == Key.DirectionCenter || keyEvent.key == Key.Enter || keyEvent.key == Key.NumPadEnter
        if (!isOk) return@onPreviewKeyEvent false
        val native = keyEvent.nativeKeyEvent
        when (keyEvent.type) {
            KeyEventType.KeyDown -> {
                val now = native.eventTime.takeIf { it > 0L } ?: android.os.SystemClock.uptimeMillis()
                val fired = gate.shouldFireNow(now, native.repeatCount)
                if (fired) {
                    onLongPressOk()
                    true
                } else {
                    false
                }
            }
            KeyEventType.KeyUp -> gate.onKeyUp()
            else -> false
        }
    }
}

/**
 * Pure visibility check for poster-grid top-row pinning: returns true when the focused poster
 * spills above [viewportStartOffset] or below [viewportEndOffset].
 */
fun shouldPinPosterItemToTop(
    itemTopOffset: Int,
    itemHeight: Int,
    viewportStartOffset: Int,
    viewportEndOffset: Int
): Boolean {
    if (itemHeight <= 0) return false
    val itemBottomOffset = itemTopOffset + itemHeight
    return itemTopOffset < viewportStartOffset || itemBottomOffset > viewportEndOffset
}

/**
 * Computes the first index of the grid row containing [itemIndex].
 */
fun computeRowStartIndexForPinning(itemIndex: Int, columns: Int): Int {
    if (itemIndex <= 0 || columns <= 1) return itemIndex.coerceAtLeast(0)
    return (itemIndex / columns) * columns
}

/**
 * Ensures the focused poster in a [LazyGridState] is completely visible: if it is spilling
 * above the top or below the bottom of the viewport, pins its row as the top visible row.
 */
suspend fun pinFocusedPosterRowIfClipped(
    gridState: LazyGridState,
    itemIndex: Int
) {
    if (itemIndex < 0) return
    val layoutInfo = gridState.layoutInfo
    val visibleItems = layoutInfo.visibleItemsInfo
    if (visibleItems.isEmpty()) return
    val targetInfo = visibleItems.firstOrNull { it.index == itemIndex }
    val columns = visibleItems
        .groupBy { it.offset.y }
        .values
        .maxOfOrNull { it.size }
        ?.coerceAtLeast(1) ?: 1
    val rowStartIndex = computeRowStartIndexForPinning(itemIndex, columns)
    if (targetInfo == null) {
        gridState.animateScrollToItem(rowStartIndex)
        return
    }
    if (shouldPinPosterItemToTop(
            itemTopOffset = targetInfo.offset.y,
            itemHeight = targetInfo.size.height,
            viewportStartOffset = layoutInfo.viewportStartOffset,
            viewportEndOffset = layoutInfo.viewportEndOffset
        )
    ) {
        gridState.animateScrollToItem(rowStartIndex)
    }
}

/**
 * Detects the active poster column count in a [LazyGridState] by inspecting visible row items.
 */
fun detectLazyGridColumns(
    gridState: LazyGridState,
    fallbackColumns: Int = 6
): Int {
    val visible = gridState.layoutInfo.visibleItemsInfo
    if (visible.isEmpty()) return fallbackColumns.coerceAtLeast(1)
    val maxInRow = visible
        .groupBy { it.offset.y }
        .values
        .maxOfOrNull { it.size }
        ?: 0
    return if (maxInRow >= 2) maxInRow else fallbackColumns.coerceAtLeast(1)
}

/**
 * Universal D-pad focusable "Load More" chip rendered at the bottom of subset-loaded lists.
 * Always keeps its focusable [OutlinedButton] mounted while [isLoading] is true so Android TV
 * D-pad focus never escapes back to the sidebar during async pagination.
 * Renders 2 rows without any "+N" count: Row 1 = "Load More", Row 2 = loaded title count.
 */
@Composable
fun TvLoadMoreChipFooter(
    loadedCount: Int,
    totalCount: Int? = null,
    isLoading: Boolean = false,
    @Suppress("UNUSED_PARAMETER") incrementCount: Int = 30,
    onLoadMore: () -> Unit,
    testTag: String = "load_more_button",
    loadingTestTag: String = "${testTag}_loading",
    modifier: Modifier = Modifier
) {
    val chipShape = RoundedCornerShape(24.dp)
    val countLabel = if (totalCount != null && totalCount > loadedCount) {
        "$loadedCount of $totalCount"
    } else {
        "$loadedCount loaded"
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        OutlinedButton(
            onClick = { if (!isLoading) onLoadMore() },
            shape = chipShape,
            contentPadding = PaddingValues(horizontal = 22.dp, vertical = 6.dp),
            modifier = Modifier
                .heightIn(min = 48.dp)
                .tvSelectionOutline(shape = chipShape, focusScale = 1.0f)
                .testTag(testTag)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (isLoading) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            modifier = Modifier
                                .size(14.dp)
                                .testTag(loadingTestTag)
                        )
                        Text(
                            text = "Loading…",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.testTag("${testTag}_title")
                        )
                    }
                } else {
                    Text(
                        text = "Load More",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.testTag("${testTag}_title")
                    )
                }
                Text(
                    text = countLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.testTag("${testTag}_count")
                )
            }
        }
    }
}



