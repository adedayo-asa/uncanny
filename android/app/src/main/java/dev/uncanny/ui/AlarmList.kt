package dev.uncanny.ui

import android.app.TimePickerDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.uncanny.R
import dev.uncanny.alarm.AlarmEntry
import dev.uncanny.alarm.Deadline
import dev.uncanny.alarm.sortedAlarms

/**
 * The alarm list, laid out the way a phone alarm clock does it: one row per
 * alarm with the time, its label and a switch, newest state always reflecting
 * what is actually registered with the system.
 *
 * The must-be-up-by row is pinned to the top and has no delete action — it is
 * the guaranteed alarm the smart wake window is measured against, not a
 * preference.
 */
@Composable
fun AlarmList(
    alarms: List<AlarmEntry>,
    nextTriggerLabel: (AlarmEntry) -> String?,
    onToggle: (AlarmEntry, Boolean) -> Unit,
    onEditTime: (AlarmEntry, Deadline) -> Unit,
    onDelete: (AlarmEntry) -> Unit,
    onAdd: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.alarms_heading),
                style = MaterialTheme.typography.titleMedium,
            )
            TextButton(onClick = onAdd) { Text(text = stringResource(R.string.alarm_add)) }
        }
        sortedAlarms(alarms).forEach { alarm ->
            HorizontalDivider()
            AlarmRow(
                alarm = alarm,
                nextTrigger = nextTriggerLabel(alarm),
                onToggle = { enabled -> onToggle(alarm, enabled) },
                onEditTime = { time -> onEditTime(alarm, time) },
                onDelete = { onDelete(alarm) },
            )
        }
    }
}

@Composable
private fun AlarmRow(
    alarm: AlarmEntry,
    nextTrigger: String?,
    onToggle: (Boolean) -> Unit,
    onEditTime: (Deadline) -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            TextButton(
                onClick = {
                    TimePickerDialog(
                        context,
                        { _, hour, minute -> onEditTime(Deadline(hour = hour, minute = minute)) },
                        alarm.time.hour,
                        alarm.time.minute,
                        true,
                    ).show()
                },
                contentPadding = PaddingValues(0.dp),
            ) {
                Text(
                    text = alarm.time.toString(),
                    style = MaterialTheme.typography.headlineMedium,
                )
            }
            Text(
                text =
                    when {
                        alarm.sleepDeadline -> stringResource(R.string.deadline_label)
                        alarm.label.isBlank() -> stringResource(R.string.alarm_default_label)
                        else -> alarm.label
                    },
                style = MaterialTheme.typography.bodySmall,
            )
            nextTrigger?.let {
                Text(
                    text = stringResource(R.string.alarm_next_ring, it),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        if (!alarm.sleepDeadline) {
            TextButton(onClick = onDelete) {
                Text(text = stringResource(R.string.alarm_delete))
            }
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = alarm.enabled, onCheckedChange = onToggle)
    }
}
