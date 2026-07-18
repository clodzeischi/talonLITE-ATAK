package com.atakmap.android.talonlite.core.filter

import com.atakmap.android.talonlite.core.math.Matrix
import kotlin.math.sqrt

/**
 * Constant-velocity Kalman filter over the state [east, north, vEast, vNorth] (metres, m/s)
 * in a local flat frame. Each PLI observes the FULL state — position from the CoT point,
 * velocity from the reported track course/speed — so the measurement model is the identity
 * and a turn shows up in the velocity channel at the very next fix.
 *
 * CV is deliberately simple and overshoots hard maneuvers; [update] returns the normalized
 * innovation so the caller can notice a maneuver and react. CTRV/IMM is a later refinement.
 */
class CvKalmanFilter(
    initialState: Matrix, // 4x1: east, north, vEast, vNorth
    initialCovariance: Matrix, // 4x4
    positionVarianceMeters2: Double = 100.0, // ~10 m GPS 1σ
    velocityVarianceMps2: Double = 4.0, // ~2 m/s reported-speed 1σ
    private val accelSpectralDensity: Double = 4.0, // process noise (m/s²)² ~ helo agility
) {
    var state: Matrix = initialState
        private set
    var covariance: Matrix = initialCovariance
        private set

    private val measurementNoise = Matrix.diagonal(
        positionVarianceMeters2, positionVarianceMeters2, velocityVarianceMps2, velocityVarianceMps2,
    )

    fun predict(dtSeconds: Double) {
        if (dtSeconds <= 0.0) return // same-timestamp or out-of-order fix: nothing to roll forward
        val f = transition(dtSeconds)
        state = f * state
        covariance = f * covariance * f.transpose() + processNoise(dtSeconds)
    }

    /** Fuse a full-state measurement; returns the normalized innovation (maneuver magnitude). */
    fun update(measurement: Matrix): Double {
        val innovation = measurement - state // y = z - Hx, H = I
        val innovationCov = covariance + measurementNoise // S = HPHᵀ + R
        val inverseCov = innovationCov.inverse()
        val gain = covariance * inverseCov // K = PHᵀS⁻¹
        state = state + gain * innovation
        covariance = (Matrix.identity(4) - gain) * covariance
        val mahalanobis2 = (innovation.transpose() * inverseCov * innovation)[0, 0]
        return sqrt(maxOf(0.0, mahalanobis2))
    }

    /** Position (east, north) after leading the state forward by [seconds], without mutating it. */
    fun projectedPosition(seconds: Double): Pair<Double, Double> {
        val east = state[0, 0] + state[2, 0] * seconds
        val north = state[1, 0] + state[3, 0] * seconds
        return east to north
    }

    val velocityEast: Double get() = state[2, 0]
    val velocityNorth: Double get() = state[3, 0]

    /** 1σ position uncertainty (metres, radius), grown for a lead of [seconds]. */
    fun positionSigmaMeters(seconds: Double = 0.0): Double {
        val varEast = covariance[0, 0] + seconds * seconds * covariance[2, 2]
        val varNorth = covariance[1, 1] + seconds * seconds * covariance[3, 3]
        return sqrt(maxOf(0.0, varEast) + maxOf(0.0, varNorth))
    }

    private fun transition(dt: Double): Matrix = Matrix.of(
        4, 4,
        1.0, 0.0, dt, 0.0,
        0.0, 1.0, 0.0, dt,
        0.0, 0.0, 1.0, 0.0,
        0.0, 0.0, 0.0, 1.0,
    )

    /** Discrete white-noise-acceleration process noise. */
    private fun processNoise(dt: Double): Matrix {
        val q = accelSpectralDensity
        val dt2 = dt * dt
        val dt3 = dt2 * dt
        val dt4 = dt3 * dt
        return Matrix.of(
            4, 4,
            dt4 / 4 * q, 0.0, dt3 / 2 * q, 0.0,
            0.0, dt4 / 4 * q, 0.0, dt3 / 2 * q,
            dt3 / 2 * q, 0.0, dt2 * q, 0.0,
            0.0, dt3 / 2 * q, 0.0, dt2 * q,
        )
    }
}
