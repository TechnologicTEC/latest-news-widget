package nz.morningnews.data

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.InputStream
import java.io.InputStreamReader
import java.net.URLEncoder

/** What a pasted YouTube link points at. */
sealed interface ChannelLink {
    /** A link with the channel's id in it: youtube.com/channel/UC… */
    data class Id(val id: String) : ChannelLink

    /** A channel page without the id: youtube.com/@name, /c/name or /user/name. */
    data class Page(val url: String) : ChannelLink {
        /** "@name", if the page is an @ page. */
        val handle: String? get() = url.substringAfterLast('/').takeIf { it.startsWith("@") }
    }

    /** A video: the channel is whoever uploaded it. */
    data class Video(val videoId: String) : ChannelLink

    /** Not a YouTube link. */
    data object Invalid : ChannelLink

    companion object {
        private val URL = Regex("""(?:https?://)?(?:[a-z0-9-]+\.)?(?:youtube\.com|youtu\.be)/[^\s]+""", RegexOption.IGNORE_CASE)
        private val VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")

        /**
         * Reads whatever was pasted: a link from YouTube's Share button
         * (often "https://youtube.com/@name?si=…"), a link copied from a
         * browser, text with a link in it, "@name" or a bare channel id.
         */
        fun parse(pasted: String): ChannelLink {
            val text = pasted.trim()
            if (YouTubeFeeds.isChannelId(text)) return Id(text)
            if (text.startsWith("@") && text.length > 1 && text.none { it.isWhitespace() }) {
                return Page("https://www.youtube.com/$text")
            }
            val match = URL.find(text)?.value ?: return Invalid
            val withScheme = if (match.contains("://")) match else "https://$match"
            val afterScheme = withScheme.substringAfter("://")
            val host = afterScheme.substringBefore('/').lowercase()
            val pathAndQuery = afterScheme.substringAfter('/', "")
            val path = pathAndQuery.substringBefore('?').substringBefore('#').trimEnd('/')
            val query = pathAndQuery.substringAfter('?', "").substringBefore('#')
            val parts = path.split('/').filter { it.isNotEmpty() }

            if (host == "youtu.be") {
                return parts.firstOrNull()?.takeIf { VIDEO_ID.matches(it) }?.let(::Video) ?: Invalid
            }
            val first = parts.firstOrNull() ?: return Invalid
            return when {
                first == "channel" -> parts.getOrNull(1)?.takeIf(YouTubeFeeds::isChannelId)?.let(::Id) ?: Invalid
                first.startsWith("@") && first.length > 1 -> Page("https://www.youtube.com/$first")
                (first == "c" || first == "user") && parts.size > 1 -> Page("https://www.youtube.com/$first/${parts[1]}")
                first == "watch" -> query.split('&')
                    .firstOrNull { it.startsWith("v=") }
                    ?.removePrefix("v=")
                    ?.takeIf { VIDEO_ID.matches(it) }
                    ?.let(::Video) ?: Invalid
                (first == "shorts" || first == "live") && parts.size > 1 ->
                    parts[1].takeIf { VIDEO_ID.matches(it) }?.let(::Video) ?: Invalid
                else -> Invalid
            }
        }

        private val PAGE_ID = listOf(
            Regex("""<link rel="canonical" href="https://www\.youtube\.com/channel/(UC[A-Za-z0-9_-]{22})""""),
            Regex("""feeds/videos\.xml\?channel_id=(UC[A-Za-z0-9_-]{22})"""),
        )

        /**
         * Finds the channel id in a channel page. The page is large (about
         * 1–3 MB; it arrives compressed), and the id is about a third of the
         * way in, so it reads in pieces and stops as soon as it finds it.
         */
        fun idFromPage(input: InputStream, maxChars: Int = 4_000_000): String? {
            val reader = InputStreamReader(input, Charsets.UTF_8)
            val buf = CharArray(16 * 1024)
            var window = ""
            var read = 0
            while (read < maxChars) {
                val n = reader.read(buf)
                if (n < 0) break
                read += n
                // Keep the end of the last piece, in case the id is split between two pieces.
                window = window.takeLast(200) + String(buf, 0, n)
                for (r in PAGE_ID) r.find(window)?.let { return it.groupValues[1] }
            }
            return null
        }
    }
}

/**
 * Turns a pasted link into a [Channel] with its real name, checking on
 * YouTube that its feed works. Returns null when the link isn't a YouTube
 * channel or video, or the channel can't be found. Throws IOException when
 * there's no internet.
 */
class ChannelFinder(
    private val http: Http,
    private val source: VideoSource,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    suspend fun find(pasted: String): Channel? = withContext(io) {
        val (id, handle) = idOf(ChannelLink.parse(pasted), hops = 2) ?: return@withContext null
        val name = source.nameOf(id) ?: return@withContext null
        Channel(id, name, handle)
    }

    /** The channel's id, and its "@name" when the link had one. */
    private fun idOf(link: ChannelLink, hops: Int): Pair<String, String?>? = when (link) {
        is ChannelLink.Id -> link.id to null
        is ChannelLink.Page -> notFoundIsNull { http.getAsDesktop(link.url) { ChannelLink.idFromPage(it) } }
            ?.let { it to link.handle }
        is ChannelLink.Video -> if (hops == 0) null else {
            // YouTube's oEmbed answer is small and names the uploader's page.
            val watch = "https://www.youtube.com/watch?v=${link.videoId}"
            val url = "https://www.youtube.com/oembed?format=json&url=${URLEncoder.encode(watch, "UTF-8")}"
            val author = notFoundIsNull {
                http.get(url) { JSONObject(it.readBytes().toString(Charsets.UTF_8)).optString("author_url") }
            }
            author?.takeIf { it.isNotBlank() }?.let { idOf(ChannelLink.parse(it), hops - 1) }
        }
        ChannelLink.Invalid -> null
    }

    /** A page that doesn't exist (404), or a private or removed video (401, 403), means "not found". */
    private fun <T> notFoundIsNull(block: () -> T): T? =
        try {
            block()
        } catch (e: HttpStatusException) {
            if (e.code in setOf(400, 401, 403, 404)) null else throw e
        }
}
