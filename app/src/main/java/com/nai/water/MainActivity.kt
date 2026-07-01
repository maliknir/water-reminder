package com.nai.water

import android.Manifest
import android.app.AlarmManager
import android.app.TimePickerDialog
import android.content.Intent
import android.os.Bundle
import android.provider.Settings as AndroidSettings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nai.water.data.SettingsRepository
import com.nai.water.reminder.ReminderScheduler
import com.nai.water.ui.theme.WaterTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            WaterTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    SettingsScreen()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsScreen() {
    val context = LocalContext.current
    val repo = remember { SettingsRepository(context) }

    var settings by remember { mutableStateOf(repo.settings) }
    var savedTick by remember { mutableIntStateOf(0) }

    // Runtime notification permission (API 33+).
    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    androidx.compose.runtime.LaunchedEffect(Unit) {
        repo.rolloverDrinks()
        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    val alarmManager = remember { context.getSystemService(AlarmManager::class.java) }
    val canExact = alarmManager.canScheduleExactAlarms()

    Scaffold(
        topBar = { TopAppBar(title = { Text("Water Reminder") }) }
    ) { inner ->
        Column(
            modifier = Modifier
                .padding(inner)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // --- Status ------------------------------------------------------
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Status", fontWeight = FontWeight.Bold)
                    val next = repo.nextReminderAt
                    Text(
                        if (settings.enabled && next > 0)
                            "Next reminder: ${formatTime(next)}"
                        else "Reminders are off."
                    )
                    if (repo.awaitingPhoto) {
                        Text("⏳ Waiting for a drink photo…")
                    }
                    Text("Drinks logged today: ${repo.drinksToday}")
                    // savedTick keeps this recomposing after Save.
                    if (savedTick < 0) Text("")
                }
            }

            if (!canExact) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Exact alarms disabled", fontWeight = FontWeight.Bold)
                        Text("For reminders to fire on time, allow exact alarms.")
                        FilledTonalButton(onClick = {
                            context.startActivity(
                                Intent(AndroidSettings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                            )
                        }) { Text("Open setting") }
                    }
                }
            }

            // --- Master toggle ----------------------------------------------
            ToggleRow(
                label = "Reminders enabled",
                checked = settings.enabled,
                onChange = { settings = settings.copy(enabled = it) },
            )

            HorizontalDivider()

            // --- Active window ----------------------------------------------
            Text("Active window", fontWeight = FontWeight.Bold)
            TimeRow("Start", settings.startHour, settings.startMinute) { h, m ->
                settings = settings.copy(startHour = h, startMinute = m)
            }
            TimeRow("End", settings.endHour, settings.endMinute) { h, m ->
                settings = settings.copy(endHour = h, endMinute = m)
            }

            HorizontalDivider()

            // --- Interval & randomization -----------------------------------
            Stepper(
                label = "Reminder interval",
                value = settings.intervalMinutes,
                suffix = "min",
                min = 5, max = 240, step = 5,
                onChange = { settings = settings.copy(intervalMinutes = it) },
            )
            ToggleRow(
                label = "Randomize within a window",
                checked = settings.randomize,
                onChange = { settings = settings.copy(randomize = it) },
            )
            if (settings.randomize) {
                Stepper(
                    label = "Randomness (± window)",
                    value = settings.jitterMinutes,
                    suffix = "min",
                    min = 1, max = 60, step = 1,
                    onChange = { settings = settings.copy(jitterMinutes = it) },
                )
            }

            HorizontalDivider()

            // --- Photo response ---------------------------------------------
            Stepper(
                label = "Photo window after alert",
                value = settings.responseWindowMinutes,
                suffix = "min",
                min = 1, max = 10, step = 1,
                onChange = { settings = settings.copy(responseWindowMinutes = it) },
            )
            Stepper(
                label = "Re-alert every",
                value = settings.reAlertMinutes,
                suffix = "min",
                min = 1, max = 30, step = 1,
                onChange = { settings = settings.copy(reAlertMinutes = it) },
            )

            Button(
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    repo.settings = settings
                    val message = if (settings.enabled) {
                        ReminderScheduler.scheduleNextReminder(context)
                        val next = repo.nextReminderAt
                        if (next > 0) "Reminders on — next at ${formatTime(next)}"
                        else "Reminders on"
                    } else {
                        ReminderScheduler.cancelAll(context)
                        "Reminders turned off"
                    }
                    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                    savedTick++
                },
            ) { Text("Save & apply") }

            FilledTonalButton(
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    ReminderScheduler.fireTestReminder(context)
                    Toast.makeText(context, "Test alert sent", Toast.LENGTH_SHORT).show()
                    savedTick++
                },
            ) { Text("Test alert now") }
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun TimeRow(label: String, hour: Int, minute: Int, onPicked: (Int, Int) -> Unit) {
    val context = LocalContext.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label)
        FilledTonalButton(onClick = {
            TimePickerDialog(
                context,
                { _, h, m -> onPicked(h, m) },
                hour, minute, true,
            ).show()
        }) {
            Text(String.format(Locale.US, "%02d:%02d", hour, minute))
        }
    }
}

@Composable
private fun Stepper(
    label: String,
    value: Int,
    suffix: String,
    min: Int,
    max: Int,
    step: Int,
    onChange: (Int) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, modifier = Modifier.weight(1f))
        FilledTonalButton(onClick = { onChange((value - step).coerceAtLeast(min)) }) { Text("–") }
        Text(
            "$value $suffix",
            modifier = Modifier.padding(horizontal = 12.dp),
        )
        FilledTonalButton(onClick = { onChange((value + step).coerceAtMost(max)) }) { Text("+") }
    }
}

private fun formatTime(millis: Long): String =
    SimpleDateFormat("EEE HH:mm", Locale.getDefault()).format(Date(millis))
