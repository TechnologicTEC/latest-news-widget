package nz.morningnews

import android.content.Context
import android.content.pm.ApplicationInfo
import android.util.Log
import android.util.Xml
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import nz.morningnews.data.AddChannelResult
import nz.morningnews.data.ArticleStore
import nz.morningnews.data.ChannelAdder
import nz.morningnews.data.ChannelEditor
import nz.morningnews.data.AtomParser
import nz.morningnews.data.ChannelFinder
import nz.morningnews.data.GoogleNewsRssSource
import nz.morningnews.data.IconCache
import nz.morningnews.data.Refresher
import nz.morningnews.data.Region
import nz.morningnews.data.RssParser
import nz.morningnews.data.SettingsStore
import nz.morningnews.data.Topic
import nz.morningnews.data.TopicEditor
import nz.morningnews.data.ThumbCache
import nz.morningnews.data.UrlConnectionHttp
import nz.morningnews.data.VideoRanker
import nz.morningnews.data.VideoStore
import nz.morningnews.data.YouTubeRssSource
import nz.morningnews.widget.NewsWidget
import nz.morningnews.work.Scheduler
import java.io.File

private val Context.settingsDataStore by preferencesDataStore(name = "settings")

/** The app's shared pieces, made once per process and used by the app, the jobs and the widget. */
class Services private constructor(private val context: Context) {
    private val http = UrlConnectionHttp()
    val settings = SettingsStore(context.settingsDataStore)
    val articles = ArticleStore(File(context.filesDir, "articles.json"))
    val icons = IconCache(File(context.filesDir, "icons"), http)
    val videos = VideoStore(File(context.filesDir, "videos.json"))
    val thumbs = ThumbCache(File(context.filesDir, "thumbs"), http)
    private val videoSource = YouTubeRssSource(http, AtomParser { Xml.newPullParser() })

    private val channelAdder = ChannelAdder(settings, ChannelFinder(http, videoSource)::find)

    val refresher = Refresher(
        settings = settings,
        articles = articles,
        source = GoogleNewsRssSource(http, RssParser { Xml.newPullParser() }),
        icons = icons,
        onChanged = {
            NewsWidget.updateAll(context)
            logVideos()
        },
        video = Refresher.VideoParts(videoSource, videos, thumbs),
    )

    /** Debug builds only: lists the saved videos, best first, in logcat (tag LatestNews). */
    private suspend fun logVideos() {
        if (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0) return
        val now = System.currentTimeMillis()
        val saved = withContext(Dispatchers.IO) { videos.load() }
        val best = VideoRanker.best(saved, now)
        val lines = best.mapIndexed { i, s ->
            val v = s.video
            val hours = v.publishedAt?.let { (now - it) / 3_600_000 }
            "${i + 1}. ${v.channelName} · ${hours}h ago · ${v.views} views · ${"%.2f".format(s.score)} · ${v.title}" +
                if (thumbs.file(v.videoId) != null) " [picture]" else ""
        }
        Log.d("LatestNews", "Videos, best first (${saved.values.sumOf { it.size }} saved):\n" + lines.joinToString("\n"))
    }

    /** Lives as long as the app's process, so a refresh isn't cut short by turning the phone. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Fetches new stories, and new videos, if the saved ones are over an hour old. */
    fun refreshIfStale() {
        scope.launch { refresher.refreshIfStale()?.let(::logOutcome) }
    }

    /**
     * Fetches new stories now (the Refresh button, or after a topic changes).
     * If a refresh is already running, this one runs straight after it.
     */
    fun refreshNow() {
        scope.launch { logOutcome(refresher.refresh()) }
    }

    /** Debug builds only: how the last fetch went, in logcat (tag LatestNews). */
    private fun logOutcome(o: Refresher.Outcome) {
        if (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0) return
        Log.d(
            "LatestNews",
            "Fetch: ${o.updated.size} topics updated, ${o.failed.size} failed; " +
                "${o.videosUpdated.size} channels updated, ${o.videosFailed.size} failed" +
                (o.videoError?.let { " ($it)" } ?: ""),
        )
    }

    /** Adds a topic ([before] is null) or saves changes to one, then fetches if its search changed. */
    fun saveTopic(before: Topic?, name: String, query: String, region: Region) {
        scope.launch {
            val topics = settings.current().topics
            val updated = if (before == null) {
                if (!TopicEditor.canAdd(topics) || name.isBlank()) return@launch
                TopicEditor.add(topics, name, query, region)
            } else {
                if (name.isBlank()) return@launch
                TopicEditor.update(topics, before.id, name, query, region)
            }
            settings.setTopics(updated)
            val after = if (before == null) updated.last() else updated.first { it.id == before.id }
            // Only the news changed, so the videos (about 2 minutes from YouTube) aren't fetched again.
            if (TopicEditor.needsFetch(before, after)) refresher.refresh(videos = false) else NewsWidget.updateAll(context)
        }
    }

    /**
     * Settings → Add a channel: finds the channel behind a pasted YouTube link
     * and adds it, then fetches its videos. Waits for YouTube's answer.
     */
    suspend fun addChannel(pasted: String): AddChannelResult {
        val result = channelAdder.add(pasted)
        if (result is AddChannelResult.Added) scope.launch { logOutcome(refresher.refresh()) }
        return result
    }

    fun removeChannel(id: String) {
        scope.launch {
            settings.setChannels(ChannelEditor.remove(settings.current().channels, id))
            NewsWidget.updateAll(context)
        }
    }

    fun removeTopic(id: String) {
        scope.launch {
            settings.setTopics(TopicEditor.remove(settings.current().topics, id))
            NewsWidget.updateAll(context)
        }
    }

    fun setWakeMinutes(minutes: Int) {
        scope.launch {
            settings.setWakeMinutes(minutes)
            Scheduler.armMorningAlarm(context, minutes)
        }
    }

    /**
     * Sets up the regular background fetch and the morning alarm. Safe to call
     * often: it replaces what was there. [done] runs once it's finished.
     */
    fun scheduleAll(done: () -> Unit = {}) {
        scope.launch {
            try {
                Scheduler.schedulePeriodic(context)
                Scheduler.armMorningAlarm(context, settings.current().wakeMinutes)
            } finally {
                done()
            }
        }
    }

    companion object {
        @Volatile private var instance: Services? = null

        fun get(context: Context): Services =
            instance ?: synchronized(this) {
                instance ?: Services(context.applicationContext).also { instance = it }
            }
    }
}
