# talonLITE — Design & Architecture

> Status: **design phase, no functional code yet** (2026-07-17). The repo is still
> the renamed SDK template. This document is the agreed strategy to build against.

## Purpose

Open-source, **civilian** ATAK plugin for **UAS ↔ manned airspace deconfliction**.
It is the civilian analog to the military "Talon" plugin, deliberately built **without
military-restricted code or feeds**. Target users: public-safety UAS operators
(e.g., Texas DPS) who need situational awareness of manned aircraft while flying drones.
Talon is robust but overkill and mil-only; talonLITE reproduces the core deconfliction
value for civilians.

## Scope boundaries

- **No data sourcing.** talonLITE only consumes CoT **already present** on the TAK server.
  Getting tracks onto the server is the operator's/DPS's job: UAS operators use **UAS Tool**
  (drops/broadcasts a UAS symbol); manned pilots configure their EUD as **"Air Track."**
- **Friendly air only** — match CoT type `a-f-A-*`. Neutrals/hostiles and radar feeds are
  out of scope (they aren't present on a civilian TAK server). Match on the **3rd field = `A`**
  (Air dimension); the 2nd field is affiliation.
- **Cut from Talon** for v1: elaborate FOV authoring, large multi-geofence tooling. Focus on
  the core loop.

## Core objective & alert tiers

Warn a UAS operator when a manned (or any other) aircraft approaches **their drone**. Tiers are
**time-based**, not fixed distances: each ring's radius = `aircraft groundspeed × seconds`, so a
fast helo trips a tier farther out than a slow one — both give the operator the **same reaction
time**. This also **unifies the old velocity-scaled keep-out bubble with the tiers** (the bubble
was just a caution ring at 60 s). Two tiers, severity per **aviation convention (CAUTION < WARNING)**:

| Tier | Default | Ring radius | Effect |
|---|---|---|---|
| CAUTION | 120 s (60–180) | groundspeed × caution seconds | advisory (example: a 50 m/s helo covers 9 km in 180 s) |
| WARNING | 20 s | groundspeed × warning seconds | urgent — flash red + vibrate EUD (20 s @ 50 m/s ≈ 1 km) |

- **Groundspeed, direction-agnostic** (not closure rate): simple and conservative — it over-alarms
  on a fast aircraft flying *away*, but never misses a closing one. True time-to-CPA is a later
  refinement, not v1.
- Ring radius **floors at 100 m** (zero / near-zero velocity still draws a keep-out).
- The middle "WARNING 5 km" tier from the earlier 3-ring distance model is **dropped**.

## Reference geometry

- **Primary conflict reference = the operator's own UAS airborne position**, not the EUD.
  The thing we prevent is UAS-to-manned collision, so we measure to the drone in the air.
- The operator's **EUD (self marker)** still matters for **launch/recovery** (helo-over-operator).
- **Identity linkage (open item):** we must identify "my UAS" among the air tracks. Most likely
  encoded via a CoT `<link>` parent relation or a UID pattern tied to `MapView.getDeviceUid()`.
  **Verify empirically** by dumping a real UAS Tool CoT. Then: alerting reference = my UAS;
  threats = all other `a-f-A-*` except mine.

## Ingestion

- **CoT listener is an INPUT tap only** — high-fidelity feed (raw `<track course/speed>`,
  timestamps, detail elements) into the estimation layer. It is **observational** (a plugin
  listener cannot veto inbound CoT), so the native marker is still created regardless.
- **Do NOT re-inject synthetic CoT at 20 Hz.** It abuses the message bus (heavy per-event
  pipeline), pollutes the shared authoritative marker with interpolated positions, and risks
  rebroadcasting fake positions onto the shared DPS server. **Use the bus to listen, not to animate.**
- Detect **new** air tracks via `MapEventDispatcher` `ITEM_ADDED`; subsequent PLI updates via a
  per-marker point-changed listener / `ITEM_REFRESH`.

## Rendering — shadow marker

- **Hide the native ATAK marker** and keep it as clean ground truth (never rebroadcast). ATAK
  re-shows it on each PLI, so **re-hide on every `ITEM_REFRESH`**.
- Draw **our own shadow marker**, cloning key metadata (callsign, type, track, remarks) so the
  details pane / radial menu aren't empty. Put it in its **own map group, non-broadcasting,
  non-persisted** — nothing else on the server sees our interpolated positions.
- Around each aircraft draw the **caution ring** (the velocity-scaled keep-out circle — see tiers
  above) + a **heading FOV wedge**. Ring radius = `groundspeed × caution seconds`, floored at 100 m.
  - Overlap of the **warning** ring with my UAS / operator position → **turns red + vibrate** (the
    urgent tier). Caution overlap is the quieter advisory state.

## Motion / estimation — two layers

1. **Estimation layer (Kalman):** consumes PLIs (position **+ reported track course/speed fused
   as a velocity observation**), holds the best estimate of position/velocity **and uncertainty
   (covariance)**.
2. **Display layer (20 Hz, vsync via `Choreographer`):** renders the icon.

**Kalman is a single live USER TOGGLE that drives BOTH the graphics AND the alert geometry** — this
is deliberate, and it is the app's primary value proposition. A raw fix is only truly current for an
instant, then drifts stale for ~4 s until the next PLI; a smoothed leading estimate is *probably
right continuously* instead of *definitely-right-once-then-stale*. So the estimate feeds the rings,
not just the pixels. (This intentionally **reverses** an earlier "pixels only" isolation.)

- **Kalman OFF — jump / raw:** markers jump to each received fix; rings computed from the raw CoT
  position + reported track course/speed. Honest last-known-truth, stale up to ~6 s. This is a real
  shipping mode, not test scaffolding.
- **Kalman ON — leading (predictive dead-reckoning) + smoothing:** markers animate; rings computed
  from the leading, uncertainty-inflated estimate. Toggling it shows an **honest behavioral
  disclaimer** ("this uses a motion model, not ground truth") — never a fabricated accuracy percent.
  The always-visible growing uncertainty bubble is the truthful hedge, and innovation gating
  shortens the lead + grows the bubble on a maneuver, so it can't silently fire *later* than raw on
  a closing target.

**20 Hz is deliberate:** 60 Hz is battery/thermal overkill on an EUD for zero perceptible gain at
map scale; below ~20 Hz you might as well leave it jumping.

## Prediction specifics (leading mode)

- **Lead = latency compensation to render "now," not a jump into the future.** The last fix is
  already ~2 s stale from transport, so projecting ~2 s forward lands the icon at the aircraft's
  **actual current position**. `lead = best estimate of total latency`; any extra beyond measured
  latency is genuine future-gazing — set it deliberately.
- **Extrapolate from the CoT timestamp, not receipt time:** `Δt = now − cot_time + margin`,
  project along the velocity estimate. Using receipt time double-counts transport lag.
- **Horizon stretches toward ~6 s** just before the next PLI (2 s transport + up to 4 s since last
  fix) → prediction error is largest at the **end** of each update cycle; the icon firms up when a
  fix lands.
- **Clock skew is a silent lead-killer:** `Δt = now(my clock) − time(sender clock)`. A 1 s skew =
  50 m error at 50 m/s. Rely on GPS/NTP sync; sanity-check against a known track.
- **Test data & margin:** helos ~50 m/s, PLI every 4 s, ~2 s transport lag. Worst-case jump
  staleness ~300 m; leading residual ~100 m typical maneuver, up to ~300 m on a hard turn — versus
  a ~1.5 km bubble = large safety margin. Helos don't turn on a dime at that speed.

## Kalman details

- **Constant-velocity (CV)** model to start; it overshoots on hard helicopter maneuvers.
  CTRV / IMM is a later refinement, not v1.
- **Fuse reported track course/speed as a velocity observation** — a turn shows up in the reported
  course at the very next PLI, shrinking turn error versus position-only inference.
- **Display smoothing:** a **critically-damped spring / slew** chases the estimate so corrections
  ease on over ~0.5–1 s instead of teleporting. **Smooth the heading/FOV rotation too** so the
  wedge banks into turns.
- **Innovation gating (maneuver detection):** a large innovation (measurement vs prediction
  mismatch) → (a) **shorten the lead** and (b) **grow the uncertainty bubble**. The system becomes
  conservative exactly when prediction is least trustworthy. The growing bubble also doubles as a
  **staleness cue**.
- Kalman is a **toggle, default off** — but when on it governs **warnings too**, not just pixels
  (see the motion section). Off is the honest raw-fix baseline; on is the predictive value-add.

## UX / safety framing

- **Honest tool ethos:** it's a situational-awareness **aid**, not a collision-avoidance system and
  not a substitute for see-and-avoid.
- **No fabricated confidence statistics in the UI.** Describe behavior; let the always-visible
  growing uncertainty bubble be the live, truthful confidence signal.
- Severity naming per aviation convention (**CAUTION < WARNING**).

## Settings / configuration surface

Six operator-facing settings. The menu doubles as the core's **configuration port**: the core reads
a plain `Config` value, the adapter backs it with ATAK preferences; tests hand the core a config object.

| Setting | Default | Range | Notes |
|---|---|---|---|
| Process manned air | ON | — | if OFF, ignore `a-f-A-M-H*` and let ATAK render it natively |
| Process unmanned air | OFF | — | treat *other* operators' drones as threats; drone-vs-drone is a later bucket |
| Range gate | 15 km | 5–20 km | hard processing boundary; beyond it ATAK renders natively |
| Kalman (predict + animate) | OFF | — | drives graphics **and** warnings; enabling shows the model disclaimer |
| Caution | 120 s | 60–180 s | ring = groundspeed × seconds (example: a 50 m/s helo covers 9 km in 180 s) |
| Warning | 20 s | 10–30 s | urgent tier; ring = groundspeed × seconds (20 s @ 50 m/s ≈ 1 km) |

**Couplings & rules:**
- **Range gate ≥ caution ring, or caution truncates.** The gate is absolute km; caution is velocity-
  scaled. If the gate sits below the caution distance (`caution_s × max_speed`), a track is acquired
  already inside caution and fires with no escalation. Default 15 km clears a 180 s / 50 m/s ring
  (9 km). Validate in-UI or document.
- **The manned/unmanned toggles gate THREAT rendering, not self-reference.** My own UAS is the
  reference geometry and is tracked regardless of the toggles — "process unmanned" means "treat
  *other* drones as threats," never "identify my drone."
- **Type strings are assumptions pending real CoT capture (Monday):** manned `a-f-A-M-H*`, UAS
  `a-f-A-M-F-Q` / `a-f-A-M-H-Q`. Keep the match strings in **one place in core**, data-driven, so a
  wrong guess is a one-line fix.

**Surfaced but not yet decided (the enumeration exposed these gaps):**
- **Alert-output toggles** — vibrate / sound / flash independently (EUD-in-a-pouch vs a quiet OP).
- **Self-UAS fallback** — a manual "this track is mine" selector if the device-UID → CoT linkage fails.

## Engineering conventions (how we build)

**Language:** Kotlin (`kotlin-android` plugin applied). Kotlin stdlib only.

**Dependencies — near-zero, and it's a release gate.** talonLITE must pass the **TAK Product
Center (TPC) GitLab pipeline**, which scans aggressively; every dependency is a rejection risk.
Hand-roll small pieces (e.g., the 4×4 Kalman linear algebra, ~100 lines) rather than pull a
library. **No DI framework** (Dagger/Hilt/Koin). **No `kotlinx-coroutines`** — the threading
model below removes the need for it.

The near-zero rule is really **near-zero *shipped* dependencies** — it's the release APK/AAR the
TPC scanner gates on. **`testImplementation` deps don't ship**, so they're allowed: **JUnit 4** +
**mockk** (`io.mockk:mockk`). Confirm mockk's transitives (byte-buddy, objenesis) don't trip a
full-tree SCA scan if your pipeline runs one.

**Architecture — pure core behind ports, thin ATAK adapter (hexagonal / ports-and-adapters).**
Same pattern proven on the prior project **"Eagle-6."**
- **`core/`** — pure Kotlin, JVM-unit-testable, **no `atak`/`android` imports.** Track model,
  Kalman (CV), dead-reckoning/lead, geometry (bubble/FOV/overlap, range→tier), alert state machine
  (with hysteresis), the 20 Hz tick as a pure function. Must be **total** — handle every input
  without throwing.
- **`adapter/`** — the **untestable ATAK seam.** Wraps ATAK/Android resources unavailable in the
  test environment. **Must be dumb: pass-through only, no branching / thresholds / decisions.** Any
  logic that lands here is logic you can't test. Implements the core's ports (CoT listener →
  observations; renderer → shadow MapItems/bubble/FOV; alert sink → vibrate/flash).
- **`plugin/`** — entry + lifecycle, and the **single composition root**: the only place `new`
  happens. Instantiate adapters + engine in lifecycle overrides (`MapComponent.onCreate` /
  `IPlugin` ctor), wire them, and pass collaborators down as constructor params. **Manual
  dependency injection — no toolkit.**
- Data flows one way through core: **observations in → render state + alerts out.** The adapter
  never does math; the core never touches a MapItem.

**Style:** SOLID, small logical sub-components, decoupled functions. Core defines the interfaces it
needs (DIP); the adapter implements them. **Prefer simple, readable code over micro-optimized code.**

**Threading — simplest viable.** One 20 Hz `Choreographer` tick on the **main thread**; all core
track state confined to that thread. The CoT listener (comms thread) only **posts** parsed
observations to the main thread — no locks, no coroutines. Peak load is ~10 tracks (≤4 helos + ≤6
UAS within 10 km), trivial for target EUDs (Galaxy S21 / Pixel 9). Optimize (object pooling) only
if profiling shows GC hitches — not before.

**Testing — TDD, meaningful safety rails only.** JUnit 4 + **mockk**. Use mockk at the **port seams**
(verify the alert sink got `vibrate()`, the renderer got the right shadow-state, the CoT adapter
emitted the expected observation); the **pure core is tested with plain assertions on return values,
not mocks.** Don't drift into implementation-coupled `verify {}` chains. Write tests first. Assert
**observable behavior**, never implementation internals or UI pixels:
- fires when it should / does **not** fire when it shouldn't (including hysteresis at tier boundaries);
- **graceful degradation:** malformed CoT, missing course/speed, NaN, zero velocity (bubble floors
  at 100 m), large time gaps, teleporting positions — the core must **never throw** (an uncaught
  exception in an in-process plugin can destabilize the operator's whole ATAK picture);
- the **CoT ingest boundary is defensive by default** (external, possibly-malformed data off a
  shared server).
- No tests for pane layout or pixel positions.

## Build sequencing

1. **Safety core first:** detect air track → range → tier → alert, with plain jumping markers.
   Independently verifiable.
2. **Then** layer estimation (Kalman) + display smoothing (spring) + leading prediction.
3. **Later:** CPA / time-to-CPA metric (beyond static range rings), CTRV/IMM, drone-vs-drone
   differentiation via 2525 subtype, optionally sharing alerts to the TAK server, FOV authoring.

## Open items / next actions

- **Capture real sample CoTs** (Monday, at work) and drop the XML in for analysis: (a) a UAS Tool
  drone marker, (b) an "Air Track" manned pilot. Purpose: confirm the **identity linkage** (`<link>`
  / UID pattern vs `getDeviceUid()`) and the **2525 type codes**. **Working assumptions to verify:**
  manned `a-f-A-M-H*`, UAS `a-f-A-M-F-Q` / `a-f-A-M-H-Q`.
- **Confirm** inbound air tracks carry the `<track course/speed>` element (expected yes; decides
  whether Kalman is a v1 need or a refinement).

## Licensing / distribution

- **GPLv3** — matches ATAK-CIV upstream `LICENSE.md` (layered over a US-federal public-domain
  baseline). talonLITE is licensed GPLv3.
- **Open-source**, distributed via GitHub / F-Droid / direct APK. Explicitly **not Google Play**.
- Active ATAK-CIV source lives at **`TAK-Product-Center/atak-civ`** (the old
  `deptofdefense/AndroidTacticalAssaultKit-CIV` repo was archived May 2025).
