package com.programmersbox.kmpuiviews.presentation.settings.lists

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
import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.programmersbox.favoritesdatabase.CustomList
import com.programmersbox.favoritesdatabase.CustomListItem
import com.programmersbox.favoritesdatabase.ListDatabase
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.PlatformFeatures
import com.programmersbox.kmpuiviews.SystemAlerter
import com.programmersbox.kmpuiviews.domain.moodtags.ListMoodRepository
import com.programmersbox.kmpuiviews.domain.moodtags.MoodRepository
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions
import com.programmersbox.kmpuiviews.presentation.settings.lists.imports.ImportFullListScreen
import com.programmersbox.kmpuiviews.presentation.settings.lists.imports.ImportFullListViewModel
import com.programmersbox.kmpuiviews.presentation.settings.lists.imports.ImportListScreen
import com.programmersbox.kmpuiviews.presentation.settings.lists.imports.ImportListViewModel
import com.programmersbox.kmpuiviews.repository.ListRepository
import com.programmersbox.kmpuiviews.testing.EveryPlatformFeature
import com.programmersbox.kmpuiviews.testing.FakeAiText
import com.programmersbox.kmpuiviews.testing.FakeAuthManager
import com.programmersbox.kmpuiviews.testing.NoPlatformFeature
import com.programmersbox.kmpuiviews.testing.clearAndJoin
import com.programmersbox.kmpuiviews.testing.createTestItemDatabase
import com.programmersbox.kmpuiviews.testing.createTestNewSettingsHandling
import com.programmersbox.kmpuiviews.utils.DateTimeFormatItem
import com.programmersbox.kmpuiviews.utils.JvmAppLogo
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.kmpuiviews.utils.LocalNavHostPadding
import com.programmersbox.kmpuiviews.utils.LocalSettingsHandling
import com.programmersbox.kmpuiviews.utils.LocalSourcesRepository
import com.programmersbox.kmpuiviews.utils.LocalSystemDateTimeFormat
import com.programmersbox.kmpuiviews.utils.LocalWindowSizeClass
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import com.programmersbox.sharedcomponents.repository.ChangingSettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.serialization.json.Json
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.InternalResourceApi
import org.jetbrains.compose.resources.ResourceItem
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import java.io.File
import java.lang.reflect.Proxy
import kotlin.test.AfterTest
import kotlin.test.Test

private const val NOTE = "This list was locked. Lists can't be locked on this device yet, so it opens without asking."

/** A locked list where biometrics exist and where they don't. */
@OptIn(ExperimentalTestApi::class, ExperimentalMaterial3WindowSizeClassApi::class, InternalResourceApi::class)
class LockedListUiTest {
    private val locked = CustomList(
        CustomListItem(uuid = "1", name = "Private", description = "For my eyes", useBiometric = true),
        emptyList(),
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    // The notifier keeps its timers without a lock, so its scope has to run one thing at a time, as Main does.
    private val notifierScope = CoroutineScope(scope.coroutineContext + Dispatchers.Default.limitedParallelism(1))
    private val viewModelStore = ViewModelStore()
    private val itemDatabase = createTestItemDatabase()
    private val dbFile = File.createTempFile("locked-list-ui-test", ".db")
    private val database = Room.databaseBuilder<ListDatabase>(name = dbFile.absolutePath).setDriver(BundledSQLiteDriver()).build()
    private val lists = ListRepository(database.listDao(), SystemAlerter(), FakeAuthManager())
    private val settings = createTestNewSettingsHandling()
    private val actions = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(NavigationActions::class.java)) { _, _, _ -> null } as NavigationActions

    @AfterTest
    fun tearDown() {
        viewModelStore.clearAndJoin()
        scope.cancel()
        database.close()
        itemDatabase.close()
        dbFile.delete()
    }

    private val koinModule = module {
        single { lists }
        single {
            val ai = FakeAiText()
            ListMoodRepository(itemDatabase.itemDao(), database.listDao(), ai, MoodRepository(itemDatabase.itemDao(), ai))
        }
        single<InAppNotifier> { DefaultInAppNotifier(notifierScope) }
        single { ChangingSettingsRepository() }
        single { settings }
        single { JvmAppLogo(DrawableResource("drawable:test_logo", setOf(ResourceItem(emptySet(), "test_logo.xml", -1, -1)))) }
    }

    private fun ComposeUiTest.isShown(text: String) = onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    /** [stays] proves the screen was drawn, so missing text isn't a missing screen. */
    private fun assertText(text: String, shownWith: PlatformFeatures, stays: String, screen: @Composable (PlatformFeatures) -> Unit) {
        listOf(NoPlatformFeature, EveryPlatformFeature).forEach { features ->
            runComposeUiTest {
                setContent {
                    KoinIsolatedContext(remember { koinApplication { modules(koinModule) } }) {
                        CompositionLocalProvider(
                            LocalNavActions provides actions,
                            LocalNavHostPadding provides PaddingValues(0.dp),
                            LocalSettingsHandling provides settings,
                            LocalSystemDateTimeFormat provides DateTimeFormatItem(isUsing24HourTime = true),
                            LocalSourcesRepository provides SourceRepository(),
                            LocalWindowSizeClass provides WindowSizeClass.calculateFromSize(DpSize(1200.dp, 900.dp)),
                        ) { MaterialTheme { screen(features) } }
                    }
                }
                waitUntil(timeoutMillis = 5_000) { isShown(stays) && isShown(text) == (features == shownWith) }
            }
        }
    }

    private fun exported(json: String): String {
        val file = File.createTempFile("locked-list", ".json").also { it.deleteOnExit() }
        file.writeText(json)
        return file.absolutePath
    }

    @Test
    fun `the full import says a locked list can't be locked here`() {
        val viewModel = ImportFullListViewModel(lists, Screen.ImportFullListScreen(exported(Json.encodeToString(listOf(locked)))))
        viewModelStore.put("full", viewModel)
        assertText(NOTE, shownWith = NoPlatformFeature, stays = "Private") { ImportFullListScreen(viewModel, it) }
    }

    @Test
    fun `the single import says a locked list can't be locked here`() {
        val viewModel = ImportListViewModel(lists, Screen.ImportListScreen(exported(Json.encodeToString(locked))))
        viewModelStore.put("single", viewModel)
        assertText(NOTE, shownWith = NoPlatformFeature, stays = "Import") { ImportListScreen(lists, viewModel, it) }
    }

    @Test
    fun `the list row hides its description only while the lock works`() =
        assertText("For my eyes", shownWith = NoPlatformFeature, stays = "Private") {
            OtakuListView(customLists = listOf(locked), navigateDetail = {}, features = it)
        }

    @Test
    fun `the list page says it is locked only while the lock works`() =
        assertText("Locked with biometrics", shownWith = EveryPlatformFeature, stays = "Private") {
            ListHeroHeader(locked, coverUrl = "", sources = emptyList(), onBack = {}, onEdit = {}, features = it)
        }
}
