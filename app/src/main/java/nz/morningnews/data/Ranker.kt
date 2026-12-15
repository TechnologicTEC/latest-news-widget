package nz.morningnews.data

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.min

/**
 * Orders stories. Google News has no popularity data, so "popular" is estimated:
 * score = how fresh it is + how high Google ranked it + how many other outlets
 * ran the same story (found by matching similar headlines).
 */
object Ranker {

    data class Scored(val article: Article, val score: Double, val outlets: Int)

    private const val HOUR = 3_600_000.0

    /** How many stories the app shows under each topic. */
    const val FEED_PER_TOPIC = 5

    /** Stories for one topic: near-duplicates folded together, best first, at most [cap]. */
    fun forTopic(articles: List<Article>, now: Long, cap: Int = FEED_PER_TOPIC): List<Scored> {
        val unique = articles.distinctBy { it.link }
        val clusters = cluster(unique)
        return clusters
            .map { group ->
                val lead = group.minBy { it.feedRank }
                val outlets = group.map { it.source.lowercase() }.distinct().size
                Scored(lead, score(lead, outlets, now), outlets)
            }
            .sortedByDescending { it.score }
            .take(cap)
    }

    /**
     * Stories for the widget, [total] in all. Topics take turns so the widget shows
     * as many different topics as it can: first each topic's best story (best
     * first), then each topic's second-best, never more than [perTopic] from one
     * topic. The same story under two topics is shown once.
     */
    fun forWidget(
        byTopic: Map<String, List<Scored>>,
        total: Int = 5,
        perTopic: Int = 2,
    ): List<Scored> {
        val picked = mutableListOf<Scored>()
        val cursor = byTopic.mapValues { 0 }.toMutableMap()
        for (round in 0 until perTopic) {
            val candidates = byTopic.mapNotNull { (topic, list) ->
                var i = cursor.getValue(topic)
                while (i < list.size && isDuplicate(list[i], picked)) i++
                cursor[topic] = i + 1
                list.getOrNull(i)
            }.sortedByDescending { it.score }
            for (s in candidates) {
                if (picked.size >= total) return picked
                if (!isDuplicate(s, picked)) picked += s
            }
        }
        return picked
    }

    private fun isDuplicate(s: Scored, picked: List<Scored>) =
        picked.any { it.article.link == s.article.link || similar(it.article.title, s.article.title) }

    fun score(a: Article, outlets: Int, now: Long): Double {
        val ageHours = a.publishedAt?.let { ((now - it) / HOUR).coerceAtLeast(0.0) } ?: 24.0
        val recency = exp(-ageHours / 12.0)
        val relevance = 1.0 / (1.0 + a.feedRank / 5.0)
        val coverage = min(ln(outlets.coerceAtLeast(1).toDouble()) / ln(6.0), 1.0)
        return 0.45 * recency + 0.35 * relevance + 0.20 * coverage
    }

    /** Groups articles whose headlines are about the same story. */
    fun cluster(articles: List<Article>): List<List<Article>> {
        val groups = mutableListOf<MutableList<Article>>()
        val keys = mutableListOf<Set<String>>()
        for (a in articles) {
            val k = tokens(a.title)
            val i = keys.indexOfFirst { similar(it, k) }
            if (i >= 0) groups[i] += a else { groups += mutableListOf(a); keys += k }
        }
        return groups
    }

    fun similar(a: String, b: String): Boolean = similar(tokens(a), tokens(b))

    private fun similar(a: Set<String>, b: Set<String>): Boolean {
        if (a.isEmpty() || b.isEmpty()) return false
        if (a.size < 3 || b.size < 3) return a == b
        val common = a.intersect(b).size.toDouble()
        return common / a.union(b).size >= 0.5
    }

    fun tokens(title: String): Set<String> =
        title.lowercase()
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .split(' ')
            .filter { it.length >= 3 && it !in STOP_WORDS }
            .toSet()

    private val STOP_WORDS = setOf(
        "the", "and", "for", "with", "from", "that", "this", "after", "over", "into", "about",
        "his", "her", "their", "its", "are", "was", "were", "has", "have", "had", "will", "but",
        "not", "you", "your", "our", "out", "new", "says", "say", "said", "what", "how", "why",
        "who", "when", "more", "than", "just", "all", "can", "now", "amid", "as", "at",
    )
}
