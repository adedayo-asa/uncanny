#include "uncanny/BandEnvelope.h"

#include <algorithm>
#include <cmath>

namespace uncanny {

void BiquadCascade::configure(const dsp::Biquad* sections, std::size_t count) noexcept {
  sections_ = sections;
  count_ = std::min(count, kMaxSections);
  reset();
}

void BiquadCascade::reset() noexcept {
  for (std::size_t i = 0; i < kMaxSections; ++i) {
    z1_[i] = 0.0;
    z2_[i] = 0.0;
  }
}

double BiquadCascade::process(double x) noexcept {
  for (std::size_t i = 0; i < count_; ++i) {
    const dsp::Biquad& s = sections_[i];
    const double y = s.b0 * x + z1_[i];
    z1_[i] = s.b1 * x - s.a1 * y + z2_[i];
    z2_[i] = s.b2 * x - s.a2 * y;
    x = y;
  }
  return x;
}

void BandEnvelope::configure(const dsp::Biquad* sections, std::size_t count) noexcept {
  band_.configure(sections, count);
  smoothing_.configure(dsp::kSmoothing, dsp::kSmoothingSections);
  phase_ = 0;
}

void BandEnvelope::reset() noexcept {
  band_.reset();
  smoothing_.reset();
  phase_ = 0;
}

bool BandEnvelope::process(double x, double& value) noexcept {
  const double smoothed = smoothing_.process(std::fabs(band_.process(x)));
  // Decimation keeps every kEnvelopeDecimation-th sample starting at the first,
  // matching numpy's `[::decimation]`.
  const bool keep = phase_ == 0;
  if (keep) {
    value = smoothed;
  }
  if (++phase_ >= dsp::kEnvelopeDecimation) {
    phase_ = 0;
  }
  return keep;
}

}  // namespace uncanny
