package com.nai.water

import android.app.Application
import com.nai.water.reminder.Notifications

class WaterApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Notifications.ensureChannels(this)
    }
}
