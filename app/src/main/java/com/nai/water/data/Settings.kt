package com.nai.water.data

/**
 * User-configurable reminder schedule.
 *
 * Reminders fire roughly every [intervalMinutes] within the active window
 * [startHour]:[startMinute]..[endHour]:[endMinute]. When [randomize] is on, each
 * reminder time is shifted by a random offset of up to +/- [jitterMinutes].
 *
 * After a reminder fires the user has [responseWindowMinutes] to photograph a drink.
 * If they miss it, the app re-alerts every [reAlertMinutes] until a drink photo is
 * verified, at which point the timer resets and the next reminder is scheduled.
 */
data class Settings(
    val enabled: Boolean = false,
    val startHour: Int = 8,
    val startMinute: Int = 0,
    val endHour: Int = 22,
    val endMinute: Int = 0,
    val intervalMinutes: Int = 60,
    val randomize: Boolean = true,
    val jitterMinutes: Int = 15,
    val responseWindowMinutes: Int = 3,
    val reAlertMinutes: Int = 3,
)
