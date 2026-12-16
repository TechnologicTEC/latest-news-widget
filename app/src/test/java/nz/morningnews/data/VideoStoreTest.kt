package nz.morningnews.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoStoreTest {

    private val hour = 3_600_000L
    private val now = 10_000 * hour

    private fun v(n: Int, ageHours: Long, views: Long? = 100, ch: String = "c") =
        Video(ch, "id$n", "Video $n", "Chan", now - ageHours * hour, views, n)

    @Test
    fun `saves and loads videos by channel`() {
        val store = VideoStore(MemoryBytes())
        assertTrue(store.load().isEmpty())
        val data = mapOf("c" to listOf(v(0, 1), v(1, 2, views = null)), "d" to emptyList())
        store.save(data)
        assertEquals(data, store.load())
        assertEquals(1, store.changes.value)
    }

    @Test
    fun `a damaged file loads as nothing`() {
        val bytes = MemoryBytes().apply { write("{oops".toByteArray()) }
        assertTrue(VideoStore(bytes).load().isEmpty())
    }

    @Test
    fun `a new fetch comes first with fresh view counts, then older saved ones`() {
        val old = listOf(v(0, 30, views = 50), v(5, 40))
        val fresh = listOf(v(9, 1), v(0, 30, views = 900))
        val merged = VideoCachePolicy.merge(old, fresh, now)
        assertEquals(listOf("id9", "id0", "id5"), merged.map { it.videoId })
        assertEquals(900L, merged[1].views)
        assertEquals(listOf(0, 1, 2), merged.map { it.feedRank })
    }

    @Test
    fun `a failed fetch keeps saved videos, minus ones over two weeks old`() {
        val old = listOf(v(0, 10), v(1, 15 * 24))
        assertEquals(listOf("id0"), VideoCachePolicy.merge(old, null, now).map { it.videoId })
    }

    @Test
    fun `keeps at most 15 per channel and drops removed channels`() {
        val many = (0 until 30).map { v(it, it.toLong()) }
        assertEquals(15, VideoCachePolicy.merge(emptyList(), many, now).size)
        val all = VideoCachePolicy.mergeAll(
            listOf(Channel("c", "C")),
            mapOf("c" to listOf(v(0, 1)), "gone" to listOf(v(1, 1, ch = "gone"))),
            mapOf("c" to null),
            now,
        )
        assertEquals(setOf("c"), all.keys)
    }
}
