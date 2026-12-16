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
 * morning alarm): fetch every topic and video channel, at most 2 at once;
 * merge with what's saved; drop old ones; save; then fetch any new website
 * icons and video pictures. A topic or channel whose fetch fails keeps what
 * it had. Videos never count towards "no internet": that's about the news.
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
    private val video: VideoParts? = null,
) {

    /** What videos need: where they come from, where they're saved, and their pictures. */
    class VideoParts(val source: VideoSource, val store: VideoStore, val thumbs: ThumbCache?)

    data class Outcome(
        val updated: List<String>,
        val failed: List<String>,
        val videosUpdated: List<String> = emptyList(),
        val videosFailed: List<String> = emptyList(),
        /** Why a channel's fetch failed (the last one to fail), for the debug log. */
        val videoError: String? = null,
    ) {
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
        val current = settings.current()
        val topics = current.topics
        val channels = if (video != null) current.channels else emptyList()
        val gate = Semaphore(parallel)
        // Videos have their own 2 at a time, so a slow YouTube doesn't hold up the news.
        val videoGate = Semaphore(parallel)
        var lastError: Exception? = null
        var videoError: Exception? = null
        var fresh: Map<String, List<Article>?> = emptyMap()
        var freshVideos: Map<String, List<Video>?> = emptyMap()
        coroutineScope {
            val news = topics.map { t ->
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
            }
            val videos = channels.map { c ->
                async {
                    videoGate.withPermit {
                        c.id to try {
                            video!!.source.fetch(c)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            videoError = e
                            null
                        }
                    }
                }
            }
            fresh = news.awaitAll().toMap()
            freshVideos = videos.awaitAll().toMap()
        }

        val now = clock()
        val merged = withContext(io) {
            val saved = CachePolicy.mergeAll(topics, articles.load(), fresh, now)
            articles.save(saved)
            saved
        }
        val mergedVideos = video?.let { v ->
            withContext(io) {
                VideoCachePolicy.mergeAll(channels, v.store.load(), freshVideos, now).also(v.store::save)
            }
        }

        val outcome = Outcome(
            updated = topics.filter { fresh[it.id] != null }.map { it.id },
            failed = topics.filter { fresh[it.id] == null }.map { it.id },
            videosUpdated = channels.filter { freshVideos[it.id] != null }.map { it.id },
            videosFailed = channels.filter { freshVideos[it.id] == null }.map { it.id },
            videoError = videoError?.let { "${it::class.simpleName}: ${it.message}" },
        )
        if (outcome.updated.isNotEmpty()) {
            settings.markUpdated(now)
        } else if (outcome.failed.isNotEmpty()) {
            settings.markFailed(lastError?.message ?: "Couldn't fetch stories")
        }
        onChanged()

        var pictures = false
        if (icons != null && outcome.updated.isNotEmpty()) {
            // Icons only for the stories the app and widget actually show.
            val shown = topics.flatMap { t -> Ranker.forTopic(merged[t.id].orEmpty(), now) }
                .mapNotNull { IconCache.hostOf(it.article.sourceUrl) }
                .toSet()
            try {
                pictures = icons.fetchMissing(shown)
                icons.prune(merged.values.flatten().mapNotNull { IconCache.hostOf(it.sourceUrl) }.toSet())
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Icons are a nicety; the first letter shows instead.
            }
        }
        val thumbs = video?.thumbs
        if (thumbs != null && mergedVideos != null) {
            // Pictures only for the videos the app and widget show.
            val shown = (
                VideoRanker.best(mergedVideos, now) +
                    VideoRanker.best(mergedVideos, now, VideoRanker.WIDGET_TOTAL, VideoRanker.WIDGET_PER_CHANNEL)
                ).mapTo(HashSet()) { it.video.videoId }
            try {
                if (thumbs.fetchMissing(shown)) pictures = true
                thumbs.prune(shown)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Pictures are a nicety; a plain tile shows instead.
            }
        }
        if (pictures) onChanged()
        return outcome
    }

    companion object {
        /** Opening the app fetches again once the stories are an hour old. */
        const val STALE_AFTER_MS = 3_600_000L
    }
}
