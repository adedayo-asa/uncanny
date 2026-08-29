#pragma once

#include <cstddef>

#include "uncanny/BandEnvelope.h"
#include "uncanny/DspConstants.h"

namespace uncanny {

// One epoch (30 s) of audio reduced to the only data that leaves the audio
// path. Raw audio is never stored or uploaded; everything downstream --- sleep
// staging, wake scoring, the morning report --- is built from these numbers.
struct EpochFeatures {
  // Respiratory rate in breaths/min, clamped to the physiological window.
  double rate_bpm = 0.0;
  // Peak prominence of the envelope autocorrelation, in [0, 1]. Below
  // dsp::kConfidenceThreshold the rate must be treated as unknown.
  double confidence = 0.0;
  // Coefficient of variation of breath-to-breath intervals.
  double variability = 0.0;
  // Spectral entropy of the envelope in [0, 1]; high means noise-like.
  double envelope_entropy = 1.0;
  // Broadband level of the epoch, dBFS.
  double ambient_dbfs = 0.0;
  // Variability of short-term loudness, a proxy for movement in bed.
  double movement_energy = 0.0;
  // Fraction of the epoch spent in snore-like bursts.
  double snore_density = 0.0;
  bool snore = false;
  // Speech, traffic or impulsive noise: this epoch is not clean breathing.
  bool disturbance = false;
};

struct RateEstimate {
  double rate_bpm = 0.0;
  double confidence = 0.0;
  double variability = 0.0;
};

// Remove mean and linear trend in place, so slow level drift cannot fake a
// breath cycle.
void detrend(double* values, std::size_t count) noexcept;

// Autocorrelation peak in the 8-20 breaths/min lag window of a detrended,
// 10 Hz breathing envelope.
RateEstimate estimateRate(const double* envelope, std::size_t count) noexcept;

// Spectral entropy of the envelope, normalised to [0, 1].
double envelopeEntropy(const double* envelope, std::size_t count) noexcept;

// Streaming feature extractor. Fixed-size buffers, no allocation, no
// exceptions, so it is safe to call from an audio callback.
//
// Each epoch is filtered independently (filter state is reset at every epoch
// boundary), which is what makes the output bit-comparable to the offline
// Python reference in research/.
class AudioFeatureExtractor {
 public:
  AudioFeatureExtractor() noexcept;

  // Feed mono 16 kHz float samples. Returns true and fills `out` once an epoch
  // is complete; `count` may be any size, epochs are tracked internally.
  bool push(const float* samples, std::size_t count, EpochFeatures& out) noexcept;

  // Discard the partial epoch and all filter state.
  void reset() noexcept;

  // Samples still needed to complete the current epoch.
  std::size_t samplesUntilEpoch() const noexcept;

 private:
  void finishEpoch(EpochFeatures& out) noexcept;

  static constexpr std::size_t kEnvelopeCapacity =
      static_cast<std::size_t>(dsp::kEpochEnvelopeSamples);

  BandEnvelope breath_;
  BandEnvelope snore_;
  BandEnvelope disturbance_;

  double breath_envelope_[kEnvelopeCapacity] = {};
  double snore_envelope_[kEnvelopeCapacity] = {};
  std::size_t envelope_count_ = 0;
  double disturbance_sum_ = 0.0;
  double breath_sum_ = 0.0;

  std::size_t epoch_samples_ = 0;
  double sum_squares_ = 0.0;
  double peak_abs_ = 0.0;

  // Short-term loudness, accumulated one 100 ms frame at a time.
  double frame_sum_squares_ = 0.0;
  std::size_t frame_samples_ = 0;
  double loudness_sum_ = 0.0;
  double loudness_sum_squares_ = 0.0;
  std::size_t loudness_count_ = 0;
};

}  // namespace uncanny
