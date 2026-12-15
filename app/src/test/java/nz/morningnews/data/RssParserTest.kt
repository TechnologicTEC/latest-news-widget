package nz.morningnews.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.kxml2.io.KXmlParser
import java.time.Instant

class RssParserTest {

    private val parser = RssParser { KXmlParser() }

    private fun sample() = parser.parse(javaClass.getResourceAsStream("/google_news_sample.xml")!!)

    @Test
    fun `reads items and skips ones without a link`() {
        assertEquals(3, sample().size)
    }

    @Test
    fun `strips the source suffix from the title`() {
        val first = sample()[0]
        assertEquals("Lawson confirmed at Racing Bulls for 2027 season", first.title)
        assertEquals("NZ Herald", first.source)
        assertEquals("https://www.nzherald.co.nz", first.sourceUrl)
        assertEquals("https://news.google.com/rss/articles/AAA?oc=5", first.link)
    }

    @Test
    fun `keeps dashes inside the headline and decodes entities`() {
        assertEquals("Q&A: Lawson on Red Bull - \"waiting for me to fail\"", sample()[1].title)
    }

    @Test
    fun `takes the source from the title when the feed gives none`() {
        val third = sample()[2]
        assertEquals("Lawson's mum on his Christmas return", third.title)
        assertEquals("Stuff", third.source)
        assertNull(third.sourceUrl)
    }

    @Test
    fun `parses dates and tolerates bad ones`() {
        val items = sample()
        assertEquals(Instant.parse("2026-12-15T04:00:00Z").toEpochMilli(), items[0].publishedAt)
        assertNull(items[2].publishedAt)
    }

    @Test
    fun `splitTitle leaves a title alone when the suffix does not match`() {
        assertEquals("Just a title" to "RNZ", RssParser.splitTitle("Just a title", "RNZ"))
        assertEquals("Just a title" to "", RssParser.splitTitle("Just a title", ""))
    }
}
