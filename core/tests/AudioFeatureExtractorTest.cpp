// Behaviour of the streaming extractor itself: epoch boundaries, chunk-size
// independence, and the feature semantics that downstream stages rely on.

#include <gtest/gtest.h>

#include <cmath>
#include <vector>

#include "uncanny/AudioFeatureExtractor.h"

namespace {

constexpr double kPi = 3.14159265358979323846;

// Breath-like audio: band-limited carrier amplitude-modulated at `rate_bpm`.
std::vector<float> breathing(double rate_bpm, double duration_s, double level = 0.05) {
  const std::size_t n = static_cast<std::size_t>(duration_s * uncanny::dsp::kSampleRateHz);
  std::vector<float> audio(n);
  for (std::size_t i = 0; i < n; ++i) {
    const double t = static_cast<double>(i) / uncanny::dsp::kSampleRateHz;
    const double cycle = 0.5 * (1.0 - std::cos(2.0 * kPi * rate_bpm / 60.0 * t));
    const double envelope = cycle * cycle;
    const double carrier = std::sin(2.0 * kPi * 300.0 * t) + 0.5 * std::sin(2.0 * kPi * 700.0 * t);
    audio[i] = static_cast<float>(level * envelope * carrier);
  }
  return audio;
}

uncanny::EpochFeatures extractOne(const std::vector<float>& audio, std::size_t chunk = 1024) {
  uncanny::AudioFeatureExtractor extractor;
  uncanny::EpochFeatures features;
  bool emitted = false;
  for (std::size_t i = 0; i < audio.size(); i += chunk) {
    const std::size_t count = std::min(chunk, audio.size() - i);
    if (extractor.push(&audio[i], count, features)) {
      emitted = true;
      break;
    }
  }
  EXPECT_TRUE(emitted);
  return features;
}

}  // namespace

TEST(AudioFeatureExtractor, EmitsOncePerEpoch) {
  const std::vector<float> audio = breathing(14.0, 3.0 * uncanny::dsp::kEpochSeconds);
  uncanny::AudioFeatureExtractor extractor;
  uncanny::EpochFeatures features;

  int epochs = 0;
  for (std::size_t i = 0; i < audio.size(); i += 512) {
    const std::size_t count = std::min<std::size_t>(512, audio.size() - i);
    if (extractor.push(&audio[i], count, features)) {
      ++epochs;
    }
  }
  EXPECT_EQ(epochs, 3);
}

TEST(AudioFeatureExtractor, PartialEpochEmitsNothing) {
  const std::vector<float> audio = breathing(14.0, uncanny::dsp::kEpochSeconds - 1.0);
  uncanny::AudioFeatureExtractor extractor;
  uncanny::EpochFeatures features;
  for (std::size_t i = 0; i < audio.size(); i += 4096) {
    const std::size_t count = std::min<std::size_t>(4096, audio.size() - i);
    EXPECT_FALSE(extractor.push(&audio[i], count, features));
  }
  EXPECT_EQ(extractor.samplesUntilEpoch(), static_cast<std::size_t>(uncanny::dsp::kSampleRateHz));
}

TEST(AudioFeatureExtractor, ChunkSizeDoesNotChangeFeatures) {
  const std::vector<float> audio = breathing(15.0, uncanny::dsp::kEpochSeconds);
  const uncanny::EpochFeatures a = extractOne(audio, 1);
  const uncanny::EpochFeatures b = extractOne(audio, 4096);
  EXPECT_DOUBLE_EQ(a.rate_bpm, b.rate_bpm);
  EXPECT_DOUBLE_EQ(a.confidence, b.confidence);
  EXPECT_DOUBLE_EQ(a.ambient_dbfs, b.ambient_dbfs);
  EXPECT_DOUBLE_EQ(a.snore_density, b.snore_density);
}

TEST(AudioFeatureExtractor, RecoversBreathingRate) {
  for (const double rate_bpm : {10.0, 12.0, 14.0, 16.0, 18.0}) {
    const uncanny::EpochFeatures features =
        extractOne(breathing(rate_bpm, uncanny::dsp::kEpochSeconds));
    EXPECT_GE(features.confidence, uncanny::dsp::kConfidenceThreshold) << rate_bpm;
    EXPECT_NEAR(features.rate_bpm, rate_bpm, 1.0) << rate_bpm;
  }
}

TEST(AudioFeatureExtractor, RateIsClampedToThePhysiologicalWindow) {
  for (const double rate_bpm : {5.0, 30.0}) {
    const uncanny::EpochFeatures features =
        extractOne(breathing(rate_bpm, uncanny::dsp::kEpochSeconds));
    EXPECT_GE(features.rate_bpm, uncanny::dsp::kMinRateBpm);
    EXPECT_LE(features.rate_bpm, uncanny::dsp::kMaxRateBpm);
  }
}

TEST(AudioFeatureExtractor, SilenceIsNotTrusted) {
  const std::vector<float> silence(static_cast<std::size_t>(uncanny::dsp::kEpochSamples), 0.0F);
  const uncanny::EpochFeatures features = extractOne(silence);
  EXPECT_DOUBLE_EQ(features.confidence, 0.0);
  EXPECT_DOUBLE_EQ(features.snore_density, 0.0);
  EXPECT_FALSE(features.snore);
  EXPECT_FALSE(features.disturbance);
  EXPECT_LT(features.ambient_dbfs, -100.0);
}

TEST(AudioFeatureExtractor, LouderAudioRaisesAmbientLevel) {
  const uncanny::EpochFeatures quiet =
      extractOne(breathing(14.0, uncanny::dsp::kEpochSeconds, 0.01));
  const uncanny::EpochFeatures loud = extractOne(breathing(14.0, uncanny::dsp::kEpochSeconds, 0.2));
  EXPECT_GT(loud.ambient_dbfs, quiet.ambient_dbfs);
}

TEST(AudioFeatureExtractor, ResetDiscardsPartialEpoch) {
  const std::vector<float> audio = breathing(14.0, uncanny::dsp::kEpochSeconds);
  uncanny::AudioFeatureExtractor extractor;
  uncanny::EpochFeatures features;
  extractor.push(audio.data(), audio.size() / 2, features);
  extractor.reset();
  EXPECT_EQ(extractor.samplesUntilEpoch(), static_cast<std::size_t>(uncanny::dsp::kEpochSamples));
  EXPECT_FALSE(extractor.push(audio.data(), audio.size() / 2, features));
}

TEST(AudioFeatureExtractor, NullSamplesAreIgnored) {
  uncanny::AudioFeatureExtractor extractor;
  uncanny::EpochFeatures features;
  EXPECT_FALSE(extractor.push(nullptr, 128, features));
  EXPECT_EQ(extractor.samplesUntilEpoch(), static_cast<std::size_t>(uncanny::dsp::kEpochSamples));
}

TEST(AudioFeatureExtractor, ImpulsiveNoiseIsFlaggedAsDisturbance) {
  std::vector<float> audio = breathing(14.0, uncanny::dsp::kEpochSeconds);
  // A single loud click: broadband and brief, so the crest factor catches it.
  const std::size_t at = audio.size() / 2;
  for (std::size_t i = 0; i < 200; ++i) {
    audio[at + i] = (i % 2 == 0) ? 0.95F : -0.95F;
  }
  EXPECT_TRUE(extractOne(audio).disturbance);
  EXPECT_FALSE(extractOne(breathing(14.0, uncanny::dsp::kEpochSeconds)).disturbance);
}

TEST(EnvelopeEntropy, PeriodicEnvelopeScoresLowerThanNoise) {
  std::vector<double> periodic(static_cast<std::size_t>(uncanny::dsp::kEpochEnvelopeSamples));
  std::vector<double> noisy(periodic.size());
  unsigned int state = 12345U;
  for (std::size_t i = 0; i < periodic.size(); ++i) {
    periodic[i] =
        std::sin(2.0 * kPi * 0.2 * static_cast<double>(i) / uncanny::dsp::kEnvelopeRateHz);
    state = state * 1103515245U + 12345U;
    noisy[i] = static_cast<double>((state >> 16U) % 2000U) / 1000.0 - 1.0;
  }
  EXPECT_LT(uncanny::envelopeEntropy(periodic.data(), periodic.size()),
            uncanny::envelopeEntropy(noisy.data(), noisy.size()));
}

TEST(Detrend, RemovesLinearRamp) {
  std::vector<double> ramp(100);
  for (std::size_t i = 0; i < ramp.size(); ++i) {
    ramp[i] = 3.0 + 0.5 * static_cast<double>(i);
  }
  uncanny::detrend(ramp.data(), ramp.size());
  for (const double value : ramp) {
    EXPECT_NEAR(value, 0.0, 1e-9);
  }
}
