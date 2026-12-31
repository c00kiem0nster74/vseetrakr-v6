package com.example.ui.theme

import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import android.view.inputmethod.InputMethodManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.BookmarkRemove
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Tv
import androidx.annotation.DrawableRes
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.res.painterResource
import com.example.R
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.withFrameNanos
import com.example.ember.ui.GlobalClockOverlayTopPadding
import com.example.ember.ui.GlobalClockPillHeight
import com.example.ui.StyleKitIcon
import com.example.ui.StyleKitIconToken
import com.example.ui.StyleKitIcons
import com.example.ui.components.AttachedFocusRequester
import com.example.ui.components.attachSafeFocusRequester
import com.example.ui.components.rememberAttachedFocusRequester
import com.example.ui.components.tvFocusBorderOverlay
import com.example.ui.components.safeRequestFocusAfterFrame
import com.example.ui.components.tvSelectionOutline
import kotlinx.coroutines.delay

/**
 * Centralized `@trakrstyle` design library defining consistent vSeeTrakr spacing, heights,
 * shapes, and shared TV-optimized components across all screens so every top bar, icon chip,
 * dropdown, hero banner, and filter dialog shares unified branding and pixel-aligned geometry.
 */
object TrakrStyle {
    const val BRAND_NAME = "vSeeTrakr"
    const val RELEASE_TAG = "v06.2612.12"

    /** Exact top offset matching `NaboClockDateOverlay` so top-row chips sit dead-inline with the clock. */
    val TopBarTopPadding: Dp = GlobalClockOverlayTopPadding // 12.dp
    /** Exact row height matching `NaboClockDateOverlay` (`38.dp`). */
    val TopBarHeight: Dp = GlobalClockPillHeight // 38.dp
    /** Standard control height inside top rows (`34.dp`), centered vertically inside `38.dp`. */
    val TopBarControlHeight: Dp = 34.dp
    /** Standard compact chip/button height for secondary rows and detail hero actions. */
    val CompactChipHeight: Dp = 16.dp
    /** Standard horizontal page inset for top-level TV screens. */
    val ScreenHorizontalPadding: Dp = 14.dp
    /** Fixed hero height on Home & Discover (`192.dp` 2:3 poster + `6.dp` vertical padding). */
    val HeroBannerFixedHeight: Dp = 204.dp
    /** Fixed hero height on Calendar screen (`192.dp` 2:3 poster + `6.dp` vertical padding). */
    val CalendarHeroFixedHeight: Dp = 204.dp
    /** Fixed control strip height on Calendar screen so vertical grid anchors never jump. */
    val CalendarControlStripFixedHeight: Dp = 46.dp

    /** Standard metadata chip height across Calendar, Home, and Discover (compact 20.dp height). */
    val MetadataChipHeight: Dp = 20.dp

    val PillShape: RoundedCornerShape = RoundedCornerShape(50)
    val ChipShape: RoundedCornerShape = RoundedCornerShape(10.dp)
    val CardShape: RoundedCornerShape = RoundedCornerShape(12.dp)
    val DialogShape: RoundedCornerShape = RoundedCornerShape(16.dp)
    val BadgeShape: RoundedCornerShape = RoundedCornerShape(6.dp)
}

/**
 * Centralized `@vseetrakr` style-kit icon registry ensuring consistent rounded iconography
 * across badges, top bars, dialogs, watchlists, calendar cards, and filter controls.
 */
object TrakrIcons {
    val Watchlist: ImageVector = Icons.Rounded.Bookmark
    val WatchlistAdd: ImageVector = Icons.Rounded.BookmarkAdd
    val WatchlistRemove: ImageVector = Icons.Rounded.BookmarkRemove
    val Watched: ImageVector = Icons.Rounded.CheckCircle
    val Unwatched: ImageVector = Icons.Rounded.RadioButtonUnchecked
    val Search: ImageVector = Icons.Rounded.Search
    val Clear: ImageVector = Icons.Rounded.Close
    val Mic: ImageVector = Icons.Rounded.Mic
    val Filter: ImageVector = Icons.Rounded.Tune
    val Info: ImageVector = Icons.Rounded.Info
    val Trailer: ImageVector = Icons.Rounded.PlayCircle
    val Play: ImageVector = Icons.Rounded.PlayArrow
    val Service: ImageVector = Icons.Rounded.LiveTv
    val Calendar: ImageVector = Icons.Rounded.CalendarMonth
    val Movie: ImageVector = Icons.Rounded.Movie
    val TvShow: ImageVector = Icons.Rounded.Tv
    val Check: ImageVector = Icons.Rounded.Check
    val Dropdown: ImageVector = Icons.Rounded.KeyboardArrowDown
    val Sync: ImageVector = Icons.Rounded.Sync
    val Favorite: ImageVector = Icons.Rounded.Star
    val FavoriteOutline: ImageVector = Icons.Rounded.StarOutline
    val Delete: ImageVector = Icons.Rounded.Delete
    val Exit: ImageVector = Icons.AutoMirrored.Rounded.ExitToApp
    val Refresh: ImageVector = Icons.Rounded.Refresh
    val ManageLists: ImageVector = Icons.AutoMirrored.Rounded.ViewList
}

/**
 * Custom `@vseetrakr` / `@trakrstyle` vector icon tokens resolving to bundled style-kit drawable
 * resources (`res/drawable/ic_trakr_*.xml`) with guaranteed Material [ImageVector] fallbacks if
 * any asset is unavailable at runtime.
 */
enum class TrakrIconToken(
    val token: String,
    @DrawableRes val drawableRes: Int?,
    val fallbackVector: ImageVector
) {
    TRAILER("@trailer", R.drawable.ic_trakr_trailer, TrakrIcons.Trailer),
    INFO("@info", R.drawable.ic_trakr_info, TrakrIcons.Info),
    WATCHLIST("@watchlist", R.drawable.ic_trakr_watchlist, TrakrIcons.WatchlistAdd),
    WATCHLIST_FILLED("@watchlist_filled", R.drawable.ic_trakr_watchlist_filled, TrakrIcons.Watchlist),
    FILTER("@filter", R.drawable.ic_trakr_filter, TrakrIcons.Filter),
    SYNC("@sync", R.drawable.ic_trakr_sync, TrakrIcons.Sync),
    WATCHED("@watched", R.drawable.ic_trakr_watched, TrakrIcons.Watched),
    UNWATCHED("@unwatched", R.drawable.ic_trakr_unwatched, TrakrIcons.Unwatched),
    PLAY("@play", R.drawable.ic_trakr_play, TrakrIcons.Play),
    REFRESH("@refresh", R.drawable.ic_trakr_refresh, TrakrIcons.Refresh),
    MANAGE_LISTS("@manage_lists", R.drawable.ic_trakr_manage_lists, TrakrIcons.ManageLists);

    companion object {
        fun fromToken(raw: String): TrakrIconToken? {
            val normalized = raw.trim().lowercase()
            return entries.firstOrNull { it.token == normalized }
        }
    }
}

/**
 * Renders a `@vseetrakr` style-kit icon via the centralized [StyleKitIcons] helper,
 * resolving its custom vector drawable resource with a guaranteed fallback.
 */
@Composable
fun TrakrStyleIcon(
    token: TrakrIconToken,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current
) {
    StyleKitIcon(
        token = StyleKitIcons.fromLegacyToken(token),
        contentDescription = contentDescription,
        modifier = modifier,
        tint = tint
    )
}

/**
 * `@trakrstyle` Icon-Only Chip used for `@info`, `@filter`, `@trailer`, and `@sync`.
 * Never renders redundant text labels; preserves an optional numeric count badge (e.g. active filter count)
 * and a shape-matched `tvFocusBorderOverlay`.
 */
@Composable
fun TrakrIconOnlyChip(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconToken: TrakrIconToken? = null,
    testTag: String = "",
    badgeCount: Int = 0,
    badgeTestTag: String? = null,
    enabled: Boolean = true,
    isActive: Boolean = false,
    isLoading: Boolean = false,
    size: Dp = TrakrStyle.TopBarControlHeight,
    iconSize: Dp = 16.dp,
    shape: Shape = CircleShape,
    containerColor: Color = if (isActive) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.82f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    },
    contentColor: Color = if (isActive) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    },
    borderColor: Color = if (isActive) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outline
    }
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val effectiveShape = if (badgeCount > 0 && shape == CircleShape) TrakrStyle.PillShape else shape
    val disabledAlpha = if (enabled) 1f else 0.45f

    com.example.ember.ui.UnscaledChipScope {
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
            Surface(
                onClick = onClick,
                enabled = enabled,
                interactionSource = interaction,
                shape = effectiveShape,
                color = containerColor.copy(alpha = containerColor.alpha * disabledAlpha),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (focused) Color.Transparent else borderColor.copy(alpha = borderColor.alpha * disabledAlpha)
                ),
                modifier = modifier
                    .then(
                        if (badgeCount > 0) {
                            Modifier
                                .height(size)
                                .widthIn(min = size)
                        } else {
                            Modifier.size(size)
                        }
                    )
                    .tvFocusBorderOverlay(focused = focused, shape = effectiveShape, focusScale = 1.0f)
                    .semantics { this.contentDescription = contentDescription }
                    .then(if (testTag.isNotBlank()) Modifier.testTag(testTag) else Modifier)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxHeight()
                        .padding(horizontal = if (badgeCount > 0) 9.dp else 0.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            strokeWidth = 1.8.dp,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(iconSize - 2.dp)
                        )
                    } else if (iconToken != null) {
                        TrakrStyleIcon(
                            token = iconToken,
                            contentDescription = null,
                            tint = contentColor.copy(alpha = disabledAlpha),
                            modifier = Modifier.size(iconSize)
                        )
                    } else {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = contentColor.copy(alpha = disabledAlpha),
                            modifier = Modifier.size(iconSize)
                        )
                    }
                    if (badgeCount > 0) {
                        Surface(
                            color = MaterialTheme.colorScheme.primary,
                            shape = CircleShape,
                            modifier = Modifier.then(
                                if (!badgeTestTag.isNullOrBlank()) Modifier.testTag(badgeTestTag) else Modifier
                            )
                        ) {
                            Text(
                                text = badgeCount.toString(),
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onPrimary,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Convenience overload of [TrakrIconOnlyChip] backed directly by a custom [TrakrIconToken].
 */
@Composable
fun TrakrIconOnlyChip(
    iconToken: TrakrIconToken,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String = "",
    badgeCount: Int = 0,
    badgeTestTag: String? = null,
    enabled: Boolean = true,
    isActive: Boolean = false,
    isLoading: Boolean = false,
    size: Dp = TrakrStyle.TopBarControlHeight,
    iconSize: Dp = 16.dp,
    shape: Shape = CircleShape,
    containerColor: Color = if (isActive) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.82f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    },
    contentColor: Color = if (isActive) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    },
    borderColor: Color = if (isActive) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outline
    }
) {
    TrakrIconOnlyChip(
        icon = iconToken.fallbackVector,
        iconToken = iconToken,
        contentDescription = contentDescription,
        onClick = onClick,
        modifier = modifier,
        testTag = testTag,
        badgeCount = badgeCount,
        badgeTestTag = badgeTestTag,
        enabled = enabled,
        isActive = isActive,
        isLoading = isLoading,
        size = size,
        iconSize = iconSize,
        shape = shape,
        containerColor = containerColor,
        contentColor = contentColor,
        borderColor = borderColor
    )
}

/**
 * Convenience overload of [TrakrIconOnlyChip] backed directly by a centralized [StyleKitIconToken].
 */
@Composable
fun TrakrIconOnlyChip(
    styleToken: StyleKitIconToken,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String = "",
    badgeCount: Int = 0,
    badgeTestTag: String? = null,
    enabled: Boolean = true,
    isActive: Boolean = false,
    isLoading: Boolean = false,
    size: Dp = TrakrStyle.TopBarControlHeight,
    iconSize: Dp = 16.dp,
    shape: Shape = CircleShape,
    containerColor: Color = if (isActive) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.82f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    },
    contentColor: Color = if (isActive) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    },
    borderColor: Color = if (isActive) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outline
    }
) {
    val legacyToken = TrakrIconToken.fromToken(styleToken.token)
    TrakrIconOnlyChip(
        icon = StyleKitIcons.vectorFor(styleToken),
        iconToken = legacyToken,
        contentDescription = contentDescription,
        onClick = onClick,
        modifier = modifier,
        testTag = testTag,
        badgeCount = badgeCount,
        badgeTestTag = badgeTestTag,
        enabled = enabled,
        isActive = isActive,
        isLoading = isLoading,
        size = size,
        iconSize = iconSize,
        shape = shape,
        containerColor = containerColor,
        contentColor = contentColor,
        borderColor = borderColor
    )
}

/**
 * Persistent inline TV search bar (never collapses into a circular icon).
 *
 * Android TV IME behavior:
 * - D-pad focus highlights the search bar with [tvFocusBorderOverlay] WITHOUT opening the soft
 *   keyboard.
 * - Clicking or pressing OK/Enter enters editing mode, focuses the underlying [BasicTextField],
 *   and explicitly opens the on-screen keyboard.
 * - Pressing Back or Done/Search (or navigating away) dismisses the keyboard cleanly and exits
 *   editing mode while keeping the full search bar inline.
 * - Clear (`✕`) and white-tinted Microphone (STT) icons remain embedded neatly inside the bar
 *   with crisp circular D-pad focus rings.
 */
@Composable
fun TrakrPersistentSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onVoiceMessage: (String) -> Unit,
    onSubmitSearch: (String) -> Unit = onQueryChange,
    placeholder: String = "Search",
    voicePrompt: String = "Say a movie or TV show title",
    onClearWhenEmpty: (() -> Unit)? = null,
    barTestTag: String = "trakr_search_bar",
    inputTestTag: String = "ember_search_input",
    clearTestTag: String = "ember_search_clear_button",
    micTestTag: String = "ember_voice_search_button",
    idleFocusRequester: AttachedFocusRequester = rememberAttachedFocusRequester(),
    inputFocusRequester: AttachedFocusRequester = rememberAttachedFocusRequester(),
    onSearchFocusHoldChanged: ((Boolean) -> Unit)? = null,
    onEditingStateChanged: ((Boolean) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val view = LocalView.current
    val keyboardController = LocalSoftwareKeyboardController.current
    var isEditing by remember { mutableStateOf(false) }
    var hasInputReceivedFocus by remember { mutableStateOf(false) }
    var pendingRestoreIdleFocus by remember { mutableStateOf(false) }
    var keyboardLaunchToken by remember { mutableIntStateOf(0) }
    var restoreIdleFocusToken by remember { mutableIntStateOf(0) }

    fun hideTvKeyboard() {
        keyboardController?.hide()
        val imm = context.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(view.windowToken, 0)
    }

    fun showTvKeyboardExplicitly() {
        keyboardController?.show()
        val imm = context.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.showSoftInput(view, InputMethodManager.SHOW_IMPLICIT)
    }

    fun beginEditing() {
        pendingRestoreIdleFocus = false
        onSearchFocusHoldChanged?.invoke(true)
        onEditingStateChanged?.invoke(true)
        if (!isEditing) {
            hasInputReceivedFocus = false
            isEditing = true
        }
        keyboardLaunchToken++
    }

    fun exitEditing(restoreFocusToBar: Boolean) {
        hideTvKeyboard()
        onEditingStateChanged?.invoke(false)
        if (isEditing) {
            if (restoreFocusToBar) {
                pendingRestoreIdleFocus = true
                onSearchFocusHoldChanged?.invoke(true)
            } else {
                pendingRestoreIdleFocus = false
                onSearchFocusHoldChanged?.invoke(false)
            }
            isEditing = false
            hasInputReceivedFocus = false
            if (restoreFocusToBar) {
                restoreIdleFocusToken++
            }
        } else if (restoreFocusToBar) {
            pendingRestoreIdleFocus = true
            onSearchFocusHoldChanged?.invoke(true)
            restoreIdleFocusToken++
        }
    }

    val preferredVoiceAppPackage = com.example.ember.LocalPreferredVoiceAppPackage.current

    val voiceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val normalized = com.example.ember.VoiceSearchHelper.extractSpokenQuery(result.data)
        if (normalized.isNotBlank()) {
            exitEditing(restoreFocusToBar = false)
            onQueryChange(normalized)
            onSubmitSearch(normalized)
        } else if (result.resultCode == android.app.Activity.RESULT_OK) {
            onVoiceMessage("Didn't catch that. Try speaking the title again.")
        }
    }

    fun launchVoiceRecognition() {
        exitEditing(restoreFocusToBar = false)
        val launched = com.example.ember.VoiceSearchHelper.launchWithFallback(
            context = context,
            prompt = voicePrompt,
            preferredPackage = preferredVoiceAppPackage,
            launcher = { intent ->
                if (!com.example.ember.VoiceSearchHelper.resolveActivityExists(context, intent)) {
                    throw ActivityNotFoundException("No speech recognizer activity resolved")
                }
                voiceLauncher.launch(intent)
            }
        )
        if (!launched) {
            onVoiceMessage("Voice search is not available on this device.")
        }
    }

    // Dismiss keyboard & exit editing cleanly on Back without leaving the screen.
    BackHandler(enabled = isEditing) {
        exitEditing(restoreFocusToBar = true)
    }

    // Only focus the live BasicTextField & open the soft keyboard when explicitly activated.
    LaunchedEffect(keyboardLaunchToken) {
        if (keyboardLaunchToken > 0 && isEditing) {
            var focused = false
            repeat(4) {
                withFrameNanos { }
                if (!focused && inputFocusRequester.isAttached) {
                    focused = inputFocusRequester.safeRequestFocus()
                }
            }
            showTvKeyboardExplicitly()
            withFrameNanos { }
            if (!pendingRestoreIdleFocus) {
                onSearchFocusHoldChanged?.invoke(false)
            }
        }
    }

    LaunchedEffect(restoreIdleFocusToken) {
        if (restoreIdleFocusToken > 0 && !isEditing) {
            var restored = false
            repeat(4) {
                withFrameNanos { }
                if (!restored && idleFocusRequester.isAttached) {
                    restored = idleFocusRequester.safeRequestFocus()
                }
            }
            pendingRestoreIdleFocus = false
            onSearchFocusHoldChanged?.invoke(false)
        }
    }

    val idleInteraction = remember { MutableInteractionSource() }
    val idleFocused by idleInteraction.collectIsFocusedAsState()
    val inputInteraction = remember { MutableInteractionSource() }
    val inputFocused by inputInteraction.collectIsFocusedAsState()
    val isFieldFocused = if (isEditing) inputFocused else idleFocused
    val searchShape = RoundedCornerShape(18.dp)

    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        Surface(
            shape = searchShape,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(
                width = 1.dp,
                color = if (isFieldFocused) Color.Transparent else MaterialTheme.colorScheme.outline
            ),
            modifier = modifier
                .height(TrakrStyle.TopBarControlHeight)
                .widthIn(min = 210.dp, max = 300.dp)
                .tvFocusBorderOverlay(focused = isFieldFocused, shape = searchShape, focusScale = 1.0f)
                .testTag(barTestTag)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 10.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = TrakrIcons.Search,
                    contentDescription = null,
                    tint = if (isFieldFocused) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.size(15.dp)
                )

                if (!isEditing) {
                    Box(
                        contentAlignment = Alignment.CenterStart,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .attachSafeFocusRequester(idleFocusRequester)
                            .onPreviewKeyEvent { ev ->
                                if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when (ev.key) {
                                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                                        beginEditing()
                                        true
                                    }
                                    Key.Search, Key.VoiceAssist -> {
                                        launchVoiceRecognition()
                                        true
                                    }
                                    else -> false
                                }
                            }
                            .clickable(
                                interactionSource = idleInteraction,
                                indication = null,
                                onClick = { beginEditing() }
                            )
                            .semantics { contentDescription = placeholder }
                            .testTag(inputTestTag)
                    ) {
                        Text(
                            text = query.ifEmpty { placeholder },
                            style = MaterialTheme.typography.labelMedium,
                            color = if (query.isEmpty()) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    BasicTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        interactionSource = inputInteraction,
                        textStyle = MaterialTheme.typography.labelMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                val normalized = com.example.data.repository.VoiceSearchNormalizer.normalize(query)
                                if (normalized != query) onQueryChange(normalized)
                                onSubmitSearch(normalized)
                                exitEditing(restoreFocusToBar = true)
                            },
                            onDone = {
                                val normalized = com.example.data.repository.VoiceSearchNormalizer.normalize(query)
                                if (normalized != query) onQueryChange(normalized)
                                onSubmitSearch(normalized)
                                exitEditing(restoreFocusToBar = true)
                            }
                        ),
                        decorationBox = { innerTextField ->
                            Box(
                                contentAlignment = Alignment.CenterStart,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                if (query.isEmpty()) {
                                    Text(
                                        text = placeholder,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                innerTextField()
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .attachSafeFocusRequester(inputFocusRequester)
                            .onFocusChanged { focusState ->
                                if (focusState.isFocused) {
                                    hasInputReceivedFocus = true
                                } else if (hasInputReceivedFocus && isEditing && !pendingRestoreIdleFocus) {
                                    exitEditing(restoreFocusToBar = false)
                                }
                            }
                            .onPreviewKeyEvent { ev ->
                                when {
                                    ev.type == KeyEventType.KeyDown &&
                                        (ev.key == Key.Search || ev.key == Key.VoiceAssist) -> {
                                        launchVoiceRecognition()
                                        true
                                    }
                                    ev.type == KeyEventType.KeyDown && ev.key == Key.Back -> {
                                        exitEditing(restoreFocusToBar = true)
                                        true
                                    }
                                    ev.type == KeyEventType.KeyDown &&
                                        (ev.key == Key.DirectionCenter || ev.key == Key.Enter || ev.key == Key.NumPadEnter) -> {
                                        showTvKeyboardExplicitly()
                                        true
                                    }
                                    else -> false
                                }
                            }
                            .testTag(inputTestTag)
                    )
                }

                // Embedded Clear (✕) icon inside persistent search bar
                val clearInteraction = remember { MutableInteractionSource() }
                val clearFocused by clearInteraction.collectIsFocusedAsState()
                Surface(
                    onClick = {
                        exitEditing(restoreFocusToBar = false)
                        if (query.isNotEmpty()) {
                            onQueryChange("")
                            onSubmitSearch("")
                        } else {
                            onClearWhenEmpty?.invoke()
                        }
                    },
                    interactionSource = clearInteraction,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .size(26.dp)
                        .tvFocusBorderOverlay(focused = clearFocused, shape = CircleShape, focusScale = 1.0f)
                        .testTag(clearTestTag)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = TrakrIcons.Clear,
                            contentDescription = "Clear search",
                            tint = Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }

                // Embedded white-tinted Microphone (STT) icon inside persistent search bar
                val micInteraction = remember { MutableInteractionSource() }
                val micFocused by micInteraction.collectIsFocusedAsState()
                Surface(
                    onClick = { launchVoiceRecognition() },
                    interactionSource = micInteraction,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .size(26.dp)
                        .tvFocusBorderOverlay(focused = micFocused, shape = CircleShape, focusScale = 1.0f)
                        .testTag(micTestTag)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = TrakrIcons.Mic,
                            contentDescription = "Voice search",
                            tint = Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Option entry for [TrakrDropdownSelector].
 */
data class TrakrDropdownOption(
    val id: String,
    val label: String,
    val subtitle: String? = null,
    val count: Int? = null,
    val leadingIcon: ImageVector? = null
)

/**
 * `@trakrstyle` D-pad-friendly TV Dropdown selector:
 * - Renders a clean pill button showing the currently selected option + chevron.
 * - Clicking opens a modal selection list; **focusing options never mutates state** —
 *   selection only updates when the user explicitly clicks/selects an option.
 */
@Composable
fun TrakrDropdownSelector(
    dialogTitle: String,
    selectedLabel: String,
    options: List<TrakrDropdownOption>,
    selectedId: String?,
    onSelect: (TrakrDropdownOption) -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    isHighlighted: Boolean = false,
    height: Dp = TrakrStyle.TopBarControlHeight,
    shape: Shape = TrakrStyle.ChipShape,
    triggerTestTag: String = "trakr_dropdown_trigger",
    dialogTestTag: String = "trakr_dropdown_dialog",
    optionTestTagPrefix: String = "trakr_dropdown_option",
    focusRequester: FocusRequester? = null,
    secondaryActionLabel: String? = null,
    secondaryActionTestTag: String = "trakr_dropdown_secondary_action",
    onSecondaryAction: (() -> Unit)? = null,
    dialogMessage: String? = null,
    dialogMessageTestTag: String = "trakr_dropdown_dialog_message",
    hideOptionChipsInDialog: Boolean = false
) {
    var expanded by remember { mutableStateOf(false) }
    val triggerInteraction = remember { MutableInteractionSource() }
    val triggerFocused by triggerInteraction.collectIsFocusedAsState()

    com.example.ember.ui.UnscaledChipScope {
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
            Surface(
                onClick = {
                    if (options.isNotEmpty() || !dialogMessage.isNullOrBlank() || onSecondaryAction != null) {
                        expanded = true
                    }
                },
                interactionSource = triggerInteraction,
                shape = shape,
                color = if (isHighlighted) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f)
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
                border = BorderStroke(
                    width = 1.dp,
                    color = when {
                        triggerFocused -> Color.Transparent
                        isHighlighted -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.outline
                    }
                ),
                modifier = modifier
                    .height(height)
                    .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                    .tvFocusBorderOverlay(focused = triggerFocused, shape = shape, focusScale = 1.0f)
                    .testTag(triggerTestTag)
            ) {
                Row(
                    modifier = Modifier
                        .padding(horizontal = 11.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
                ) {
                    if (leadingIcon != null) {
                        Icon(
                            imageVector = leadingIcon,
                            contentDescription = null,
                            tint = if (isHighlighted) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    Text(
                        text = selectedLabel,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isHighlighted) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Icon(
                        imageVector = TrakrIcons.Dropdown,
                        contentDescription = "Open $dialogTitle",
                        tint = if (isHighlighted) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }

    if (expanded) {
        BackHandler(enabled = true) { expanded = false }
        val showOptionChips = !hideOptionChipsInDialog && options.isNotEmpty()
        val optionFocusRequesters = remember(options) {
            options.associate { it.id to FocusRequester() }
        }
        val closeButtonFocusRequester = remember { FocusRequester() }
        LaunchedEffect(expanded, showOptionChips) {
            if (showOptionChips) {
                val targetId = selectedId?.takeIf { id -> options.any { it.id == id } }
                    ?: options.firstOrNull()?.id
                if (targetId != null) {
                    optionFocusRequesters[targetId].safeRequestFocusAfterFrame()
                }
            } else {
                closeButtonFocusRequester.safeRequestFocusAfterFrame()
            }
        }

        AlertDialog(
            onDismissRequest = { expanded = false },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = TrakrStyle.DialogShape,
            modifier = Modifier.testTag(dialogTestTag),
            title = {
                Text(
                    text = dialogTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (!dialogMessage.isNullOrBlank()) {
                        Text(
                            text = dialogMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag(dialogMessageTestTag)
                        )
                    }
                    if (showOptionChips) {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 360.dp)
                                .focusGroup()
                        ) {
                            items(options, key = { it.id }) { option ->
                        val isSelected = option.id == selectedId
                        val rowInteraction = remember { MutableInteractionSource() }
                        val rowFocused by rowInteraction.collectIsFocusedAsState()
                        val rowShape = TrakrStyle.ChipShape
                        Surface(
                            onClick = {
                                expanded = false
                                onSelect(option)
                            },
                            interactionSource = rowInteraction,
                            shape = rowShape,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                            border = BorderStroke(
                                width = 1.dp,
                                color = when {
                                    rowFocused -> Color.Transparent
                                    isSelected -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 42.dp)
                                .then(
                                    optionFocusRequesters[option.id]?.let {
                                        Modifier.focusRequester(it)
                                    } ?: Modifier
                                )
                                .tvFocusBorderOverlay(focused = rowFocused, shape = rowShape, focusScale = 1.0f)
                                .testTag("${optionTestTagPrefix}_${option.id}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    option.leadingIcon?.let { icon ->
                                        Icon(
                                            imageVector = icon,
                                            contentDescription = null,
                                            tint = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        val displayText = if (option.count != null && option.count > 0) {
                                            "${option.label} (${option.count})"
                                        } else {
                                            option.label
                                        }
                                        Text(
                                            text = displayText,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (!option.subtitle.isNullOrBlank()) {
                                            Text(
                                                text = option.subtitle,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                                if (isSelected) {
                                    Icon(
                                        imageVector = TrakrIcons.Check,
                                        contentDescription = "Selected",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }
                        }
                    }
                        }
                    }
                }
            },
            dismissButton = if (!secondaryActionLabel.isNullOrBlank() && onSecondaryAction != null) {
                {
                    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                        val secInteraction = remember { MutableInteractionSource() }
                        val secFocused by secInteraction.collectIsFocusedAsState()
                        Surface(
                            onClick = {
                                expanded = false
                                onSecondaryAction()
                            },
                            interactionSource = secInteraction,
                            shape = TrakrStyle.ChipShape,
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f),
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (secFocused) Color.Transparent else MaterialTheme.colorScheme.secondary
                            ),
                            modifier = Modifier
                                .heightIn(min = 40.dp)
                                .tvFocusBorderOverlay(focused = secFocused, shape = TrakrStyle.ChipShape, focusScale = 1.0f)
                                .testTag(secondaryActionTestTag)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = secondaryActionLabel,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                    }
                }
            } else {
                null
            },
            confirmButton = {
                CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                    TextButton(
                        onClick = { expanded = false },
                        shape = TrakrStyle.ChipShape,
                        modifier = Modifier
                            .heightIn(min = 40.dp)
                            .focusRequester(closeButtonFocusRequester)
                            .tvSelectionOutline(shape = TrakrStyle.ChipShape, focusScale = 1.0f)
                    ) {
                        Text("Close")
                    }
                }
            }
        )
    }
}

/**
 * `@trakrstyle` badge displaying the originating streaming service / broadcast network
 * (e.g., Disney+, CBS, Hulu, Hallmark) across hero bars and the Calendar item info pane.
 */
@Composable
fun TrakrOriginatingServiceBadge(
    serviceName: String,
    modifier: Modifier = Modifier,
    testTag: String = "originating_service_badge"
) {
    val clean = serviceName.trim()
    if (clean.isEmpty()) return
    com.example.ember.ui.UnscaledChipScope {
        Surface(
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f),
            shape = TrakrStyle.BadgeShape,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.7f)),
            modifier = modifier
                .height(TrakrStyle.MetadataChipHeight)
                .testTag(testTag)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = TrakrIcons.Service,
                    contentDescription = "Originating service",
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(12.dp)
                )
                Text(
                    text = clean,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Formats integer vote counts compactly (e.g. `12500 -> "12.5K"`, `1420000 -> "1.4M"`, `842 -> "842"`).
 */
fun formatCompactVoteCount(votes: Int?): String {
    val count = votes ?: return ""
    if (count <= 0) return ""
    return when {
        count >= 1_000_000 -> String.format(java.util.Locale.US, "%.1fM", count / 1_000_000.0).replace(".0M", "M")
        count >= 1_000 -> String.format(java.util.Locale.US, "%.1fK", count / 1_000.0).replace(".0K", "K")
        else -> count.toString()
    }
}

/**
 * Normalizes raw OMDb/TMDB vote strings (e.g., `"1,234,567"`, `"42.1K"`, `"N/A"`) into a clean display label.
 */
fun normalizeVoteCountLabel(rawVotes: String?, fallbackIntVotes: Int? = null): String {
    val trimmed = rawVotes?.trim().orEmpty()
    if (trimmed.isNotBlank() && !trimmed.equals("N/A", ignoreCase = true) && trimmed != "0") {
        val numeric = trimmed.replace(",", "").toIntOrNull()
        if (numeric != null) return formatCompactVoteCount(numeric)
        return trimmed
    }
    return formatCompactVoteCount(fallbackIntVotes)
}

/**
 * Formats the global IMDb chip text WITHOUT literal "IMDb": numeric score + optional `(vote count)`.
 * Example: `"8.7 (142.3K)"` or `"8.7"`.
 */
fun formatImdbRatingWithVotes(rating: String, votes: String = ""): String {
    val cleanRating = rating.trim()
        .removePrefix("IMDb")
        .removePrefix("IMDB")
        .removePrefix("imdb")
        .trim()
    if (cleanRating.isBlank() || cleanRating.equals("N/A", ignoreCase = true)) return ""
    val cleanVotes = normalizeVoteCountLabel(votes)
    return if (cleanVotes.isNotBlank()) "$cleanRating ($cleanVotes)" else cleanRating
}

/**
 * Global IMDb rating chip rendering ONLY gold star icon + numeric rating + `(vote count)`
 * without any literal "IMDb" prefix text.
 */
@Composable
fun TrakrImdbRatingChip(
    rating: String,
    votes: String = "",
    modifier: Modifier = Modifier,
    testTag: String = "imdb_rating_chip",
    height: Dp = TrakrStyle.MetadataChipHeight
) {
    val displayText = remember(rating, votes) { formatImdbRatingWithVotes(rating, votes) }
    if (displayText.isBlank()) return
    val imdbGold = Color(0xFFF5C518)
    com.example.ember.ui.UnscaledChipScope {
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f),
            shape = TrakrStyle.BadgeShape,
            border = BorderStroke(1.dp, imdbGold.copy(alpha = 0.65f)),
            modifier = modifier
                .height(height)
                .semantics(mergeDescendants = true) {
                    contentDescription = "Rating $displayText"
                }
                .testTag(testTag)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                StyleKitIcon(
                    token = StyleKitIconToken.STAR,
                    contentDescription = null,
                    tint = imdbGold,
                    modifier = Modifier.size(11.dp)
                )
                Text(
                    text = displayText,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Determines whether a movie should show the comedy-and-tragedy theater masks badge
 * (theatrical release not available on Heat VOD / VOD Ultra).
 */
fun isTheatricalOnlyMovie(
    isShow: Boolean,
    availableOnVseeBox: Boolean,
    catalogStatus: String? = null,
    movieStatus: String? = null,
    isTheatreCategory: Boolean = false
): Boolean {
    if (isShow || availableOnVseeBox) return false
    val statusCombined = "${catalogStatus.orEmpty()} ${movieStatus.orEmpty()}".lowercase(java.util.Locale.US)
    if (statusCombined.contains("streaming") ||
        statusCombined.contains("heat vod") ||
        statusCombined.contains("vod ultra") ||
        Regex("\\bvod\\b").containsMatchIn(statusCombined) ||
        statusCombined.contains("digital")
    ) {
        return false
    }
    if (isTheatreCategory) return true
    if (statusCombined.contains("theatr") || statusCombined.contains("theater") || statusCombined.contains("cinema")) {
        return true
    }
    return false
}

/**
 * Comedy-and-tragedy theater masks badge (`R.drawable.ic_theatrical_masks`) indicating a theatrical
 * (non-VOD) movie release on posters, chips, and hero bars.
 */
@Composable
fun TheatricalReleaseBadge(
    modifier: Modifier = Modifier,
    compactIconOnly: Boolean = false,
    label: String = "In Theatres",
    testTag: String = "theatrical_masks_badge"
) {
    val theaterGold = Color(0xFFFFD54F)
    com.example.ember.ui.UnscaledChipScope {
        Surface(
            color = Color(0xFF1F1A2E).copy(alpha = 0.94f),
            shape = TrakrStyle.BadgeShape,
            border = BorderStroke(1.dp, theaterGold.copy(alpha = 0.72f)),
            modifier = modifier
                .then(if (compactIconOnly) Modifier.size(20.dp) else Modifier.height(TrakrStyle.MetadataChipHeight))
                .semantics(mergeDescendants = true) {
                    contentDescription = "Theatrical release"
                }
                .testTag(testTag)
        ) {
            if (compactIconOnly) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_theatrical_masks),
                        contentDescription = null,
                        tint = Color.Unspecified,
                        modifier = Modifier.size(14.dp)
                    )
                }
            } else {
                Row(
                    modifier = Modifier.padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_theatrical_masks),
                        contentDescription = null,
                        tint = Color.Unspecified,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        fontWeight = FontWeight.Bold,
                        color = theaterGold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

