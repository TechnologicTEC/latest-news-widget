package nz.morningnews.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * The saved videos: one small JSON file next to the saved stories, so the app
 * and widget can show videos without the internet. Blocking I/O: call it off
 * the main thread.
 */
class VideoStore(private val bytes: ArticleStore.Bytes) {

    constructor(file: File) : this(AtomicFileBytes(file))

    private val saves = MutableStateFlow(0)

    /** Goes up by one after each save, so screens know to reload. */
    val changes: StateFlow<Int> = saves.asStateFlow()

    /** Videos by channel id. Empty if nothing is saved yet or the file can't be read. */
    @Synchronized
    fun load(): Map<String, List<Video>> {
        val data = bytes.read() ?: return emptyMap()
        return try {
            val channels = JSONObject(String(data, Charsets.UTF_8)).getJSONObject("channels")
            channels.keys().asSequence().associateWith { id ->
                val arr = channels.getJSONArray(id)
                (0 until arr.length()).map { Json.videoFromJson(id, arr.getJSONObject(it)) }
            }
        } catch (_: Exception) {
            emptyMap() // A damaged file only costs one refresh.
        }
    }

    @Synchronized
    fun save(byChannel: Map<String, List<Video>>) {
        val channels = JSONObject()
        byChannel.forEach { (id, list) ->
            channels.put(id, JSONArray().apply { list.forEach { put(Json.videoToJson(it)) } })
        }
        bytes.write(JSONObject().put("version", 1).put("channels", channels).toString().toByteArray(Charsets.UTF_8))
        saves.value++
    }
}

/** What is kept between refreshes: the last 2 weeks, and a fixed number per channel. */
object VideoCachePolicy {
    const val MAX_PER_CHANNEL = 15
    const val MAX_AGE_MS = VideoRanker.QUIET_DAYS * 24 * 3_600_000L

    /**
     * Combines a channel's saved videos with a new fetch. [fresh] is null when
     * the fetch failed: the saved ones are kept (minus old ones). Otherwise the
     * fetched videos (with their new view counts) come first in feed order, then
     * saved ones the fetch didn't return, newest first.
     */
    fun merge(old: List<Video>, fresh: List<Video>?, now: Long): List<Video> {
        fun recent(v: Video) = v.publishedAt != null && now - v.publishedAt <= MAX_AGE_MS
        if (fresh == null) return old.filter(::recent).take(MAX_PER_CHANNEL)
        val newOnes = fresh.filter(::recent).distinctBy { it.videoId }
        val ids = newOnes.mapTo(HashSet()) { it.videoId }
        val kept = old
            .filter { it.videoId !in ids && recent(it) }
            .distinctBy { it.videoId }
            .sortedByDescending { it.publishedAt }
        return (newOnes + kept)
            .take(MAX_PER_CHANNEL)
            .mapIndexed { i, v -> v.copy(feedRank = i) }
    }

    /** [merge] for every current channel. Channels that were removed lose their videos. */
    fun mergeAll(
        channels: List<Channel>,
        old: Map<String, List<Video>>,
        fresh: Map<String, List<Video>?>,
        now: Long,
    ): Map<String, List<Video>> =
        channels.associate { c -> c.id to merge(old[c.id].orEmpty(), fresh[c.id], now) }
}
