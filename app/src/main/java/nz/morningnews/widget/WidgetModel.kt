package nz.morningnews.widget

import nz.morningnews.data.IconCache
import nz.morningnews.data.Ranker
import nz.morningnews.data.SettingsStore
import nz.morningnews.data.TimeAgo
import nz.morningnews.data.Article
import nz.morningnews.data.Video
import nz.morningnews.data.VideoRanker
import java.time.ZoneId

/** Everything the home-screen widget shows, worked out in plain Kotlin so it can be unit tested. */
data class WidgetModel(
    /** "Updated 6:12am", "No internet · stories from 6:12am", or "" before the first fetch. */
    val status: String,
    /** The colour of each topic, in order, for the strip along the top. */
    val strip: List<Int>,
    /** The best stories, best first, topics taking turns. At most [MEDIUM_COUNT]. */
    val stories: List<Row>,
    /** What to say when there are no stories or videos to show, or null when there are. */
    val emptyText: String?,
    /** The best videos of the current channels, from different channels. At most [VideoRanker.WIDGET_TOTAL]. */
    val videos: List<Row> = emptyList(),
) {
    data class Row(
        /** The topic's name in capitals ("NZ POLITICS"), or [VIDEO_LABEL] for a video. */
        val topic: String,
        val colorIndex: Int,
        val title: String,
        /** "RNZ · 2h ago", or "1News · 2h ago" for a video. Only the medium size shows it. */
        val meta: String,
        val link: String,
        /** The website, for its saved icon, or null. */
        val host: String?,
        /** Shown in the tile when there's no icon. */
        val letter: String,
        /** The YouTube video, for its saved picture; null for a story. */
        val videoId: String? = null,
    ) {
        val isVideo: Boolean get() = videoId != null
    }

    /**
     * The rows one widget size shows, top to bottom (Figma "Widget · 1 · Videos
     * mixed in with the stories"). 4×4: story, story, video, story, story, video.
     * 4×2: story, video. A slot whose kind has run out takes the other kind, so
     * with no videos it's 5 stories (4×4) or 2 (4×2), as before videos.
     */
    fun rows(small: Boolean): List<Row> {
        val pattern = if (small) SMALL_PATTERN else MEDIUM_PATTERN
        val s = stories.iterator()
        val v = videos.iterator()
        val out = mutableListOf<Row>()
        for (wantsVideo in pattern) {
            val (first, second) = if (wantsVideo) v to s else s to v
            when {
                first.hasNext() -> out += first.next()
                second.hasNext() -> out += second.next()
            }
        }
        return out
    }

    companion object {
        /** Stories on the small (4×2) widget. */
        const val SMALL_COUNT = 2

        /** Stories on the medium (4×4) widget. */
        const val MEDIUM_COUNT = 5

        /** The label over a video row, in place of a topic name. */
        const val VIDEO_LABEL = "VIDEO"

        /** Which rows are videos (true), top to bottom. */
        private val SMALL_PATTERN = listOf(false, true)
        private val MEDIUM_PATTERN = listOf(false, false, true, false, false, true)

        fun build(
            settings: SettingsStore.Settings,
            saved: Map<String, List<Article>>,
            now: Long,
            zone: ZoneId = ZoneId.systemDefault(),
            savedVideos: Map<String, List<Video>> = emptyMap(),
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

            val videos = videoRows(settings, savedVideos, now)

            val updated = settings.lastUpdated
            val offline = settings.lastError != null
            val status = when {
                updated == null -> ""
                offline -> "No internet · stories from ${TimeAgo.clock(now, updated, zone)}"
                else -> "Updated ${TimeAgo.clock(now, updated, zone)}"
            }
            val emptyText = when {
                rows.isNotEmpty() || videos.isNotEmpty() -> null
                offline -> "No internet right now. Stories will appear once you're back online."
                updated == null -> "No stories yet. Tap See all to get the latest news."
                else -> "No stories from the last 3 days."
            }
            return WidgetModel(status, topics.map { it.colorIndex }, rows, emptyText, videos)
        }

        /** The 2 best videos, from 2 different channels; only the current channels count. */
        private fun videoRows(settings: SettingsStore.Settings, saved: Map<String, List<Video>>, now: Long): List<Row> {
            val current = settings.channels.associateBy { it.id }
            val mine = saved.filterKeys { it in current }
            return VideoRanker.best(mine, now, VideoRanker.WIDGET_TOTAL, VideoRanker.WIDGET_PER_CHANNEL).map { s ->
                val v = s.video
                val channel = v.channelName.ifBlank { current[v.channelId]?.name.orEmpty() }
                val age = TimeAgo.short(now, v.publishedAt)
                Row(
                    topic = VIDEO_LABEL,
                    colorIndex = 0,
                    title = v.title,
                    meta = listOf(channel, age).filter { it.isNotEmpty() }.joinToString(" · "),
                    link = v.link,
                    host = null,
                    letter = letterFor(channel),
                    videoId = v.videoId,
                )
            }
        }

        /** The website's first letter or digit, for the tile when it has no icon. */
        fun letterFor(source: String): String =
            source.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "•"
    }
}
