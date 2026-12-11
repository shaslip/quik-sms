package dev.octoshrimpy.quik.feature.compose

import java.util.Calendar

object SchedulePresets {

    enum class DayBucket {
        LATER_TODAY,
        LATER_TONIGHT,
        TOMORROW
    }

    data class Preset(
        val bucket: DayBucket,
        val hourOfDay: Int,
        val timeInMillis: Long
    )

    private val ANCHOR_HOURS = intArrayOf(8, 13, 17, 21)
    private const val TONIGHT_START_HOUR = 20
    private const val DEFAULT_MIN_LEAD_MINUTES = 15
    private const val DEFAULT_PRESET_COUNT = 3

    fun buildPresets(
        now: Calendar = Calendar.getInstance(),
        count: Int = DEFAULT_PRESET_COUNT,
        minLeadMinutes: Int = DEFAULT_MIN_LEAD_MINUTES
    ): List<Preset> {
        if (count <= 0) return emptyList()

        val minTargetMillis = now.timeInMillis + minLeadMinutes * 60_000L
        val presets = ArrayList<Preset>(count)

        for (dayOffset in 0..1) {
            for (hour in ANCHOR_HOURS) {
                if (presets.size >= count) return presets

                val candidate = (now.clone() as Calendar).apply {
                    add(Calendar.DATE, dayOffset)
                    set(Calendar.HOUR_OF_DAY, hour)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }

                if (candidate.timeInMillis >= minTargetMillis) {
                    val bucket = when {
                        dayOffset > 0 -> DayBucket.TOMORROW
                        hour >= TONIGHT_START_HOUR -> DayBucket.LATER_TONIGHT
                        else -> DayBucket.LATER_TODAY
                    }
                    presets.add(
                        Preset(
                            bucket = bucket,
                            hourOfDay = hour,
                            timeInMillis = candidate.timeInMillis
                        )
                    )
                }
            }
        }

        return presets
    }
}
