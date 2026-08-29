#include <gtest/gtest.h>

#include <vector>

#include "uncanny/StageEstimator.h"

namespace {

using uncanny::EpochFeatures;
using uncanny::SleepStage;
using uncanny::StageEstimator;
using uncanny::StageResult;

EpochFeatures deepEpoch() {
  EpochFeatures features;
  features.rate_bpm = 13.0;
  features.confidence = 0.8;
  features.variability = 0.04;
  features.envelope_entropy = 0.3;
  features.ambient_dbfs = -48.0;
  features.movement_energy = 0.02;
  return features;
}

EpochFeatures wakeEpoch() {
  EpochFeatures features;
  features.rate_bpm = 17.0;
  features.confidence = 0.7;
  features.variability = 0.35;
  features.envelope_entropy = 0.8;
  features.ambient_dbfs = -30.0;
  features.movement_energy = 0.6;
  return features;
}

// Motion is optional; -1 is the "no accelerometer sample" contract.
constexpr double kNoMotion = -1.0;

StageResult run(StageEstimator& estimator, const EpochFeatures& features, int epochs,
                double motion = kNoMotion) {
  StageResult result;
  for (int i = 0; i < epochs; ++i) {
    result = estimator.push(features, motion);
  }
  return result;
}

TEST(StageEstimator, StartsAwakeBeforeAnyEvidence) {
  StageEstimator estimator;
  const StageResult first = estimator.push(deepEpoch(), kNoMotion);
  EXPECT_TRUE(first.warming_up);
  EXPECT_EQ(first.epochs_since_onset, -1);
}

TEST(StageEstimator, QuietRegularBreathingSettlesIntoDeep) {
  StageEstimator estimator;
  const StageResult result = run(estimator, deepEpoch(), 12);
  EXPECT_EQ(result.stage, SleepStage::kDeep);
  EXPECT_LT(result.p_light, 0.2);
  EXPECT_FALSE(result.warming_up);
}

TEST(StageEstimator, MovementAndIrregularBreathingReadAsWake) {
  StageEstimator estimator;
  const StageResult result = run(estimator, wakeEpoch(), 12);
  EXPECT_EQ(result.stage, SleepStage::kWake);
  EXPECT_GT(result.p_light, 0.8);
}

TEST(StageEstimator, SleepOnsetIsDetectedAfterTheConfiguredQuietRun) {
  StageEstimator estimator;
  run(estimator, wakeEpoch(), 6);
  const StageResult still_awake = estimator.push(wakeEpoch(), kNoMotion);
  EXPECT_EQ(still_awake.epochs_since_onset, -1);

  const StageResult asleep = run(estimator, deepEpoch(), 20);
  EXPECT_GT(asleep.epochs_since_onset, 0);
}

TEST(StageEstimator, SingleNoisyEpochDoesNotFlipTheStage) {
  StageEstimator estimator;
  ASSERT_EQ(run(estimator, deepEpoch(), 12).stage, SleepStage::kDeep);

  const StageResult after_blip = estimator.push(wakeEpoch(), kNoMotion);
  EXPECT_EQ(after_blip.stage, SleepStage::kDeep);
}

TEST(StageEstimator, SustainedMovementDoesFlipTheStage) {
  StageEstimator estimator;
  ASSERT_EQ(run(estimator, deepEpoch(), 12).stage, SleepStage::kDeep);
  EXPECT_EQ(run(estimator, wakeEpoch(), 12).stage, SleepStage::kWake);
}

TEST(StageEstimator, DisturbanceIsNeverReadAsDeepSleep) {
  StageEstimator estimator;
  EpochFeatures disturbed = deepEpoch();
  disturbed.disturbance = true;
  EXPECT_GT(run(estimator, disturbed, 10).p_light, 0.5);
}

TEST(StageEstimator, SnoringSitsBetweenDeepAndWake) {
  StageEstimator estimator;
  EpochFeatures snoring = deepEpoch();
  snoring.snore = true;
  snoring.snore_density = 0.6;
  const StageResult result = run(estimator, snoring, 12);
  EXPECT_EQ(result.stage, SleepStage::kLight);
  EXPECT_NEAR(result.p_light, 0.5, 0.05);
}

TEST(StageEstimator, AccelerometerMovementRaisesWakeEvidence) {
  StageEstimator quiet;
  StageEstimator moving;
  const StageResult without = run(quiet, deepEpoch(), 10, 0.0);
  const StageResult with = run(moving, deepEpoch(), 10, 0.5);
  EXPECT_GT(with.p_light, without.p_light);
}

TEST(StageEstimator, LowConfidenceEpochsAreNotTreatedAsDeep) {
  StageEstimator estimator;
  EpochFeatures unreadable = deepEpoch();
  unreadable.confidence = 0.05;
  unreadable.variability = 0.0;
  const StageResult result = run(estimator, unreadable, 12);
  EXPECT_GT(result.p_light, 0.2);
  EXPECT_NE(result.stage, SleepStage::kDeep);
}

TEST(StageEstimator, ForecastLeadsARisingTrend) {
  StageEstimator estimator;
  run(estimator, deepEpoch(), 10);
  // Walk from deep towards wake and check the forecast is ahead of the
  // current estimate rather than trailing it.
  EpochFeatures features = deepEpoch();
  StageResult result;
  for (int i = 0; i < 8; ++i) {
    features.variability = 0.05 + 0.03 * i;
    features.movement_energy = 0.02 + 0.05 * i;
    result = estimator.push(features, kNoMotion);
  }
  EXPECT_GT(result.p_light_forecast, result.p_light);
}

TEST(StageEstimator, ForecastIsFlatForASteadyNight) {
  StageEstimator estimator;
  const StageResult result = run(estimator, deepEpoch(), 30);
  EXPECT_NEAR(result.p_light_forecast, result.p_light, 0.05);
}

TEST(StageEstimator, ResetReturnsToTheInitialState) {
  StageEstimator estimator;
  run(estimator, deepEpoch(), 20);
  estimator.reset();
  const StageResult after = estimator.push(deepEpoch(), kNoMotion);
  EXPECT_TRUE(after.warming_up);
  EXPECT_EQ(after.epochs_since_onset, -1);
}

TEST(StageEstimator, ConfigIsRespected) {
  uncanny::StageConfig config;
  config.onset_epochs = 2;
  StageEstimator estimator(config);
  EXPECT_EQ(estimator.config().onset_epochs, 2);
  const StageResult result = run(estimator, deepEpoch(), 4);
  EXPECT_GE(result.epochs_since_onset, 0);
}

}  // namespace
