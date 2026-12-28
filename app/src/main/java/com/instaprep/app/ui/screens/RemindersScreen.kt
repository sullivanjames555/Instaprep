@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.instaprep.app.ui.screens

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.instaprep.app.data.Slot
import com.instaprep.app.reminders.ReminderSchedule
import com.instaprep.app.reminders.Reminders
import com.instaprep.app.reminders.SlotReminder
import com.instaprep.app.ui.components.AppCard
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private val timeFormat = DateTimeFormatter.ofPattern("h:mm a", Locale.US)

/** Meal reminders: on/off, a time for each meal, and which days. */
@Composable
fun RemindersScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var schedule by remember { mutableStateOf(Reminders.load(context)) }
    var canNotify by remember { mutableStateOf(Reminders.canNotify(context)) }
    var editing by remember { mutableStateOf<Slot?>(null) }

    fun update(s: ReminderSchedule) {
        schedule = s
        Reminders.save(context, s)
    }

    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        canNotify = granted
        if (granted) update(schedule.copy(enabled = true))
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Meal reminders") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            AppCard(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text("Remind me at meal times", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "A notification with what's planned, if it isn't checked off yet. " +
                                "\"Ate it\" on the notification checks it off.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = schedule.enabled && canNotify,
                        onCheckedChange = { on ->
                            if (on && !canNotify && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                askPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                update(schedule.copy(enabled = on))
                            }
                        },
                    )
                }
            }
            if (schedule.enabled && !canNotify) {
                Text(
                    "Notifications are turned off for InstaPrep in your phone's settings.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
                TextButton(onClick = {
                    context.startActivity(
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                    )
                }) { Text("Open notification settings") }
            }

            Text("Times", style = MaterialTheme.typography.titleMedium)
            AppCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(vertical = 6.dp)) {
                    listOf(Slot.BREAKFAST, Slot.LUNCH, Slot.SNACK, Slot.DINNER).forEach { slot ->
                        val r = schedule.slots.getValue(slot)
                        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(slot.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            TextButton(onClick = { editing = slot }, enabled = schedule.enabled) { Text(r.time.format(timeFormat)) }
                            Switch(
                                checked = r.enabled,
                                enabled = schedule.enabled,
                                onCheckedChange = { on -> update(schedule.copy(slots = schedule.slots + (slot to r.copy(enabled = on)))) },
                            )
                        }
                    }
                }
            }

            Text("Days", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                DayOfWeek.entries.forEach { d ->
                    val on = d in schedule.days
                    FilterChip(
                        selected = on,
                        enabled = schedule.enabled,
                        onClick = { update(schedule.copy(days = if (on) schedule.days - d else schedule.days + d)) },
                        label = { Text(d.getDisplayName(TextStyle.SHORT, Locale.US)) },
                    )
                }
            }
            Text(
                "Reminders can arrive a few minutes late; Android groups alarms to save battery. " +
                    "They're for ${schedule.days.size} day${if (schedule.days.size == 1) "" else "s"} a week.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    editing?.let { slot ->
        val current = schedule.slots.getValue(slot)
        val state = rememberTimePickerState(current.time.hour, current.time.minute, is24Hour = false)
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("${slot.label} reminder") },
            text = { TimePicker(state = state) },
            confirmButton = {
                TextButton(onClick = {
                    update(schedule.copy(slots = schedule.slots + (slot to SlotReminder(current.enabled, LocalTime.of(state.hour, state.minute)))))
                    editing = null
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel") } },
        )
    }
}
