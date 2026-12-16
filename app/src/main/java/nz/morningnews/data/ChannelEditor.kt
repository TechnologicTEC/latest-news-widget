package nz.morningnews.data

/** Adding and removing video channels. Plain functions on the list, so they're easy to test. */
object ChannelEditor {

    /** Each channel is one small fetch per refresh; past this many it gets slow. */
    const val MAX_CHANNELS = 20

    fun canAdd(channels: List<Channel>) = channels.size < MAX_CHANNELS

    /** The channel already in the list with the same id, or null. */
    fun existing(channels: List<Channel>, channel: Channel): Channel? = channels.firstOrNull { it.id == channel.id }

    /** Adds at the end. Adding a channel that's already there changes nothing. */
    fun add(channels: List<Channel>, channel: Channel): List<Channel> {
        if (existing(channels, channel) != null) return channels
        require(canAdd(channels)) { "At most $MAX_CHANNELS channels" }
        return channels + channel.copy(name = channel.name.trim())
    }

    fun remove(channels: List<Channel>, id: String): List<Channel> = channels.filterNot { it.id == id }

    /**
     * What Settings shows under the channel's name: its "@name" as YouTube shows
     * it, or null. (The design had "youtube.com/@name", but with large text
     * that broke into pieces across three lines.)
     */
    fun linkText(channel: Channel): String? = channel.handle
}

/** What happened when the reader pasted a link into "Add a channel". */
sealed interface AddChannelResult {
    data class Added(val channel: Channel) : AddChannelResult
    data class AlreadyThere(val channel: Channel) : AddChannelResult
    data object NotFound : AddChannelResult
    data object Offline : AddChannelResult
    data object Full : AddChannelResult
}

/** Finds the channel behind a pasted link and adds it to the saved list. */
class ChannelAdder(
    private val settings: SettingsStore,
    private val find: suspend (String) -> Channel?,
) {
    suspend fun add(pasted: String): AddChannelResult {
        if (!ChannelEditor.canAdd(settings.current().channels)) return AddChannelResult.Full
        val found = try {
            find(pasted)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: java.io.IOException) {
            return AddChannelResult.Offline
        } catch (_: Exception) {
            null // A page YouTube changed, say: treat it as not found.
        } ?: return AddChannelResult.NotFound
        // Read the list again: it may have changed while YouTube was being asked.
        val channels = settings.current().channels
        ChannelEditor.existing(channels, found)?.let { return AddChannelResult.AlreadyThere(it) }
        if (!ChannelEditor.canAdd(channels)) return AddChannelResult.Full
        settings.setChannels(ChannelEditor.add(channels, found))
        return AddChannelResult.Added(found)
    }
}
