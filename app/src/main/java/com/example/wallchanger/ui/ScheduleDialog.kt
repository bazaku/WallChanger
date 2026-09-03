package com.example.wallchanger.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.wallchanger.data.WatchedFolder
import com.example.wallchanger.data.activeDays
import java.time.DayOfWeek
import java.time.LocalTime

@Composable
fun ScheduleDialog(
    folder: WatchedFolder,
    onDismiss: () -> Unit,
    onSave: (Set<DayOfWeek>, Int, Int) -> Unit,
) {
    var selectedDays by remember { mutableStateOf(folder.activeDays()) }
    var startMinute by remember { mutableStateOf(folder.startMinuteOfDay) }
    var endMinute by remember { mutableStateOf(folder.endMinuteOfDay) }
    var pickingStart by remember { mutableStateOf(false) }
    var pickingEnd by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Schedule") },
        text = {
            Column {
                Text("Active days")
                FlowRow(modifier = Modifier.padding(top = 8.dp, bottom = 16.dp)) {
                    DayOfWeek.values().forEach { day ->
                        FilterChip(
                            modifier = Modifier.padding(end = 4.dp),
                            selected = day in selectedDays,
                            onClick = {
                                selectedDays = if (day in selectedDays) {
                                    selectedDays - day
                                } else {
                                    selectedDays + day
                                }
                            },
                            label = { Text(day.name.take(3)) },
                        )
                    }
                }
                Text("Active time")
                Row(modifier = Modifier.padding(top = 8.dp)) {
                    TextButton(onClick = { pickingStart = true }) {
                        Text(minuteOfDayToLabel(startMinute))
                    }
                    Text("to")
                    TextButton(onClick = { pickingEnd = true }) {
                        Text(minuteOfDayToLabel(endMinute))
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(selectedDays, startMinute, endMinute) }) {
                Text("Save")
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { onSave(DayOfWeek.values().toSet(), 0, 1440) }) {
                    Text("Reset")
                }
                Button(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        },
    )

    if (pickingStart) {
        TimePickerDialog(
            initialMinuteOfDay = startMinute,
            onDismiss = { pickingStart = false },
            onConfirm = { minute -> startMinute = minute; pickingStart = false },
        )
    }
    if (pickingEnd) {
        TimePickerDialog(
            initialMinuteOfDay = endMinute,
            onDismiss = { pickingEnd = false },
            onConfirm = { minute -> endMinute = minute; pickingEnd = false },
        )
    }
}

internal fun minuteOfDayToLabel(minuteOfDay: Int): String =
    LocalTime.of((minuteOfDay / 60) % 24, minuteOfDay % 60).toString()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimePickerDialog(
    initialMinuteOfDay: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit,
) {
    val state = rememberTimePickerState(
        initialHour = (initialMinuteOfDay / 60) % 24,
        initialMinute = initialMinuteOfDay % 60,
        is24Hour = true,
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { TimePicker(state = state) },
        confirmButton = {
            Button(onClick = { onConfirm(state.hour * 60 + state.minute) }) {
                Text("OK")
            }
        },
        dismissButton = {
            Button(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}
