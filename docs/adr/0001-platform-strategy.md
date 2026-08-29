# 0001 — Android first, iOS second

Status: accepted
Date: 2026-08-29

## Context

The product is an alarm. Everything else it does — breathing analysis, sleep staging,
schedule-aware sound selection — is worthless if the alarm does not reliably wake the user. So
the platform question is really: where can a third-party app guarantee a wake-up?

**Android.** `AlarmManager.setAlarmClock()` with `USE_EXACT_ALARM`, a *normal* permission
granted at install time for alarm-clock apps, exempt from Doze. Android 17's background-audio
hardening explicitly waives its restrictions for apps holding the exact-alarm permission that
play `USAGE_ALARM` streams — the platform carves out this app class. The alarm can also be
cancelled and re-armed freely from a running foreground service, which an adaptive wake window
requires. Overnight microphone capture works through a `microphone` foreground service, which
cannot be started from the background — acceptable, since the user taps "Start sleep".

**iOS.** `AlarmKit` (iOS/iPadOS 26+) is the first sanctioned real-alarm API for third-party
apps and breaks through Silent mode, Focus and Do Not Disturb, which local notifications never
could. It carries two gates: iOS 26 or newer, and an Apple-approved entitlement without which
authorization fails at runtime. Overnight capture is fine via the Audio background mode with
the `playAndRecord` category.

## Decision

Ship Android first. Build iOS second, and file the AlarmKit entitlement request on day one so
the review runs in parallel with Android development.

## Consequences

- The riskiest product assumption (a reliable alarm) is validated on the platform that does not
  require anyone's approval.
- iOS delivery depends on an external review we do not control. Android ships regardless of its
  outcome; if the entitlement is denied, iOS degrades to a notification-based alarm and is
  positioned as a sleep tracker rather than an alarm.
- iOS v1 requires iOS 26+, which shrinks the addressable install base. Accepted: AlarmKit is
  the only sanctioned path to an alarm that actually fires.

## AlarmKit entitlement request

Submitted: **not yet — pending, requires an Apple Developer account holder** (step E0.6).
Record the submission date here when filed; Epic 8 is gated on it.
