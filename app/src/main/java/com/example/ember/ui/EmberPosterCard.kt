package com.example.ember.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.example.ember.EmberCard
import com.example.ui.components.tvFocusBorderOverlay
import com.example.ui.theme.TrakrIconToken
import com.example.ui.theme.TrakrIcons
import com.example.ui.theme.TrakrStyleIcon

private val UnwatchedBadgeGold = Color(0xFFF59E0B)
private val UnwatchedBadgeInk = Color(0xFF1F1300)
private val WatchedBadgeEmerald = Color(0xFF10B981)
private const val OK_LONG_PRESS_THRESHOLD_MS = 450L

/**
 * Unified Media Card following Mixed Card Ratios & Rule of 3:
 * - Continue Watching (`landscapeMode = true`): 16:9 landscape still/backdrop.
 * - Standard Rails & Grids (`landscapeMode = false`): 2:3 vertical poster.
 * - Maximum 3 primary visual elements on standard cards:
 *   1) Poster / Still Art
 *   2) Top-right available-only unwatched episode pill OR watched checkmark
 *   3) Bottom Trakt Violet % watched progress bar (when partial progress exists)
 * - Supports D-pad Long-Press OK (`Key.DirectionCenter`/`Key.Enter` hold or long-click)
 *   to open the Quick Action Menu (`Mark Watched`, `+ Watchlist`, `Watch on Heat VOD`, `Watch on VOD Ultra`).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun EmberPosterCard(
    card: EmberCard,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    posterUrlOverride: String? = null,
    badgeText: String? = null,
    subtitleOverride: String? = null,
    unwatchedCount: Int = 0,
    progressFraction: Float = 0f,
    isWatched: Boolean = false,
    isInWatchlist: Boolean = false,
    compact: Boolean = false,
    milestoneBadgeText: String? = null,
    onFocused: (() -> Unit)? = null,
    landscapeMode: Boolean = false,
    landscapeImageUrl: String? = null,
    onLongPress: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val cornerRadius = if (compact) 10.dp else 14.dp
    val shape = RoundedCornerShape(cornerRadius)
    val artworkUrl = remember(landscapeMode, landscapeImageUrl, posterUrlOverride, card.poster) {
        if (landscapeMode) {
            EmberCard.resolvePosterUrl(landscapeImageUrl ?: posterUrlOverride ?: card.poster, width = 500)
        } else {
            EmberCard.resolvePosterUrl(posterUrlOverride ?: card.poster, width = 342)
        }
    }
    var imageFailed by remember(artworkUrl) { mutableStateOf(false) }

    // D-pad OK / Enter long-press tracker
    var okDownTimeMs by remember { mutableLongStateOf(0L) }
    var okLongPressFired by remember { mutableStateOf(false) }
    var wasFocused by remember { mutableStateOf(false) }

    val keyModifier = if (onLongPress != null) {
        Modifier.onPreviewKeyEvent { ev ->
            val isOk = ev.key == Key.DirectionCenter || ev.key == Key.Enter || ev.key == Key.NumPadEnter
            if (!isOk) return@onPreviewKeyEvent false
            when (ev.type) {
                KeyEventType.KeyDown -> {
                    val nativeRepeat = ev.nativeKeyEvent.repeatCount
                    if (nativeRepeat == 0) {
                        okDownTimeMs = System.currentTimeMillis()
                        okLongPressFired = false
                        false
                    } else if (!okLongPressFired && (nativeRepeat >= 2 || (System.currentTimeMillis() - okDownTimeMs) >= OK_LONG_PRESS_THRESHOLD_MS)) {
                        okLongPressFired = true
                        if (!wasFocused && !isFocused) {
                            onFocused?.invoke()
                        }
                        onLongPress()
                        true
                    } else {
                        okLongPressFired
                    }
                }
                KeyEventType.KeyUp -> {
                    val wasLong = okLongPressFired
                    okDownTimeMs = 0L
                    okLongPressFired = false
                    wasLong // Swallow KeyUp if long-press menu was triggered
                }
                else -> false
            }
        }
    } else {
        Modifier
    }

    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (isFocused) Color.Transparent else MaterialTheme.colorScheme.outline
        ),
        modifier = modifier
            .fillMaxWidth()
            .then(keyModifier)
            .onFocusChanged { focusState ->
                val nowFocused = focusState.isFocused
                if (nowFocused && !wasFocused) {
                    onFocused?.invoke()
                }
                wasFocused = nowFocused
            }
            .tvFocusBorderOverlay(
                focused = isFocused,
                shape = shape,
                focusedStrokeWidth = 2.5.dp,
                focusScale = 1.0f
            )
            .clip(shape)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = {
                    if (!wasFocused && !isFocused) {
                        onFocused?.invoke()
                    }
                    onClick()
                },
                onLongClick = onLongPress?.let { handler ->
                    {
                        if (!wasFocused && !isFocused) {
                            onFocused?.invoke()
                        }
                        handler()
                    }
                }
            )
            .testTag("poster_card_${card.key}")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(if (landscapeMode) 16f / 9f else 2f / 3f)
                    .clip(RoundedCornerShape(topStart = cornerRadius, topEnd = cornerRadius))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.surfaceVariant,
                                MaterialTheme.colorScheme.surface
                            )
                        )
                    )
                    .then(
                        if (landscapeMode) Modifier.testTag("poster_card_landscape_${card.key}")
                        else Modifier.testTag("poster_card_portrait_${card.key}")
                    )
            ) {
                // Element 1: Poster or 16:9 Still Artwork
                if (!artworkUrl.isNullOrBlank() && !imageFailed) {
                    val request = remember(context, artworkUrl, landscapeMode) {
                        ImageRequest.Builder(context)
                            .data(artworkUrl)
                            .size(
                                width = if (landscapeMode) 500 else 342,
                                height = if (landscapeMode) 281 else 513
                            )
                            .memoryCacheKey(artworkUrl)
                            .diskCacheKey(artworkUrl)
                            .memoryCachePolicy(CachePolicy.ENABLED)
                            .diskCachePolicy(CachePolicy.ENABLED)
                            .crossfade(150)
                            .build()
                    }
                    AsyncImage(
                        model = request,
                        contentDescription = card.title,
                        contentScale = ContentScale.Crop,
                        onError = { imageFailed = true },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.36f),
                                        MaterialTheme.colorScheme.surfaceVariant,
                                        MaterialTheme.colorScheme.surface
                                    )
                                )
                            )
                            .padding(if (compact) 6.dp else 10.dp)
                            .testTag("poster_fallback_${card.key}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 8.dp)
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                                shape = RoundedCornerShape(50),
                                border = BorderStroke(
                                    width = 1.dp,
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                                )
                            ) {
                                Icon(
                                    imageVector = if (card.isShow) TrakrIcons.TvShow else TrakrIcons.Movie,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .padding(if (compact) 5.dp else 8.dp)
                                        .size(if (compact) 16.dp else 24.dp)
                                )
                            }
                            if (card.title.isNotBlank()) {
                                Text(
                                    text = card.title,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontSize = if (compact) 9.sp else 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = Color.White.copy(alpha = 0.92f),
                                    textAlign = TextAlign.Center,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // Conditional Top-Left Special Flags (ONLY when CAM, Calendar Milestone, Continue Watching Episode Tag, or non-Streaming-Now status is present)
                val statusTag = remember(card.catalogStatus) {
                    card.catalogStatus?.takeIf {
                        it.isNotBlank() && !it.equals(
                            com.example.data.repository.VSeeBoxCatalogCrossReferencer.STATUS_STREAMING_NOW,
                            ignoreCase = true
                        )
                    }
                }
                if (card.isCamRelease || !milestoneBadgeText.isNullOrBlank() || (!badgeText.isNullOrBlank() && landscapeMode) || statusTag != null) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(if (compact) 4.dp else 6.dp)
                    ) {
                        UnscaledChipScope {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                if (card.isCamRelease) {
                                    Surface(
                                        color = Color(0xFFDC2626),
                                        shape = RoundedCornerShape(4.dp),
                                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.85f)),
                                        shadowElevation = 2.dp,
                                        modifier = Modifier.testTag("cam_badge_${card.key}")
                                    ) {
                                        Text(
                                            text = "CAM",
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = if (compact) 8.sp else 9.5.sp,
                                                fontWeight = FontWeight.ExtraBold
                                            ),
                                            color = Color.White,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                                if (!milestoneBadgeText.isNullOrBlank()) {
                                    val milestoneBg = when {
                                        milestoneBadgeText.contains("SERIES PREMIERE", ignoreCase = true) -> Color(0xFF059669)
                                        milestoneBadgeText.contains("SEASON PREMIERE", ignoreCase = true) -> Color(0xFF0284C7)
                                        milestoneBadgeText.contains("SERIES FINALE", ignoreCase = true) -> Color(0xFFDC2626)
                                        milestoneBadgeText.contains("SEASON FINALE", ignoreCase = true) -> Color(0xFFD97706)
                                        else -> MaterialTheme.colorScheme.tertiary
                                    }
                                    Surface(
                                        color = milestoneBg.copy(alpha = 0.95f),
                                        shape = RoundedCornerShape(4.dp),
                                        modifier = Modifier.testTag("milestone_badge_${card.key}")
                                    ) {
                                        Text(
                                            text = milestoneBadgeText,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = if (compact) 7.sp else 9.sp,
                                                fontWeight = FontWeight.ExtraBold
                                            ),
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                        )
                                    }
                                } else if (!badgeText.isNullOrBlank() && landscapeMode) {
                                    Surface(
                                        color = Color(0xCC0E1014),
                                        shape = RoundedCornerShape(5.dp),
                                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
                                    ) {
                                        Text(
                                            text = badgeText,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.SemiBold
                                            ),
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                } else if (statusTag != null) {
                                    Surface(
                                        color = Color(0xFFD97706).copy(alpha = 0.92f),
                                        shape = RoundedCornerShape(4.dp),
                                        modifier = Modifier.testTag("status_badge_${card.key}")
                                    ) {
                                        Text(
                                            text = statusTag,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = if (compact) 7.sp else 8.5.sp,
                                                fontWeight = FontWeight.Bold
                                            ),
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Element 2: Top-Right Fixed-Bounds Watchlist Icon Badge + Watched Checkmark / Show-Only Unwatched Pill
                val showUnwatchedPill = !isWatched && card.isShow && unwatchedCount > 0
                if (isInWatchlist || isWatched || showUnwatchedPill) {
                    val iconBadgeSize = if (compact) 18.dp else 24.dp
                    val unwatchedPillWidth = if (compact) 26.dp else 32.dp
                    val unwatchedPillHeight = if (compact) 18.dp else 22.dp
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(if (compact) 4.dp else 6.dp)
                    ) {
                        UnscaledChipScope {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (isInWatchlist) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.94f),
                                        shape = RoundedCornerShape(6.dp),
                                        shadowElevation = 2.dp,
                                        modifier = Modifier
                                            .size(iconBadgeSize)
                                            .testTag("watchlist_badge_${card.key}")
                                    ) {
                                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                            TrakrStyleIcon(
                                                token = TrakrIconToken.WATCHLIST_FILLED,
                                                contentDescription = "In Watchlist",
                                                tint = MaterialTheme.colorScheme.onPrimary,
                                                modifier = Modifier.size(if (compact) 11.dp else 14.dp)
                                            )
                                        }
                                    }
                                }
                                if (isWatched) {
                                    Surface(
                                        color = WatchedBadgeEmerald.copy(alpha = 0.94f),
                                        shape = RoundedCornerShape(6.dp),
                                        shadowElevation = 2.dp,
                                        modifier = Modifier
                                            .size(iconBadgeSize)
                                            .testTag("watched_badge_${card.key}")
                                    ) {
                                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                            TrakrStyleIcon(
                                                token = TrakrIconToken.WATCHED,
                                                contentDescription = "Watched",
                                                tint = Color.White,
                                                modifier = Modifier.size(if (compact) 11.dp else 14.dp)
                                            )
                                        }
                                    }
                                } else if (showUnwatchedPill) {
                                    Surface(
                                        color = UnwatchedBadgeGold,
                                        shape = RoundedCornerShape(6.dp),
                                        shadowElevation = 2.dp,
                                        modifier = Modifier
                                            .width(unwatchedPillWidth)
                                            .height(unwatchedPillHeight)
                                            .testTag("unwatched_badge_${card.key}")
                                    ) {
                                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                            Text(
                                                text = if (unwatchedCount > 99) "99+" else unwatchedCount.toString(),
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontSize = if (compact) 8.5.sp else 10.sp,
                                                    fontWeight = FontWeight.ExtraBold
                                                ),
                                                color = UnwatchedBadgeInk,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Element 2.5: Bottom-Left Comedy/Tragedy Theatrical Masks Badge for non-VOD theatrical movies
                val showTheatricalMasks = remember(card.isShow, card.availableOnVseeBox, card.catalogStatus) {
                    com.example.ui.theme.isTheatricalOnlyMovie(
                        isShow = card.isShow,
                        availableOnVseeBox = card.availableOnVseeBox,
                        catalogStatus = card.catalogStatus
                    )
                }
                if (showTheatricalMasks) {
                    com.example.ui.theme.TheatricalReleaseBadge(
                        compactIconOnly = true,
                        testTag = "theatrical_badge_${card.key}",
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(if (compact) 4.dp else 6.dp)
                    )
                }

                // Element 3: Bottom Trakt Violet % Watched Progress Bar (Movies & Partially Watched Episodes)
                if (!isWatched && progressFraction > 0.01f && progressFraction < 0.995f) {
                    LinearProgressIndicator(
                        progress = { progressFraction.coerceIn(0f, 1f) },
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = Color.Black.copy(alpha = 0.60f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(if (landscapeMode) 4.dp else if (compact) 3.dp else 4.dp)
                            .align(Alignment.BottomCenter)
                            .testTag("progress_bar_${card.key}")
                    )
                }
            }

            // Clean compact footer: Title + Subtitle/Year
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = if (compact) 6.dp else 10.dp,
                        vertical = if (compact) 4.dp else 7.dp
                    ),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Text(
                    text = card.title,
                    style = if (landscapeMode) {
                        MaterialTheme.typography.labelLarge
                    } else if (compact) {
                        MaterialTheme.typography.labelMedium.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                    } else {
                        MaterialTheme.typography.titleSmall
                    },
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val meta = remember(subtitleOverride, card.year, card.isShow) {
                    subtitleOverride?.takeIf { it.isNotBlank() }
                        ?: card.year?.toString()?.takeIf { it.isNotBlank() }
                        ?: if (card.isShow) "TV Show" else "Movie"
                }
                val isFutureMetaDate = remember(meta, card.releaseDate, card.year) {
                    com.example.data.repository.WatchProgressRepository.isFutureReleaseDate(
                        rawDate = meta,
                        fallbackYear = if (meta == card.year?.toString()) card.year else null
                    )
                }
                Text(
                    text = meta,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = if (compact && !landscapeMode) 8.5.sp else 11.sp
                    ),
                    color = if (isFutureMetaDate) com.example.ui.theme.FutureReleaseDateGold else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
