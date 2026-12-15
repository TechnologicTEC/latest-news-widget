package nz.morningnews.data

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Plain-words ages: "2 hours ago" in the app, "2h ago" in the widget. */
object TimeAgo {
    private const val MIN = 60_000L
    private const val HOUR = 60 * MIN
    private const val DAY = 24 * HOUR

    fun long(now: Long, then: Long?): String {
        if (then == null) return ""
        val d = (now - then).coerceAtLeast(0)
        return when {
            d < 2 * MIN -> "just now"
            d < HOUR -> "${d / MIN} minutes ago"
            d < 2 * HOUR -> "1 hour ago"
            d < DAY -> "${d / HOUR} hours ago"
            d < 2 * DAY -> "yesterday"
            else -> "${d / DAY} days ago"
        }
    }

    fun short(now: Long, then: Long?): String {
        if (then == null) return ""
        val d = (now - then).coerceAtLeast(0)
        return when {
            d < 2 * MIN -> "just now"
            d < HOUR -> "${d / MIN}m ago"
            d < DAY -> "${d / HOUR}h ago"
            else -> "${d / DAY}d ago"
        }
    }

    private val TIME = DateTimeFormatter.ofPattern("h:mma", Locale.ENGLISH)
    private val DATE = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)

    /**
     * A clock time for "Updated 6:12am": "6:12am" today ("6:12am today" if
     * [sayToday]), "yesterday 6:12am", or "12 Dec 6:12am".
     */
    fun clock(now: Long, then: Long, zone: ZoneId = ZoneId.systemDefault(), sayToday: Boolean = false): String {
        val t = Instant.ofEpochMilli(then).atZone(zone)
        val days = ChronoUnit.DAYS.between(t.toLocalDate(), Instant.ofEpochMilli(now).atZone(zone).toLocalDate())
        val time = TIME.format(t).lowercase(Locale.ENGLISH)
        return when (days) {
            0L -> if (sayToday) "$time today" else time
            1L -> "yesterday $time"
            else -> "${DATE.format(t)} $time"
        }
    }
}
