package nz.morningnews.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * The one way stories get updated (from the app, the background job or the
 * morning alarm): fetch every topic, at most 2 at once; merge with what's
 * saved; drop old stories; save; then fetch any new website icons.
 * A topic whose fetch fails keeps its saved stories.
 * [onChanged] runs once the stories are saved, and again once new icons
 * are in, so the home-screen widget can redraw.
 */
class Refresher(
    private val settings: SettingsStore,
    private val articles: ArticleStore,
    private val source: NewsSource,
    private val icons: IconCache?,
    private val clock: () -> Long = System::currentTimeMillis,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val parallel: Int = 2,
    private val onChanged: suspend () -> Unit = {},
) {

    data class Outcome(val updated: List<String>, val failed: List<String>) {
        /** True when nothing could be fetched, which usually means no internet. */
        val allFailed get() = updated.isEmpty() && failed.isNotEmpty()
    }

    private val lock = Mutex()
    private val busy = MutableStateFlow(false)

    /** True while a refresh is running, so the app can say "Getting new stories…". */
    val running: StateFlow<Boolean> = busy.asStateFlow()

    /**
     * Refreshes only if the last good fetch is older than [maxAgeMs], there
     * never was one, or the last try failed. Returns null when the saved
     * stories were fresh enough. Checked after any running refresh finishes,
     * so two jobs starting together fetch only once.
     */
    suspend fun refreshIfStale(maxAgeMs: Long = STALE_AFTER_MS): Outcome? = lock.withLock {
        val s = settings.current()
        val last = s.lastUpdated
        if (s.lastError == null && last != null && clock() - last in 0 until maxAgeMs) null else run()
    }

    suspend fun refresh(): Outcome = lock.withLock { run() }

    /** Call with [lock] held. */
    private suspend fun run(): Outcome {
        busy.value = true
        return try {
            fetchAndSave()
        } finally {
            busy.value = false
        }
    }

    private suspend fun fetchAndSave(): Outcome {
        val topics = settings.current().topics
        val gate = Semaphore(parallel)
        var lastError: Exception? = null
        val fresh: Map<String, List<Article>?> = coroutineScope {
            topics.map { t ->
                async {
                    gate.withPermit {
                        t.id to try {
                            source.fetch(t)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            lastError = e
                            null
                        }
                    }
                }
            }.awaitAll().toMap()
        }

        val now = clock()
        val merged = withContext(io) {
            val saved = CachePolicy.mergeAll(topics, articles.load(), fresh, now)
            articles.save(saved)
            saved
        }

        val outcome = Outcome(
            updated = topics.filter { fresh[it.id] != null }.map { it.id },
            failed = topics.filter { fresh[it.id] == null }.map { it.id },
        )
        if (outcome.updated.isNotEmpty()) {
            settings.markUpdated(now)
        } else if (outcome.failed.isNotEmpty()) {
            settings.markFailed(lastError?.message ?: "Couldn't fetch stories")
        }
        onChanged()

        if (icons != null && outcome.updated.isNotEmpty()) {
            // Icons only for the stories the app and widget actually show.
            val shown = topics.flatMap { t -> Ranker.forTopic(merged[t.id].orEmpty(), now) }
                .mapNotNull { IconCache.hostOf(it.article.sourceUrl) }
                .toSet()
            try {
                val tried = icons.fetchMissing(shown)
                icons.prune(merged.values.flatten().mapNotNull { IconCache.hostOf(it.sourceUrl) }.toSet())
                if (tried) onChanged()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Icons are a nicety; the first letter shows instead.
            }
        }
        return outcome
    }

    companion object {
        /** Opening the app fetches again once the stories are an hour old. */
        const val STALE_AFTER_MS = 3_600_000L
    }
}
