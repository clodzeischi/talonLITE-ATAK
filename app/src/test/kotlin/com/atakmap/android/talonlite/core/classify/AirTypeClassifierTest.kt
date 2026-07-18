package com.atakmap.android.talonlite.core.classify

import com.atakmap.android.talonlite.core.model.AirClass
import org.junit.Assert.assertEquals
import org.junit.Test

class AirTypeClassifierTest {
    @Test fun uasSuffixWinsOverMannedHelicopterPrefix() {
        // a-f-A-M-H-Q starts with the manned a-f-A-M-H prefix; unmanned must still win.
        assertEquals(AirClass.UNMANNED, AirTypeClassifier.classify("a-f-A-M-H-Q"))
        assertEquals(AirClass.UNMANNED, AirTypeClassifier.classify("a-f-A-M-F-Q"))
    }

    @Test fun mannedHelicopterIsManned() {
        assertEquals(AirClass.MANNED, AirTypeClassifier.classify("a-f-A-M-H"))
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
