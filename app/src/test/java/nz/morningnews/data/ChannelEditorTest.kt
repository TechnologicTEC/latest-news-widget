package nz.morningnews.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class ChannelEditorTest {

    private fun ch(n: Int, handle: String? = "@c$n") = Channel("UC" + "$n".padStart(22, 'x'), "Channel $n", handle)

    @Test
    fun `the starting list is the reader's 14 channels, each once, with real ids`() {
        val all = StarterChannels.all
        assertEquals(14, all.size)
        assertEquals(all.size, all.map { it.id }.distinct().size)
        assertTrue(all.all { YouTubeFeeds.isChannelId(it.id) && it.handle!!.startsWith("@") })
        assertTrue(ChannelEditor.canAdd(all))
    }

    @Test
    fun `adds at the end, once, and removes`() {
        val list = listOf(ch(1), ch(2))
        val added = ChannelEditor.add(list, ch(3).copy(name = "  Channel 3 "))
        assertEquals(listOf(ch(1), ch(2), ch(3)), added)
        assertEquals(added, ChannelEditor.add(added, ch(2)))
        assertEquals(listOf(ch(1), ch(3)), ChannelEditor.remove(added, ch(2).id))
    }

    @Test
    fun `stops at 20 channels`() {
        val full = (1..ChannelEditor.MAX_CHANNELS).map { ch(it) }
        assertFalse(ChannelEditor.canAdd(full))
        assertTrue(runCatching { ChannelEditor.add(full, ch(99)) }.isFailure)
    }

    @Test
    fun `shows the channel's @name, or nothing`() {
        assertEquals("@Formula1", ChannelEditor.linkText(Channel("UCB_qr75-ydFVKSF9Dmo6izg", "F1", "@Formula1")))
        assertNull(ChannelEditor.linkText(ch(1, handle = null)))
    }

    @Test
    fun `channels with and without handles survive saving`() {
        val list = listOf(ch(1), ch(2, handle = null))
        assertEquals(list, Json.channelsFromString(Json.channelsToString(list)))
        // Saved by phase 2, before handles existed.
        assertEquals(listOf(Channel("UCa", "A")), Json.channelsFromString("""[{"id":"UCa","name":"A"}]"""))
    }

    private fun adder(settings: SettingsStore, find: suspend (String) -> Channel?) = ChannelAdder(settings, find)

    @Test
    fun `adding a found channel saves it`() = runBlocking {
        val settings = SettingsStore(MemoryPreferences()).apply { setChannels(listOf(ch(1))) }
        val result = adder(settings) { ch(2) }.add("@c2")
        assertEquals(AddChannelResult.Added(ch(2)), result)
        assertEquals(listOf(ch(1), ch(2)), settings.current().channels)
    }

    @Test
    fun `says when it's already there, not found, offline or full`() = runBlocking {
        val settings = SettingsStore(MemoryPreferences()).apply { setChannels(listOf(ch(1))) }
        assertEquals(AddChannelResult.AlreadyThere(ch(1)), adder(settings) { ch(1).copy(handle = null) }.add("x"))
        assertEquals(AddChannelResult.NotFound, adder(settings) { null }.add("x"))
        assertEquals(AddChannelResult.NotFound, adder(settings) { throw IllegalStateException("odd page") }.add("x"))
        assertEquals(AddChannelResult.Offline, adder(settings) { throw IOException("No internet") }.add("x"))
        settings.setChannels((1..ChannelEditor.MAX_CHANNELS).map { ch(it) })
        assertEquals(AddChannelResult.Full, adder(settings) { ch(99) }.add("x"))
        assertEquals(1, settings.current().channels.count { it.id == ch(1).id })
    }
}
