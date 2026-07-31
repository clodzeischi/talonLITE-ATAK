package com.atakmap.android.talonlite.core.classify

import com.atakmap.android.talonlite.core.model.AirClass
import org.junit.Assert.assertEquals
import org.junit.Test

class AirTypeClassifierTest {
    @Test fun qFieldMeansUnmanned() {
        // The trailing Q field is the UAV designator, across platform bases.
        assertEquals(AirClass.UNMANNED, AirTypeClassifier.classify("a-f-A-M-H-Q")) // rotary UAS (captured)
        assertEquals(AirClass.UNMANNED, AirTypeClassifier.classify("a-f-A-M-F-Q")) // fixed-wing UAS
    }

    @Test fun sameBaseWithoutQIsManned() {
        // Manned and unmanned share the base; only the Q field separates them.
        assertEquals(AirClass.MANNED, AirTypeClassifier.classify("a-f-A-M-H"))
        assertEquals(AirClass.MANNED, AirTypeClassifier.classify("a-f-A-M-F"))
    }

    @Test fun qMustBeAWholeFieldNotASubstring() {
        // A base whose token merely contains 'Q' is not the UAV field — must stay MANNED.
        assertEquals(AirClass.MANNED, AirTypeClassifier.classify("a-f-A-M-HQ"))
    }

    @Test fun unknownFriendlyAirDefaultsToManned() {
        assertEquals(AirClass.MANNED, AirTypeClassifier.classify("a-f-A"))
        assertEquals(AirClass.MANNED, AirTypeClassifier.classify("a-f-A-C-F"))
    }

    @Test fun nonAirIsOther() {
        assertEquals(AirClass.OTHER, AirTypeClassifier.classify("a-f-G-U-C"))
        assertEquals(AirClass.OTHER, AirTypeClassifier.classify(""))
    }
}
