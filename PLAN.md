# Uncanny — Build Plan

Sleep assistant that wakes you smoothly: it listens to your breathing through the phone's
microphone, infers sleep stages, adapts the alarm time to your body, and selects the alarm
sound based on what your next day looks like.

The repo is currently empty (README only), so this plan starts from zero.

---

## 1. Product definition

### Core loop
1. **Evening**: user taps "Start sleep". App reads tomorrow's calendar + a hard "must be up by"
   time, picks a target wake window, and starts passive sensing.
2. **Night**: microphone + accelerometer run on-device. Breathing rate, breathing regularity,
   movement, snoring, and ambient noise are extracted continuously into a per-30-second
   "epoch" feature vector. No raw audio is stored.
3. **Morning**: within the wake window, the app fires when the sleep-stage estimator says the
   user is in light sleep (or at the hard deadline, whichever comes first), with a sound and
   ramp profile chosen for the day ahead.
4. **After**: a 30-second morning check-in ("how do you feel? 1–5") plus objective signals
   (snooze count, time-to-dismiss) feed the personalization model.

### Three differentiating features (map directly to the request)
| Feature | What it means concretely |
| --- | --- |
| Alarm adapts to body measurements | Wake time shifts within a window using sleep-stage estimate, sleep debt, resting HR / HRV (wearable if present), and recent chronotype drift. |
| Breathing analysed through sound | On-device audio → band-limited envelope → respiratory rate + variability + apnea/snore events → sleep stage classifier. |
| Sound selected by tomorrow's schedule | Calendar-derived "day intensity" score maps to an alarm sound + volume ramp + backup escalation policy. |

### Explicit non-goals for v1
Medical/diagnostic claims, multi-person bed separation, cloud audio processing, smart-home
integrations, watchOS / Wear OS companion apps.

---

## 2. Signal pipeline (the hard part)

### 2.1 Audio front-end (on-device, always)
- Capture at 16 kHz mono, process in 30 s epochs with 50 % overlap.
- **Breathing extraction**: bandpass 100–1000 Hz → Hilbert/RMS envelope at 10 Hz → detrend →
  autocorrelation + peak picking to estimate respiratory rate (typ. 8–20 breaths/min).
  Confidence = autocorrelation peak prominence; low-confidence epochs are masked, not guessed.
- **Event detection**: snore (low-frequency periodic bursts synced to breathing), cough,
  speech, ambient disturbance (traffic, partner movement). A small CNN on log-mel patches is
  the target; a spectral-heuristic baseline ships first so the app works before any model
  exists.
- **Privacy invariant**: raw audio never leaves the process. Default is features-only
  persistence; a debug/opt-in mode may keep short clips locally for the user to review and
  delete. Feature vectors are what sync.

### 2.2 Sleep-stage estimation
Per-epoch features: respiratory rate, respiratory variability, envelope entropy, snore
density, movement energy (accelerometer), ambient SPL, plus time-since-sleep-onset.
- **Stage 1 (rules)**: classify Wake / Light / Deep-ish using respiratory variability +
  movement thresholds, smoothed with a hysteresis filter. Good enough for "don't wake during a
  quiet, regular-breathing stretch".
- **Stage 2 (model)**: HMM or small temporal CNN over the epoch sequence, trained on public
  PSG-adjacent datasets, then personalized per user.
- Output the app actually consumes: `p(light_or_wake)` per epoch + a 10-minute forecast, so
  the alarm scheduler can act early rather than react.

### 2.3 Wake-time decision
Inside the window `[earliest, must_be_up_by]`:
```
score(t) = w1 * p_light(t)
          - w2 * sleep_debt_penalty(t)      # don't cut a short night even shorter
          - w3 * cycle_cut_penalty(t)       # avoid firing mid-deep-cycle
          - w4 * earliness(t)               # all else equal, sleep longer
fire at argmax over the next lookahead, else hard-fire at must_be_up_by
```
Weights start hand-tuned and are later fit per user against the morning check-in score.
Deadline firing is a guarantee, not a heuristic — it must be an OS-level scheduled alarm that
survives the app being killed.

### 2.4 Sound selection from schedule
- Pull tomorrow's events (first meeting time, commute needed?, event density, keywords like
  "flight", "interview", "gym", travel time from location).
- Derive `day_intensity ∈ [0,1]` and `urgency` (how hard is the deadline).
- Map to a **wake profile**: sound family (nature / tonal / rhythmic / voice briefing), start
  volume, ramp duration (2–15 min), escalation policy, and haptics.
  Example: low intensity + soft deadline → 12-minute birdsong ramp starting at 5 % volume;
  6 a.m. flight → 3-minute rising tonal alarm, aggressive escalation, no smart-window slack.
- Selection is explainable in-app ("chose *Slow Tide* because your first meeting is at 11:00")
  and always overridable; overrides are training data.

---

## 3. Platform decision: Android **and** iOS, Android first

I initially assumed iOS-first. Checking the current platform capabilities reversed that:
Android is the stronger platform for this specific app, and building both is worth it.

### Alarm firing — the capability the whole app rests on

**Android.** `AlarmManager.setAlarmClock()` with the `USE_EXACT_ALARM` permission, which is a
*normal* permission **granted at install** for alarm-clock apps
([docs](https://developer.android.com/about/versions/14/changes/schedule-exact-alarms)) and
exempt from Doze. Android 17 hardened background audio but **explicitly waives** the
foreground-service requirement for apps holding the exact-alarm permission that play
`USAGE_ALARM` streams
([docs](https://developer.android.com/about/versions/17/changes/bg-audio)) — the OS carves out
exactly this app class. The alarm can also be cancelled and re-armed freely from the running
service, which is precisely what an adaptive wake window needs.

**iOS.** `AlarmKit` (iOS/iPadOS 26+) is the first sanctioned real-alarm API for third-party
apps: it breaks through Silent mode, Focus and Do Not Disturb, which local notifications never
could. But it carries two gates: **iOS 26 or newer only**, and an **Apple-approved
entitlement** (request at `developer.apple.com/contact/request/alarmkit`) without which
authorization fails at runtime. Pre-26 devices fall back to local notifications, which cannot
guarantee a wake-up.

### Overnight microphone capture — a wash
Both platforms support it, and both require the session to start from a visible UI, which the
"Start sleep" tap satisfies:
- Android: `microphone` foreground service (`FOREGROUND_SERVICE_MICROPHONE` + `RECORD_AUDIO`);
  cannot be started from the background — fine, the user taps to begin.
- iOS: Audio background mode with the `playAndRecord` category.

### Verdict
**Build both, Android first.** Android is not a "port it later" afterthought — it is where the
core feature works without needing anyone's approval, so it goes first and de-risks the
product. iOS is still worth it for reach and for AlarmKit's genuinely better UX, but it has an
approval dependency that can block launch, so the entitlement request goes in on day one.

### Architecture that makes two platforms cheap
The expensive, risky work (DSP + staging) is platform-independent, so it is written **once** in
portable C++ and wrapped twice. Only UI and OS plumbing are duplicated.

```
core/  (portable C++17, no OS deps, unit-tested on CI)
 ├── AudioFeatureExtractor   bandpass → envelope → respiratory rate, snore/event features
 ├── StageEstimator          rules v1 → embedded model v2
 └── WakeScorer              wake-time scoring + wake-profile selection
     ↑ same code, same tests, identical numeric output on both platforms

android/  (Kotlin, JNI → core)          ios/  (Swift, Obj-C++ → core)
 ├── SleepForegroundService  mic FGS     ├── SleepSessionManager  audio bg mode
 ├── AlarmScheduler setAlarmClock        ├── AlarmScheduler AlarmKit (+ notif fallback)
 ├── ScheduleAdvisor Calendar Provider   ├── ScheduleAdvisor EventKit
 ├── SoundEngine USAGE_ALARM ramp        ├── SoundEngine AVAudioEngine ramp
 └── Room + SQLCipher store              └── SQLite + SQLCipher store

backend/ (thin, optional for v1)
 ├── API (Python/FastAPI)   auth, encrypted feature sync, model distribution
 ├── Model training         training pipeline on consented data
 └── Postgres               features only, never audio
```
ML models ship in a single portable format (TFLite/LiteRT — NNAPI-accelerated on Android, fine
on iOS) rather than maintaining a Core ML model and a TFLite model. The backend exists for
backup/sync and shipping improved models — never for inference; the app works fully offline.

**Cost of the second platform**: roughly +2–3 sessions (one UI layer, one OS-plumbing layer),
not double, because `core/` is shared. The genuine extra cost is Android fragmentation: mic
gain variance and OEM battery managers that kill background services — see §6.

---

## 4. Milestones

| # | Milestone | Output | Est. |
| --- | --- | --- | --- |
| 0 | Repo scaffold: `core/` C++ lib + CMake + unit tests, Android app shell, CI (build/test/lint all targets), ADRs, Python DSP sandbox. **File the AlarmKit entitlement request now.** | green CI | 1 session |
| 1 | Offline DSP prototype in Python: respiratory rate from real sleep-audio recordings, accuracy vs. reference | notebook + validated algorithm params | 1–2 sessions |
| 2 | Port feature extractor to `core/` C++, parity-tested against the Python reference via golden vectors in CI | shared, tested DSP core | 1 session |
| 3 | Android overnight capture: mic foreground service, 8 h session survives screen lock, battery ≤ 8 %/night, features to Room | "record a night" build | 1–2 sessions |
| 4 | Rules-based stage estimator in `core/` + smart-window alarm via `setAlarmClock`, guaranteed deadline fire | first genuinely usable alarm | 1 session |
| 5 | ScheduleAdvisor + SoundEngine: calendar → wake profile → ramped `USAGE_ALARM` audio, with explanation UI | the "picks your sound" feature | 1 session |
| 6 | Morning report + check-in: hypnogram, breathing chart, snore timeline, feedback capture | retention loop | 1 session |
| 7 | Personalization: fit scoring weights per user from feedback; TFLite stage model if data allows | adaptive alarm | 1–2 sessions |
| 8 | **iOS app**: SwiftUI layer + Obj-C++ bridge to `core/`, audio background mode capture, AlarmKit alarms with notification fallback, EventKit | feature-parity iOS build | 2–3 sessions |
| 9 | Hardening: privacy review, encrypted sync, Play + TestFlight beta, dogfooding | beta | 1 session + wall-clock beta time |

Sequential engineering total ≈ 12–16 sessions for both platforms. Two things dominate the real
calendar and cannot be compressed by adding effort:
1. **Nights of data** — milestones 1, 4 and 7 each need multiple real nights to validate.
2. **The AlarmKit entitlement** — apply during milestone 0; iOS cannot ship without it and the
   review is out of our hands.

---

## 5. Validation

- **Algorithm**: respiratory rate MAE vs. a reference (chest belt or manual annotation) target
  < 2 breaths/min on clean epochs; report coverage (% epochs above confidence threshold).
- **Stage estimator**: accuracy on held-out nights against a wearable/PSG proxy; the metric
  that matters is *light-sleep detection recall inside the wake window*, not overall accuracy.
- **Cross-platform**: `core/` golden-vector tests must produce bit-comparable features on both
  platforms, so a night recorded on Android and one on iOS are directly comparable.
- **Product**: wake-quality check-in score and snooze rate, smart window vs. fixed alarm,
  A/B'd within-subject across alternating nights.
- **Reliability, non-negotiable**: the alarm must fire. Test app-killed, low-battery,
  airplane-mode, DND/Focus, silent-switch, and mid-night-reboot cases on both platforms; the
  OS-scheduled deadline alarm is the backstop for every one of them.

---

## 6. Risks

| Risk | Mitigation |
| --- | --- |
| Background mic capture throttled by the OS | Validate at milestone 3 (Android) and 8 (iOS) before building on it; fall back to accelerometer-only sensing + shorter mic duty cycle |
| **AlarmKit entitlement denied or slow** → iOS has no reliable alarm | Apply at milestone 0; Android ships regardless of the outcome. If denied, iOS degrades to a notification alarm and is positioned as a sleep tracker rather than an alarm |
| **iOS 26+ requirement** shrinks the addressable iOS install base | Accept for v1 — AlarmKit is the only sanctioned real-alarm path; pre-26 users get tracking plus a best-effort notification alarm |
| **OEM battery managers** (Xiaomi, Samsung, Oppo) kill the Android service overnight | Detect kills and surface an in-app "exclude from battery optimization" flow; the `setAlarmClock` deadline alarm still fires even if sensing died; test explicitly on the worst offenders |
| Android mic hardware/gain variance across devices | Per-device calibration on the first night; confidence masking rather than absolute thresholds |
| Battery drain kills adoption | Duty-cycled capture, fixed-point DSP, per-night drain tracked as a CI-reported number on both platforms |
| Sound-based staging too noisy (partner, pets, fan) | Confidence masking, disturbance detection, degrade to "wake in window" rather than guess |
| Two platforms dilute focus | `core/` C++ is shared and golden-vector-tested, so algorithm work is never duplicated; iOS is sequenced *after* the algorithms are proven |
| Training labels unavailable | Start rules-based; collect consented data via beta; treat the model as an upgrade, not a dependency |
| Privacy perception ("app records my bedroom") | On-device only, features-not-audio by default, plain-language disclosure, one-tap delete-all |
| Health-claim exposure (apnea/snore detection) | No diagnostic language; "signals", not findings; legal review before any health framing |

---

## 7. Open questions

1. Wearable integration in v1 (Health Connect / HealthKit HR + HRV) or sound-only first?
2. Is a backend in scope for v1, or fully local until beta?
3. Own sound library (licensing/commissioning) vs. generated/procedural audio?
4. Do we ship a "voice briefing" wake sound (reads out the first meeting), which pulls in TTS
   and calendar-content sensitivity?
5. Target user for the beta — general public, or shift workers / parents where the pain is
   sharpest?
6. Minimum Android API level? Going 13+ keeps `USE_EXACT_ALARM` simple; older devices need the
   `SCHEDULE_EXACT_ALARM` user-consent flow instead.
