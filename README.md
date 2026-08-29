# Uncanny

Sleep assistant that helps you wake up smoothly. It listens to your breathing through the
phone's microphone, estimates your sleep stage, shifts the alarm within a window so it fires
while you are in light sleep, and picks the alarm sound based on what your next day looks like.

## Demo

The Android alarm list: adding an alarm, editing its time, the alarm firing and being dismissed.

![Alarm demo](./docs/demo/alarm-demo.webp)

[Full recording with sound](./docs/demo/alarm-demo.mp4) (2 min, download to play).

- [PLAN.md](./PLAN.md) — architecture, platform strategy, milestones, risks.
- [EXECUTION.md](./EXECUTION.md) — the ordered work, step by step, with acceptance criteria.
- [docs/adr/](./docs/adr/) — decision records.

## Privacy invariant

Audio is analysed on-device into per-30-second feature vectors (breathing rate, variability,
snore and disturbance flags, movement energy). **Raw audio is never persisted or uploaded.**
Everything that follows in this repo is expected to hold that line.

## Layout

```
core/      portable C++17 signal core — no OS dependencies, shared by Android and iOS
android/   Android app (Kotlin, Compose), talks to core over JNI
research/   Python sandbox for offline DSP work and algorithm validation
docs/adr/  architecture decision records
```

The algorithms live in `core/` only. Both platforms call the same code, and
`core/tests/golden/` pins its numeric output so Android and iOS cannot silently diverge.

## Build

### Shared core (host)

```bash
cd core
cmake -B build -DCMAKE_BUILD_TYPE=Debug
cmake --build build -j
ctest --test-dir build --output-on-failure
```

### Android app

Requires JDK 17, the Android SDK (platform 35, build-tools 35.0.0) and NDK 27. Point Gradle at
the SDK with `ANDROID_HOME` or a `local.properties` containing `sdk.dir=/path/to/sdk`.

```bash
./gradlew :android:app:assembleDebug   # builds core for all ABIs via CMake + NDK
./gradlew :android:app:testDebugUnitTest
./gradlew ktlintCheck
```

Installing the debug build should show the app name and the version string reported by the
native core — that round trip is the JNI bridge working.

### Research sandbox

```bash
cd research
python3 -m venv .venv && source .venv/bin/activate
pip install -e ".[dev]"
pytest
```
