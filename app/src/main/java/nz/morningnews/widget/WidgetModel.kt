package nz.morningnews.widget

import nz.morningnews.data.IconCache
import nz.morningnews.data.Ranker
import nz.morningnews.data.SettingsStore
import nz.morningnews.data.TimeAgo
import nz.morningnews.data.Article
import java.time.ZoneId

/** Everything the home-screen widget shows, worked out in plain Kotlin so it can be unit tested. */
data class WidgetModel(
    /** "Updated 6:12am", "No internet · stories from 6:12am", or "" before the first fetch. */
    val status: String,
    /** The colour of each topic, in order, for the strip along the top. */
    val strip: List<Int>,
    /** The best stories, best first, topics taking turns. At most [MEDIUM_COUNT]. */
    val rows: List<Row>,
    /** What to say when there are no stories to show, or null when there are. */
    val emptyText: String?,
) {
    data class Row(
        /** The topic's name in capitals: "NZ POLITICS". */
        val topic: String,
        val colorIndex: Int,
        val title: String,
        /** "RNZ · 2h ago". Only the medium size shows it. */
        val meta: String,
        val link: String,
        /** The website, for its saved icon, or null. */
        val host: String?,
        /** Shown in the tile when there's no icon. */
        val letter: String,
    )

    companion object {
        /** Stories on the small (4×2) widget. */
        const val SMALL_COUNT = 2

        /** Stories on the medium (4×4) widget. */
        const val MEDIUM_COUNT = 5

        fun build(
            settings: SettingsStore.Settings,
            saved: Map<String, List<Article>>,
            now: Long,
            zone: ZoneId = ZoneId.systemDefault(),
        ): WidgetModel {
            val topics = settings.topics
            val byTopic = LinkedHashMap<String, List<Ranker.Scored>>()
            topics.forEach { t -> byTopic[t.id] = Ranker.forTopic(saved[t.id].orEmpty(), now) }
            val topicById = topics.associateBy { it.id }

            val rows = Ranker.forWidget(byTopic, total = MEDIUM_COUNT).mapNotNull { s ->
                val a = s.article
                val topic = topicById[a.topicId] ?: return@mapNotNull null
                val age = TimeAgo.short(now, a.publishedAt)
                Row(
                    topic = topic.name.uppercase(),
                    colorIndex = topic.colorIndex,
                    title = a.title,
                    meta = if (age.isEmpty()) a.source else "${a.source} · $age",
                    link = a.link,
                    host = IconCache.hostOf(a.sourceUrl),
                    letter = letterFor(a.source),
                )
            }

            val updated = settings.lastUpdated
            val offline = settings.lastError != null
            val status = when {
                updated == null -> ""
                offline -> "No internet · stories from ${TimeAgo.clock(now, updated, zone)}"
                else -> "Updated ${TimeAgo.clock(now, updated, zone)}"
            }
            val emptyText = when {
                rows.isNotEmpty() -> null
                offline -> "No internet right now. Stories will appear once you're back online."
                updated == null -> "No stories yet. Tap See all to get the latest news."
                else -> "No stories from the last 3 days."
            }
            return WidgetModel(status, topics.map { it.colorIndex }, rows, emptyText)
        }

        /** The website's first letter or digit, for the tile when it has no icon. */
        fun letterFor(source: String): String =
            source.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "•"
    }
}
