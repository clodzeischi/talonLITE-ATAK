package com.atakmap.android.talonlite.adapter

import com.atakmap.android.talonlite.core.model.AirTrack
import com.atakmap.coremap.cot.event.CotDetail
import com.atakmap.coremap.cot.event.CotEvent
import com.atakmap.coremap.maps.coords.GeoPoint as AtakGeoPoint
import com.atakmap.android.talonlite.core.geo.GeoPoint as CoreGeoPoint

/** A parsed observation plus the CoT stale time the [TrackStore] uses to expire it. */
data class ParsedTrack(val track: AirTrack, val staleMillis: Long)

/**
 * Turns an inbound ATAK [CotEvent] into the core's ATAK-free [AirTrack]. The single point where a
 * CoT crosses into the core, and the one adapter class worth unit-testing — it is pure given the
 * event and the device UID (no ATAK singletons touched), so tests build real [CotEvent]s and assert
 * on the result.
 *
 * Responsibilities are deliberately narrow: parse geometry + kinematics + identity. It does NOT
 * decide manned/unmanned (that is [com.atakmap.android.talonlite.core.classify.AirTypeClassifier],
 * from [AirTrack.cotType]) and it does NOT filter by type — the listener prefilters friendly-air.
 * Anything malformed yields `null` or a safe default; nothing here throws.
 */
object AirTrackParser {
    /** Fallback stale window when a CoT omits `stale` (real air PLIs always set it). */
    private const val DEFAULT_STALE_GRACE_MS = 60_000L

    private const val TRACK = "track"
    private const val CONTACT = "contact"
    private const val LINK = "link"
    private const val RELATION = "relation"
    private const val PARENT = "p-p"
    private const val UID = "uid"
    private const val UASTOOL = "_uastool"
    private const val ROUTE = "_route"
    private const val SENDER = "sender"

    /**
     * @param myDeviceUid `MapView.getDeviceUid()` at call time; used only to decide [AirTrack.isSelf].
     * @param fallbackNowMillis clock used only when the event omits time/stale (keeps the parser pure).
     */
    fun parse(
        event: CotEvent,
        myDeviceUid: String?,
        fallbackNowMillis: Long = System.currentTimeMillis(),
    ): ParsedTrack? {
        val type = event.type ?: return null
        val uid = event.uid ?: return null
        val point = event.cotPoint ?: return null
        val lat = point.lat
        val lon = point.lon
        if (!AtakGeoPoint.isValid(lat, lon)) return null

        val detail: CotDetail? = event.detail
        val track = detail?.getChild(TRACK)
        val hae = point.hae

        return ParsedTrack(
            track = AirTrack(
                uid = uid,
                callsign = detail?.getChild(CONTACT)?.getAttribute("callsign"),
                cotType = type,
                position = CoreGeoPoint(
                    latitudeDeg = lat,
                    longitudeDeg = lon,
                    altitudeMeters = if (hae.isFinite()) hae else 0.0,
                ),
                groundSpeedMps = track?.getAttribute("speed")?.toDoubleOrNull() ?: 0.0,
                courseDeg = track?.getAttribute("course")?.toDoubleOrNull() ?: 0.0,
                cotTimeMillis = event.time?.milliseconds ?: fallbackNowMillis, // SENDER clock
                isSelf = resolveIsSelf(detail, myDeviceUid),
            ),
            staleMillis = event.stale?.milliseconds ?: (fallbackNowMillis + DEFAULT_STALE_GRACE_MS),
        )
    }

    /**
     * "Is this my own UAS?" — ownership, orthogonal to the manned/unmanned category. Primary: the
     * `<link relation="p-p">` parent uid equals my device uid (see docs/DESIGN.md). Fallback: a UAS
     * Tool track corroborates via `<_uastool>` + `<_route sender>` when the link is absent.
     */
    private fun resolveIsSelf(detail: CotDetail?, myDeviceUid: String?): Boolean {
        if (detail == null || myDeviceUid.isNullOrEmpty()) return false
        val parentUid = detail.getChildrenByName(LINK)
            .firstOrNull { it.getAttribute(RELATION) == PARENT }
            ?.getAttribute(UID)
        if (parentUid == myDeviceUid) return true
        return detail.getChild(UASTOOL) != null &&
            detail.getChild(ROUTE)?.getAttribute(SENDER) == myDeviceUid
    }
}
