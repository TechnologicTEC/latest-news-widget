package nz.morningnews.data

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
}
