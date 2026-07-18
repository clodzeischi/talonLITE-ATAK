package com.atakmap.android.talonlite.core.geo

import org.junit.Assert.assertEquals
import org.junit.Test

class HaversineTest {
    @Test fun oneDegreeOfLongitudeAtEquatorIsAbout111km() {
        val d = Haversine.distanceMeters(GeoPoint(0.0, 0.0), GeoPoint(0.0, 1.0))
        assertEquals(111_195.0, d, 50.0)
    }

    @Test fun oneDegreeOfLatitudeIsAbout111km() {
        val d = Haversine.distanceMeters(GeoPoint(0.0, 0.0), GeoPoint(1.0, 0.0))
        assertEquals(111_195.0, d, 50.0)
    }

    @Test fun samePointIsZero() {
        val p = GeoPoint(30.0, -97.0)
        assertEquals(0.0, Haversine.distanceMeters(p, p), 1e-6)
    }

    @Test fun altitudeIsIgnoredHorizontalRangeOnly() {
        val ground = GeoPoint(30.0, -97.0, 0.0)
        val overhead = GeoPoint(30.0, -97.0, 500.0)
        assertEquals(0.0, Haversine.distanceMeters(ground, overhead), 1e-6)
    }
}
