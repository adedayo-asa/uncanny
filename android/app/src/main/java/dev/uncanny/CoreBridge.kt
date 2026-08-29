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

    /** Number of doubles [nativePush] writes when an epoch completes. */
    fun featureCount(): Int = nativeFeatureCount()

    private external fun nativeCoreVersion(): String

    private external fun nativeFeatureCount(): Int

    // Public rather than internal: Kotlin mangles internal JVM method names,
    // which would no longer match the exported JNI symbols.
    external fun nativeCreateExtractor(): Long

    external fun nativeDestroyExtractor(handle: Long)

    external fun nativeResetExtractor(handle: Long)

    external fun nativePush(
        handle: Long,
        samples: ShortArray,
        offset: Int,
        count: Int,
        out: DoubleArray,
    ): Int
}
