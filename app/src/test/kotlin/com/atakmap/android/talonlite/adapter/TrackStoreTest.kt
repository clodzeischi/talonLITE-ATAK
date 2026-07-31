package com.atakmap.android.talonlite.adapter

import com.atakmap.android.talonlite.core.geo.GeoPoint
import com.atakmap.android.talonlite.core.model.AirTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackStoreTest {

    private fun track(uid: String, lat: Double = 30.0) = AirTrack(
        uid = uid,
        callsign = uid,
        cotType = "a-f-A-M-H-Q",
        position = GeoPoint(lat, -97.0),
        groundSpeedMps = 10.0,
        courseDeg = 90.0,
        cotTimeMillis = 1_000L,
        isSelf = false,
    )

    @Test fun putThenSnapshotReturnsLiveTracks() {
        val store = TrackStore()
        store.put(track("a"), staleMillis = 5_000L)
        store.put(track("b"), staleMillis = 5_000L)

        val snap = store.snapshot(nowMillis = 1_000L)
        assertEquals(setOf("a", "b"), snap.mapTo(HashSet()) { it.uid })
    }

    @Test fun sameUidReplacesInPlace() {
        val store = TrackStore()
        store.put(track("a", lat = 30.0), staleMillis = 5_000L)
        store.put(track("a", lat = 31.0), staleMillis = 5_000L)

        val snap = store.snapshot(nowMillis = 1_000L)
        assertEquals(1, snap.size)
        assertEquals(31.0, snap.single().position.latitudeDeg, 1e-9)
    }

    @Test fun snapshotDropsAndRemovesExpiredEntries() {
        val store = TrackStore()
        store.put(track("fresh"), staleMillis = 10_000L)
        store.put(track("stale"), staleMillis = 2_000L)

        // now == 3_000: "stale" is past its stale time, "fresh" is not.
        val snap = store.snapshot(nowMillis = 3_000L)
        assertEquals(listOf("fresh"), snap.map { it.uid })
        // Expiry is a side effect: the stale entry is gone from the store, not just the snapshot.
        assertEquals(1, store.size)
    }

    @Test fun staleBoundaryIsInclusiveOfNow() {
        val store = TrackStore()
        store.put(track("edge"), staleMillis = 3_000L)
        // staleMillis < now removes; equal is still live.
        assertTrue(store.snapshot(nowMillis = 3_000L).any { it.uid == "edge" })
        assertFalse(store.snapshot(nowMillis = 3_001L).any { it.uid == "edge" })
    }

    @Test fun clearEmptiesTheStore() {
        val store = TrackStore()
        store.put(track("a"), staleMillis = 5_000L)
        store.clear()
        assertEquals(0, store.size)
        assertTrue(store.snapshot(nowMillis = 1_000L).isEmpty())
    }
}
