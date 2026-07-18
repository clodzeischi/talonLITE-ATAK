package com.atakmap.android.talonlite.core.alert

import com.atakmap.android.talonlite.core.model.Config
import org.junit.Assert.assertEquals
import org.junit.Test

class RingGeometryTest {
    private val config = Config(cautionSeconds = 180.0, warningSeconds = 20.0, minRingRadiusMeters = 100.0)

    @Test fun cautionScalesWithGroundspeed() {
        // 50 m/s helo covers 9 km in 180 s — the worked example from the design doc.
        assertEquals(9_000.0, RingGeometry.cautionRadiusMeters(50.0, config), 1e-6)
    }

    @Test fun warningScalesWithGroundspeed() {
        assertEquals(1_000.0, RingGeometry.warningRadiusMeters(50.0, config), 1e-6)
    }

    @Test fun slowTrackFloorsAtMinimum() {
        // 1 m/s * 20 s = 20 m, below the 100 m floor.
        assertEquals(100.0, RingGeometry.warningRadiusMeters(1.0, config), 1e-6)
    }

    @Test fun stationaryTrackStillOwnsMinimumBubble() {
        assertEquals(100.0, RingGeometry.cautionRadiusMeters(0.0, config), 1e-6)
    }
}
