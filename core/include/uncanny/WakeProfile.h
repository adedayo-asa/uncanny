#pragma once

namespace uncanny {

enum class SoundFamily {
  kNature,
  kTonal,
  kRhythmic,
};

enum class Escalation {
  // Ramp only; never gets harsh.
  kGentle,
  // Ramp, then haptics.
  kStandard,
  // Ramp fast, haptics immediately, switch to a harsher sound on snooze.
  kAggressive,
};

// Everything the Android/iOS sound engine needs, and nothing about how it
// plays it.
struct WakeProfile {
  SoundFamily family = SoundFamily::kNature;
  // Identifier resolved by the platform against its sound library (E4.4).
  const char* sound_id = "slow_tide";
  // Fraction of alarm-stream volume the ramp starts at.
  double start_volume = 0.05;
  int ramp_seconds = 720;
  Escalation escalation = Escalation::kGentle;
  bool haptics = false;
  // False means the wake scorer may not fire early at all: the deadline is the
  // alarm. Always false for a high-urgency morning.
  bool allow_smart_slack = true;
};

// (day_intensity, urgency) -> profile. Buckets rather than a continuum, so the
// choice is explainable to the user in one sentence and pinned by tests.
WakeProfile wakeProfileFor(double day_intensity, double urgency) noexcept;

}  // namespace uncanny
