package com.nai.water.reminder

import com.nai.water.data.Settings
import java.util.Calendar
import java.util.TimeZone
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Unit tests for the pure scheduling math in [ReminderScheduler] — the trickiest
 * logic (jitter, daily-window clamping, and windows that cross midnight).
 *
 * A fixed UTC time zone is pinned so expected millis are deterministic on any
 * machine/CI.
 */
class ReminderSchedulerTest {

    private lateinit var savedTz: TimeZone

    @Before
    fun setUp() {
        savedTz = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
    }

    @After
    fun tearDown() {
        TimeZone.setDefault(savedTz)
    }

    /** Millis for a given wall-clock time on 2026-01-15 (a Thursday) in UTC. */
    private fun at(hour: Int, minute: Int, day: Int = 15): Long =
        Calendar.getInstance().apply {
            clear()
            set(2026, Calendar.JANUARY, day, hour, minute, 0)
        }.timeInMillis

    private fun daytime() = Settings(
        enabled = true, startHour = 8, startMinute = 0, endHour = 22, endMinute = 0,
        intervalMinutes = 60, randomize = false,
    )

    private fun overnight() = Settings(
        enabled = true, startHour = 22, startMinute = 0, endHour = 6, endMinute = 0,
        intervalMinutes = 60, randomize = false,
    )

    // --- daytime window ------------------------------------------------------

    @Test
    fun daytime_insideWindow_isUnchanged() {
        val t = at(12, 30)
        assertEquals(t, ReminderScheduler.clampToWindow(daytime(), t))
    }

    @Test
    fun daytime_beforeStart_movesToStart() {
        val result = ReminderScheduler.clampToWindow(daytime(), at(6, 0))
        assertEquals(at(8, 0), result)
    }

    @Test
    fun daytime_afterEnd_movesToNextDayStart() {
        val result = ReminderScheduler.clampToWindow(daytime(), at(23, 0))
        assertEquals(at(8, 0, day = 16), result)
    }

    // --- overnight window (crosses midnight) ---------------------------------

    @Test
    fun overnight_lateEvening_isInside() {
        val t = at(23, 0)
        assertEquals(t, ReminderScheduler.clampToWindow(overnight(), t))
    }

    @Test
    fun overnight_earlyMorning_isInside() {
        val t = at(3, 0)
        assertEquals(t, ReminderScheduler.clampToWindow(overnight(), t))
    }

    @Test
    fun overnight_daytimeGap_movesToEveningStart() {
        // Noon is outside a 22:00–06:00 window -> next active is tonight's 22:00.
        val result = ReminderScheduler.clampToWindow(overnight(), at(12, 0))
        assertEquals(at(22, 0), result)
    }

    // --- computeNextTime ------------------------------------------------------

    @Test
    fun computeNextTime_addsIntervalWhenInsideWindow() {
        val from = at(12, 0)
        val next = ReminderScheduler.computeNextTime(daytime(), from)
        assertEquals(at(13, 0), next) // +60 min, still inside
    }

    @Test
    fun computeNextTime_neverSchedulesInThePast() {
        val from = at(12, 0)
        val next = ReminderScheduler.computeNextTime(daytime(), from)
        assertTrue("next must be in the future", next > from)
    }

    @Test
    fun computeNextTime_jitterStaysWithinBounds() {
        val s = daytime().copy(randomize = true, jitterMinutes = 15)
        val from = at(12, 0)
        repeat(50) {
            val next = ReminderScheduler.computeNextTime(s, from)
            // interval 60 ± 15 -> between 45 and 75 minutes ahead.
            val deltaMin = (next - from) / 60_000L
            assertTrue("delta was $deltaMin", deltaMin in 45..75)
        }
    }
}
