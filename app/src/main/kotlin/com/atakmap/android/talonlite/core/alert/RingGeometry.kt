package com.atakmap.android.talonlite.core.alert

import com.atakmap.android.talonlite.core.model.Config
import kotlin.math.max

/**
 * Velocity-scaled keep-out radii: `radius = groundspeed × tier-seconds`, floored at
 * [Config.minRingRadiusMeters] so a stationary/slow aircraft still owns a minimum bubble.
 *
 * Groundspeed, direction-agnostic (not closure rate) — conservative on purpose: it
 * over-alarms on a fast aircraft flying away, but never misses a closing one.
 */
object RingGeometry {
    fun cautionRadiusMeters(groundSpeedMps: Double, config: Config): Double =
        max(config.minRingRadiusMeters, groundSpeedMps * config.cautionSeconds)

    fun warningRadiusMeters(groundSpeedMps: Double, config: Config): Double =
        max(config.minRingRadiusMeters, groundSpeedMps * config.warningSeconds)
}
