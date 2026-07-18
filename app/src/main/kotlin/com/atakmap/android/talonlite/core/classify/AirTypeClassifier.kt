package com.atakmap.android.talonlite.core.classify

import com.atakmap.android.talonlite.core.model.AirClass

/**
 * The ONE place CoT 2525 type strings are interpreted.
 *
 * Every string here is an ASSUMPTION pending a real UAS Tool / Air Track capture
 * (scheduled 2026-07-18). If a code is wrong, this file is the only place to fix it.
 *
 * The UAS ("-Q") types share the manned-helicopter prefix (`a-f-A-M-H-Q` vs `a-f-A-M-H`),
 * so unmanned MUST be tested first. Conservative default: any friendly-air track we cannot
 * positively tag as a drone is treated as MANNED — the thing we most want to avoid.
 */
object AirTypeClassifier {
    private val UAS_TYPES = listOf("a-f-A-M-F-Q", "a-f-A-M-H-Q")
    private const val FRIENDLY_AIR_PREFIX = "a-f-A"

    fun classify(cotType: String): AirClass = when {
        UAS_TYPES.any { cotType.startsWith(it) } -> AirClass.UNMANNED
        cotType.startsWith(FRIENDLY_AIR_PREFIX) -> AirClass.MANNED
        else -> AirClass.OTHER
    }
}
