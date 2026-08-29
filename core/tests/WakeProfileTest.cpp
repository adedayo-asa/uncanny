#include <gtest/gtest.h>

#include <string>

#include "uncanny/WakeProfile.h"

namespace {

using uncanny::Escalation;
using uncanny::SoundFamily;
using uncanny::WakeProfile;
using uncanny::wakeProfileFor;

TEST(WakeProfile, CalmSoftDayGetsALongGentleNatureRamp) {
  const WakeProfile profile = wakeProfileFor(0.1, 0.1);
  EXPECT_EQ(profile.family, SoundFamily::kNature);
  EXPECT_EQ(std::string(profile.sound_id), "slow_tide");
  EXPECT_EQ(profile.ramp_seconds, 720);
  EXPECT_EQ(profile.escalation, Escalation::kGentle);
  EXPECT_FALSE(profile.haptics);
  EXPECT_TRUE(profile.allow_smart_slack);
}

TEST(WakeProfile, ModerateSoftDayStaysGentleButShorter) {
  const WakeProfile profile = wakeProfileFor(0.5, 0.1);
  EXPECT_EQ(profile.family, SoundFamily::kNature);
  EXPECT_EQ(std::string(profile.sound_id), "morning_field");
  EXPECT_EQ(profile.ramp_seconds, 600);
  EXPECT_EQ(profile.escalation, Escalation::kGentle);
}

TEST(WakeProfile, DemandingSoftDayAddsHapticsAndATone) {
  const WakeProfile profile = wakeProfileFor(0.8, 0.1);
  EXPECT_EQ(profile.family, SoundFamily::kTonal);
  EXPECT_EQ(profile.escalation, Escalation::kStandard);
  EXPECT_TRUE(profile.haptics);
  EXPECT_EQ(profile.ramp_seconds, 480);
}

TEST(WakeProfile, FirmUrgencyShortensTheRampAtEveryIntensity) {
  EXPECT_LT(wakeProfileFor(0.1, 0.5).ramp_seconds, wakeProfileFor(0.1, 0.1).ramp_seconds);
  EXPECT_LT(wakeProfileFor(0.5, 0.5).ramp_seconds, wakeProfileFor(0.5, 0.1).ramp_seconds);
  EXPECT_LT(wakeProfileFor(0.8, 0.5).ramp_seconds, wakeProfileFor(0.8, 0.1).ramp_seconds);
}

TEST(WakeProfile, FirmDemandingDayGetsARhythmicAlarm) {
  const WakeProfile profile = wakeProfileFor(0.8, 0.5);
  EXPECT_EQ(profile.family, SoundFamily::kRhythmic);
  EXPECT_EQ(std::string(profile.sound_id), "steady_pulse");
  EXPECT_EQ(profile.ramp_seconds, 300);
  EXPECT_TRUE(profile.allow_smart_slack);
}

TEST(WakeProfile, HardUrgencyAlwaysDisablesSmartSlack) {
  for (double intensity = 0.0; intensity <= 1.0; intensity += 0.1) {
    const WakeProfile profile = wakeProfileFor(intensity, 0.9);
    EXPECT_FALSE(profile.allow_smart_slack) << "intensity=" << intensity;
    EXPECT_EQ(profile.escalation, Escalation::kAggressive);
    EXPECT_EQ(profile.ramp_seconds, 180);
    EXPECT_TRUE(profile.haptics);
    EXPECT_EQ(std::string(profile.sound_id), "rising_signal");
  }
}

TEST(WakeProfile, SmartSlackIsAllowedBelowTheHardUrgencyThreshold) {
  EXPECT_TRUE(wakeProfileFor(0.5, 0.74).allow_smart_slack);
  EXPECT_FALSE(wakeProfileFor(0.5, 0.75).allow_smart_slack);
}

TEST(WakeProfile, StartVolumeRisesWithIntensityAndUrgency) {
  EXPECT_LT(wakeProfileFor(0.1, 0.1).start_volume, wakeProfileFor(0.8, 0.1).start_volume);
  EXPECT_LT(wakeProfileFor(0.8, 0.1).start_volume, wakeProfileFor(0.8, 0.9).start_volume);
}

}  // namespace
