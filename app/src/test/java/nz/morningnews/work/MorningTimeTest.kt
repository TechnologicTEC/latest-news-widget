package nz.morningnews.work

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

class MorningTimeTest {

    private val nz = ZoneId.of("Pacific/Auckland")
    private fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int) =
        ZonedDateTime.of(y, mo, d, h, mi, 0, 0, nz).toInstant().toEpochMilli()
    private fun show(ms: Long) = Instant.ofEpochMilli(ms).atZone(nz).toLocalDateTime().toString()

    @Test
    fun `fetches 75 minutes before waking, later today if still ahead`() {
        assertEquals("2026-12-16T05:45", show(MorningTime.next(at(2026, 12, 16, 1, 0), 7 * 60, nz)))
    }

    @Test
    fun `moves to tomorrow once today's time has passed`() {
        assertEquals("2026-12-16T05:15", show(MorningTime.next(at(2026, 12, 15, 23, 0), 6 * 60 + 30, nz)))
        assertEquals("2026-12-17T05:45", show(MorningTime.next(at(2026, 12, 16, 5, 45), 7 * 60, nz)))
    }

    @Test
    fun `an early wake-up time can fall the evening before`() {
        // Waking at 12:20am means fetching at 11:05pm.
        assertEquals("2026-12-15T23:05", show(MorningTime.next(at(2026, 12, 15, 22, 0), 20, nz)))
    }

    @Test
    fun `keeps the clock time across the change to summer time`() {
        // NZ summer time starts on 27 Sep 2026 at 2am.
        assertEquals("2026-09-27T05:45", show(MorningTime.next(at(2026, 9, 26, 22, 0), 7 * 60, nz)))
    }
}
