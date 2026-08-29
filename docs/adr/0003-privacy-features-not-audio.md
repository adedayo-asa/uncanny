# 0003 — Store features, never audio

Status: accepted
Date: 2026-08-29

## Context

The app must listen to a microphone in the user's bedroom all night. That is the most invasive
permission an app can ask for, and it is asking for it while the user is unconscious. Adoption
depends on the promise being both true and obviously true.

## Decision

Raw audio never leaves the process that captured it and is never written to disk. The audio
buffer is consumed by `core/AudioFeatureExtractor` and reduced to a per-30-second
`EpochFeatures` record (breathing rate and confidence, variability, envelope entropy, snore and
disturbance flags, ambient SPL, movement energy). Only those records are persisted, in an
encrypted local database, and only those records are ever eligible to sync.

A debug/opt-in mode may retain short clips locally for the user to inspect and delete. It is
off by default, visible when on, and never enabled in a release build path by default.

## Consequences

- Some algorithms become harder: no revisiting last night's audio to test a new idea against a
  user's real night. Research uses consented, explicitly collected recordings in `research/`
  instead (see `research/DATA.md`).
- Crash reports, logs and analytics must be audited for audio-derived detail, not just for
  audio itself (step E7.3).
- The user-facing privacy copy can be specific and verifiable rather than reassuring and vague,
  which is the point.
