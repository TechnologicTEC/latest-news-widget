package nz.morningnews.data

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max

/**
 * Orders videos. "Best" mixes how new a video is, how well it's doing for its
 * own channel (views per hour against the channel's usual, so a big channel
 * doesn't always win), and its place in the channel's feed. Channels take turns.
 */
object VideoRanker {

    data class Scored(val video: Video, val score: Double)

    private const val HOUR = 3_600_000.0
    private const val DAY = 24 * HOUR

    /** Videos in the app: up to 10, at most 3 from one channel. */
    const val APP_TOTAL = 10
    const val APP_PER_CHANNEL = 3

    /** Videos the app shows before "More videos". */
    const val APP_FIRST = 3

    /** Videos on the widget: up to 2, from 2 different channels. */
    const val WIDGET_TOTAL = 2
    const val WIDGET_PER_CHANNEL = 1

    /** Videos from the last 7 days; a quiet channel with none gets up to 14 days. */
    const val RECENT_DAYS = 7
    const val QUIET_DAYS = 14

    /** One channel's videos, best first: recent ones only, or slightly older ones if it's been quiet. */
    fun forChannel(videos: List<Video>, now: Long): List<Scored> {
        val unique = videos.distinctBy { it.videoId }
        fun within(days: Int) = unique.filter { v -> v.publishedAt != null && now - v.publishedAt in 0..(days * DAY).toLong() }
        val pool = within(RECENT_DAYS).ifEmpty { within(QUIET_DAYS) }
        val speeds = pool.mapNotNull { speed(it, now) }.sorted()
        val usual = if (speeds.isEmpty()) null else speeds[speeds.size / 2]
        return pool.map { Scored(it, score(it, usual, now)) }.sortedByDescending { it.score }
    }

    /**
     * The best videos across channels, [total] in all. Channels take turns, as in
     * [Ranker.forWidget]: each channel's best first (best of those first), then
     * each one's second-best, never more than [perChannel] from one channel.
     */
    fun best(
        byChannel: Map<String, List<Video>>,
        now: Long,
        total: Int = APP_TOTAL,
        perChannel: Int = APP_PER_CHANNEL,
    ): List<Scored> {
        val ranked = byChannel.mapValues { (_, list) -> forChannel(list, now) }
        val picked = mutableListOf<Scored>()
        val seen = HashSet<String>()
        for (round in 0 until perChannel) {
            val candidates = ranked.values
                .mapNotNull { it.getOrNull(round) }
                .sortedByDescending { it.score }
            for (s in candidates) {
                if (picked.size >= total) return picked
                if (seen.add(s.video.videoId)) picked += s
            }
        }
        return picked
    }

    /** Views per hour since it was posted (counting at least 6 hours, so a brand-new video isn't over-rated). */
    private fun speed(v: Video, now: Long): Double? {
        val views = v.views ?: return null
        val published = v.publishedAt ?: return null
        val hours = max((now - published) / HOUR, 6.0)
        return views / hours
    }

    fun score(v: Video, usualSpeed: Double?, now: Long): Double {
        val ageHours = v.publishedAt?.let { ((now - it) / HOUR).coerceAtLeast(0.0) } ?: 72.0
        val recency = exp(-ageHours / 48.0)
        val s = speed(v, now)
        // 0.5 for a usual video, 1 for 4× the channel's usual, 0 for a quarter of it.
        val doingWell = if (s == null || usualSpeed == null || usualSpeed <= 0.0 || s <= 0.0) {
            0.5
        } else {
            (0.5 + ln(s / usualSpeed) / ln(4.0) * 0.5).coerceIn(0.0, 1.0)
        }
        val place = 1.0 / (1.0 + v.feedRank / 5.0)
        return 0.5 * recency + 0.3 * doingWell + 0.2 * place
    }
}
