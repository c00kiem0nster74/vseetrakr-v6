package com.example.ember.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ember.MaturityRatingTier
import com.example.ember.StreamingServiceCatalog
import com.example.ember.TraktGenreGridSpec
import com.example.ui.components.tvFocusBorderOverlay
import com.example.ui.components.tvLongPressOk
import com.example.ui.components.tvSelectionOutline
import com.example.ui.theme.TrakrIcons
import com.example.ui.theme.TrakrStyle
import kotlin.math.roundToInt

/**
 * Checks whether a major drawer Streaming Service pill [serviceLabel] is currently active
 * within [selectedServices], accounting for brand aliases (e.g. HBO/Max, Prime Video, Apple TV+,
 * AMC/AMC+, Hallmark family).
 */
internal fun isMajorServiceSelected(
    serviceLabel: String,
    selectedServices: Collection<String>
): Boolean {
    if (selectedServices.isEmpty()) return false
    val targetNorm = StreamingServiceCatalog.normalizeServiceToken(serviceLabel)
    if (selectedServices.any { StreamingServiceCatalog.normalizeServiceToken(it) == targetNorm }) {
        return true
    }
    if (serviceLabel.equals("Broadcast TV", ignoreCase = true)) {
        return false
    }
    val targetTokens = StreamingServiceCatalog.brandTokensFor(serviceLabel)
    return selectedServices.any { raw ->
        val norm = StreamingServiceCatalog.normalizeServiceToken(raw)
        norm.isNotEmpty() && norm in targetTokens
    }
}

/**
 * Toggles a major drawer Streaming Service pill cleanly inside [currentServices], removing any
 * matching alias duplicates when deselecting.
 */
internal fun toggleMajorServiceSelection(
    currentServices: List<String>,
    serviceLabel: String
): List<String> {
    return if (isMajorServiceSelected(serviceLabel, currentServices)) {
        val targetNorm = StreamingServiceCatalog.normalizeServiceToken(serviceLabel)
        val targetTokens = if (serviceLabel.equals("Broadcast TV", ignoreCase = true)) {
            setOf(targetNorm)
        } else {
            StreamingServiceCatalog.brandTokensFor(serviceLabel) + targetNorm
        }
        currentServices.filterNot { raw ->
            StreamingServiceCatalog.normalizeServiceToken(raw) in targetTokens
        }
    } else {
        currentServices + serviceLabel
    }
}

/**
 * Section 1 — Streaming Services Filter (2-column grid of 14 major services).
 *
 * - Header: "Streaming Services" (left) + dynamic badge ("All Services" or "<N> Selected") +
 *   focusable "Clear" target (right).
 * - Omits "My Subscriptions" / default-service subscription quick toggles.
 * - Multi-select OR logic; zero selected = "All Services".
 */
@Composable
internal fun StreamingServicesFilterSectionCard(
    selectedServices: List<String>,
    onToggleService: (String) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
    excludedServices: List<String> = emptyList(),
    onToggleExcludeService: (String) -> Unit = {}
) {
    val isActive = selectedServices.isNotEmpty() || excludedServices.isNotEmpty()
    val statusBadgeText = when {
        selectedServices.isNotEmpty() && excludedServices.isNotEmpty() ->
            "${selectedServices.size} Inc • ${excludedServices.size} Exc"
        selectedServices.isNotEmpty() -> "${selectedServices.size} Selected"
        excludedServices.isNotEmpty() -> "${excludedServices.size} Excluded"
        else -> "All Services"
    }
    var isExpanded by remember { mutableStateOf(false) }

    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("trakt_filter_row_streaming_services")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .focusGroup(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CollapsibleFilterSectionHeaderRow(
                title = "Streaming Services",
                statusBadgeText = statusBadgeText,
                isActive = isActive,
                isExpanded = isExpanded,
                headerTestTag = "streaming_services_section_header",
                badgeTestTag = "streaming_services_status_badge",
                clearLabel = "Clear",
                clearTestTag = "trakt_filter_services_clear_button",
                onToggleExpand = { isExpanded = !isExpanded },
                onClear = onClear
            )

            if (isExpanded) {
                Text(
                    text = "OK to include • Hold OK to exclude",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("streaming_services_exclude_hint")
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("streaming_services_2col_grid"),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StreamingServiceCatalog.MAJOR_DRAWER_SERVICE_ROWS.forEachIndexed { rowIndex, (leftService, rightService) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("streaming_service_grid_row_${rowIndex + 1}"),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val leftSelected = isMajorServiceSelected(leftService, selectedServices)
                            val leftExcluded = isMajorServiceSelected(leftService, excludedServices)
                            DrawerFilterGridTile(
                                label = leftService,
                                selected = leftSelected,
                                excluded = leftExcluded,
                                testTag = "trakt_filter_service_${StreamingServiceCatalog.slugFor(leftService)}",
                                onClick = { onToggleService(leftService) },
                                onLongPress = { onToggleExcludeService(leftService) },
                                modifier = Modifier.weight(1f)
                            )
                            val rightSelected = isMajorServiceSelected(rightService, selectedServices)
                            val rightExcluded = isMajorServiceSelected(rightService, excludedServices)
                            DrawerFilterGridTile(
                                label = rightService,
                                selected = rightSelected,
                                excluded = rightExcluded,
                                testTag = "trakt_filter_service_${StreamingServiceCatalog.slugFor(rightService)}",
                                onClick = { onToggleService(rightService) },
                                onLongPress = { onToggleExcludeService(rightService) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Checks whether unified genre [genreLabel] is active inside [selectedGenres].
 */
internal fun isUnifiedGenreSelected(
    genreLabel: String,
    selectedGenres: Collection<String>
): Boolean {
    if (selectedGenres.isEmpty()) return false
    val targetDef = TraktGenreGridSpec.definitionFor(genreLabel)
    return selectedGenres.any { raw ->
        raw.equals(genreLabel, ignoreCase = true) ||
            (targetDef != null && TraktGenreGridSpec.definitionFor(raw)?.label == targetDef.label)
    }
}

/**
 * Toggles unified genre [genreLabel] cleanly inside [currentGenres].
 */
internal fun toggleUnifiedGenreSelection(
    currentGenres: List<String>,
    genreLabel: String
): List<String> {
    return if (isUnifiedGenreSelected(genreLabel, currentGenres)) {
        val targetDef = TraktGenreGridSpec.definitionFor(genreLabel)
        currentGenres.filterNot { raw ->
            raw.equals(genreLabel, ignoreCase = true) ||
                (targetDef != null && TraktGenreGridSpec.definitionFor(raw)?.label == targetDef.label)
        }
    } else {
        currentGenres + genreLabel
    }
}

/**
 * Section 2 — Genres Filter (9-row / 18-label 2-column grid + Match Any/All toggle).
 *
 * - Header: "Genres" (left) + dynamic count badge ("All Genres" or "<N> Selected") +
 *   focusable "Clear" target (right).
 * - Compact Match Any (OR, default) vs. Match All (AND) segmented toggle directly beneath the grid.
 */
@Composable
internal fun GenresFilterSectionCard(
    selectedGenres: List<String>,
    matchAll: Boolean,
    onToggleGenre: (String) -> Unit,
    onMatchAllChange: (Boolean) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
    excludedGenres: List<String> = emptyList(),
    onToggleExcludeGenre: (String) -> Unit = {}
) {
    val isActive = selectedGenres.isNotEmpty() || excludedGenres.isNotEmpty()
    val statusBadgeText = when {
        selectedGenres.isNotEmpty() && excludedGenres.isNotEmpty() ->
            "${selectedGenres.size} Inc • ${excludedGenres.size} Exc"
        selectedGenres.isNotEmpty() -> "${selectedGenres.size} Selected"
        excludedGenres.isNotEmpty() -> "${excludedGenres.size} Excluded"
        else -> "All Genres"
    }
    var isExpanded by remember { mutableStateOf(false) }

    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("trakt_filter_row_genre")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .focusGroup(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CollapsibleFilterSectionHeaderRow(
                title = "Genres",
                statusBadgeText = statusBadgeText,
                isActive = isActive,
                isExpanded = isExpanded,
                headerTestTag = "genres_section_header",
                badgeTestTag = "genres_status_badge",
                clearLabel = "Clear",
                clearTestTag = "trakt_filter_genres_clear_button",
                onToggleExpand = { isExpanded = !isExpanded },
                onClear = onClear
            )

            if (isExpanded) {
                Text(
                    text = "OK to include • Hold OK to exclude",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("genres_exclude_hint")
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("genres_2col_grid"),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TraktGenreGridSpec.BALANCED_GENRE_ROWS.forEachIndexed { rowIndex, (leftGenre, rightGenre) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("genre_drawer_grid_row_${rowIndex + 1}"),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val leftSelected = isUnifiedGenreSelected(leftGenre, selectedGenres)
                            val leftExcluded = isUnifiedGenreSelected(leftGenre, excludedGenres)
                            DrawerFilterGridTile(
                                label = leftGenre,
                                selected = leftSelected,
                                excluded = leftExcluded,
                                testTag = "genre_grid_btn_${TraktGenreGridSpec.tagSlugFor(leftGenre)}",
                                onClick = { onToggleGenre(leftGenre) },
                                onLongPress = { onToggleExcludeGenre(leftGenre) },
                                modifier = Modifier.weight(1f)
                            )
                            val rightSelected = isUnifiedGenreSelected(rightGenre, selectedGenres)
                            val rightExcluded = isUnifiedGenreSelected(rightGenre, excludedGenres)
                            DrawerFilterGridTile(
                                label = rightGenre,
                                selected = rightSelected,
                                excluded = rightExcluded,
                                testTag = "genre_grid_btn_${TraktGenreGridSpec.tagSlugFor(rightGenre)}",
                                onClick = { onToggleGenre(rightGenre) },
                                onLongPress = { onToggleExcludeGenre(rightGenre) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // Compact Match Any (OR, default) vs. Match All (AND) segmented toggle
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("trakt_filter_genre_match_mode")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(3.dp)
                            .focusGroup(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        FilterInlineSegmentPill(
                            label = "Match Any (OR)",
                            selected = !matchAll,
                            testTag = "trakt_filter_genre_match_any",
                            onClick = { onMatchAllChange(false) },
                            modifier = Modifier.weight(1f)
                        )
                        FilterInlineSegmentPill(
                            label = "Match All (AND)",
                            selected = matchAll,
                            testTag = "trakt_filter_genre_match_all",
                            onClick = { onMatchAllChange(true) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Section 3 — Maturity Rating (Certification) Filter.
 *
 * - Header: "Maturity Rating" (left) + dynamic status badge ("All Ratings" or "Up to PG-13 / TV-14")
 *   + "Clear / Reset" action snapping back to Step 6 and resetting Unrated ON.
 * - 6-step discrete Slider (Steps 1..6) with clickable/focusable step tick labels beneath so D-pad
 *   and touch users can jump directly to any tier.
 * - Independent "Include Unrated / NR" toggle switch directly below the slider.
 */
@Composable
internal fun MaturityRatingFilterSectionCard(
    maxStep: Int,
    includeUnrated: Boolean,
    onStepChange: (Int) -> Unit,
    onIncludeUnratedChange: (Boolean) -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tier = MaturityRatingTier.fromStep(maxStep)
    val isActive = tier != MaturityRatingTier.ADULTS_ONLY || !includeUnrated
    val statusBadgeText = tier.statusBadge(includeUnrated)

    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("trakt_filter_row_certification")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .focusGroup(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterSectionHeaderRow(
                title = "Maturity Rating",
                statusBadgeText = statusBadgeText,
                isActive = isActive,
                badgeTestTag = "maturity_rating_status_badge",
                clearLabel = "Clear / Reset",
                clearTestTag = "maturity_rating_reset_button",
                onClear = onReset
            )

            // Active tier detail line
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = tier.label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("maturity_rating_active_tier_label")
                )
                if (tier == MaturityRatingTier.KIDS) {
                    Text(
                        text = "Movies automatically fall back to G at the Kids tier.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("maturity_rating_kids_fallback_hint")
                    )
                }
            }

            // 6-step discrete slider (steps = 4 gives 6 discrete stops: 1, 2, 3, 4, 5, 6)
            Slider(
                value = tier.step.toFloat(),
                onValueChange = { rawValue ->
                    val snapped = rawValue.roundToInt().coerceIn(
                        MaturityRatingTier.MIN_STEP,
                        MaturityRatingTier.DEFAULT_STEP
                    )
                    if (snapped != tier.step) {
                        onStepChange(snapped)
                    }
                },
                valueRange = 1f..6f,
                steps = 4,
                modifier = Modifier
                    .fillMaxWidth()
                    .onPreviewKeyEvent { keyEvent ->
                        if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (keyEvent.key) {
                            Key.DirectionLeft -> {
                                val next = (tier.step - 1).coerceAtLeast(MaturityRatingTier.MIN_STEP)
                                if (next != tier.step) onStepChange(next)
                                true
                            }
                            Key.DirectionRight -> {
                                val next = (tier.step + 1).coerceAtMost(MaturityRatingTier.DEFAULT_STEP)
                                if (next != tier.step) onStepChange(next)
                                true
                            }
                            else -> false
                        }
                    }
                    .semantics {
                        contentDescription = "Maturity Rating ceiling slider, ${tier.label}"
                    }
                    .testTag("maturity_rating_slider")
            )

            // 6 clickable / focusable step tick labels beneath the slider
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .focusGroup()
                    .testTag("maturity_rating_ticks_row"),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MaturityRatingTier.ORDERED.forEach { stop ->
                    val isSelected = stop.step == tier.step
                    val isWithinCeiling = stop.step < tier.step
                    val interaction = remember { MutableInteractionSource() }
                    val focused by interaction.collectIsFocusedAsState()
                    val shape = RoundedCornerShape(8.dp)

                    Surface(
                        onClick = { onStepChange(stop.step) },
                        interactionSource = interaction,
                        shape = shape,
                        color = when {
                            isSelected -> MaterialTheme.colorScheme.primary
                            focused -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                            isWithinCeiling -> MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                            else -> MaterialTheme.colorScheme.surface
                        },
                        border = BorderStroke(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = when {
                                focused -> Color.Transparent
                                isSelected -> MaterialTheme.colorScheme.primary
                                isWithinCeiling -> MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)
                            }
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 34.dp)
                            .tvFocusBorderOverlay(focused = focused, shape = shape, focusScale = 1.0f)
                            .testTag("maturity_tier_step_${stop.step}")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 3.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = stop.tickLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                fontWeight = if (isSelected || focused) FontWeight.Bold else FontWeight.Medium,
                                color = when {
                                    isSelected -> MaterialTheme.colorScheme.onPrimary
                                    isWithinCeiling -> MaterialTheme.colorScheme.onSurface
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Independent "Include Unrated / NR" toggle switch directly below the slider
            val unratedInteraction = remember { MutableInteractionSource() }
            val unratedFocused by unratedInteraction.collectIsFocusedAsState()
            val unratedShape = RoundedCornerShape(8.dp)

            Surface(
                onClick = { onIncludeUnratedChange(!includeUnrated) },
                interactionSource = unratedInteraction,
                shape = unratedShape,
                color = if (unratedFocused) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                } else {
                    MaterialTheme.colorScheme.surface.copy(alpha = 0.6f)
                },
                border = BorderStroke(
                    width = 1.dp,
                    color = if (unratedFocused) Color.Transparent else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .tvFocusBorderOverlay(focused = unratedFocused, shape = unratedShape, focusScale = 1.0f)
                    .testTag("maturity_include_unrated_toggle")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Include Unrated / NR",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (includeUnrated) {
                                "Unrated and Not Rated titles are included"
                            } else {
                                "Unrated and Not Rated titles are excluded"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = includeUnrated,
                        onCheckedChange = onIncludeUnratedChange,
                        modifier = Modifier.testTag("maturity_include_unrated_switch")
                    )
                }
            }
        }
    }
}

@Composable
private fun CollapsibleFilterSectionHeaderRow(
    title: String,
    statusBadgeText: String,
    isActive: Boolean,
    isExpanded: Boolean,
    headerTestTag: String,
    badgeTestTag: String,
    clearLabel: String,
    clearTestTag: String,
    onToggleExpand: () -> Unit,
    onClear: () -> Unit
) {
    val headerInteraction = remember { MutableInteractionSource() }
    val headerFocused by headerInteraction.collectIsFocusedAsState()
    val headerShape = RoundedCornerShape(8.dp)

    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Surface(
                onClick = onToggleExpand,
                interactionSource = headerInteraction,
                shape = headerShape,
                color = if (headerFocused) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                } else {
                    Color.Transparent
                },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 34.dp)
                    .tvFocusBorderOverlay(focused = headerFocused, shape = headerShape, focusScale = 1.0f)
                    .testTag(headerTestTag)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (isActive || headerFocused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            color = if (isActive) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                            } else {
                                MaterialTheme.colorScheme.surface
                            },
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (isActive) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                                } else {
                                    MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
                                }
                            ),
                            modifier = Modifier
                                .semantics(mergeDescendants = true) {}
                                .testTag(badgeTestTag)
                        ) {
                            Text(
                                text = statusBadgeText,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                        Icon(
                            imageVector = if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = if (isExpanded) "Collapse $title" else "Expand $title",
                            tint = if (isActive || headerFocused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            if (isActive) {
                val clearShape = RoundedCornerShape(8.dp)
                TextButton(
                    onClick = onClear,
                    shape = clearShape,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier
                        .heightIn(min = 30.dp)
                        .tvSelectionOutline(shape = clearShape, focusScale = 1.0f)
                        .testTag(clearTestTag)
                ) {
                    Text(
                        text = clearLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Composable
private fun FilterSectionHeaderRow(
    title: String,
    statusBadgeText: String,
    isActive: Boolean,
    badgeTestTag: String,
    clearLabel: String,
    clearTestTag: String,
    onClear: () -> Unit
) {
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    color = if (isActive) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                    } else {
                        MaterialTheme.colorScheme.surface
                    },
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (isActive) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                        } else {
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
                        }
                    ),
                    modifier = Modifier
                        .semantics(mergeDescendants = true) {}
                        .testTag(badgeTestTag)
                ) {
                    Text(
                        text = statusBadgeText,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                val clearShape = RoundedCornerShape(8.dp)
                TextButton(
                    onClick = onClear,
                    shape = clearShape,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier
                        .heightIn(min = 30.dp)
                        .tvSelectionOutline(shape = clearShape, focusScale = 1.0f)
                        .testTag(clearTestTag)
                ) {
                    Text(
                        text = clearLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun DrawerFilterGridTile(
    label: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    excluded: Boolean = false,
    onLongPress: (() -> Unit)? = null
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = TrakrStyle.ChipShape
    val excludeRed = Color(0xFFEF4444)

    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        Surface(
            onClick = onClick,
            interactionSource = interaction,
            shape = shape,
            color = when {
                excluded -> excludeRed.copy(alpha = 0.24f)
                selected -> MaterialTheme.colorScheme.primary
                focused -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                else -> MaterialTheme.colorScheme.surface
            },
            border = BorderStroke(
                width = if (selected || excluded || focused) 1.5.dp else 1.dp,
                color = when {
                    focused -> Color.Transparent
                    excluded -> excludeRed
                    selected -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)
                }
            ),
            modifier = modifier
                .height(36.dp)
                .then(
                    if (onLongPress != null) Modifier.tvLongPressOk(onLongPressOk = onLongPress)
                    else Modifier
                )
                .tvFocusBorderOverlay(focused = focused, shape = shape, focusScale = 1.0f)
                .testTag(testTag)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = 12.sp,
                        textDecoration = if (excluded) TextDecoration.LineThrough else TextDecoration.None
                    ),
                    fontWeight = if (selected || excluded || focused) FontWeight.Bold else FontWeight.Medium,
                    color = when {
                        excluded -> Color(0xFFFCA5A5)
                        selected -> MaterialTheme.colorScheme.onPrimary
                        else -> MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                when {
                    excluded -> Icon(
                        imageVector = TrakrIcons.Clear,
                        contentDescription = "$label excluded",
                        tint = excludeRed,
                        modifier = Modifier.size(14.dp)
                    )
                    selected -> Icon(
                        imageVector = TrakrIcons.Check,
                        contentDescription = "$label selected",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun FilterInlineSegmentPill(
    label: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(50)

    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        Surface(
            onClick = onClick,
            interactionSource = interaction,
            shape = shape,
            color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
            modifier = modifier
                .heightIn(min = 30.dp)
                .tvFocusBorderOverlay(focused = focused, shape = shape, focusScale = 1.0f)
                .testTag(testTag)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (selected || focused) FontWeight.Bold else FontWeight.Medium,
                    color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
