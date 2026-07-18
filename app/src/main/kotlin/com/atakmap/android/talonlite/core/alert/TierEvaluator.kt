package com.atakmap.android.talonlite.core.alert

/**
 * Pure range → tier mapping with de-escalation hysteresis.
 *
 * Escalating into a tier uses the raw radius; de-escalating out of it requires the range
 * to grow past `radius × (1 + hysteresis)`. So a track hovering exactly on a boundary
 * cannot flap the alert on and off — it must clearly leave before the tier relaxes.
 */
object TierEvaluator {
    fun evaluate(
        previous: AlertTier,
        rangeMeters: Double,
        cautionRadiusMeters: Double,
        warningRadiusMeters: Double,
        hysteresisFraction: Double,
    ): AlertTier {
        val warningBoundary =
            if (previous == AlertTier.WARNING) warningRadiusMeters * (1 + hysteresisFraction)
            else warningRadiusMeters
        val cautionBoundary =
            if (previous >= AlertTier.CAUTION) cautionRadiusMeters * (1 + hysteresisFraction)
            else cautionRadiusMeters
        return when {
            rangeMeters <= warningBoundary -> AlertTier.WARNING
            rangeMeters <= cautionBoundary -> AlertTier.CAUTION
            else -> AlertTier.NONE
        }
    }
}
