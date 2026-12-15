package nz.morningnews.work

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** When the morning refresh should start: a set time before the reader wakes up. */
object MorningTime {

    /**
     * Starts this long before the wake-up time. Android may deliver this kind of
     * alarm up to an hour late (seen in `dumpsys alarm`: window=+1h), so 75
     * minutes means stories are ready at least 15 minutes before waking.
     */
    const val LEAD_MINUTES = 75L

    /**
     * The next time to fetch for a wake-up time of [wakeMinutes] after midnight:
     * today if that's still ahead (by at least a minute), otherwise tomorrow.
     * Uses the phone's time zone, so summer time is handled.
     */
    fun next(now: Long, wakeMinutes: Int, zone: ZoneId = ZoneId.systemDefault()): Long {
        val nowZ = Instant.ofEpochMilli(now).atZone(zone)
        val wake = LocalTime.of(wakeMinutes / 60 % 24, wakeMinutes % 60)
        fun on(day: ZonedDateTime) = day.toLocalDate().atTime(wake).atZone(zone).minusMinutes(LEAD_MINUTES)
        var at = on(nowZ)
        if (!at.isAfter(nowZ.plusMinutes(1))) at = on(nowZ.plusDays(1))
        return at.toInstant().toEpochMilli()
    }
}
