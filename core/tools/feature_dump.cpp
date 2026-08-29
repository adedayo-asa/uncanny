// Host harness: run a mono WAV through the real extractor and print one CSV row
// per 30 s epoch. Used to sanity-check a recording without a phone, and to
// compare against the Python prototype on the same file.
//
//   feature_dump night.wav > night.csv
//
// Accepts 16-bit or 32-bit-float PCM WAV. Anything else is rejected rather than
// silently mis-decoded.

#include <cstdint>
#include <cstdio>
#include <cstring>
#include <string>
#include <vector>

#include "uncanny/AudioFeatureExtractor.h"

namespace {

struct WavData {
  std::vector<float> samples;
  int sample_rate = 0;
  int channels = 0;
};

bool readChunkHeader(std::FILE* file, char id[4], std::uint32_t& size) {
  return std::fread(id, 1, 4, file) == 4 && std::fread(&size, 4, 1, file) == 1;
}

bool loadWav(const char* path, WavData& out, std::string& error) {
  std::FILE* file = std::fopen(path, "rb");
  if (file == nullptr) {
    error = "cannot open file";
    return false;
  }

  char riff[4];
  std::uint32_t riff_size = 0;
  char wave[4];
  if (!readChunkHeader(file, riff, riff_size) || std::fread(wave, 1, 4, file) != 4 ||
      std::memcmp(riff, "RIFF", 4) != 0 || std::memcmp(wave, "WAVE", 4) != 0) {
    error = "not a RIFF/WAVE file";
    std::fclose(file);
    return false;
  }

  int bits_per_sample = 0;
  int format = 0;
  bool have_format = false;

  char id[4];
  std::uint32_t size = 0;
  while (readChunkHeader(file, id, size)) {
    if (std::memcmp(id, "fmt ", 4) == 0) {
      std::uint16_t audio_format = 0;
      std::uint16_t channels = 0;
      std::uint32_t sample_rate = 0;
      std::uint32_t byte_rate = 0;
      std::uint16_t block_align = 0;
      std::uint16_t bits = 0;
      if (std::fread(&audio_format, 2, 1, file) != 1 || std::fread(&channels, 2, 1, file) != 1 ||
          std::fread(&sample_rate, 4, 1, file) != 1 || std::fread(&byte_rate, 4, 1, file) != 1 ||
          std::fread(&block_align, 2, 1, file) != 1 || std::fread(&bits, 2, 1, file) != 1) {
        error = "truncated fmt chunk";
        std::fclose(file);
        return false;
      }
      format = audio_format;
      out.channels = channels;
      out.sample_rate = static_cast<int>(sample_rate);
      bits_per_sample = bits;
      have_format = true;
      if (size > 16) {
        std::fseek(file, static_cast<long>(size - 16), SEEK_CUR);
      }
    } else if (std::memcmp(id, "data", 4) == 0) {
      if (!have_format) {
        error = "data chunk before fmt chunk";
        std::fclose(file);
        return false;
      }
      const int bytes_per_sample = bits_per_sample / 8;
      if (bytes_per_sample <= 0 || out.channels <= 0) {
        error = "unsupported sample layout";
        std::fclose(file);
        return false;
      }
      const std::size_t frames = size / static_cast<std::uint32_t>(bytes_per_sample * out.channels);
      out.samples.resize(frames);

      std::vector<std::uint8_t> frame(static_cast<std::size_t>(bytes_per_sample * out.channels));
      for (std::size_t i = 0; i < frames; ++i) {
        if (std::fread(frame.data(), 1, frame.size(), file) != frame.size()) {
          error = "truncated data chunk";
          std::fclose(file);
          return false;
        }
        // Downmix to mono by averaging channels.
        double sum = 0.0;
        for (int c = 0; c < out.channels; ++c) {
          const std::uint8_t* p = frame.data() + c * bytes_per_sample;
          if (format == 1 && bits_per_sample == 16) {
            std::int16_t value = 0;
            std::memcpy(&value, p, 2);
            sum += static_cast<double>(value) / 32768.0;
          } else if (format == 3 && bits_per_sample == 32) {
            float value = 0.0F;
            std::memcpy(&value, p, 4);
            sum += static_cast<double>(value);
          } else {
            error = "only 16-bit PCM or 32-bit float WAV is supported";
            std::fclose(file);
            return false;
          }
        }
        out.samples[i] = static_cast<float>(sum / out.channels);
      }
    } else {
      std::fseek(file, static_cast<long>(size + (size & 1U)), SEEK_CUR);
    }
  }

  std::fclose(file);
  if (out.samples.empty()) {
    error = "no audio samples found";
    return false;
  }
  return true;
}

}  // namespace

int main(int argc, char** argv) {
  if (argc != 2) {
    std::fprintf(stderr, "usage: feature_dump <mono-16khz.wav>\n");
    return 2;
  }

  WavData wav;
  std::string error;
  if (!loadWav(argv[1], wav, error)) {
    std::fprintf(stderr, "error: %s\n", error.c_str());
    return 1;
  }
  if (wav.sample_rate != uncanny::dsp::kSampleRateHz) {
    std::fprintf(stderr, "error: expected %d Hz, got %d Hz; resample first\n",
                 uncanny::dsp::kSampleRateHz, wav.sample_rate);
    return 1;
  }

  std::printf(
      "epoch,rate_bpm,confidence,variability,envelope_entropy,ambient_dbfs,movement_energy,"
      "snore_density,snore,disturbance\n");

  uncanny::AudioFeatureExtractor extractor;
  uncanny::EpochFeatures features;
  int epoch = 0;
  for (std::size_t i = 0; i < wav.samples.size(); ++i) {
    if (extractor.push(&wav.samples[i], 1, features)) {
      std::printf("%d,%.4f,%.4f,%.4f,%.4f,%.2f,%.4f,%.4f,%d,%d\n", epoch, features.rate_bpm,
                  features.confidence, features.variability, features.envelope_entropy,
                  features.ambient_dbfs, features.movement_energy, features.snore_density,
                  features.snore ? 1 : 0, features.disturbance ? 1 : 0);
      ++epoch;
    }
  }
  if (epoch == 0) {
    std::fprintf(stderr, "warning: recording shorter than one %.0f s epoch\n",
                 uncanny::dsp::kEpochSeconds);
  }
  return 0;
}
