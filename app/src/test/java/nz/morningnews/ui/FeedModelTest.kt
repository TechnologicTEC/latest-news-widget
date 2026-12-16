package nz.morningnews.ui

import nz.morningnews.data.Article
import nz.morningnews.data.Channel
import nz.morningnews.data.Video
import nz.morningnews.data.SettingsStore
import nz.morningnews.data.Topic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class FeedModelTest {

    private val zone = ZoneId.of("Pacific/Auckland")
    private val now = ZonedDateTime.of(2026, 12, 15, 9, 0, 0, 0, zone).toInstant().toEpochMilli()
    private val sixTwelve = ZonedDateTime.of(2026, 12, 15, 6, 12, 0, 0, zone).toInstant().toEpochMilli()
    private val topics = listOf(Topic("f1", "Formula 1", "F1", colorIndex = 0), Topic("farm", "Farming", "farming", colorIndex = 4))
    private val story = Article("f1", "Lawson confirmed at Racing Bulls", "https://x/1", "NZ Herald", null, now - 7_200_000, 0)

    private fun settings(updated: Long? = sixTwelve, error: String? = null) =
        SettingsStore.Settings(topics, 420, updated, error)

    @Test
    fun `shows the date, the update time and each topic in order`() {
        val m = FeedModel.build(settings(), mapOf("f1" to listOf(story)), refreshing = false, now = now, zone = zone)
        assertEquals("Tuesday 15 December", m.date)
        assertEquals("Updated 6:12am", m.status)
        assertNull(m.notice)
        assertEquals(listOf("f1", "farm"), m.sections.map { it.topic.id })
        assertEquals(listOf(story), m.sections[0].stories)
        assertEquals("No stories from the last 3 days.", m.sections[1].emptyText)
    }

    @Test
    fun `says when it is fetching`() {
        val m = FeedModel.build(settings(updated = null), emptyMap(), refreshing = true, now = now, zone = zone)
        assertEquals("Getting new stories…", m.status)
        assertEquals("Getting the latest stories…", m.sections[0].emptyText)
        assertNull(m.notice)
    }

    @Test
    fun `offline with saved stories says when they are from`() {
        val m = FeedModel.build(settings(error = "No internet"), mapOf("f1" to listOf(story)), false, now, zone)
        assertEquals("No internet right now. These stories are from 6:12am today.", m.notice)
    }

    @Test
    fun `offline with nothing saved says stories will come`() {
        val m = FeedModel.build(settings(updated = null, error = "No internet"), emptyMap(), false, now, zone)
        assertEquals("No internet right now. Stories will appear once you're back online.", m.notice)
        assertEquals("", m.status)
    }

    private val a = Channel("UCa", "Rich Does Politics")
    private val b = Channel("UCb", "FORMULA 1")
    private fun v(ch: Channel, n: Int, ageHours: Long) =
        Video(ch.id, "${ch.id}-$n", "${ch.name} video $n", ch.name, now - ageHours * 3_600_000, 1000, n)

    private fun withChannels(vararg ch: Channel) = settings().copy(channels = ch.toList())

    @Test
    fun `shows the best videos with their channel and age, 3 first then the rest`() {
        val saved = mapOf(a.id to (0 until 5).map { v(a, it, 2L + it) }, b.id to (0 until 5).map { v(b, it, 3L + it) })
        val m = FeedModel.build(withChannels(a, b), emptyMap(), false, now, zone, saved)
        assertEquals(6, m.videos.size) // At most 3 from each channel.
        assertEquals(3, m.firstVideos.size)
        assertEquals(3, m.moreVideos.size)
        val first = m.videos[0]
        assertEquals("Rich Does Politics video 0", first.title)
        assertEquals("Rich Does Politics", first.channel)
        assertEquals("2 hours ago", first.age)
        assertEquals("https://www.youtube.com/watch?v=UCa-0", first.link)
    }

    @Test
    fun `a removed channel's videos aren't shown, and no channels means no videos`() {
        val saved = mapOf(a.id to listOf(v(a, 0, 1)), b.id to listOf(v(b, 0, 1)))
        val m = FeedModel.build(withChannels(b), emptyMap(), false, now, zone, saved)
        assertEquals(listOf("UCb-0"), m.videos.map { it.videoId })
        assertTrue(FeedModel.build(withChannels(), emptyMap(), false, now, zone, saved).videos.isEmpty())
        assertTrue(FeedModel.build(withChannels(a, b), emptyMap(), false, now, zone).videos.isEmpty())
    }

    @Test
    fun `ages start with a capital letter`() {
        val m = FeedModel.build(withChannels(a), emptyMap(), false, now, zone, mapOf(a.id to listOf(v(a, 0, 30))))
        assertEquals("Yesterday", m.videos[0].age)
    }
}
