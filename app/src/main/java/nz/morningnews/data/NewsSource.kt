package nz.morningnews.data

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Where headlines come from. Kept small so Google News could be swapped for another source. */
interface NewsSource {
    /** Latest headlines for one topic, best first. Throws IOException on network failure. */
    suspend fun fetch(topic: Topic): List<Article>
}

/** Minimal HTTP GET, so tests can supply canned responses. */
interface Http {
    fun <T> get(url: String, read: (InputStream) -> T): T

    /**
     * The same, but as a desktop web browser. YouTube's channel pages only
     * name the channel's id in their desktop version.
     */
    fun <T> getAsDesktop(url: String, read: (InputStream) -> T): T = get(url, read)
}

/** The server answered with an error code, such as 404 or 503. */
class HttpStatusException(val code: Int) : IOException("HTTP $code")

/** Plain HttpURLConnection with short timeouts. No third-party HTTP library. */
class UrlConnectionHttp(
    private val connectTimeoutMs: Int = 10_000,
    private val readTimeoutMs: Int = 15_000,
) : Http {
    override fun <T> get(url: String, read: (InputStream) -> T): T = get(url, USER_AGENT, read)

    override fun <T> getAsDesktop(url: String, read: (InputStream) -> T): T = get(url, DESKTOP_AGENT, read)

    private fun <T> get(url: String, agent: String, read: (InputStream) -> T): T {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = connectTimeoutMs
            conn.readTimeout = readTimeoutMs
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent", agent)
            if (agent == DESKTOP_AGENT) conn.setRequestProperty("Accept-Language", "en")
            val code = conn.responseCode
            if (code !in 200..299) throw HttpStatusException(code)
            return conn.inputStream.buffered().use(read)
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        const val USER_AGENT = "Mozilla/5.0 (Linux; Android) LatestNewsWidget/1.0"
        const val DESKTOP_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) LatestNewsWidget/1.0"
    }
}

/**
 * Websites whose stories are left out. Google News dates a story by when it
 * last saw the page change, and formula1.com keeps updating old pages (race
 * time guides, "Why the Canadian Grand Prix is special"), so months-old pages
 * showed as "3h ago". Its real news is reported by the other F1 sites too.
 * They're dropped after fetching: adding "-site:formula1.com" to the search
 * made Google fill it with Facebook and TikTok posts instead.
 */
object SkippedSites {
    val hosts = setOf("formula1.com")

    fun has(sourceUrl: String?): Boolean {
        val host = IconCache.hostOf(sourceUrl) ?: return false
        return hosts.any { host == it || host.endsWith(".$it") }
    }
}

object GoogleNewsUrl {
    fun build(topic: Topic, window: String): String {
        val q = URLEncoder.encode("${topic.query.trim()} when:$window", "UTF-8")
        val r = topic.region
        return "https://news.google.com/rss/search?q=$q&hl=${r.hl}&gl=${r.gl}&ceid=${r.ceid}"
    }
}

/**
 * Google News RSS search. Asks for the last day; if a quiet topic returns fewer
 * than [minResults] stories (not counting [SkippedSites]), asks again for the last 3 days.
 */
class GoogleNewsRssSource(
    private val http: Http,
    private val parser: RssParser,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val minResults: Int = 3,
    private val maxResults: Int = 30,
) : NewsSource {

    override suspend fun fetch(topic: Topic): List<Article> = withContext(io) {
        var items = load(topic, "1d")
        if (items.size < minResults) {
            val wider = load(topic, "3d")
            if (wider.size > items.size) items = wider
        }
        items.take(maxResults).mapIndexed { i, it ->
            Article(topic.id, it.title, it.link, it.source, it.sourceUrl, it.publishedAt, i)
        }
    }

    private fun load(topic: Topic, window: String): List<RssParser.Item> =
        http.get(GoogleNewsUrl.build(topic, window)) { parser.parse(it) }.filterNot { SkippedSites.has(it.sourceUrl) }
}
