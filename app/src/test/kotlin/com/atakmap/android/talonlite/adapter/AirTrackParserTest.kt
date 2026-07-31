package com.atakmap.android.talonlite.adapter

import com.atakmap.android.talonlite.core.classify.AirTypeClassifier
import com.atakmap.android.talonlite.core.model.AirClass
import com.atakmap.coremap.cot.event.CotDetail
import com.atakmap.coremap.cot.event.CotEvent
import com.atakmap.coremap.cot.event.CotPoint
import com.atakmap.coremap.maps.coords.GeoPoint
import com.atakmap.coremap.maps.time.CoordinatedTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Parses real [CotEvent]s shaped like the captured UAS Tool CoT (docs/uas_tool.xml). Uses the
 * native ATAK classes rather than XML strings — the same approach as Eagle-6's CotBuilderTest, and
 * the payoff of the parser being pure given the event + device uid.
 */
class AirTrackParserTest {

    private val myUid = "ANDROID-0865d3e1c7a11fed"

    /** Builds an air-track CoT; nulls omit the corresponding detail element. */
    private fun airEvent(
        type: String = "a-f-A-M-H-Q",
        uid: String = "420025000151383432333337_1",
        lat: Double = 30.361898,
        lon: Double = -97.410078,
        hae: Double = 144.261,
        course: Double? = 123.79,
        speed: Double? = 0.05,
        callsign: String? = "DPS-DRONE-1",
        parentLinkUid: String? = myUid,
        uasTool: Boolean = false,
        routeSender: String? = null,
        timeMs: Long = 10_000L,
        staleMs: Long = 13_500L,
    ): CotEvent {
        val detail = CotDetail("detail")
        if (course != null || speed != null) {
            detail.addChild(CotDetail("track").apply {
                course?.let { setAttribute("course", it.toString()) }
                speed?.let { setAttribute("speed", it.toString()) }
            })
        }
        callsign?.let { detail.addChild(CotDetail("contact").apply { setAttribute("callsign", it) }) }
        parentLinkUid?.let {
            detail.addChild(CotDetail("link").apply {
                setAttribute("uid", it)
                setAttribute("type", "a-f-G-U-C")
                setAttribute("relation", "p-p")
            })
        }
        if (uasTool) detail.addChild(CotDetail("_uastool"))
        routeSender?.let { detail.addChild(CotDetail("_route").apply { setAttribute("sender", it) }) }

        return CotEvent().apply {
            setVersion("2.0")
            setType(type)
            setUID(uid)
            setHow("m-g")
            setPoint(CotPoint(GeoPoint(lat, lon, hae)))
            setTime(CoordinatedTime(timeMs))
            setStart(CoordinatedTime(timeMs))
            setStale(CoordinatedTime(staleMs))
            setDetail(detail)
        }
    }

    @Test fun parsesKinematicsPositionAndCallsign() {
        val parsed = AirTrackParser.parse(airEvent(), myUid)!!
        val t = parsed.track
        assertEquals("420025000151383432333337_1", t.uid)
        assertEquals("DPS-DRONE-1", t.callsign)
        assertEquals("a-f-A-M-H-Q", t.cotType)
        assertEquals(30.361898, t.position.latitudeDeg, 1e-9)
        assertEquals(-97.410078, t.position.longitudeDeg, 1e-9)
        assertEquals(144.261, t.position.altitudeMeters, 1e-3)
        assertEquals(0.05, t.groundSpeedMps, 1e-9)
        assertEquals(123.79, t.courseDeg, 1e-9)
        assertEquals(10_000L, t.cotTimeMillis) // sender clock, from <event time>
        assertEquals(13_500L, parsed.staleMillis)
    }

    @Test fun theQTypeFlowsThroughToTheClassifierAsUnmanned() {
        val t = AirTrackParser.parse(airEvent(), myUid)!!.track
        assertEquals(AirClass.UNMANNED, AirTypeClassifier.classify(t.cotType))
    }

    @Test fun ownDroneIsSelfWhenParentLinkMatchesDeviceUid() {
        assertTrue(AirTrackParser.parse(airEvent(parentLinkUid = myUid), myUid)!!.track.isSelf)
    }

    @Test fun anotherOperatorsDroneIsNotSelf() {
        val other = AirTrackParser.parse(airEvent(parentLinkUid = "ANDROID-someone-else"), myUid)!!
        assertFalse(other.track.isSelf)
    }

    @Test fun uasToolRouteSenderIsTheSelfFallbackWhenNoParentLink() {
        val parsed = AirTrackParser.parse(
            airEvent(parentLinkUid = null, uasTool = true, routeSender = myUid), myUid,
        )!!
        assertTrue(parsed.track.isSelf)
    }

    @Test fun noDeviceUidMeansNeverSelf() {
        assertFalse(AirTrackParser.parse(airEvent(parentLinkUid = myUid), myDeviceUid = null)!!.track.isSelf)
    }

    @Test fun mannedTrackParsesWithSaneDefaultsAndIsNotSelf() {
        // No Q, no <track>, no parent link — a manned Air Track.
        val parsed = AirTrackParser.parse(
            airEvent(type = "a-f-A-M-H", course = null, speed = null, parentLinkUid = null, callsign = "N123AB"),
            myUid,
        )!!
        val t = parsed.track
        assertEquals(AirClass.MANNED, AirTypeClassifier.classify(t.cotType))
        assertEquals(0.0, t.groundSpeedMps, 0.0) // missing <track> → safe default, still usable
        assertEquals(0.0, t.courseDeg, 0.0)
        assertFalse(t.isSelf)
    }

    @Test fun invalidLatLonYieldsNull() {
        assertNull(AirTrackParser.parse(airEvent(lat = 999.0, lon = 0.0), myUid))
    }
}
