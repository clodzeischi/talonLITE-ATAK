package com.atakmap.android.talonlite.core.model

import com.atakmap.android.talonlite.core.geo.GeoPoint

/** Whether a friendly-air track is manned, unmanned, or neither of the two we act on. */
enum class AirClass { MANNED, UNMANNED, OTHER }

/**
 * One parsed observation of a friendly-air track. The adapter builds these from inbound
 * CoT; the core never sees an ATAK type. [isSelf] is set by the adapter via the
 * device-UID linkage ("this track is my own UAS") — the core treats the self track as the
 * conflict reference, never as a threat.
 */
data class AirTrack(
    val uid: String,
    val callsign: String?,
    val cotType: String,
    val position: GeoPoint,
    val groundSpeedMps: Double,
    val courseDeg: Double,
    val cotTimeMillis: Long,
    val isSelf: Boolean,
)
