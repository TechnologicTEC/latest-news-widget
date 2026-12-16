package nz.morningnews.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** The reader's choices and the refresh status, kept in Preferences DataStore. */
class SettingsStore(private val store: DataStore<Preferences>) {

    data class Settings(
        /** Topics in the order shown; each carries its own region. */
        val topics: List<Topic>,
        /** When the reader usually wakes up, in minutes after midnight. */
        val wakeMinutes: Int,
        /** When stories were last fetched successfully (epoch millis), or null if never. */
        val lastUpdated: Long?,
        /** Why the last refresh failed, or null if it worked. */
        val lastError: String?,
        /** The YouTube channels whose videos are shown, in the order they were added. */
        val channels: List<Channel> = StarterChannels.all,
        /** When at least one channel's videos were last fetched (epoch millis), or null if never. */
        val videosUpdated: Long? = null,
    )

    val settings: Flow<Settings> = store.data.map { p ->
        Settings(
            topics = p[TOPICS]?.let { runCatching { Json.topicsFromString(it) }.getOrNull() }
                ?: StarterTopics.all,
            wakeMinutes = p[WAKE] ?: DEFAULT_WAKE_MINUTES,
            lastUpdated = p[UPDATED],
            lastError = p[ERROR],
            channels = p[CHANNELS]?.let { runCatching { Json.channelsFromString(it) }.getOrNull() }
                ?: StarterChannels.all,
            videosUpdated = p[VIDEOS_UPDATED],
        )
    }

    suspend fun current(): Settings = settings.first()

    suspend fun setTopics(topics: List<Topic>) {
        store.edit { it[TOPICS] = Json.topicsToString(topics) }
    }

    suspend fun setChannels(channels: List<Channel>) {
        store.edit { it[CHANNELS] = Json.channelsToString(channels) }
    }

    suspend fun setWakeMinutes(minutes: Int) {
        require(minutes in 0 until 24 * 60)
        store.edit { it[WAKE] = minutes }
    }

    suspend fun markUpdated(at: Long) {
        store.edit {
            it[UPDATED] = at
            it.remove(ERROR)
        }
    }

    suspend fun markVideosUpdated(at: Long) {
        store.edit { it[VIDEOS_UPDATED] = at }
    }

    suspend fun markFailed(reason: String) {
        store.edit { it[ERROR] = reason }
    }

    companion object {
        const val DEFAULT_WAKE_MINUTES = 7 * 60
        private val TOPICS = stringPreferencesKey("topics")
        private val WAKE = intPreferencesKey("wake_minutes")
        private val UPDATED = longPreferencesKey("last_updated")
        private val ERROR = stringPreferencesKey("last_error")
        private val CHANNELS = stringPreferencesKey("channels")
        private val VIDEOS_UPDATED = longPreferencesKey("videos_updated")
    }
}
