package nz.morningnews.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.io.InputStream

class ChannelLinkTest {

    private val id = "UCB_qr75-ydFVKSF9Dmo6izg"
    private fun parse(s: String) = ChannelLink.parse(s)

    @Test
    fun `reads links from YouTube's Share button and the browser`() {
        val page = ChannelLink.Page("https://www.youtube.com/@Formula1")
        assertEquals(page, parse("https://youtube.com/@Formula1?si=Abc123xyz"))
        assertEquals(page, parse("https://www.youtube.com/@Formula1/videos"))
        assertEquals(page, parse("https://m.youtube.com/@Formula1"))
        assertEquals(page, parse("youtube.com/@Formula1"))
        assertEquals(page, parse("  @Formula1  "))
        assertEquals(page, parse("Check out FORMULA 1 https://youtube.com/@Formula1?si=x"))
        assertEquals(ChannelLink.Id(id), parse("https://www.youtube.com/channel/$id"))
        assertEquals(ChannelLink.Id(id), parse(id))
        assertEquals(ChannelLink.Page("https://www.youtube.com/c/Farmersweekly"), parse("https://www.youtube.com/c/Farmersweekly"))
        assertEquals(ChannelLink.Page("https://www.youtube.com/user/rnz"), parse("http://youtube.com/user/rnz/"))
    }

    @Test
    fun `reads video links`() {
        val v = ChannelLink.Video("R4rFolPz_sc")
        assertEquals(v, parse("https://youtu.be/R4rFolPz_sc?si=abc"))
        assertEquals(v, parse("https://www.youtube.com/watch?v=R4rFolPz_sc&t=42s"))
        assertEquals(v, parse("https://youtube.com/shorts/R4rFolPz_sc"))
        assertEquals(v, parse("https://www.youtube.com/live/R4rFolPz_sc"))
    }

    @Test
    fun `rejects other text`() {
        listOf("", "Formula 1", "https://www.rnz.co.nz/news", "https://www.youtube.com/", "https://www.youtube.com/feed/history",
            "https://www.youtube.com/channel/UCshort", "@", "https://youtu.be/short")
            .forEach { assertEquals(it, ChannelLink.Invalid, parse(it)) }
    }

    @Test
    fun `finds the id in a big page, even when it's split between two pieces`() {
        val before = "x".repeat(16 * 1024 * 50 - 30)
        val page = before + """<link rel="canonical" href="https://www.youtube.com/channel/$id"> rest"""
        assertEquals(id, ChannelLink.idFromPage(page.byteInputStream()))
        val rss = "y".repeat(5000) + """<link rel="alternate" type="application/rss+xml" href="https://www.youtube.com/feeds/videos.xml?channel_id=$id">"""
        assertEquals(id, ChannelLink.idFromPage(rss.byteInputStream()))
        assertNull(ChannelLink.idFromPage("<html>no channel here</html>".byteInputStream()))
    }

    @Test
    fun `stops reading the page once it has the id`() {
        val head = ("z".repeat(40_000) + """<link rel="canonical" href="https://www.youtube.com/channel/$id">""").toByteArray()
        var served = 0
        // An endless page: it would never finish if the reader didn't stop.
        val endless = object : InputStream() {
            override fun read(): Int = if (served < head.size) head[served++].toInt() else { served++; 'q'.code }
        }
        assertEquals(id, ChannelLink.idFromPage(endless))
        assertTrue("read $served bytes", served < 200_000)
    }

    private class NamedSource(private val names: Map<String, String>) : VideoSource {
        override suspend fun fetch(channel: Channel): List<Video> = emptyList()
        override suspend fun nameOf(channelId: String): String? = names[channelId]
    }

    private fun finder(http: Http) = ChannelFinder(http, NamedSource(mapOf(id to "FORMULA 1")), Dispatchers.Unconfined)

    @Test
    fun `finds a channel from its page`() = runBlocking {
        val http = FakeHttp(mapOf("https://www.youtube.com/@Formula1" to """<link rel="canonical" href="https://www.youtube.com/channel/$id">"""))
        assertEquals(Channel(id, "FORMULA 1", "@Formula1"), finder(http).find("https://youtube.com/@Formula1?si=abc"))
        assertEquals(listOf("https://www.youtube.com/@Formula1"), http.askedAsDesktop)
    }

    @Test
    fun `finds a channel from one of its videos`() = runBlocking {
        val oembed = "https://www.youtube.com/oembed?format=json&url=https%3A%2F%2Fwww.youtube.com%2Fwatch%3Fv%3DR4rFolPz_sc"
        val http = FakeHttp(
            mapOf(
                oembed to """{"author_name":"FORMULA 1","author_url":"https://www.youtube.com/@Formula1"}""",
                "https://www.youtube.com/@Formula1" to """feeds/videos.xml?channel_id=$id""",
            ),
        )
        assertEquals(Channel(id, "FORMULA 1", "@Formula1"), finder(http).find("https://youtu.be/R4rFolPz_sc"))
    }

    @Test
    fun `a link to the channel id needs no page`() = runBlocking {
        val http = FakeHttp(emptyMap())
        assertEquals(Channel(id, "FORMULA 1", null), finder(http).find("https://www.youtube.com/channel/$id"))
        assertTrue(http.asked.isEmpty() && http.askedAsDesktop.isEmpty())
    }

    @Test
    fun `not found is null, no internet is an error`() = runBlocking {
        assertNull(finder(FakeHttp(mapOf("https://www.youtube.com/@nobody" to 404))).find("@nobody"))
        assertNull(finder(FakeHttp(emptyMap())).find("not a link"))
        // A real id whose feed doesn't exist.
        assertNull(finder(FakeHttp(emptyMap())).find("UCaaaaaaaaaaaaaaaaaaaaaa"))
        val error = runCatching { finder(FakeHttp(emptyMap())).find("@Formula1") }.exceptionOrNull()
        assertTrue(error is IOException)
    }
}
