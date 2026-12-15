package com.programmersbox.manga.shared

import androidx.datastore.core.DataStore
import com.programmersbox.datastore.mangasettings.MangaSettings
import com.programmersbox.mangasettings.MangaNewSettingsSerializer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onStart

/** A settings store that emits nothing while [settings] is null (still loading) and counts its collectors. */
class FakeMangaSettingsStore(initial: MangaSettings? = MangaNewSettingsSerializer.defaultValue) : DataStore<MangaSettings> {
    val settings = MutableStateFlow(initial)
    var collections = 0
        private set

    override val data: Flow<MangaSettings> = settings.filterNotNull().onStart { collections++ }

    override suspend fun updateData(transform: suspend (t: MangaSettings) -> MangaSettings): MangaSettings =
        transform(settings.filterNotNull().first()).also { settings.value = it }
}
