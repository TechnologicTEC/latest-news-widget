package nz.morningnews.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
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
 * morning alarm). Videos are fetched less often than the news (see
 * [refreshIfStale]): YouTube is slow to answer, and its channels post about
 * once a day. First the news: fetch every topic, at most 2 at once;
 * merge with what's saved; drop old stories; save; fetch any new website
 * icons. Then the videos, the same way, with their pictures. A topic or
 * channel whose fetch fails keeps what it had. Videos never count towards
 * "no internet": that's about the news. [onChanged] runs once the stories
 * are saved, again once new icons are in, and once the videos are saved, so
 * the home-screen widget can redraw.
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
    private val videoRetryPauseMs: Long = 5_000,
) {

    /** What videos need: where they come from, where they're saved, and their pictures. */
    class VideoParts(val source: VideoSource, val store: VideoStore, val thumbs: ThumbCache?)

    /** How the videos went: channel ids, and why the last failure failed (for the debug log). */
    data class VideoResult(val updated: List<String>, val failed: List<String>, val error: String?)

    data class Outcome(
        val updated: List<String>,
        val failed: List<String>,
        val videoResult: VideoResult? = null,
    ) {
        val videosUpdated: List<String> get() = videoResult?.updated.orEmpty()
        val videosFailed: List<String> get() = videoResult?.failed.orEmpty()
        val videoError: String? get() = videoResult?.error

        /** True when nothing could be fetched, which usually means no internet. */
        val allFailed get() = updated.isEmpty() && failed.isNotEmpty()
    }

    private val lock = Mutex()
    private val busy = MutableStateFlow(false)

    /** True while a refresh is running, so the app can say "Getting new stories…". */
    val running: StateFlow<Boolean> = busy.asStateFlow()

    /**
     * Fetches the news if the last good fetch is older than [maxAgeMs], there
     * never was one, or the last try failed; and the videos if they're older
     * than [videoMaxAgeMs] or were never fetched. Either can happen without
     * the other. Returns null when both were fresh enough. Checked after any
     * running refresh finishes, so two jobs starting together fetch only once.
     */
    suspend fun refreshIfStale(maxAgeMs: Long = STALE_AFTER_MS, videoMaxAgeMs: Long = STALE_AFTER_MS): Outcome? =
        lock.withLock {
            val s = settings.current()
            val now = clock()
            val last = s.lastUpdated
            val newsDue = s.lastError != null || last == null || now - last !in 0 until maxAgeMs
            val lastVideos = s.videosUpdated
            val videosDue = video != null && s.channels.isNotEmpty() &&
                (lastVideos == null || now - lastVideos !in 0 until videoMaxAgeMs)
            if (newsDue || videosDue) run(news = newsDue, videos = videosDue) else null
        }

    /** Fetches the news now, and the videos too unless [videos] is false (say after a topic changes). */
    suspend fun refresh(videos: Boolean = true): Outcome = lock.withLock { run(news = true, videos = videos) }

    /** Call with [lock] held. */
    private suspend fun run(news: Boolean, videos: Boolean): Outcome {
        busy.value = news
        return try {
            val outcome = if (news) fetchNews() else Outcome(updated = emptyList(), failed = emptyList())
            // The stories are in: the app stops saying "Getting new stories…" while videos follow.
            busy.value = false
            if (videos) outcome.copy(videoResult = fetchVideos()) else outcome
        } finally {
            busy.value = false
        }
    }

    private suspend fun fetchNews(): Outcome {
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

    /**
     * Fetches every channel, 2 at a time. YouTube often answers "503" for a
     * while, so channels that still failed get one more go, one at a time,
     * after a pause. Pictures are fetched before the videos are saved, so the
     * app shows each video with its picture.
     */
    private suspend fun fetchVideos(): VideoResult? {
        val v = video ?: return null
        val channels = settings.current().channels
        var error: Exception? = null
        suspend fun fetchAll(list: List<Channel>, gate: Semaphore): Map<String, List<Video>?> = coroutineScope {
            list.map { c ->
                async {
                    gate.withPermit {
                        c.id to try {
                            v.source.fetch(c)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            error = e
                            null
                        }
                    }
                }
            }.awaitAll().toMap()
        }
        val fresh = fetchAll(channels, Semaphore(parallel)).toMutableMap()
        val failed = channels.filter { fresh[it.id] == null }
        if (failed.isNotEmpty() && failed.size < channels.size) {
            // Some worked, so the internet is up: YouTube was just busy.
            delay(videoRetryPauseMs)
            fresh.putAll(fetchAll(failed, Semaphore(1)).filterValues { it != null })
        }

        val now = clock()
        val merged = withContext(io) { VideoCachePolicy.mergeAll(channels, v.store.load(), fresh, now) }
        v.thumbs?.let { thumbs ->
            // Pictures only for the videos the app and widget show.
            val shown = (
                VideoRanker.best(merged, now) +
                    VideoRanker.best(merged, now, VideoRanker.WIDGET_TOTAL, VideoRanker.WIDGET_PER_CHANNEL)
                ).mapTo(HashSet()) { it.video.videoId }
            try {
                thumbs.fetchMissing(shown)
                thumbs.prune(shown)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Pictures are a nicety; a plain tile shows instead.
            }
        }
        withContext(io) { v.store.save(merged) }
        val updated = channels.filter { fresh[it.id] != null }.map { it.id }
        // If nothing worked (no internet), the next refresh tries the videos again.
        if (updated.isNotEmpty()) settings.markVideosUpdated(now)
        onChanged()
        return VideoResult(
            updated = updated,
            failed = channels.filter { fresh[it.id] == null }.map { it.id },
            error = error?.let { "${it::class.simpleName}: ${it.message}" },
        )
    }

    companion object {
        /** Opening the app fetches again once the stories (or videos) are an hour old. */
        const val STALE_AFTER_MS = 3_600_000L

        /**
         * The 4-hourly job fetches videos only once they're this old: about every
         * third job, so the videos change in the morning, around the evening, and
         * whenever the app is opened.
         */
        const val BACKGROUND_VIDEOS_AFTER_MS = 10 * STALE_AFTER_MS
    }
}
