package com.atakmap.android.talonlite.core.engine

import com.atakmap.android.talonlite.core.geo.GeoPoint
import com.atakmap.android.talonlite.core.model.AirTrack
import com.atakmap.android.talonlite.core.model.Config
import com.atakmap.android.talonlite.core.port.AlertSink
import com.atakmap.android.talonlite.core.port.Renderer
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Kalman-mode behaviour of the engine. Focus: the leading estimate feeds BOTH the rendered
 * position and the alert geometry (our agreed reversal of "pixels only"), and the uncertainty
 * bubble is surfaced to the renderer.
 *
 * Scenario: self at (30, -97); a 50 m/s helo 1100 m due north closing straight south. Its raw
 * fix is just outside the 1 km warning ring (50 m/s × 20 s); after a 3 s lead it is ~950 m —
 * inside. So Kalman-on warns and Kalman-off does not, on the very same fix.
 */
class DeconflictionEngineKalmanTest {
    private val self = AirTrack(
        uid = "SELF", callsign = "DPS-UAS-1", cotType = "a-f-A-M-F-Q",
        position = GeoPoint(30.0, -97.0), groundSpeedMps = 15.0, courseDeg = 0.0,
        cotTimeMillis = 1_000L, isSelf = true,
    )

    // 1100 m north of self ≈ +0.009892° latitude; heading due south at 50 m/s.
    private val closingHelo = AirTrack(
        uid = "HELO", callsign = "LIFEFLIGHT", cotType = "a-f-A-M-H",
        position = GeoPoint(30.009892, -97.0), groundSpeedMps = 50.0, courseDeg = 180.0,
        cotTimeMillis = 1_000L, isSelf = false,
    )

    private val nowMillis = 4_000L // 3 s after the fix

    @Test fun kalmanOffDoesNotWarnOnTheStaleOutsideFix() {
        val alertSink = mockk<AlertSink>(relaxed = true)
        val engine = DeconflictionEngine(mockk(relaxed = true), alertSink)
        engine.update(Config(kalmanEnabled = false), listOf(self, closingHelo), nowMillis)
        verify(exactly = 0) { alertSink.onWarning(any(), any()) }
    }

    @Test fun kalmanOnLeadsTheHeloIntoWarning() {
        val alertSink = mockk<AlertSink>(relaxed = true)
        val engine = DeconflictionEngine(mockk(relaxed = true), alertSink)
        engine.update(Config(kalmanEnabled = true), listOf(self, closingHelo), nowMillis)
        verify(exactly = 1) { alertSink.onWarning("HELO", "LIFEFLIGHT") }
    }

    @Test fun kalmanModeSurfacesAnUncertaintyBubbleToTheRenderer() {
        val rendered = mutableListOf<RenderState>()
        val renderer = Renderer { states -> rendered += states }
        val engine = DeconflictionEngine(renderer, mockk(relaxed = true))
        engine.update(Config(kalmanEnabled = true), listOf(self, closingHelo), nowMillis)
        assertTrue("expected a rendered threat", rendered.isNotEmpty())
        assertTrue("bubble should be non-zero in Kalman mode", rendered.first().uncertaintyRadiusMeters > 0.0)
    }
}
