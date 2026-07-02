package com.nai.water.reminder

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.content.ContextCompat
import com.nai.water.data.SettingsRepository

/**
 * Runs the sticky drink alert as a **foreground service** so the notification
 * cannot be swiped away or cleared. It lives from the moment a reminder fires
 * until a drink photo is verified (or reminders are turned off), at which point
 * [stop] removes it.
 *
 * Uses the `specialUse` foreground-service type: this is a user-facing reminder
 * that must stay visible until the user completes an action (photograph a drink),
 * which none of the standard FGS types describe.
 */
class DrinkAlertService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val repo = SettingsRepository(this)

        // Guard against START_STICKY resurrecting a stale alert: if we're no longer
        // waiting for a photo (already confirmed, or reminders turned off), don't
        // re-post — just stop cleanly.
        if (!repo.awaitingPhoto) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        // On a system-restart the intent is null; fall back to the saved level.
        val level = intent?.getIntExtra(EXTRA_LEVEL, 0) ?: repo.escalationLevel

        val notification = Notifications.buildDrinkAlert(this, level)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            // Android 14+ requires a foreground-service type.
            startForeground(
                Notifications.NOTIF_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(Notifications.NOTIF_ID, notification)
        }
        // Restart if the system kills us while still awaiting a photo.
        return START_STICKY
    }

    override fun onDestroy() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    companion object {
        private const val TAG = "DrinkAlertService"
        private const val EXTRA_LEVEL = "level"

        /**
         * Starts (or refreshes, when escalating) the sticky alert. Falls back to a
         * plain sticky notification if the OS refuses a background FGS start.
         */
        fun start(context: Context, escalationLevel: Int) {
            val intent = Intent(context, DrinkAlertService::class.java)
                .putExtra(EXTRA_LEVEL, escalationLevel)
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (e: Exception) {
                // e.g. ForegroundServiceStartNotAllowedException if the OS refuses a
                // background start. Degrade to a sticky (but on Android 14 swipeable)
                // notification so the alert is never silently lost.
                Log.w(TAG, "Foreground start refused; falling back to notification", e)
                Notifications.showDrinkAlert(context, escalationLevel)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, DrinkAlertService::class.java))
            // Also clear the fallback notification path, if it was used.
            Notifications.cancel(context)
        }
    }
}
