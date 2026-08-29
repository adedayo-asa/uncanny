package dev.uncanny.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmEntryTest {
    private fun alarm(
        id: Long,
        hour: Int,
        minute: Int = 0,
        label: String = "Alarm",
        enabled: Boolean = true,
    ) = AlarmEntry(id, Deadline(hour, minute), label, enabled)

    @Test
    fun listRoundTripsThroughStorage() {
        val alarms =
            listOf(
                defaultAlarms().first().copy(enabled = true),
                alarm(id = 2, hour = 6, minute = 45, label = "Gym", enabled = false),
            )
        assertEquals(alarms, decodeAlarms(encodeAlarms(alarms)))
    }

    @Test
    fun separatorsInALabelCannotCorruptTheList() {
        val alarms = defaultAlarms() + alarm(id = 2, hour = 6, label = "we\u001frd\u001elabel")
        val decoded = decodeAlarms(encodeAlarms(alarms))
        assertEquals(2, decoded.size)
        assertEquals("werdlabel", decoded.last().label)
    }

    @Test
    fun unreadableStorageStillYieldsTheDeadlineAlarm() {
        listOf(null, "", "not an alarm list", "\u001f\u001f\u001f").forEach { text ->
            assertEquals(defaultAlarms(), decodeAlarms(text))
        }
    }

    @Test
    fun storedListWithoutADeadlineRegainsOne() {
        val decoded = decodeAlarms(encodeAlarms(listOf(alarm(id = 2, hour = 6))))
        assertEquals(1, decoded.count { it.sleepDeadline })
        assertEquals(2, decoded.size)
    }

    @Test
    fun theDeadlineRowCannotBeDeleted() {
        val alarms = defaultAlarms() + alarm(id = 2, hour = 6)
        assertEquals(alarms, deleteAlarm(alarms, SLEEP_DEADLINE_ID))
        assertEquals(defaultAlarms(), deleteAlarm(alarms, 2L))
    }

    @Test
    fun togglingOneAlarmLeavesTheOthersAlone() {
        val alarms = defaultAlarms() + alarm(id = 2, hour = 6, enabled = true)
        val toggled = setAlarmEnabled(alarms, 2L, enabled = false)
        assertEquals(alarms.first(), toggled.first())
        assertEquals(false, toggled.last().enabled)
    }

    @Test
    fun deadlineIsPinnedAboveAlarmsSortedByTimeOfDay() {
        val ordered =
            sortedAlarms(
                listOf(
                    alarm(id = 3, hour = 9),
                    alarm(id = 2, hour = 6, minute = 30),
                    defaultAlarms().first(),
                ),
            )
        assertEquals(listOf(SLEEP_DEADLINE_ID, 2L, 3L), ordered.map { it.id })
    }

    @Test
    fun newIdsNeverReuseAnExistingRequestCode() {
        val alarms = defaultAlarms() + alarm(id = 7, hour = 6)
        val id = nextAlarmId(alarms)
        assertTrue(alarms.none { it.id == id })
        assertNotEquals(SLEEP_DEADLINE_ID, id)
    }

    @Test
    fun upsertEditsInPlaceInsteadOfDuplicating() {
        val alarms = defaultAlarms() + alarm(id = 2, hour = 6)
        val edited = upsertAlarm(alarms, alarms.last().copy(time = Deadline(8, 15)))
        assertEquals(2, edited.size)
        assertEquals(Deadline(8, 15), edited.last().time)
    }
}
