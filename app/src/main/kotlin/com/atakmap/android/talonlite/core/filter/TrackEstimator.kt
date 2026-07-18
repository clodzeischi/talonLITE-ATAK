package com.atakmap.android.talonlite.core.filter

import com.atakmap.android.talonlite.core.geo.GeoPoint
import com.atakmap.android.talonlite.core.geo.LocalFrame
import com.atakmap.android.talonlite.core.math.Matrix
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Per-track estimator: converts each CoT observation into a local flat frame, drives a
 * [CvKalmanFilter], and produces a leading [Estimate] at a requested wall-clock "now".
 *
 * Leading compensates transport lag — we render the aircraft's likely *current* position,
 * not the stale fix. When a maneuver is detected (large innovation) we halve the lead, since
 * prediction is least trustworthy through a turn; the uncertainty bubble grows there anyway.
 */
class TrackEstimator(
    firstPosition: GeoPoint,
    firstGroundSpeedMps: Double,
    firstCourseDeg: Double,
    firstCotTimeMillis: Long,
    private val maxLeadSeconds: Double = 8.0,
    private val maneuverGate: Double = 3.0, // normalized-innovation threshold
) {
    private val frame = LocalFrame(firstPosition)
    private val filter: CvKalmanFilter
    private var lastCotTimeMillis = firstCotTimeMillis
    private var maneuvering = false

    init {
        val (east, north) = frame.toEastNorth(firstPosition)
        val (vEast, vNorth) = eastNorthVelocity(firstGroundSpeedMps, firstCourseDeg)
        filter = CvKalmanFilter(
            initialState = Matrix.column(east, north, vEast, vNorth),
            // start uncertain but not wild: ~30 m position, ~5 m/s velocity 1σ.
            initialCovariance = Matrix.diagonal(900.0, 900.0, 25.0, 25.0),
        )
    }

    fun observe(position: GeoPoint, groundSpeedMps: Double, courseDeg: Double, cotTimeMillis: Long) {
        filter.predict((cotTimeMillis - lastCotTimeMillis) / 1000.0)
        val (east, north) = frame.toEastNorth(position)
        val (vEast, vNorth) = eastNorthVelocity(groundSpeedMps, courseDeg)
        val surprise = filter.update(Matrix.column(east, north, vEast, vNorth))
        maneuvering = surprise > maneuverGate
        lastCotTimeMillis = cotTimeMillis
    }

    fun estimateAt(nowMillis: Long): Estimate {
        val rawLead = (nowMillis - lastCotTimeMillis) / 1000.0
        // never lead backwards; cap the horizon; shorten it while maneuvering.
        val lead = min(maxLeadSeconds, max(0.0, rawLead)) * (if (maneuvering) 0.5 else 1.0)
        val (east, north) = filter.projectedPosition(lead)
        return Estimate(
            position = frame.toGeo(east, north),
            groundSpeedMps = hypot(filter.velocityEast, filter.velocityNorth),
            courseDeg = bearingDeg(filter.velocityEast, filter.velocityNorth),
            uncertaintyRadiusMeters = filter.positionSigmaMeters(lead),
            leadSeconds = lead,
        )
    }

    private fun eastNorthVelocity(speedMps: Double, courseDeg: Double): Pair<Double, Double> {
        // course is a compass bearing (0 = north, 90 = east): east = sin, north = cos.
        val rad = courseDeg * Math.PI / 180.0
        return speedMps * sin(rad) to speedMps * cos(rad)
    }

    private fun bearingDeg(vEast: Double, vNorth: Double): Double =
        (atan2(vEast, vNorth) * 180.0 / Math.PI + 360.0) % 360.0
}
