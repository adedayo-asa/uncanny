package dev.uncanny.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.uncanny.R
import dev.uncanny.schedule.CalendarReader
import dev.uncanny.schedule.ScheduleEvent
import dev.uncanny.schedule.firstTimedEventMinutes
import dev.uncanny.schedule.timedEventCount
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Debug view of what the scheduler sees for tomorrow (E4.1). The calendar is
 * optional, so the denied state is a normal state, not an error.
 */
@Composable
fun TomorrowSection() {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(CalendarReader.granted(context)) }
    var events by remember { mutableStateOf(emptyList<ScheduleEvent>()) }

    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            granted = CalendarReader.granted(context)
        }

    LaunchedEffect(granted) {
        events =
            if (granted) {
                withContext(Dispatchers.IO) { CalendarReader.tomorrow(context) }
            } else {
                emptyList()
            }
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = stringResource(R.string.calendar_heading),
            style = MaterialTheme.typography.titleMedium,
        )
        Spacer(Modifier.height(8.dp))
        if (!granted) {
            Text(
                text = stringResource(R.string.calendar_denied),
                style = MaterialTheme.typography.bodySmall,
            )
            Button(onClick = { launcher.launch(Manifest.permission.READ_CALENDAR) }) {
                Text(text = stringResource(R.string.calendar_allow))
            }
            return@Column
        }
        if (events.isEmpty()) {
            Text(
                text = stringResource(R.string.calendar_empty),
                style = MaterialTheme.typography.bodySmall,
            )
            return@Column
        }
        Text(
            text =
                stringResource(
                    R.string.calendar_summary,
                    timedEventCount(events),
                    firstTimedEventMinutes(events)?.let(::clockTime) ?: "—",
                ),
            style = MaterialTheme.typography.bodySmall,
        )
        val allDay = stringResource(R.string.calendar_all_day)
        events.forEach { event ->
            val at = if (event.allDay) allDay else clockTime(event.startMinutes)
            Text(
                text = "$at · ${event.title}",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

private fun clockTime(minutesFromMidnight: Int): String = "%02d:%02d".format(minutesFromMidnight / 60, minutesFromMidnight % 60)
