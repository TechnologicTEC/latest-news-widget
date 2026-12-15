package nz.morningnews.ui

import nz.morningnews.data.Article
import nz.morningnews.data.Ranker
import nz.morningnews.data.SettingsStore
import nz.morningnews.data.TimeAgo
import nz.morningnews.data.Topic
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Everything the feed screen shows, worked out in plain Kotlin so it can be unit tested. */
data class FeedModel(
    /** "Tuesday 15 December". */
    val date: String,
    /** "Updated 6:12am", or "Getting new stories…" while refreshing. */
    val status: String,
    /** The yellow notice when the last refresh failed, or null. */
    val notice: String?,
    val sections: List<Section>,
) {
    data class Section(val topic: Topic, val stories: List<Article>, val emptyText: String)

    companion object {
        private val DATE = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH)

        fun build(
            settings: SettingsStore.Settings,
            saved: Map<String, List<Article>>,
            refreshing: Boolean,
            now: Long,
            zone: ZoneId = ZoneId.systemDefault(),
        ): FeedModel {
            val updated = settings.lastUpdated
            val sections = settings.topics.map { t ->
                FeedModel.Section(
                    topic = t,
                    stories = Ranker.forTopic(saved[t.id].orEmpty(), now).map { it.article },
                    emptyText = if (refreshing) "Getting the latest stories…" else "No stories from the last 3 days.",
                )
            }
            val hasStories = sections.any { it.stories.isNotEmpty() }
            val notice = when {
                refreshing || settings.lastError == null -> null
                hasStories && updated != null ->
                    "No internet right now. These stories are from ${TimeAgo.clock(now, updated, zone, sayToday = true)}."
                else -> "No internet right now. Stories will appear once you're back online."
            }
            return FeedModel(
                date = DATE.format(Instant.ofEpochMilli(now).atZone(zone)),
                status = when {
                    refreshing -> "Getting new stories…"
                    updated != null -> "Updated ${TimeAgo.clock(now, updated, zone)}"
                    else -> ""
                },
                notice = notice,
                sections = sections,
            )
        }
    }
}
