package com.programmersbox.animeworldtv.settings

import android.app.Application
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.graphics.drawable.ColorDrawable
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.viewModelScope
import com.programmersbox.animeworldtv.WithNotifier
import com.programmersbox.animeworldtv.extensions.UntrustedSource
import com.programmersbox.animeworldtv.home.HomeViewModel
import com.programmersbox.animeworldtv.home.TvHome
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.runUntil
import com.programmersbox.animeworldtv.titles.TestLists
import com.programmersbox.animeworldtv.ui.TvTheme
import com.programmersbox.favoritesdatabase.ContinueWatching
import com.programmersbox.favoritesdatabase.CustomList
import com.programmersbox.favoritesdatabase.HistoryDao
import com.programmersbox.favoritesdatabase.IncognitoSource
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.favoritesdatabase.ListDao
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.SystemAlerter
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.kmpuiviews.repository.IncognitoRepository
import com.programmersbox.kmpuiviews.repository.ListRepository
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.supabaseintegration.auth.AuthManager
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.lang.reflect.Proxy
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class IncognitoPageTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private class Source(
        override val serviceName: String,
        override val displayName: String = serviceName,
        override val language: String = "en",
    ) : KmpApiService {
        override val baseUrl = "https://$serviceName.example"
    }

    private val sources = SourceRepository()

    /** By what is incognito, as the table of the app. */
    private val marks = MutableStateFlow(emptyMap<String, IncognitoSource>())
    private val itemDao = proxy<ItemDao> { method, args ->
        when (method) {
            "getAllIncognitoSources" -> marks.map { it.values.toList() }
            "getIncognitoSourceSync" -> marks.value[args[0]]
            "insertIncognitoSource" -> (args[0] as IncognitoSource).let { row ->
                marks.update { if (row.source in it) it else it + (row.source to row) }
            }
            "updateIncognitoSource" -> marks.update {
                val row = it[args[0]] ?: return@update it
                it + (row.source to row.copy(isIncognito = args[1] as Boolean))
            }
            "deleteIncognitoSource" -> marks.update { it - args[0] as String }
            "getAllNotificationsFlow", "getAllFavorites" -> flowOf(emptyList<Any>())
            else -> error(method)
        }
    }

    private inline fun <reified T> proxy(crossinline answer: (String, Array<Any?>) -> Any?) =
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(T::class.java)) { self, method, args ->
            if (method.name == "equals") self === args[0] else answer(method.name, arrayOf(*args.orEmpty()))
        } as T

    private val continuing = listOf("ame", "beni", "gone").map {
        ContinueWatching("https://$it.example/1", it, "Show of $it", "", "https://$it.example/1/2", "Part 2", 60_000, 600_000, 0)
    }
    private val navigation = Navigation3Actions(TvHome)
    private val lists by lazy { TestLists(compose.activity) }

    /** Instead of [lists]. */
    private var listsOfPage: ListRepository? = null
    private fun listsFrom(all: Flow<List<CustomList>>) = ListRepository(
        listDao = proxy<ListDao> { method, _ -> if (method == "getAllLists") all else error(method) },
        systemAlerter = SystemAlerter(itemDao, compose.activity, "tv"),
        authManager = proxy<AuthManager> { method, _ -> error(method) },
    )
    private lateinit var home: HomeViewModel

    private fun install(vararg installed: Pair<String, KmpApiService>) =
        sources.setSources(installed.map { (name, source) -> KmpSourceInformation(source, source.displayName, null, name) })

    private fun mark(source: String, name: String) =
        marks.update { it + (source to IncognitoSource(source, name, isIncognito = true)) }

    private fun show() {
        val alerter = SystemAlerter(itemDao, compose.activity, "tv")
        val signedOut = proxy<AuthManager> { method, _ -> error(method) }
        val favorites = FavoritesRepository(itemDao, alerter, signedOut, sources)
        compose.runOnUiThread {
            home = HomeViewModel(
                historyDao = proxy<HistoryDao> { method, _ -> if (method == "getContinueWatching") flowOf(continuing) else error(method) },
                itemDao = itemDao,
                listRepository = lists.repository,
                favoritesRepository = favorites,
                sourceRepository = sources,
            )
        }
        compose.setContent {
            CompositionLocalProvider(LocalNavActions provides navigation) {
                WithNotifier {
                    TvTheme { IncognitoPage(itemDao, sources, favorites, IncognitoRepository(itemDao, alerter), listsOfPage ?: lists.repository) }
                }
            }
        }
    }

    @After
    fun leaveHome() {
        if (::home.isInitialized) home.viewModelScope.cancel()
    }

    private fun row(text: String) = compose.onNode(hasText(text) and hasClickAction())
    private fun ok() = compose.press(Key.DirectionCenter)
    private fun waitForFocus(text: String) = compose.runUntil {
        compose.onAllNodes(hasText(text) and isFocused()).fetchSemanticsNodes().isNotEmpty()
    }

    private fun waitForSwitch(text: String, on: Boolean) = compose.runUntil {
        runCatching { row(text).run { if (on) assertIsOn() else assertIsOff() } }.isSuccess
    }

    private fun switches() = compose.onAllNodes(isToggleable()).fetchSemanticsNodes().size

    /** Home shows what was watched from these sources. */
    private fun waitForHome(vararg shown: String) = compose.runUntil { home.saved.value?.continuing?.map { it.source } == shown.toList() }
    private fun incognito() = marks.value.values.filter { it.isIncognito }.map { it.source }

    @Test
    fun sources_can_be_incognito() {
        install("package.beni" to Source("beni", "Beni"), "package.ame" to Source("ame", "Ame"))
        show()
        waitForFocus("Ame")
        waitForHome("ame", "beni", "gone")
        row("Ame").assertIsOff()
        ok()
        waitForSwitch("Ame", on = true)
        waitForHome("beni", "gone")
        // As the phone stores it
        assertEquals(listOf("package.ame" to "ame"), marks.value.values.map { it.source to it.name })
        row("Beni").assertIsOff()
        ok()
        waitForSwitch("Ame", on = false)
        waitForHome("ame", "beni", "gone")
        // There is a row now, which adding leaves as it is
        ok()
        waitForHome("beni", "gone")
        row("Ame").assertIsFocused()
    }

    @Test
    fun an_extension_with_many_languages_is_one() {
        install("package.a" to Source("ame", "Ame (en)"), "package.a" to Source("beni", "Ame (de)", "de"))
        show()
        waitForFocus("Ame")
        assertEquals(1, switches())
        ok()
        waitForHome("gone")
        assertEquals(listOf("package.a"), incognito())
    }

    // Only the name is kept of what was watched, so nothing tells which of them it was
    @Test
    fun two_sources_with_one_name_go_together() {
        install("package.a" to Source("ame"), "package.b" to Source("ame"))
        mark("package.b", "ame")
        show()
        waitForFocus("ame")
        assertEquals(1, switches())
        // The rule of the app asks the first one only
        row("ame").assertIsOff().assert(hasText("package.b", substring = true))
        waitForHome("ame", "beni", "gone")
        ok()
        waitForHome("beni", "gone")
        waitForSwitch("ame", on = true)
        assertEquals(setOf("package.a", "package.b"), incognito().toSet())
        ok()
        waitForHome("ame", "beni", "gone")
        assertEquals(emptyList<String>(), incognito())
    }

    @Test
    fun two_sources_that_only_look_the_same_can_be_told_apart() {
        install("package.a" to Source("ame", "Twin"), "package.b" to Source("beni", "Twin"))
        show()
        waitForFocus("package.a")
        row("package.b").assert(hasText("Twin"))
        ok()
        waitForHome("beni", "gone")
    }

    @Test
    fun a_source_that_is_gone_can_be_turned_off() {
        install("package.ame" to Source("ame"), "package.beni" to Source("beni"))
        mark("package.gone", "Gone")
        show()
        waitForHome("ame", "beni")
        waitForFocus("ame")
        compose.press(Key.DirectionDown, times = 2)
        waitForFocus("Gone")
        row("Gone").assertIsOn()
        ok()
        waitForHome("ame", "beni", "gone")
        waitForSwitch("Gone", on = false)
        // It stays for somebody who didn't mean that
        row("Gone").assertIsFocused()
        ok()
        waitForHome("ame", "beni")
        waitForSwitch("Gone", on = true)
    }

    @Test
    fun one_that_does_not_run_is_there_once() {
        val placeholder = UntrustedSource("beni", "Not trusted", canTrust = true)
        install("package.ame" to Source("ame"), "package.beni" to placeholder)
        mark("package.beni", "beni")
        show()
        waitForFocus("ame")
        row("beni").assertIsOn()
        assertEquals(2, switches())
    }

    @Test
    fun a_title_can_be_turned_off_without_its_source() {
        install("package.ame" to Source("ame"))
        mark("https://gone.example/1", "Show of gone")
        show()
        waitForHome("ame", "beni")
        waitForFocus("ame")
        compose.press(Key.DirectionDown)
        waitForFocus("Show of gone")
        row("Show of gone").assertIsOn().assert(hasText("gone.example", substring = true))
        ok()
        waitForHome("ame", "beni", "gone")
        waitForSwitch("Show of gone", on = false)
        // As on the phone, where a title with a row counts as incognito
        assertEquals(emptyMap<String, IncognitoSource>(), marks.value)
        ok()
        waitForHome("ame", "beni")
        row("Show of gone").assertIsFocused()
    }

    /** Whether [name] is anywhere on the page, also where only a screen reader finds it. */
    private fun isSaid(name: String) = SemanticsMatcher("says $name") { node ->
        node.config.any { (_, value) -> name in value.toString() }
    }.let { compose.onAllNodes(it, useUnmergedTree = true).fetchSemanticsNodes() + compose.onAllNodes(it).fetchSemanticsNodes() }.isNotEmpty()

    private fun rowOf(host: String) = compose.onNode(hasText(host, substring = true) and hasClickAction())

    @Test
    fun a_title_of_a_locked_list_has_no_name() {
        install("package.ame" to Source("ame"))
        lists.put("Secret", "https://night.example/1", "https://both.example/1", locked = true)
        lists.put("Open", "https://day.example/1", "https://both.example/1")
        mark("https://night.example/1", "Night")
        mark("https://day.example/1", "Day")
        mark("https://both.example/1", "Both")
        show()
        waitForFocus("ame")
        compose.runUntil { switches() == 4 }
        rowOf("day.example").assert(hasText("Day")).assertIsOn()
        listOf("night.example", "both.example").forEach { rowOf(it).assert(hasText("A title")).assertIsOn() }
        listOf("Night", "Both", "Secret").forEach { assertFalse(it, isSaid(it)) }

        // It can be turned off, and on again under its own name
        compose.press(Key.DirectionDown)
        waitForFocus("A title")
        ok()
        compose.runUntil { marks.value.size == 2 }
        assertEquals(setOf("https://day.example/1", "https://both.example/1"), marks.value.keys)
        ok()
        compose.runUntil { marks.value.size == 3 }
        assertEquals("Night", marks.value.getValue("https://night.example/1").name)
        assertFalse(isSaid("Night"))
    }

    @Test
    fun a_list_can_be_locked_while_the_page_is_open() {
        install("package.ame" to Source("ame"))
        lists.put("Open", "https://day.example/1")
        mark("https://day.example/1", "Day")
        show()
        waitForFocus("ame")
        compose.runUntil { isSaid("Day") }
        compose.press(Key.DirectionDown)
        waitForFocus("Day")
        lists.lock("Open")
        waitForFocus("A title")
        assertFalse(isSaid("Day"))
        rowOf("day.example").assertIsFocused().assertIsOn()
    }

    @Test
    fun no_title_shows_before_the_lists_are_read() {
        val all = MutableSharedFlow<List<CustomList>>(replay = 1)
        listsOfPage = listsFrom(all)
        install("package.ame" to Source("ame"))
        mark("https://day.example/1", "Day")
        show()
        waitForFocus("ame")
        waitForHome("ame", "beni", "gone")
        compose.waitForIdle()
        assertEquals(1, switches())
        all.tryEmit(emptyList())
        compose.runUntil { switches() == 2 }
        rowOf("day.example").assert(hasText("Day"))
        row("ame").assertIsFocused()
    }

    // Any of them may be in a locked list
    @Test
    fun without_the_lists_no_title_has_a_name() {
        var isBroken = true
        listsOfPage = listsFrom(flow { if (isBroken) error("The database is locked") else emit(emptyList()) })
        install("package.ame" to Source("ame"))
        mark("https://day.example/1", "Day")
        // Like a package, and still the address of a title
        mark("night.1", "Night")
        show()
        waitForFocus("ame")
        compose.runUntil { switches() == 3 }
        rowOf("day.example").assert(hasText("A title")).assertIsOn()
        row("An extension").assertIsOn()
        assertFalse(isSaid("Day"))
        assertFalse(isSaid("Night"))
        isBroken = false
        compose.runUntil { isSaid("Day") && isSaid("Night") }
    }

    @Test
    fun what_does_not_look_like_a_package_is_a_title() {
        install("package.ame" to Source("ame"))
        lists.put("Secret", "night-1", locked = true)
        mark("day-1", "Day")
        mark("night-1", "Night")
        show()
        waitForFocus("ame")
        compose.runUntil { switches() == 3 }
        assertFalse(isSaid("Night"))
        assertFalse(isSaid("extension"))
        compose.press(Key.DirectionDown, times = 2)
        waitForFocus("Day")
        ok()
        // The phone takes any row that is left for incognito
        compose.runUntil { marks.value.keys == setOf("night-1") }
    }

    // The app takes it for a package, but the phone may still know it as a title
    @Test
    fun nothing_is_left_of_one_that_only_looks_like_a_package() {
        install("package.ame" to Source("ame"))
        mark("day.html", "Day")
        show()
        waitForFocus("ame")
        compose.press(Key.DirectionDown)
        waitForFocus("Day")
        ok()
        compose.runUntil { marks.value.isEmpty() }
    }

    @Test
    fun a_shared_switch_names_all_of_its_extensions() {
        install("package.a" to Source("ame", "Ame (en)"), "package.b" to Source("ame", "Beni"), "package.c" to Source("ame", "Caro"))
        show()
        waitForFocus("Ame (en)")
        assertEquals(1, switches())
        row("Ame (en)").assert(hasText("Beni, Caro", substring = true))
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun an_extension_has_its_own_icon() {
        shadowOf(compose.activity.packageManager).run {
            installPackage(PackageInfo().apply {
                packageName = "package.ame"
                applicationInfo = ApplicationInfo().apply {
                    packageName = "package.ame"
                    icon = 1
                }
            })
            setApplicationIcon("package.ame", ColorDrawable(android.graphics.Color.RED))
        }
        fun hasRed(row: String): Boolean {
            val picture = row(row).captureToImage().toPixelMap()
            return (0 until picture.width).any { x -> picture[x, picture.height / 2] == Color.Red }
        }
        install("package.ame" to Source("ame"), "package.beni" to Source("beni"))
        show()
        waitForFocus("ame")
        compose.runUntil { hasRed("ame") }
        assertFalse(hasRed("beni"))
    }

    @Test
    fun nothing_shows_before_the_sources_have_loaded() {
        // Unlike a source, a title is known to be incognito before they have
        mark("https://ame.example/1", "Show of ame")
        show()
        waitForHome("beni", "gone")
        compose.waitForIdle()
        assertEquals(0, switches())
        compose.onNode(hasText("Go back")).assertDoesNotExist()
        install("package.ame" to Source("ame"))
        waitForFocus("ame")
        assertEquals(2, switches())
    }

    @Test
    fun without_sources_there_is_a_way_back() {
        install()
        show()
        waitForFocus("Go back")
    }
}
