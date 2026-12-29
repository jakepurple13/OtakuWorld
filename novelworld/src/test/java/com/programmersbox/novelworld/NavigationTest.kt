package com.programmersbox.novelworld

import androidx.navigation3.runtime.entryProvider
import com.programmersbox.kmpuiviews.presentation.Screen
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.koin.compose.navigation3.EntryProviderInstaller
import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.dsl.koinApplication

/** The pages that the app adds to the shared ones. */
@OptIn(KoinExperimentalAPI::class)
class NavigationTest {
    @Test
    fun sourcePreferencesHasAPage() {
        val koin = koinApplication { modules(appModule) }
        val installers = koin.koin.getAll<EntryProviderInstaller>()
        val pages = entryProvider<Any>(fallback = { error("No page for $it") }) { installers.forEach { it() } }
        assertNotNull(pages(Screen.SourcePreferences("lnreader:foo")))
        koin.close()
    }
}
