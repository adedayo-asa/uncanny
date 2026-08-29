package dev.uncanny.data

import android.content.Context

/**
 * A session row is opened when capture starts and closed when it stops, so any
 * session still open while nothing is capturing means the service was killed
 * mid-night. Marking it truncated keeps the partial epochs --- they are valid
 * data --- while flagging that the night is incomplete.
 */
object SessionRecovery {
    private const val PREFS = "uncanny.capture"
    private const val PREF_KILL_OBSERVED = "kill_observed"

    /**
     * Returns the number of sessions found truncated. Must only be called when
     * no capture is running, otherwise it would truncate the live session.
     */
    suspend fun reconcile(
        context: Context,
        dao: SleepDao,
    ): Int {
        val truncated = dao.markOpenSessionsTruncated()
        if (truncated > 0) {
            prefs(context).edit().putBoolean(PREF_KILL_OBSERVED, true).apply()
        }
        return truncated
    }

    /**
     * True once the service has actually been killed mid-session. The battery
     * optimisation exemption is only worth asking for after that has happened.
     */
    fun killObserved(context: Context): Boolean = prefs(context).getBoolean(PREF_KILL_OBSERVED, false)

    fun clearKillObserved(context: Context) {
        prefs(context).edit().putBoolean(PREF_KILL_OBSERVED, false).apply()
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
