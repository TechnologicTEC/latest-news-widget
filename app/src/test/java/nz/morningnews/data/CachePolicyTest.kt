package nz.morningnews.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CachePolicyTest {

    private val hour = 3_600_000L
    private val now = 1_000 * hour

    private fun a(n: Int, ageHours: Long?, topic: String = "f1", rank: Int = n) =
        Article(topic, "Story $n", "https://x/$n", "Src", null, ageHours?.let { now - it * hour }, rank)

    @Test
    fun `new stories come first in feed order, then older saved ones newest first`() {
        val old = listOf(a(10, 30), a(11, 5), a(1, 2))
        val fresh = listOf(a(1, 2), a(2, 1))
        val merged = CachePolicy.merge(old, fresh, now)
        assertEquals(listOf("https://x/1", "https://x/2", "https://x/11", "https://x/10"), merged.map { it.link })
        assertEquals(listOf(0, 1, 2, 3), merged.map { it.feedRank })
    }

    @Test
    fun `stories older than 3 days are dropped`() {
        val old = listOf(a(1, 71), a(2, 73))
        val fresh = listOf(a(3, 1), a(4, 80))
        val merged = CachePolicy.merge(old, fresh, now)
        assertEquals(listOf("https://x/3", "https://x/1"), merged.map { it.link })
    }

    @Test
    fun `keeps at most 20 per topic`() {
        val old = (100 until 130).map { a(it, 10) }
        val fresh = (0 until 25).map { a(it, 1) }
        val merged = CachePolicy.merge(old, fresh, now)
        assertEquals(CachePolicy.MAX_PER_TOPIC, merged.size)
        assertEquals((0 until 20).map { "https://x/$it" }, merged.map { it.link })
    }

    @Test
    fun `a failed fetch keeps the saved stories, minus old ones`() {
        val old = listOf(a(1, 2, rank = 0), a(2, 100, rank = 1), a(3, null, rank = 2))
        val merged = CachePolicy.merge(old, null, now)
        assertEquals(listOf("https://x/1", "https://x/3"), merged.map { it.link })
    }

    @Test
    fun `undated saved stories are dropped once a fetch works`() {
        val merged = CachePolicy.merge(listOf(a(1, null)), listOf(a(2, null)), now)
        assertEquals(listOf("https://x/2"), merged.map { it.link })
    }

    @Test
    fun `removed topics lose their stories and new topics start empty`() {
        val topics = listOf(Topic("f1", "F1", "F1"), Topic("new", "New", "new"))
        val old = mapOf("f1" to listOf(a(1, 1)), "gone" to listOf(a(2, 1, topic = "gone")))
        val merged = CachePolicy.mergeAll(topics, old, mapOf("f1" to null, "new" to null), now)
        assertEquals(setOf("f1", "new"), merged.keys)
        assertEquals(1, merged.getValue("f1").size)
        assertTrue(merged.getValue("new").isEmpty())
    }

    @Test
    fun `saved formula1_com stories are removed, even when a fetch fails`() {
        val f1 = a(1, 2).copy(sourceUrl = "https://www.formula1.com")
        val other = a(2, 2).copy(sourceUrl = "https://speedcafe.com")
        assertEquals(listOf("https://x/3", "https://x/2"), CachePolicy.merge(listOf(f1, other), listOf(a(3, 1)), now).map { it.link })
        assertEquals(listOf("https://x/2"), CachePolicy.merge(listOf(f1, other), null, now).map { it.link })
    }
}
