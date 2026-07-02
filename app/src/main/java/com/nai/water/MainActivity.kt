package com.nai.water

import android.Manifest
import android.app.TimePickerDialog
import android.content.Intent
import android.net.Uri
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nai.water.ui.theme.WaterTheme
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
private fun SettingsScreen(vm: SettingsViewModel = viewModel()) {
    val context = LocalContext.current
    val draft = vm.draft
    val status = vm.status

    // Ask for notification permission once, and refresh state whenever we resume
    // (e.g. returning from the exact-alarm / battery system settings screens).
    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }
    LaunchedEffect(Unit) {
        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) vm.refresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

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
                    Text(
                        if (status.enabled && status.nextReminderAt > 0)
                            "Next reminder: ${vm.formatNext(status.nextReminderAt)}"
                        else "Reminders are off."
                    )
                    if (status.awaitingPhoto) {
                        Text("⏳ Waiting for a drink photo…")
                    }
                    Text("Drinks logged today: ${status.drinksToday}")
                }
            }

            if (!status.canExact) {
                InfoCard(
                    title = "Exact alarms disabled",
                    body = "For reminders to fire on time, allow exact alarms.",
                    buttonLabel = "Open setting",
                ) {
                    context.startActivity(Intent(AndroidSettings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM))
                }
            }

            if (!status.batteryUnrestricted) {
                InfoCard(
                    title = "Battery optimization is on",
                    body = "Android may delay or block reminders to save power. Allow the app " +
                        "to run unrestricted so alerts always fire on time.",
                    buttonLabel = "Allow",
                ) {
                    try {
                        context.startActivity(
                            Intent(AndroidSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                                .setData(Uri.parse("package:${context.packageName}"))
                        )
                    } catch (e: Exception) {
                        context.startActivity(
                            Intent(AndroidSettings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                        )
                    }
                }
            }

            if (!status.fullScreenAllowed) {
                InfoCard(
                    title = "Full-screen alerts disabled",
                    body = "Allow full-screen alerts so a reminder can wake the screen and " +
                        "show over the lock screen until a drink is photographed.",
                    buttonLabel = "Allow",
                ) {
                    try {
                        context.startActivity(
                            Intent(AndroidSettings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT)
                                .setData(Uri.parse("package:${context.packageName}"))
                        )
                    } catch (e: Exception) {
                        context.startActivity(
                            Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(AndroidSettings.EXTRA_APP_PACKAGE, context.packageName)
                        )
                    }
                }
            }

            // --- Master toggle ----------------------------------------------
            ToggleRow(
                label = "Reminders enabled",
                checked = draft.enabled,
                onChange = { checked -> vm.update { it.copy(enabled = checked) } },
            )

            HorizontalDivider()

            // --- Active window ----------------------------------------------
            Text("Active window", fontWeight = FontWeight.Bold)
            TimeRow("Start", draft.startHour, draft.startMinute) { h, m ->
                vm.update { it.copy(startHour = h, startMinute = m) }
            }
            TimeRow("End", draft.endHour, draft.endMinute) { h, m ->
                vm.update { it.copy(endHour = h, endMinute = m) }
            }

            HorizontalDivider()

            // --- Interval & randomization -----------------------------------
            Stepper(
                label = "Reminder interval",
                value = draft.intervalMinutes,
                min = 5, max = 240, step = 5,
                onChange = { v -> vm.update { it.copy(intervalMinutes = v) } },
            )
            ToggleRow(
                label = "Randomize within a window",
                checked = draft.randomize,
                onChange = { checked -> vm.update { it.copy(randomize = checked) } },
            )
            if (draft.randomize) {
                Stepper(
                    label = "Randomness (± window)",
                    value = draft.jitterMinutes,
                    min = 1, max = 60, step = 1,
                    onChange = { v -> vm.update { it.copy(jitterMinutes = v) } },
                )
            }

            HorizontalDivider()

            // --- Photo response ---------------------------------------------
            Stepper(
                label = "Photo window after alert",
                value = draft.responseWindowMinutes,
                min = 1, max = 10, step = 1,
                onChange = { v -> vm.update { it.copy(responseWindowMinutes = v) } },
            )
            Stepper(
                label = "Re-alert every",
                value = draft.reAlertMinutes,
                min = 1, max = 30, step = 1,
                onChange = { v -> vm.update { it.copy(reAlertMinutes = v) } },
            )

            Button(
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    val message = vm.save()
                    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                },
            ) { Text("Save & apply") }

            FilledTonalButton(
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    vm.fireTest()
                    Toast.makeText(context, "Test alert sent", Toast.LENGTH_SHORT).show()
                },
            ) { Text("Test alert now") }
        }
    }
}

@Composable
private fun InfoCard(title: String, body: String, buttonLabel: String, onClick: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, fontWeight = FontWeight.Bold)
            Text(body)
            FilledTonalButton(onClick = onClick) { Text(buttonLabel) }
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
            "$value min",
            modifier = Modifier.padding(horizontal = 12.dp),
        )
        FilledTonalButton(onClick = { onChange((value + step).coerceAtMost(max)) }) { Text("+") }
    }
}
