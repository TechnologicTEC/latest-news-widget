package nz.morningnews.ui

import nz.morningnews.data.Article
import nz.morningnews.data.SettingsStore
import nz.morningnews.data.Topic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
}
