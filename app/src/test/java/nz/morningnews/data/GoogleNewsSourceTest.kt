package nz.morningnews.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.kxml2.io.KXmlParser
import java.io.InputStream

class GoogleNewsSourceTest {

    private val topic = Topic("f1", "Formula 1", "\"Formula 1\" OR F1", Region.NZ)

    @Test
    fun `builds an NZ search url with the query encoded`() {
        assertEquals(
            "https://news.google.com/rss/search?q=%22Formula+1%22+OR+F1+when%3A1d&hl=en-NZ&gl=NZ&ceid=NZ:en",
            GoogleNewsUrl.build(topic, "1d"),
        )
    }

    @Test
    fun `uses the topic's region`() {
        val us = topic.copy(query = "Congress", region = Region.US)
        assertEquals(
            "https://news.google.com/rss/search?q=Congress+when%3A3d&hl=en-US&gl=US&ceid=US:en",
            GoogleNewsUrl.build(us, "3d"),
        )
    }

    /** Serves a feed with [count1d] items for the 1-day search and [count3d] for the 3-day one. */
    private class FakeHttp(val count1d: Int, val count3d: Int) : Http {
        val urls = mutableListOf<String>()
        override fun <T> get(url: String, read: (InputStream) -> T): T {
            urls += url
            val n = if (url.contains("when%3A1d")) count1d else count3d
            val items = (1..n).joinToString("") {
                "<item><title>Story $it - Src$it</title><link>https://x/$it</link>" +
                    "<source url=\"https://src$it.example\">Src$it</source></item>"
            }
            return read("<rss><channel>$items</channel></rss>".byteInputStream())
        }
    }

    private fun source(http: Http) = GoogleNewsRssSource(http, RssParser { KXmlParser() }, Dispatchers.Unconfined)

    @Test
    fun `uses the one-day feed when it has enough stories`() = runBlocking {
        val http = FakeHttp(count1d = 5, count3d = 9)
        val result = source(http).fetch(topic)
        assertEquals(5, result.size)
        assertEquals(1, http.urls.size)
        assertEquals(listOf(0, 1, 2, 3, 4), result.map { it.feedRank })
        assertTrue(result.all { it.topicId == "f1" })
        assertEquals("Story 1", result[0].title)
        assertEquals("Src1", result[0].source)
    }

    @Test
    fun `widens to three days for a quiet topic`() = runBlocking {
        val http = FakeHttp(count1d = 1, count3d = 4)
        val result = source(http).fetch(topic)
        assertEquals(4, result.size)
        assertEquals(2, http.urls.size)
    }

    @Test
    fun `caps the number of stories kept`() = runBlocking {
        val result = GoogleNewsRssSource(FakeHttp(50, 50), RssParser { KXmlParser() }, Dispatchers.Unconfined, maxResults = 30)
            .fetch(topic)
        assertEquals(30, result.size)
    }

    /** Serves a feed where [fromF1] of the [total] items come from formula1.com (old pages Google re-dates). */
    private class MixedHttp(val total1d: Int, val fromF1: Int, val total3d: Int = 0) : Http {
        val urls = mutableListOf<String>()
        override fun <T> get(url: String, read: (InputStream) -> T): T {
            urls += url
            val wide = !url.contains("when%3A1d")
            val n = if (wide) total3d else total1d
            val items = (1..n).joinToString("") {
                val site = if (!wide && it <= fromF1) "https://www.formula1.com" else "https://speedcafe.com"
                "<item><title>Story $it - Site</title><link>https://x/$it</link>" +
                    "<source url=\"$site\">Site</source></item>"
            }
            return read("<rss><channel>$items</channel></rss>".byteInputStream())
        }
    }

    @Test
    fun `leaves out formula1_com stories, which Google dates by when the page last changed`() = runBlocking {
        val result = source(MixedHttp(total1d = 10, fromF1 = 6)).fetch(topic)
        assertEquals(4, result.size)
        assertTrue(result.none { SkippedSites.has(it.sourceUrl) })
        assertEquals(listOf(0, 1, 2, 3), result.map { it.feedRank })
    }

    @Test
    fun `the search itself is unchanged, because -site makes Google return social media posts`() {
        assertTrue("site" !in GoogleNewsUrl.build(topic, "1d"))
    }

    @Test
    fun `a topic left with too few stories after that widens to three days`() = runBlocking {
        val http = MixedHttp(total1d = 8, fromF1 = 7, total3d = 5)
        val result = source(http).fetch(topic)
        assertEquals(2, http.urls.size)
        assertEquals(5, result.size)
    }

    @Test
    fun `knows formula1_com with or without www, and not other sites`() {
        assertTrue(SkippedSites.has("https://www.formula1.com"))
        assertTrue(SkippedSites.has("http://formula1.com"))
        assertTrue(!SkippedSites.has("https://speedcafe.com"))
        assertTrue(!SkippedSites.has("https://www.notformula1.com"))
        assertTrue(!SkippedSites.has(null))
    }
}
