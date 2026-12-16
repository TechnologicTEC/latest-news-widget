package nz.morningnews.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoRankerTest {

    private val hour = 3_600_000L
    private val day = 24 * hour
    private val now = 10_000 * hour

    private fun v(channel: String, n: Int, ageHours: Long, views: Long? = 1000, rank: Int = n) =
        Video(channel, "$channel-$n", "$channel video $n", channel.uppercase(), now - ageHours * hour, views, rank)

    @Test
    fun `newer videos come first when views are usual`() {
        val list = listOf(v("a", 0, 40, 4000), v("a", 1, 2, 200), v("a", 2, 100, 10000))
        assertEquals(listOf("a-1", "a-0", "a-2"), VideoRanker.forChannel(list, now).map { it.video.videoId })
    }

    @Test
    fun `a video doing much better than the channel's usual moves up`() {
        // Same age; "a-1" has 20 times the views of the others.
        val list = listOf(v("a", 0, 24, 1000), v("a", 1, 24, 20_000, rank = 1), v("a", 2, 24, 1000))
        assertEquals("a-1", VideoRanker.forChannel(list, now).first().video.videoId)
    }

    @Test
    fun `a big channel doesn't win just for being big`() {
        val big = listOf(v("big", 0, 30, 1_000_000), v("big", 1, 30, 1_000_000))
        val small = listOf(v("small", 0, 3, 500), v("small", 1, 30, 1000))
        val best = VideoRanker.best(mapOf("big" to big, "small" to small), now)
        assertEquals("small-0", best.first().video.videoId)
    }

    @Test
    fun `only the last week, or the last two weeks for a quiet channel`() {
        val busy = listOf(v("busy", 0, 10), v("busy", 1, 10 * 24))
        val quiet = listOf(v("quiet", 0, 10 * 24), v("quiet", 1, 20 * 24))
        assertEquals(listOf("busy-0"), VideoRanker.forChannel(busy, now).map { it.video.videoId })
        assertEquals(listOf("quiet-0"), VideoRanker.forChannel(quiet, now).map { it.video.videoId })
        assertTrue(VideoRanker.forChannel(listOf(v("old", 0, 30 * 24)), now).isEmpty())
    }

    @Test
    fun `channels take turns, at most 3 each, up to 10 in all`() {
        val byChannel = ('a'..'e').associate { c -> "$c" to (0 until 5).map { v("$c", it, 2L + it * 5) } }
        val best = VideoRanker.best(byChannel, now)
        assertEquals(VideoRanker.APP_TOTAL, best.size)
        // The first five are each channel's best.
        assertEquals(5, best.take(5).map { it.video.channelId }.distinct().size)
        assertTrue(best.groupBy { it.video.channelId }.values.all { it.size <= VideoRanker.APP_PER_CHANNEL })
    }

    @Test
    fun `the widget gets two videos from two channels`() {
        val byChannel = mapOf(
            "a" to listOf(v("a", 0, 1), v("a", 1, 2)),
            "b" to listOf(v("b", 0, 5)),
        )
        val w = VideoRanker.best(byChannel, now, VideoRanker.WIDGET_TOTAL, VideoRanker.WIDGET_PER_CHANNEL)
        assertEquals(listOf("a-0", "b-0"), w.map { it.video.videoId })
    }

    @Test
    fun `the same video twice is shown once, and missing views or dates are fine`() {
        val list = listOf(v("a", 0, 5), v("a", 0, 5), v("a", 1, 6, views = null))
        val best = VideoRanker.best(mapOf("a" to list), now)
        assertEquals(listOf("a-0", "a-1"), best.map { it.video.videoId })
        val undated = Video("a", "x", "t", "A", null, null, 0)
        assertTrue(VideoRanker.forChannel(listOf(undated), now).isEmpty())
    }

    @Test
    fun `no channels, no videos`() {
        assertTrue(VideoRanker.best(emptyMap(), now).isEmpty())
        assertTrue(VideoRanker.best(mapOf("a" to emptyList()), now).isEmpty())
    }
}
