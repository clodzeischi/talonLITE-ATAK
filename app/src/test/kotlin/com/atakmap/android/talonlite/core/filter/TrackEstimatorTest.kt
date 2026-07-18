package com.atakmap.android.talonlite.core.filter

import com.atakmap.android.talonlite.core.geo.GeoPoint
import com.atakmap.android.talonlite.core.geo.Haversine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackEstimatorTest {
    private val start = GeoPoint(30.0, -97.0)

    /** A helo heading due east (course 90) at 50 m/s, first fix at t = 0. */
    private fun eastboundHelo() = TrackEstimator(
        firstPosition = start,
        firstGroundSpeedMps = 50.0,
        firstCourseDeg = 90.0,
        firstCotTimeMillis = 0L,
    )

    @Test fun withZeroLeadEstimateSitsNearTheFixWithReportedKinematics() {
        val est = eastboundHelo().estimateAt(0L)
        assertTrue(Haversine.distanceMeters(start, est.position) < 5.0)
        assertEquals(50.0, est.groundSpeedMps, 1.0)
        assertEquals(90.0, est.courseDeg, 2.0)
        assertEquals(0.0, est.leadSeconds, 1e-9)
    }

    @Test fun leadsForwardToCompensateLatency() {
        // 2 s after the fix, the aircraft should be projected ~100 m to the east.
        val est = eastboundHelo().estimateAt(2_000L)
        assertEquals(2.0, est.leadSeconds, 1e-9)
        assertEquals(100.0, Haversine.distanceMeters(start, est.position), 10.0)
        assertTrue("should have moved east", est.position.longitudeDeg > start.longitudeDeg)
    }

    @Test fun leadIsCappedAtTheHorizon() {
        val est = eastboundHelo().estimateAt(30_000L) // 30 s later, capped to 8 s
        assertEquals(8.0, est.leadSeconds, 1e-9)
    }

    @Test fun neverLeadsBackwardForAnOutOfOrderNow() {
        val est = eastboundHelo().estimateAt(-5_000L)
        assertEquals(0.0, est.leadSeconds, 1e-9)
    }

    @Test fun uncertaintyGrowsWithLead() {
        val estimator = eastboundHelo()
        val near = estimator.estimateAt(0L).uncertaintyRadiusMeters
        val far = estimator.estimateAt(8_000L).uncertaintyRadiusMeters
        assertTrue("bubble should grow with lead ($near -> $far)", far > near)
    }
}
