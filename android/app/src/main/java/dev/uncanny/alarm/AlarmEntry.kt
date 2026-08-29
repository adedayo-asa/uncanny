package dev.uncanny.alarm

/**
 * One row of the alarm list.
 *
 * [sleepDeadline] marks the must-be-up-by alarm the smart wake window is
 * measured against. There is exactly one, it cannot be deleted, and the sleep
 * session arms it — the rest of the list is ordinary alarms the user adds.
 */
data class AlarmEntry(
    val id: Long,
    val time: Deadline,
    val label: String,
    val enabled: Boolean,
    val sleepDeadline: Boolean = false,
) {
    val requestCode: Int get() = id.toInt()
}

const val SLEEP_DEADLINE_ID = 1L

fun defaultAlarms(): List<AlarmEntry> =
    listOf(
        AlarmEntry(
            id = SLEEP_DEADLINE_ID,
            time = Deadline(hour = 7, minute = 0),
            label = "",
            enabled = false,
            sleepDeadline = true,
        ),
    )

/** Alarms in the order the list shows them: by time of day, deadline first. */
fun sortedAlarms(alarms: List<AlarmEntry>): List<AlarmEntry> =
    alarms.sortedWith(
        compareByDescending<AlarmEntry> { it.sleepDeadline }
            .thenBy { it.time.hour * 60 + it.time.minute },
    )

fun nextAlarmId(alarms: List<AlarmEntry>): Long = (alarms.maxOfOrNull { it.id } ?: SLEEP_DEADLINE_ID) + 1

fun upsertAlarm(
    alarms: List<AlarmEntry>,
    entry: AlarmEntry,
): List<AlarmEntry> =
    if (alarms.any { it.id == entry.id }) {
        alarms.map { if (it.id == entry.id) entry else it }
    } else {
        alarms + entry
    }

/** Deleting the sleep deadline is refused: it is the guarantee, not a preference. */
fun deleteAlarm(
    alarms: List<AlarmEntry>,
    id: Long,
): List<AlarmEntry> = alarms.filterNot { it.id == id && !it.sleepDeadline }

fun setAlarmEnabled(
    alarms: List<AlarmEntry>,
    id: Long,
    enabled: Boolean,
): List<AlarmEntry> = alarms.map { if (it.id == id) it.copy(enabled = enabled) else it }

// ASCII record/unit separators: they cannot occur in a label the user typed, so
// the encoding needs no escaping and stays readable in `adb shell` output.
private const val RECORD = '\u001e'
private const val FIELD = '\u001f'

fun encodeAlarms(alarms: List<AlarmEntry>): String =
    alarms.joinToString(RECORD.toString()) { alarm ->
        listOf(
            alarm.id.toString(),
            alarm.time.hour.toString(),
            alarm.time.minute.toString(),
            if (alarm.enabled) "1" else "0",
            if (alarm.sleepDeadline) "1" else "0",
            alarm.label.filterNot { it == RECORD || it == FIELD },
        ).joinToString(FIELD.toString())
    }

/**
 * Decodes the stored list, falling back to [defaultAlarms] on anything
 * unreadable: a corrupt preference must not cost the user their alarm row.
 */
fun decodeAlarms(text: String?): List<AlarmEntry> {
    if (text.isNullOrBlank()) return defaultAlarms()
    val parsed =
        runCatching {
            text.split(RECORD).map { record ->
                val fields = record.split(FIELD)
                AlarmEntry(
                    id = fields[0].toLong(),
                    time = Deadline(hour = fields[1].toInt(), minute = fields[2].toInt()),
                    enabled = fields[3] == "1",
                    sleepDeadline = fields[4] == "1",
                    label = fields[5],
                )
            }
        }.getOrNull() ?: return defaultAlarms()
    return if (parsed.any { it.sleepDeadline }) parsed else defaultAlarms() + parsed
}
