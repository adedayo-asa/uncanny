#pragma once

#include <cstddef>

#include "uncanny/AudioFeatureExtractor.h"

namespace uncanny {

enum class SleepStage {
  kWake,
  kLight,
  kDeep,
};

// Rules-based staging thresholds. Every number is here rather than in the
// implementation so a later per-user fit (Epic 6) can move them without
// touching the algorithm.
struct StageConfig {
  // Breath-to-breath coefficient of variation that reads as fully awake.
  double variability_wake = 0.22;
  // ... and the value below which breathing is metronome-regular.
  double variability_deep = 0.08;
  // Acoustic loudness variability that reads as movement in bed.
  double movement_wake = 0.35;
  // Accelerometer energy, in the same units MovementSensor reports, that
  // saturates the movement evidence. Ignored when motion is unavailable.
  double motion_wake = 0.30;
  // Snore density pulls towards Light: snoring is not deep, quiet sleep.
  double snore_light = 0.25;
  // Weight of the new epoch in the smoothed estimate. Low on purpose: one
  // noisy epoch must not flip the stage.
  double smoothing = 0.3;
  // p_light must cross these to change stage, and the gap between them is the
  // hysteresis band that stops second-to-second flapping.
  double enter_light = 0.55;
  double enter_deep = 0.35;
  // A stage must be held this many epochs (30 s each) before it can change
  // again, unless the evidence is unambiguous.
  int min_dwell_epochs = 4;
  // Consecutive non-wake epochs that mark sleep onset.
  int onset_epochs = 6;
  // Epochs of history the forecast extrapolates over. 20 epochs = 10 min.
  int forecast_epochs = 20;
};

struct StageResult {
  SleepStage stage = SleepStage::kWake;
  // p(light or wake) for this epoch: what the wake scorer consumes.
  double p_light = 1.0;
  // p_light extrapolated 10 minutes ahead, so the alarm can act early rather
  // than react.
  double p_light_forecast = 1.0;
  // Epochs since sleep onset, or -1 while the sleeper is still awake.
  int epochs_since_onset = -1;
  // True while the epoch count is below min_dwell_epochs, i.e. the stage is
  // not yet trustworthy.
  bool warming_up = true;
};

// Sequential Wake / Light / Deep estimator over the epoch stream.
//
// Deliberately not a classifier over a single epoch: the stage only changes
// when smoothed evidence crosses a hysteresis band, because an alarm that
// flaps between stages every 30 s is worse than one that lags.
class StageEstimator {
 public:
  StageEstimator() noexcept;
  explicit StageEstimator(const StageConfig& config) noexcept;

  // Feed one epoch. `motion_energy` is accelerometer movement energy, or a
  // negative value when no accelerometer data exists for the epoch (the
  // estimator then relies on the acoustic movement proxy alone).
  StageResult push(const EpochFeatures& features, double motion_energy) noexcept;

  void reset() noexcept;

  const StageConfig& config() const noexcept {
    return config_;
  }

 private:
  // Instantaneous, unsmoothed evidence that this epoch is light or wake.
  double epochEvidence(const EpochFeatures& features, double motion_energy) const noexcept;
  double forecast() const noexcept;

  static constexpr std::size_t kHistoryCapacity = 64;

  StageConfig config_;
  SleepStage stage_ = SleepStage::kWake;
  double p_light_ = 1.0;
  bool has_estimate_ = false;
  int epochs_in_stage_ = 0;
  int epoch_count_ = 0;
  int quiet_run_ = 0;
  int onset_epoch_ = -1;
  double history_[kHistoryCapacity] = {};
  std::size_t history_count_ = 0;
  std::size_t history_next_ = 0;
};

}  // namespace uncanny
