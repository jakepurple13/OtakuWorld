package com.programmersbox.desktop

import ca.gosyer.appdirs.AppDirs
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.SettingsSerializer
import com.programmersbox.datastore.createDataStore
import com.programmersbox.kmpmodels.KmpExternalCustomApiServicesCatalog
import com.programmersbox.kmpmodels.NativeCatalogs
import com.programmersbox.lnreader.LnReaderCatalog
import com.programmersbox.lnreader.LnSettingsAccess
import com.programmersbox.lnreader.lnReaderModule
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import java.io.File
import java.util.UUID
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertSame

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
                // Like the app's own module.
                single { NativeCatalogs(getAll()) }
            },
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
}
