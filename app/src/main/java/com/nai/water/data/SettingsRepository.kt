package com.nai.water.data

import android.content.Context
import java.util.Calendar

/**
 * Persists the user [Settings] plus the small amount of runtime state the
 * alarm receivers need to read synchronously (whether we are currently waiting
 * for a drink photo, the deadline, escalation level, and the next reminder time).
 *
 * Backed by SharedPreferences so it can be read from a BroadcastReceiver without
 * coroutines.
 */
class SettingsRepository(context: Context) {

    private val prefs =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    var settings: Settings
        get() = Settings(
            enabled = prefs.getBoolean(K_ENABLED, false),
            startHour = prefs.getInt(K_START_H, 8),
            startMinute = prefs.getInt(K_START_M, 0),
            endHour = prefs.getInt(K_END_H, 22),
            endMinute = prefs.getInt(K_END_M, 0),
            intervalMinutes = prefs.getInt(K_INTERVAL, 60),
            randomize = prefs.getBoolean(K_RANDOM, true),
            jitterMinutes = prefs.getInt(K_JITTER, 15),
            responseWindowMinutes = prefs.getInt(K_RESPONSE, 3),
            reAlertMinutes = prefs.getInt(K_REALERT, 3),
        )
        set(value) {
            prefs.edit()
                .putBoolean(K_ENABLED, value.enabled)
                .putInt(K_START_H, value.startHour)
                .putInt(K_START_M, value.startMinute)
                .putInt(K_END_H, value.endHour)
                .putInt(K_END_M, value.endMinute)
                .putInt(K_INTERVAL, value.intervalMinutes)
                .putBoolean(K_RANDOM, value.randomize)
                .putInt(K_JITTER, value.jitterMinutes)
                .putInt(K_RESPONSE, value.responseWindowMinutes)
                .putInt(K_REALERT, value.reAlertMinutes)
                .apply()
        }

    /** True while a reminder has fired and we're still waiting for a drink photo. */
    var awaitingPhoto: Boolean
        get() = prefs.getBoolean(K_AWAITING, false)
        set(v) = prefs.edit().putBoolean(K_AWAITING, v).apply()

    /** Epoch millis by which the user should have photographed a drink. */
    var deadlineAt: Long
        get() = prefs.getLong(K_DEADLINE, 0L)
        set(v) = prefs.edit().putLong(K_DEADLINE, v).apply()

    /** Epoch millis of the next scheduled regular reminder (for display). */
    var nextReminderAt: Long
        get() = prefs.getLong(K_NEXT, 0L)
        set(v) = prefs.edit().putLong(K_NEXT, v).apply()

    /** How many times we've re-alerted for the current pending reminder. */
    var escalationLevel: Int
        get() = prefs.getInt(K_ESCALATION, 0)
        set(v) = prefs.edit().putInt(K_ESCALATION, v).apply()

    /** Count of drinks logged today. Use [addDrink]/[rolloverDrinks] to keep it
     * scoped to the current calendar day. */
    var drinksToday: Int
        get() = prefs.getInt(K_DRINKS, 0)
        set(v) = prefs.edit().putInt(K_DRINKS, v).apply()

    /** Resets the daily count to 0 if the stored day is no longer today. */
    fun rolloverDrinks() {
        val today = todayKey()
        if (prefs.getInt(K_DRINK_DAY, 0) != today) {
            prefs.edit().putInt(K_DRINK_DAY, today).putInt(K_DRINKS, 0).apply()
        }
    }

    /** Logs one drink, rolling the day over first if needed. */
    fun addDrink() {
        rolloverDrinks()
        drinksToday = drinksToday + 1
    }

    private fun todayKey(): Int {
        val c = Calendar.getInstance()
        return c.get(Calendar.YEAR) * 1000 + c.get(Calendar.DAY_OF_YEAR)
    }

    companion object {
        private const val PREFS = "water_prefs"
        private const val K_ENABLED = "enabled"
        private const val K_START_H = "start_h"
        private const val K_START_M = "start_m"
        private const val K_END_H = "end_h"
        private const val K_END_M = "end_m"
        private const val K_INTERVAL = "interval"
        private const val K_RANDOM = "random"
        private const val K_JITTER = "jitter"
        private const val K_RESPONSE = "response"
        private const val K_REALERT = "realert"
        private const val K_AWAITING = "awaiting"
        private const val K_DEADLINE = "deadline"
        private const val K_NEXT = "next"
        private const val K_ESCALATION = "escalation"
        private const val K_DRINKS = "drinks"
        private const val K_DRINK_DAY = "drink_day"
    }
}
