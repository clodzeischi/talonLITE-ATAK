package com.atakmap.android.talonlite.core.port

import com.atakmap.android.talonlite.core.engine.RenderState

/**
 * Output port: draw / refresh the shadow markers, rings and FOV wedges for the current set
 * of threats. Called once per tick with the complete set — the adapter diffs against what
 * it drew last time. Implemented by the (untestable) ATAK adapter.
 */
fun interface Renderer {
    fun render(states: List<RenderState>)
}
