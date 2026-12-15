package nz.morningnews.data

import org.xmlpull.v1.XmlPullParser
import java.io.InputStream
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/**
 * Reads an RSS 2.0 feed (as served by Google News search) into plain items.
 * The XmlPullParser is passed in so unit tests can run on the JVM
 * (the app passes android.util.Xml.newPullParser()).
 */
class RssParser(private val newParser: () -> XmlPullParser) {

    data class Item(
        val title: String,
        val link: String,
        val source: String,
        val sourceUrl: String?,
        val publishedAt: Long?,
    )

    fun parse(input: InputStream): List<Item> {
        val p = newParser()
        p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        p.setInput(input, null)
        val items = mutableListOf<Item>()
        var event = p.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && p.name == "item") {
                readItem(p)?.let(items::add)
            }
            event = p.next()
        }
        return items
    }

    private fun readItem(p: XmlPullParser): Item? {
        var title: String? = null
        var link: String? = null
        var source = ""
        var sourceUrl: String? = null
        var pubDate: String? = null
        val depth = p.depth
        while (true) {
            val event = p.next()
            if (event == XmlPullParser.END_DOCUMENT) break
            if (event == XmlPullParser.END_TAG && p.depth == depth) break
            if (event != XmlPullParser.START_TAG || p.depth != depth + 1) continue
            when (p.name) {
                "title" -> title = p.nextText()
                "link" -> link = p.nextText()
                "pubDate" -> pubDate = p.nextText()
                "source" -> {
                    sourceUrl = p.getAttributeValue(null, "url")?.trim()?.ifEmpty { null }
                    source = p.nextText().trim()
                }
            }
        }
        val rawTitle = title?.trim().orEmpty()
        val url = link?.trim().orEmpty()
        if (rawTitle.isEmpty() || url.isEmpty()) return null
        val (clean, src) = splitTitle(rawTitle, source)
        return Item(clean, url, src, sourceUrl, parseDate(pubDate))
    }

    companion object {
        /**
         * Google News titles end with " - Source". Remove that suffix, and use it
         * as the source name when the feed gave none.
         */
        fun splitTitle(rawTitle: String, source: String): Pair<String, String> {
            val title = rawTitle.trim()
            if (source.isNotBlank()) {
                val suffix = " - $source"
                return if (title.endsWith(suffix) && title.length > suffix.length) {
                    title.removeSuffix(suffix).trim() to source
                } else {
                    title to source
                }
            }
            val cut = title.lastIndexOf(" - ")
            if (cut > 0) {
                val tail = title.substring(cut + 3).trim()
                if (tail.isNotEmpty() && tail.length <= 40) return title.substring(0, cut).trim() to tail
            }
            return title to ""
        }

        /** RSS dates look like "Tue, 15 Dec 2026 06:33:35 GMT". Returns epoch millis, or null if unreadable. */
        fun parseDate(text: String?): Long? {
            if (text.isNullOrBlank()) return null
            return runCatching {
                ZonedDateTime.parse(text.trim(), DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()
            }.getOrNull()
        }
    }
}
