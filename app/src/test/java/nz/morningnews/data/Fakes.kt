package nz.morningnews.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/*
 * In-memory stand-ins for the on-disk stores. Both real stores save by renaming
 * a temp file over the old one, which works on Android but fails on a Windows
 * PC, so tests that save more than once use these.
 */

class MemoryPreferences : DataStore<Preferences> {
    private val state = MutableStateFlow(emptyPreferences())
    private val lock = Mutex()
    override val data: Flow<Preferences> = state
    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
        lock.withLock { transform(state.value).also { state.value = it } }
}

class MemoryBytes : ArticleStore.Bytes {
    private var data: ByteArray? = null
    override fun read(): ByteArray? = data
    override fun write(data: ByteArray) { this.data = data.copyOf() }
}
