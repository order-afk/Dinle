# Resource governor v2: keep Quality stable

*Spec for implementation · 2026-12-08 · replaces PLAN §3.5's level table · no locked-contract changes*
*Revised after on-device verification (§6): SEVERE alone no longer lowers steps by default; manual Quality resets.*

**Implementer:** read this whole file, then only the source files named in §3. Work in the order of §3.1, test-first
for every pure class. When something here contradicts PLAN §3.5, this file wins; §3.1 step 9 rewrites §3.5 to match.

**Goal.** Quality (Supertonic 3, 44.1 kHz, 5 flow steps) stays at full fidelity for as long as it is physically safe.
Lowering audio quality is the last lever, used only when (a) the playback buffer is really running dry, or (b) the OS
reports `THERMAL_STATUS_CRITICAL` or worse for a sustained period (Auto-Eco). In the default mode `SEVERE` only paces
(§6). Everything before that preserves audio exactly.

---

## 1. Root cause & current-state audit

### 1.1 What fires today

`app/src/main/java/app/dinle/playback/ResourceGovernor.kt` (`trigger()` :107-119, `onSegment()` :64-82,
`update()` :121-140, constants :150-170). Inputs come from `DeviceSignals.kt` (thermal listener API 29+, headroom
API 30+, power save, sticky battery broadcast) and from `SynthesisPipeline.produce()` :126-128 (per-segment timing).

| # | Trigger (any one) | Level |
|---|---|---|
| T1 | thermal status ≥ `SEVERE` (SEVERE, CRITICAL, EMERGENCY and SHUTDOWN are all folded to `Thermal.SEVERE`, `DeviceSignals.fold` :88-93) | HOT |
| T2 | thermal status `MODERATE` | LIGHT |
| T3 | `getThermalHeadroom(10) ≥ 0.85` (`LIGHT_HEADROOM`), polled at most every 10 s, NaN ignored | LIGHT |
| T4 | `isPowerSaveMode` | LIGHT |
| T5 | battery < 20 % and not charging | LIGHT |
| T6 | audio-weighted rolling RTF of the last 10 QUALITY segments with ≥ 1.5 s audio (≥ 3 of them) **> 0.6** and `sink.bufferedMs < 20 000` (QUALITY low watermark) | LIGHT |
| T7 | 5 consecutive counted QUALITY segments with RTF > 0.9 | HOT |

Hysteresis: a worse level applies immediately; a better one only after the trigger has stayed below the current level
for `RECOVERY_MS` = 120 s, one level per 120 s. Nothing returns from Eco automatically.

### 1.2 What "Quality ↓" actually changes

- `ResourceGovernor.profileFor()` → `numThreads` 2 → 1. `EngineProfile` is the load-time identity (locked contract:
  "Any field change ⇒ close() + reload"), so `EngineManager.load()` closes the resident `OfflineTts` and constructs a
  new one: four ONNX sessions, 145 MB of int8 weights on disk. Recovery reloads again. Each `Play` while degraded costs
  two more reloads (`prepareEngine()` acquires the 2-thread baseline, then the producer acquires the 1-thread profile).
- `ResourceGovernor.paramsFor()` → `numSteps` 5 → 3 (per-call; never reloads).
- HOT additionally arms Auto-Eco (`PlaybackEngine.onGovernor` :447-454), executed at the next audible sentence start
  (`onAudible` :372-378), once per HOT episode; if Auto-Eco is off or no Eco voice exists, HOT synthesizes like LIGHT.
- `PlaybackState.degraded` is published when the producer *applies* the level (`ProducerEvent.Applied`,
  `PlaybackEngine` :402-407), i.e. at synthesis time, up to 60 s (QUALITY high watermark) before or after the listener
  hears the change. `ListenBar.engineLabel` (:172-176) shows "Quality ↓".

### 1.3 What it buys, measured

Supertonic 3 int8 (`sherpa-onnx-supertonic-3-tts-int8-2026-05-11`) on sherpa-onnx 2.0.3 (the Python wheel of the
vendored AAR's version), x86, 4 cores, seed 42, median of 3. **Absolute RTF is not the phone's; the ratios are what
transfer.** Method and raw table: Appendix A. "Time" is synthesis time relative to 2 threads / 5 steps.

| Config | Time EN prose / EN mid / TR prose | CPU core-seconds | Log-mel distance to 10-step output | >5 kHz energy vs 10-step |
|---|---|---|---|---|
| 2 threads, 5 steps (baseline) | 1.00 / 1.00 / 1.00 | 1.00 | 4.9–6.1 dB | −3.4 … +1.4 dB (converged) |
| 2 threads, 4 steps | 0.76 / 0.83 / 0.73 | ≈ 0.77 | 7.4–9.9 dB | +4.4 … +7.1 dB |
| 2 threads, 3 steps | 0.59 / 0.66 / 0.59 | ≈ 0.61 | 10.1–12.6 dB | +7.7 … +8.4 dB |
| 1 thread, 5 steps | 1.89 / 1.63 / 1.48 | ≈ 0.83 | same audio | same audio |
| **1 thread, 3 steps (today's LIGHT)** | **1.12 / 1.00 / 1.19** | ≈ 0.56 | 10.1–12.6 dB | +7.7 … +8.4 dB |

Findings:

1. **`numSteps` is the only real cost lever.** The vector estimator runs once per flow step and is 80–100 % of
   synthesis time at 5 steps (linear fit, Appendix A). 4 steps saves 17–27 %, 3 steps 34–41 %.
2. **The step cut is audible, and objectively so.** 5 steps is already converged in the highs; 3 steps leaves
   +8 dB of excess energy above 5 kHz (unconverged flow noise: hiss/grain) and doubles the spectral distance from the
   converged output. 4 steps sits in between (+4…7 dB, 1.5× distance).
3. **Today's LIGHT is not faster than full quality.** 1 thread costs 1.5–1.9× on prose, which cancels the 3-step
   saving: LIGHT runs at 1.00–1.19× the baseline's synthesis time. On the target phone (EN RTF 0.46–0.49) LIGHT reads
   ≈ 0.46–0.58. It saves CPU energy (≈ 44 % fewer core-seconds), but 3 steps on 2 threads saves nearly as much
   (34–41 %) while also cutting RTF by 34–41 % and needing no reload. The thread change buys 3–10 points of energy for
   2–4 reloads per episode and a slower producer.

### 1.4 Root causes: why Quality ↓ fires on a cool phone and then sticks

- **R1. T6's "buffer below low water" is always true when it is evaluated.** The low watermark is the producer's own
  burst-restart threshold (`SynthesisPipeline` :92-93), and `governor.onSegment` runs *before* the segment is enqueued
  (:127 vs :135). Every burst therefore starts with ~2 segments measured below 20 s, and every Play, skip, speed or
  voice change starts from an empty buffer. T6 reduces to "rolling RTF > 0.6", which means the producer is still
  **1.67× faster than real time**: there is no underrun risk at all.
- **R2. LIGHT sustains itself.** Because LIGHT is no faster (1.3), the RTF that tripped T6 stays above 0.6 under LIGHT.
  At RTF 0.6–0.65 one burst cycle (fill 20 → 60 s, then drain 40 s) lasts 100–114 s, shorter than `RECOVERY_MS`, so
  each burst start re-asserts T6, resets `lowerSince`, and recovery never completes. LIGHT also pushes RTF toward T7.
- **R3. The soft triggers have nothing to do with playback risk.** Battery saver (T4) and battery < 20 % (T5) are energy
  preferences. Android documents `MODERATE` (T2) as "UX not largely impacted". Per Android's ADPF thermal guidance,
  headroom 0.85 (T3) corresponds roughly to `THERMAL_STATUS_LIGHT` ("UX not impacted"), a status the table itself
  treats as NORMAL. Headroom tracks slow skin sensors, and the 10 s forecast extrapolates the temperature slope: the
  app's steepest ramp is the burst itself, with both threads flat out for ~35 s (EN at RTF 0.47) or ~26 s (TR at 0.39)
  before ~40 s idle (overshoot is a hypothesis; step D2 logs it).
- **R4. T7 is not a starvation signal.** RTF 0.9 is still faster than real time, and with a 20–60 s buffer even RTF 1.1
  takes 3.7–11 min to drain. Five segments last 10–20 s, so a transient CPU competitor (dex2oat, camera) is enough to
  send the user to Eco, and Eco never comes back on its own.
- **R5. The RTF model is wrong for dialogue.** Excluding segments under 1.5 s (`MIN_RTF_AUDIO_MS`) hides real
  starvation in dense dialogue (1.5× speed, pause scale 0.5), and RTF ignores the sink-generated gaps (180/450/700 ms ×
  pause scale), which add buffer at no synthesis cost.
- **R6. The reload is a failure path.** `EngineManager.load()` closes the working engine *before* the memory preflight
  (:52-64). Under memory pressure, a governor step becomes `ERROR(LOW_MEMORY)` mid-playback with no engine resident
  (the producer's `host.acquire` throws `EngineLoadException` → `ProducerEvent.Failed` → `fail()`). Every episode also
  frees and reallocates ~360 MB of estimated native heap (preflight estimate 2.5 × 145 MB).
- **R7. The window mixes configs.** Samples at 5 steps and at 3 steps share one RTF window, so escalation and recovery
  decide on stale data.
- **R8. UI and transitions are out of step with the ear.** `degraded` flips at synthesis time, not audible time (the
  highlight invariant's spirit), and restores land at any sentence boundary, mid-paragraph.
- **R9. Time-based transitions only advance when a segment starts.** `evaluate()` runs once per segment, so during the
  ~40 s idle phase nothing is re-evaluated. Harmless today; it must change once a thermal dwell exists (§2.4).

---

## 2. Proposed architecture & state machine

### 2.1 Principle and lever ranking

The producer's real-time margin (RTF 0.37–0.49, i.e. 2.0–2.7× real time) and the 20–60 s buffer **are** the thermal
budget. Device safety belongs to the OS thermal framework, which caps CPU frequency; that raises RTF, and the margin
absorbs it. The app degrades audio only when the margin is really gone or the OS says SEVERE+.

| Rank | Lever | Quality cost | Reload | Verdict |
|---|---|---|---|---|
| L0 | Burst-then-idle (unchanged) | none | no | default |
| **L1** | **Pacing**: duty-cycle the producer once the runway is ample | none | no | **adopt** (peak shaving, §2.3) |
| — | Lower lookahead (high watermark) | none | no | **reject**: runway is what lets a throttle episode pass without degrading; pacing already shortens bursts; 60 s at 44.1 kHz mono PCM16 is only 5.3 MB |
| — | `numThreads` 2 → 1 | none | **yes** | **reject**: 1.5–1.9× slower exactly when the OS throttles, 2–4 reloads per episode, R6 failure path, ~15 % energy gain at best |
| — | ADPF `PerformanceHintManager` | none | no | defer: needs the TIDs of ORT's intra-op threads (not exposed by sherpa's Kotlin API), API 31+, vendor-dependent |
| **L2** | **REDUCED**: `numSteps` 4 | mild (+4…7 dB HF) | no | adopt, first audio notch |
| **L3** | **MINIMAL**: `numSteps` 3 | clear (+8 dB HF) | no | adopt, second notch |
| **L4** | **ECO**: Auto-Eco (Piper) | large | engine switch | adopt, last resort, never auto-return |

What pacing does and does not do: the synthesis work per listened minute is fixed by the model and `numSteps`, so
over the long run the producer's duty cycle equals its RTF however it is scheduled. Pacing does **not** lower average
heat or battery use. It lowers **peak** power density: no 26–35 s two-core bursts. That keeps die temperature away from
the kernel's frequency caps (which would raise RTF) and removes the slope that inflates the headroom forecast. It is
free: no reload, no audio change, and by construction it cannot underrun (§2.3). The decisive fixes are elsewhere: the
soft triggers no longer touch audio, and the degrade gate measures the real runway.

### 2.2 Inputs → decisions

`Level` (ordered): `FULL < REDUCED < MINIMAL < ECO`. `Cause`: `THERMAL`, `RUNWAY`, `POWER`.
"Sustained X" means the effective thermal level has been ≥ X continuously for `THERMAL_DWELL_MS` (30 s).
Effective thermal = max(reported status, `SEVERE` if `headroom ≥ 1.0`); the headroom term covers devices that never
report a status (ADPF guidance: > 1.0 "could actually be SEVERE or higher").

| Input | `PREFER_QUALITY` (default) | `ADAPTIVE` (opt-in) |
|---|---|---|
| status `LIGHT`, or headroom ≥ 0.75 | pacing | pacing |
| status `MODERATE` | pacing | pacing; REDUCED once sustained (THERMAL) |
| power save, or battery < 20 % and not charging | nothing | MINIMAL immediately (POWER) |
| sustained `SEVERE` | pacing only (§6) | pacing; ECO (THERMAL) |
| sustained `CRITICAL` (incl. EMERGENCY/SHUTDOWN) | ECO (THERMAL) | ECO (THERMAL) |
| runway at risk (§2.3) at FULL | REDUCED (RUNWAY); pacing suspended | same |
| still at risk after ≥ 3 samples at 4 steps | MINIMAL (RUNWAY) | same |
| still at risk after ≥ 3 samples at 3 steps | ECO (RUNWAY) | same |

The target level is the max over all rows; the cause is the row that produced it, with `RUNWAY` winning ties (it
has the stricter recovery). ECO means "Auto-Eco requested": if Auto-Eco is off or no Eco voice exists for the book's
language, QUALITY keeps synthesizing at 3 steps (as HOT does today).

### 2.3 Runway model, pacing and their math

**Per-segment sample** (QUALITY, synthesized segments only; ring hits and blank segments produce none):
`synthMs` (the timed `host.synthesize`, load excluded as today), `addedMs = audioMs + GapPolicy.gapMs(endsBlock,
isHeading, pauseScale)` (the buffer the segment really adds), `bufferedMs` read **after** `sink.enqueue`, the
`numSteps` used, and whether it is the first timed segment of its run.

**Effective RTF** `R = Σ synthMs / Σ addedMs` over the last 10 samples at the *current* `numSteps` (`RTF_WINDOW` = 10,
`MIN_SAMPLES` = 3, else null). The window is cleared at each run start and whenever `numSteps` changes. The first timed
segment of a run is not added (ORT first-run warm-up), but it counts toward priming. Short cues need no exclusion: a
"HAMLET." cue (480 ms synthesis, 500 ms audio, 450 ms block gap) contributes R ≈ 0.51.

**Priming** (per run): `primed` once a sample shows `bufferedMs ≥ lowMs` (20 s), **or** once this run's Σ synthMs
≥ `PRIME_SYNTH_MS` (20 s). The first excludes the initial fill after every restart. The second catches a producer
that never reaches low water, yet does not fire on dialogue, whose buffer builds quickly in synth-time terms. A sample
*count* would misfire: six Hamlet cues add only ~2.8 s of buffer.

**Risk.** Drain while producing flat out: `d = 1 − 1/R` if `R > 1`, else 0 (audio-ms lost per wall-ms).
Time to empty `TTE = bufferedMs / d` (none when `d = 0`).

`atRisk = primed && (bufferedMs < FLOOR_MS (6 s) || TTE < HORIZON_MS (90 s))`

| R | at risk when the buffer falls below |
|---|---|
| ≤ 1.0 | never (only the 6 s floor, i.e. a real stall) |
| 1.1 | 8.2 s |
| 1.25 | 18 s |
| 1.5 | 30 s |
| 2.0 | 45 s |

Why 90 s: after a decision the new step count applies from the next segment, while the buffered audio keeps playing.
The worst chain (≥ 3 samples at 4 steps, then ≥ 3 at 3 steps, then an engine switch) takes ~30 s of wall time; 3× that
absorbs estimation noise. Why 6 s: below it an underrun is seconds away whatever R says (it also covers a stalled
producer with no timing). At the measured device RTF, R ≈ 0.47 means `d = 0`: **full quality never degrades from the
runway rule unless the producer has really become slower than real time.**

**Pacing** (QUALITY only). State `pacing` turns on immediately when status ≥ `LIGHT` or headroom ≥ 0.75. It turns off
after 60 s (`PACE_EXIT_MS`) with neither. `pacingActive = pacing && !runwayEpisode`. After enqueueing a synthesized
segment:

```
rest = if (!pacingActive || synthMs <= 0 || bufferedMs < MIN_RUNWAY_MS (30 s) || bufferedMs >= highMs) 0
       else min(synthMs * (1 − DUTY) / DUTY, MAX_REST_MS (5 s))          // DUTY = 0.5 ⇒ rest = synthMs
```

Properties:
- A rest happens only with ≥ 30 s buffered, so pacing can never pull the runway below ~25 s. That is above today's
  20 s burst floor, so no new underrun or chapter-break path exists.
- With R < 0.5 the buffer still grows slowly to the high watermark (a long, gentle burst at ~50 % duty). With R > 0.5
  it settles around 30 s with the duty cycle equal to R. Both are smooth instead of 26–35 s at 100 %.
- The rest is a coroutine `delay` in the producer, so `restartAt` and `halt` cancel it instantly. It never blocks
  `tts-synth`: no `Thread.sleep`, nothing inside `host.synthesize` or the progress callback.
- Pacing is suspended during a runway episode: the goal there is to refill as fast as possible and get back to FULL.

### 2.4 Hysteresis and anti-flapping

1. **Escalation is immediate** once its trigger holds (thermal triggers already include the 30 s dwell). It applies
   at the next segment boundary (sentence), as today. One evaluation may jump several levels.
2. **Recovery** goes one level at a time, after the target has stayed below the current level for `recoveryMs`
   (base 120 s). For an episode that involved the runway rule (`runwayEpisode`), a sample must also have shown
   `bufferedMs ≥ 0.9 × highMs` (54 s) since the last escalation (`refilled`), so full quality is only re-probed with a
   full buffer behind it.
3. **Relapse back-off.** When an episode starts (FULL → anything) within `RELAPSE_WINDOW_MS` (10 min) of the last
   return to FULL, `recoveryMs` doubles (120 → 240 → 480 → 960 s cap). It resets to 120 s after 10 min at FULL with no
   episode. This bounds 5↔4-step flip-flops to a handful per hour even on a device sitting at a threshold.
4. **Restores land on paragraph boundaries.** The producer applies a *better* level only to a segment that starts a
   block (the previous segment ended a block or was a heading), or to the first segment of a run. Worse levels do not
   wait.
5. **Time keeps moving while the producer idles.** The watermark idle loop calls `governor.evaluate()` on each 250 ms
   poll, so dwell, recovery and the pacing exit advance without new segments (fixes R9).
6. **The user's mode change wins.** `setMode()` drops straight to the new target if it is lower, unless a runway
   episode is active (a physical cause), and resets the back-off.
7. **Auto-Eco** is unchanged in spirit: at most one per episode (`autoEcoSpent`), at the next audible sentence start,
   never an automatic return. Its event now carries the cause.

```
            thermal≥LIGHT | headroom≥0.75                         (orthogonal, inaudible)
   ┌──────── pacing ON ◀──────────────────────▶ pacing OFF ◀── 60 s with neither
   │         (suspended during a runway episode)

   FULL ──risk──────────────────▶ REDUCED(4) ──risk ×3 samples@4──▶ MINIMAL(3) ──risk ×3@3──▶ ECO ──▶ Auto-Eco
     ▲  (SEVERE: pacing only)        │                                   │                     │      (once, never back)
     │  ──CRITICAL 30 s ─────────────────────────────────────────────────────────────────────▶ │
     │                                │                                   │                     │
     └──── recoveryMs (+refill if runway) ◀── recoveryMs ◀────────────────┴──── recoveryMs ◀──┘
           one level per step, better levels applied at block starts only, back-off ×2 on relapse
```

### 2.5 Constants (all in `ResourceGovernor`'s companion unless noted)

| Constant | Value | Why |
|---|---|---|
| `REDUCED_STEPS` / `MINIMAL_STEPS` | 4 / 3 | Appendix A: −17…27 % / −34…41 % time; 4 steps keeps about half the fidelity loss of 3 |
| `THERMAL_DWELL_MS` | 30 000 | filters status/forecast blips; skin temperature moves over minutes, so 30 s costs nothing thermally |
| `RECOVERY_MS` | 120 000 | kept from v1 (PLAN §3.5) |
| `MAX_RECOVERY_MS` | 960 000 | back-off cap (8× base) |
| `RELAPSE_WINDOW_MS` | 600 000 | an episode within 10 min of a restore counts as a relapse |
| `HEADROOM_POLL_MS` | 10 000 | kept; the platform returns NaN if polled much faster than 1 Hz |
| `PACE_ENTER_HEADROOM` | 0.75f | below ADPF's "≈ LIGHT" 0.85: pacing is free, so start early |
| `SEVERE_HEADROOM` | 1.0f | ADPF: > 1.0 may be SEVERE or worse |
| `PACE_EXIT_MS` | 60 000 | pacing is inaudible, so a short exit is fine |
| `LOW_BATTERY_PERCENT` | 20 | kept (ADAPTIVE only) |
| `ESCALATE_SAMPLES` | 3 | samples at the current step count before the next notch |
| `RunwayMonitor.WINDOW` / `MIN_SAMPLES` | 10 / 3 | PLAN's "last 10 segments"; 3 as today |
| `RunwayMonitor.PRIME_SYNTH_MS` | 20 000 | see priming |
| `RunwayMonitor.FLOOR_MS` / `HORIZON_MS` | 6 000 / 90 000 | see risk |
| `RunwayMonitor.REFILL_FRACTION` | 0.9 | of `highMs` (54 s for QUALITY) |
| `PacingPolicy.DUTY` / `MIN_RUNWAY_MS` / `MAX_REST_MS` | 0.5 / 30 000 / 5 000 | see pacing |

`Watermarks` (20/60 s QUALITY, 8/20 s ECO) are **unchanged**.

### 2.6 User control and feedback

- **Setting:** `GovernorMode { PREFER_QUALITY, ADAPTIVE }`, default `PREFER_QUALITY` for new and existing installs
  (a missing key reads as the default, so no migration). UI: one switch under "Auto-Eco when hot", titled
  **"Save battery by lowering quality"**, with the detail line: *"Also lowers voice quality in battery saver, below
  20 % battery, or when the phone is warm. Off: full quality unless the phone overheats or can't keep up."*
- **Auto-Eco switch text** changes to: *"If the phone overheats or Quality can't keep up, switch to Eco at the next
  sentence. It never switches back on its own."*
- **Chip:** "Quality ↓" (unchanged label; `PlaybackState.degraded` stays a Boolean) now flips when the changed audio
  becomes **audible**. Content description: "Engine: Quality, lowered to keep playback smooth".
- **Pacing has no UI**, because it is inaudible by design.
- **Snackbar:** only for Auto-Eco. THERMAL: *"The phone is very hot: switched to Eco. Tap Eco to go back to
  Quality."* RUNWAY: *"Quality can't keep up on this phone right now: switched to Eco. Tap Eco to go back to
  Quality."* There is no snackbar for REDUCED or MINIMAL (the chip is enough, which keeps the UI quiet).
- **Logcat** (all `Log.i`, tag `DinleGovernor`, numbers with `Locale.ROOT`), one line per change:

| Marker | Emitted by | When |
|---|---|---|
| `level FULL->REDUCED cause=RUNWAY <describe>` | `PlaybackEngine.onGovernor` | governor level changes |
| `applied REDUCED steps=4 from=c<ch>s<seg>` | `PlaybackEngine.onProducer(Applied)` | producer starts a level |
| `audible degraded=true at c<ch>s<seg>` | `PlaybackEngine.onAudible` | chip flips |
| `pace on <describe>` / `pace off <describe>` | `PlaybackEngine.onProducer(Pacing)` | `pacingActive` changes |
| `auto-eco cause=THERMAL at c<ch>s<seg>` | `PlaybackEngine.onAudible` | Auto-Eco executes |
| `load QUALITY <modelId> threads=2` (tag `EngineManager`) | `EngineManager.load` | a native engine is constructed |

`describe()` format: `mode=PREFER_QUALITY level=REDUCED cause=RUNWAY thermal=SEVERE headroom=0.91 pacing=false
rtfEff=1.18 n=7 steps=4 buf=14.2s tte=79s primed=true refilled=false recovery=120s`

---

## 3. Implementation plan

### 3.1 Order of work

1. `RunwayMonitor.kt` + `RunwayMonitorTest.kt` (pure, test-first).
2. `PacingPolicy.kt` + `PacingPolicyTest.kt` (pure, test-first).
3. `ResourceGovernor.kt` rewrite + `ResourceGovernorTest.kt` rewrite (test-first).
4. `GovernorMode` in `SettingsRepository.kt` + `SettingsRepositoryTest.kt`.
5. `SynthesisPipeline.kt` wiring.
6. `PlaybackEngine.kt` wiring + `PlaybackFakes.kt` + `PlaybackEngineTest.kt`. Re-run the whole class after each change.
7. `DeviceSignals.kt`, `EngineManager.kt` (log line only), `AppContainer.kt`.
8. UI: `SettingsViewModel.kt`, `SettingsScreen.kt`, `ReaderScreen.kt`, `ListenBar.kt`, and the debug-only
   `ModelsViewModel.kt` + `VoiceTestPanel.kt`.
9. Docs: PLAN §3.5 (replace the table and hysteresis paragraph with §2.2–2.4 of this file, condensed), the PLAN
   Phase 5 governor verification bullets (use §4.2), and the README "Thermal governor" bullet.
10. `./gradlew :core:test :app:testDebugUnitTest :app:assembleDebug :app:lintDebug :app:assembleRelease`, then the
    §4.3 release checks. One commit: `phase 5: keep Quality stable under the resource governor`.

### 3.2 File by file (all paths under `app/src/main/java/app/dinle/` unless noted)

**`playback/RunwayMonitor.kt` (new, pure Kotlin, no `android.*`).** `class RunwayMonitor` holding the §2.3 state:
`window: ArrayDeque<Pair<Long, Long>>` of (synthMs, addedMs), `steps: Int?`, `primed`, `synthThisRun`, `lastBufferedMs`.
- `fun startRun()` clears the window, `steps`, `primed`, `synthThisRun` and `lastBufferedMs`.
- `fun add(sample: ResourceGovernor.Sample, lowMs: Long)` follows §2.3 in this order: accumulate `synthThisRun`, update
  `primed`, clear the window if `sample.numSteps != steps`, append unless `firstOfRun` or `addedMs <= 0` (trim to 10),
  set `lastBufferedMs`.
- Read-only: `effectiveRtf(): Double?`, `timeToEmptyMs(): Long?`, `atRisk(): Boolean`, `samples(): Int` (window size),
  `steps(): Int?`, `primed(): Boolean`, `lastBufferedMs(): Long`.
- Companion: `WINDOW`, `MIN_SAMPLES`, `PRIME_SYNTH_MS`, `FLOOR_MS`, `HORIZON_MS`, `REFILL_FRACTION`.

**`playback/PacingPolicy.kt` (new, pure).** `object PacingPolicy { DUTY; MIN_RUNWAY_MS; MAX_REST_MS; fun restMs(active:
Boolean, synthMs: Long, bufferedMs: Long, highMs: Long): Long }`, exactly the §2.3 formula.

**`playback/ResourceGovernor.kt` (rewrite internals; stays pure, no `android.*`).**
- Keep the class name, constructor `(clock: () -> Long, headroom: () -> Float? = { null })`, `val level: StateFlow<Level>`,
  `onSignals`, `evaluate()`, `describe()`, `@Synchronized` on every public method.
- `enum class Level { FULL, REDUCED, MINIMAL, ECO }` replaces `NORMAL, LIGHT, HOT` (rename every use; the semantics
  changed, so the old names would mislead).
- `enum class Thermal { NONE, LIGHT, MODERATE, SEVERE, CRITICAL }` (adds `CRITICAL`). `enum class Cause { THERMAL,
  RUNWAY, POWER }`.
- `data class Sample(val kind: EngineKind, val numSteps: Int, val synthMs: Long, val addedMs: Long, val bufferedMs:
  Long, val firstOfRun: Boolean)`.
- New state: `mode: GovernorMode` (initially `PREFER_QUALITY`), `atLeastSince: MutableMap<Thermal, Long>` for
  `MODERATE`, `SEVERE` and `CRITICAL` (effective thermal; set when first ≥, removed when below; updated in `update()`
  so headroom changes count), `runway = RunwayMonitor()`, `marks: Watermarks?`, `cause: Cause?`, `runwayEpisode`,
  `refilled`, `lowerSince`, `recoveryMs` (= `RECOVERY_MS`), `lastRestoreAt: Long?`, `pacing`, `coolSince: Long?`.
- New API: `setMode(mode: GovernorMode)`, `onRunStart(kind: EngineKind, marks: Watermarks)` (calls
  `runway.startRun()`), `onSegment(sample: Sample)` (non-QUALITY → `runway.startRun()`; QUALITY → `runway.add`; then
  `refilled = true` if `runwayEpisode && sample.bufferedMs >= REFILL_FRACTION * marks.highMs`; then `update()`),
  `pacingActive(): Boolean` (runs `update()` first), `cause(): Cause?`, `effectiveRtf(): Double?` (for tests and logs).
- `update()` = poll headroom → refresh `atLeastSince` → pacing state (§2.3) → `target()` → level transition (§2.4).
  Reference logic:

```
target(): (Level, Cause?)
  thermal = max(signals.thermal, if (headroom >= SEVERE_HEADROOM) SEVERE else NONE)   // effective
  t = when (mode) {
    PREFER_QUALITY -> sustained(CRITICAL) ? ECO : FULL                                          (cause THERMAL, §6)
    ADAPTIVE       -> max(sustained(SEVERE) ? ECO : sustained(MODERATE) ? REDUCED : FULL      (cause THERMAL),
                          powerSave || (battery < 20 && !charging) ? MINIMAL : FULL)         (cause POWER)
  }
  r = if (!runway.atRisk()) FULL else when (level) {
        FULL    -> REDUCED
        REDUCED -> if (runway.steps() == REDUCED_STEPS && runway.samples() >= ESCALATE_SAMPLES) MINIMAL else REDUCED
        MINIMAL -> if (runway.steps() == MINIMAL_STEPS && runway.samples() >= ESCALATE_SAMPLES) ECO else MINIMAL
        ECO     -> ECO }
  return max(t, r), with cause RUNWAY when r >= t and r > FULL

transition(now):
  (tgt, c) = target(); cur = level
  tgt > cur  -> if (cur == FULL && lastRestoreAt != null && now - lastRestoreAt < RELAPSE_WINDOW_MS)
                    recoveryMs = min(recoveryMs * 2, MAX_RECOVERY_MS)
                level = tgt; cause = c; lowerSince = null
                if (c == RUNWAY) { runwayEpisode = true; refilled = false }
  tgt == cur -> lowerSince = null; if (c == RUNWAY && !runwayEpisode) { runwayEpisode = true; refilled = false }
  tgt < cur  -> since = lowerSince ?: now (store it)
                if (now - since >= recoveryMs && (!runwayEpisode || refilled)) {
                    level = cur - 1; lowerSince = if (tgt < level) now else null
                    if (level == FULL) { lastRestoreAt = now; runwayEpisode = false; cause = null } }
  if (level == FULL && lastRestoreAt != null && now - lastRestoreAt >= RELAPSE_WINDOW_MS) recoveryMs = RECOVERY_MS
```
- `setMode`: store the mode; compute the target; if it is lower than the level and `!runwayEpisode`, set the level to
  it, `lowerSince = null`, `recoveryMs = RECOVERY_MS`, and clear `cause` if FULL.
- Companion: delete `profileFor`, `LIGHT_THREADS`, `LIGHT_STEPS`, `LIGHT_RTF`, `HOT_RTF`, `HOT_SEGMENTS`,
  `MIN_RTF_AUDIO_MS`, `MIN_RTF_SAMPLES`, `RTF_WINDOW`, `LIGHT_HEADROOM`, `rollingRtf()`. Keep and adapt:
  `isDegraded(kind, level) = kind == QUALITY && level != FULL`; `paramsFor(kind, params, level)` returns `params` when
  not degraded, else `params.copy(numSteps = minOf(params.numSteps, if (level == REDUCED) REDUCED_STEPS else
  MINIMAL_STEPS))`. **There is no `profileFor`: the QUALITY profile never changes for governor reasons.**

**`playback/SynthesisPipeline.kt`.**
- `Run` gains `val pauseScale: Float` (the value the sink was given, `GapPolicy.gapMs` range 0.5–2.0).
- `ProducerEvent.Applied` gains `val from: SegmentRef`. Add `data class Pacing(override val epoch: Int, val active:
  Boolean, val detail: String) : ProducerEvent`.
- `produce()`:
  - First line after `marks`: `governor.onRunStart(kind, marks)`. Locals: `atBlockStart = true`, `timed = 0`.
    Class field (not per run, or every skip would log `pace off`): `private var pacingShown = false`.
  - In the watermark idle loop, call `governor.evaluate()` before each `delay(WATERMARK_POLL_MS)`.
  - Level choice: `val wanted = governor.evaluate(); val level = if (applied != null && wanted < applied &&
    !atBlockStart) applied else wanted`. Emit `Applied(epoch, level, ref)` on change.
  - Use `run.profile` directly; delete the `ResourceGovernor.profileFor` call and the "one reload" comment. Keep the
    acquire-before-timing block (it now acquires once per run).
  - Track `synthMs` only on the synthesis branch (−1 for ring hits and blank text).
  - After `sink.enqueue(...)`: if `synthMs >= 0 && audioMs > 0`, call `recordRtf` and read `val bufferedAfter =
    sink.bufferedMs` once. Build `Sample(kind, params.numSteps, synthMs, audioMs + GapPolicy.gapMs(item.endsBlock,
    item.isHeading, run.pauseScale), bufferedAfter, firstOfRun = timed++ == 0)` and call `governor.onSegment`. Then,
    for QUALITY only, read `active = governor.pacingActive()`; if it differs from `pacingShown`, store it and emit
    `Pacing(epoch, active, governor.describe())`; `delay(PacingPolicy.restMs(active, synthMs, bufferedAfter,
    marks.highMs))` when > 0.
  - Last in the loop body: `atBlockStart = item.endsBlock || item.isHeading`.
  - Update the class KDoc (pacing; restores at block starts; no reloads).

**`playback/PlaybackEngine.kt`.**
- Field `pauseScale = 1f`, set in `prepareEngine` next to `sink.setPauseScale(s.pauseScale)`; pass it into `Run`.
- `PlaybackEvent.AutoEco` becomes `data class AutoEco(val cause: ResourceGovernor.Cause) : PlaybackEvent`.
- **Degraded follows audible time.** Field `degradedMarks = ArrayDeque<Pair<SegmentRef, Boolean>>()`. On `Applied`,
  compute `d = kind?.let { isDegraded(it, level) } ?: false`. If it differs from the last queued value (or, with an
  empty queue, from `state.degraded`), append `(from, d)` and log `applied`. In `onAudible`, after the epoch check, pop
  every mark whose ref is ≤ the audible ref (compare `chapterIndex`, then `segmentIndex`; put a small `internal fun
  SegmentRef.isAtOrBefore(other)` in playback and reuse it in `PlayedRing`). Publish the last popped value and log
  `audible`. Clear the queue in `restartAt` (after epoch++) and in `halt`.
- `onGovernor(level)`: log `level <old>-><new> cause=…` (keep the last level in a field). Use `Level.ECO` where `HOT`
  was; remember `autoEcoCause = governor.cause() ?: Cause.THERMAL` when arming. In `onAudible`, emit
  `PlaybackEvent.AutoEco(autoEcoCause)` and log `auto-eco`.
- `onProducer`: handle `Pacing` (log `pace on|off <detail>`).
- Replace the existing `"governor applied …"` log with the §2.6 markers (tag `DinleGovernor`).

**`playback/DeviceSignals.kt`.** `fold`: `>= THERMAL_STATUS_CRITICAL → CRITICAL`, `SEVERE → SEVERE`, `MODERATE`,
`LIGHT`, else `NONE`. Nothing else changes; API checks stay as they are.

**`tts/EngineManager.kt`.** After `current = engine` in `load()`: `Log.i("EngineManager", "load ${profile.kind}
${profile.modelId} threads=${profile.numThreads}")`. No behavior change. It is the device-side proof that governor
transitions no longer reload.

**`data/SettingsRepository.kt`.** `enum class GovernorMode { PREFER_QUALITY, ADAPTIVE }`. Add `Settings.governorMode:
GovernorMode = PREFER_QUALITY` and key `stringPreferencesKey("governor_mode")`. Read with `GovernorMode.entries
.firstOrNull { it.name == this[Keys.governorMode] } ?: d.governorMode`; write `s.governorMode.name`.

**`AppContainer.kt`.** In the `governor` lazy initializer, `.also { g -> appScope.launch { settingsRepository.settings
.map { it.governorMode }.distinctUntilChanged().collect(g::setMode) } }`, so the mode follows Settings live.

**`ui/settings/SettingsViewModel.kt` / `SettingsScreen.kt`.** `fun setSaveBattery(on: Boolean) = update { it.copy(
governorMode = if (on) GovernorMode.ADAPTIVE else GovernorMode.PREFER_QUALITY) }`. Add a `SwitchRow` after Auto-Eco
and change the Auto-Eco detail text (§2.6).

**`ui/reader/ReaderScreen.kt`.** `if (event is PlaybackEvent.AutoEco) snackbar.showSnackbar(<text by event.cause>)`
(§2.6).

**`ui/reader/ListenBar.kt`.** Change only the content description (§2.6). The label and layout stay the same.

**`ui/models/ModelsViewModel.kt` / `VoiceTestPanel.kt` (debug-only panel).** `VoiceTestState.numSteps: Int = 5`;
QUALITY models get `FilterChip`s 5 / 4 / 3; `speak()` passes `SynthesisParams(..., numSteps = vt.numSteps)`. This
lets the device check in §4.2 D14 measure on-device RTF ratios and A/B the notches by ear.

### 3.3 Edge cases to handle (each has a test in §4)

- Ring hits and blank segments produce no sample and no rest. A superseded run (`synthesize` returns null) produces
  no sample.
- A restart (skip, speed, voice, resume > 10 s, Play) clears the window and priming, so the initial fill never counts
  as risk.
- A skip during a pacing rest restarts at once (the `delay` is cancelled by `cancelAndJoin`).
- Paused with the producer at high water: `evaluate()` keeps time-based transitions moving. Nothing is sampled.
- Engine switch to ECO: the first ECO `onRunStart`/`onSegment` resets the runway. The level keeps stepping down on its
  own clock, and the engine never switches back.
- Manual switch back to Quality (§6): `onUserChoseQuality()` resets the level to FULL, clears the episode, the
  back-off and the runway, and restarts the dwell clocks, so Quality starts at 5 steps with `degraded = false`. A
  status still held must last a new 30 s before it acts again (a phone still CRITICAL then goes to Eco again).
- ECO level without Auto-Eco (setting off or no Eco voice): Quality at 3 steps. If it still cannot keep up, the sink
  underruns into BUFFERING, as today; this is the unavoidable case.
- Several `Applied` events queued before any is audible: apply them in order as their refs become audible.
- API < 29: no thermal status. API < 30: no headroom. The governor then runs on the runway rule alone and pacing
  never starts.
- Headroom NaN or 0.0 (unsupported): ignored. Clock: `SystemClock.elapsedRealtime` (monotonic), unchanged.
- A Settings mode change during a runway episode does not cut it short.
- Turkish-I: no case conversion is involved. All number formatting in `describe()` and logs uses `Locale.ROOT`.

### 3.4 Invariants that must not break

1. **Offline:** no new dependency, no network code; the manifest is unchanged and `ACCESS_NETWORK_STATE` stays
   `tools:node="remove"`. The release APK's permission list must be identical to v1.0.0's.
2. **PcmFeeder / AudioTrack:** `AudioTrackSink`, `PcmFeeder`, `GapPolicy`, `BoundaryTracker` and `AudioSink` are not
   edited (`GapPolicy.gapMs` is only *read*). Pacing rests only with ≥ 30 s buffered, so it never creates an
   empty-queue chapter break (the old −2 write path).
3. **5-minute idle unload and native heap:** `onIdleTimeout` → `halt()` → `host.release()` is unchanged, and pacing
   delays are cancelled by `halt`. Governor transitions never construct or free a native engine; only Play, engine
   switch, idle release, trim memory and Auto-Eco do (as in v1).
4. **No ONNX reload for thermal or resource reasons:** the QUALITY `EngineProfile` stays at `numThreads = 2` for its
   whole residency. Only `SynthesisParams.numSteps` (per-call, "never reloads") changes. A unit test asserts
   `host.acquired` does not grow across every level change, and device step D4 checks there is no `load` line.
5. **16 KB pages:** no native library, packaging or ABI change. `zipalign -c -P 16 -v 4` still passes.
6. **Locked contracts:** `Contracts.kt` and `TtsContracts.kt` are untouched (`PlaybackState.degraded` stays a
   Boolean, no new fields), and `TEXT_PIPELINE_VERSION` is unchanged. `:core` is untouched.
7. **One actor, one restart path:** the governor never calls `switchEngine`, and every engine change still goes through
   `restartAt` on the actor. All sherpa calls remain on `tts-synth` inside `EngineManager`.
8. **Audible time:** the highlight and now the `degraded` chip follow `onAudible`, never synthesis.
9. **Foreground service and wake lock** only in PLAYING, BUFFERING or PREPARING. Pacing adds no status and cannot
   cause BUFFERING.
10. **Auto-Eco never returns to Quality automatically**; at most one Auto-Eco per episode.
11. `ResourceGovernor`, `RunwayMonitor` and `PacingPolicy` import nothing from `android.*` (JVM-testable).

---

## 4. Verification & test plan

### 4.1 Unit tests (`./gradlew :app:testDebugUnitTest`)

Governor tests build samples with a helper `seg(synthMs, audioMs, gapMs = 180, buffered, steps = 5, first = false)`,
use a fake clock (`now`) and a fake headroom, and call `onRunStart(QUALITY, Watermarks.forKind(QUALITY))` first.

**`RunwayMonitorTest` (new)**
- M1 `effectiveRtfCountsTheGap`: 480 / (500 + 450) → 0.505.
- M2 `nullUntilThreeSamples`. M3 `windowKeepsTheLastTen`.
- M4 `timeToEmptyTable`: (R 0.9, 10 s) → null; (1.0, 10 s) → null; (1.25, 18 s) → 90 000; (2.0, 45 s) → 90 000.
- M5 `primedByLowWaterOrByTwentySecondsOfSynthesis`. M6 `neverAtRiskBeforePriming` (buffer 0, R 3.0).
- M7 `floorAfterPriming` (6 s floor, R null). M8 `aNewStepCountClearsTheWindow`. M9 `startRunClearsWindowAndPriming`.
- M10 `firstOfRunPrimesButIsNotTimed`.

**`PacingPolicyTest` (new)**: inactive → 0; buffered < 30 s → 0; buffered ≥ high → 0; synthMs 1 900 → 1 900;
synthMs 8 000 → 5 000; synthMs 0 → 0.

**`ResourceGovernorTest` (rewrite; every v1 test is replaced or ported)**
- G1 `coolPhoneIsFullWithoutPacing`.
- G2 `lightThermalPacesButKeepsFull`. G3 `moderateThermalPacesButKeepsFull` (default mode).
- G4 `headroomPacesButKeepsFull`: 0.9 → pacing; 0.74 → no pacing.
- G5 `powerSaveAndLowBatteryChangeNothingByDefault`.
- G6 `severeAloneKeepsFullAndPacesByDefault` (§6): 10 min SEVERE → FULL, pacing on. G6b: SEVERE plus R 1.3 → REDUCED
  (RUNWAY).
- G7 `aSevereBlipShorterThanTheDwellChangesNothing`: 29 s SEVERE, then NONE for 10 min → FULL throughout.
- G8 `criticalGoesEcoAfterItsOwnDwell`: SEVERE at 0 and CRITICAL at 20 s → FULL at 30 s, ECO at 50 s.
- G9 `headroomAboveOneCountsAsSevere` (ADAPTIVE): status NONE, headroom 1.05 held 30 s → ECO.
- G10 `timeBasedTransitionsAdvanceOnEvaluateAlone`: no `onSignals` after the first.
- G11–G14 ADAPTIVE: power save → MINIMAL at once (POWER); battery 19 % unplugged → MINIMAL, charging → FULL;
  MODERATE → REDUCED after the dwell; SEVERE → ECO after the dwell.
- G15 `turningAdaptiveOffRestoresAtOnce`. G16 `turningAdaptiveOffDoesNotEndARunwayEpisode`.
- G17 `nanHeadroomIsIgnored`. G18 `headroomIsPolledAtMostEvery10Seconds` (ported).
- G19 `pacingStaysOnUntil60sOfCool`: on at +59 999 ms, off at +60 000. G20 `aWarmBlipRestartsTheCoolClock`.
- G21 `pacingIsSuspendedDuringARunwayEpisodeAndResumesAfter`.
- G22 `burstStartsBelowLowWaterAreNotRisk` (**R1 regression**): 1 000 samples at R 0.65, then at R 0.95, with the
  buffer cycling 60 → 18 → 60 s → FULL throughout.
- G23 `coolProseStaysFullForAnHour` (port of the v1 test to the new sample model).
- G24 `hamletCuesNeverDegrade`: 1 000 cues (480 / 500 / gap 450), then the same with gap 225 (pause 0.5), then with a
  restart every 20 cues → FULL throughout.
- G25 `initialFillIsNeverRisk`: R 1.5 with Σ synth < 20 s and the buffer under 6 s → FULL.
- G26 `aStarvedProducerIsCaughtWithoutReachingLowWater`: R 1.3 from the start → REDUCED (RUNWAY) at the first
  sample after Σ synth ≥ 20 s.
- G27 `slowProducerDegradesBeforeTheBufferEmpties`: primed at 20 s, R 1.25 → no change while buffered ≥ 18 s,
  REDUCED at the first sample below 18 s.
- G28 `aStallBelowTheFloorDegrades`.
- G29 `fourStepsThatKeepUpHold`: R 0.8 at 4 steps → stays REDUCED with no escalation.
- G30 `stillAtRiskAtFourStepsGoesMinimalOnTheThirdSample`. G31 `stillAtRiskAtThreeStepsGoesEco`.
- G32 `aLateFiveStepSampleDoesNotCountTowardEscalation`.
- G33 `runwayRecoveryNeedsARefill`: 10 min at R 0.7 with the buffer ≤ 50 s → REDUCED; one sample at 55 s, then 120 s
  → FULL.
- G34 `recoveryStepsOneLevelAtATime` (MINIMAL → REDUCED → FULL, 120 s each).
- G35 `relapsesDoubleTheRecoveryUpToTheCapAndQuietResetsIt` (120 → 240 → 480 → 960 → 960; back to 120 after 10 min
  at FULL).
- G36 `ecoSamplesResetTheRunway`. G37 `worseLevelsApplyAtOnceAndCanSkipLevels`.
- G38 `paramsForAndIsDegraded` (FULL unchanged; REDUCED 4; MINIMAL and ECO 3; the ECO kind is never changed).

**`SettingsRepositoryTest` (add)**: S1 `governorModeDefaultsToPreferQuality`; S2 `adaptiveSurvivesANewDataStore`;
S3 `anUnknownModeFallsBackToTheDefault` (write `"TURBO"` under `governor_mode` with `store.edit`).

**`PlaybackFakes.kt`.** `FakeHost` gets `var synthMs = 0L`: inside `synthesize`, `withContext(NonCancellable) {
delay(synthMs) }` and then `if (honorCancel && isCancelled()) return null`. It also gets `val synthStartedAt =
mutableListOf<Long>()`, recorded from an injected clock.

**`PlaybackEngineTest` (update and add).** Existing tests that use MODERATE/SEVERE and `LIGHT_STEPS` are rewritten as
below. After advancing the clock past a dwell, the test calls `governor!!.evaluate()` itself (in production the
producer's idle loop does).
- E1 `adaptiveModerateLowersStepsAfterTheDwellWithoutAReload` (ADAPTIVE + MODERATE since §6; replaces `governorLightDegrades…` and
  `aGovernorReloadIsNotTimed…`): `host.acquired.size` unchanged, `lastProfile.numThreads == 2`, new segments at
  `numSteps == 4`.
- E2 `degradedFlipsWhenTheLoweredAudioIsHeard`: gate synthesis at call 3 (`blockFrom`), go MODERATE (ADAPTIVE) plus dwell,
  open the gate. Find the first segment synthesized with `numSteps == 4` in `host.synthesized` (its text
  `c<ch>s<seg>.` names its ref). `degraded` stays false while every earlier segment is heard and turns true exactly at
  the `hearNext()` that returns that segment.
- E3 `aRestoreWaitsForABlockStart`: from REDUCED, cool down, advance `RECOVERY_MS`, evaluate, with the producer
  gated so that the restore becomes due before an odd segment. That odd segment is still at 4 steps; the first 5-step
  segment has an even `segmentIndex` (FakeBook blocks are 2 segments, so even indices start blocks).
- E4 `criticalSwitchesToEcoAtTheNextSentenceStartAndNeverBack` (port of the HOT test): events ==
  `[AutoEco(THERMAL)]`, `savedEngines` empty, still Eco after 10 × `RECOVERY_MS`.
- E5 `criticalWithoutAutoEcoStaysOnThreeStepQuality`.
- E6 `aStarvedProducerEscalatesToEcoWithTheRunwayCause`: `host.synthMs = 6 000`, `host.audioMs = 1 000` → REDUCED →
  MINIMAL → ECO → `AutoEco(RUNWAY)`. Assert the numSteps sequence 5 … 4 … 3 in `host.synthesized`.
- E7 `pacingRestsOnlyWithAmpleRunway`: thermal LIGHT, `synthMs = 1 000`, `audioMs = 4 000`. `synthStartedAt` gaps
  are 1 000 ms while buffered < 30 s (segments 0–7) and 2 000 ms from 30 s up to the high watermark. With a cool
  phone, every gap is 1 000 ms.
- E8 `aSkipDuringAPacingRestRestartsAtOnce`: the next synthesis starts in the same virtual instant as the skip.
- E9 `ecoIsNeverPaced`.
- E10 All other existing tests (chapter crossing, underrun → BUFFERING, idle release, sleep timers, ring replay,
  voice and speed restarts) pass unchanged.

### 4.2 On-device validation (NEEDS-DEVICE)

Setup: `./gradlew :app:assembleDebug`, then `adb install -r app/build/outputs/apk/debug/app-debug.apk`. Keep this
running in a second terminal:

```bash
adb logcat -s DinleGovernor:I EngineManager:I PlaybackEngine:I
```

`cmd thermalservice override-status` changes only the **reported** status; most devices do not actually throttle.
Always finish with `adb shell cmd thermalservice reset`.

- **D1 Cool baseline.** *Moby-Dick*, Quality, screen off, 15 min. Expect exactly one `load QUALITY … threads=2`, and
  no `level` or `pace` lines.
- **D2 Pacing.** `adb shell cmd thermalservice override-status 1`. Expect `pace on` within one segment, no `level`
  line and no `load` line. `adb shell dumpsys meminfo app.dinle` TOTAL PSS stays within ±10 MB of D1. Listening: no
  audible change. `adb shell cmd thermalservice reset` → `pace off` ≥ 60 s later. (The `headroom=` values in these
  lines test the R3 overshoot hypothesis.)
- **D3 MODERATE.** `override-status 2`: default mode shows no `level` line. Switch on "Save battery by lowering
  quality" → within ~30 s plus one segment, `level FULL->REDUCED cause=THERMAL`. Switch it off → `level REDUCED->FULL`
  at once; the `applied FULL` line lands on a paragraph start.
- **D4 SEVERE.** `override-status 3`, default mode: `pace on`, **no `level` line** and no `load` line (§6). With "Save
  battery" on: after ≥ 30 s `level FULL->ECO cause=THERMAL`. For the audible-time chip check, use D3: `applied REDUCED
  steps=4 from=cXsY`, then `audible degraded=true at cXsY` with the **same ref**, ≤ 60 s later.
- **D5 CRITICAL.** `override-status 4`. After 30 s: `level FULL->ECO cause=THERMAL`, then `auto-eco
  cause=THERMAL` at the next sentence and the "very hot" snackbar. `load ECO … threads=1` is expected (engine switch).
- **D6 Recovery.** Tap the chip back to Quality: at once `level ECO->FULL`, `applied FULL steps=5`, chip "Quality"
  (§6). Without tapping, `adb shell cmd thermalservice reset`: The level steps ECO → MINIMAL → REDUCED → FULL, ≥ 120 s
  apart. The engine stays Eco; tapping the chip returns to Quality at 5 steps.
- **D7 Battery saver.** `adb shell settings put global low_power 1`: nothing in the default mode;
  `level FULL->MINIMAL cause=POWER` in "save battery" mode. Then `adb shell settings put global low_power 0`.
- **D8 Low battery.** `adb shell dumpsys battery unplug`, then `adb shell dumpsys battery set level 15`: same as D7.
  Then `adb shell dumpsys battery reset`.
- **D9 Real CPU starvation (no root).** Play *Moby-Dick* on Quality, then start 8 busy loops:
  `adb shell 'for i in 1 2 3 4 5 6 7 8; do nohup sh -c "while :; do :; done" >/dev/null 2>&1 & done'`.
  Expect `level FULL->REDUCED cause=RUNWAY` **only** if a describe line shows `rtfEff` > 1 and `tte` < 90 s, and no
  BUFFERING before it. If the phone keeps `rtfEff` < 1, record "no degrade" (the correct outcome), then retry at 1.5×
  speed. Stop the loops with `adb shell pkill -f 'while :'`. The restore must come only after a sample with
  `buf` ≥ 54 s plus 120 s. A relapse within 10 min doubles `recovery=` in the next describe.
- **D10 Short lines.** *Hamlet*, Quality, cool, 30 min, 1.0× and pause scale 0.5×: zero `level` lines. With
  `override-status 1` the `pace on` describe shows `rtfEff` around 0.5–0.7.
- **D11 Long-prose soak.** *Moby-Dick*, 2 h, screen off, on battery, default mode. First
  `adb shell dumpsys batterystats --reset`. Record: % drain, peak status (`adb shell dumpsys thermalservice`), count of
  `level` lines (0 unless the status reached SEVERE), PSS ±30 MB, and `adb shell dumpsys power | grep -i dinle`
  (the wake lock is held only while playing).
- **D12 Chapter breaks while pacing.** `override-status 1`, then play across ≥ 3 chapter boundaries: no gap or
  stutter, no `AUDIO_OUTPUT_FAILED`, no BUFFERING.
- **D13 Idle unload with pacing on.** `override-status 1`, then pause for > 5 min: meminfo shows the engine released.
  Play → BUFFERING, audio within ≤ 3 s, exactly one new `load` line.
- **D14 Listening A/B and RTF ratios.** In the debug voice test, speak an EN and a TR prose sentence at 5, 4 and 3
  steps. Record RTF (expect 4 steps ≈ 0.73–0.83 and 3 steps ≈ 0.59–0.66 of the 5-step value) and note what you
  hear (3 steps: hiss or grain).
  If the 4-step ratio is above 0.85 on the device, report it: REDUCED would then buy too little.
- **D15 Release checks.** `./gradlew :app:assembleRelease`, then
  `aapt2 dump permissions app/build/outputs/apk/release/app-release.apk` (no `INTERNET`, no `ACCESS_NETWORK_STATE`)
  and `zipalign -c -P 16 -v 4 app/build/outputs/apk/release/app-release.apk`. Also confirm that the release build
  still synthesizes (R8 keep rules are untouched).

### 4.3 Done when

All §4.1 tests pass; `:core:test :app:testDebugUnitTest :app:assembleDebug :app:lintDebug :app:assembleRelease`
pass; §3.4 invariants are checked; and every D-step is reported as passed or as NEEDS-DEVICE with its command.

---

## 6. Revisions after on-device verification

1. **SEVERE no longer lowers steps by default.** A/B listening in the debug voice test (EN and TR) found 4 steps
   already audible: hiss, grain, echo on numbers and dates, and "p.m." clipped to "p". In `PREFER_QUALITY`, sustained
   SEVERE only paces; steps drop only through the runway rule (throttling that really makes R > 1) and Auto-Eco
   follows sustained CRITICAL. `ADAPTIVE` is unchanged.
2. **A manual switch to Quality starts clean.** Observed: after Auto-Eco, tapping back to Quality loaded the engine
   but kept `level=ECO` (3 steps, "Quality ↓") behind a doubled `recovery=240s` per step, for up to ~12 min. Now
   `PlaybackEngine` calls `governor.onUserChoseQuality()` before the restart (§3.3).
3. **"Charging" is EXTRA_PLUGGED, not EXTRA_STATUS.** Observed: `dumpsys battery unplug` + `set level 15`, then
   "Save battery" on → no `level` line. `dumpsys battery unplug` only clears the plug sources; EXTRA_STATUS kept the
   charger's CHARGING/FULL, which `DeviceSignals` read as charging, so the low-battery row never held. A cable pulled
   from a full phone can show the same. `DeviceSignals.onPower(plugged)` now decides.
4. **Log `cause=` was null on escalations.** The level was published before `cause` was set; a collector running on
   the same thread (Main.immediate) logged the old cause. The level is now published last.

## Appendix A: benchmark (x86, sherpa-onnx 2.0.3 Python wheel)

Model `sherpa-onnx-supertonic-3-tts-int8-2026-05-11` (vector_estimator 78 MB, text_encoder 36 MB, vocoder 26 MB,
duration_predictor 3.7 MB). `GenerationConfig(sid=0, speed=1.05, num_steps=N, extra={lang, seed=42})`, one warm-up
call, median of 3. Untrimmed audio, so short-cue RTF here is lower than in the app, which trims silence.

RTF (synthesis wall time / audio):

| text | threads | 2 | 3 | 4 | 5 | 8 | 10 | audio s |
|---|---|---|---|---|---|---|---|---|
| EN prose | 1 | 0.109 | 0.130 | 0.168 | 0.219 | 0.273 | 0.381 | 14.45 |
| EN prose | 2 | 0.054 | 0.069 | 0.088 | 0.116 | 0.177 | 0.246 | 14.45 |
| EN mid | 1 | 0.095 | 0.130 | 0.164 | 0.212 | 0.297 | 0.374 | 5.34 |
| EN mid | 2 | 0.061 | 0.086 | 0.108 | 0.130 | 0.224 | 0.333 | 5.34 |
| EN cue "Who's there?" | 2 | 0.132 | 0.179 | 0.231 | 0.280 | 0.403 | 0.471 | 1.33 |
| EN "HAMLET." | 2 | 0.130 | 0.203 | 0.254 | 0.326 | 0.496 | 0.579 | 1.32 |
| TR prose | 1 | 0.096 | 0.161 | 0.178 | 0.200 | 0.304 | 0.431 | 13.42 |
| TR prose | 2 | 0.068 | 0.080 | 0.098 | 0.135 | 0.215 | 0.225 | 13.42 |
| TR cue | 2 | 0.120 | 0.164 | 0.234 | 0.236 | 0.397 | 0.484 | 1.50 |

Linear fit `t = a + b·steps`: per-step share of the 5-step time is 80–100 % on prose (the vector estimator dominates;
the vocoder and encoders are small). Thread scaling `t1/t2` at 5 steps: 1.89 (EN prose), 1.64 (EN mid), 1.48 (TR prose),
1.0–1.4 (cues).

Fidelity proxy, 2 threads, against the 10-step output with the same seed (same duration, same initial noise). Mean
absolute log-mel (80 bands) distance, and the share of energy above 5 kHz:

| text | 3 steps | 4 steps | 5 steps | 8 steps | HF@3 | HF@4 | HF@5 | HF@10 |
|---|---|---|---|---|---|---|---|---|
| EN prose | 12.6 dB | 8.2 | 5.8 | 3.0 | −12.9 dB | −14.6 | −19.2 | −20.6 |
| EN mid | 12.3 | 9.9 | 6.1 | 3.3 | −12.0 | −15.9 | −23.7 | −20.3 |
| TR prose | 10.1 | 7.4 | 4.9 | 2.1 | −12.1 | −13.4 | −19.6 | −20.5 |

## Appendix B: rejected or deferred (do not implement)

Changing `numThreads` at runtime; lowering the watermarks under heat; ADPF hint sessions; a "phone cooled, tap to
return to Quality" hint; showing pacing in the UI; per-device calibration of the step ratios; removing the unused
`PlaybackEngine.meanRtf` / `SynthesisPipeline.meanRtf` (out of scope).
