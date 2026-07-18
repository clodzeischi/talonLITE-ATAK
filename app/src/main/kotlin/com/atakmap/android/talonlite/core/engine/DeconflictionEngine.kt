package com.atakmap.android.talonlite.core.engine

import com.atakmap.android.talonlite.core.alert.AlertTier
import com.atakmap.android.talonlite.core.alert.RingGeometry
import com.atakmap.android.talonlite.core.alert.TierEvaluator
import com.atakmap.android.talonlite.core.classify.AirTypeClassifier
import com.atakmap.android.talonlite.core.filter.TrackEstimator
import com.atakmap.android.talonlite.core.geo.GeoPoint
import com.atakmap.android.talonlite.core.geo.Haversine
import com.atakmap.android.talonlite.core.model.AirClass
import com.atakmap.android.talonlite.core.model.AirTrack
import com.atakmap.android.talonlite.core.model.Config
import com.atakmap.android.talonlite.core.port.AlertSink
import com.atakmap.android.talonlite.core.port.Renderer

/**
 * The single-threaded safety core. One [update] per tick:
 *   1. drop unusable observations, find the self (reference) track,
 *   2. keep only the threats the toggles process, inside the range gate,
 *   3. resolve each threat's kinematics — raw fix, or the leading Kalman estimate when the
 *      toggle is on (the estimate drives BOTH the rendered position and the alert geometry),
 *   4. render the whole threat set,
 *   5. fire WARNING-tier alerts on transitions (edge-triggered).
 *
 * State held is the per-track previous tier (hysteresis + edge detection) and, in Kalman
 * mode, a per-track [TrackEstimator]. Confined to the main thread by the caller. Total: it
 * must never throw — an uncaught exception in an in-process plugin can destabilise the
 * operator's whole ATAK picture — so every path is arithmetic on already-validated inputs.
 */
class DeconflictionEngine(
    private val renderer: Renderer,
    private val alertSink: AlertSink,
) {
    private val tierByUid = mutableMapOf<String, AlertTier>()
    private val estimatorByUid = mutableMapOf<String, TrackEstimator>()

    /** [nowMillis] is wall-clock at tick time; used only for Kalman leading (ignored when off). */
    fun update(config: Config, tracks: List<AirTrack>, nowMillis: Long = 0L) {
        if (!config.kalmanEnabled) estimatorByUid.clear()

        val usable = tracks.filter { it.isUsable() }
        val self = usable.firstOrNull { it.isSelf }

        val threats = usable.filter { track ->
            !track.isSelf &&
                config.processes(AirTypeClassifier.classify(track.cotType)) &&
                withinGate(track, self, config)
        }

        val kinematics = threats.associate { it.uid to kinematicsFor(it, config, nowMillis) }

        val tiers: Map<String, AlertTier> =
            if (self != null) threats.associate { it.uid to tierFor(it, kinematics.getValue(it.uid), self, config) }
            else emptyMap()

        renderer.render(
            threats.map { renderStateFor(it, config, kinematics.getValue(it.uid), tiers[it.uid] ?: AlertTier.NONE) },
        )

        reconcileAlerts(threats, tiers)
    }

    private fun kinematicsFor(track: AirTrack, config: Config, nowMillis: Long): Kinematics {
        if (!config.kalmanEnabled) {
            return Kinematics(track.position, track.groundSpeedMps, track.courseDeg, 0.0)
        }
        val estimator = estimatorByUid.getOrPut(track.uid) {
            TrackEstimator(track.position, track.groundSpeedMps, track.courseDeg, track.cotTimeMillis)
        }
        estimator.observe(track.position, track.groundSpeedMps, track.courseDeg, track.cotTimeMillis)
        val estimate = estimator.estimateAt(nowMillis)
        return Kinematics(
            estimate.position, estimate.groundSpeedMps, estimate.courseDeg, estimate.uncertaintyRadiusMeters,
        )
    }

    private fun tierFor(track: AirTrack, kin: Kinematics, self: AirTrack, config: Config): AlertTier =
        TierEvaluator.evaluate(
            previous = tierByUid[track.uid] ?: AlertTier.NONE,
            rangeMeters = Haversine.distanceMeters(self.position, kin.position),
            cautionRadiusMeters = RingGeometry.cautionRadiusMeters(kin.groundSpeedMps, config),
            warningRadiusMeters = RingGeometry.warningRadiusMeters(kin.groundSpeedMps, config),
            hysteresisFraction = config.hysteresisFraction,
        )

    private fun renderStateFor(track: AirTrack, config: Config, kin: Kinematics, tier: AlertTier): RenderState =
        RenderState(
            uid = track.uid,
            callsign = track.callsign,
            position = kin.position,
            courseDeg = kin.courseDeg,
            cautionRadiusMeters = RingGeometry.cautionRadiusMeters(kin.groundSpeedMps, config),
            warningRadiusMeters = RingGeometry.warningRadiusMeters(kin.groundSpeedMps, config),
            tier = tier,
            uncertaintyRadiusMeters = kin.uncertaintyRadiusMeters,
        )

    /** Emit WARNING enter/leave edges, then forget tracks that vanished this tick. */
    private fun reconcileAlerts(threats: List<AirTrack>, tiers: Map<String, AlertTier>) {
        for (threat in threats) {
            val prev = tierByUid[threat.uid] ?: AlertTier.NONE
            val now = tiers[threat.uid] ?: AlertTier.NONE
            if (prev != AlertTier.WARNING && now == AlertTier.WARNING) {
                alertSink.onWarning(threat.uid, threat.callsign)
            } else if (prev == AlertTier.WARNING && now != AlertTier.WARNING) {
                alertSink.onCleared(threat.uid)
            }
            tierByUid[threat.uid] = now
        }

        val present = threats.mapTo(HashSet()) { it.uid }
        val vanished = (tierByUid.keys + estimatorByUid.keys).filter { it !in present }.toSet()
        for (uid in vanished) {
            if (tierByUid[uid] == AlertTier.WARNING) alertSink.onCleared(uid)
            tierByUid.remove(uid)
            estimatorByUid.remove(uid)
        }
    }

    private fun withinGate(track: AirTrack, self: AirTrack?, config: Config): Boolean =
        // No self reference yet (drone not airborne / not linked): we can't range-gate, so
        // render everything of the processed classes but raise no proximity alerts.
        self == null || Haversine.distanceMeters(self.position, track.position) <= config.rangeGateMeters

    /** Resolved position/velocity for one threat this tick — raw fix or leading estimate. */
    private data class Kinematics(
        val position: GeoPoint,
        val groundSpeedMps: Double,
        val courseDeg: Double,
        val uncertaintyRadiusMeters: Double,
    )
}

/** An observation we can safely do math on. Malformed CoT is dropped here, not downstream. */
private fun AirTrack.isUsable(): Boolean =
    position.latitudeDeg.isFinite() && position.longitudeDeg.isFinite() &&
        groundSpeedMps.isFinite() && groundSpeedMps >= 0.0 &&
        courseDeg.isFinite()

private fun Config.processes(kind: AirClass): Boolean = when (kind) {
    AirClass.MANNED -> processManned
    AirClass.UNMANNED -> processUnmanned
    AirClass.OTHER -> false
}
