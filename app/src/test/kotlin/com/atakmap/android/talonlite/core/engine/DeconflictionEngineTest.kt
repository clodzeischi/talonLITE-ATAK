package com.atakmap.android.talonlite.core.engine

import com.atakmap.android.talonlite.core.geo.GeoPoint
import com.atakmap.android.talonlite.core.model.AirTrack
import com.atakmap.android.talonlite.core.model.Config
import com.atakmap.android.talonlite.core.port.AlertSink
import com.atakmap.android.talonlite.core.port.Renderer
import io.mockk.mockk
import io.mockk.verify
import org.junit.Test

/**
 * Seam-level behaviour of the engine. mockk stands in for the two output ports; we assert
 * what the engine DID (rendered / alerted), never how it computed it.
 *
 * Geometry note: 0.001° of latitude ≈ 111 m, so helo(30.004) is ~445 m from self(30.000)
 * — inside the 1 km warning ring (50 m/s × 20 s) — and helo(30.05) is ~5.5 km — outside it.
 */
class DeconflictionEngineTest {
    private val renderer = mockk<Renderer>(relaxed = true)
    private val alertSink = mockk<AlertSink>(relaxed = true)
    private val engine = DeconflictionEngine(renderer, alertSink)
    private val config = Config() // manned on, unmanned off, 15 km gate, caution 120 s, warning 20 s

    private fun self() = AirTrack(
        uid = "SELF", callsign = "DPS-UAS-1", cotType = "a-f-A-M-F-Q",
        position = GeoPoint(30.0, -97.0), groundSpeedMps = 15.0, courseDeg = 0.0,
        cotTimeMillis = 0L, isSelf = true,
    )

    private fun helo(lat: Double, uid: String = "HELO", cotType: String = "a-f-A-M-H") = AirTrack(
        uid = uid, callsign = "LIFEFLIGHT", cotType = cotType,
        position = GeoPoint(lat, -97.0), groundSpeedMps = 50.0, courseDeg = 180.0,
        cotTimeMillis = 0L, isSelf = false,
    )

    @Test fun distantMannedTrackRendersButDoesNotWarn() {
        engine.update(config, listOf(self(), helo(30.05)))
        verify { renderer.render(any()) }
        verify(exactly = 0) { alertSink.onWarning(any(), any()) }
    }

    @Test fun crossingIntoWarningFiresOnceOnTransition() {
        engine.update(config, listOf(self(), helo(30.05))) // ~5.5 km (caution)
        engine.update(config, listOf(self(), helo(30.005))) // ~555 m (warning)
        engine.update(config, listOf(self(), helo(30.004))) // ~445 m (still warning)
        verify(exactly = 1) { alertSink.onWarning("HELO", "LIFEFLIGHT") }
    }

    @Test fun leavingWarningClearsItOnce() {
        engine.update(config, listOf(self(), helo(30.004))) // inside
        engine.update(config, listOf(self(), helo(30.05))) // well outside
        verify(exactly = 1) { alertSink.onCleared("HELO") }
    }

    @Test fun unmannedThreatIgnoredWhenToggleOff() {
        engine.update(config, listOf(self(), helo(30.004, uid = "DRONE", cotType = "a-f-A-M-H-Q")))
        verify(exactly = 0) { alertSink.onWarning(any(), any()) }
    }

    @Test fun unmannedThreatWarnsWhenToggleOn() {
        engine.update(
            config.copy(processUnmanned = true),
            listOf(self(), helo(30.004, uid = "DRONE", cotType = "a-f-A-M-H-Q")),
        )
        verify(exactly = 1) { alertSink.onWarning("DRONE", any()) }
    }

    @Test fun malformedTrackIsSkippedNotThrown() {
        val bad = helo(30.004).copy(position = GeoPoint(Double.NaN, Double.NaN))
        engine.update(config, listOf(self(), bad)) // must not throw
        verify(exactly = 0) { alertSink.onWarning(any(), any()) }
    }

    @Test fun noSelfTrackMeansNoAlertsButStillRenders() {
        engine.update(config, listOf(helo(30.004)))
        verify { renderer.render(any()) }
        verify(exactly = 0) { alertSink.onWarning(any(), any()) }
    }
}
