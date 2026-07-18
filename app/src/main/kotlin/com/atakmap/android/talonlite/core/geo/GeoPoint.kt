package com.atakmap.android.talonlite.core.geo

/**
 * Immutable WGS-84 position. This is a pure core type, deliberately NOT ATAK's
 * `com.atakmap.coremap.maps.coords.GeoPoint` — the core never imports atak/android.
 * The adapter converts between the two.
 */
data class GeoPoint(
    val latitudeDeg: Double,
    val longitudeDeg: Double,
    val altitudeMeters: Double = 0.0,
)
