package com.nai.water.reminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.nai.water.data.Settings
import com.nai.water.data.SettingsRepository
import java.util.Calendar
import kotlin.random.Random

/**
 * Owns all alarm scheduling. There are two alarm "actions":
 *
 *  - [ACTION_REMIND]: a regular reminder. When it fires, the user is asked to
 *    photograph a drink and a watchdog is armed.
 *  - [ACTION_CHECK]:  the watchdog. If the user still hasn't confirmed a drink,
 *    it re-alerts and re-arms itself every `reAlertMinutes`.
 *
 * The next regular reminder is only scheduled once a drink photo is verified
 * ([onPhotoVerified]) — that is the "timer reset".
 */
object ReminderScheduler {

    const val ACTION_REMIND = "com.nai.water.ACTION_REMIND"
    const val ACTION_CHECK = "com.nai.water.ACTION_CHECK"

    private const val RC_REMIND = 100
    private const val RC_CHECK = 101

    /** Schedules the next regular reminder based on the saved settings. */
    fun scheduleNextReminder(context: Context) {
        val repo = SettingsRepository(context)
        val s = repo.settings
        if (!s.enabled) return

        val now = System.currentTimeMillis()
        val next = computeNextTime(s, now)
        repo.nextReminderAt = next

        setExact(context, next, alarmIntent(context, ACTION_REMIND), RC_REMIND)
        Notifications.showStatus(context)
    }

    /**
     * Immediately fires a drink alert for testing, regardless of the schedule or
     * whether reminders are enabled. Starts the same photo/watchdog cycle a real
     * reminder would.
     */
    fun fireTestReminder(context: Context) {
        val repo = SettingsRepository(context)
        val s = repo.settings
        repo.awaitingPhoto = true
        repo.escalationLevel = 0
        repo.deadlineAt = System.currentTimeMillis() + s.responseWindowMinutes * 60_000L
        DrinkAlertService.start(context, escalationLevel = 0)
        scheduleWatchdog(context, s.responseWindowMinutes)
    }

    /** Arms the watchdog [delayMinutes] from now. */
    fun scheduleWatchdog(context: Context, delayMinutes: Int) {
        val triggerAt = System.currentTimeMillis() + delayMinutes * 60_000L
        setExact(context, triggerAt, alarmIntent(context, ACTION_CHECK), RC_CHECK)
    }

    /**
     * Called when the user successfully photographs a drink. Clears the pending
     * state, cancels the watchdog, and resets the timer by scheduling the next
     * regular reminder.
     */
    fun onPhotoVerified(context: Context) {
        val repo = SettingsRepository(context)
        repo.awaitingPhoto = false
        repo.escalationLevel = 0
        repo.deadlineAt = 0L
        repo.addDrink()
        cancelWatchdog(context)
        DrinkAlertService.stop(context)
        scheduleNextReminder(context)
        Notifications.showStatus(context)
    }

    /** Cancels every alarm and clears pending state (used when disabling). */
    fun cancelAll(context: Context) {
        cancel(context, alarmIntent(context, ACTION_REMIND), RC_REMIND)
        cancelWatchdog(context)
        DrinkAlertService.stop(context)
        Notifications.cancelStatus(context)
        val repo = SettingsRepository(context)
        repo.awaitingPhoto = false
        repo.escalationLevel = 0
        repo.nextReminderAt = 0L
        repo.deadlineAt = 0L
    }

    private fun cancelWatchdog(context: Context) {
        cancel(context, alarmIntent(context, ACTION_CHECK), RC_CHECK)
    }

    // --- scheduling math -----------------------------------------------------

    /**
     * Computes the next reminder time at or after [fromMillis], applying the
     * randomized jitter and clamping into the active daily window.
     */
    fun computeNextTime(s: Settings, fromMillis: Long): Long {
        val jitter = if (s.randomize && s.jitterMinutes > 0) {
            Random.nextInt(-s.jitterMinutes, s.jitterMinutes + 1)
        } else 0
        val deltaMin = (s.intervalMinutes + jitter).coerceAtLeast(1)
        var next = fromMillis + deltaMin * 60_000L
        // never schedule in the past / too close
        if (next < fromMillis + 60_000L) next = fromMillis + 60_000L
        return clampToWindow(s, next)
    }

    /**
     * Moves [millis] into the active daily window. Handles both normal daytime
     * windows (start before end, e.g. 08:00–22:00) and windows that cross
     * midnight (start after end, e.g. 22:00–06:00).
     *
     * Internal so the scheduling math can be unit-tested without Android.
     */
    internal fun clampToWindow(s: Settings, millis: Long): Long {
        val startMinutes = s.startHour * 60 + s.startMinute
        val endMinutes = s.endHour * 60 + s.endMinute
        val start = atTime(millis, s.startHour, s.startMinute)
        val end = atTime(millis, s.endHour, s.endMinute)

        return when {
            // Degenerate: start == end -> treat as a 24h window (always active).
            startMinutes == endMinutes -> millis

            // Normal daytime window.
            startMinutes < endMinutes -> when {
                millis < start -> start
                millis > end -> nextDay(start)
                else -> millis
            }

            // Overnight window (crosses midnight): active when the time is at/after
            // the evening start OR at/before the morning end.
            else -> if (millis >= start || millis <= end) millis else start
        }
    }

    private fun nextDay(millis: Long): Long =
        Calendar.getInstance().apply {
            timeInMillis = millis
            add(Calendar.DAY_OF_YEAR, 1)
        }.timeInMillis

    private fun atTime(referenceMillis: Long, hour: Int, minute: Int): Long {
        return Calendar.getInstance().apply {
            timeInMillis = referenceMillis
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    // --- alarm plumbing ------------------------------------------------------

    private fun alarmIntent(context: Context, action: String): Intent =
        Intent(context, ReminderReceiver::class.java).setAction(action)

    private fun setExact(context: Context, triggerAt: Long, intent: Intent, requestCode: Int) {
        val am = context.getSystemService(AlarmManager::class.java)
        val pi = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        if (am.canScheduleExactAlarms()) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
        } else {
            // Fallback: inexact but still fires (user hasn't granted exact alarms).
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
        }
    }

    private fun cancel(context: Context, intent: Intent, requestCode: Int) {
        val am = context.getSystemService(AlarmManager::class.java)
        val pi = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        am.cancel(pi)
    }
}
