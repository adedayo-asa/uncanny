#include "uncanny/StageEstimator.h"

#include <algorithm>
#include <cmath>

namespace uncanny {
namespace {

double clamp01(double value) noexcept {
  return std::min(1.0, std::max(0.0, value));
}

// Map `value` onto [0, 1] across [low, high], flat outside.
double ramp(double value, double low, double high) noexcept {
  if (high <= low) {
    return value >= high ? 1.0 : 0.0;
  }
  return clamp01((value - low) / (high - low));
}

// A disturbed epoch is not evidence of deep sleep, whatever the breathing says.
constexpr double kDisturbanceFloor = 0.8;
// Snoring is shallow sleep, but it is quiet and regular, so it must not be
// allowed to read as deep.
constexpr double kSnoreFloor = 0.5;
// Above and below these the evidence is unambiguous enough to override dwell.
constexpr double kWakeCertain = 0.85;
constexpr double kDeepCertain = 0.15;
constexpr double kWakeStage = 0.8;
// Floor for an epoch whose breathing could not be read: unreadable is not the
// same as deep, so it must stay above StageConfig::enter_deep.
constexpr double kUnknownFloor = 0.4;
// Least-squares slope needs a few points before it means anything.
constexpr std::size_t kMinForecastSamples = 4;

}  // namespace

StageEstimator::StageEstimator() noexcept : StageEstimator(StageConfig{}) {}

StageEstimator::StageEstimator(const StageConfig& config) noexcept : config_(config) {}

void StageEstimator::reset() noexcept {
  stage_ = SleepStage::kWake;
  p_light_ = 1.0;
  has_estimate_ = false;
  epochs_in_stage_ = 0;
  epoch_count_ = 0;
  quiet_run_ = 0;
  onset_epoch_ = -1;
  history_count_ = 0;
  history_next_ = 0;
}

double StageEstimator::epochEvidence(const EpochFeatures& features,
                                     double motion_energy) const noexcept {
  const double acoustic = ramp(features.movement_energy, 0.0, config_.movement_wake);
  const double movement = motion_energy >= 0.0
                              ? std::max(acoustic, ramp(motion_energy, 0.0, config_.motion_wake))
                              : acoustic;

  double evidence;
  if (features.confidence >= dsp::kConfidenceThreshold) {
    const double irregular =
        ramp(features.variability, config_.variability_deep, config_.variability_wake);
    evidence = 0.55 * irregular + 0.45 * movement;
  } else {
    // The rate is untrustworthy, so breathing regularity says nothing. Movement
    // alone decides, floored: an epoch we cannot read is not a licence to call
    // it deep sleep.
    evidence = kUnknownFloor + (1.0 - kUnknownFloor) * movement;
  }

  if (features.snore || features.snore_density >= config_.snore_light) {
    evidence = std::max(evidence, kSnoreFloor);
  }
  if (features.disturbance) {
    evidence = std::max(evidence, kDisturbanceFloor);
  }
  return clamp01(evidence);
}

double StageEstimator::forecast() const noexcept {
  const std::size_t window = std::min<std::size_t>(
      history_count_, static_cast<std::size_t>(std::max(config_.forecast_epochs, 1)));
  if (window < kMinForecastSamples) {
    return p_light_;
  }

  // Least-squares slope of p_light over the window, extrapolated one full
  // window (10 min at the default configuration) ahead.
  const double n = static_cast<double>(window);
  double sum_x = 0.0;
  double sum_y = 0.0;
  double sum_xy = 0.0;
  double sum_xx = 0.0;
  for (std::size_t i = 0; i < window; ++i) {
    const std::size_t slot = (history_next_ + kHistoryCapacity - window + i) % kHistoryCapacity;
    const double x = static_cast<double>(i);
    const double y = history_[slot];
    sum_x += x;
    sum_y += y;
    sum_xy += x * y;
    sum_xx += x * x;
  }
  const double denominator = n * sum_xx - sum_x * sum_x;
  if (std::abs(denominator) < 1e-12) {
    return p_light_;
  }
  const double slope = (n * sum_xy - sum_x * sum_y) / denominator;
  return clamp01(p_light_ + slope * static_cast<double>(config_.forecast_epochs));
}

StageResult StageEstimator::push(const EpochFeatures& features, double motion_energy) noexcept {
  const double evidence = epochEvidence(features, motion_energy);

  if (has_estimate_) {
    p_light_ += config_.smoothing * (evidence - p_light_);
  } else {
    p_light_ = evidence;
    has_estimate_ = true;
  }
  ++epoch_count_;
  ++epochs_in_stage_;

  history_[history_next_] = p_light_;
  history_next_ = (history_next_ + 1) % kHistoryCapacity;
  if (history_count_ < kHistoryCapacity) {
    ++history_count_;
  }

  SleepStage wanted = stage_;
  if (p_light_ >= kWakeStage) {
    wanted = SleepStage::kWake;
  } else if (p_light_ >= config_.enter_light) {
    wanted = SleepStage::kLight;
  } else if (p_light_ <= config_.enter_deep) {
    wanted = SleepStage::kDeep;
  } else if (stage_ == SleepStage::kWake) {
    // Inside the hysteresis band an established stage is held, but there is
    // nothing to hold on to while the initial Wake state is still in place:
    // ambiguous-but-not-awake evidence resolves to Light.
    wanted = SleepStage::kLight;
  }
  // Otherwise, between enter_deep and enter_light nothing changes: that gap is
  // the hysteresis band.

  const bool certain = p_light_ >= kWakeCertain || p_light_ <= kDeepCertain;
  if (wanted != stage_ && (certain || epochs_in_stage_ >= config_.min_dwell_epochs)) {
    stage_ = wanted;
    epochs_in_stage_ = 0;
  }

  if (stage_ == SleepStage::kWake) {
    quiet_run_ = 0;
  } else if (onset_epoch_ < 0) {
    ++quiet_run_;
    if (quiet_run_ >= config_.onset_epochs) {
      onset_epoch_ = epoch_count_ - quiet_run_;
    }
  }

  StageResult result;
  result.stage = stage_;
  result.p_light = p_light_;
  result.p_light_forecast = forecast();
  result.epochs_since_onset = onset_epoch_ < 0 ? -1 : epoch_count_ - onset_epoch_;
  result.warming_up = epoch_count_ < config_.min_dwell_epochs;
  return result;
}

}  // namespace uncanny
