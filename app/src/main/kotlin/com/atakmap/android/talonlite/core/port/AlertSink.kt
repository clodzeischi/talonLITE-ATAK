package com.atakmap.android.talonlite.core.port

/**
 * Output port for the urgent (WARNING) tier's haptic/visual alerts. Edge-triggered: the
 * engine calls [onWarning] once when a track first reaches WARNING and [onCleared] once
 * when it drops back (or disappears). Implemented by the ATAK adapter (vibrate/flash).
 */
interface AlertSink {
    fun onWarning(uid: String, callsign: String?)
    fun onCleared(uid: String)
}
