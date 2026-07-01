package com.nai.water.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.nai.water.data.SettingsRepository

/**
 * Handles both the regular reminder alarm and the watchdog alarm.
 *
 *  - [ReminderScheduler.ACTION_REMIND]: start a drink cycle — post the alert and
 *    arm the watchdog for the response window.
 *  - [ReminderScheduler.ACTION_CHECK]: the response window (or a re-alert interval)
 *    elapsed. If the user still hasn't confirmed a drink, escalate and re-arm.
 */
class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val repo = SettingsRepository(context)
        val s = repo.settings
        if (!s.enabled) return

        when (intent.action) {
            ReminderScheduler.ACTION_REMIND -> {
                repo.awaitingPhoto = true
                repo.escalationLevel = 0
                repo.deadlineAt = System.currentTimeMillis() + s.responseWindowMinutes * 60_000L
                Notifications.showDrinkAlert(context, escalationLevel = 0)
                Notifications.showStatus(context)
                ReminderScheduler.scheduleWatchdog(context, s.responseWindowMinutes)
            }

            ReminderScheduler.ACTION_CHECK -> {
                if (repo.awaitingPhoto) {
                    // Window missed — escalate and keep nagging every reAlertMinutes.
                    val level = repo.escalationLevel + 1
                    repo.escalationLevel = level
                    Notifications.showDrinkAlert(context, escalationLevel = level)
                    ReminderScheduler.scheduleWatchdog(context, s.reAlertMinutes)
                }
                // If not awaiting, the photo was already confirmed; nothing to do.
            }
        }
    }
}
