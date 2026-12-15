package nz.morningnews.data

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.URI

/**
 * Website icons, one small PNG per site from Google's favicon service,
 * saved on disk the first time a site appears. A site whose icon can't be
 * fetched gets a marker file and is tried again after a week; the app then
 * shows the site's first letter instead.
 */
class IconCache(
    private val dir: File,
    private val http: Http,
    private val clock: () -> Long = System::currentTimeMillis,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {

    /** The saved icon for [host], or null if there isn't one (yet). */
    fun file(host: String): File? = File(dir, "${safe(host)}.png").takeIf { it.length() > 0 }

    /**
     * Downloads icons for any of [hosts] not saved yet. Never throws for a
     * single bad site. Returns true if it tried any.
     */
    suspend fun fetchMissing(hosts: Collection<String>): Boolean = withContext(io) {
        dir.mkdirs()
        val now = clock()
        val todo = hosts.distinct().filter { host ->
            if (file(host) != null) return@filter false
            val miss = File(dir, "${safe(host)}.miss")
            !miss.exists() || now - miss.lastModified() > RETRY_MS
        }
        val gate = Semaphore(4)
        coroutineScope {
            todo.map { host -> async { gate.withPermit { download(host, now) } } }.awaitAll()
        }
        todo.isNotEmpty()
    }

    private fun download(host: String, now: Long) {
        val name = safe(host)
        try {
            val bytes = http.get(urlFor(host)) { readCapped(it) }
            if (bytes.isEmpty()) throw IOException("empty icon")
            val tmp = File(dir, "$name.tmp")
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(File(dir, "$name.png"))) tmp.delete()
            File(dir, "$name.miss").delete()
        } catch (_: Exception) {
            File(dir, "$name.miss").apply { writeBytes(ByteArray(0)); setLastModified(now) }
        }
    }

    /**
     * Keeps icons for [inUse] fresh and deletes other sites' icons once
     * they've gone unused for [UNUSED_MS], so the folder doesn't grow forever.
     */
    suspend fun prune(inUse: Set<String>) = withContext(io) {
        val now = clock()
        val keep = inUse.mapTo(HashSet()) { safe(it) }
        dir.listFiles()?.forEach { f ->
            val name = f.name.substringBeforeLast('.')
            if (name in keep) {
                if (f.extension == "png") f.setLastModified(now)
            } else if (now - f.lastModified() > UNUSED_MS) {
                f.delete()
            }
        }
        Unit
    }

    private fun readCapped(input: InputStream): ByteArray {
        val bytes = input.readNBytesCompat(MAX_BYTES + 1)
        if (bytes.size > MAX_BYTES) throw IOException("icon too large")
        return bytes
    }

    companion object {
        private const val MAX_BYTES = 64 * 1024
        const val RETRY_MS = 7 * 24 * 3_600_000L
        const val UNUSED_MS = 30 * 24 * 3_600_000L

        fun urlFor(host: String) = "https://www.google.com/s2/favicons?domain=$host&sz=64"

        /** "https://www.rnz.co.nz/news" → "rnz.co.nz". Null if there's no usable host. */
        fun hostOf(sourceUrl: String?): String? {
            if (sourceUrl.isNullOrBlank()) return null
            val host = runCatching { URI(sourceUrl.trim()).host }.getOrNull() ?: return null
            return host.lowercase().removePrefix("www.").takeIf { it.contains('.') }
        }

        private fun safe(host: String) = host.lowercase().replace(Regex("[^a-z0-9.-]"), "_")
    }
}

/** InputStream.readNBytes needs API 33; this works back to API 26. */
private fun InputStream.readNBytesCompat(limit: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buf = ByteArray(8192)
    while (out.size() < limit) {
        val n = read(buf, 0, minOf(buf.size, limit - out.size()))
        if (n < 0) break
        out.write(buf, 0, n)
    }
    return out.toByteArray()
}
