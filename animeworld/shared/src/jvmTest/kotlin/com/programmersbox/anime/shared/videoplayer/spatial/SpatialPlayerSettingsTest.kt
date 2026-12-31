package com.programmersbox.anime.shared.videoplayer.spatial

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.programmersbox.datastore.otakuDataStore
import kotlinx.coroutines.runBlocking
import okio.Path.Companion.toOkioPath
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals

class SpatialPlayerSettingsTest {
    @Test
    fun player_settings_keep_their_defaults_and_choices() = runBlocking {
        otakuDataStore = PreferenceDataStoreFactory.createWithPath(
            produceFile = { File(createTempDirectory("spatial-player").toFile(), "otaku.preferences_pb").toOkioPath() },
        )
        assertEquals(ScreenSize.Medium, playerScreenSize.get())
        assertEquals(true, playerSidePanel.get())

        ScreenSize.entries.forEach {
            playerScreenSize.set(it)
            assertEquals(it, playerScreenSize.get())
        }
        playerSidePanel.set(false)
        assertEquals(false, playerSidePanel.get())

        otakuDataStore.edit { it[stringPreferencesKey("player_screen_size")] = "Enormous" }
        assertEquals(ScreenSize.Medium, playerScreenSize.get())
    }
}
