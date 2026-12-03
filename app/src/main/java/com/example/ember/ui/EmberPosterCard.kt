package com.example.ember.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.ember.EmberCard
import com.example.ui.components.tvFocusBorderOverlay

private val UnwatchedBadgeGold = Color(0xFFF59E0B)
private val UnwatchedBadgeInk = Color(0xFF1F1300)
private val WatchedBadgeEmerald = Color(0xFF10B981)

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
    compact: Boolean = false,
    milestoneBadgeText: String? = null,
    onFocused: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val cornerRadius = if (compact) 8.dp else 14.dp
    val shape = RoundedCornerShape(cornerRadius)
    val posterUrl = remember(posterUrlOverride, card.poster) {
        EmberCard.resolvePosterUrl(posterUrlOverride ?: card.poster, width = 342)
    }
    var imageFailed by remember(posterUrl) { mutableStateOf(false) }

    LaunchedEffect(isFocused) {
        if (isFocused) {
            onFocused?.invoke()
        }
    }

    Card(
        onClick = {
            onFocused?.invoke()
            onClick()
        },
        interactionSource = interactionSource,
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { focusState ->
                if (focusState.isFocused || focusState.hasFocus) {
                    onFocused?.invoke()
                }
            }
            .tvFocusBorderOverlay(
                focused = isFocused,
                shape = shape,
                focusedStrokeWidth = if (compact) 2.dp else 3.dp
            )
            .testTag("poster_card_${card.key}")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(topStart = cornerRadius, topEnd = cornerRadius))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.surfaceVariant,
                                MaterialTheme.colorScheme.surface
                            )
                        )
                    )
            ) {
                if (!posterUrl.isNullOrBlank() && !imageFailed) {
                    val request = remember(context, posterUrl) {
                        ImageRequest.Builder(context)
                            .data(posterUrl)
                            .crossfade(true)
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
                    // Clean styled poster fallback card when TMDB has no artwork
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f),
                                        MaterialTheme.colorScheme.surfaceVariant,
                                        MaterialTheme.colorScheme.surface
                                    )
                                )
                            )
                            .padding(if (compact) 5.dp else 10.dp)
                            .testTag("poster_fallback_${card.key}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 8.dp)
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(50),
                                border = BorderStroke(
                                    width = 1.dp,
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                                )
                            ) {
                                Icon(
                                    imageVector = if (card.isShow) Icons.Default.Tv else Icons.Default.Movie,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .padding(if (compact) 5.dp else 9.dp)
                                        .size(if (compact) 16.dp else 26.dp)
                                )
                            }
                            if (card.title.isNotBlank()) {
                                Text(
                                    text = card.title,
                                    style = if (compact) {
                                        MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 8.5.sp,
                                            lineHeight = 10.5.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    } else {
                                        MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                                    },
                                    color = Color.White.copy(alpha = 0.92f),
                                    textAlign = TextAlign.Center,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // Subtle bottom scrim for crisp overlays
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))
                            )
                        )
                        .padding(
                            horizontal = if (compact) 4.dp else 8.dp,
                            vertical = if (compact) 2.dp else 6.dp
                        )
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        card.imdb?.takeIf { it > 0 }?.let { score ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Star,
                                    contentDescription = "IMDb rating",
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(if (compact) 9.dp else 13.dp)
                                )
                                Text(
                                    text = String.format("%.1f", score),
                                    style = if (compact) {
                                        MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp)
                                    } else {
                                        MaterialTheme.typography.labelSmall
                                    },
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        } ?: Text(
                            text = if (card.isShow) "TV" else "MOVIE",
                            style = if (compact) {
                                MaterialTheme.typography.labelSmall.copy(fontSize = 7.sp)
                            } else {
                                MaterialTheme.typography.labelSmall
                            },
                            color = Color.White.copy(alpha = 0.85f)
                        )

                        if (!card.isCamRelease && card.quality?.equals("4k", ignoreCase = true) == true) {
                            Surface(
                                color = MaterialTheme.colorScheme.primary,
                                shape = RoundedCornerShape(3.dp)
                            ) {
                                Text(
                                    text = "4K",
                                    style = if (compact) {
                                        MaterialTheme.typography.labelSmall.copy(fontSize = 7.sp)
                                    } else {
                                        MaterialTheme.typography.labelSmall
                                    },
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.padding(horizontal = if (compact) 2.5.dp else 5.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                }

                // Top-Left Badge Stack:
                // 1) Prominent Red "CAM" badge strictly at top-left whenever isCam == true
                // 2) Milestone badge (Premiere/Finale), Continue Watching badge, or Dynamic Status ("Streaming Now" vs "Coming Soon")
                val statusTag = card.catalogStatus?.takeIf { it.isNotBlank() }
                if (card.isCamRelease || !milestoneBadgeText.isNullOrBlank() || !badgeText.isNullOrBlank() || statusTag != null) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(if (compact) 3.dp else 6.dp),
                        verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 4.dp)
                    ) {
                        if (card.isCamRelease) {
                            Surface(
                                color = Color(0xFFDC2626),
                                shape = RoundedCornerShape(4.dp),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.9f)),
                                shadowElevation = 3.dp,
                                modifier = Modifier.testTag("cam_badge_${card.key}")
                            ) {
                                Text(
                                    text = "CAM",
                                    style = if (compact) {
                                        MaterialTheme.typography.labelSmall.copy(fontSize = 7.5.sp, lineHeight = 9.sp)
                                    } else {
                                        MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp)
                                    },
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White,
                                    modifier = Modifier.padding(
                                        horizontal = if (compact) 4.dp else 6.dp,
                                        vertical = 1.dp
                                    )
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
                                shadowElevation = 2.dp,
                                modifier = Modifier.testTag("milestone_badge_${card.key}")
                            ) {
                                Text(
                                    text = milestoneBadgeText,
                                    style = if (compact) {
                                        MaterialTheme.typography.labelSmall.copy(fontSize = 6.2.sp, lineHeight = 8.sp)
                                    } else {
                                        MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp)
                                    },
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = if (compact) 3.dp else 6.dp, vertical = 1.dp)
                                )
                            }
                        } else if (!badgeText.isNullOrBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.94f),
                                shape = RoundedCornerShape(4.dp)
                            ) {
                                Text(
                                    text = badgeText,
                                    style = if (compact) {
                                        MaterialTheme.typography.labelSmall.copy(fontSize = 7.sp)
                                    } else {
                                        MaterialTheme.typography.labelSmall
                                    },
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = if (compact) 3.dp else 6.dp, vertical = 1.dp)
                                )
                            }
                        } else if (statusTag != null) {
                            val isStreamingNow = statusTag.equals(
                                com.example.data.repository.VSeeBoxCatalogCrossReferencer.STATUS_STREAMING_NOW,
                                ignoreCase = true
                            )
                            Surface(
                                color = if (isStreamingNow) {
                                    Color(0xFF059669).copy(alpha = 0.94f)
                                } else {
                                    Color(0xFFD97706).copy(alpha = 0.94f)
                                },
                                shape = RoundedCornerShape(4.dp),
                                shadowElevation = 2.dp,
                                modifier = Modifier.testTag("status_badge_${card.key}")
                            ) {
                                Text(
                                    text = statusTag,
                                    style = if (compact) {
                                        MaterialTheme.typography.labelSmall.copy(fontSize = 6.2.sp, lineHeight = 8.sp)
                                    } else {
                                        MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp)
                                    },
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = if (compact) 3.dp else 6.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                }

                // Top-Right Unwatched Aired Episode Count Badge (TV shows only; hidden when 0)
                if (card.isShow && unwatchedCount > 0) {
                    Surface(
                        color = UnwatchedBadgeGold,
                        shape = RoundedCornerShape(if (compact) 5.dp else 8.dp),
                        shadowElevation = 2.dp,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(if (compact) 3.dp else 6.dp)
                            .testTag("unwatched_badge_${card.key}")
                    ) {
                        Text(
                            text = if (unwatchedCount > 99) "99+" else unwatchedCount.toString(),
                            style = if (compact) {
                                MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp)
                            } else {
                                MaterialTheme.typography.labelSmall
                            },
                            fontWeight = FontWeight.ExtraBold,
                            color = UnwatchedBadgeInk,
                            modifier = Modifier.padding(horizontal = if (compact) 4.dp else 7.dp, vertical = 1.dp)
                        )
                    }
                } else if (!card.isShow && isWatched) {
                    Surface(
                        color = WatchedBadgeEmerald.copy(alpha = 0.94f),
                        shape = RoundedCornerShape(if (compact) 5.dp else 8.dp),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(if (compact) 3.dp else 6.dp)
                            .testTag("watched_badge_${card.key}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = "Watched",
                            tint = Color.White,
                            modifier = Modifier
                                .padding(if (compact) 2.dp else 4.dp)
                                .size(if (compact) 9.dp else 14.dp)
                        )
                    }
                }

                // Movie partial playback progress bar at bottom edge of poster
                if (!card.isShow && !isWatched && progressFraction > 0.01f && progressFraction < 0.995f) {
                    LinearProgressIndicator(
                        progress = { progressFraction.coerceIn(0f, 1f) },
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = Color.Black.copy(alpha = 0.55f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(if (compact) 2.5.dp else 4.dp)
                            .align(Alignment.BottomCenter)
                            .testTag("progress_bar_${card.key}")
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = if (compact) 5.dp else 10.dp,
                        vertical = if (compact) 3.dp else 8.dp
                    ),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Text(
                    text = card.title,
                    style = if (compact) {
                        MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 9.sp)
                    } else {
                        MaterialTheme.typography.titleSmall
                    },
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val meta = subtitleOverride ?: listOfNotNull(
                    card.year?.toString(),
                    if (card.isShow) "Show" else "Movie"
                ).joinToString(" • ")
                Text(
                    text = meta,
                    style = if (compact) {
                        MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp)
                    } else {
                        MaterialTheme.typography.labelSmall
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
