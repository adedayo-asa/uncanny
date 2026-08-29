package dev.uncanny.alarm

import android.content.Context

/** Persistence for the alarm list. */
object AlarmStore {
    private const val PREFS = "uncanny_alarm"
    private const val KEY_ALARMS = "alarms"

    fun alarms(context: Context): List<AlarmEntry> = decodeAlarms(prefs(context).getString(KEY_ALARMS, null))

    fun save(
        context: Context,
        alarms: List<AlarmEntry>,
    ) {
        prefs(context).edit().putString(KEY_ALARMS, encodeAlarms(alarms)).apply()
    }

    /**
     * Applies [transform], persists the result and re-registers every alarm, so
     * what AlarmManager holds can never drift from what the list shows.
     */
    fun update(
        context: Context,
        transform: (List<AlarmEntry>) -> List<AlarmEntry>,
    ): List<AlarmEntry> {
        val previous = alarms(context)
        val updated = transform(previous)
        save(context, updated)
        AlarmScheduler.sync(context, previous = previous, alarms = updated)
        return updated
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
