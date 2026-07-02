package com.nai.water.reminder

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.nai.water.MainActivity
import com.nai.water.R
import com.nai.water.capture.CaptureActivity
import com.nai.water.data.SettingsRepository
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Notifications {

    const val CHANNEL_REMINDER = "water_reminder"
    const val CHANNEL_STATUS = "water_status"
    const val NOTIF_ID = 1001
    const val NOTIF_STATUS_ID = 1002

    fun ensureChannels(context: Context) {
        val mgr = context.getSystemService(NotificationManager::class.java)

        if (mgr.getNotificationChannel(CHANNEL_REMINDER) == null) {
            val channel = NotificationChannel(
                CHANNEL_REMINDER,
                "Drink reminders",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Reminds you to drink water and confirm with a photo."
                enableVibration(true)
                enableLights(true)
                setBypassDnd(false)
                setShowBadge(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            mgr.createNotificationChannel(channel)
        }

        if (mgr.getNotificationChannel(CHANNEL_STATUS) == null) {
            val status = NotificationChannel(
                CHANNEL_STATUS,
                "Hydration status",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Quiet ongoing summary of today's drinks and next reminder."
                setShowBadge(true)
            }
            mgr.createNotificationChannel(status)
        }
    }

    /**
     * Posts the "time to drink" alert. Tapping it opens [CaptureActivity].
     * [escalationLevel] 0 is the first alert; higher values are missed-window
     * follow-ups with more urgent copy.
     */
    fun buildDrinkAlert(context: Context, escalationLevel: Int): Notification {
        ensureChannels(context)

        val tapIntent = Intent(context, CaptureActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val pending = PendingIntent.getActivity(
            context,
            0,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title: String
        val text: String
        when {
            escalationLevel <= 0 -> {
                title = "Time to drink water"
                text = "Take a photo of your drink to confirm."
            }
            escalationLevel == 1 -> {
                title = "Still thirsty?"
                text = "You missed the last reminder — snap your drink now."
            }
            else -> {
                title = "Don't forget to hydrate"
                text = "Reminder #${escalationLevel + 1}. Photograph your drink to stop alerts."
            }
        }

        return Notification.Builder(context, CHANNEL_REMINDER)
            .setSmallIcon(R.drawable.ic_stat_water)
            .setContentTitle(title)
            .setContentText(text)
            // Sticky: can't be swiped away or cleared, and tapping it doesn't
            // dismiss it. As a foreground-service notification it's truly
            // un-dismissable until a drink photo is verified.
            .setOngoing(true)
            .setAutoCancel(false)
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(pending)
            // Makes the alert pop up as a heads-up banner when the screen is on,
            // and surface over the lock screen when the phone is idle/locked.
            .setFullScreenIntent(pending, true)
            .build()
    }

    /** Fallback: posts the alert via the notifier if a foreground service can't
     * be started (e.g. background-start restrictions). Still sticky/ongoing. */
    fun showDrinkAlert(context: Context, escalationLevel: Int) {
        context.getSystemService(NotificationManager::class.java)
            .notify(NOTIF_ID, buildDrinkAlert(context, escalationLevel))
    }

    /**
     * Shows/updates the quiet, ongoing status notification with today's drink
     * count (also used as the app-icon badge number) and the next reminder time.
     * Cancels itself if reminders are disabled.
     */
    fun showStatus(context: Context) {
        val repo = SettingsRepository(context)
        if (!repo.settings.enabled) {
            cancelStatus(context)
            return
        }
        repo.rolloverDrinks()
        ensureChannels(context)

        val tapIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        val pending = PendingIntent.getActivity(
            context,
            1,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val drinks = repo.drinksToday
        val next = repo.nextReminderAt
        val line = when {
            repo.awaitingPhoto -> "Waiting for your drink photo…"
            next > 0 -> "Next drink at ${formatClock(next)}"
            else -> "Reminders on"
        }

        val notification = Notification.Builder(context, CHANNEL_STATUS)
            .setSmallIcon(R.drawable.ic_stat_water)
            .setContentTitle("💧 $drinks ${if (drinks == 1) "drink" else "drinks"} today")
            .setContentText(line)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setNumber(drinks) // app-icon badge count
            .setCategory(Notification.CATEGORY_STATUS)
            .setContentIntent(pending)
            .build()

        context.getSystemService(NotificationManager::class.java)
            .notify(NOTIF_STATUS_ID, notification)
    }

    fun cancel(context: Context) {
        context.getSystemService(NotificationManager::class.java).cancel(NOTIF_ID)
    }

    fun cancelStatus(context: Context) {
        context.getSystemService(NotificationManager::class.java).cancel(NOTIF_STATUS_ID)
    }

    private fun formatClock(millis: Long): String =
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(millis))
}
