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
        val method = CoreBridge::class.java.getDeclaredMethod("nativeCoreVersion")
        assertTrue(java.lang.reflect.Modifier.isNative(method.modifiers))
    }
}
