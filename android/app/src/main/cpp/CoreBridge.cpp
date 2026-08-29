#include <jni.h>

#include <cstdint>
#include <new>
#include <string>

#include "uncanny/AudioFeatureExtractor.h"
#include "uncanny/Version.h"

namespace {

// Layout of the double[] the Kotlin side passes to nativePush. Must match
// EpochFeatures.fromNative in Kotlin.
enum FeatureSlot : jsize {
  kRateBpm = 0,
  kConfidence,
  kVariability,
  kEnvelopeEntropy,
  kAmbientDbfs,
  kMovementEnergy,
  kSnoreDensity,
  kSnore,
  kDisturbance,
  kFeatureCount,
};

// 16-bit PCM converted to the [-1, 1) range the core expects.
constexpr float kPcmScale = 1.0f / 32768.0f;

// Converted in chunks so a long AudioRecord read needs no allocation.
constexpr std::size_t kConvertChunk = 2048;

uncanny::AudioFeatureExtractor* asExtractor(jlong handle) {
  return reinterpret_cast<uncanny::AudioFeatureExtractor*>(handle);
}

}  // namespace

extern "C" {

JNIEXPORT jstring JNICALL Java_dev_uncanny_CoreBridge_nativeCoreVersion(JNIEnv* env,
                                                                        jobject /* thiz */) {
  const std::string version = uncanny::coreVersionString();
  return env->NewStringUTF(version.c_str());
}

JNIEXPORT jint JNICALL Java_dev_uncanny_CoreBridge_nativeFeatureCount(JNIEnv* /* env */,
                                                                      jobject /* thiz */) {
  return static_cast<jint>(kFeatureCount);
}

JNIEXPORT jlong JNICALL Java_dev_uncanny_CoreBridge_nativeCreateExtractor(JNIEnv* /* env */,
                                                                          jobject /* thiz */) {
  auto* extractor = new (std::nothrow) uncanny::AudioFeatureExtractor();
  return reinterpret_cast<jlong>(extractor);
}

JNIEXPORT void JNICALL Java_dev_uncanny_CoreBridge_nativeDestroyExtractor(JNIEnv* /* env */,
                                                                          jobject /* thiz */,
                                                                          jlong handle) {
  delete asExtractor(handle);
}

JNIEXPORT void JNICALL Java_dev_uncanny_CoreBridge_nativeResetExtractor(JNIEnv* /* env */,
                                                                        jobject /* thiz */,
                                                                        jlong handle) {
  if (auto* extractor = asExtractor(handle); extractor != nullptr) {
    extractor->reset();
  }
}

// Returns the number of samples consumed before an epoch completed, or -1 when
// the whole buffer was consumed without completing one. On completion `out`
// holds the epoch's features and the caller must call again with the remaining
// samples.
JNIEXPORT jint JNICALL Java_dev_uncanny_CoreBridge_nativePush(JNIEnv* env, jobject /* thiz */,
                                                              jlong handle, jshortArray samples,
                                                              jint offset, jint count,
                                                              jdoubleArray out) {
  auto* extractor = asExtractor(handle);
  if (extractor == nullptr || samples == nullptr || out == nullptr || count <= 0) {
    return -1;
  }
  if (env->GetArrayLength(out) < kFeatureCount) {
    return -1;
  }

  float converted[kConvertChunk];
  uncanny::EpochFeatures features;
  jint consumed = 0;

  while (consumed < count) {
    const jint chunk =
        (count - consumed) < static_cast<jint>(kConvertChunk) ? (count - consumed) : kConvertChunk;
    jshort pcm[kConvertChunk];
    env->GetShortArrayRegion(samples, offset + consumed, chunk, pcm);
    if (env->ExceptionCheck() == JNI_TRUE) {
      return -1;
    }
    for (jint i = 0; i < chunk; ++i) {
      converted[i] = static_cast<float>(pcm[i]) * kPcmScale;
    }

    // Stop exactly on the epoch boundary so the caller can attribute the
    // remaining samples to the next epoch.
    const std::size_t until = extractor->samplesUntilEpoch();
    const jint to_push = until < static_cast<std::size_t>(chunk) ? static_cast<jint>(until) : chunk;
    const bool completed = extractor->push(converted, static_cast<std::size_t>(to_push), features);
    consumed += to_push;

    if (completed) {
      jdouble values[kFeatureCount];
      values[kRateBpm] = features.rate_bpm;
      values[kConfidence] = features.confidence;
      values[kVariability] = features.variability;
      values[kEnvelopeEntropy] = features.envelope_entropy;
      values[kAmbientDbfs] = features.ambient_dbfs;
      values[kMovementEnergy] = features.movement_energy;
      values[kSnoreDensity] = features.snore_density;
      values[kSnore] = features.snore ? 1.0 : 0.0;
      values[kDisturbance] = features.disturbance ? 1.0 : 0.0;
      env->SetDoubleArrayRegion(out, 0, kFeatureCount, values);
      return consumed;
    }
  }

  return -1;
}

}  // extern "C"
