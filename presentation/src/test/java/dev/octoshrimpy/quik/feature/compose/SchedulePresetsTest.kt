package dev.octoshrimpy.quik.feature.compose

import dev.octoshrimpy.quik.feature.compose.SchedulePresets.DayBucket
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class SchedulePresetsTest {

    private fun calendarAt(
        year: Int,
        monthZeroBased: Int,
        day: Int,
        hourOfDay: Int,
        minute: Int,
        second: Int = 0
    ): Calendar {
        return Calendar.getInstance(TimeZone.getTimeZone("America/New_York")).apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, monthZeroBased)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, hourOfDay)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, second)
            set(Calendar.MILLISECOND, 0)
        }
    }

    @Test
    fun buildPresets_earlyMorning_returnsMorningAfternoonAndLateAfternoonToday() {
        val now = calendarAt(2026, Calendar.OCTOBER, 12, 6, 30)
        val presets = SchedulePresets.buildPresets(now)

        assertEquals(3, presets.size)
        assertEquals(listOf(8, 13, 17), presets.map { it.hourOfDay })
        assertEquals(
            listOf(DayBucket.LATER_TODAY, DayBucket.LATER_TODAY, DayBucket.LATER_TODAY),
            presets.map { it.bucket }
        )
        presets.forEach { preset ->
            assertTrue(preset.timeInMillis > now.timeInMillis)
        }
    }

    @Test
    fun buildPresets_midMorning_returnsAfternoonEveningTonight() {
        val now = calendarAt(2026, Calendar.OCTOBER, 12, 9, 45)
        val presets = SchedulePresets.buildPresets(now)

        assertEquals(3, presets.size)
        assertEquals(listOf(13, 17, 21), presets.map { it.hourOfDay })
        assertEquals(
            listOf(DayBucket.LATER_TODAY, DayBucket.LATER_TODAY, DayBucket.LATER_TONIGHT),
            presets.map { it.bucket }
        )
    }

    @Test
    fun buildPresets_afternoon_rollsThirdOptionIntoTomorrowMorning() {
        val now = calendarAt(2026, Calendar.OCTOBER, 12, 14, 10)
        val presets = SchedulePresets.buildPresets(now)

        assertEquals(3, presets.size)
        assertEquals(listOf(17, 21, 8), presets.map { it.hourOfDay })
        assertEquals(
            listOf(DayBucket.LATER_TODAY, DayBucket.LATER_TONIGHT, DayBucket.TOMORROW),
            presets.map { it.bucket }
        )
    }

    @Test
    fun buildPresets_withinLeadTimeBuffer_skipsImminentSlot() {
        // 4:50 PM is only 10 minutes before 5:00 PM (< 15 min lead buffer), so 5:00 PM is skipped
        val now = calendarAt(2026, Calendar.OCTOBER, 12, 16, 50)
        val presets = SchedulePresets.buildPresets(now)

        assertEquals(3, presets.size)
        assertEquals(listOf(21, 8, 13), presets.map { it.hourOfDay })
        assertEquals(
            listOf(DayBucket.LATER_TONIGHT, DayBucket.TOMORROW, DayBucket.TOMORROW),
            presets.map { it.bucket }
        )
    }

    @Test
    fun buildPresets_lateNightAndYearRollover_returnsThreeTomorrowSlotsInNewYear() {
        val now = calendarAt(2026, Calendar.DECEMBER, 31, 22, 15, second = 42)
        val presets = SchedulePresets.buildPresets(now)

        assertEquals(3, presets.size)
        assertEquals(listOf(8, 13, 17), presets.map { it.hourOfDay })
        assertEquals(
            listOf(DayBucket.TOMORROW, DayBucket.TOMORROW, DayBucket.TOMORROW),
            presets.map { it.bucket }
        )

        val firstCal = (now.clone() as Calendar).apply { timeInMillis = presets[0].timeInMillis }
        assertEquals(2027, firstCal.get(Calendar.YEAR))
        assertEquals(Calendar.JANUARY, firstCal.get(Calendar.MONTH))
        assertEquals(1, firstCal.get(Calendar.DAY_OF_MONTH))
        assertEquals(8, firstCal.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, firstCal.get(Calendar.MINUTE))
        assertEquals(0, firstCal.get(Calendar.SECOND))
    }
}
