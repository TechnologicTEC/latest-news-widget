package nz.morningnews.data

import org.xmlpull.v1.XmlPullParser
import java.io.InputStream
import java.time.OffsetDateTime

/**
 * Reads a YouTube channel or playlist feed (Atom) into plain items.
 * Like [RssParser], the XmlPullParser is passed in so unit tests run on the JVM.
 */
class AtomParser(private val newParser: () -> XmlPullParser) {

    data class Item(
        val videoId: String,
        val title: String,
        /** The video's page; Shorts have "/shorts/" in it. */
        val link: String,
        val publishedAt: Long?,
        val views: Long?,
    ) {
        val isShort: Boolean get() = "/shorts/" in link
    }

    /** [channelName] is the feed's author, or null if it had none. */
    data class Feed(val channelName: String?, val items: List<Item>)

    fun parse(input: InputStream): Feed {
        val p = newParser()
        // Namespaces off: tags keep their prefixes, e.g. "yt:videoId".
        p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        p.setInput(input, null)
        var channelName: String? = null
        val items = mutableListOf<Item>()
        var event = p.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                when {
                    p.name == "entry" -> readEntry(p)?.let(items::add)
                    p.name == "author" && p.depth == 2 -> channelName = readAuthorName(p) ?: channelName
                }
            }
            event = p.next()
        }
        return Feed(channelName, items)
    }

    private fun readAuthorName(p: XmlPullParser): String? {
        val depth = p.depth
        var name: String? = null
        while (true) {
            val event = p.next()
            if (event == XmlPullParser.END_DOCUMENT) break
            if (event == XmlPullParser.END_TAG && p.depth == depth) break
            if (event == XmlPullParser.START_TAG && p.name == "name") name = p.nextText().trim().ifEmpty { null }
        }
        return name
    }

    private fun readEntry(p: XmlPullParser): Item? {
        val depth = p.depth
        var videoId: String? = null
        var title: String? = null
        var link: String? = null
        var published: String? = null
        var views: Long? = null
        while (true) {
            val event = p.next()
            if (event == XmlPullParser.END_DOCUMENT) break
            if (event == XmlPullParser.END_TAG && p.depth == depth) break
            if (event != XmlPullParser.START_TAG) continue
            val direct = p.depth == depth + 1
            when {
                direct && p.name == "yt:videoId" -> videoId = p.nextText().trim()
                direct && p.name == "title" -> title = p.nextText().trim()
                direct && p.name == "published" -> published = p.nextText()
                direct && p.name == "link" && p.getAttributeValue(null, "rel") == "alternate" ->
                    link = p.getAttributeValue(null, "href")?.trim()
                // Inside media:group / media:community.
                p.name == "media:statistics" -> views = p.getAttributeValue(null, "views")?.trim()?.toLongOrNull()
            }
        }
        val id = videoId.orEmpty()
        val name = title.orEmpty()
        if (id.isEmpty() || name.isEmpty()) return null
        return Item(id, name, link ?: "https://www.youtube.com/watch?v=$id", parseDate(published), views)
    }

    companion object {
        /** Atom dates look like "2026-12-15T15:00:18+00:00". Returns epoch millis, or null if unreadable. */
        fun parseDate(text: String?): Long? {
            if (text.isNullOrBlank()) return null
            return runCatching { OffsetDateTime.parse(text.trim()).toInstant().toEpochMilli() }.getOrNull()
        }
    }
}
