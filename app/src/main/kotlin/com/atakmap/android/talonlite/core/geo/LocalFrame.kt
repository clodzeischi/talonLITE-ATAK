package com.atakmap.android.talonlite.core.geo

import kotlin.math.cos

/**
 * A local east-north tangent plane in metres, anchored at [origin]. Accurate enough for the
 * ~10 km neighbourhood the plugin cares about, and it lets the Kalman filter run in a flat
 * Cartesian frame (metres, m/s) instead of on angular lat/lon. East = +x, North = +y.
 */
class LocalFrame(private val origin: GeoPoint) {
    private val metersPerDegLat = DEG_TO_RAD * EARTH_RADIUS_METERS
    private val metersPerDegLon = DEG_TO_RAD * EARTH_RADIUS_METERS * cos(origin.latitudeDeg * DEG_TO_RAD)

    fun toEastNorth(point: GeoPoint): Pair<Double, Double> {
        val east = (point.longitudeDeg - origin.longitudeDeg) * metersPerDegLon
        val north = (point.latitudeDeg - origin.latitudeDeg) * metersPerDegLat
        return east to north
    }

    fun toGeo(eastMeters: Double, northMeters: Double): GeoPoint = GeoPoint(
        latitudeDeg = origin.latitudeDeg + northMeters / metersPerDegLat,
        longitudeDeg = origin.longitudeDeg + eastMeters / metersPerDegLon,
        altitudeMeters = origin.altitudeMeters,
    )

    private companion object {
        const val EARTH_RADIUS_METERS = 6_371_008.8
        const val DEG_TO_RAD = Math.PI / 180.0
    }
}
