package nz.morningnews.widget

import nz.morningnews.data.Article
import nz.morningnews.data.SettingsStore
import nz.morningnews.data.Topic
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

    private fun settings(updated: Long? = sixTwelve, error: String? = null) =
        SettingsStore.Settings(topics, 420, updated, error)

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
        assertEquals(WidgetModel.MEDIUM_COUNT, m.rows.size)
        assertEquals(setOf("FORMULA 1", "NZ POLITICS", "FARMING"), m.rows.take(3).map { it.topic }.toSet())
        assertTrue(m.rows.groupBy { it.topic }.values.all { it.size <= 2 })
    }

    @Test
    fun `each row has its topic colour, source, age, site and letter`() {
        val m = WidgetModel.build(settings(), mapOf("nz" to listOf(story("nz", 0, source = "RNZ"))), now, zone)
        val r = m.rows.single()
        assertEquals("NZ POLITICS", r.topic)
        assertEquals(2, r.colorIndex)
        assertEquals("RNZ · 2h ago", r.meta)
        assertEquals("nzherald.co.nz", r.host)
        assertEquals("R", r.letter)
        assertEquals("https://x/nz/0", r.link)
    }

    @Test
    fun `small widget's two stories are the medium widget's first two`() {
        val five = WidgetModel.build(settings(), saved, now, zone).rows
        assertEquals(2, five.take(WidgetModel.SMALL_COUNT).map { it.topic }.distinct().size)
    }

    @Test
    fun `offline keeps the saved stories and says when they are from`() {
        val m = WidgetModel.build(settings(error = "No internet"), saved, now, zone)
        assertEquals("No internet · stories from 6:12am", m.status)
        assertEquals(5, m.rows.size)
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
        assertTrue(m.rows.isEmpty())
    }

    @Test
    fun `undated story shows just the source, and odd names still get a letter`() {
        val undated = story("f1", 0, source = "“Stuff”").copy(publishedAt = null)
        val r = WidgetModel.build(settings(), mapOf("f1" to listOf(undated)), now, zone).rows.single()
        assertEquals("“Stuff”", r.meta)
        assertEquals("S", r.letter)
        assertEquals("•", WidgetModel.letterFor("—"))
    }
}
