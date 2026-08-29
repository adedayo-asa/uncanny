# 0002 — Shared C++ core for all signal processing

Status: accepted
Date: 2026-08-29

## Context

The expensive and risky work is the signal pipeline: extracting a breathing rate from bedroom
audio, estimating sleep stage from it, and scoring wake moments. None of it is
platform-specific. Implementing it twice — Kotlin and Swift — would mean two sets of numeric
bugs, two tuning efforts, and nights of data that are not comparable across platforms.

## Decision

All algorithms live in `core/`, portable C++17 with no OS dependencies, wrapped by JNI on
Android and Obj-C++ on iOS. Platform code is limited to UI, audio capture, persistence,
calendar access, and alarm scheduling.

`core/tests/golden/` holds input/output vectors exported from the Python research sandbox.
Both platforms run them in CI. Changing a DSP constant without regenerating the goldens fails
the build.

## Consequences

- The second platform costs roughly a UI layer plus an OS-plumbing layer, not a second product.
- Numeric divergence between platforms becomes a test failure rather than a field mystery.
- Cost: an NDK/CMake toolchain in the Android build, a C++ bridge on both sides, and the
  discipline of no allocation and no exceptions in the audio path.
- ML models ship in one portable format (TFLite/LiteRT) rather than a Core ML model plus a
  TFLite model, for the same reason.
