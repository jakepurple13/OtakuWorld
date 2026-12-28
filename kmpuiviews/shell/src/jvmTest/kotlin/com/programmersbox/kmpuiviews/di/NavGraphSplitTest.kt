package com.programmersbox.kmpuiviews.di

import com.programmersbox.kmpuiviews.BuildType
import com.programmersbox.kmpuiviews.presentation.navigation.buildKmpGraph
import com.programmersbox.kmpuiviews.utils.AppConfig
import org.koin.core.annotation.KoinInternalApi
import org.koin.core.module.Module
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NavGraphSplitTest {

    @Test
    fun kmpModule_has_no_screens() =
        assertTrue(kmpModule.allKeys().none { "RecentScreen" in it })

    // Guards the test above: proves the search text finds screens where they are
    @Test
    fun buildKmpGraph_has_the_screens() =
        assertTrue(buildKmpGraph().allKeys().any { "RecentScreen" in it })

    @Test
    fun syncAppId_defaults_to_the_app_name() =
        assertEquals("animeworld", AppConfig("AnimeWorld", BuildType.NoFirebase, false).syncAppId)

    @Test
    fun syncAppId_can_differ_from_the_app_name() =
        assertEquals("animeworld", AppConfig("AnimeWorldTV", BuildType.NoFirebase, false, syncAppId = "animeworld").syncAppId)

    /** The definition keys of this module and everything it includes. */
    @OptIn(KoinInternalApi::class)
    private fun Module.allKeys(): List<String> = mappings.keys.toList() + includedModules.flatMap { it.allKeys() }
}
