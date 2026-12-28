@file:OptIn(ExperimentalMaterial3WindowSizeClassApi::class)

package com.programmersbox.kmpuiviews.spatial

import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.programmersbox.datastore.otakuDataStore
import kotlinx.coroutines.test.runTest
import okio.Path.Companion.toOkioPath
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals

class SpatialSettingsTest {

    private val phone = WindowSizeClass.calculateFromSize(DpSize(400.dp, 800.dp))

    @Test
    fun phone_width_is_untouched_without_a_layout() {
        assertEquals(WindowWidthSizeClass.Compact, spatialWindowSize(phone, null).widthSizeClass)
    }

    @Test
    fun full_space_is_always_expanded() {
        val actual = spatialWindowSize(phone, RegisteringSpatialLayout(SpatialSlots()))

        assertEquals(WindowWidthSizeClass.Expanded, actual.widthSizeClass)
        assertEquals(phone.heightSizeClass, actual.heightSizeClass)
    }

    @Test
    fun unknown_saved_values_fall_back() = runTest {
        otakuDataStore = PreferenceDataStoreFactory.createWithPath(
            produceFile = { File(createTempDirectory("spatial").toFile(), "otaku.preferences_pb").toOkioPath() },
        )
        assertEquals(Space.Home, xrOpenIn.get())
        assertEquals(Surroundings.MyRoom, xrSurroundings.get())

        otakuDataStore.edit {
            it[stringPreferencesKey("xr_open_in")] = "Moon"
            it[stringPreferencesKey("xr_surroundings")] = "Moon"
        }
        assertEquals(Space.Home, xrOpenIn.get())
        assertEquals(Surroundings.MyRoom, xrSurroundings.get())

        xrOpenIn.set(Space.Full)
        xrSurroundings.set(Surroundings.Virtual)
        assertEquals(Space.Full, xrOpenIn.get())
        assertEquals(Surroundings.Virtual, xrSurroundings.get())
    }
}
