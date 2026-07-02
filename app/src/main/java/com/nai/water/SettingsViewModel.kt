package com.nai.water

import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.os.Build
import android.os.PowerManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import com.nai.water.data.Settings
import com.nai.water.data.SettingsRepository
import com.nai.water.reminder.ReminderScheduler
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Read-only snapshot of persisted state + permission flags shown on the screen. */
data class StatusUi(
    val enabled: Boolean = false,
    val nextReminderAt: Long = 0L,
    val awaitingPhoto: Boolean = false,
    val drinksToday: Int = 0,
    val canExact: Boolean = true,
    val batteryUnrestricted: Boolean = true,
    val fullScreenAllowed: Boolean = true,
)

/**
 * Holds the editable [draft] settings and a [status] snapshot for the settings
 * screen, so the UI no longer reads SharedPreferences directly during
 * composition. [refresh] re-reads persisted/permission state (call it on
 * ON_RESUME so the permission cards update after returning from system settings).
 */
class SettingsViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = SettingsRepository(app)
    private val clock = SimpleDateFormat("EEE HH:mm", Locale.getDefault())

    var draft by mutableStateOf(repo.settings)
        private set

    var status by mutableStateOf(readStatus())
        private set

    /** Applies an edit to the in-memory draft (not yet persisted). */
    fun update(transform: (Settings) -> Settings) {
        draft = transform(draft)
    }

    /** Re-reads persisted state and permission flags. */
    fun refresh() {
        repo.rolloverDrinks()
        status = readStatus()
    }

    /** Persists the draft, (re)schedules or cancels, and returns a user message. */
    fun save(): String {
        repo.settings = draft
        val ctx = getApplication<Application>()
        val message = if (draft.enabled) {
            ReminderScheduler.scheduleNextReminder(ctx)
            val next = repo.nextReminderAt
            if (next > 0) "Reminders on — next at ${clock.format(Date(next))}" else "Reminders on"
        } else {
            ReminderScheduler.cancelAll(ctx)
            "Reminders turned off"
        }
        refresh()
        return message
    }

    fun fireTest() {
        ReminderScheduler.fireTestReminder(getApplication())
        refresh()
    }

    fun formatNext(millis: Long): String = clock.format(Date(millis))

    private fun readStatus(): StatusUi {
        val app = getApplication<Application>()
        val am = app.getSystemService(AlarmManager::class.java)
        val pm = app.getSystemService(PowerManager::class.java)
        val nm = app.getSystemService(NotificationManager::class.java)
        // canUseFullScreenIntent() exists from Android 14; earlier versions grant it.
        val fullScreen = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            nm.canUseFullScreenIntent()
        } else true
        return StatusUi(
            enabled = repo.settings.enabled,
            nextReminderAt = repo.nextReminderAt,
            awaitingPhoto = repo.awaitingPhoto,
            drinksToday = repo.drinksToday,
            canExact = am.canScheduleExactAlarms(),
            batteryUnrestricted = pm.isIgnoringBatteryOptimizations(app.packageName),
            fullScreenAllowed = fullScreen,
        )
    }
}
