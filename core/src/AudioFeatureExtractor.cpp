#include "uncanny/AudioFeatureExtractor.h"

#include <algorithm>
#include <cmath>

namespace uncanny {
namespace {

constexpr double kEpsilon = 1e-12;
constexpr double kPi = 3.14159265358979323846;

// Median of `count` values. Copies into a fixed scratch buffer so the caller's
// data is untouched and nothing is allocated.
double median(const double* values, std::size_t count) noexcept {
  constexpr std::size_t kScratch = static_cast<std::size_t>(dsp::kEpochEnvelopeSamples);
  if (count == 0 || count > kScratch) {
    return 0.0;
  }
  double scratch[kScratch];
  std::copy(values, values + count, scratch);

  const std::size_t middle = count / 2;
  std::nth_element(scratch, scratch + middle, scratch + count);
  const double upper = scratch[middle];
  if (count % 2 == 1) {
    return upper;
  }
  // Even count: numpy averages the two central order statistics.
  const double lower = *std::max_element(scratch, scratch + middle);
  return 0.5 * (lower + upper);
}

int lagFromRate(double rate_bpm) noexcept {
  return static_cast<int>(std::lround(60.0 / rate_bpm * dsp::kEnvelopeRateHz));
}

}  // namespace

void detrend(double* values, std::size_t count) noexcept {
  if (count == 0) {
    return;
  }
  if (count < 2) {
    values[0] = 0.0;
    return;
  }

  const double n = static_cast<double>(count);
  double sum_x = 0.0;
  double sum_y = 0.0;
  double sum_xx = 0.0;
  double sum_xy = 0.0;
  for (std::size_t i = 0; i < count; ++i) {
    const double x = static_cast<double>(i);
    sum_x += x;
    sum_y += values[i];
    sum_xx += x * x;
    sum_xy += x * values[i];
  }

  const double denominator = n * sum_xx - sum_x * sum_x;
  const double slope = denominator == 0.0 ? 0.0 : (n * sum_xy - sum_x * sum_y) / denominator;
  const double intercept = (sum_y - slope * sum_x) / n;
  for (std::size_t i = 0; i < count; ++i) {
    values[i] -= slope * static_cast<double>(i) + intercept;
  }
}

double envelopeEntropy(const double* envelope, std::size_t count) noexcept {
  if (count < 4) {
    return 1.0;
  }

  double mean = 0.0;
  for (std::size_t i = 0; i < count; ++i) {
    mean += envelope[i];
  }
  mean /= static_cast<double>(count);

  // Power spectrum via a direct DFT: 300 samples once per epoch is cheap, and
  // it avoids pulling an FFT dependency into the audio path.
  const std::size_t bins = count / 2 + 1;
  double spectrum[static_cast<std::size_t>(dsp::kEpochEnvelopeSamples) / 2 + 1] = {};
  double total = 0.0;
  for (std::size_t k = 0; k < bins; ++k) {
    double real = 0.0;
    double imaginary = 0.0;
    const double omega = -2.0 * kPi * static_cast<double>(k) / static_cast<double>(count);
    for (std::size_t i = 0; i < count; ++i) {
      const double centred = envelope[i] - mean;
      const double angle = omega * static_cast<double>(i);
      real += centred * std::cos(angle);
      imaginary += centred * std::sin(angle);
    }
    spectrum[k] = real * real + imaginary * imaginary;
    total += spectrum[k];
  }

  if (total <= 0.0) {
    return 1.0;
  }

  if (bins < 2) {
    return 1.0;
  }
  // Normalise by the total bin count, not the non-zero count: a bin landing
  // exactly on zero must not change the divisor, or the value would differ
  // between FFT implementations.
  double entropy = 0.0;
  for (std::size_t k = 0; k < bins; ++k) {
    const double p = spectrum[k] / total;
    if (p > 0.0) {
      entropy -= p * std::log(p);
    }
  }
  return entropy / std::log(static_cast<double>(bins));
}

RateEstimate estimateRate(const double* envelope, std::size_t count) noexcept {
  RateEstimate estimate;
  const int min_lag = lagFromRate(dsp::kMaxRateBpm);
  const int max_lag = lagFromRate(dsp::kMinRateBpm);
  if (count == 0 || static_cast<int>(count) <= max_lag + 1) {
    return estimate;
  }

  double mean = 0.0;
  for (std::size_t i = 0; i < count; ++i) {
    mean += envelope[i];
  }
  mean /= static_cast<double>(count);

  constexpr std::size_t kCapacity = static_cast<std::size_t>(dsp::kEpochEnvelopeSamples);
  if (count > kCapacity) {
    return estimate;
  }
  double acf[kCapacity] = {};
  for (std::size_t lag = 0; lag < count; ++lag) {
    double sum = 0.0;
    for (std::size_t i = 0; i + lag < count; ++i) {
      sum += (envelope[i] - mean) * (envelope[i + lag] - mean);
    }
    acf[lag] = sum;
  }
  if (acf[0] <= 0.0) {
    return estimate;
  }
  const double energy = acf[0];
  for (std::size_t lag = 0; lag < count; ++lag) {
    acf[lag] /= energy;
  }

  int peak = min_lag;
  for (int lag = min_lag; lag <= max_lag; ++lag) {
    if (acf[lag] > acf[peak]) {
      peak = lag;
    }
  }

  // Sub-sample peak location: one lag step is ~0.5 bpm at 14 bpm, so the
  // interpolation is worth it.
  double lag = static_cast<double>(peak);
  if (peak > 0 && peak + 1 < static_cast<int>(count)) {
    const double previous = acf[peak - 1];
    const double here = acf[peak];
    const double next = acf[peak + 1];
    const double denominator = previous - 2.0 * here + next;
    if (denominator != 0.0) {
      lag = static_cast<double>(peak) + 0.5 * (previous - next) / denominator;
    }
  }

  const double baseline = median(acf + min_lag, static_cast<std::size_t>(max_lag - min_lag + 1));
  const double prominence = (acf[peak] - baseline) / (1.0 - baseline + 1e-9);
  estimate.confidence = std::clamp(prominence, 0.0, 1.0);

  const double rate_bpm = 60.0 * dsp::kEnvelopeRateHz / lag;
  estimate.rate_bpm = std::clamp(rate_bpm, dsp::kMinRateBpm, dsp::kMaxRateBpm);

  // Breath-to-breath variability: locate the loudest sample in each nominal
  // cycle and measure how irregular the resulting intervals are.
  const std::size_t step = static_cast<std::size_t>(std::lround(lag));
  if (lag <= 1.0 || static_cast<double>(count) < 3.0 * lag || step == 0) {
    return estimate;
  }

  double interval_sum = 0.0;
  double interval_sum_squares = 0.0;
  std::size_t intervals = 0;
  std::size_t previous_peak = 0;
  bool have_previous = false;
  for (std::size_t start = 0; start + step < count; start += step) {
    std::size_t local = start;
    for (std::size_t i = start; i < start + step; ++i) {
      if (envelope[i] > envelope[local]) {
        local = i;
      }
    }
    if (have_previous) {
      const double interval = static_cast<double>(local) - static_cast<double>(previous_peak);
      interval_sum += interval;
      interval_sum_squares += interval * interval;
      ++intervals;
    }
    previous_peak = local;
    have_previous = true;
  }

  if (intervals < 2) {
    return estimate;
  }
  const double mean_interval = interval_sum / static_cast<double>(intervals);
  if (mean_interval <= 0.0) {
    return estimate;
  }
  const double variance = std::max(
      0.0, interval_sum_squares / static_cast<double>(intervals) - mean_interval * mean_interval);
  estimate.variability = std::sqrt(variance) / mean_interval;
  return estimate;
}

AudioFeatureExtractor::AudioFeatureExtractor() noexcept {
  breath_.configure(dsp::kBreathBand, dsp::kBreathBandSections);
  snore_.configure(dsp::kSnoreBand, dsp::kSnoreBandSections);
  disturbance_.configure(dsp::kDisturbanceBand, dsp::kDisturbanceBandSections);
  reset();
}

void AudioFeatureExtractor::reset() noexcept {
  breath_.reset();
  snore_.reset();
  disturbance_.reset();
  envelope_count_ = 0;
  disturbance_sum_ = 0.0;
  breath_sum_ = 0.0;
  epoch_samples_ = 0;
  sum_squares_ = 0.0;
  peak_abs_ = 0.0;
  frame_sum_squares_ = 0.0;
  frame_samples_ = 0;
  loudness_sum_ = 0.0;
  loudness_sum_squares_ = 0.0;
  loudness_count_ = 0;
}

std::size_t AudioFeatureExtractor::samplesUntilEpoch() const noexcept {
  return static_cast<std::size_t>(dsp::kEpochSamples) - epoch_samples_;
}

bool AudioFeatureExtractor::push(const float* samples, std::size_t count,
                                 EpochFeatures& out) noexcept {
  if (samples == nullptr) {
    return false;
  }

  bool completed = false;
  for (std::size_t i = 0; i < count; ++i) {
    const double x = static_cast<double>(samples[i]);

    sum_squares_ += x * x;
    peak_abs_ = std::max(peak_abs_, std::fabs(x));

    // 100 ms loudness frames, the movement-energy input.
    frame_sum_squares_ += x * x;
    if (++frame_samples_ == static_cast<std::size_t>(dsp::kSampleRateHz) / 10u) {
      const double loudness = std::sqrt(frame_sum_squares_ / static_cast<double>(frame_samples_));
      loudness_sum_ += loudness;
      loudness_sum_squares_ += loudness * loudness;
      ++loudness_count_;
      frame_sum_squares_ = 0.0;
      frame_samples_ = 0;
    }

    double breath_value = 0.0;
    double snore_value = 0.0;
    double disturbance_value = 0.0;
    const bool keep = breath_.process(x, breath_value);
    snore_.process(x, snore_value);
    disturbance_.process(x, disturbance_value);
    if (keep && envelope_count_ < kEnvelopeCapacity) {
      breath_envelope_[envelope_count_] = breath_value;
      snore_envelope_[envelope_count_] = snore_value;
      breath_sum_ += breath_value;
      disturbance_sum_ += disturbance_value;
      ++envelope_count_;
    }

    if (++epoch_samples_ >= static_cast<std::size_t>(dsp::kEpochSamples)) {
      finishEpoch(out);
      completed = true;
    }
  }
  return completed;
}

void AudioFeatureExtractor::finishEpoch(EpochFeatures& out) noexcept {
  const double n = static_cast<double>(epoch_samples_);
  const double rms = n > 0.0 ? std::sqrt(sum_squares_ / n) : 0.0;

  out = EpochFeatures{};
  out.ambient_dbfs = 20.0 * std::log10(rms + kEpsilon);

  if (loudness_count_ >= 2) {
    const double mean = loudness_sum_ / static_cast<double>(loudness_count_);
    if (mean > 0.0) {
      const double variance =
          std::max(0.0, loudness_sum_squares_ / static_cast<double>(loudness_count_) - mean * mean);
      out.movement_energy = std::sqrt(variance) / mean;
    }
  }

  const std::size_t envelope_count = envelope_count_;
  detrend(breath_envelope_, envelope_count);

  const RateEstimate estimate = estimateRate(breath_envelope_, envelope_count);
  out.rate_bpm = estimate.rate_bpm;
  out.confidence = estimate.confidence;
  out.variability = estimate.variability;
  out.envelope_entropy = envelopeEntropy(breath_envelope_, envelope_count);

  // Snoring: low-band bursts above the epoch's own floor, phase-locked to the
  // loud half of the breath cycle. Bursts without that lock are a passing truck.
  if (envelope_count >= 4) {
    const double floor = median(snore_envelope_, envelope_count);
    if (floor > 0.0) {
      const double breath_median = median(breath_envelope_, envelope_count);
      std::size_t bursts = 0;
      std::size_t locked = 0;
      for (std::size_t i = 0; i < envelope_count; ++i) {
        if (snore_envelope_[i] > dsp::kSnoreBurstRatioThreshold * floor) {
          ++bursts;
          if (breath_envelope_[i] > breath_median) {
            ++locked;
          }
        }
      }
      if (bursts > 0 && static_cast<double>(locked) >= 0.5 * static_cast<double>(bursts)) {
        out.snore_density = static_cast<double>(bursts) / static_cast<double>(envelope_count);
      }
    }
  }
  out.snore = out.snore_density >= dsp::kSnoreDensityThreshold;

  if (rms > 0.0 && envelope_count > 0) {
    const double breath_mean = breath_sum_ / static_cast<double>(envelope_count) + kEpsilon;
    const double disturbance_mean = disturbance_sum_ / static_cast<double>(envelope_count);
    const double ratio = disturbance_mean / breath_mean;
    const double crest_db = 20.0 * std::log10(peak_abs_ / rms + kEpsilon);
    out.disturbance =
        ratio > dsp::kDisturbanceRatioThreshold || crest_db > dsp::kDisturbanceCrestThresholdDb;
  }

  reset();
}

}  // namespace uncanny
