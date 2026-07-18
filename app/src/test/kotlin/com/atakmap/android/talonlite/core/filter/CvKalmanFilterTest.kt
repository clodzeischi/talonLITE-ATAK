package com.atakmap.android.talonlite.core.filter

import com.atakmap.android.talonlite.core.math.Matrix
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CvKalmanFilterTest {
    /** Start with the wrong velocity, then feed consistent constant-velocity fixes. */
    private fun filterStartingStationary() = CvKalmanFilter(
        initialState = Matrix.column(0.0, 0.0, 0.0, 0.0),
        initialCovariance = Matrix.diagonal(1_000.0, 1_000.0, 1_000.0, 1_000.0),
    )

    @Test fun convergesToTrueConstantVelocity() {
        val filter = filterStartingStationary()
        val trueVEast = 50.0
        // 10 fixes, 1 s apart, moving due east at 50 m/s.
        for (t in 1..10) {
            filter.predict(1.0)
            filter.update(Matrix.column(trueVEast * t, 0.0, trueVEast, 0.0))
        }
        assertEquals(trueVEast, filter.velocityEast, 1.0)
        assertEquals(0.0, filter.velocityNorth, 1.0)
        assertEquals(500.0, filter.state[0, 0], 5.0)
    }

    @Test fun steadyMotionProducesSmallInnovationsAManeuverProducesLarge() {
        val filter = filterStartingStationary()
        for (t in 1..6) {
            filter.predict(1.0)
            filter.update(Matrix.column(50.0 * t, 0.0, 50.0, 0.0))
        }
        // Consistent next fix: unsurprising.
        filter.predict(1.0)
        val steady = filter.update(Matrix.column(350.0, 0.0, 50.0, 0.0))

        // Now a hard, unexpected jump north: surprising.
        filter.predict(1.0)
        val maneuver = filter.update(Matrix.column(400.0, 300.0, 50.0, 60.0))

        assertTrue("steady innovation should be small, was $steady", steady < 3.0)
        assertTrue("maneuver innovation should be large, was $maneuver", maneuver > 3.0)
    }

    @Test fun projectsPositionForwardAlongVelocity() {
        val filter = filterStartingStationary()
        for (t in 1..8) {
            filter.predict(1.0)
            filter.update(Matrix.column(50.0 * t, 0.0, 50.0, 0.0))
        }
        val (eastNow, _) = filter.projectedPosition(0.0)
        val (eastLed, _) = filter.projectedPosition(2.0)
        assertEquals(100.0, eastLed - eastNow, 2.0) // 50 m/s * 2 s
    }
}
