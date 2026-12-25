package com.programmersbox.kmpuiviews.presentation.globalsearch

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStore
import androidx.navigationevent.DirectNavigationEventInput
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.favoritesdatabase.DbModel
import com.programmersbox.favoritesdatabase.HistoryItem
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.SystemAlerter
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.kmpuiviews.testing.FakeApiService
import com.programmersbox.kmpuiviews.testing.FakeAuthManager
import com.programmersbox.kmpuiviews.testing.FakeExceptionDao
import com.programmersbox.kmpuiviews.testing.clearAndJoin
import com.programmersbox.kmpuiviews.testing.createTestDataStoreHandling
import com.programmersbox.kmpuiviews.testing.createTestHistoryDatabase
import com.programmersbox.kmpuiviews.testing.createTestItemDatabase
import com.programmersbox.kmpuiviews.testing.createTestNewSettingsHandling
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.kmpuiviews.utils.LocalNavHostPadding
import com.programmersbox.kmpuiviews.utils.LocalSearchFocusRequest
import com.programmersbox.kmpuiviews.utils.LocalSettingsHandling
import com.programmersbox.kmpuiviews.utils.LocalWindowSizeClass
import com.programmersbox.kmpuiviews.utils.SearchFocusRequest
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.SharedCoverBitmaps
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import java.lang.reflect.Proxy
import java.util.concurrent.CopyOnWriteArrayList

/** The global search screen with a real view model, and sources that answer when the test says so. */
class GlobalSearchUiFixture {
    val sources = SourceRepository()
    val connected = MutableStateFlow(true)
    val focusRequest = SearchFocusRequest()

    /** Navigation calls, as "name(arguments)". Items are shown as "source/title". */
    val navigated = mutableListOf<String>()

    /** Back presses the screen left to the screens around it. */
    var backsPassedOn = 0
        private set

    /** Texts searched, once per source. */
    val searched = CopyOnWriteArrayList<String>()

    private val answers = mutableMapOf<String, CompletableDeferred<List<String>>>()
    private val historyDatabase = createTestHistoryDatabase()
    private val itemDatabase = createTestItemDatabase()
    private val settings = createTestNewSettingsHandling()
    private val dataStore = createTestDataStoreHandling()
    private val viewModelStore = ViewModelStore()

    private class LanguageApi(api: KmpApiService, override val language: String) : KmpApiService by api {
        override val displayName = "${api.serviceName.substringBefore('-')} ($language)"
    }

    /** Installs sources that wait for [answer] or [fail]. With a [language], "Name-xx" is displayed as "Name (language)". */
    fun install(vararg names: String, language: String? = null) {
        names.forEach { name ->
            answers[name] = CompletableDeferred()
            val api = FakeApiService(name, onSearch = { searched += it; answers.getValue(name).await() })
            sources.addSource(
                KmpSourceInformation(
                    apiService = language?.let { LanguageApi(api, it) } ?: api,
                    name = name,
                    icon = null,
                    packageName = name,
                )
            )
        }
        sources.markLoaded()
    }

    fun answer(source: String, vararg titles: String) {
        answers.getValue(source).complete(titles.toList())
    }

    fun fail(vararg names: String) = names.forEach { answers.getValue(it).completeExceptionally(IllegalStateException("down")) }

    /** The next searches of [source] wait for a new answer. */
    fun reset(source: String) {
        answers[source] = CompletableDeferred()
    }

    /** The first is the latest. */
    fun addRecent(vararg texts: String) = runBlocking {
        texts.forEachIndexed { index, text ->
            historyDatabase.historyDao().insertHistory(HistoryItem(time = -index.toLong(), searchText = text))
        }
    }

    fun addFavorites(vararg urls: String) = runBlocking {
        urls.forEach { url ->
            itemDatabase.itemDao().insertFavorite(DbModel(title = url, description = "", url = url, imageUrl = "", source = "a"))
        }
    }

    lateinit var viewModel: GlobalSearchViewModel
        private set

    fun close() {
        viewModelStore.clearAndJoin()
        historyDatabase.close()
        itemDatabase.close()
    }

    private val navActions = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(NavigationActions::class.java)) { _, method, args ->
        navigated += method.name + args.orEmpty().joinToString(prefix = "(", postfix = ")") {
            if (it is KmpItemModel) "${it.source.serviceName}/${it.title}" else it.toString()
        }
        null
    } as NavigationActions

    // Isolated, so other tests do not find these in the global Koin
    private val koin = koinApplication {
        modules(
            module {
                single<ItemDao> {
                    // The real query never answers a coroutine of the Compose test's own dispatcher
                    object : ItemDao by itemDatabase.itemDao() {
                        override suspend fun doesIncognitoSourceExistSync(source: String) = false
                    }
                }
                single<NewSettingsHandling> { settings }
                single<DataStoreHandling> { dataStore }
                single { SharedCoverBitmaps() }
                single { sources }
            }
        )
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

    @OptIn(ExperimentalTestApi::class, ExperimentalMaterial3WindowSizeClassApi::class, ExperimentalComposeUiApi::class)
    fun ComposeUiTest.show(
        title: String? = null,
        size: DpSize = DpSize(360.dp, 800.dp),
        colors: ColorScheme = lightColorScheme(),
        navHostPadding: PaddingValues = PaddingValues(0.dp),
        surroundings: @Composable (@Composable () -> Unit) -> Unit = { it() },
    ) {
        viewModel = runOnUiThread {
            GlobalSearchViewModel(
                handle = Screen.GlobalSearchScreen(title),
                sourceRepository = sources,
                historyDao = historyDatabase.historyDao(),
                favoritesRepository = FavoritesRepository(itemDatabase.itemDao(), SystemAlerter(), FakeAuthManager(), sources),
                exceptionDao = FakeExceptionDao(),
                settings = settings,
                connected = connected,
            ).also { viewModelStore.put("vm", it) }
        }
        setContent {
            KoinIsolatedContext(koin) {
                CompositionLocalProvider(
                    LocalNavHostPadding provides navHostPadding,
                    LocalNavActions provides navActions,
                    LocalSettingsHandling provides settings,
                    LocalSearchFocusRequest provides focusRequest,
                    LocalWindowSizeClass provides WindowSizeClass.calculateFromSize(size),
                    LocalNavigationEventDispatcherOwner provides backOwner,
                ) {
                    MaterialTheme(colors) {
                        surroundings {
                            BackHandler { backsPassedOn++ }
                            Box(Modifier.requiredSize(size)) {
                                GlobalSearchScreen(
                                    screen = Screen.GlobalSearchScreen(title),
                                    isHorizontal = size.width >= 840.dp,
                                    viewModel = viewModel,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
