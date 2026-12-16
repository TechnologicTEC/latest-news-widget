package nz.morningnews.data

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.IOException

/** Where videos come from. Kept small, like [NewsSource]. */
interface VideoSource {
    /** A channel's latest videos (no Shorts), newest first. Throws IOException on network failure. */
    suspend fun fetch(channel: Channel): List<Video>

    /** The channel's name as YouTube shows it, or null if it has no feed. Throws IOException on network failure. */
    suspend fun nameOf(channelId: String): String?
}

object YouTubeFeeds {
    private val ID = Regex("UC[A-Za-z0-9_-]{22}")

    fun isChannelId(text: String) = ID.matches(text)

    /** The channel's normal videos without Shorts: its "UULF" playlist (not documented, but long-standing). */
    fun withoutShorts(channelId: String) =
        "https://www.youtube.com/feeds/videos.xml?playlist_id=UULF${channelId.removePrefix("UC")}"

    /** Everything the channel uploads, Shorts included. */
    fun all(channelId: String) = "https://www.youtube.com/feeds/videos.xml?channel_id=$channelId"

    /** The small (320 × 180, about 9 KB) picture of a video. */
    fun picture(videoId: String) = "https://i.ytimg.com/vi/$videoId/mqdefault.jpg"
}

/**
 * YouTube's free, keyless channel feeds. Each holds the channel's latest 15
 * uploads. Asks for the no-Shorts feed first, then the plain channel feed with
 * Shorts left out. YouTube often answers a feed with "503" for a moment
 * (about half the time when this was written), so it goes round both twice,
 * with short pauses, before giving up.
 */
class YouTubeRssSource(
    private val http: Http,
    private val parser: AtomParser,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val pauseMs: Long = 2_000,
) : VideoSource {

    override suspend fun fetch(channel: Channel): List<Video> = withContext(io) {
        val feed = load(channel.id)
        feed.items
            .filterNot { it.isShort }
            .mapIndexed { i, it ->
                Video(channel.id, it.videoId, it.title, feed.channelName ?: channel.name, it.publishedAt, it.views, i)
            }
    }

    override suspend fun nameOf(channelId: String): String? = withContext(io) {
        try {
            load(channelId).channelName
        } catch (e: HttpStatusException) {
            if (e.code == 404) null else throw e
        }
    }

    private suspend fun load(channelId: String): AtomParser.Feed {
        val tries = listOf(
            YouTubeFeeds.withoutShorts(channelId) to 0L,
            YouTubeFeeds.all(channelId) to 0L,
            YouTubeFeeds.withoutShorts(channelId) to pauseMs,
            YouTubeFeeds.all(channelId) to pauseMs,
        )
        var last: IOException? = null
        for ((url, pause) in tries) {
            if (pause > 0) {
                // Waiting only helps when YouTube answered; with no internet, stop now.
                if (last !is HttpStatusException) break
                delay(pause)
            }
            try {
                return http.get(url) { parser.parse(it) }
            } catch (e: HttpStatusException) {
                // The full channel feed says 404 only when there's no such channel: no point trying again.
                if (e.code == 404 && url == YouTubeFeeds.all(channelId)) throw e
                last = e
            } catch (e: IOException) {
                last = e
            }
        }
        throw last ?: IOException("No feed")
    }
}
