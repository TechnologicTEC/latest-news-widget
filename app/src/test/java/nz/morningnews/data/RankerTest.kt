package nz.morningnews.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RankerTest {

    private val now = 1_800_000_000_000L
    private val hour = 3_600_000L

    private val words = listOf("alpha", "bravo", "charlie", "delta", "echo", "foxtrot", "golf", "hotel", "india", "juliet")

    /** Headlines that share no words with each other, so none get folded together. */
    private fun distinct(prefix: String, i: Int) =
        "$prefix $prefix${words[i]}one $prefix${words[i]}two $prefix${words[i]}three"

    private fun art(
        topic: String, title: String, source: String, hoursAgo: Long?, rank: Int, link: String = "$topic/$title/$source",
    ) = Article(topic, title, link, source, null, hoursAgo?.let { now - it * hour }, rank)

    @Test
    fun `same story from different outlets counts as similar`() {
        assertTrue(Ranker.similar(
            "Lawson confirmed at Racing Bulls for 2027 season",
            "Racing Bulls confirm Lawson for 2027 season",
        ))
        assertFalse(Ranker.similar(
            "Lawson confirmed at Racing Bulls for 2027 season",
            "Dairy prices lift at latest global auction",
        ))
    }

    @Test
    fun `forTopic folds duplicates, counts outlets and keeps the highest-ranked copy`() {
        val list = listOf(
            art("f1", "Lawson confirmed at Racing Bulls for 2027 season", "NZ Herald", 2, 0),
            art("f1", "Teams test new 2027 tyres in Abu Dhabi", "Autosport", 5, 1),
            art("f1", "Racing Bulls confirm Lawson for 2027 season", "Stuff", 3, 2),
        )
        val out = Ranker.forTopic(list, now)
        assertEquals(2, out.size)
        assertEquals("NZ Herald", out[0].article.source)
        assertEquals(2, out[0].outlets)
    }

    @Test
    fun `fresher and higher-ranked stories come first`() {
        val list = listOf(
            art("farm", "Old story about wool prices", "RNZ", 20, 0),
            art("farm", "Dairy prices lift at latest global auction", "Farmers Weekly", 1, 1),
        )
        assertEquals("Farmers Weekly", Ranker.forTopic(list, now)[0].article.source)
    }

    @Test
    fun `forTopic respects the cap`() {
        val list = (0 until 10).map { art("t", distinct("headline", it), "S$it", 1, it) }
        assertEquals(6, Ranker.forTopic(list, now, cap = 6).size)
    }

    @Test
    fun `stories with no date still rank, just lower`() {
        val list = listOf(
            art("t", "Story with no publish date given", "A", null, 0),
            art("t", "Story published one hour ago today", "B", 1, 0),
        )
        assertEquals("B", Ranker.forTopic(list, now)[0].article.source)
    }

    @Test
    fun `widget takes at most two per topic and five in all`() {
        val byTopic = mapOf(
            "f1" to Ranker.forTopic((0 until 5).map { art("f1", distinct("formula", it), "F$it", 1, it) }, now),
            "nz" to Ranker.forTopic((0 until 5).map { art("nz", distinct("politics", it), "N$it", 2, it) }, now),
            "farm" to Ranker.forTopic((0 until 5).map { art("farm", distinct("farming", it), "R$it", 3, it) }, now),
        )
        val picks = Ranker.forWidget(byTopic)
        assertEquals(5, picks.size)
        assertTrue(picks.groupingBy { it.article.topicId }.eachCount().values.all { it <= 2 })
    }

    @Test
    fun `widget shows one story from each topic before any second stories`() {
        val byTopic = (1..6).associate { t ->
            "t$t" to Ranker.forTopic((0 until 4).map { art("t$t", distinct("topic$t", it), "S$t$it", t.toLong(), it) }, now)
        }
        val picks = Ranker.forWidget(byTopic, total = 5)
        assertEquals(5, picks.map { it.article.topicId }.distinct().size)
    }

    @Test
    fun `widget fills with second stories when there are few topics`() {
        val byTopic = mapOf(
            "a" to Ranker.forTopic((0 until 4).map { art("a", distinct("first", it), "A$it", 1, it) }, now),
            "b" to Ranker.forTopic((0 until 4).map { art("b", distinct("second", it), "B$it", 2, it) }, now),
        )
        val picks = Ranker.forWidget(byTopic, total = 5, perTopic = 2)
        assertEquals(4, picks.size)
        assertEquals(listOf("a", "b", "a", "b"), picks.map { it.article.topicId })
    }

    @Test
    fun `widget shows a story found under two topics only once`() {
        val shared = "Lawson confirmed at Racing Bulls for 2027 season"
        val byTopic = mapOf(
            "f1" to Ranker.forTopic(listOf(art("f1", shared, "NZ Herald", 1, 0, link = "same")), now),
            "lawson" to Ranker.forTopic(listOf(art("lawson", shared, "NZ Herald", 1, 0, link = "same")), now),
        )
        assertEquals(1, Ranker.forWidget(byTopic).size)
    }
}
