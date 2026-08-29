package dev.uncanny.ui

/** Which microphone-permission screen to show. */
enum class MicPermissionStep {
    /** Plain-language explanation shown before the system prompt. */
    EXPLAIN,

    /**
     * The system will no longer prompt (denied twice, or "don't ask again"),
     * so the only way forward is app settings.
     */
    BLOCKED,

    GRANTED,
}

/**
 * `shouldShowRequestPermissionRationale` is only meaningful after a request:
 * false before the first request and false again once Android has stopped
 * prompting, which is what separates [MicPermissionStep.EXPLAIN] from
 * [MicPermissionStep.BLOCKED].
 */
fun micPermissionStep(
    granted: Boolean,
    requestedBefore: Boolean,
    shouldShowRationale: Boolean,
): MicPermissionStep =
    when {
        granted -> MicPermissionStep.GRANTED
        requestedBefore && !shouldShowRationale -> MicPermissionStep.BLOCKED
        else -> MicPermissionStep.EXPLAIN
    }
