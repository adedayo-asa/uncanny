package dev.uncanny

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Guards the shape of the JNI surface without loading the native library,
 * which is unavailable on the JVM test runtime.
 */
class CoreBridgeContractTest {
    @Test
    fun declaresNativeCoreVersion() {
        assertNative("nativeCoreVersion")
    }

    @Test
    fun declaresTheStreamingExtractorSurface() {
        assertNative("nativeFeatureCount")
        assertNative("nativeCreateExtractor")
        assertNative("nativeDestroyExtractor", Long::class.java)
        assertNative("nativeResetExtractor", Long::class.java)
        assertNative(
            "nativePush",
            Long::class.java,
            ShortArray::class.java,
            Int::class.java,
            Int::class.java,
            DoubleArray::class.java,
        )
    }

    private fun assertNative(
        name: String,
        vararg parameters: Class<*>,
    ) {
        val method = CoreBridge::class.java.getDeclaredMethod(name, *parameters)
        assertTrue(name, java.lang.reflect.Modifier.isNative(method.modifiers))
    }
}
