package com.atakmap.android.talonlite.core.classify

import com.atakmap.android.talonlite.core.model.AirClass

/**
 * The ONE place CoT 2525 type strings are interpreted. If a rule is wrong, this file is
 * the only place to fix it.
 *
 * Manned vs unmanned = the **`Q` modifier** (confirmed 2026-07-30 against a real UAS Tool
 * CoT + operational convention, see docs/DESIGN.md). Manned and unmanned air share the same
 * base (e.g. `a-f-A-M-H` vs `a-f-A-M-H-Q`), so a prefix match catches BOTH — the trailing
 * `Q` hierarchy field is the UAV/unmanned designator. We therefore test for a `Q` field
 * rather than enumerate leaves, so any friendly-air platform (fixed wing `…-F-Q`, rotary
 * `…-H-Q`, or a future one) classifies correctly.
 *
 * Conservative default: any friendly-air track WITHOUT a `Q` field is treated as MANNED —
 * the thing we most want to avoid. Ownership ("is this MY drone?") is orthogonal and lives
 * on [com.atakmap.android.talonlite.core.model.AirTrack.isSelf], set by the adapter from the
 * `<link>` parent — the classifier never decides that.
 */
object AirTypeClassifier {
    private const val FRIENDLY_AIR_PREFIX = "a-f-A"
    private const val FIELD_SEP = '-'
    private const val UNMANNED_FIELD = "Q"

    fun classify(cotType: String): AirClass = when {
        !isFriendlyAir(cotType) -> AirClass.OTHER
        hasUnmannedField(cotType) -> AirClass.UNMANNED
        else -> AirClass.MANNED
    }

    /**
     * Cheap gate for the ingestion adapter: is this CoT a friendly-air track at all? Kept here so
     * the `a-f-A` prefix lives in exactly one place (the adapter must not hardcode it separately).
     */
    fun isFriendlyAir(cotType: String): Boolean = cotType.startsWith(FRIENDLY_AIR_PREFIX)

    /** True if any hyphen-delimited field equals `Q` (the UAV designator), e.g. `a-f-A-M-H-Q`. */
    private fun hasUnmannedField(cotType: String): Boolean =
        cotType.splitToSequence(FIELD_SEP).any { it == UNMANNED_FIELD }
}
