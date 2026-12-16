package nz.morningnews.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SettingsStoreTest {

    @get:Rule val tmp = TemporaryFolder()
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    @After fun tearDown() = scope.cancel()

    private fun store() = SettingsStore(MemoryPreferences())

    @Test
    fun `works with a real DataStore file`() = runBlocking {
        val store = SettingsStore(
            PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "settings.preferences_pb") },
        )
        store.setWakeMinutes(390) // One write: Windows can't replace the file a second time.
        assertEquals(390, store.current().wakeMinutes)
    }

    @Test
    fun `starts with the starter topics and a 7am wake time`() = runBlocking {
        val s = store().current()
        assertEquals(StarterTopics.all, s.topics)
        assertEquals(7 * 60, s.wakeMinutes)
        assertNull(s.lastUpdated)
        assertNull(s.lastError)
    }

    @Test
    fun `topics keep their names, searches, regions and colours`() = runBlocking {
        val store = store()
        val topics = listOf(
            Topic("a", "Rugby", "\"All Blacks\" OR rugby", Region.NZ, 6),
            Topic("b", "US politics", "Congress", Region.US, 3),
            Topic("c", "Cricket", "cricket -IPL", Region.UK, 0),
        )
        store.setTopics(topics)
        assertEquals(topics, store.current().topics)
    }

    @Test
    fun `remembers the wake time`() = runBlocking {
        val store = store()
        store.setWakeMinutes(6 * 60 + 15)
        assertEquals(375, store.current().wakeMinutes)
    }

    @Test
    fun `a failure is cleared by the next successful update`() = runBlocking {
        val store = store()
        store.markUpdated(1_000L)
        store.markFailed("No internet")
        store.current().let {
            assertEquals(1_000L, it.lastUpdated)
            assertEquals("No internet", it.lastError)
        }
        store.markUpdated(2_000L)
        store.current().let {
            assertEquals(2_000L, it.lastUpdated)
            assertNull(it.lastError)
        }
    }

    @Test
    fun `starts with the starter channels and remembers changes`() = runBlocking {
        val store = store()
        assertEquals(StarterChannels.all, store.current().channels)
        val mine = listOf(Channel("UCxPAYgO8OpFev3PUTKbsxNw", "1News"))
        store.setChannels(mine)
        assertEquals(mine, store.current().channels)
        store.setChannels(emptyList())
        assertEquals(emptyList<Channel>(), store.current().channels)
    }

    @Test
    fun `remembers when videos were last fetched, separately from the news`() = runBlocking {
        val store = store()
        assertNull(store.current().videosUpdated)
        store.markUpdated(1_000L)
        assertNull(store.current().videosUpdated)
        store.markVideosUpdated(2_000L)
        assertEquals(2_000L, store.current().videosUpdated)
        assertEquals(1_000L, store.current().lastUpdated)
    }
}
