package com.example.ember.ui

import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/**
 * Centralized Global UI Scaling configuration for vSeeTrakr Android TV.
 *
 * - Default base poster size is increased by +40% (`BASE_POSTER_MULTIPLIER = 1.40f`) across all grids & rails.
 * - Maximum visible grid columns are strictly capped at `MAX_GRID_COLUMNS = 10`.
 * - Expanded sidebar width is reduced by 10% (`192.dp -> 172.8.dp`) while sidebar font sizes expand by +60%.
 * - User-adjustable `posterScale` (`0.75f..1.40f`, step `0.05f`) and `fontScale` (`0.80f..1.50f`, step `0.05f`).
 * - Hero bar posters (`HERO_POSTER_WIDTH_DP x HERO_POSTER_HEIGHT_DP` = `128.dp x 192.dp`) and all
 *   chips, pills, status badges, and launch chips (`UnscaledChipScope`) are strictly exempt from
 *   global poster & text scaling.
 */
object UiScalingConfig {
    const val POSTER_SCALE_MIN = 0.75f
    const val POSTER_SCALE_MAX = 1.40f
    const val POSTER_SCALE_STEP = 0.05f
    const val POSTER_SCALE_DEFAULT = 1.00f

    const val FONT_SCALE_MIN = 0.80f
    const val FONT_SCALE_MAX = 1.50f
    const val FONT_SCALE_STEP = 0.05f
    const val FONT_SCALE_DEFAULT = 1.00f

    /** Canonical hero bar 2:3 poster dimensions matching TV Show Details at 100% scale. */
    val HERO_POSTER_WIDTH_DP: Dp = 128.dp
    val HERO_POSTER_HEIGHT_DP: Dp = 192.dp

    /** Canonical compact action chip height matching TV Show Details. */
    val HERO_ACTION_CHIP_HEIGHT_DP: Dp = 36.dp

    /** +40% global boost to default base poster size across grids and horizontal rails. */
    const val BASE_POSTER_MULTIPLIER = 1.40f

    /** Previous default poster card base width before the +40% upgrade. */
    val LEGACY_POSTER_BASE_DP: Dp = 72.dp

    /** Upgraded default base poster width (`72.dp * 1.40f = 100.8.dp`). */
    val DEFAULT_POSTER_BASE_DP: Dp = (LEGACY_POSTER_BASE_DP.value * BASE_POSTER_MULTIPLIER).dp

    /** Maximum visible columns permitted across all poster grids. */
    const val MAX_GRID_COLUMNS = 10

    /** Expanded sidebar width reduced by 10% from 192.dp (`192 * 0.90 = 172.8.dp`). */
    val SIDEBAR_LEGACY_EXPANDED_WIDTH_DP: Dp = 192.dp
    val SIDEBAR_EXPANDED_WIDTH_DP: Dp = 172.8.dp
    val SIDEBAR_COLLAPSED_WIDTH_DP: Dp = 56.dp

    /** +60% font expansion for main navigation sidebar labels. */
    const val SIDEBAR_FONT_MULTIPLIER = 1.60f

    val SIDEBAR_BRAND_EXPANDED_SP: TextUnit = (13f * SIDEBAR_FONT_MULTIPLIER).sp // 20.8.sp
    val SIDEBAR_TOP_NAV_SP: TextUnit = (11f * SIDEBAR_FONT_MULTIPLIER).sp // 17.6.sp
    val SIDEBAR_CHILD_NAV_SP: TextUnit = (10.5f * SIDEBAR_FONT_MULTIPLIER).sp // 16.8.sp
    val SIDEBAR_LEAF_NAV_SP: TextUnit = (9.5f * SIDEBAR_FONT_MULTIPLIER).sp // 15.2.sp

    /** Slider step counts for Material 3 Slider (`steps = intervals - 1`). */
    val POSTER_SLIDER_STEPS: Int = (((POSTER_SCALE_MAX - POSTER_SCALE_MIN) / POSTER_SCALE_STEP).roundToInt() - 1).coerceAtLeast(1)
    val FONT_SLIDER_STEPS: Int = (((FONT_SCALE_MAX - FONT_SCALE_MIN) / FONT_SCALE_STEP).roundToInt() - 1).coerceAtLeast(1)

    fun snapScale(
        value: Float,
        min: Float,
        max: Float,
        step: Float = 0.05f
    ): Float {
        val clamped = value.coerceIn(min, max)
        val snapped = ((clamped - min) / step).roundToInt() * step + min
        return (snapped * 100f).roundToInt().coerceIn((min * 100f).roundToInt(), (max * 100f).roundToInt()) / 100f
    }

    fun snapPosterScale(value: Float): Float =
        snapScale(value, POSTER_SCALE_MIN, POSTER_SCALE_MAX, POSTER_SCALE_STEP)

    fun snapFontScale(value: Float): Float =
        snapScale(value, FONT_SCALE_MIN, FONT_SCALE_MAX, FONT_SCALE_STEP)

    /**
     * Computes scaled poster width applying both the +40% base poster boost and the user's [posterScale].
     * For example, legacy `72.dp` at `1.00f` -> `100.8.dp`; at `1.40f` -> `141.12.dp`; at `0.75f` -> `75.6.dp`.
     */
    fun scaledPosterWidth(
        legacyBaseDp: Dp = LEGACY_POSTER_BASE_DP,
        posterScale: Float = POSTER_SCALE_DEFAULT
    ): Dp {
        val safeScale = snapPosterScale(posterScale)
        return (legacyBaseDp.value * BASE_POSTER_MULTIPLIER * safeScale).dp
    }

    /**
     * Computes scaled 16:9 landscape card width for the Continue Watching rail.
     */
    fun scaledLandscapeWidth(
        baseLandscapeDp: Dp = 186.dp,
        posterScale: Float = POSTER_SCALE_DEFAULT
    ): Dp {
        val safeScale = snapPosterScale(posterScale)
        return (baseLandscapeDp.value * safeScale).dp
    }

    /**
     * Computes adaptive column count capped strictly at [maxColumns] (`10` by default).
     */
    fun computeCappedColumns(
        availableWidthPx: Int,
        minCellWidthPx: Int,
        spacingPx: Int,
        maxColumns: Int = MAX_GRID_COLUMNS
    ): Int {
        if (availableWidthPx <= 0 || minCellWidthPx <= 0) return 1
        val safeSpacing = spacingPx.coerceAtLeast(0)
        val raw = (availableWidthPx + safeSpacing) / (minCellWidthPx + safeSpacing)
        return raw.coerceIn(1, maxColumns.coerceAtLeast(1))
    }

    fun cappedPosterGridCells(
        legacyBaseDp: Dp = LEGACY_POSTER_BASE_DP,
        posterScale: Float = POSTER_SCALE_DEFAULT,
        maxColumns: Int = MAX_GRID_COLUMNS
    ): GridCells = CappedAdaptiveGridCells(
        minSize = scaledPosterWidth(legacyBaseDp = legacyBaseDp, posterScale = posterScale),
        maxColumns = maxColumns
    )
}

/**
 * Adaptive [GridCells] implementation that caps maximum visible columns at [maxColumns] (default `10`).
 */
class CappedAdaptiveGridCells(
    val minSize: Dp,
    val maxColumns: Int = UiScalingConfig.MAX_GRID_COLUMNS
) : GridCells {
    init {
        require(minSize > 0.dp) { "minSize must be > 0.dp" }
        require(maxColumns >= 1) { "maxColumns must be >= 1" }
    }

    override fun Density.calculateCrossAxisCellSizes(
        availableSize: Int,
        spacing: Int
    ): List<Int> {
        val minPx = minSize.roundToPx().coerceAtLeast(1)
        val count = UiScalingConfig.computeCappedColumns(
            availableWidthPx = availableSize,
            minCellWidthPx = minPx,
            spacingPx = spacing,
            maxColumns = maxColumns
        )
        val gridSizeWithoutSpacing = (availableSize - spacing * (count - 1)).coerceAtLeast(0)
        val slotSize = gridSizeWithoutSpacing / count
        val remainder = gridSizeWithoutSpacing % count
        return List(count) { index ->
            slotSize + if (index < remainder) 1 else 0
        }
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CappedAdaptiveGridCells) return false
        return minSize == other.minSize && maxColumns == other.maxColumns
    }

    override fun hashCode(): Int = 31 * minSize.hashCode() + maxColumns
}

val LocalPosterScale = staticCompositionLocalOf { UiScalingConfig.POSTER_SCALE_DEFAULT }
val LocalAppFontScale = staticCompositionLocalOf { UiScalingConfig.FONT_SCALE_DEFAULT }

/**
 * Stores the unscaled platform `LocalDensity.fontScale` captured before applying the user's
 * global Text Size multiplier in `EmberAppRoot`, allowing [UnscaledChipScope] to exempt
 * chips, pills, badges, and launch buttons from global poster and text scaling.
 */
val LocalBaseFontScale = staticCompositionLocalOf { 1.0f }

/**
 * Scopes chips, pills, status badges, and launch buttons (`Heat` / `Ultra`) so they remain
 * strictly exempt from user-configured global Poster Size and Text Size scaling.
 */
@Composable
fun UnscaledChipScope(content: @Composable () -> Unit) {
    val currentDensity = LocalDensity.current
    val baseFontScale = LocalBaseFontScale.current
    val unscaledDensity = remember(currentDensity.density, baseFontScale) {
        Density(
            density = currentDensity.density,
            fontScale = baseFontScale
        )
    }
    CompositionLocalProvider(
        LocalDensity provides unscaledDensity,
        LocalPosterScale provides UiScalingConfig.POSTER_SCALE_DEFAULT,
        LocalAppFontScale provides UiScalingConfig.FONT_SCALE_DEFAULT,
        content = content
    )
}
