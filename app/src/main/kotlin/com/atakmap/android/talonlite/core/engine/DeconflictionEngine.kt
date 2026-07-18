package com.atakmap.android.talonlite.core.engine

import com.atakmap.android.talonlite.core.alert.AlertTier
import com.atakmap.android.talonlite.core.alert.RingGeometry
import com.atakmap.android.talonlite.core.alert.TierEvaluator
import com.atakmap.android.talonlite.core.classify.AirTypeClassifier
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
 *   3. render the whole threat set,
 *   4. fire WARNING-tier alerts on transitions (edge-triggered).
 *
 * State held is only the per-track previous tier — for hysteresis and edge detection.
 * Confined to the main thread by the caller. Total: it must never throw (an uncaught
 * exception in an in-process plugin can destabilise the operator's whole ATAK picture),
 * so every path here is pure arithmetic on already-validated finite inputs.
 */
class DeconflictionEngine(
    private val renderer: Renderer,
    private val alertSink: AlertSink,
) {
    private val tierByUid = mutableMapOf<String, AlertTier>()

    fun update(config: Config, tracks: List<AirTrack>) {
        val usable = tracks.filter { it.isUsable() }
        val self = usable.firstOrNull { it.isSelf }

        val threats = usable.filter { track ->
            !track.isSelf &&
                config.processes(AirTypeClassifier.classify(track.cotType)) &&
                withinGate(track, self, config)
        }

        val tiers: Map<String, AlertTier> =
            if (self != null) threats.associate { it.uid to tierFor(it, self, config) }
            else emptyMap()

        renderer.render(threats.map { it.toRenderState(config, tiers[it.uid] ?: AlertTier.NONE) })

        reconcileAlerts(threats, tiers)
    }

    private fun tierFor(threat: AirTrack, self: AirTrack, config: Config): AlertTier =
        TierEvaluator.evaluate(
            previous = tierByUid[threat.uid] ?: AlertTier.NONE,
            rangeMeters = Haversine.distanceMeters(self.position, threat.position),
            cautionRadiusMeters = RingGeometry.cautionRadiusMeters(threat.groundSpeedMps, config),
            warningRadiusMeters = RingGeometry.warningRadiusMeters(threat.groundSpeedMps, config),
            hysteresisFraction = config.hysteresisFraction,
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
        val vanished = tierByUid.keys.filter { it !in present }
        for (uid in vanished) {
            if (tierByUid[uid] == AlertTier.WARNING) alertSink.onCleared(uid)
            tierByUid.remove(uid)
        }
    }

    private fun withinGate(track: AirTrack, self: AirTrack?, config: Config): Boolean =
        // No self reference yet (drone not airborne / not linked): we can't range-gate, so
        // render everything of the processed classes but raise no proximity alerts.
        self == null || Haversine.distanceMeters(self.position, track.position) <= config.rangeGateMeters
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

private fun AirTrack.toRenderState(config: Config, tier: AlertTier): RenderState = RenderState(
    uid = uid,
    callsign = callsign,
    position = position,
    courseDeg = courseDeg,
    cautionRadiusMeters = RingGeometry.cautionRadiusMeters(groundSpeedMps, config),
    warningRadiusMeters = RingGeometry.warningRadiusMeters(groundSpeedMps, config),
    tier = tier,
)
