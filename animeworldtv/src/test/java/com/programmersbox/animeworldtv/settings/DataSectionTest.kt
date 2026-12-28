package com.programmersbox.animeworldtv.settings

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.navigation3.runtime.NavKey
import com.programmersbox.animeworldtv.data.BackupKey
import com.programmersbox.animeworldtv.data.DataPage
import com.programmersbox.animeworldtv.data.RestoreKey
import com.programmersbox.animeworldtv.data.StorageKey
import com.programmersbox.animeworldtv.downloads.EpisodeFiles
import com.programmersbox.animeworldtv.downloads.TestDrives
import com.programmersbox.animeworldtv.downloads.TvDownloads
import com.programmersbox.animeworldtv.player.TestPreferences
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.settings.sections.DataSection
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.otakuDataStore
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class DataSectionTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val drives by lazy { TestDrives() }
    private val page by lazy { DataPage(compose) }

    @Before
    fun setUp() {
        otakuDataStore = TestPreferences()
    }

    @After
    fun tearDown() {
        drives.delete()
    }

    @Test
    fun each_row_opens_its_page() {
        runBlocking { DataStoreHandling().tvDownloadDrive.set(TestDrives.USB) }
        val koin = koinApplication {
            modules(module {
                single { EpisodeFiles(drives.context) { flowOf(emptyList()) } }
                single { DataStoreHandling() }
            })
        }
        page.show {
            KoinIsolatedContext(koin) { SettingsScreen(mapOf(SettingsSection.Data to DataSection)) }
        }
        page.waitFor("6.7 GB free")
        compose.press(Key.DirectionRight)
        page.waitForFocus("Back up")
        page.waitFor("Download folder", "SanDisk USB drive")
        listOf<Pair<String, NavKey>>(
            "Back up" to BackupKey, "Restore" to RestoreKey(), "Download folder" to TvDownloads, "Free up space" to StorageKey,
        ).forEach { (title, key) ->
            page.goTo(title)
            page.ok()
            assertEquals(key, page.navigation.backStack.last())
        }
    }
}
