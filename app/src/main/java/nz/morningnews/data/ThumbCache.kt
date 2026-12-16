package nz.morningnews.data

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream

/**
 * Video pictures (320 × 180 JPEGs of about 9 KB), saved on disk only for the
 * videos the app and widget show, and deleted once a video is no longer saved.
 * A picture that can't be fetched is tried again at the next refresh; until
 * then the video shows a plain grey tile.
 */
class ThumbCache(
    private val dir: File,
    private val http: Http,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {

    /** The saved picture for [videoId], or null if there isn't one (yet). */
    fun file(videoId: String): File? = File(dir, "${safe(videoId)}.jpg").takeIf { it.length() > 0 }

    /** Downloads pictures for any of [videoIds] not saved yet. Never throws for one bad picture. Returns true if it got any. */
    suspend fun fetchMissing(videoIds: Collection<String>): Boolean = withContext(io) {
        dir.mkdirs()
        val todo = videoIds.distinct().filter { file(it) == null }
        val gate = Semaphore(4)
        val got = coroutineScope {
            todo.map { id -> async { gate.withPermit { download(id) } } }.awaitAll()
        }
        got.any { it }
    }

    private fun download(videoId: String): Boolean {
        val name = safe(videoId)
        return try {
            val bytes = http.get(YouTubeFeeds.picture(videoId)) { readCapped(it) }
            if (bytes.isEmpty()) throw IOException("empty picture")
            val tmp = File(dir, "$name.tmp")
            tmp.writeBytes(bytes)
            tmp.renameTo(File(dir, "$name.jpg")).also { if (!it) tmp.delete() }
        } catch (_: Exception) {
            false
        }
    }

    /** Deletes the pictures of videos not in [keep]. */
    suspend fun prune(keep: Set<String>) = withContext(io) {
        val names = keep.mapTo(HashSet()) { safe(it) }
        dir.listFiles()?.forEach { f -> if (f.nameWithoutExtension !in names) f.delete() }
        Unit
    }

    private fun readCapped(input: InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (out.size() <= MAX_BYTES) {
            val n = input.read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
        }
        if (out.size() > MAX_BYTES) throw IOException("picture too large")
        return out.toByteArray()
    }

    companion object {
        private const val MAX_BYTES = 64 * 1024

        private fun safe(videoId: String) = videoId.replace(Regex("[^A-Za-z0-9_-]"), "_")
    }
}
