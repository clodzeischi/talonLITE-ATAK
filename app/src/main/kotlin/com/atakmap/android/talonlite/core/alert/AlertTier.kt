package com.atakmap.android.talonlite.core.alert

/**
 * Alert severity, ordered low-to-high per aviation convention (CAUTION < WARNING).
 * The ordinal order matters: the evaluator compares tiers with `>=`.
 */
enum class AlertTier { NONE, CAUTION, WARNING }
