package nz.morningnews.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.io.InputStream

class IconCacheTest {

    @get:Rule val tmp = TemporaryFolder()

    private class FakeHttp(val fail: Set<String> = emptySet()) : Http {
        val urls = mutableListOf<String>()
        override fun <T> get(url: String, read: (InputStream) -> T): T {
            synchronized(urls) { urls += url }
            if (fail.any { url.contains("domain=$it&") }) throw IOException("HTTP 404")
            return read(byteArrayOf(9, 8, 7).inputStream())
        }
    }

    @Test
    fun `reads the site from the feed's source url`() {
        assertEquals("rnz.co.nz", IconCache.hostOf("https://www.rnz.co.nz"))
        assertEquals("nzherald.co.nz", IconCache.hostOf("https://nzherald.co.nz/news/"))
        assertNull(IconCache.hostOf(null))
        assertNull(IconCache.hostOf("not a url"))
    }

    @Test
    fun `downloads an icon once per site`() = runBlocking {
        val http = FakeHttp()
        val cache = IconCache(File(tmp.root, "icons"), http, { 0L }, Dispatchers.Unconfined)
        cache.fetchMissing(listOf("rnz.co.nz", "stuff.co.nz", "rnz.co.nz"))
        cache.fetchMissing(listOf("rnz.co.nz"))
        assertEquals(2, http.urls.size)
        assertEquals(IconCache.urlFor("rnz.co.nz"), http.urls.first())
        assertArrayEquals(byteArrayOf(9, 8, 7), cache.file("rnz.co.nz")!!.readBytes())
    }

    @Test
    fun `a site without an icon is retried only after a week`() = runBlocking {
        val http = FakeHttp(fail = setOf("odd.example"))
        var now = 10 * IconCache.RETRY_MS
        val dir = File(tmp.root, "icons")
        val cache = IconCache(dir, http, { now }, Dispatchers.Unconfined)
        cache.fetchMissing(listOf("odd.example"))
        assertNull(cache.file("odd.example"))
        now += 3_600_000L
        cache.fetchMissing(listOf("odd.example"))
        assertEquals(1, http.urls.size)
        File(dir, "odd.example.miss").setLastModified(now - IconCache.RETRY_MS - 1)
        cache.fetchMissing(listOf("odd.example"))
        assertEquals(2, http.urls.size)
    }

    @Test
    fun `unused icons are deleted after a month`() = runBlocking {
        var now = 10 * IconCache.UNUSED_MS
        val cache = IconCache(File(tmp.root, "icons"), FakeHttp(), { now }, Dispatchers.Unconfined)
        cache.fetchMissing(listOf("keep.example", "old.example", "recent.example"))
        File(tmp.root, "icons/old.example.png").setLastModified(now - IconCache.UNUSED_MS - 1)
        File(tmp.root, "icons/keep.example.png").setLastModified(now - IconCache.UNUSED_MS - 1)
        cache.prune(setOf("keep.example"))
        assertNotNull(cache.file("keep.example"))
        assertNotNull(cache.file("recent.example"))
        assertNull(cache.file("old.example"))
    }
}
