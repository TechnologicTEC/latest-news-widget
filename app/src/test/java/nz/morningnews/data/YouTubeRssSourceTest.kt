package nz.morningnews.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.kxml2.io.KXmlParser
import java.io.IOException
import java.io.InputStream

/** Answers each URL with a saved file or an error code. Unknown URLs fail like "no internet". */
class FakeHttp(private val answers: Map<String, Any>) : Http {
    val asked = mutableListOf<String>()
    val askedAsDesktop = mutableListOf<String>()

    override fun <T> get(url: String, read: (InputStream) -> T): T {
        synchronized(asked) { asked += url }
        return answer(url, read)
    }

    override fun <T> getAsDesktop(url: String, read: (InputStream) -> T): T {
        synchronized(askedAsDesktop) { askedAsDesktop += url }
        return answer(url, read)
    }

    private fun <T> answer(url: String, read: (InputStream) -> T): T =
        when (val a = answers[url]) {
            is Int -> throw HttpStatusException(a)
            is String -> read(
                if (a.startsWith("/")) javaClass.getResourceAsStream(a)!! else a.byteInputStream(),
            )
            else -> throw IOException("No internet")
        }
}

class YouTubeRssSourceTest {

    private val id = "UCB_qr75-ydFVKSF9Dmo6izg"
    private val channel = Channel(id, "F1")
    private fun source(http: Http) = YouTubeRssSource(http, AtomParser { KXmlParser() }, Dispatchers.Unconfined, pauseMs = 1)

    @Test
    fun `builds the feed addresses`() {
        assertEquals(
            "https://www.youtube.com/feeds/videos.xml?playlist_id=UULFB_qr75-ydFVKSF9Dmo6izg",
            YouTubeFeeds.withoutShorts(id),
        )
        assertEquals("https://www.youtube.com/feeds/videos.xml?channel_id=$id", YouTubeFeeds.all(id))
        assertEquals("https://i.ytimg.com/vi/abc/mqdefault.jpg", YouTubeFeeds.picture("abc"))
        assertTrue(YouTubeFeeds.isChannelId(id))
        assertFalse(YouTubeFeeds.isChannelId("UCtooshort"))
    }

    @Test
    fun `fetches the no-Shorts feed and uses YouTube's channel name`() = runBlocking {
        val http = FakeHttp(mapOf(YouTubeFeeds.withoutShorts(id) to "/youtube_uulf_sample.xml"))
        val videos = source(http).fetch(channel)
        assertEquals(15, videos.size)
        assertEquals((0 until 15).toList(), videos.map { it.feedRank })
        assertTrue(videos.all { it.channelId == id && it.channelName == "FORMULA 1" })
        assertEquals(listOf(YouTubeFeeds.withoutShorts(id)), http.asked)
    }

    @Test
    fun `falls back to the full feed without Shorts when the first one fails`() = runBlocking {
        val http = FakeHttp(
            mapOf(
                YouTubeFeeds.withoutShorts(id) to 503,
                YouTubeFeeds.all(id) to "/youtube_channel_sample.xml",
            ),
        )
        val videos = source(http).fetch(channel)
        assertEquals(8, videos.size)
        assertEquals((0 until 8).toList(), videos.map { it.feedRank })
    }

    @Test
    fun `with no internet it fails after one try of each feed`() {
        val http = FakeHttp(emptyMap())
        val error = runCatching { runBlocking { source(http).fetch(channel) } }.exceptionOrNull()
        assertTrue(error is IOException)
        assertEquals(2, http.asked.size)
    }

    @Test
    fun `names a channel, or null if it doesn't exist`() = runBlocking {
        val ok = FakeHttp(mapOf(YouTubeFeeds.withoutShorts(id) to "/youtube_uulf_sample.xml"))
        assertEquals("FORMULA 1", source(ok).nameOf(id))
        val missing = FakeHttp(mapOf(YouTubeFeeds.withoutShorts(id) to 503, YouTubeFeeds.all(id) to 404))
        assertNull(source(missing).nameOf(id))
    }

    /** Fails the first [failures] requests with 503, then answers with the saved feed. */
    private class FlakyHttp(var failures: Int) : Http {
        val asked = mutableListOf<String>()
        override fun <T> get(url: String, read: (InputStream) -> T): T {
            asked += url
            if (failures-- > 0) throw HttpStatusException(503)
            return read(javaClass.getResourceAsStream("/youtube_uulf_sample.xml")!!)
        }
    }

    @Test
    fun `keeps trying through YouTube's brief 503 answers`() = runBlocking {
        val http = FlakyHttp(failures = 3)
        assertEquals(15, source(http).fetch(channel).size)
        assertEquals(
            listOf(YouTubeFeeds.withoutShorts(id), YouTubeFeeds.all(id), YouTubeFeeds.withoutShorts(id), YouTubeFeeds.all(id)),
            http.asked,
        )
    }

    @Test
    fun `gives up after four tries, and at once for a channel that doesn't exist`() = runBlocking {
        val flaky = FlakyHttp(failures = 10)
        assertTrue(runCatching { source(flaky).fetch(channel) }.exceptionOrNull() is HttpStatusException)
        assertEquals(4, flaky.asked.size)
        val gone = FakeHttp(mapOf(YouTubeFeeds.withoutShorts(id) to 503, YouTubeFeeds.all(id) to 404))
        assertNull(source(gone).nameOf(id))
        assertEquals(2, gone.asked.size)
    }
}
