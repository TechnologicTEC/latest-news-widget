package nz.morningnews.data

import org.junit.Assert.assertEquals
import org.junit.Test

class TimeAgoTest {
    private val now = 1_800_000_000_000L
    private val min = 60_000L
    private val hour = 60 * min

    @Test
    fun `long form`() {
        assertEquals("just now", TimeAgo.long(now, now - 30_000))
        assertEquals("5 minutes ago", TimeAgo.long(now, now - 5 * min))
        assertEquals("1 hour ago", TimeAgo.long(now, now - 70 * min))
        assertEquals("3 hours ago", TimeAgo.long(now, now - 3 * hour))
        assertEquals("yesterday", TimeAgo.long(now, now - 30 * hour))
        assertEquals("3 days ago", TimeAgo.long(now, now - 72 * hour))
        assertEquals("", TimeAgo.long(now, null))
    }

    @Test
    fun `short form`() {
        assertEquals("5m ago", TimeAgo.short(now, now - 5 * min))
        assertEquals("2h ago", TimeAgo.short(now, now - 2 * hour))
        assertEquals("2d ago", TimeAgo.short(now, now - 50 * hour))
    }

    @Test
    fun `future dates read as just now`() {
        assertEquals("just now", TimeAgo.long(now, now + hour))
    }

    @Test
    fun `clock time says the day when it isn't today`() {
        val zone = java.time.ZoneId.of("Pacific/Auckland")
        val at = { d: Int, h: Int, m: Int ->
            java.time.ZonedDateTime.of(2026, 12, d, h, m, 0, 0, zone).toInstant().toEpochMilli()
        }
        assertEquals("6:12am", TimeAgo.clock(at(15, 9, 0), at(15, 6, 12), zone))
        assertEquals("12:05pm", TimeAgo.clock(at(15, 13, 0), at(15, 12, 5), zone))
        assertEquals("yesterday 9:40pm", TimeAgo.clock(at(15, 6, 0), at(14, 21, 40), zone))
        assertEquals("12 Dec 6:12am", TimeAgo.clock(at(15, 6, 0), at(12, 6, 12), zone))
    }
}
