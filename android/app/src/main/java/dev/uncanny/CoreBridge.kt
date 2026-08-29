package dev.uncanny

/**
 * Single entry point from Kotlin into the shared C++ core. All signal
 * processing crosses the JNI boundary here so the native surface stays small
 * and auditable.
 */
object CoreBridge {
    init {
        System.loadLibrary("uncanny_jni")
    }

    fun coreVersion(): String = nativeCoreVersion()

    private external fun nativeCoreVersion(): String
}
