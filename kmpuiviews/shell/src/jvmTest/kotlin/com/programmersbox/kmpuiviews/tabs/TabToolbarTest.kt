package com.programmersbox.kmpuiviews.tabs

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import com.programmersbox.kmpuiviews.BuildType
import com.programmersbox.kmpuiviews.domain.AppUpdateCheck
import com.programmersbox.kmpuiviews.testing.createTestDataStoreHandling
import com.programmersbox.kmpuiviews.domain.AppUpdateRepository
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.updates.DesktopUpdater
import com.programmersbox.kmpuiviews.updates.UpdatePrefs
import com.programmersbox.kmpuiviews.updates.UpdateTrack
import com.programmersbox.kmpuiviews.updates.UpdaterEngine
import com.programmersbox.kmpuiviews.utils.AppConfig
import com.programmersbox.kmpuiviews.utils.ToolbarExtra
import dev.nucleusframework.updater.DownloadProgress
import dev.nucleusframework.updater.UpdateInfo
import dev.nucleusframework.updater.UpdateResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import org.koin.compose.KoinApplication
import org.koin.dsl.module
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class TabToolbarTest {
    private val keys = TabKeys(emptyList())
    private fun label(key: NavKey) = keys.labelOf(key).text

    @Test
    fun shortPathHasNoEllipsis() {
        val stack = listOf(Screen.RecentScreen, Screen.HistoryScreen, Screen.Settings)
        assertEquals(
            (listOf("MangaWorld") + stack.map(::label)).joinToString(" / "),
            tabPath("MangaWorld", stack, keys),
        )
    }

    @Test
    fun longPathKeepsTheLastThreeAfterAnEllipsis() {
        val stack = listOf(Screen.RecentScreen, Screen.HistoryScreen, Screen.Settings, Screen.CustomListScreen, Screen.FavoriteScreen)
        assertEquals(
            (listOf("MangaWorld", "…") + stack.takeLast(3).map(::label)).joinToString(" / "),
            tabPath("MangaWorld", stack, keys),
        )
    }

    /** An updater that never runs, so the update chip stays hidden. */
    private object NoUpdates : UpdaterEngine {
        override val currentVersion = "1.0.0"
        override val track = UpdateTrack.Stable
        override fun isSupported() = false
        override suspend fun check(): UpdateResult = error("not used")
        override fun download(info: UpdateInfo): Flow<DownloadProgress> = emptyFlow()
        override fun installAndRestart(file: File) = Unit
        override fun consumeUpdateEvent() = null
        override val foundReleasePage: String? = null
    }

    private object NoPrefs : UpdatePrefs {
        override suspend fun checkOnLaunch() = false
        override suspend fun downloadInBackground() = false
        override suspend fun skippedVersion() = ""
        override suspend fun setSkippedVersion(version: String) = Unit
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun toolbarExtras_rendered() = runComposeUiTest {
        val tabKeys = TabKeys(listOf(CoreTabKeyProvider))
        val controller = TabsController(
            homeNav = TabNavigation3Actions(Screen.RecentScreen),
            keys = tabKeys,
            prefs = TabPrefsSnapshot(clickOpensNewTab = false),
        )
        val toolbarModule = module {
            single { tabKeys }
            single { AppConfig("MangaWorld", BuildType.NoFirebase, isDebug = true) }
            single { AppUpdateCheck() }
            single { createTestDataStoreHandling() }
            single { AppUpdateRepository(get(), get(), installedVersion = { "1.0.0" }, fetch = { null }) }
            single { DesktopUpdater(NoUpdates, NoPrefs, CoroutineScope(StandardTestDispatcher())) }
            single<ToolbarExtra> { ToolbarExtra { Box(it.size(24.dp).testTag("extra")) } }
        }
        setContent {
            KoinApplication(application = { modules(toolbarModule) }) {
                TabToolbar(controller.windows.first().tabs.first(), controller)
            }
        }

        onNodeWithTag("extra").assertIsDisplayed()
    }
}
