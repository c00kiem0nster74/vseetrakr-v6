package com.example.ember

import com.example.autopilot.HeatVodLauncher
import com.example.model.VodAppTarget

/**
 * Resolved native playback target for a title or episode.
 *
 * Priority rule:
 * 1. Heat VOD (`com.google.heatvod`) whenever available on both Heat & Ultra or Heat only.
 * 2. VOD Ultra (`com.google.heatvodultra`) when available only on Ultra.
 * 3. [UNAVAILABLE] when available on neither.
 */
enum class PlayTarget(val packageName: String?) {
    HEAT_VOD(HeatVodLauncher.HEAT_VOD),
    VOD_ULTRA(HeatVodLauncher.VOD_ULTRA),
    UNAVAILABLE(null);

    val isAvailable: Boolean
        get() = this != UNAVAILABLE
}

/**
 * Shared availability resolver used across all screens, episode rows, overlays, and action sheets
 * so playback targeting is consistent without surfacing separate Heat/Ultra provider badges.
 */
object VodAvailability {

    fun resolvePlayTarget(hasHeatVod: Boolean, hasVodUltra: Boolean): PlayTarget = when {
        hasHeatVod -> PlayTarget.HEAT_VOD
        hasVodUltra -> PlayTarget.VOD_ULTRA
        else -> PlayTarget.UNAVAILABLE
    }

    fun resolvePlayTarget(availableTargets: Collection<VodAppTarget>): PlayTarget =
        resolvePlayTarget(
            hasHeatVod = availableTargets.contains(VodAppTarget.HEAT_VOD),
            hasVodUltra = availableTargets.contains(VodAppTarget.VOD_ULTRA)
        )
}
