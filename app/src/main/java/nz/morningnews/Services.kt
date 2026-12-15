package nz.morningnews

import android.content.Context
import android.util.Xml
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import nz.morningnews.data.ArticleStore
import nz.morningnews.data.GoogleNewsRssSource
import nz.morningnews.data.IconCache
import nz.morningnews.data.Refresher
import nz.morningnews.data.Region
import nz.morningnews.data.RssParser
import nz.morningnews.data.SettingsStore
import nz.morningnews.data.Topic
import nz.morningnews.data.TopicEditor
import nz.morningnews.data.UrlConnectionHttp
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
    val refresher = Refresher(
        settings = settings,
        articles = articles,
        source = GoogleNewsRssSource(http, RssParser { Xml.newPullParser() }),
        icons = icons,
        onChanged = { NewsWidget.updateAll(context) },
    )

    /** Lives as long as the app's process, so a refresh isn't cut short by turning the phone. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Fetches new stories if the saved ones are over an hour old. */
    fun refreshIfStale() {
        scope.launch { refresher.refreshIfStale() }
    }

    /**
     * Fetches new stories now (the Refresh button, or after a topic changes).
     * If a refresh is already running, this one runs straight after it.
     */
    fun refreshNow() {
        scope.launch { refresher.refresh() }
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
            if (TopicEditor.needsFetch(before, after)) refresher.refresh() else NewsWidget.updateAll(context)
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
