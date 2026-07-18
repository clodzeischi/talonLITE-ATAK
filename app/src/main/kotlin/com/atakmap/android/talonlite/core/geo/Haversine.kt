package com.atakmap.android.talonlite.core.geo

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Great-circle (horizontal) distance between two positions.
 *
 * v1 is deliberately 2D: the alert rings are horizontal keep-outs scaled by groundspeed,
 * so the range they are compared against must be horizontal too. Altitude is carried on
 * [GeoPoint] for a future slant/3D refinement but is ignored here.
 */
object Haversine {
    private const val EARTH_RADIUS_METERS = 6_371_008.8 // IUGG mean radius

    fun distanceMeters(a: GeoPoint, b: GeoPoint): Double {
        val lat1 = Math.toRadians(a.latitudeDeg)
        val lat2 = Math.toRadians(b.latitudeDeg)
        val dLat = lat2 - lat1
        val dLon = Math.toRadians(b.longitudeDeg - a.longitudeDeg)
        val h = sin(dLat / 2) * sin(dLat / 2) +
            cos(lat1) * cos(lat2) * sin(dLon / 2) * sin(dLon / 2)
        return EARTH_RADIUS_METERS * 2 * atan2(sqrt(h), sqrt(1 - h))
    }
}
