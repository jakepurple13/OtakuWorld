package com.programmersbox.desktop

import androidx.lifecycle.viewModelScope
import androidx.navigation3.runtime.NavKey
import ca.gosyer.appdirs.AppDirs
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.SettingsSerializer
import com.programmersbox.datastore.createDataStore
import com.programmersbox.kmpmodels.KmpExternalCustomApiServicesCatalog
import com.programmersbox.kmpmodels.NativeCatalogs
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.tabs.CoreNavKeySerializers
import com.programmersbox.kmpuiviews.tabs.NavKeyRoutes
import com.programmersbox.kmpuiviews.tabs.TabSessionStore
import com.programmersbox.kmpuiviews.tabs.navKeyJson
import com.programmersbox.lnreader.InstalledLnPlugin
import com.programmersbox.lnreader.LnPluginSetting
import com.programmersbox.lnreader.LnReaderCatalog
import com.programmersbox.lnreader.LnSettingsAccess
import com.programmersbox.lnreader.lnReaderModule
import com.programmersbox.lnreader.repo.LnPluginEntry
import com.programmersbox.lnreader.runtime.LnPluginInfo
import com.programmersbox.novel.shared.novelSharedModule
import com.programmersbox.novel.shared.settings.PluginSettingsStore
import com.programmersbox.novel.shared.settings.PluginSettingsViewModel
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import org.koin.core.parameter.parametersOf
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import java.io.File
import java.util.UUID
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** The LNReader catalog as Koin wires it in `main.kt`. */
class LnReaderWiringTest {
    private val root = createTempDirectory("novelworld-wiring").toFile()

    // A unique app name keeps the Koin-resolved stores out of the real user directories.
    private val appDirs = AppDirs { appName = "NovelWorldWiringTest-${UUID.randomUUID()}"; appAuthor = "test" }
    private val settings = NewSettingsHandling(
        createDataStore(FileSystem.SYSTEM, SettingsSerializer()) { File(root, "settings.pb").toOkioPath() },
    )
    private val koin = koinApplication {
        modules(
            module {
                single { appDirs }
                single { settings }
                single { SourceRepository() }
                single<InAppNotifier> { DefaultInAppNotifier() }
                // Like the app's own module.
                single { NativeCatalogs(getAll()) }
            },
            novelSharedModule(),
            lnReaderModule,
        )
    }

    @AfterTest
    fun cleanUp() {
        koin.close()
        root.deleteRecursively()
        File(appDirs.getUserDataDir()).deleteRecursively()
        File(appDirs.getUserCacheDir()).deleteRecursively()
    }

    @Test
    fun `the app has the catalog and it starts empty`() = runBlocking {
        val catalog = assertIs<LnReaderCatalog>(koin.koin.get<NativeCatalogs>().catalogs.single())
        assertEquals("LNReader", catalog.name)
        assertSame(catalog, koin.koin.get<KmpExternalCustomApiServicesCatalog>())
        assertSame<Any>(catalog, koin.koin.get<LnSettingsAccess>())
        catalog.initialize()
        assertEquals(emptyList(), catalog.getSources())
        assertEquals(emptyList(), settings.trustedLnReaderRepos.first())
    }

    @Test
    fun `the settings of an installed plugin reach their screen`() = runBlocking {
        val repo = "https://a.test/plugins.json"
        val plugin = InstalledLnPlugin(
            repoKey = repo,
            entry = LnPluginEntry("foo", "Foo", "https://foo.test/", "English", "1.0.0", "https://a.test/foo.js"),
            info = LnPluginInfo(
                id = "foo", name = "Foo", site = "https://foo.test/", version = "1.0.0",
                settings = mapOf("url" to JsonObject(mapOf("label" to JsonPrimitive("Url"), "value" to JsonPrimitive("x")))),
                imageHeaders = emptyMap(), hasLatest = false, hasParsePage = false,
            ),
        )
        File(appDirs.getUserDataDir(), "lnreader-plugins/installed.json").run {
            parentFile.mkdirs()
            writeText(Json.encodeToString(listOf(plugin)))
        }
        settings.addTrustedLnReaderRepo(repo)
        koin.koin.get<LnReaderCatalog>().initialize()

        assertSame(koin.koin.get<PluginSettingsStore>(), koin.koin.get<PluginSettingsStore>())
        val viewModel = koin.koin.get<PluginSettingsViewModel> { parametersOf("lnreader:foo") }
        assertEquals(listOf<LnPluginSetting>(LnPluginSetting.Text("url", "Url", "x")), viewModel.state.settings)
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun `a tab with the settings of a plugin is saved and restored`() {
        val page = Screen.SourcePreferences("lnreader:foo")
        val tabs = TabSessionStore(File(root, "tabs.json"), navKeyJson(listOf(CoreNavKeySerializers)))
        assertEquals<NavKey?>(page, tabs.decode(assertNotNull(tabs.encode(page))))
        assertTrue(NavKeyRoutes(koin.koin.getAll()).routable(page))
    }
}
