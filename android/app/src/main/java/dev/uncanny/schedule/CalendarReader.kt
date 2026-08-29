package dev.uncanny.schedule

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import java.time.ZoneId

/**
 * Reads tomorrow's events (E4.1). The calendar permission is optional: without
 * it the app still wakes you, it just cannot tailor the alarm to the day, so
 * every read path returns an empty list rather than throwing.
 */
object CalendarReader {
    private val projection =
        arrayOf(
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.EVENT_LOCATION,
            CalendarContract.Instances.STATUS,
        )

    fun granted(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED

    fun tomorrow(
        context: Context,
        nowMillis: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<ScheduleEvent> {
        if (!granted(context)) return emptyList()
        val window = tomorrowWindow(nowMillis, zone)
        // Instances, not Events: it expands recurring series into concrete
        // occurrences, which is the only thing a "tomorrow" query can use.
        val uri =
            CalendarContract.Instances.CONTENT_URI.buildUpon().let {
                ContentUris.appendId(it, window.startMillis)
                ContentUris.appendId(it, window.endMillis)
                it.build()
            }
        val events = mutableListOf<ScheduleEvent>()
        context.contentResolver.query(
            uri,
            projection,
            null,
            null,
            "${CalendarContract.Instances.BEGIN} ASC",
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val status = if (cursor.isNull(4)) null else cursor.getInt(4)
                if (status == CalendarContract.Instances.STATUS_CANCELED) continue
                events +=
                    scheduleEvent(
                        title = cursor.getString(0),
                        beginMillis = cursor.getLong(1),
                        allDay = cursor.getInt(2) == 1,
                        location = cursor.getString(3),
                        zone = zone,
                    )
            }
        }
        return events
    }
}
