package com.nai.water.reminder

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.nai.water.R
import com.nai.water.capture.CaptureActivity

object Notifications {

    const val CHANNEL_REMINDER = "water_reminder"
    const val NOTIF_ID = 1001

    fun ensureChannel(context: Context) {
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
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            mgr.createNotificationChannel(channel)
        }
    }

    /**
     * Posts the "time to drink" alert. Tapping it opens [CaptureActivity].
     * [escalationLevel] 0 is the first alert; higher values are missed-window
     * follow-ups with more urgent copy.
     */
    fun showDrinkAlert(context: Context, escalationLevel: Int) {
        ensureChannel(context)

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

        val notification: Notification = Notification.Builder(context, CHANNEL_REMINDER)
            .setSmallIcon(R.drawable.ic_stat_water)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(pending)
            // Makes the alert pop up as a heads-up banner when the screen is on,
            // and surface over the lock screen when the phone is idle/locked.
            .setFullScreenIntent(pending, true)
            .build()

        context.getSystemService(NotificationManager::class.java)
            .notify(NOTIF_ID, notification)
    }

    fun cancel(context: Context) {
        context.getSystemService(NotificationManager::class.java).cancel(NOTIF_ID)
    }
}
