package com.programmersbox.novel.shared

import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.tabs.NavKeyRoutes
import org.koin.dsl.koinApplication
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The pages that this module adds to the Android and the desktop app. */
class NovelNavigationTest {
    @Test
    fun `the settings of a source have a page`() {
        val koin = koinApplication { modules(novelSharedModule()) }
        try {
            val routes = NavKeyRoutes(koin.koin.getAll())
            assertTrue(routes.routable(Screen.SourcePreferences("lnreader:foo")))
            assertFalse(routes.routable(Screen.RecentScreen))
        } finally {
            koin.close()
        }
    }
}
