package com.programmersbox.kmpuiviews.presentation.recent

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.navigationevent.DirectNavigationEventInput
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.favoritesdatabase.DbModel
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpmodels.NativeCatalogs
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.KmpGenericInfo
import com.programmersbox.kmpuiviews.SystemAlerter
import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions
import com.programmersbox.kmpuiviews.presentation.quickactions.QuickActionCounts
import com.programmersbox.kmpuiviews.presentation.quickactions.QuickActionsController
import com.programmersbox.kmpuiviews.presentation.quickactions.QuickActionsViewModel
import com.programmersbox.kmpuiviews.repository.CurrentSourceRepository
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.kmpuiviews.testing.FakeAnalytics
import com.programmersbox.kmpuiviews.testing.FakeAuthManager
import com.programmersbox.kmpuiviews.testing.FakeBackgroundWorkHandler
import com.programmersbox.kmpuiviews.testing.FakeCrashReporter
import com.programmersbox.kmpuiviews.testing.FakeExceptionDao
import com.programmersbox.kmpuiviews.testing.FakeKmpGenericInfo
import com.programmersbox.kmpuiviews.testing.FakeUpdateCheckReportStore
import com.programmersbox.kmpuiviews.testing.FakeWorkRepository
import com.programmersbox.kmpuiviews.testing.clearAndJoin
import com.programmersbox.kmpuiviews.testing.createTestDataStoreHandling
import com.programmersbox.kmpuiviews.testing.createTestItemDatabase
import com.programmersbox.kmpuiviews.testing.createTestNewSettingsHandling
import com.programmersbox.kmpuiviews.utils.ComponentState
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.kmpuiviews.utils.LocalNavHostPadding
import com.programmersbox.kmpuiviews.utils.LocalSettingsHandling
import com.programmersbox.kmpuiviews.utils.LocalSourcesRepository
import com.programmersbox.kmpuiviews.utils.LocalWindowSizeClass
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import kotlinx.coroutines.flow.flowOf
import org.koin.compose.KoinIsolatedContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import java.lang.reflect.Proxy

/** What the Browse UI needs around it: a real ViewModel, one text per title, and a back button. */
class BrowseUiFixture {
    val sources = SourceRepository()
    val currentSource = CurrentSourceRepository()

    /** Titles opened through the navigation, with where they were opened from. */
    val opened = mutableListOf<Pair<String, String>>()

    private val database = createTestItemDatabase()
    private val settings = createTestNewSettingsHandling()
    private val dataStore = createTestDataStoreHandling()
    private val viewModelStore = ViewModelStore()

    /** Create it on the UI thread. */
    fun viewModel() = RecentViewModel(
        dao = database.itemDao(),
        sourceRepository = sources,
        currentSourceRepository = currentSource,
        settings = settings,
        favoritesRepository = FavoritesRepository(
            dao = database.itemDao(),
            systemAlerter = SystemAlerter(),
            authManager = FakeAuthManager(),
            sourceRepository = sources,
            analytics = FakeAnalytics(),
        ),
        exceptionDao = FakeExceptionDao(),
        notifier = proxy<InAppNotifier>(),
        crashReporter = FakeCrashReporter(),
    ).also { viewModelStore.put("vm", it) }

    fun close() {
        viewModelStore.clearAndJoin()
        database.close()
    }

    private inline fun <reified T> proxy(crossinline onCall: (String, Array<Any?>) -> Unit = { _, _ -> }) =
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(T::class.java)) { _, method, args ->
            onCall(method.name, args ?: emptyArray())
            null
        } as T

    private val navActions = proxy<NavigationActions> { _, args ->
        (args.firstOrNull() as? KmpItemModel)?.let { opened += it.title to args[1].toString() }
    }

    // Isolated, so other tests do not find these in the global Koin
    private val koin = koinApplication {
        modules(koinModule())
    }

    private fun koinModule() = module {
        single<ItemDao> {
            // The real query never answers a coroutine of the Compose test's own dispatcher
            object : ItemDao by database.itemDao() {
                override suspend fun doesIncognitoSourceExistSync(source: String) = false
            }
        }
        single<NewSettingsHandling> { settings }
        single<DataStoreHandling> { dataStore }
        single { NativeCatalogs(emptyList()) }
        single<KmpGenericInfo> { TextGridInfo() }
        single { QuickActionsController() }
        viewModel {
            QuickActionsViewModel(
                controller = get(),
                workRepository = FakeWorkRepository(),
                reportStore = FakeUpdateCheckReportStore(),
                backgroundWorkHandler = FakeBackgroundWorkHandler(),
                navigationActions = navActions,
                counts = object : QuickActionCounts {
                    override val lists = flowOf(0)
                    override val savedNotifications = flowOf(0)
                    override val yesterdayReads = flowOf(0)
                },
                dailyOverviewEnabled = flowOf(false),
            )
        }
    }

    private val viewModelStoreOwner = object : ViewModelStoreOwner {
        override val viewModelStore get() = this@BrowseUiFixture.viewModelStore
    }

    private val backInput = DirectNavigationEventInput()
    private val backOwner = object : NavigationEventDispatcherOwner {
        override val navigationEventDispatcher = NavigationEventDispatcher().apply { addInput(backInput) }
    }

    @OptIn(ExperimentalTestApi::class)
    fun ComposeUiTest.pressBack() {
        runOnIdle {
            backInput.backStarted(NavigationEvent())
            backInput.backCompleted()
        }
        waitForIdle()
    }

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    @Composable
    fun Surroundings(content: @Composable () -> Unit) {
        KoinIsolatedContext(koin) {
            CompositionLocalProvider(
                LocalNavHostPadding provides PaddingValues(0.dp),
                LocalNavActions provides navActions,
                LocalSettingsHandling provides settings,
                LocalSourcesRepository provides sources,
                LocalWindowSizeClass provides WindowSizeClass.calculateFromSize(DpSize(400.dp, 800.dp)),
                LocalNavigationEventDispatcherOwner provides backOwner,
                LocalViewModelStoreOwner provides viewModelStoreOwner,
            ) { MaterialTheme(content = content) }
        }
    }
}

/** Shows a list as three columns of titles. */
@OptIn(ExperimentalFoundationApi::class)
private class TextGridInfo : KmpGenericInfo by FakeKmpGenericInfo() {
    @Composable
    override fun ItemListView(
        list: List<KmpItemModel>,
        favorites: List<DbModel>,
        listState: LazyGridState,
        onLongPress: (KmpItemModel, ComponentState) -> Unit,
        modifier: Modifier,
        paddingValues: PaddingValues,
        onClick: (KmpItemModel) -> Unit,
    ) {
        LazyVerticalGrid(GridCells.Fixed(3), modifier.fillMaxSize(), listState, paddingValues) {
            items(list, key = { it.url }) {
                Text(
                    it.title,
                    Modifier
                        .animateItem()
                        .fillMaxWidth()
                        .height(120.dp)
                        .combinedClickable(onLongClick = { onLongPress(it, ComponentState.Pressed) }) { onClick(it) }
                )
            }
        }
    }

    @Composable
    override fun SearchListView(
        list: List<KmpItemModel>,
        favorites: List<DbModel>,
        listState: LazyGridState,
        onLongPress: (KmpItemModel, ComponentState) -> Unit,
        modifier: Modifier,
        paddingValues: PaddingValues,
        onClick: (KmpItemModel) -> Unit,
    ) = ItemListView(list, favorites, listState, onLongPress, modifier, paddingValues, onClick)
}
