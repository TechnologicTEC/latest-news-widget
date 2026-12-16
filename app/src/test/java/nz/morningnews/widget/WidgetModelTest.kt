package nz.morningnews.widget

import nz.morningnews.data.Article
import nz.morningnews.data.Channel
import nz.morningnews.data.SettingsStore
import nz.morningnews.data.Topic
import nz.morningnews.data.Video
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class WidgetModelTest {

    private val zone = ZoneId.of("Pacific/Auckland")
    private val hour = 3_600_000L
    private val now = ZonedDateTime.of(2026, 12, 15, 9, 0, 0, 0, zone).toInstant().toEpochMilli()
    private val sixTwelve = ZonedDateTime.of(2026, 12, 15, 6, 12, 0, 0, zone).toInstant().toEpochMilli()
    private val topics = listOf(
        Topic("f1", "Formula 1", "F1", colorIndex = 0),
        Topic("nz", "NZ politics", "nz", colorIndex = 2),
        Topic("farm", "Farming", "farming", colorIndex = 4),
    )

    private fun story(topic: String, n: Int, ageHours: Long = 2, source: String = "NZ Herald") = Article(
        topic, "about$topic headline$topic$n number$topic$n words$n", "https://x/$topic/$n", source,
        "https://www.nzherald.co.nz/x", now - ageHours * hour, n,
    )

    private val oneNews = Channel("UC1", "1News")
    private val f1 = Channel("UC2", "FORMULA 1")

    private fun settings(updated: Long? = sixTwelve, error: String? = null, channels: List<Channel> = listOf(oneNews, f1)) =
        SettingsStore.Settings(topics, 420, updated, error, channels)

    private fun video(ch: Channel, n: Int, ageHours: Long = 2, name: String = ch.name) =
        Video(ch.id, "${ch.id}-$n", "${ch.name} video $n", name, now - ageHours * hour, 1000, n)

    /** Three videos from each channel. */
    private val videos = listOf(oneNews, f1).associate { ch -> ch.id to (0 until 3).map { video(ch, it) } }

    private val saved = topics.associate { t -> t.id to (0 until 4).map { story(t.id, it) } }

    @Test
    fun `header says when it was updated and the strip has every topic colour`() {
        val m = WidgetModel.build(settings(), saved, now, zone)
        assertEquals("Updated 6:12am", m.status)
        assertEquals(listOf(0, 2, 4), m.strip)
        assertNull(m.emptyText)
    }

    @Test
    fun `shows five stories with topics taking turns`() {
        val m = WidgetModel.build(settings(), saved, now, zone)
        assertEquals(WidgetModel.MEDIUM_COUNT, m.stories.size)
        assertEquals(setOf("FORMULA 1", "NZ POLITICS", "FARMING"), m.stories.take(3).map { it.topic }.toSet())
        assertTrue(m.stories.groupBy { it.topic }.values.all { it.size <= 2 })
    }

    @Test
    fun `each row has its topic colour, source, age, site and letter`() {
        val m = WidgetModel.build(settings(), mapOf("nz" to listOf(story("nz", 0, source = "RNZ"))), now, zone)
        val r = m.stories.single()
        assertEquals("NZ POLITICS", r.topic)
        assertEquals(2, r.colorIndex)
        assertEquals("RNZ · 2h ago", r.meta)
        assertEquals("nzherald.co.nz", r.host)
        assertEquals("R", r.letter)
        assertEquals("https://x/nz/0", r.link)
    }

    @Test
    fun `small widget's two stories are the medium widget's first two`() {
        val five = WidgetModel.build(settings(), saved, now, zone).stories
        assertEquals(2, five.take(WidgetModel.SMALL_COUNT).map { it.topic }.distinct().size)
    }

    @Test
    fun `offline keeps the saved stories and says when they are from`() {
        val m = WidgetModel.build(settings(error = "No internet"), saved, now, zone)
        assertEquals("No internet · stories from 6:12am", m.status)
        assertEquals(5, m.stories.size)
    }

    @Test
    fun `offline from yesterday says yesterday`() {
        val m = WidgetModel.build(settings(updated = sixTwelve - 24 * hour, error = "x"), saved, now, zone)
        assertEquals("No internet · stories from yesterday 6:12am", m.status)
    }

    @Test
    fun `empty states`() {
        assertEquals(
            "No stories yet. Tap See all to get the latest news.",
            WidgetModel.build(settings(updated = null), emptyMap(), now, zone).emptyText,
        )
        assertEquals(
            "No internet right now. Stories will appear once you're back online.",
            WidgetModel.build(settings(updated = null, error = "x"), emptyMap(), now, zone).emptyText,
        )
        assertEquals("No stories from the last 3 days.", WidgetModel.build(settings(), emptyMap(), now, zone).emptyText)
    }

    @Test
    fun `stories of removed topics are not shown`() {
        val m = WidgetModel.build(settings(), mapOf("gone" to listOf(story("gone", 0))), now, zone)
        assertTrue(m.stories.isEmpty())
    }

    @Test
    fun `undated story shows just the source, and odd names still get a letter`() {
        val undated = story("f1", 0, source = "“Stuff”").copy(publishedAt = null)
        val r = WidgetModel.build(settings(), mapOf("f1" to listOf(undated)), now, zone).stories.single()
        assertEquals("“Stuff”", r.meta)
        assertEquals("S", r.letter)
        assertEquals("•", WidgetModel.letterFor("—"))
    }

    // Videos (Figma "Widget · 1 · Videos mixed in with the stories")

    private fun kinds(rows: List<WidgetModel.Row>) = rows.joinToString(" ") { if (it.isVideo) "V" else "S" }

    @Test
    fun `4x4 shows story, story, video, story, story, video`() {
        val m = WidgetModel.build(settings(), saved, now, zone, videos)
        val rows = m.rows(small = false)
        assertEquals("S S V S S V", kinds(rows))
        assertEquals(m.stories.take(4), rows.filterNot { it.isVideo })
    }

    @Test
    fun `4x2 shows the best story, then the best video`() {
        val m = WidgetModel.build(settings(), saved, now, zone, videos)
        val rows = m.rows(small = true)
        assertEquals("S V", kinds(rows))
        assertEquals(m.stories.first(), rows[0])
        assertEquals(m.videos.first(), rows[1])
    }

    @Test
    fun `the two videos come from two different channels`() {
        val m = WidgetModel.build(settings(), saved, now, zone, videos)
        assertEquals(2, m.videos.size)
        assertEquals(setOf("1News", "FORMULA 1"), m.videos.map { it.meta.substringBefore(" ·") }.toSet())
    }

    @Test
    fun `with no videos the widget is as before`() {
        val m = WidgetModel.build(settings(), saved, now, zone, emptyMap())
        assertEquals("S S S S S", kinds(m.rows(small = false)))
        assertEquals(m.stories, m.rows(small = false))
        assertEquals(m.stories.take(2), m.rows(small = true))
    }

    @Test
    fun `with no channels the widget is as before`() {
        val m = WidgetModel.build(settings(channels = emptyList()), saved, now, zone, videos)
        assertTrue(m.videos.isEmpty())
        assertEquals(m.stories, m.rows(small = false))
    }

    @Test
    fun `with one video the last slot falls back to a story`() {
        val m = WidgetModel.build(settings(), saved, now, zone, mapOf(oneNews.id to listOf(video(oneNews, 0))))
        assertEquals("S S V S S S", kinds(m.rows(small = false)))
        assertEquals("S V", kinds(m.rows(small = true)))
    }

    @Test
    fun `removed channels' videos are not shown`() {
        val m = WidgetModel.build(settings(channels = listOf(f1)), saved, now, zone, videos)
        assertEquals(listOf("FORMULA 1 · 2h ago"), m.videos.map { it.meta })
        assertEquals("S S V S S S", kinds(m.rows(small = false)))
    }

    @Test
    fun `a video row has a dark VIDEO label, its title, channel and age, and opens on YouTube`() {
        val m = WidgetModel.build(settings(), emptyMap(), now, zone, mapOf(f1.id to listOf(video(f1, 0, ageHours = 5))))
        val r = m.videos.single()
        assertEquals(WidgetModel.VIDEO_LABEL, r.topic)
        assertEquals("VIDEO", r.topic)
        assertEquals("FORMULA 1 video 0", r.title)
        assertEquals("FORMULA 1 · 5h ago", r.meta)
        assertEquals("https://www.youtube.com/watch?v=UC2-0", r.link)
        assertEquals("UC2-0", r.videoId)
        assertNull(r.host)
    }

    @Test
    fun `a video with no channel name in the feed uses the channel's saved name`() {
        val m = WidgetModel.build(settings(), emptyMap(), now, zone, mapOf(f1.id to listOf(video(f1, 0, name = ""))))
        assertEquals("FORMULA 1 · 2h ago", m.videos.single().meta)
    }

    @Test
    fun `videos with no stories yet still show, without the empty text`() {
        val m = WidgetModel.build(settings(), emptyMap(), now, zone, videos)
        assertNull(m.emptyText)
        assertEquals("V V", kinds(m.rows(small = false)))
        assertEquals("V V", kinds(m.rows(small = true)))
    }

    @Test
    fun `stories stay first on both sizes when videos are added`() {
        val without = WidgetModel.build(settings(), saved, now, zone)
        val with = WidgetModel.build(settings(), saved, now, zone, videos)
        assertEquals(without.stories, with.stories)
        assertEquals(without.rows(small = true).first(), with.rows(small = true).first())
    }
}
