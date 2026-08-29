#include <jni.h>

#include <string>

#include "uncanny/Version.h"

extern "C" JNIEXPORT jstring JNICALL
Java_dev_uncanny_CoreBridge_nativeCoreVersion(JNIEnv* env, jobject /* thiz */) {
  const std::string version = uncanny::coreVersionString();
  return env->NewStringUTF(version.c_str());
}
