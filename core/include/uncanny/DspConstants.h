// GENERATED FILE -- do not edit.
//
// Produced by research/scripts/export_golden.py from research/params/v1.json.
// Re-run that script after changing the parameter file; a Python test fails if
// this header drifts out of sync with the JSON.
#pragma once

#include <cstddef>

namespace uncanny::dsp {

// One second-order section of a cascaded IIR filter, a0 normalised to 1.
struct Biquad {
  double b0;
  double b1;
  double b2;
  double a1;
  double a2;
};

constexpr int kParamsVersion = 1;
constexpr int kSampleRateHz = 16000;
constexpr double kEnvelopeRateHz = 10;
constexpr int kEnvelopeDecimation = 1600;
constexpr double kEpochSeconds = 30;
constexpr int kEpochSamples = 480000;
constexpr int kEpochEnvelopeSamples = 300;
constexpr double kMinRateBpm = 8;
constexpr double kMaxRateBpm = 20;
constexpr double kConfidenceThreshold = 0.34999999999999998;
constexpr double kSnoreBurstRatioThreshold = 3;
constexpr double kSnoreDensityThreshold = 0.25;
constexpr double kDisturbanceRatioThreshold = 0.065000000000000002;
constexpr double kDisturbanceCrestThresholdDb = 20;

constexpr Biquad kBreathBand[4] = {
    {0.00063902820888775858, 0.0012780564177755172, 0.00063902820888775858, -1.4765539405623134,
     0.55980523850409525},
    {1, 2, 1, -1.6553195671554379, 0.78593946502228873},
    {1, -2, 1, -1.9185676790251471, 0.9207041942086085},
    {1, -2, 1, -1.9731411623179922, 0.97472812156520328},
};
constexpr std::size_t kBreathBandSections = 4;

constexpr Biquad kSnoreBand[4] = {
    {4.3726887978200715e-06, 8.7453775956401429e-06, 4.3726887978200715e-06, -1.8741798459687418,
     0.88110022752984118},
    {1, 2, 1, -1.9295892473593201, 0.94229440659269015},
    {1, -2, 1, -1.9523530278764789, 0.9533761432084501},
    {1, -2, 1, -1.9868736047480346, 0.98745828239777322},
};
constexpr std::size_t kSnoreBandSections = 4;

constexpr Biquad kDisturbanceBand[4] = {
    {0.13620170016531857, 0.27240340033063715, 0.13620170016531857, 0.6726541261450828,
     0.17829571622573043},
    {1, -2, 1, -0.95003783089229055, 0.27621406453735231},
    {1, 2, 1, 1.141291194622879, 0.64237374289637361},
    {1, -2, 1, -1.4064687457582836, 0.70705902753508798},
};
constexpr std::size_t kDisturbanceBandSections = 4;

constexpr Biquad kSmoothing[1] = {
    {3.8542439224980388e-08, 7.7084878449960775e-08, 3.8542439224980388e-08, -1.9994446396469983,
     0.99944479381675522},
};
constexpr std::size_t kSmoothingSections = 1;

}  // namespace uncanny::dsp
