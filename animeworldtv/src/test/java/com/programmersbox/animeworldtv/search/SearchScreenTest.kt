package com.programmersbox.animeworldtv.search

import android.app.Activity
import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.speech.RecognizerIntent
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.CompositionTracer
import androidx.compose.runtime.InternalComposeTracingApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.lifecycle.ViewModelStore
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import com.programmersbox.anime.shared.episodeload.EpisodeLoader
import com.programmersbox.anime.shared.link.TypeText
import com.programmersbox.animeworldtv.details.DetailsContent
import com.programmersbox.animeworldtv.details.DetailsUi
import com.programmersbox.animeworldtv.details.IdleDetailsActions
import com.programmersbox.animeworldtv.details.StartEpisode
import com.programmersbox.animeworldtv.extensions.UntrustedSource
import com.programmersbox.animeworldtv.hold
import com.programmersbox.animeworldtv.home.TvHome
import com.programmersbox.animeworldtv.link.LinkServer
import com.programmersbox.animeworldtv.link.LinkTyping
import com.programmersbox.animeworldtv.link.LinkedPhones
import com.programmersbox.animeworldtv.link.LocalLinkTyping
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.animeworldtv.runUntil
import com.programmersbox.animeworldtv.shell.FullScreenMetadata
import com.programmersbox.animeworldtv.shell.TvDestination
import com.programmersbox.animeworldtv.shell.TvShell
import com.programmersbox.animeworldtv.titles.TestLists
import com.programmersbox.animeworldtv.titles.noListFit
import com.programmersbox.animeworldtv.ui.TvCardSize
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.TvTheme
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.PlatformDataStoreHandling
import com.programmersbox.datastore.Settings
import com.programmersbox.datastore.otakuDataStore
import com.programmersbox.favoritesdatabase.DbModel
import com.programmersbox.favoritesdatabase.ExceptionDao
import com.programmersbox.favoritesdatabase.HistoryDao
import com.programmersbox.favoritesdatabase.HistoryItem
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.favoritesdatabase.SourceOrder
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.SystemAlerter
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.globalsearch.GlobalSearchUiState
import com.programmersbox.kmpuiviews.presentation.globalsearch.GlobalSearchViewModel
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.kmpuiviews.utils.LocalNav3Actions
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.SharedCoverBitmaps
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import com.programmersbox.telemetry.events.OpenedFrom
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.lang.reflect.Proxy
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/** Search with its real view model, in the shell. */
@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class SearchScreenTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    /** Finds [titles] for every text. Null fails. */
    private class Source(override val serviceName: String, override val displayName: String) : KmpApiService {
        override val baseUrl = "https://$serviceName.example"

        @Volatile
        var titles: List<String>? = emptyList()

        /** What the pages after the first have. Null fails, and one that isn't here has nothing. */
        val pages = ConcurrentHashMap<Int, () -> List<String>>()

        /** The pages after the first that were asked for. */
        val asked = CopyOnWriteArrayList<Int>()

        /** Searches for a text that is in here wait until it completes. */
        val gates = ConcurrentHashMap<String, CompletableDeferred<Unit>>()

        override suspend fun search(searchText: CharSequence, page: Int, list: List<KmpItemModel>): List<KmpItemModel> {
            if (page > 1) {
                asked += page
                gates["$searchText $page"]?.await()
            } else {
                gates[searchText.toString()]?.await()
            }
            val titles = if (page > 1) pages[page]?.invoke().orEmpty() else titles
            return titles?.map { KmpItemModel(it, "", "$baseUrl/$it", "", this) } ?: error("down")
        }
    }

    private val hoshi = Source("hoshi", "Hoshi Stream").apply { titles = List(12) { "Show $it" } }
    private val kitsune = Source("kitsune", "Kitsune TV").apply { titles = List(12) { "Film $it" } }
    private val sources = SourceRepository()

    private val history = MutableStateFlow(emptyList<HistoryItem>())
    private val favorites = MutableStateFlow(emptyList<DbModel>())
    private val connected = MutableStateFlow(true)
    private var incognito = emptySet<String>()
    private val order = MutableStateFlow(emptyList<SourceOrder>())

    /** What was asked of the databases, in order. */
    private val daoCalls = CopyOnWriteArrayList<String>()

    private val itemDao = proxy<ItemDao> { name, args ->
        daoCalls += name
        when (name) {
            "getAllFavorites" -> favorites
            "doesIncognitoSourceExistSync" -> args[0] in incognito
            "getIncognitoSourceSync" -> null
            "insertFavorite" -> favorites.update { it + args[0] as DbModel }
            "getSourceOrder" -> order
            else -> error(name)
        }
    }

    private val historyDao = proxy<HistoryDao> { name, args ->
        daoCalls += name
        when (name) {
            "getAllHistory" -> history
            "insertHistory" -> {
                val item = args[0] as HistoryItem
                history.update { items -> listOf(item) + items.filter { it.searchText != item.searchText } }
            }
            "deleteHistory" -> history.update { it - args[0] as HistoryItem }
            else -> error(name)
        }
    }

    private val favoritesRepository by lazy {
        FavoritesRepository(itemDao, SystemAlerter(itemDao, compose.activity, "tv"), proxy { name, _ -> error(name) }, sources)
    }

    private val lists by lazy { TestLists(compose.activity) }
    private val viewModelStore = ViewModelStore()
    private lateinit var viewModel: GlobalSearchViewModel
    private val typing by lazy { LinkTyping(LinkServer(LinkedPhones { error("unused") }, "Living room")) }
    private val navigation = Navigation3Actions(TvHome)

    private val pages = entryProvider<NavKey> {
        entry<TvHome> { }
        entry<Screen.GlobalSearchScreen> { SearchScreen(viewModel) }
        entry<Screen.ExtensionListScreen> { }
        entry<Screen.DetailsScreen.Details>(metadata = FullScreenMetadata) {
            val item = KmpItemModel(it.title, "", "https://hoshi.example/${it.title}", "", hoshi)
            DetailsContent(DetailsUi(item), IdleDetailsActions)
        }
    }

    private inline fun <reified T> proxy(crossinline answer: (String, Array<Any?>) -> Any?) =
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(T::class.java)) { self, method, args ->
            // Compose compares what it remembers
            if (method.name == "equals") self === args[0] else answer(method.name, args ?: emptyArray())
        } as T

    @Before
    fun setUp() {
        // A TV keeps the focused card further from the edge than other devices do
        shadowOf(compose.activity.packageManager).setSystemFeature(PackageManager.FEATURE_LEANBACK, true)
        otakuDataStore = object : DataStore<Preferences> {
            override val data = MutableStateFlow(emptyPreferences())
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences) = error("unused")
        }
        install(hoshi, kitsune)
    }

    @After
    fun tearDown() = viewModelStore.clear()

    private var cardSize by mutableStateOf(TvCardSize.Normal)

    private fun install(vararg installed: Source) =
        sources.setSources(installed.map { KmpSourceInformation(it, it.serviceName, null, it.serviceName) })

    private fun recent(vararg texts: String) {
        history.value = texts.mapIndexed { index, text -> HistoryItem(time = 100L - index, searchText = text) }
    }

    private fun favorite(title: String, source: Source) =
        DbModel(title, "", "${source.baseUrl}/$title", "", source.serviceName)

    private fun show() {
        viewModel = GlobalSearchViewModel(
            handle = Screen.GlobalSearchScreen(),
            sourceRepository = sources,
            historyDao = historyDao,
            favoritesRepository = favoritesRepository,
            exceptionDao = proxy<ExceptionDao> { _, _ -> },
            settings = NewSettingsHandling(
                object : DataStore<Settings> {
                    override val data = flowOf(Settings())
                    override suspend fun updateData(transform: suspend (Settings) -> Settings) = error("unused")
                }
            ),
            connected = connected,
        ).also { viewModelStore.put("search", it) }
        navigation.homeScreenNavigate(TvDestination.Search.key)
        val koin = koinApplication { modules(module {
            single<InAppNotifier> { DefaultInAppNotifier(MainScope()) }
            single { SharedCoverBitmaps() }
            single { StartEpisode() }
            single { PlatformDataStoreHandling() }
            single { favoritesRepository }
            single { itemDao }
            single { sources }
            single { lists.repository }
            single { noListFit() }
        }) }
        compose.setContent {
            KoinIsolatedContext(koin) {
                CompositionLocalProvider(LocalNav3Actions provides navigation, LocalLinkTyping provides typing) {
                    TvTheme(cardSize = cardSize) { TvShell(navigation, EpisodeLoader(), pages) }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun typeOnPhone(id: Int, text: String, isDone: Boolean = false) {
        compose.runOnUiThread { typing.type(TypeText(id, text, isDone)) }
        compose.waitForIdle()
    }

    private val typed get() = viewModel.searchText.text.toString()
    private val query get() = viewModel.session.lastQuery

    /** How many searches there were. */
    private val searches get() = (viewModel.session.state.value as? GlobalSearchUiState.Results)?.generation

    private fun control(text: String) = compose.onNode(hasText(text) and hasClickAction())
    private fun icon(description: String) = compose.onNode(hasContentDescription(description) and hasClickAction())
    private fun assertFocused(text: String) = compose.onNode(hasText(text) and hasClickAction() and isFocused()).assertExists()

    /** Sources answer on other threads. */
    private fun waitForText(text: String) = compose.waitUntil(5_000) {
        compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()
    }

    /** Types on a real keyboard. */
    private fun type(text: String) = text.forEach { compose.press(Key(KeyEvent.keyCodeFromString("KEYCODE_${it.uppercase()}"))) }

    private fun pause(millis: Long) {
        compose.mainClock.advanceTimeBy(millis)
        compose.waitForIdle()
    }

    /** Types [text] and waits until it is searched. */
    private fun search(text: String, shows: String) {
        type(text)
        pause(600)
        waitForText(shows)
        compose.waitForIdle()
    }

    private fun awaitAnswers() = compose.waitUntil(5_000) {
        compose.waitForIdle()
        (viewModel.session.state.value as? GlobalSearchUiState.Results)?.finished == true
    }.also { compose.waitForIdle() }

    /** From the first key to the results. */
    private fun goToResults() = compose.press(Key.DirectionRight, times = 6)

    @Test
    fun letters_type() {
        show()
        assertFocused("a")

        compose.press(Key.DirectionCenter)
        compose.press(Key.DirectionRight)
        compose.press(Key.DirectionCenter)
        // To 9, the last key of the last row
        compose.press(Key.DirectionRight, times = 4)
        compose.press(Key.DirectionDown, times = 5)
        assertFocused("9")
        compose.press(Key.DirectionCenter)
        assertEquals("ab9", typed)

        (('a'..'z') + ('0'..'9')).forEach { control("$it").assertIsDisplayed() }

        compose.press(Key.DirectionLeft, times = 5)
        compose.press(Key.DirectionDown)
        icon("Space").assertIsFocused()
        compose.press(Key.DirectionCenter)
        assertEquals("ab9 ", typed)

        compose.press(Key.DirectionRight)
        icon("Delete").assertIsFocused()
        compose.press(Key.DirectionCenter)
        assertEquals("ab9", typed)
        compose.press(Key.DirectionCenter)
        assertEquals("ab", typed)
    }

    @Test
    fun a_phone_types() {
        hoshi.titles = List(4) { "Show $it" }
        show()
        val field = checkNotNull(typing.field.value)
        assertEquals("Search", field.label)
        type("n")
        assertEquals("n", typing.field.value?.text)

        typeOnPhone(field.id, "na")
        assertEquals("na", typed)
        assertFocused("a")
        // As with the remote, the search waits for the next letter
        assertNull(query)
        pause(600)
        assertEquals("na", query)

        // Done doesn't wait
        typeOnPhone(field.id, " nar ", isDone = true)
        assertEquals("nar", query)
        val before = searches
        typeOnPhone(field.id, " nar ", isDone = true)
        assertEquals(before, searches)
        assertFocused("a")
        // Only a result that is opened is remembered
        assertEquals(emptyList<HistoryItem>(), history.value)

        waitForText("Show 0")
        compose.waitForIdle()
        goToResults()
        assertNull(typing.field.value)
        typeOnPhone(field.id, "late", isDone = true)
        assertEquals("nar", query)
        assertEquals(" nar ", typed)
    }

    @Test
    fun holding_delete_keeps_deleting() {
        show()
        type("abcdefgh")
        compose.press(Key.DirectionDown, times = 6)
        compose.press(Key.DirectionRight)
        icon("Delete").assertIsFocused()

        compose.hold(Key.DirectionCenter)

        assertTrue("left: $typed", typed.length < 6)
        icon("Delete").assertIsFocused()
    }

    @Test
    fun a_letter_outside_the_basic_plane_is_deleted_whole() {
        show()
        viewModel.searchText.edit { append("a😀") }
        compose.press(Key.Backspace)
        assertEquals("a", typed)
    }

    @Test
    fun it_searches_when_typing_stops() {
        show()
        type("n")
        pause(2_000)
        assertNull(query)

        type("a")
        compose.press(Key.Backspace)
        compose.mainClock.advanceTimeBy(200)
        type("a")
        // The press itself took some of the time
        compose.mainClock.advanceTimeBy(500)
        assertNull(query)
        compose.mainClock.advanceTimeBy(100)
        assertEquals("na", query)
        waitForText("Show 0")
        assertEquals(1, searches)

        // The same text again, and with a space
        type("r")
        compose.press(Key.Backspace)
        compose.press(Key.Spacebar)
        pause(1_000)
        assertEquals(1, searches)
    }

    @Test
    fun old_results_stay_until_new_ones_come() {
        show()
        search("na", shows = "Show 0")
        awaitAnswers()
        val gate = CompletableDeferred<Unit>()
        listOf(hoshi, kitsune).forEach { it.gates["nar"] = gate }
        hoshi.titles = listOf("New")

        type("r")
        control("Show 0").assertExists()
        pause(600)
        assertEquals("nar", query)
        control("Show 0").assertExists()
        compose.onNodeWithText("Searching…").assertExists()

        gate.complete(Unit)
        waitForText("New")
        control("Show 0").assertDoesNotExist()
        assertFocused("a")

        compose.press(Key.Backspace)
        control("New").assertExists()
    }

    @Test
    fun deleting_everything_shows_the_recent_searches() {
        recent("ember")
        show()
        control("ember").assertExists()
        search("na", shows = "Show 0")
        control("ember").assertDoesNotExist()

        compose.press(Key.Backspace)
        control("Show 0").assertExists()
        compose.press(Key.Backspace)

        control("ember").assertExists()
        control("Show 0").assertDoesNotExist()
    }

    @Test
    fun deleting_a_letter_before_anything_is_found_shows_the_recent_searches() {
        recent("ember")
        val gate = CompletableDeferred<Unit>()
        listOf(hoshi, kitsune).forEach { it.gates["na"] = gate }
        show()
        search("na", shows = "Searching…")
        control("ember").assertDoesNotExist()

        compose.press(Key.Backspace)

        control("ember").assertExists()
        compose.onNode(hasContentDescription("Loading")).assertDoesNotExist()
        compose.onNodeWithText("Searching…").assertDoesNotExist()
    }

    @Test
    fun results_of_an_unfinished_search_do_not_look_like_it_goes_on() {
        kitsune.gates["na"] = CompletableDeferred()
        show()
        search("na", shows = "Show 0")
        compose.onNodeWithText("1 of 2 sources answered").assertExists()

        compose.press(Key.Backspace)

        control("Show 0").assertExists()
        compose.onNodeWithText("answered", substring = true).assertDoesNotExist()
    }

    @Test
    fun a_real_keyboard_types() {
        kitsune.titles = emptyList()
        show()
        search("na", shows = "Show 0")
        awaitAnswers()
        goToResults()
        assertFocused("Show 0")

        type("r2")
        compose.press(Key.Spacebar)
        assertEquals("nar2 ", typed)
        compose.press(Key.Backspace, times = 2)
        assertEquals("nar", typed)

        assertFocused("Show 0")
        assertEquals(listOf(TvHome, TvDestination.Search.key), navigation.backStack.toList())

        compose.press(Key.DirectionLeft)
        compose.press(Key.Spacebar)
        assertEquals("nar ", typed)
        compose.press(Key.Enter)
        assertEquals("nar f", typed)
    }

    @Test
    fun a_real_keyboard_does_not_type_under_details() {
        show()
        search("na", shows = "Show 0")
        awaitAnswers()
        goToResults()
        compose.mainClock.autoAdvance = false
        compose.press(Key.DirectionCenter)
        assertTrue(navigation.backStack.last() is Screen.DetailsScreen.Details)

        // Focus is still on the cover
        type("r")
        compose.press(Key.Backspace, times = 2)
        compose.press(Key.Spacebar)

        assertEquals("na", typed)
    }

    @Test
    fun new_results_take_focus_from_the_old_ones() {
        kitsune.titles = emptyList()
        show()
        search("na", shows = "Show 0")
        awaitAnswers()
        goToResults()
        compose.press(Key.DirectionRight, times = 3)
        assertFocused("Show 3")
        kitsune.gates["nar"] = CompletableDeferred()

        search("r", shows = "Show 0")
        compose.waitUntil(5_000) { compose.onAllNodes(isFocused() and hasText("Show 0")).fetchSemanticsNodes().isNotEmpty() }

        // Held again, so this can't bring up a card
        kitsune.titles = listOf("nar")
        kitsune.gates.getValue("nar").complete(Unit)
        awaitAnswers()
        compose.onNodeWithText("Best match").assertDoesNotExist()
        assertFocused("Show 0")
    }

    /** The other app that listens. */
    private fun installRecognizer() {
        val component = ComponentName("com.example.voice", "Recognizer")
        shadowOf(compose.activity.packageManager).run {
            addActivityIfNotPresent(component)
            addIntentFilterForActivity(component, IntentFilter(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply { addCategory(Intent.CATEGORY_DEFAULT) })
        }
    }

    private fun answerRecognizer(result: Int, vararg heard: String) {
        val request = shadowOf(compose.activity).nextStartedActivityForResult
        assertEquals(RecognizerIntent.ACTION_RECOGNIZE_SPEECH, request.intent.action)
        val data = Intent().putStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS, arrayListOf(*heard))
        compose.runOnUiThread { shadowOf(compose.activity).receiveResult(request.intent, result, data) }
        compose.waitForIdle()
    }

    private fun pressMic() {
        compose.press(Key.DirectionDown, times = 6)
        compose.press(Key.DirectionRight, times = 2)
        icon("Search by voice").assertIsFocused()
        compose.press(Key.DirectionCenter)
    }

    @Test
    fun without_a_recognizer_there_is_no_mic() {
        show()
        icon("Search by voice").assertDoesNotExist()
    }

    @Test
    fun voice() {
        installRecognizer()
        show()
        type("zz")
        pressMic()
        answerRecognizer(Activity.RESULT_CANCELED)
        assertEquals("zz", typed)
        assertTrue(history.value.isEmpty())

        compose.press(Key.DirectionCenter)
        answerRecognizer(Activity.RESULT_OK)
        assertEquals("zz", typed)

        compose.press(Key.DirectionCenter)
        answerRecognizer(Activity.RESULT_OK, "x", "ex")
        assertEquals("x", typed)
        assertEquals("x", query)
        assertEquals(listOf("x"), history.value.map { it.searchText })
        icon("Search by voice").assertIsFocused()
    }

    @Test
    fun a_recognizer_that_does_not_start_does_not_crash() {
        installRecognizer()
        show()
        shadowOf(compose.activity.application).checkActivities(true)
        shadowOf(compose.activity.packageManager).removeActivity(ComponentName("com.example.voice", "Recognizer"))

        pressMic()

        waitForText("Couldn't start voice search")
        icon("Search by voice").assertIsFocused()
    }

    @Test
    fun best_match_offers_every_source() {
        hoshi.titles = listOf("Moon", "Moonrise")
        kitsune.titles = listOf("Moon")
        favorites.value = listOf(favorite("Moon", kitsune))
        show()
        search("moon", shows = "Best match")
        awaitAnswers()

        goToResults()
        // The favorite comes first
        compose.onNode(isFocused() and hasText("Kitsune TV") and hasContentDescription("In your favorites")).assertExists()
        compose.press(Key.DirectionRight)
        compose.onNode(isFocused() and hasText("Hoshi Stream") and !hasContentDescription("In your favorites")).assertExists()
        control("Moon").assertDoesNotExist()
        assertTrue(history.value.isEmpty())

        compose.press(Key.DirectionCenter)
        val details = navigation.backStack.last() as Screen.DetailsScreen.Details
        assertEquals("Moon" to "hoshi", details.title to details.source)
        assertEquals(OpenedFrom.SEARCH, details.from)
        assertEquals(listOf("moon"), history.value.map { it.searchText })

        compose.pressBack()
        assertFocused("Hoshi Stream")
    }

    @Test
    fun focus_holds_the_results() {
        val gate = CompletableDeferred<Unit>()
        kitsune.gates["moon"] = gate
        kitsune.titles = listOf("Moon", "Late")
        show()
        search("moon", shows = "Show 0")
        goToResults()
        compose.press(Key.DirectionRight)
        assertFocused("Show 1")
        val place = control("Show 1").getBoundsInRoot()

        gate.complete(Unit)
        waitForText("Late")
        compose.waitForIdle()

        assertFocused("Show 1")
        assertEquals(place, control("Show 1").getBoundsInRoot())
        compose.onNodeWithText("Best match").assertDoesNotExist()
        assertTrue(control("Late").getBoundsInRoot().top > place.bottom)
    }

    @Test
    fun a_best_match_that_comes_late_is_in_view_while_focus_is_on_the_keys() {
        val gate = CompletableDeferred<Unit>()
        kitsune.gates["moon"] = gate
        // Enough rows for the list to scroll
        kitsune.titles = listOf("Moon", "Film")
        show()
        search("moon", shows = "Show 0")

        gate.complete(Unit)
        waitForText("Best match")
        compose.waitForIdle()

        assertTrue(compose.onNodeWithText("Best match").getBoundsInRoot().top >= TvSizes.SafeY)
        assertFocused("a")
    }

    @Test
    fun recent_searches() {
        recent("ember", "moonlit", "kumo")
        show()
        type("na")
        pause(600)
        compose.press(Key.Backspace, times = 2)
        assertEquals(3, history.value.size)

        goToResults()
        assertFocused("ember")
        compose.press(Key.DirectionDown)
        compose.hold(Key.DirectionCenter)
        assertFocused("Remove")
        compose.press(Key.DirectionCenter)
        assertEquals(listOf("ember", "kumo"), history.value.map { it.searchText })
        assertFocused("kumo")
        assertEquals("", typed)

        compose.hold(Key.DirectionCenter)
        compose.press(Key.DirectionCenter)
        assertEquals(listOf("ember"), history.value.map { it.searchText })
        assertFocused("f")

        compose.press(Key.DirectionRight)
        history.update { it + HistoryItem(1, "yuki") }
        compose.press(Key.DirectionDown)
        assertFocused("yuki")
        compose.press(Key.DirectionCenter)
        assertEquals("yuki", typed)
        assertEquals("yuki", query)
        assertEquals(listOf("yuki", "ember"), history.value.map { it.searchText })
        waitForText("Show 0")
        assertFocused("f")
    }

    @Test
    fun without_sources_it_offers_extensions() {
        install()
        show()
        waitForText("Get extensions")
        compose.waitForIdle()
        assertFocused("Get extensions")

        compose.press(Key.DirectionCenter)
        assertEquals(Screen.ExtensionListScreen, navigation.backStack.last())
    }

    @Test
    fun offline_it_can_search_anyway() {
        connected.value = false
        show()
        search("na", shows = "You're offline")
        goToResults()
        // The keys beside it are not in the way
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionUp)
        assertFocused("Search anyway")
        val gate = CompletableDeferred<Unit>()
        listOf(hoshi, kitsune).forEach { it.gates["na"] = gate }

        compose.press(Key.DirectionCenter)
        compose.onNodeWithText("Searching…").assertExists()
        assertFocused("Search anyway")
        gate.complete(Unit)
        waitForText("Show 0")
        awaitAnswers()
        compose.onNodeWithText("You're offline").assertDoesNotExist()
        compose.onNode(isFocused() and (hasText("Show 0") or hasText("Film 0"))).assertExists()
    }

    @Test
    fun typing_while_offline_keeps_the_offline_page() {
        connected.value = false
        show()
        search("na", shows = "You're offline")
        goToResults()

        type("r")
        assertFocused("Search anyway")
        pause(600)
        assertEquals("nar", query)
        assertFocused("Search anyway")

        connected.value = true
        waitForText("Show 0")
        compose.onNodeWithText("You're offline").assertDoesNotExist()
    }

    @Test
    fun search_anyway_searches_the_text_that_was_offline() {
        connected.value = false
        show()
        search("na", shows = "You're offline")
        compose.press(Key.Backspace)
        goToResults()
        assertFocused("Search anyway")

        compose.press(Key.DirectionCenter)

        waitForText("Show 0")
        assertEquals("na", typed)
    }

    @Test
    fun when_every_source_failed_it_can_try_again() {
        hoshi.titles = null
        kitsune.titles = null
        show()
        search("na", shows = "No source answered")
        goToResults()
        assertFocused("Try again")
        val gate = CompletableDeferred<Unit>()
        kitsune.gates["na"] = gate
        hoshi.gates["na"] = gate
        hoshi.titles = listOf("Show 0")

        compose.press(Key.DirectionCenter)
        compose.onNodeWithText("Searching…").assertExists()
        assertFocused("Try again")
        gate.complete(Unit)

        waitForText("Show 0")
        awaitAnswers()
        assertFocused("Show 0")
    }

    @Test
    fun after_deleting_a_letter_it_can_still_try_every_source_again() {
        hoshi.titles = null
        kitsune.titles = null
        show()
        search("na", shows = "No source answered")
        compose.press(Key.Backspace)
        goToResults()
        assertFocused("Try again")
        hoshi.titles = listOf("Show 0")

        compose.press(Key.DirectionCenter)

        waitForText("Show 0")
        assertEquals("na", typed)
    }

    @Test
    fun after_deleting_a_letter_it_can_still_ask_a_failed_source_again() {
        hoshi.titles = null
        show()
        search("na", shows = "Hoshi Stream didn't answer")
        awaitAnswers()
        compose.press(Key.Backspace)
        goToResults()
        compose.press(Key.DirectionDown)
        assertFocused("Try again")
        hoshi.titles = listOf("Show 0")

        compose.press(Key.DirectionCenter)

        waitForText("Show 0")
        assertEquals("na", typed)
    }

    @Test
    fun a_failed_source_comes_last_and_can_be_asked_again() {
        hoshi.titles = null
        show()
        search("na", shows = "Hoshi Stream didn't answer")
        waitForText("Film 0")
        awaitAnswers()
        compose.onNodeWithText("1 of 2 sources answered, 1 failed").assertExists()
        // Nothing is left to wait for
        compose.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo(1f, 0f..1f))).assertExists()

        goToResults()
        assertFocused("Film 0")
        compose.press(Key.DirectionDown)
        assertFocused("Try again")
        assertTrue(control("Try again").getBoundsInRoot().top > control("Film 0").getBoundsInRoot().bottom)
        hoshi.titles = listOf("Show 0")
        compose.press(Key.DirectionCenter)

        waitForText("Show 0")
        compose.waitForIdle()
        assertFocused("Film 0")
        compose.onNodeWithText("2 of 2 sources answered").assertExists()
    }

    @Test
    fun a_focused_button_stays_in_place_when_a_row_comes_above_it() {
        val slow = Source("slow", "Slow TV").apply { titles = listOf("Late") }
        val gate = CompletableDeferred<Unit>()
        slow.gates["na"] = gate
        // Enough rows for the list to scroll
        val third = Source("third", "Third TV").apply { titles = listOf("Third") }
        kitsune.titles = null
        install(hoshi, kitsune, third, slow)
        show()
        search("na", shows = "Kitsune TV didn't answer")
        waitForText("Show 0")
        waitForText("Third")
        goToResults()
        compose.press(Key.DirectionDown, times = 2)
        assertFocused("Try again")
        val place = control("Try again").getBoundsInRoot()

        gate.complete(Unit)
        awaitAnswers()

        assertFocused("Try again")
        assertEquals(place, control("Try again").getBoundsInRoot())
        compose.press(Key.DirectionUp)
        assertFocused("Late")
    }

    @Test
    fun nothing_found_says_so_and_focus_stays_on_the_letters() {
        hoshi.titles = emptyList()
        kitsune.titles = emptyList()
        show()
        compose.press(Key.DirectionRight)

        search("na", shows = "No source has “na”")
        assertFocused("b")

        goToResults()
        assertFocused("f")
    }

    @Test
    fun another_size_of_cards_keeps_the_title() {
        hoshi.titles = List(40) { "Show $it" }
        kitsune.titles = List(40) { "Film $it" }
        show()
        search("na", shows = "Show 0")
        awaitAnswers()
        goToResults()
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionRight, times = 26)
        val title = compose.onNode(isFocused()).fetchSemanticsNode().config[SemanticsProperties.Text].first().text
        assertTrue(title, "26" in title)
        fun check() {
            val card = compose.onNode(isFocused() and hasText(title)).getBoundsInRoot()
            assertEquals(cardSize.cover.width, card.width)
            assertTrue("$cardSize: $card", card.left >= 390.dp && card.right <= 960.dp - TvSizes.SafeX)
            assertTrue("$cardSize: $card", card.top >= 0.dp && card.bottom <= 540.dp)
        }
        listOf(TvCardSize.Large, TvCardSize.Small, TvCardSize.Normal, TvCardSize.Small).forEach {
            cardSize = it
            compose.waitForIdle()
            check()
        }
        // As in the app, where the size changes on another page
        listOf(TvCardSize.Large, TvCardSize.Small, TvCardSize.Large).forEach {
            compose.press(Key.DirectionCenter)
            cardSize = it
            compose.waitForIdle()
            compose.pressBack()
            check()
        }
    }

    @Test
    fun larger_cards_keep_the_last_title_of_a_row() {
        cardSize = TvCardSize.Small
        show()
        search("na", shows = "Show 0")
        awaitAnswers()
        goToResults()
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionRight, times = 11)
        val title = compose.onNode(isFocused()).fetchSemanticsNode().config[SemanticsProperties.Text].first().text
        assertTrue(title, "11" in title)
        compose.press(Key.DirectionCenter)
        cardSize = TvCardSize.Large
        compose.waitForIdle()
        compose.pressBack()
        val card = compose.onNode(isFocused() and hasText(title)).getBoundsInRoot()
        assertTrue("$card", card.left >= 390.dp && card.right <= 960.dp - TvSizes.SafeX)
    }

    @Test
    fun right_and_left() {
        show()
        search("na", shows = "Show 0")
        awaitAnswers()
        compose.press(Key.DirectionDown, times = 2)
        compose.press(Key.DirectionRight, times = 5)
        assertFocused("r")

        compose.press(Key.DirectionRight)
        val first = compose.onNode(isFocused()).getBoundsInRoot()
        assertEquals(TvCardSize.Normal.cover.width, first.width)
        compose.press(Key.DirectionRight, times = 2)
        // The rows are in the order in which their sources answered
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionRight, times = 5)
        compose.press(Key.DirectionUp)
        compose.press(Key.DirectionLeft, times = 2)
        assertEquals(first, compose.onNode(isFocused()).getBoundsInRoot())

        // The row below is scrolled, so some of its covers are further left
        compose.press(Key.DirectionLeft)
        assertFocused("r")
        compose.press(Key.DirectionRight)
        assertEquals(first, compose.onNode(isFocused()).getBoundsInRoot())
        compose.press(Key.DirectionLeft)

        compose.press(Key.DirectionLeft, times = 5)
        assertFocused("m")
        compose.press(Key.DirectionLeft)
        assertFocused("Search")
    }

    @Test
    fun down_from_the_last_key_does_not_go_to_a_lower_row_of_results() {
        hoshi.titles = listOf("Moon", "Show")
        kitsune.titles = listOf("Moon", "Film")
        show()
        search("moon", shows = "Best match")
        awaitAnswers()
        // The best match, and two rows of which the second begins below the keys
        listOf("Show", "Film").forEach { control(it).assertIsDisplayed() }

        compose.press(Key.DirectionDown, times = 8)

        icon("Space").assertIsFocused()
    }

    @Test
    fun up_and_down_stay_beside_or_among_the_results() {
        hoshi.titles = listOf("Moon")
        kitsune.titles = emptyList()
        show()
        search("moon", shows = "Best match")
        awaitAnswers()
        compose.press(Key.DirectionUp)
        assertFocused("a")
        compose.press(Key.DirectionDown, times = 8)
        icon("Space").assertIsFocused()

        compose.press(Key.DirectionRight, times = 2)
        assertFocused("Hoshi Stream")
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionUp)
        assertFocused("Hoshi Stream")
    }

    @Test
    fun back_from_details_restores_the_page() {
        show()
        search("na", shows = "Show 0")
        awaitAnswers()
        // One letter alone is not searched, and leaves the results
        compose.press(Key.Backspace)
        goToResults()
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionRight, times = 7)
        val focused = compose.onNode(isFocused()).fetchSemanticsNode().config.toString()
        assertTrue(focused, "7" in focused)

        compose.press(Key.DirectionCenter)
        assertTrue(navigation.backStack.last() is Screen.DetailsScreen.Details)
        assertEquals(listOf("na"), history.value.map { it.searchText })
        compose.pressBack()

        compose.onNode(isFocused()).assertIsDisplayed()
        val restored = compose.onNode(isFocused()).fetchSemanticsNode().config.toString()
        assertTrue(restored, "7" in restored)
        assertEquals("n", typed)
        compose.press(Key.DirectionLeft, times = 8)
        assertFocused("f")
    }

    @Test
    fun a_second_ok_opens_a_title_once() {
        show()
        search("na", shows = "Show 0")
        awaitAnswers()
        goToResults()
        compose.runOnUiThread {
            repeat(2) {
                listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP).forEach {
                    compose.activity.dispatchKeyEvent(KeyEvent(it, KeyEvent.KEYCODE_DPAD_CENTER))
                }
            }
        }
        compose.waitForIdle()
        assertEquals(3, navigation.backStack.size)
    }

    @Test
    fun hold_ok_opens_the_menu_of_a_cover() {
        kitsune.titles = emptyList()
        show()
        search("na", shows = "Show 0")
        awaitAnswers()
        goToResults()

        compose.hold(Key.DirectionCenter)
        assertFocused("Details")
        compose.press(Key.DirectionDown)
        assertFocused("Add to favorites")
        compose.press(Key.DirectionCenter)
        compose.runUntil { favorites.value.isNotEmpty() }

        assertEquals(listOf("Show 0" to "hoshi"), favorites.value.map { it.title to it.source })
        assertFocused("Show 0")
    }

    @Test
    fun every_cover_has_add_to_list() {
        lists.put("Rainy days")
        kitsune.titles = emptyList()
        show()
        search("na", shows = "Show 0")
        awaitAnswers()
        goToResults()
        compose.hold(Key.DirectionCenter)
        compose.press(Key.DirectionDown, times = 2)
        assertFocused("Add to list")
        compose.press(Key.DirectionCenter)
        assertFocused("Rainy days")
        compose.press(Key.DirectionCenter)
        compose.pressBack()

        assertEquals(listOf("https://hoshi.example/Show 0"), lists.urls("Rainy days"))
        assertFocused("Show 0")
    }

    /** The titles of the covers of one row that are composed, from left to right. */
    private fun covers(prefix: String) = compose.onAllNodes(hasText(prefix, substring = true) and hasClickAction()).fetchSemanticsNodes()
        .map { it.config[SemanticsProperties.Text].first().text }

    @Test
    fun more_results() {
        hoshi.titles = List(3) { "Show $it" }
        kitsune.titles = listOf("Film 0")
        // A page can repeat titles of the ones before it
        hoshi.pages[2] = { listOf("Show 2", "Show 3", "Show 4") }
        val gate = CompletableDeferred<Unit>()
        hoshi.gates["na 2"] = gate
        order.value = listOf(SourceOrder("hoshi", "hoshi", 0), SourceOrder("kitsune", "kitsune", 1))
        show()
        search("na", shows = "Show 0")
        awaitAnswers()
        goToResults()
        compose.press(Key.DirectionRight, times = 3)
        assertFocused("More")

        // Two quick presses load one page
        compose.press(Key.DirectionCenter, times = 2)
        assertFocused("Loading")
        gate.complete(Unit)
        waitForText("Show 3")
        compose.waitForIdle()
        assertFocused("Show 3")
        assertEquals(listOf(2), hoshi.asked.toList())
        // The row has scrolled
        assertEquals(listOf("Show 1", "Show 2", "Show 3", "Show 4"), covers("Show") - "Show 0")

        // Nothing more is there, which only the next page tells
        compose.press(Key.DirectionRight, times = 2)
        assertFocused("More")
        compose.press(Key.DirectionCenter)
        compose.waitUntil(5_000) { compose.onAllNodes(isFocused() and hasText("Show 4")).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(listOf(2, 3), hoshi.asked.toList())
        // The one that is left is of the other row
        compose.onAllNodes(hasText("More") and hasClickAction()).assertCountEquals(1)

        // They are still there after a visit to a title
        compose.press(Key.DirectionCenter)
        compose.pressBack()
        assertFocused("Show 4")
    }

    @Test
    fun a_page_that_fails_can_be_tried_again() {
        hoshi.titles = listOf("Show 0")
        kitsune.titles = emptyList()
        hoshi.pages[2] = { error("down") }
        show()
        search("na", shows = "Show 0")
        awaitAnswers()
        goToResults()
        compose.press(Key.DirectionRight)
        compose.press(Key.DirectionCenter)
        waitForText("Try again")
        compose.waitForIdle()
        assertFocused("Try again")
        control("Show 0").assertExists()

        hoshi.pages[2] = { listOf("Show 1") }
        compose.press(Key.DirectionCenter)
        waitForText("Show 1")
        compose.waitForIdle()
        assertFocused("Show 1")
        assertEquals(listOf(2, 2), hoshi.asked.toList())
    }

    @Test
    fun a_new_search_ends_the_loading_of_more() {
        hoshi.titles = listOf("Show 0")
        kitsune.titles = emptyList()
        hoshi.pages[2] = { listOf("Late") }
        val gate = CompletableDeferred<Unit>()
        hoshi.gates["na 2"] = gate
        show()
        search("na", shows = "Show 0")
        awaitAnswers()
        goToResults()
        compose.press(Key.DirectionRight)
        compose.press(Key.DirectionCenter)
        assertFocused("Loading")
        compose.runUntil { hoshi.asked.size == 1 }

        hoshi.titles = listOf("New")
        search("r", shows = "New")
        awaitAnswers()
        gate.complete(Unit)
        compose.waitForIdle()
        assertFocused("New")
        control("More").assertExists()
        control("Late").assertDoesNotExist()
        compose.press(Key.DirectionRight)
        compose.press(Key.DirectionCenter)
        waitForText("Late")
    }

    @Test
    fun the_rows_follow_the_order_of_the_sources() {
        order.value = listOf(SourceOrder("kitsune", "kitsune", 0), SourceOrder("hoshi", "hoshi", 1))
        val gate = CompletableDeferred<Unit>()
        kitsune.gates["na"] = gate
        show()
        search("na", shows = "Show 0")
        gate.complete(Unit)
        waitForText("Film 0")
        compose.waitForIdle()
        assertTrue(control("Film 0").getBoundsInRoot().top < control("Show 0").getBoundsInRoot().top)

        order.value = listOf(SourceOrder("hoshi", "hoshi", 0), SourceOrder("kitsune", "kitsune", 1))
        compose.runUntil { control("Film 0").getBoundsInRoot().top > control("Show 0").getBoundsInRoot().top }
    }

    // A TV has nothing to unlock with
    @Test
    fun an_incognito_title_opens_like_any_other() {
        incognito = setOf("https://hoshi.example/Show 1")
        kitsune.titles = emptyList()
        show()
        search("na", shows = "Show 0")
        awaitAnswers()
        goToResults()
        compose.press(Key.DirectionRight)

        compose.press(Key.DirectionCenter)

        assertEquals("Show 1", (navigation.backStack.last() as? Screen.DetailsScreen.Details)?.title)
    }

    // The daos fail for everything else that would be read or written
    @Test
    fun the_code_of_an_incognito_title_writes_nothing() {
        incognito = setOf("https://hoshi.example/Show 0")
        kitsune.titles = emptyList()
        show()
        search("na", shows = "Show 0")
        awaitAnswers()
        goToResults()
        val before = history.value to favorites.value
        daoCalls.clear()

        compose.hold(Key.DirectionCenter)
        compose.press(Key.DirectionDown, times = 3)
        assertFocused("Open on phone")
        compose.press(Key.DirectionCenter)
        assertFocused("Done")
        compose.press(Key.DirectionCenter)

        assertFocused("Show 0")
        assertEquals(before, history.value to favorites.value)
        assertEquals(emptyList<String>(), daoCalls.toList())
        assertEquals(1, navigation.backStack.count { it is Screen.GlobalSearchScreen })
        assertTrue(navigation.backStack.none { it is Screen.DetailsScreen.Details })
    }

    @Test
    fun a_keyboard_does_not_type_under_an_open_menu() {
        kitsune.titles = emptyList()
        show()
        search("na", shows = "Show 0")
        awaitAnswers()
        goToResults()
        compose.hold(Key.DirectionCenter)
        assertFocused("Details")

        type("r")
        compose.press(Key.Backspace, times = 2)

        assertEquals("na", typed)
        assertFocused("Details")
    }

    @OptIn(InternalComposeTracingApi::class)
    @Test
    fun typing_and_moving_do_not_compose_the_page_again() {
        // They all fit, so moving brings no new ones
        hoshi.titles = List(4) { "Show $it" }
        kitsune.titles = emptyList()
        val page = listOf("SearchScreen", "SearchContent", "SearchKeyboard", "SearchResults", "CoverRow", "TypedText")
        val composed = mutableListOf<String>()
        Composer.setTracer(object : CompositionTracer {
            override fun isTraceInProgress() = true
            override fun traceEventEnd() = Unit
            override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) {
                val name = info.substringBefore(" (").substringAfterLast('.')
                if (name in page) composed += name
            }
        })
        try {
            show()
            search("na", shows = "Show 0")
            awaitAnswers()
            assertEquals(page.toSet(), composed.toSet())

            composed.clear()
            type("r")
            assertEquals("nar", typed)
            assertEquals(listOf("TypedText"), composed)

            compose.press(Key.Backspace)
            goToResults()
            composed.clear()
            compose.press(Key.DirectionRight, times = 2)
            assertFocused("Show 2")
            assertEquals(emptyList<String>(), composed)
        } finally {
            Composer.setTracer(null)
        }
    }

    @Test
    fun extensions_that_wait_for_the_user_are_not_called_missing() {
        install()
        sources.setSources(listOf(KmpSourceInformation(UntrustedSource("A", "Untrusted", canTrust = true), "A", null, "package.A")))
        show()
        waitForText("Trust extensions")
        compose.waitForIdle()
        assertFocused("Trust extensions")
    }
}
