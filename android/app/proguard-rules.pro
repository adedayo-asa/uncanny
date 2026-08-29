# Keep JNI entry points reachable from native code.
-keepclasseswithmembernames class * {
    native <methods>;
}
