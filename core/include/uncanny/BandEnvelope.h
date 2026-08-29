#pragma once

#include <cstddef>

#include "uncanny/DspConstants.h"

namespace uncanny {

// Cascade of second-order sections in transposed direct form II --- the same
// recurrence scipy's `sosfilt` uses, so coefficients designed offline transfer
// unchanged and the C++ output matches the Python reference.
class BiquadCascade {
 public:
  void configure(const dsp::Biquad* sections, std::size_t count) noexcept;
  void reset() noexcept;
  double process(double x) noexcept;

 private:
  static constexpr std::size_t kMaxSections = 4;
  const dsp::Biquad* sections_ = nullptr;
  std::size_t count_ = 0;
  double z1_[kMaxSections] = {};
  double z2_[kMaxSections] = {};
};

// bandpass -> rectify -> smooth -> decimate to dsp::kEnvelopeRateHz, streaming
// one sample at a time with no allocation.
class BandEnvelope {
 public:
  void configure(const dsp::Biquad* sections, std::size_t count) noexcept;
  void reset() noexcept;

  // Returns true and sets `value` on the samples that survive decimation.
  bool process(double x, double& value) noexcept;

 private:
  BiquadCascade band_;
  BiquadCascade smoothing_;
  int phase_ = 0;
};

}  // namespace uncanny
