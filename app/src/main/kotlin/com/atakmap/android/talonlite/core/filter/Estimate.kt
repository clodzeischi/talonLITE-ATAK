package com.atakmap.android.talonlite.core.filter

import com.atakmap.android.talonlite.core.geo.GeoPoint

/**
 * The estimator's output for one track at a requested "now": where it most likely is (led
 * forward to compensate transport lag), how fast and which way it's heading, the current
 * position uncertainty (the growing bubble / staleness cue), and how far ahead we led.
 */
data class Estimate(
    val position: GeoPoint,
    val groundSpeedMps: Double,
    val courseDeg: Double,
    val uncertaintyRadiusMeters: Double,
    val leadSeconds: Double,
)
