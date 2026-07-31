package com.atakmap.android.talonlite.adapter

import com.atakmap.android.talonlite.core.model.AirTrack
import java.util.concurrent.ConcurrentHashMap

/**
 * The bridge between the two cadences (see docs/ADAPTER.md): the CoT listener writes latest
 * observations off the comms thread; the render coordinator reads a [snapshot] on the main thread.
 * A [ConcurrentHashMap] keyed by track uid — a stable uid replaces in place, so nothing accumulates.
 *
 * [snapshot] doubles as the expiry pass: any entry past its CoT stale time is dropped, so a track
 * that simply stops transmitting disappears (the engine then forgets it and clears its alert). Pure
 * data structure — no ATAK types, so it is unit-tested directly.
 */
class TrackStore {
    private class Entry(val track: AirTrack, val staleMillis: Long)

    private val byUid = ConcurrentHashMap<String, Entry>()

    /** Store/replace the latest observation for [track]'s uid. */
    fun put(track: AirTrack, staleMillis: Long) {
        byUid[track.uid] = Entry(track, staleMillis)
    }

    /**
     * The live track set at [nowMillis], with expired entries removed as a side effect. Called on
     * the main thread once per render pass. Iteration is over the map's weakly-consistent view, and
     * removal via the iterator is safe on a [ConcurrentHashMap].
     */
    fun snapshot(nowMillis: Long): List<AirTrack> {
        val out = ArrayList<AirTrack>(byUid.size)
        val it = byUid.values.iterator()
        while (it.hasNext()) {
            val e = it.next()
            if (e.staleMillis < nowMillis) it.remove() else out.add(e.track)
        }
        return out
    }

    /** Drop everything (plugin stop). */
    fun clear() = byUid.clear()

    /** Current entry count (test/diagnostic aid). */
    val size: Int get() = byUid.size
}
