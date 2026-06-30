package com.nai.water.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.nai.water.data.SettingsRepository

/** Re-arms reminders after the device reboots (alarms don't survive a reboot). */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val repo = SettingsRepository(context)
        if (repo.settings.enabled) {
            ReminderScheduler.scheduleNextReminder(context)
        }
    }
}
