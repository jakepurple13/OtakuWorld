package com.programmersbox.kmpuiviews.presentation.settings

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStore
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.favoritesdatabase.ItemDatabase
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.BuildType
import com.programmersbox.kmpuiviews.KmpGenericInfo
import com.programmersbox.kmpuiviews.PlatformFeatures
import com.programmersbox.kmpuiviews.domain.AppUpdateCheck
import com.programmersbox.kmpuiviews.domain.AppUpdateRepository
import com.programmersbox.kmpuiviews.domain.NavGraphSource
import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions
import com.programmersbox.kmpuiviews.presentation.settings.about.AboutScreen
import com.programmersbox.kmpuiviews.presentation.settings.about.DeveloperScreen
import com.programmersbox.kmpuiviews.presentation.settings.about.DiagnosticsScreen
import com.programmersbox.kmpuiviews.presentation.settings.ai.AiSettingsViewModel
import com.programmersbox.kmpuiviews.presentation.settings.ai.AiSettingsViewModelTest
import com.programmersbox.kmpuiviews.presentation.settings.behavior.BehaviorScreen
import com.programmersbox.kmpuiviews.presentation.settings.behavior.ContentReadingScreen
import com.programmersbox.kmpuiviews.presentation.settings.behavior.PrivacySecurityScreen
import com.programmersbox.kmpuiviews.presentation.settings.data.DataManagementScreen
import com.programmersbox.kmpuiviews.presentation.settings.integrations.IntegrationsScreen
import com.programmersbox.kmpuiviews.presentation.settings.search.SettingsSearchViewModel
import com.programmersbox.kmpuiviews.presentation.settings.sources.SourcesScreen
import com.programmersbox.kmpuiviews.releasenotes.InMemoryReleaseNotesStore
import com.programmersbox.kmpuiviews.releasenotes.ReleaseNotesRepository
import com.programmersbox.kmpuiviews.testing.EveryPlatformFeature
import com.programmersbox.kmpuiviews.testing.FakeAiText
import com.programmersbox.kmpuiviews.testing.FakeKmpGenericInfo
import com.programmersbox.kmpuiviews.testing.InMemoryAiSettings
import com.programmersbox.kmpuiviews.testing.NoPlatformFeature
import com.programmersbox.kmpuiviews.testing.clearAndJoin
import com.programmersbox.kmpuiviews.testing.createTestDataStoreHandling
import com.programmersbox.kmpuiviews.testing.createTestItemDatabase
import com.programmersbox.kmpuiviews.testing.createTestNewSettingsHandling
import com.programmersbox.kmpuiviews.utils.AppConfig
import com.programmersbox.kmpuiviews.utils.ComposeSettingsDsl
import com.programmersbox.kmpuiviews.utils.JvmAppLogo
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.kmpuiviews.utils.LocalNavHostPadding
import com.programmersbox.kmpuiviews.utils.LocalSourcesRepository
import com.programmersbox.kmpuiviews.utils.LocalWindowSizeClass
import com.programmersbox.telemetry.Analytics
import com.programmersbox.telemetry.CrashReporter
import com.programmersbox.telemetry.NoOpAnalytics
import com.programmersbox.telemetry.NoOpCrashReporter
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.InternalResourceApi
import org.jetbrains.compose.resources.ResourceItem
import org.koin.compose.KoinIsolatedContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import java.lang.reflect.Proxy
import kotlin.test.AfterTest
import kotlin.test.Test

/** Every settings row that opens something a platform may not have, with the flag off and on. */
@OptIn(ExperimentalTestApi::class, ExperimentalMaterial3WindowSizeClassApi::class, InternalResourceApi::class)
class PlatformFeaturesSettingsTest {
    private val viewModelStore = ViewModelStore()
    private val database: ItemDatabase = createTestItemDatabase()

    @AfterTest
    fun tearDown() {
        viewModelStore.clearAndJoin()
        database.close()
    }

    private val actions = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(NavigationActions::class.java)) { _, _, _ -> null } as NavigationActions

    private val koinModule = module {
        single<ItemDao> { database.itemDao() }
        viewModel { SettingsSearchViewModel(emptyList()) }
        single { JvmAppLogo(DrawableResource("drawable:test_logo", setOf(ResourceItem(emptySet(), "test_logo.xml", -1, -1)))) }
        single { AppConfig("Test", BuildType.NoFirebase, isDebug = true) }
        single<NavGraphSource> { NavGraphSource { null } }
        single<Analytics> { NoOpAnalytics }
        single<CrashReporter> { NoOpCrashReporter }
        single { createTestDataStoreHandling() }
        single { AppUpdateRepository(AppUpdateCheck(), get(), installedVersion = { "34.0.0" }, fetch = { null }) }
        single { ReleaseNotesRepository(InMemoryReleaseNotesStore()) }
        single { createTestNewSettingsHandling() }
        single<KmpGenericInfo> { object : KmpGenericInfo by FakeKmpGenericInfo() { override val sourceType = "manga" } }
    }

    private fun ComposeUiTest.show(content: @Composable () -> Unit) = setContent {
        KoinIsolatedContext(remember { koinApplication { modules(koinModule) } }) {
            CompositionLocalProvider(
                LocalNavActions provides actions,
                LocalNavHostPadding provides PaddingValues(0.dp),
                LocalSourcesRepository provides SourceRepository(),
                LocalWindowSizeClass provides WindowSizeClass.calculateFromSize(DpSize(1200.dp, 900.dp)),
            ) { MaterialTheme { content() } }
        }
    }

    private fun ComposeUiTest.isShown(text: String) = onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    /** [stays] proves the screen was drawn, so a missing row isn't a missing screen. */
    private fun assertRows(gated: List<String>, stays: String, screen: @Composable (PlatformFeatures) -> Unit) {
        listOf(NoPlatformFeature to false, EveryPlatformFeature to true).forEach { (features, shown) ->
            runComposeUiTest {
                show { screen(features) }
                waitUntil(timeoutMillis = 5_000) { isShown(stays) && gated.all { isShown(it) == shown } }
            }
        }
    }

    @Test
    fun `translation and integrations rows`() = assertRows(listOf("Translation", "Integrations"), stays = "Data Management") {
        // The sync icon needs a Supabase client, and AI alone keeps the Integrations page
        SettingScreen(ComposeSettingsDsl(), features = it.copy(cloudSync = false))
    }

    @Test
    fun `scan row`() = assertRows(listOf("Scan QR Code"), stays = "Data Management") {
        SettingScreen(ComposeSettingsDsl(), features = it.copy(cloudSync = false))
    }

    @Test
    fun `backup row`() = assertRows(listOf("Backup & Restore"), stays = "Account") {
        DataManagementScreen(ComposeSettingsDsl(), features = it)
    }

    @Test
    fun `biometric row`() = assertRows(listOf("Biometric Lock"), stays = "Incognito Sources") {
        PrivacySecurityScreen(features = it)
    }

    @Test
    fun `notification row`() = assertRows(listOf("Notifications"), stays = "Layout") {
        BehaviorScreen(ComposeSettingsDsl(), features = it)
    }

    @Test
    fun `download settings`() = assertRows(listOf("Show Download Button"), stays = "Chapter list") {
        ContentReadingScreen(ComposeSettingsDsl(), features = it)
    }

    @Test
    fun `update sources row`() = assertRows(listOf("Update sources"), stays = "Source Order") {
        SourcesScreen(ComposeSettingsDsl(), features = it)
    }

    @Test
    fun `worker row`() = assertRows(listOf("Background Worker Info"), stays = "Exceptions") {
        DiagnosticsScreen(features = it)
    }

    @Test
    fun `libraries row`() = assertRows(listOf("Libraries Used"), stays = "View Onboarding Again") {
        AboutScreen(ComposeSettingsDsl(), usedLibraryClick = {}, onViewAccountInfoClick = {}, features = it)
    }

    @Test
    fun `prerelease and debug menu rows`() = assertRows(listOf("Pre-release Builds", "Debug Menu"), stays = "Color Helper") {
        DeveloperScreen(features = it)
    }

    @Test
    fun `Supabase and AI rows`() {
        val viewModel = AiSettingsViewModel(InMemoryAiSettings(), FakeAiText(), AiSettingsViewModelTest.FakePicker())
        viewModelStore.put("ai", viewModel)
        assertRows(listOf("Supabase", "AI"), stays = "Integrations") {
            IntegrationsScreen(ComposeSettingsDsl(), viewModel, features = it)
        }
    }
}
