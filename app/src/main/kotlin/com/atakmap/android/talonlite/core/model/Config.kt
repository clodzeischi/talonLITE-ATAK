package com.atakmap.android.talonlite.core.model

/**
 * The operator settings, read fresh each tick so live toggle/slider changes take effect
 * immediately. The first six fields are the operator-facing settings from the design; the
 * last two are internal tuning that stays out of the menu.
 *
 * Defaults match docs/DESIGN.md: manned on, unmanned off, 15 km gate, Kalman off,
 * caution 120 s, warning 20 s.
 */
data class Config(
    val processManned: Boolean = true,
    val processUnmanned: Boolean = false,
    val rangeGateMeters: Double = 15_000.0,
    val kalmanEnabled: Boolean = false,
    val cautionSeconds: Double = 120.0,
    val warningSeconds: Double = 20.0,
    // Internal, not operator-facing:
    val hysteresisFraction: Double = 0.10, // de-escalation band so tiers can't flap on a boundary
    val minRingRadiusMeters: Double = 100.0, // a slow/stationary aircraft still owns this bubble
)
