#include "uncanny/WakeProfile.h"

#include "uncanny/ScheduleAdvisor.h"

namespace uncanny {
namespace {

constexpr double kFirmUrgency = 0.40;
constexpr double kHardUrgency = 0.75;

}  // namespace

WakeProfile wakeProfileFor(double day_intensity, double urgency) noexcept {
  WakeProfile profile;

  // A hard deadline overrides the day's shape entirely: a 06:00 flight gets the
  // same alarm whether the rest of the day is empty or packed, and the smart
  // window is switched off so the deadline alarm is the only one that fires.
  if (urgency >= kHardUrgency) {
    profile.family = SoundFamily::kTonal;
    profile.sound_id = "rising_signal";
    profile.start_volume = 0.25;
    profile.ramp_seconds = 180;
    profile.escalation = Escalation::kAggressive;
    profile.haptics = true;
    profile.allow_smart_slack = false;
    return profile;
  }

  const DayBucket bucket = bucketOf(day_intensity);
  const bool firm = urgency >= kFirmUrgency;

  switch (bucket) {
    case DayBucket::kCalm:
      profile.family = SoundFamily::kNature;
      profile.sound_id = "slow_tide";
      profile.start_volume = firm ? 0.08 : 0.05;
      profile.ramp_seconds = firm ? 600 : 720;
      profile.escalation = firm ? Escalation::kStandard : Escalation::kGentle;
      profile.haptics = firm;
      break;
    case DayBucket::kModerate:
      profile.family = firm ? SoundFamily::kTonal : SoundFamily::kNature;
      profile.sound_id = firm ? "clear_bell" : "morning_field";
      profile.start_volume = firm ? 0.12 : 0.07;
      profile.ramp_seconds = firm ? 420 : 600;
      profile.escalation = firm ? Escalation::kStandard : Escalation::kGentle;
      profile.haptics = firm;
      break;
    case DayBucket::kDemanding:
      profile.family = firm ? SoundFamily::kRhythmic : SoundFamily::kTonal;
      profile.sound_id = firm ? "steady_pulse" : "clear_bell";
      profile.start_volume = firm ? 0.15 : 0.10;
      profile.ramp_seconds = firm ? 300 : 480;
      profile.escalation = Escalation::kStandard;
      profile.haptics = true;
      break;
  }
  profile.allow_smart_slack = true;
  return profile;
}

}  // namespace uncanny
