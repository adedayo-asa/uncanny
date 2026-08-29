package dev.uncanny.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class MicPermissionTest {
    @Test
    fun coldInstallExplainsBeforePrompting() {
        assertEquals(
            MicPermissionStep.EXPLAIN,
            micPermissionStep(granted = false, requestedBefore = false, shouldShowRationale = false),
        )
    }

    @Test
    fun firstDenialCanBeExplainedAgain() {
        assertEquals(
            MicPermissionStep.EXPLAIN,
            micPermissionStep(granted = false, requestedBefore = true, shouldShowRationale = true),
        )
    }

    @Test
    fun permanentDenialSendsUserToSettingsRatherThanADeadEnd() {
        assertEquals(
            MicPermissionStep.BLOCKED,
            micPermissionStep(granted = false, requestedBefore = true, shouldShowRationale = false),
        )
    }

    @Test
    fun grantWins() {
        assertEquals(
            MicPermissionStep.GRANTED,
            micPermissionStep(granted = true, requestedBefore = true, shouldShowRationale = false),
        )
    }
}
