package com.atakmap.android.talonlite.core.engine

import com.atakmap.android.talonlite.core.alert.AlertTier
import com.atakmap.android.talonlite.core.geo.GeoPoint

/**
 * Everything the renderer needs to draw one shadow aircraft: where to put it (the raw fix
 * in Kalman-off mode; the smoothed/led estimate once Kalman is added), the heading for the
 * FOV wedge, the two ring radii, and the current tier so it can colour the rings.
 *
 * Pure data — no ATAK types. The adapter turns this into MapItems.
 */
data class RenderState(
    val uid: String,
    val callsign: String?,
    val position: GeoPoint,
    val courseDeg: Double,
    val cautionRadiusMeters: Double,
    val warningRadiusMeters: Double,
    val tier: AlertTier,
)
