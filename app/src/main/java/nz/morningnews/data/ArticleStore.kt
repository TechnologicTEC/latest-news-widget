package nz.morningnews.data

import androidx.core.util.AtomicFile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException

/**
 * The saved stories: one small JSON file, so the app and widget can show
 * something without the internet. Blocking I/O: call it off the main thread.
 */
class ArticleStore(private val bytes: Bytes) {

    constructor(file: File) : this(AtomicFileBytes(file))

    private val saves = MutableStateFlow(0)

    /** Goes up by one after each save, so screens know to reload. */
    val changes: StateFlow<Int> = saves.asStateFlow()

    /** Where the JSON lives. On the phone it's an AtomicFile; tests use memory. */
    interface Bytes {
        /** The saved bytes, or null if nothing has been saved yet. */
        fun read(): ByteArray?
        fun write(data: ByteArray)
    }

    /** Stories by topic id. Empty if nothing is saved yet or the file can't be read. */
    @Synchronized
    fun load(): Map<String, List<Article>> {
        val data = bytes.read() ?: return emptyMap()
        return try {
            val topics = JSONObject(String(data, Charsets.UTF_8)).getJSONObject("topics")
            topics.keys().asSequence().associateWith { id ->
                val arr = topics.getJSONArray(id)
                (0 until arr.length()).map { Json.articleFromJson(id, arr.getJSONObject(it)) }
            }
        } catch (_: Exception) {
            emptyMap() // A damaged file only costs one refresh.
        }
    }

    @Synchronized
    fun save(byTopic: Map<String, List<Article>>) {
        val topics = JSONObject()
        byTopic.forEach { (id, list) ->
            topics.put(id, JSONArray().apply { list.forEach { put(Json.articleToJson(it)) } })
        }
        bytes.write(JSONObject().put("version", 1).put("topics", topics).toString().toByteArray(Charsets.UTF_8))
        saves.value++
    }
}

/** Writes through AtomicFile, so a crash mid-write leaves the previous copy intact. */
class AtomicFileBytes(file: File) : ArticleStore.Bytes {
    private val atomic = AtomicFile(file)

    override fun read(): ByteArray? =
        try {
            atomic.readFully()
        } catch (_: FileNotFoundException) {
            null
        }

    override fun write(data: ByteArray) {
        val out = atomic.startWrite()
        try {
            out.write(data)
            atomic.finishWrite(out)
        } catch (e: IOException) {
            atomic.failWrite(out)
            throw e
        }
    }
}

/** What is kept between refreshes: recent stories only, and a fixed number per topic. */
object CachePolicy {
    const val MAX_PER_TOPIC = 20
    const val MAX_AGE_MS = 3 * 24 * 3_600_000L

    /**
     * Combines a topic's saved stories with a new fetch.
     * [fresh] is null when the fetch failed: the saved stories are kept (minus old ones).
     * Otherwise the fetched stories come first in their feed order, then saved stories
     * the fetch didn't return, newest first. Stories older than 3 days are dropped,
     * and so are undated saved stories once a fetch has worked. Stories from
     * [SkippedSites] saved before they were left out are dropped too.
     */
    fun merge(old: List<Article>, fresh: List<Article>?, now: Long): List<Article> {
        fun recent(a: Article) =
            (a.publishedAt == null || now - a.publishedAt <= MAX_AGE_MS) && !SkippedSites.has(a.sourceUrl)
        if (fresh == null) return old.filter(::recent).take(MAX_PER_TOPIC)

        val newOnes = fresh.filter(::recent).distinctBy { it.link }
        val links = newOnes.mapTo(HashSet()) { it.link }
        val kept = old
            .filter { it.link !in links && it.publishedAt != null && recent(it) }
            .distinctBy { it.link }
            .sortedByDescending { it.publishedAt }
        return (newOnes + kept)
            .take(MAX_PER_TOPIC)
            .mapIndexed { i, a -> a.copy(feedRank = i) }
    }

    /** [merge] for every current topic. Topics that were removed lose their stories. */
    fun mergeAll(
        topics: List<Topic>,
        old: Map<String, List<Article>>,
        fresh: Map<String, List<Article>?>,
        now: Long,
    ): Map<String, List<Article>> =
        topics.associate { t -> t.id to merge(old[t.id].orEmpty(), fresh[t.id], now) }
}
