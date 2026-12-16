package nz.morningnews.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.kxml2.io.KXmlParser
import java.time.Instant

class AtomParserTest {

    private val parser = AtomParser { KXmlParser() }

    private fun feed(name: String) = parser.parse(javaClass.getResourceAsStream("/$name")!!)

    @Test
    fun `reads the no-Shorts feed of a real channel`() {
        val f = feed("youtube_uulf_sample.xml")
        assertEquals("FORMULA 1", f.channelName)
        assertEquals(15, f.items.size)
        val first = f.items[0]
        assertEquals("R4rFolPz_sc", first.videoId)
        assertEquals("Alex Dunne's Best Moments | 2026 FIA Formula 2 Championship", first.title)
        assertEquals("https://www.youtube.com/watch?v=R4rFolPz_sc", first.link)
        assertEquals(Instant.parse("2026-12-15T15:00:18Z").toEpochMilli(), first.publishedAt)
        assertEquals(61352L, first.views)
        assertFalse(f.items.any { it.isShort })
    }

    @Test
    fun `marks Shorts in the full channel feed`() {
        val f = feed("youtube_channel_sample.xml")
        assertEquals(15, f.items.size)
        assertEquals(7, f.items.count { it.isShort })
        assertTrue(f.items.first { it.isShort }.link.contains("/shorts/"))
    }

    @Test
    fun `skips entries without an id and tolerates missing parts`() {
        val xml = """
            <feed xmlns:yt="http://www.youtube.com/xml/schemas/2015" xmlns:media="http://search.yahoo.com/mrss/" xmlns="http://www.w3.org/2005/Atom">
              <entry><title>No id</title></entry>
              <entry><yt:videoId>abcdefghijk</yt:videoId><title>Bare &amp; simple</title><published>not a date</published></entry>
            </feed>
        """.trimIndent()
        val f = parser.parse(xml.byteInputStream())
        assertNull(f.channelName)
        assertEquals(1, f.items.size)
        val item = f.items[0]
        assertEquals("Bare & simple", item.title)
        assertEquals("https://www.youtube.com/watch?v=abcdefghijk", item.link)
        assertNull(item.publishedAt)
        assertNull(item.views)
    }
}
