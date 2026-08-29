package dev.uncanny.ui

import android.content.Context

/**
 * Remembers that the microphone permission has been asked for at least once.
 *
 * Kept on disk rather than in composition state: `shouldShowRequestPermissionRationale`
 * reads false both before the first request and after Android stops prompting,
 * so without a durable record a restarted activity shows the "Allow microphone"
 * button again even though tapping it can no longer do anything.
 */
object MicPermissionPrefs {
    private const val PREFS = "uncanny_permission"
    private const val KEY_REQUESTED = "mic_requested"

    fun requested(context: Context): Boolean = prefs(context).getBoolean(KEY_REQUESTED, false)

    fun markRequested(context: Context) {
        prefs(context).edit().putBoolean(KEY_REQUESTED, true).apply()
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
