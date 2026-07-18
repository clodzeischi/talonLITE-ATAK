package com.atakmap.android.talonlite.core.geo

import org.junit.Assert.assertEquals
import org.junit.Test

class LocalFrameTest {
    private val origin = GeoPoint(30.0, -97.0)
    private val frame = LocalFrame(origin)

    @Test fun roundTripsThroughEastNorth() {
        val point = GeoPoint(30.01, -96.98)
        val (east, north) = frame.toEastNorth(point)
        val back = frame.toGeo(east, north)
        assertEquals(point.latitudeDeg, back.latitudeDeg, 1e-9)
        assertEquals(point.longitudeDeg, back.longitudeDeg, 1e-9)
    }

    @Test fun originIsTheZeroPoint() {
        val (east, north) = frame.toEastNorth(origin)
        assertEquals(0.0, east, 1e-9)
        assertEquals(0.0, north, 1e-9)
    }

    @Test fun northOfOriginIsPositiveNorthOnly() {
        val (east, north) = frame.toEastNorth(GeoPoint(30.01, -97.0))
        assertEquals(0.0, east, 1e-6)
        assertEquals(1112.0, north, 5.0) // 0.01° lat ≈ 1112 m
    }

    @Test fun eastOfOriginIsPositiveEastOnly() {
        val (east, north) = frame.toEastNorth(GeoPoint(30.0, -96.99))
        assertEquals(0.0, north, 1e-6)
        assertEquals(963.0, east, 5.0) // 0.01° lon at 30° lat ≈ 963 m
    }
}
