# Uncanny — Execution Steps

Companion to [PLAN.md](./PLAN.md). PLAN.md is *what and why*; this file is *the ordered work*.

**How to use this file.** Each step is self-contained: it names the files to create, the work to
do, and a **DONE WHEN** condition that must be objectively verifiable before moving on. Work
top to bottom. One step ≈ one commit; one epic ≈ one PR. Never mark a step done without
satisfying its DONE WHEN — and when a step is validated by real sleep data, it stays open until
the nights exist, no matter how finished the code looks.

Conventions used throughout:
- `core/` is portable C++17 with no OS dependencies and is the only place algorithms live.
- Anything derived from audio is a **feature vector**. Raw audio is never persisted or uploaded.
- Every algorithm change must keep the golden-vector tests (step E1.6) passing or explicitly
  regenerate them in the same commit with a note explaining the numeric delta.

Legend: **[A]** Android · **[I]** iOS · **[C]** shared core · **[P]** Python/offline · **[B]** backend

---

## Epic 0 — Foundations (unblocks everything)

**E0.1 — Repo scaffold**
Create the tree: `core/`, `core/tests/`, `android/`, `research/` (Python), `docs/adr/`,
`.github/workflows/`. Add root `README.md` (what/why/how to build), `.gitignore`,
`.editorconfig`, `LICENSE`.
**DONE WHEN** `git clone` + the documented commands build nothing-but-scaffold successfully on
a clean machine.

**E0.2 — `core/` build + test harness**
CMake target `uncanny_core` (static lib) + `uncanny_core_tests` (GoogleTest or Catch2). Add one
trivial passing test to prove the harness.
**DONE WHEN** `cmake -B build && cmake --build build && ctest --test-dir build` passes locally.

**E0.3 — Android app shell**
Gradle project, Kotlin, single-Activity Compose app, min SDK 33 / target latest. Wire the NDK +
CMake `externalNativeBuild` to `core/` and call one trivial `core` function through JNI,
displaying the result on screen.
**DONE WHEN** the app installs on a device/emulator and shows a value that was computed in C++.

**E0.4 — Python research sandbox**
`research/` with `pyproject.toml` (numpy, scipy, librosa, matplotlib, soundfile, pytest,
jupyter). Add `research/README.md` on how to drop in recordings.
**DONE WHEN** `pytest research/` runs green and a notebook can load a WAV and plot its spectrogram.

**E0.5 — CI**
GitHub Actions: (1) `core` build + ctest, (2) Android assembleDebug + unit tests + ktlint/detekt,
(3) Python lint (ruff) + pytest, (4) clang-format/clang-tidy on `core/`. Branch protection on
`main` requiring all four.
**DONE WHEN** all jobs are green on a PR and red when a deliberate lint/test break is pushed.

**E0.6 — File the AlarmKit entitlement request**
Submit at `developer.apple.com/contact/request/alarmkit` with the wake-up-alarm use case.
Record the submission date in `docs/adr/0001-platform-strategy.md`.
**DONE WHEN** the request is submitted and dated in the ADR. *Do this on day one — it gates all
of Epic 8 and the wait is out of our hands.*

**E0.7 — ADRs for the decisions already made**
Write `0001-platform-strategy.md` (Android first, iOS second, why), `0002-shared-cpp-core.md`,
`0003-privacy-features-not-audio.md`.
**DONE WHEN** the three ADRs are merged, each stating decision, context, consequences.

---

## Epic 1 — Feature: breathing analysed through sound

The riskiest feature. Prove it offline in Python before writing a line of production DSP.

**E1.1 — [P] Get ground-truth data**
Collect ≥ 10 nights of sleep audio with a reference respiratory signal (chest belt, or manual
annotation of 30–50 curated 60 s clips). Include hard cases: partner in bed, fan running, open
window, a snoring night.
**DONE WHEN** a documented dataset with per-epoch reference breathing rates exists in
`research/data/` (gitignored; document provenance and consent in `research/DATA.md`).

**E1.2 — [P] Envelope extraction prototype**
Notebook: 16 kHz mono → bandpass 100–1000 Hz → Hilbert/RMS envelope decimated to 10 Hz →
detrend. Plot envelope against the reference belt trace.
**DONE WHEN** breathing is visually obvious in the envelope for clean epochs and the notebook
renders the comparison plot end to end.

**E1.3 — [P] Respiratory rate estimator + confidence**
Autocorrelation over the envelope, restrict lag to 8–20 breaths/min, pick the dominant peak.
Define `confidence` from peak prominence and pick a masking threshold from the data.
**DONE WHEN** MAE < 2 breaths/min against reference on epochs above the confidence threshold,
and the reported coverage (% epochs retained) is written down in the notebook.

**E1.4 — [P] Freeze the parameter set**
Export every constant (filter coefficients, epoch length, hop, thresholds) to
`research/params/v1.json`. Export 20 input/output golden vectors to `core/tests/golden/`.
**DONE WHEN** the JSON + golden vectors are committed and the notebook reads its constants from
the JSON rather than hardcoding them.

**E1.5 — [C] Port the extractor to C++**
`core/AudioFeatureExtractor.{h,cpp}`: streaming API — `push(samples)` → emits an
`EpochFeatures{rate_bpm, confidence, variability, envelope_entropy, ambient_spl, ...}` every
30 s. Fixed-size buffers, no allocation in the audio path, no exceptions.
**DONE WHEN** it compiles for host + Android ABIs and processes a WAV via a small CLI harness.

**E1.6 — [C] Golden-vector parity tests**
Test that C++ output matches `core/tests/golden/` within a documented tolerance.
**DONE WHEN** parity tests pass in CI and fail if a DSP constant is perturbed. *This test is the
contract that keeps Android and iOS numerically identical — never skip or loosen it silently.*

**E1.7 — [C] Snore / disturbance detection (heuristic first)**
Add snore detection (low-band periodic bursts phase-locked to the breathing envelope) and a
disturbance flag (speech/traffic/impulsive noise) as extra fields on `EpochFeatures`.
**DONE WHEN** on the annotated snoring night, snore epochs are detected with ≥ 80 % recall and
the disturbance flag fires on the noisy clips.

**E1.8 — [P/C] Optional ML upgrade**
Only after Epic 3 has produced real nights: train a small log-mel CNN for event classification,
export to TFLite, run it behind the same `EpochFeatures` interface.
**DONE WHEN** it beats the heuristic on a held-out night; otherwise the heuristic stays and this
step is closed as "not worth it" with the numbers recorded.

---

## Epic 2 — Feature: overnight capture that survives the night [A]

**E2.1 — Permissions + onboarding**
Request `RECORD_AUDIO` at runtime; declare `FOREGROUND_SERVICE_MICROPHONE`. Explain in plain
language, before the prompt, that audio is analysed on-device and never stored.
**DONE WHEN** a cold install can grant mic permission through the explanatory flow, and denial
is handled with a non-broken screen.

**E2.2 — `SleepForegroundService`**
Foreground service of type `microphone`, started **only from the visible "Start sleep" tap**
(Android forbids starting a WIU-permission FGS from the background). `AudioRecord` at 16 kHz
mono → ring buffer → JNI into `AudioFeatureExtractor`. Persistent notification with elapsed
time and a Stop action. Partial wake lock.
**DONE WHEN** a tap starts a session that keeps emitting epochs with the screen off.

**E2.3 — Epoch persistence**
Room schema: `sessions`, `epochs` (FK, timestamp, all feature fields), `feedback`. SQLCipher
with the key in the Android Keystore. Batch inserts once per minute.
**DONE WHEN** an 8-hour session yields ~960 epoch rows and the DB file is unreadable without
the key.

**E2.4 — 8-hour endurance run**
Run a real full night on a physical device. Measure battery delta, epoch gaps, and whether the
service survived.
**DONE WHEN** an 8 h session completes with zero gaps > 60 s and ≤ 8 % battery drain, on at
least two different devices. *If this fails, stop and fix it — every later feature assumes it.*

**E2.5 — Service-death resilience**
Detect an unclean previous shutdown on next launch and mark the session as truncated. Add the
"exclude from battery optimization" flow (`ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`), shown
only when a kill has actually been observed.
**DONE WHEN** force-stopping mid-session produces a session marked truncated rather than
corrupt data, and the alarm from Epic 3 still fires afterwards.

**E2.6 — Movement sensing**
Low-rate accelerometer sampling in the same service; per-epoch movement energy into
`EpochFeatures`.
**DONE WHEN** deliberate movement during a test session is visible as movement-energy spikes on
the matching epochs.

---

## Epic 3 — Feature: alarm that adapts to your body [A]

**E3.1 — Guaranteed deadline alarm FIRST**
Declare `USE_EXACT_ALARM`. On session start, immediately arm `AlarmManager.setAlarmClock()` at
`must_be_up_by`. `BroadcastReceiver` → full-screen alarm Activity + `USAGE_ALARM` audio.
**DONE WHEN** the alarm fires at the exact deadline with the app force-stopped, in Doze, in DND,
and after a mid-night reboot (re-arm on `BOOT_COMPLETED`). *Build this before any smart logic —
it is the safety net the whole product rests on.*

**E3.2 — [C] Rules-based stage estimator**
`core/StageEstimator`: Wake / Light / Deep from respiratory variability + movement + snore
density, with hysteresis smoothing. Outputs `p_light` per epoch plus a 10-minute forecast.
**DONE WHEN** unit tests cover synthetic epoch sequences, and on a real recorded night the
hypnogram is plausible (sleep onset, cycles ~90 min, no second-to-second flapping).

**E3.3 — [C] `WakeScorer`**
Implement the §2.3 scoring function over the window `[earliest, must_be_up_by]`; weights
injected as config, not hardcoded.
**DONE WHEN** unit tests prove: fires in light sleep when available, never fires before
`earliest`, always returns the deadline when no good moment exists.

**E3.4 — Smart-window firing [A]**
Each epoch, ask `WakeScorer`; when it says fire, trigger the alarm early and cancel the
deadline alarm. The deadline alarm stays armed until the moment the early alarm actually fires.
**DONE WHEN** on a test night the alarm fires inside the window at a light-sleep epoch, and
there is exactly one alarm — never a double-fire, never a silent night.

**E3.5 — Sleep-debt and chronotype inputs**
Compute rolling 7-night sleep debt and typical onset time from history; feed both into the
scorer so a short night biases later and a chronotype drift shifts the window.
**DONE WHEN** unit tests show a high-debt history moves the chosen wake time later, and the
values are visible in a debug screen.

**E3.6 — Optional wearable vitals**
Health Connect read of resting HR + HRV (permission optional, feature degrades cleanly).
**DONE WHEN** with permission granted, HR/HRV appear as scorer inputs; with it denied, the app
behaves exactly as before.

---

## Epic 4 — Feature: alarm sound picked from tomorrow's schedule [A]

**E4.1 — Calendar read**
Calendar Provider query for tomorrow's events (optional permission). Extract first-event time,
event count, all-day flags, locations, keywords.
**DONE WHEN** a debug screen lists tomorrow's events, and the app works normally when the
permission is denied.

**E4.2 — [C] `ScheduleAdvisor` scoring**
Pure function: events + must-be-up-by → `day_intensity ∈ [0,1]` + `urgency`. Keyword weights
("flight", "interview", "exam", "gym") in config, not code.
**DONE WHEN** table-driven unit tests cover an empty day, a packed day, a 6 a.m. flight, and a
weekend lie-in, each producing the expected bucket.

**E4.3 — [C] Wake-profile mapping**
`(day_intensity, urgency)` → `WakeProfile{sound_id, start_volume, ramp_seconds,
escalation_policy, haptics, allow_smart_slack}`.
**DONE WHEN** unit tests pin each input bucket to a profile, and high-urgency days always yield
`allow_smart_slack = false`.

**E4.4 — Sound library**
5–8 licensed/original sounds across families (nature, tonal, rhythmic), loopable and normalized,
in `android/app/src/main/res/raw/`. Record licensing in `docs/SOUNDS.md`.
**DONE WHEN** every sound is licence-cleared, loops without a click, and is loudness-matched.

**E4.5 — `SoundEngine` with ramp + escalation**
`USAGE_ALARM` stream, volume ramp from `start_volume` over `ramp_seconds`, escalation on
non-dismissal (louder → add haptics → switch to a harsher sound), snooze handling.
**DONE WHEN** a manual test shows a 12-minute gentle ramp for a soft day and a 3-minute
aggressive ramp for a flight morning, both audible with the phone on silent.

**E4.6 — Explanation + override UI**
Evening screen showing the chosen sound, ramp and wake window with a one-sentence reason ("your
first meeting is at 11:00"). Manual override, persisted as a labelled preference.
**DONE WHEN** the reason string is accurate for three different calendar setups, and an override
survives app restart and is stored as training data.

---

## Epic 5 — Feature: morning report + feedback loop [A]

**E5.1 — Morning check-in**
On dismissal, a single question ("how do you feel? 1–5") plus captured snooze count and
time-to-dismiss, written to `feedback`.
**DONE WHEN** dismissing an alarm always produces exactly one feedback row, skippable in one tap.

**E5.2 — Night report screen**
Hypnogram, breathing-rate chart, snore timeline, disturbance markers, actual vs. planned wake
time.
**DONE WHEN** a real recorded night renders all five without jank on a mid-range device.

**E5.3 — History + trends**
Sleep duration, onset time, and wake-quality score over 7/30 days.
**DONE WHEN** the trend view is correct across a month of seeded data, including missing nights.

**E5.4 — Privacy controls**
Delete a single night; delete everything; an explicit screen stating what is stored (features,
never audio) and what leaves the device (nothing, in v1).
**DONE WHEN** delete-all provably empties the DB and the copy matches the actual implementation.

---

## Epic 6 — Feature: personalization

**E6.1 — Feedback dataset export**
Local export of `(night features, chosen wake time, wake-quality score)` tuples.
**DONE WHEN** ≥ 20 of the developer's own nights are exportable and analysable in `research/`.

**E6.2 — [P] Fit the scorer weights**
Offline fit of `WakeScorer` weights per user against wake-quality; keep the model interpretable.
**DONE WHEN** fitted weights beat default weights on held-out nights, or the null result is
recorded and defaults stay.

**E6.3 — [C] On-device weight adaptation**
Apply the fitting procedure on-device after each night, bounded so weights cannot drift into
absurd regions, with a reset control.
**DONE WHEN** weights update after each night, stay inside bounds under adversarial seeded data,
and reset works.

**E6.4 — [P/C] Stage-model upgrade**
Train the temporal model from §2.2 on accumulated consented nights; ship as TFLite behind the
`StageEstimator` interface, with the rules version as fallback.
**DONE WHEN** light-sleep recall inside the wake window improves on held-out nights; otherwise
close the step and keep the rules.

---

## Epic 7 — Beta hardening [A]

**E7.1 — Reliability matrix**
Test the alarm under: app killed, Doze, DND, silent, low battery, battery-saver, airplane mode,
mid-night reboot, storage full, permission revoked mid-session — on ≥ 3 devices including one
aggressive-OEM device (Xiaomi/Samsung/Oppo).
**DONE WHEN** every cell passes or has a documented, user-visible mitigation.

**E7.2 — Battery + thermal budget**
Per-night drain measured and asserted in a repeatable harness; no thermal throttling.
**DONE WHEN** drain ≤ 8 %/night on all test devices and the number is tracked over time.

**E7.3 — Privacy + security review**
Confirm no raw audio persists anywhere (including crash dumps and logs), DB encryption is on,
no analytics carry audio-derived detail beyond aggregate metrics.
**DONE WHEN** a written review is merged in `docs/PRIVACY_REVIEW.md` with each claim traced to code.

**E7.4 — Play Store internal testing**
Signing, store listing, data-safety form (declare mic use and on-device processing honestly).
**DONE WHEN** an internal-testing build is installable from Play by a tester.

**E7.5 — Two-week dogfood**
Use it nightly. Log every failure and surprise.
**DONE WHEN** 14 consecutive nights with zero missed alarms and a written list of the top 5
annoyances. *No launch decision before this.*

---

## Epic 8 — iOS [I] (gated on E0.6 approval; algorithms already proven)

**E8.1 — Xcode project + `core/` bridge**
iOS 26 deployment target, SwiftUI app, `core/` compiled via Obj-C++ wrapper.
**DONE WHEN** a Swift call returns a value computed by the same `core` C++ used on Android.

**E8.2 — Golden-vector parity on iOS**
Run the E1.6 vectors through the iOS build in a unit test on CI.
**DONE WHEN** iOS output matches the goldens within the same tolerance as Android.

**E8.3 — Overnight capture**
Audio background mode + `playAndRecord`, mic permission, session started from the visible tap,
CoreMotion movement, SQLite/SQLCipher store.
**DONE WHEN** an 8 h session completes with the screen locked, ≤ 8 % drain, no epoch gaps > 60 s.

**E8.4 — AlarmKit alarms**
`NSAlarmKitUsageDescription`, authorization flow, deadline alarm + adaptive early alarm, Live
Activity presentation, custom alarm sounds. Notification-based fallback with honest in-app
messaging when authorization or the entitlement is unavailable.
**DONE WHEN** the alarm fires through Silent mode, Focus and DND, and the unauthorized path
degrades without pretending to be a reliable alarm.

**E8.5 — EventKit + parity features**
`ScheduleAdvisor` on EventKit, HealthKit HR/HRV, sound engine ramp via `AVAudioEngine`, report
and feedback screens.
**DONE WHEN** the Epic 4 and 5 test cases pass identically on iOS.

**E8.6 — TestFlight beta**
**DONE WHEN** external testers are running a build that passes the E7.1 matrix (iOS variants).

---

## Ordering summary

```
E0 ─┬─> E1 (research → core DSP) ──> E2 (capture) ──> E3 (alarm) ──> E4 (sound) ──> E5 (report)
    │                                                                                    │
    └─> E0.6 AlarmKit request ......................... (waiting) ..........             ↓
                                                                          E6 (personalize)
                                                                                    ↓
                                                                          E7 (Android beta)
                                                                                    ↓
                                                                          E8 (iOS, if approved)
```
Hard rules: **E3.1 (guaranteed deadline alarm) ships before any smart wake logic**;
**E2.4 (8 h endurance) gates everything downstream of capture**; **E1.6 golden vectors must stay
green** or Android and iOS silently diverge.
