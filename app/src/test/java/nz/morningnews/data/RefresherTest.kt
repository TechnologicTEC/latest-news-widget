package nz.morningnews.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.atomic.AtomicInteger

class RefresherTest {

    @get:Rule val tmp = TemporaryFolder()

    private val hour = 3_600_000L
    private val now = 1_000 * hour
    private val topics = listOf(Topic("f1", "F1", "F1"), Topic("farm", "Farming", "farming"), Topic("nz", "NZ", "nz"))

    private fun a(topic: String, n: Int, ageHours: Long = 1) =
        Article(topic, "$topic story$n about event$n today$n", "https://x/$topic/$n", "Src", "https://www.site$n.example/x", now - ageHours * hour, n)

    /** Returns canned stories, or throws for topics listed in [failing]. Tracks how many fetches overlap. */
    private class FakeSource(val stories: Map<String, List<Article>>, val failing: Set<String> = emptySet()) : NewsSource {
        val active = AtomicInteger()
        val fetches = AtomicInteger()
        var maxActive = 0
        override suspend fun fetch(topic: Topic): List<Article> {
            fetches.incrementAndGet()
            val n = active.incrementAndGet()
            synchronized(this) { maxActive = maxOf(maxActive, n) }
            try {
                delay(20)
                if (topic.id in failing) throw IOException("No internet")
                return stories[topic.id].orEmpty()
            } finally {
                active.decrementAndGet()
            }
        }
    }

    private class CountingHttp : Http {
        val urls = mutableListOf<String>()
        override fun <T> get(url: String, read: (InputStream) -> T): T {
            synchronized(urls) { urls += url }
            return read(byteArrayOf(1, 2, 3).inputStream())
        }
    }

    private val settings by lazy {
        SettingsStore(MemoryPreferences())
            .also { runBlocking { it.setTopics(topics) } }
    }
    private val articles by lazy { ArticleStore(MemoryBytes()) }

    private fun setup(source: NewsSource, http: Http = CountingHttp()): Triple<Refresher, SettingsStore, ArticleStore> {
        val icons = IconCache(File(tmp.root, "icons"), http, { now }, Dispatchers.IO)
        return Triple(Refresher(settings, articles, source, icons, { now }, Dispatchers.IO), settings, articles)
    }

    @Test
    fun `saves every topic's stories and the time`() = runBlocking {
        val source = FakeSource(topics.associate { t -> t.id to listOf(a(t.id, 0), a(t.id, 1)) })
        val (refresher, settings, articles) = setup(source)
        val outcome = refresher.refresh()
        assertEquals(listOf("f1", "farm", "nz"), outcome.updated)
        assertEquals(2, articles.load().getValue("farm").size)
        assertEquals(now, settings.current().lastUpdated)
        assertTrue("fetched ${source.maxActive} at once", source.maxActive <= 2)
    }

    @Test
    fun `a topic that fails keeps its saved stories`() = runBlocking {
        val (first, _, articles) = setup(FakeSource(topics.associate { t -> t.id to listOf(a(t.id, 0)) }))
        first.refresh()
        val (second, _, _) = setup(
            FakeSource(topics.associate { t -> t.id to listOf(a(t.id, 5)) }, failing = setOf("farm")),
        )
        val outcome = second.refresh()
        assertEquals(listOf("farm"), outcome.failed)
        val saved = articles.load()
        assertEquals(listOf("https://x/farm/0"), saved.getValue("farm").map { it.link })
        assertEquals("https://x/f1/5", saved.getValue("f1").first().link)
    }

    @Test
    fun `with no internet nothing is lost and the last good time stays`() = runBlocking {
        val (first, settings, articles) = setup(FakeSource(topics.associate { t -> t.id to listOf(a(t.id, 0)) }))
        first.refresh()
        val before = articles.load()
        val (offline, _, _) = setup(FakeSource(emptyMap(), failing = topics.map { it.id }.toSet()))
        val outcome = offline.refresh()
        assertTrue(outcome.allFailed)
        assertEquals(before, articles.load())
        assertEquals(now, settings.current().lastUpdated)
        assertNotNull(settings.current().lastError)
    }

    @Test
    fun `fetches each site's icon once`() = runBlocking {
        val http = CountingHttp()
        val source = FakeSource(topics.associate { t -> t.id to listOf(a(t.id, 0), a(t.id, 1)) })
        val (refresher, settings, _) = setup(source, http)
        refresher.refresh()
        refresher.refresh()
        assertEquals(2, http.urls.size) // site0 and site1, shared by all three topics
        assertNull(settings.current().lastError)
    }

    @Test
    fun `opening the app only fetches when stories are over an hour old`() = runBlocking {
        val source = FakeSource(topics.associate { t -> t.id to listOf(a(t.id, 0)) })
        val (refresher, settings, _) = setup(source)
        settings.markUpdated(now - 30 * 60_000)
        assertNull(refresher.refreshIfStale())
        settings.markUpdated(now - 2 * hour)
        assertNotNull(refresher.refreshIfStale())
        assertEquals(now, settings.current().lastUpdated)
        assertEquals(false, refresher.running.value)
        settings.markFailed("No internet")
        assertNotNull("retries after a failure", refresher.refreshIfStale())
    }

    @Test
    fun `tells the widget after saving, again when new icons arrive, and when offline`() = runBlocking {
        val icons = IconCache(File(tmp.root, "icons"), CountingHttp(), { now }, Dispatchers.IO)
        var calls = 0
        fun make(source: NewsSource) =
            Refresher(settings, articles, source, icons, { now }, Dispatchers.IO, onChanged = { calls++ })
        val source = FakeSource(topics.associate { t -> t.id to listOf(a(t.id, 0)) })
        make(source).refresh()
        assertEquals("stories saved + icons fetched", 2, calls)
        make(source).refresh()
        assertEquals("icons already saved: one redraw", 3, calls)
        make(FakeSource(emptyMap(), failing = topics.map { it.id }.toSet())).refresh()
        assertEquals("offline still redraws, to say so", 4, calls)
    }

    @Test
    fun `a fetch that waits for another one skips if that one just got fresh stories`() = runBlocking {
        val source = FakeSource(topics.associate { t -> t.id to listOf(a(t.id, 0)) })
        val (refresher, _, _) = setup(source)
        // The regular job and the morning job start together; only one should fetch.
        val first = async { refresher.refresh() }
        val second = async { refresher.refreshIfStale(15 * 60_000L) }
        assertNotNull(first.await())
        assertNull(second.await())
        assertEquals(topics.size, source.fetches.get())
    }

    // ---- Videos ----

    private val channels = listOf(Channel("UCaaaaaaaaaaaaaaaaaaaaaa", "A"), Channel("UCbbbbbbbbbbbbbbbbbbbbbb", "B"))

    private fun video(ch: Channel, n: Int, ageHours: Long = 2) =
        Video(ch.id, "${ch.name}$n", "${ch.name} video $n", ch.name, now - ageHours * hour, 100, n)

    private class FakeVideos(val videos: Map<String, List<Video>>, val failing: Set<String> = emptySet()) : VideoSource {
        override suspend fun fetch(channel: Channel): List<Video> {
            delay(5)
            if (channel.id in failing) throw IOException("503")
            return videos[channel.id].orEmpty()
        }
        override suspend fun nameOf(channelId: String): String? = null
    }

    private fun setupWithVideos(
        news: NewsSource,
        videos: VideoSource,
        http: CountingHttp = CountingHttp(),
        onChanged: suspend () -> Unit = {},
    ): Pair<Refresher, VideoStore> {
        runBlocking { settings.setChannels(channels) }
        val store = VideoStore(MemoryBytes())
        val thumbs = ThumbCache(File(tmp.root, "thumbs"), http, Dispatchers.IO)
        val refresher = Refresher(
            settings, articles, news, null, { now }, Dispatchers.IO,
            onChanged = onChanged,
            video = Refresher.VideoParts(videos, store, thumbs),
            videoRetryPauseMs = 1,
        )
        return refresher to store
    }

    private fun allNews() = FakeSource(topics.associate { t -> t.id to listOf(a(t.id, 0)) })

    @Test
    fun `saves each channel's videos and fetches their pictures`() = runBlocking {
        val http = CountingHttp()
        val videos = FakeVideos(channels.associate { c -> c.id to listOf(video(c, 0), video(c, 1)) })
        val (refresher, store) = setupWithVideos(allNews(), videos, http)
        val outcome = refresher.refresh()
        assertEquals(channels.map { it.id }, outcome.videosUpdated)
        assertEquals(2, store.load().getValue(channels[0].id).size)
        val pictures = http.urls.filter { "ytimg" in it }
        assertEquals(4, pictures.size)
        assertTrue(File(tmp.root, "thumbs/A0.jpg").exists())
    }

    @Test
    fun `a channel that fails keeps its videos, and videos never mean no internet`() = runBlocking {
        val good = FakeVideos(channels.associate { c -> c.id to listOf(video(c, 0)) })
        val (first, store) = setupWithVideos(allNews(), good)
        first.refresh()
        val failing = FakeVideos(emptyMap(), failing = channels.map { it.id }.toSet())
        val second = Refresher(
            settings, articles, allNews(), null, { now }, Dispatchers.IO,
            video = Refresher.VideoParts(failing, store, null),
            videoRetryPauseMs = 1,
        )
        val outcome = second.refresh()
        assertEquals(channels.map { it.id }, outcome.videosFailed)
        assertEquals(1, store.load().getValue(channels[1].id).size)
        assertNull("news worked, so no error", settings.current().lastError)
    }

    @Test
    fun `a removed channel's videos and pictures go`() = runBlocking {
        val videos = FakeVideos(channels.associate { c -> c.id to listOf(video(c, 0)) })
        val (refresher, store) = setupWithVideos(allNews(), videos)
        refresher.refresh()
        settings.setChannels(channels.take(1))
        refresher.refresh()
        assertEquals(setOf(channels[0].id), store.load().keys)
        assertTrue(File(tmp.root, "thumbs/A0.jpg").exists())
        assertTrue(!File(tmp.root, "thumbs/B0.jpg").exists())
    }

    @Test
    fun `tells the widget once the news is saved, and again with the videos`() = runBlocking {
        var calls = 0
        val videos = FakeVideos(channels.associate { c -> c.id to listOf(video(c, 0)) })
        val (refresher, _) = setupWithVideos(allNews(), videos, onChanged = { calls++ })
        refresher.refresh()
        assertEquals(2, calls)
    }

    @Test
    fun `the news is done before the videos, so the app stops saying it's fetching`() = runBlocking {
        var runningWhileVideos: Boolean? = null
        lateinit var refresher: Refresher
        val slowVideos = object : VideoSource {
            override suspend fun fetch(channel: Channel): List<Video> {
                runningWhileVideos = refresher.running.value
                return listOf(video(channel, 0))
            }
            override suspend fun nameOf(channelId: String): String? = null
        }
        refresher = setupWithVideos(allNews(), slowVideos).first
        refresher.refresh()
        assertEquals(false, runningWhileVideos)
        assertTrue(articles.load().isNotEmpty())
    }

    @Test
    fun `a channel YouTube was too busy for gets a second go`() = runBlocking {
        var tries = 0
        val busyOnce = object : VideoSource {
            override suspend fun fetch(channel: Channel): List<Video> {
                if (channel.id == channels[1].id && tries++ == 0) throw HttpStatusException(503)
                return listOf(video(channel, 0))
            }
            override suspend fun nameOf(channelId: String): String? = null
        }
        val (refresher, store) = setupWithVideos(allNews(), busyOnce)
        val outcome = refresher.refresh()
        assertEquals(channels.map { it.id }, outcome.videosUpdated)
        assertEquals(1, store.load().getValue(channels[1].id).size)
    }

    @Test
    fun `with no internet at all, videos aren't tried twice`() = runBlocking {
        val calls = AtomicInteger()
        val offline = object : VideoSource {
            override suspend fun fetch(channel: Channel): List<Video> {
                calls.incrementAndGet()
                throw IOException("No internet")
            }
            override suspend fun nameOf(channelId: String): String? = null
        }
        setupWithVideos(allNews(), offline).first.refresh()
        assertEquals(channels.size, calls.get())
    }
}
