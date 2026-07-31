# talonLITE — Ingestion adapter spec

The ATAK-bound layer that feeds the pure `core` engine. Every API name below is verified against
the 5.5.x SDK `main.jar` (`javap`) and cross-checked against Eagle-6 (`clodzeischi/eagle-6-ATAK`),
a working plugin by the same author that uses the identical CoT-listener path. Read alongside
[`DESIGN.md`](DESIGN.md) (Ingestion + Reference geometry sections).

## Package layout

`com.atakmap.android.talonlite.adapter.*` — the only package that imports `com.atakmap.*` /
`android.*` besides `plugin`. The `core` package stays ATAK-free.

| Class | Job | Thread |
|---|---|---|
| `CotAirTrackListener` | `CotServiceRemote.CotEventListener`; prefilter → parse → write store → `onDataChanged` | comms/network |
| `AirTrackParser` | pure(ish) `CotEvent + deviceUid → ParsedTrack?`; the one testable adapter piece | any |
| `TrackStore` | thread-safe latest-observation-per-uid + expiry; the cadence bridge | both |
| `RenderCoordinator` | dual-cadence `Handler`: 20 Hz when Kalman on, else event-driven + 1 Hz janitor | main |
| `PreferencesConfigProvider` | ATAK prefs → `core.model.Config`, read fresh each tick | main |
| `ShadowMarkerRenderer` | `core.port.Renderer` impl (separate spec) | main |
| `AtakAlertSink` | `core.port.AlertSink` impl — vibrate/flash (separate spec) | main |

## Threading model — two cadences, one bridge (the load-bearing decision)

- **CoT arrival** is irregular and off-main: PLI updates land on a comms thread whenever a track
  refreshes (~1 Hz per track). `onCotEvent(CotEvent, Bundle)` runs there.
- **Engine + Kalman** run **single-threaded on the main thread at up to 20 Hz** (core is designed
  for exactly one caller — see `DeconflictionEngine` KDoc).
- **Bridge = `TrackStore`** (a `ConcurrentHashMap`). The listener *only writes* the store; the tick
  *only reads a snapshot*. **The listener never touches the engine or the map.** This keeps the
  core's single-thread contract intact and decouples "when data arrives" from "when we animate."

## `CotAirTrackListener` + `AirTrackParser`

Confirmed API: `CommsMapComponent.getInstance().addOnCotEventListener(l)` /
`removeOnCotEventListener(l)`; `CotServiceRemote.CotEventListener.onCotEvent(CotEvent, Bundle)`.

```kotlin
override fun onCotEvent(event: CotEvent, extra: Bundle?) {
    // cheap reject before allocating anything: keep the friendly-air string in ONE place (core)
    val type = event.type ?: return
    if (!AirTypeClassifier.isFriendlyAir(type)) return   // new core helper, = startsWith("a-f-A")
    val parsed = AirTrackParser.parse(event, MapView.getDeviceUid()) ?: return
    store.put(parsed.track, staleMillis = parsed.staleMillis)
    coordinator.onDataChanged()      // coalesced main-thread pass; no-op cost when Kalman drives 20 Hz
}
```

`AirTrackParser.parse` — verified accessors: `CotEvent.getType/getUID/getGeoPoint/getDetail/getTime/
getStale/isValid`; `GeoPoint.getLatitude/getLongitude/getAltitude/isValid/isAltitudeValid`;
`CotDetail.getChild(String)/getAttribute(String)/getChildrenByName(String)`;
`CoordinatedTime.getMilliseconds()`.

```kotlin
fun parse(event: CotEvent, myDeviceUid: String?): ParsedTrack? {
    if (!event.isValid) return null
    val gp = event.geoPoint ?: return null
    if (!gp.isValid) return null
    val detail = event.detail
    val track = detail?.getChild("track")                       // <track course speed slope>
    val position = CoreGeoPoint(                                 // core type, not ATAK's
        latitudeDeg = gp.latitude,
        longitudeDeg = gp.longitude,
        altitudeMeters = if (gp.isAltitudeValid) gp.altitude else 0.0,
    )
    return ParsedTrack(
        track = AirTrack(
            uid = event.uid,
            callsign = detail?.getChild("contact")?.getAttribute("callsign"),
            cotType = event.type,
            position = position,
            groundSpeedMps = track?.getAttribute("speed")?.toDoubleOrNull() ?: 0.0,
            courseDeg = track?.getAttribute("course")?.toDoubleOrNull() ?: 0.0,
            cotTimeMillis = event.time?.milliseconds ?: System.currentTimeMillis(), // SENDER clock
            isSelf = resolveIsSelf(detail, myDeviceUid),
        ),
        staleMillis = event.stale?.milliseconds ?: (System.currentTimeMillis() + 60_000L),
    )
}
```

Notes:
- **`cotTimeMillis` is the sender's clock** (`event.time`), deliberately — the Kalman layer needs it
  for `Δt = now(my clock) − time(sender)`. Clock skew is the known lead-killer (DESIGN "Kalman
  details"); v1 uses `event.time` as-is. `CoordinatedTime.getCoordinatedTimeOffset()` is available if
  we later want ATAK's server-time correction — leave a TODO, don't build it yet.
- **Malformed = drop, not throw.** Missing `<track>` → speed/course 0.0 (a stationary fix, still
  usable; the engine floors the ring). Bad lat/lon → `gp.isValid` rejects. Nothing here can throw on
  the comms thread.

### `resolveIsSelf` — ownership (orthogonal to the `Q` category)

Matches DESIGN: *my UAS = a `Q` track whose `<link relation="p-p">` uid == my device uid.* The
category test (`Q`) stays in `core`; the adapter only resolves ownership.

```kotlin
private fun resolveIsSelf(detail: CotDetail?, myDeviceUid: String?): Boolean {
    if (detail == null || myDeviceUid == null) return false
    val parentUid = detail.getChildrenByName("link")
        .firstOrNull { it.getAttribute("relation") == "p-p" }
        ?.getAttribute("uid")
    if (parentUid == myDeviceUid) return true
    // Fallback (DESIGN self-UAS fallback): UAS Tool tracks corroborate via <_route sender>.
    return detail.getChild("_uastool") != null &&
        detail.getChild("_route")?.getAttribute("sender") == myDeviceUid
}
```

`MapView.getDeviceUid()` (static) is the device uid; equivalently `mapView.selfMarker?.uid`. Both
verified present.

## `TrackStore`

```kotlin
class TrackStore {
    private data class Entry(val track: AirTrack, val staleMillis: Long)
    private val byUid = ConcurrentHashMap<String, Entry>()

    fun put(track: AirTrack, staleMillis: Long) { byUid[track.uid] = Entry(track, staleMillis) }

    /** Main-thread snapshot; drops CoT that has passed its stale time so tracks disappear cleanly. */
    fun snapshot(nowMillis: Long): List<AirTrack> {
        val out = ArrayList<AirTrack>(byUid.size)
        val it = byUid.entries.iterator()
        while (it.hasNext()) {
            val e = it.next()
            if (e.value.staleMillis < nowMillis) it.remove() else out.add(e.value.track)
        }
        return out
    }
    fun clear() = byUid.clear()
}
```

- Stable uid → `put` replaces in place (no accumulation), same as the sender's intent.
- Dropping a stale entry propagates correctly: `DeconflictionEngine.reconcileAlerts` already forgets
  vanished uids and fires `AlertSink.onCleared`, so no extra removal signalling is needed.
- Optional later hardening: also drop on `MapEventDispatcher.ITEM_REMOVED` for prompt removal when a
  track is deleted before its stale. Not required for v1.

## Render coordinator — dual cadence, driven by the Kalman toggle (DECIDED 2026-07-30)

A single `RenderCoordinator` owns one `Handler(Looper.getMainLooper())` and switches cadence on the
`kalmanEnabled` toggle. **20 Hz exists only to animate the Kalman estimate toward "now"; with Kalman
off there is nothing to animate, so we run the engine on CoT arrival instead and save the battery.**
Every pass is the same call — `engine.update(config, store.snapshot(now), now)` on the main thread;
only *what triggers it* differs.

- **Kalman ON → steady 20 Hz loop** (50 ms `postDelayed`). Each tick re-leads every estimate to the
  current wall clock, so icons/rings/FOV advance smoothly between the ~1 Hz CoT fixes.
- **Kalman OFF → event-driven.** No animation loop. `onCotEvent` → `store.put` → the coordinator
  posts a **coalesced** single pass (one pending `Runnable`; a burst of N fixes collapses to one
  engine pass), so the render tracks raw fixes at CoT cadence with near-zero idle cost.
  - **Expiry still needs a heartbeat.** A track that simply *stops* updating produces no event, so
    event-driven mode also runs a **slow janitor tick (~1 Hz)** whose only job is to
    `snapshot(now)` — dropping entries past their stale (~3.5 s in the captured sample) so the engine
    forgets them and fires `AlertSink.onCleared`. 1 Hz is negligible next to 20 Hz.

```kotlin
class RenderCoordinator(
    private val engine: DeconflictionEngine,
    private val store: TrackStore,
    private val config: ConfigProvider,
) {
    private val handler = Handler(Looper.getMainLooper())
    private val pass = Runnable { runPassAndReschedule() }

    fun start() { handler.post(pass) }
    fun stop()  { handler.removeCallbacks(pass) }

    /** Called by the listener after each store.put (any mode); coalesces to one pending pass. */
    fun onDataChanged() { handler.removeCallbacks(pass); handler.post(pass) }

    private fun runPassAndReschedule() {
        val cfg = config.current()
        try {
            engine.update(cfg, store.snapshot(System.currentTimeMillis()), System.currentTimeMillis())
        } catch (t: Throwable) { /* log; never let it escape onto the ATAK main thread */ }
        handler.removeCallbacks(pass)
        handler.postDelayed(pass, if (cfg.kalmanEnabled) FAST_MS else JANITOR_MS) // 50ms vs ~1000ms
    }
    private companion object { const val FAST_MS = 50L; const val JANITOR_MS = 1_000L }
}
```

- A **live toggle flip is self-correcting**: the interval is chosen from `cfg.kalmanEnabled` at the
  end of every pass, so turning Kalman on speeds the same loop to 50 ms and turning it off relaxes it
  to the 1 Hz janitor — no separate start/stop dance. `onDataChanged` keeps OFF-mode responsive to
  new fixes without waiting for the janitor.
- `engine.update` never throws by contract, but the guard stays as belt-and-braces — an uncaught
  throwable on the ATAK main thread degrades the operator's whole map.
- No conflict with design guardrails: per DESIGN + `Config`, the Kalman toggle **intentionally drives
  both graphics and warnings** (leading + uncertainty-inflated rings when on; raw fixes when off).
  This cadence split is purely a rendering-cost optimization — it changes *when* the identical engine
  pass runs, never *what* it computes.

## `PreferencesConfigProvider`

The settings menu (DESIGN "Settings / configuration surface") backs ATAK `SharedPreferences`;
`current()` reads them into a fresh `core.model.Config` each tick so live changes take effect
immediately (the `Config` KDoc mandates this). Defaults must match the `Config` data class. Use
`PreferenceManager.getDefaultSharedPreferences(mapView.context)` (ATAK's shared prefs).

## Plugin wiring — `TalonLite.onStart` / `onStop`

Mirror Eagle-6's lifecycle exactly:

```kotlin
override fun onStart() {
    val mapView = MapView.getMapView() ?: return          // may be null very early; bail, retry next start
    val renderer = ShadowMarkerRenderer(mapView)
    val engine = DeconflictionEngine(renderer, AtakAlertSink(mapView))
    store = TrackStore()
    val coord = RenderCoordinator(engine, store, PreferencesConfigProvider(mapView))
    coordinator = coord
    listener = CotAirTrackListener(store, coord::onDataChanged).also {
        CommsMapComponent.getInstance().addOnCotEventListener(it)
    }
    coord.start()
    uiService?.addToolbarItem(toolbarItem)                 // keep the existing pane for settings/UI
}

override fun onStop() {
    coordinator?.stop()
    listener?.let { CommsMapComponent.getInstance().removeOnCotEventListener(it) }
    renderer?.dispose()
    store?.clear()
    uiService?.removeToolbarItem(toolbarItem)
}
```

`onCotEvent` can fire before `onStart` finishes wiring — harmless, the store is just a map. Nothing
in the adapter reaches the map off-main except through the tick (main) or the renderer's own
`mapView.post {}` marshalling.

## What the adapter deliberately does NOT do

- **No CoT dispatch.** We never call `CotMapComponent.getExternalDispatcher().dispatch(...)`
  (that is Eagle-6's *send* path). talonLITE is input-only; re-broadcasting interpolated positions
  onto the shared server is a hard "no" (DESIGN Ingestion).
- **No `CotDetailHandler`.** Like Eagle-6, we listen to the raw feed instead, so rendering doesn't
  depend on marker creation and we can hide the native marker.

## Testing

`AirTrackParser` is the one adapter piece worth a unit test, and it's feasible: Eagle-6's
`CotBuilderTest` constructs real `CotEvent`/`CotDetail` in a plain JVM test, so we can too. Build an
event shaped like `docs/uas_tool.xml` and assert: friendly-air accepted; `speed/course` parsed;
`isSelf` true when the `<link p-p>` uid matches the passed device uid and false otherwise; the `Q`
type flows through so `AirTypeClassifier` tags it UNMANNED; a manned (`a-f-A-M-H`, no link) event
parses with `isSelf=false`. `TrackStore.snapshot` expiry is a trivial pure test too.

## Follow-on specs (not covered here)

- `ShadowMarkerRenderer` — `mapView.rootGroup.addGroup("talonLITE")` non-broadcasting group; hide
  native marker (`findMapItem` + `setVisible(false)`), re-hide on `ITEM_REFRESH`; draw marker +
  caution/warning rings + heading FOV wedge from `RenderState`.
- `AtakAlertSink` — vibrate/sound/flash on `onWarning`, independent output toggles (DESIGN).
- Eagle-6 plan renderer — same listener fans out `<__eagle-detail>` (see DESIGN "Eagle-6 plan
  ingestion"); full route + altitude, dashed→solid.
