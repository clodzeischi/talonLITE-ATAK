package com.atakmap.android.talonlite.core.alert

import org.junit.Assert.assertEquals
import org.junit.Test

class TierEvaluatorTest {
    private val cautionR = 9_000.0
    private val warningR = 1_000.0
    private val h = 0.10 // sticky boundaries: warning 1100 m, caution 9900 m

    private fun eval(previous: AlertTier, range: Double) =
        TierEvaluator.evaluate(previous, range, cautionR, warningR, h)

    @Test fun insideWarningRadiusFiresWarning() {
        assertEquals(AlertTier.WARNING, eval(AlertTier.NONE, 800.0))
    }

    @Test fun betweenRingsIsCaution() {
        assertEquals(AlertTier.CAUTION, eval(AlertTier.NONE, 5_000.0))
    }

    @Test fun beyondCautionIsNone() {
        assertEquals(AlertTier.NONE, eval(AlertTier.NONE, 12_000.0))
    }

    @Test fun doesNotFlapJustOutsideWarningWhileAlreadyWarning() {
        // 1050 m is past the 1000 m radius but inside the 1100 m sticky boundary.
        assertEquals(AlertTier.WARNING, eval(AlertTier.WARNING, 1_050.0))
    }

    @Test fun deescalatesOncePastStickyWarningBoundary() {
        // 1150 m clears the 1100 m sticky boundary; still inside caution → CAUTION.
        assertEquals(AlertTier.CAUTION, eval(AlertTier.WARNING, 1_150.0))
    }

    @Test fun cautionIsStickyToo() {
        assertEquals(AlertTier.CAUTION, eval(AlertTier.CAUTION, 9_500.0)) // inside 9900 sticky
        assertEquals(AlertTier.NONE, eval(AlertTier.CAUTION, 10_000.0)) // past 9900 sticky
    }
}
