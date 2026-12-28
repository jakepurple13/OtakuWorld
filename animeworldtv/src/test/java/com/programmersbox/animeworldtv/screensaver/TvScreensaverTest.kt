package com.programmersbox.animeworldtv.screensaver

import android.app.Application
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Looper
import android.provider.Settings.System.TIME_12_24
import android.service.dreams.DreamService
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.datastore.core.DataStore
import com.bumptech.glide.Glide
import com.bumptech.glide.Priority
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.load.Options
import com.bumptech.glide.load.data.DataFetcher
import com.bumptech.glide.load.model.GlideUrl
import com.bumptech.glide.load.model.ModelLoader
import com.bumptech.glide.load.model.ModelLoaderFactory
import com.bumptech.glide.load.model.MultiModelLoaderFactory
import com.programmersbox.animeworldtv.passTime
import com.programmersbox.animeworldtv.titles.TestLists
import com.programmersbox.animeworldtv.tvHistoryModule
import com.programmersbox.datastore.ColorBlindnessType
import com.programmersbox.datastore.ColorVisionMode
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.ScreensaverType
import com.programmersbox.datastore.Settings
import com.programmersbox.datastore.SettingsSerializer
import com.programmersbox.favoritesdatabase.ActivityDao
import com.programmersbox.favoritesdatabase.ActivityTable
import com.programmersbox.favoritesdatabase.DbModel
import com.programmersbox.favoritesdatabase.HistoryDao
import com.programmersbox.favoritesdatabase.IncognitoSource
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.favoritesdatabase.ListDao
import com.programmersbox.favoritesdatabase.NotificationItem
import com.programmersbox.favoritesdatabase.RecentModel
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.SystemAlerter
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.supabaseintegration.auth.AuthManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.util.ReflectionHelpers
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.lang.reflect.Proxy
import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.atomic.AtomicInteger

private const val COVER = "cover"

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class TvScreensaverTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val settings = MutableStateFlow(SettingsSerializer().defaultValue.copy(screensaverType = ScreensaverType.CoverCarousel))
    private val updates = MutableStateFlow(emptyList<NotificationItem>())
    private val favorites = MutableStateFlow(emptyList<DbModel>())
    private val history = MutableStateFlow(emptyList<RecentModel>())

    /** Null until the database has answered. */
    private val incognito = MutableStateFlow<List<IncognitoSource>?>(emptyList())
    private val activity = MutableStateFlow<ActivityTable?>(null)

    /** The methods of the databases that fail now. */
    private val broken = MutableStateFlow(emptySet<String>())
    private fun <T> Flow<T>.breakable(method: String) = combine(broken) { rows, broken -> if (method in broken) throw IOException(method) else rows }

    private val lists by lazy { TestLists(compose.activity) }

    /** What time it is. */
    private var now = at(21, 41)
    private var clockReads = 0

    /** The covers that are loaded now, and all that were. */
    private val covers = mutableListOf<String>()
    private val loads = mutableListOf<String>()
    private var mostCovers = 0
    private var brokenCovers = emptySet<String>()
    private var coverColor by mutableStateOf(Color.White)

    private inline fun <reified T> proxy(crossinline answer: (String) -> Any?) =
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(T::class.java)) { self, method, args ->
            if (method.name == "equals") self === args[0] else answer(method.name)
        } as T

    @Before
    fun setUp() {
        compose.mainClock.autoAdvance = false
        android.provider.Settings.System.putString(compose.activity.contentResolver, TIME_12_24, "24")
        val itemDao = proxy<ItemDao> { method ->
            when (method) {
                "getAllNotificationsFlow" -> updates.breakable(method)
                "getAllFavorites" -> favorites.breakable(method)
                "getAllIncognitoSources" -> incognito.filterNotNull().breakable(method)
                else -> error(method)
            }
        }
        val alerter = SystemAlerter(itemDao, compose.activity, "tv")
        startKoin {
            modules(
                tvHistoryModule,
                module {
                    single<ItemDao> { itemDao }
                    single<HistoryDao> { proxy<HistoryDao> { if (it == "getRecentlyViewed") history.breakable(it) else error(it) } }
                    single<ActivityDao> { proxy<ActivityDao> { if (it == "observeActivity") activity.breakable(it) else error(it) } }
                    single<ListDao> { proxy<ListDao> { if (it == "getAllLists") lists.all.breakable(it) else error(it) } }
                    single { FavoritesRepository(itemDao, alerter, proxy<AuthManager> { error(it) }, SourceRepository()) }
                    single {
                        NewSettingsHandling(object : DataStore<Settings> {
                            override val data = settings
                            override suspend fun updateData(transform: suspend (Settings) -> Settings) = error("unused")
                        })
                    }
                },
            )
        }
    }

    @After
    fun tearDown() = stopKoin()

    private fun at(hour: Int, minute: Int) =
        LocalDateTime.of(2026, 12, 27, hour, minute).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun update(title: String, episodes: Int = 1, source: String = "hoshi", image: String = "$title.jpg") = NotificationItem(
        id = title.hashCode(),
        url = "/$title",
        // As MediaUpdateChecker writes it
        summaryText = "$title · " + (if (episodes == 1) "1 new episode: Part 4" else "$episodes new episodes: Part 4 - Part ${3 + episodes}"),
        notiTitle = title,
        imageUrl = image,
        source = source,
        contentTitle = title,
        createdAt = 0,
    )

    private fun watched(title: String, source: String = "hoshi") =
        RecentModel(title, "", "/$title", "$title.jpg", source, timestamp = now - 2 * 60 * 60 * 1_000)

    private fun favorite(title: String) = DbModel(title, "", "/$title", "", "hoshi")

    /** @param locale of the time. Null for that of the tests. */
    private fun show(
        moves: Boolean = true,
        direction: LayoutDirection = LayoutDirection.Ltr,
        fontScale: Float = 1f,
        locale: String? = null,
    ) {
        compose.setContent {
            val context = LocalContext.current
            CompositionLocalProvider(
                LocalLayoutDirection provides direction,
                LocalDensity provides Density(LocalDensity.current.density, fontScale),
                LocalContext provides if (locale == null) context else remember {
                    val config = Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag(locale)) }
                    context.createConfigurationContext(config)
                },
            ) { TestScreensaver(moves) }
        }
        compose.passTime(160)
    }

    @Composable
    private fun TestScreensaver(moves: Boolean) {
        TvScreensaver(
            moves = moves,
            now = {
                clockReads++
                now
            },
            cover = { url, modifier, onFail ->
                Box(modifier.testTag(COVER).background(coverColor))
                DisposableEffect(url) {
                    covers += url
                    loads += url
                    mostCovers = maxOf(mostCovers, covers.size)
                    onDispose { covers -= url }
                }
                if (url in brokenCovers) LaunchedEffect(url) { onFail() }
            },
        )
    }

    private fun exists(matcher: SemanticsMatcher) = compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
    private fun shows(text: String) = exists(hasText(text, substring = true))

    /** The databases answer on another thread. */
    private fun until(condition: () -> Boolean) = compose.waitUntil(5_000) {
        compose.passTime(80)
        condition()
    }

    /** All that can be read. */
    private fun texts() = compose.onAllNodes(hasText("", substring = true)).fetchSemanticsNodes()
        .flatMap { it.config[SemanticsProperties.Text] }
        .map { it.text }

    private fun assertClockAlone() {
        assertEquals(listOf("21:41"), texts())
        assertFalse(exists(hasTestTag(COVER)))
    }

    private fun place(matcher: SemanticsMatcher) = compose.onNode(matcher).getUnclippedBoundsInRoot().let { Offset(it.left.value, it.top.value) }

    private fun brightest(): Float {
        val pixels = compose.onNode(isRoot()).captureToImage().toPixelMap()
        var most = 0f
        for (x in 0 until pixels.width step 2) for (y in 0 until pixels.height step 2) {
            pixels[x, y].let { most = maxOf(most, it.red, it.green, it.blue) }
        }
        return most
    }

    @Test
    fun three_kinds() {
        updates.value = listOf(update("Lantern"))
        history.value = listOf(watched("Harbor"))
        favorites.value = listOf(favorite("Lantern"), favorite("Harbor"))
        activity.value = ActivityTable(cumulativeSeconds = 3 * 60 * 60)
        lists.put("Winter", "/a")
        show()
        until { shows("Lantern") }
        assertTrue(shows("1 new episode"))
        assertTrue(exists(hasTestTag(COVER)))
        assertFalse(shows("Harbor"))

        settings.value = settings.value.copy(screensaverType = ScreensaverType.HistoryFeed)
        until { shows("Harbor") }
        assertTrue("${texts()}", shows("2 hours ago"))
        assertFalse(shows("Lantern"))

        settings.value = settings.value.copy(screensaverType = ScreensaverType.StatsDashboard)
        until { shows("Favorites") }
        assertEquals(listOf("3h", "Time watched", "2", "Favorites", "1", "Title in History", "1", "List", "21:41"), texts())
        assertFalse(exists(hasTestTag(COVER)))

        // The phone's others
        listOf(ScreensaverType.Dashboard, ScreensaverType.CustomListRotation).forEach {
            settings.value = settings.value.copy(screensaverType = ScreensaverType.StatsDashboard)
            until { shows("Favorites") }
            settings.value = settings.value.copy(screensaverType = it)
            until { shows("Lantern") }
        }
    }

    /** Shows [kind] for longer than every title needs, and gives all that was there to read. */
    private fun textsOf(kind: ScreensaverType): Set<String> {
        settings.value = settings.value.copy(screensaverType = kind)
        until { texts().size > 1 }
        return buildSet {
            repeat(100) {
                addAll(texts())
                compose.passTime(1_000)
            }
        }
    }

    @Test
    fun nothing_private() {
        val all = listOf("Shown", "Locked", "Both", "Marked", "Other")
        updates.value = all.map { update(it, source = if (it == "Other") "kage/1" else "hoshi") }
        history.value = all.map { watched(it, source = if (it == "Other") "kage/1" else "hoshi") }
        favorites.value = all.map { DbModel(it, "", "/$it", "", if (it == "Other") "kage/1" else "hoshi") }
        lists.put("Secret", "/Locked", "/Both", locked = true)
        lists.put("Open", "/Both", "/Shown")
        incognito.value = listOf(
            IncognitoSource("/Marked", "Marked", isIncognito = true),
            // With a slash, or it would wait for the extensions
            IncognitoSource("kage/1", "Kage", isIncognito = true),
        )
        show()
        val hidden = all - "Shown" + "Secret"
        listOf(ScreensaverType.CoverCarousel, ScreensaverType.HistoryFeed).forEach { kind ->
            val texts = textsOf(kind)
            assertTrue("$texts", "Shown" in texts)
            hidden.forEach { name -> assertFalse("$name in $texts", texts.any { name in it }) }
        }
        assertEquals(setOf("Shown.jpg"), loads.toSet())

        val texts = textsOf(ScreensaverType.StatsDashboard)
        // Of each only what isn't private
        assertEquals(setOf("21:41", "1", "Favorite", "Title in History", "List"), texts)
    }

    @Test
    fun nothing_but_the_clock_until_it_is_known_what_is_private() {
        updates.value = listOf(update("Lantern"))
        history.value = listOf(watched("Lantern"))
        favorites.value = listOf(favorite("Lantern"))
        incognito.value = null
        show()
        listOf(ScreensaverType.CoverCarousel, ScreensaverType.HistoryFeed, ScreensaverType.StatsDashboard).forEach {
            settings.value = settings.value.copy(screensaverType = it)
            compose.passTime(2_000)
            assertClockAlone()
        }
        incognito.value = emptyList()
        until { shows("Favorite") }
    }

    @Test
    fun a_title_that_becomes_private_goes_at_once() {
        updates.value = listOf(update("Lantern"), update("Harbor"))
        show()
        until { shows("Lantern") }
        lists.put("Secret", "/Lantern", locked = true)
        until { !shows("Lantern") }
        compose.passTime(20_000)
        assertTrue(shows("Harbor"))
    }

    /** What is there every second for 6 minutes. */
    private fun assertMoves(matcher: SemanticsMatcher, places: List<Offset>, moves: Boolean) {
        places.windowed(121).forEach { window ->
            val far = window.maxOf { (it - window.first()).getDistance() }
            assertTrue("$matcher moved only $far", far >= 24f)
        }
        val fastest = places.zipWithNext { a, b -> (b - a).getDistance() }.max()
        if (moves) assertTrue("$matcher jumped $fastest", fastest < 1.5f)
    }

    private fun assertNothingStandsStill(moves: Boolean, direction: LayoutDirection = LayoutDirection.Ltr) {
        updates.value = listOf(update("Lantern"))
        show(moves, direction)
        until { shows("Lantern") }
        val parts = listOf(hasText("21:41"), hasText("Lantern"), hasText("1 new episode"), hasTestTag(COVER))
        assertEquals("Another part that has to move", parts.size - 1, texts().size)
        val places = parts.associateWith { mutableListOf<Offset>() }
        repeat(360) {
            places.forEach { (part, seen) ->
                val bounds = compose.onNode(part).getUnclippedBoundsInRoot()
                seen += Offset(bounds.left.value, bounds.top.value)
                // Inside the safe area, wherever it is
                assertTrue("$bounds", bounds.left >= 47.9.dp && bounds.right <= 912.1.dp && bounds.top >= 27.9.dp && bounds.bottom <= 512.1.dp)
            }
            compose.mainClock.advanceTimeBy(1_000)
        }
        places.forEach { (part, seen) -> assertMoves(part, seen, moves) }
    }

    @Test
    fun nothing_stands_still() = assertNothingStandsStill(moves = true)

    @Test
    fun nothing_stands_still_from_right_to_left() = assertNothingStandsStill(moves = true, LayoutDirection.Rtl)

    private fun assertDarkNextToTheText(direction: LayoutDirection) {
        updates.value = listOf(update("Lantern"))
        show(direction = direction)
        until { shows("Lantern") }
        compose.passTime(3_000)
        val cover = compose.onNode(hasTestTag(COVER)).getUnclippedBoundsInRoot()
        val pixels = compose.onNode(isRoot()).captureToImage().toPixelMap()
        val scale = pixels.width / 960f
        val y = ((cover.top + cover.bottom).value / 2 * scale).toInt()
        val left = pixels[((cover.left.value + 6) * scale).toInt(), y].red
        val right = pixels[((cover.right.value - 6) * scale).toInt(), y].red
        val (nextToText, far) = if (direction == LayoutDirection.Ltr) left to right else right to left
        assertTrue("$nextToText $far", nextToText < .1f && far > .55f)
    }

    @Test
    fun the_cover_is_dark_next_to_the_text() = assertDarkNextToTheText(LayoutDirection.Ltr)

    @Test
    fun the_cover_is_dark_next_to_the_text_from_right_to_left() = assertDarkNextToTheText(LayoutDirection.Rtl)

    @Test
    fun without_animations_it_moves_too() = assertNothingStandsStill(moves = false)

    @Test
    fun without_animations_it_only_moves_in_the_dark() {
        updates.value = listOf(update("Lantern"))
        show(moves = false)
        until { shows("Lantern") }
        var last = place(hasText("21:41"))
        var jumps = 0
        repeat(1_600) {
            val here = place(hasText("21:41"))
            if (here != last) {
                jumps++
                assertTrue("${brightest()}", brightest() < .1f)
            }
            last = here
            compose.mainClock.advanceTimeBy(32)
        }
        assertTrue("$jumps", jumps >= 2)
    }

    @Test
    fun statistics_move() {
        favorites.value = listOf(favorite("Lantern"))
        settings.value = settings.value.copy(screensaverType = ScreensaverType.StatsDashboard)
        show()
        until { shows("Favorite") }
        val before = place(hasText("Favorite"))
        compose.mainClock.advanceTimeBy(120_000)
        assertTrue((place(hasText("Favorite")) - before).getDistance() >= 24f)
    }

    @Test
    fun nothing_is_bright() {
        updates.value = listOf(update("Lantern"))
        show()
        until { shows("Lantern") }
        compose.passTime(3_000)
        // The cover is white. Not darker than it has to be, or this would prove nothing.
        brightest().let { assertTrue("$it", it <= .601f && it > .55f) }
        ColorBlindnessType.entries.forEach { type ->
            settings.value = settings.value.copy(colorBlindnessType = type, colorVisionMode = ColorVisionMode.Correct, colorVisionStrength = 1f)
            // The correction makes some colors brighter
            listOf(Color.White, Color.Red, Color.Green, Color.Blue, Color.Magenta, Color.Cyan, Color.Yellow).forEach { color ->
                coverColor = color
                compose.passTime(160)
                brightest().let { assertTrue("$type $color $it", it <= .601f) }
            }
        }
    }

    @Test
    fun an_empty_library() {
        show()
        ScreensaverType.entries.forEach {
            settings.value = settings.value.copy(screensaverType = it)
            compose.passTime(2_000)
            assertClockAlone()
        }
    }

    @Test
    fun new_episodes() {
        updates.value = listOf(update("86: Lantern", episodes = 3), update("Harbor").copy(summaryText = "Harbor had an update", createdAt = -1))
        show()
        until { shows("86: Lantern") }
        assertEquals(listOf("21:41", "86: Lantern", "3 new episodes"), texts())
        val title = compose.onNode(hasText("86: Lantern")).getUnclippedBoundsInRoot()
        assertTrue(compose.onNode(hasText("3 new episodes")).getUnclippedBoundsInRoot().top >= title.bottom)
        compose.passTime(20_000)
        // Saved by hand, so nothing says how many are new
        assertEquals(listOf("21:41", "Harbor"), texts())
        updates.value = listOf(update("Harbor"))
        compose.passTime(20_000)
        assertEquals(listOf("21:41", "Harbor", "1 new episode"), texts())
    }

    @Test
    fun the_clock_keeps_its_place() {
        show()
        val clock = compose.onNode(hasText("21:41")).fetchSemanticsNode()
        val layouts = mutableListOf<TextLayoutResult>()
        compose.runOnUiThread { clock.config[SemanticsActions.GetTextLayoutResult].action!!(layouts) }
        // Otherwise a 1 is narrower than the others in some fonts
        assertEquals("tnum", layouts.single().layoutInput.style.fontFeatureSettings)
        val alone = place(hasText("21:41"))
        updates.value = listOf(update("A title so long that it needs a second line, which most of them never do"))
        until { shows("A title") }
        assertTrue((place(hasText("21:41")) - alone).getDistance() < 2f)
    }

    private fun assertNothingIsCut() {
        val nodes = compose.onAllNodes(hasText("", substring = true))
        nodes.fetchSemanticsNodes().forEach { node ->
            val results = mutableListOf<TextLayoutResult>()
            compose.runOnUiThread { node.config[SemanticsActions.GetTextLayoutResult].action!!(results) }
            assertFalse("${node.config[SemanticsProperties.Text]} is cut", results.single().hasVisualOverflow)
            val bounds = node.boundsInRoot
            assertTrue("$bounds", bounds.top >= 0 && bounds.bottom <= compose.onNode(isRoot()).fetchSemanticsNode().size.height)
        }
    }

    @Test
    fun a_long_time_fits() {
        android.provider.Settings.System.putString(compose.activity.contentResolver, TIME_12_24, "12")
        now = at(22, 58)
        updates.value = listOf(update("Lantern"))
        // "10:58 сл.об."
        show(locale = "bg")
        until { shows("Lantern") }
        assertTrue("${texts()}", shows("сл"))
        assertNothingIsCut()
    }

    private fun assertLargeTextFits(fontScale: Float) {
        updates.value = listOf(update("The Lantern of the Harbor in the Winter of the Seventh Year", episodes = 12))
        favorites.value = listOf(favorite("Lantern"))
        history.value = listOf(watched("Harbor"))
        activity.value = ActivityTable(cumulativeSeconds = 112 * 24 * 3_600 + 23 * 3_600 + 59 * 60 + 59)
        lists.put("Winter", "/a")
        show(fontScale = fontScale)
        until { shows("Lantern") }
        assertNothingIsCut()
        settings.value = settings.value.copy(screensaverType = ScreensaverType.StatsDashboard)
        until { shows("List") && shows("Favorite") && shows("History") && shows("Time") }
        assertNothingIsCut()
        val top = compose.onNode(hasText("112d", substring = true)).getUnclippedBoundsInRoot().top
        assertTrue("$top", top >= 28.dp)
    }

    @Test
    fun large_text_fits() = assertLargeTextFits(1.3f)

    @Test
    fun very_large_text_fits() = assertLargeTextFits(2f)

    @Test
    fun a_failed_read_is_tried_again() {
        updates.value = listOf(update("Lantern"))
        history.value = listOf(watched("Harbor"))
        favorites.value = listOf(favorite("Lantern"))
        activity.value = ActivityTable(cumulativeSeconds = 3 * 60 * 60)
        lists.put("Winter", "/a")
        show()
        val shown = mapOf(
            ScreensaverType.CoverCarousel to listOf("Lantern"),
            ScreensaverType.HistoryFeed to listOf("Harbor"),
            ScreensaverType.StatsDashboard to listOf("Time watched", "Favorite", "Title in History", "List"),
        )
        fun assertAll() = shown.forEach { (kind, texts) ->
            settings.value = settings.value.copy(screensaverType = kind)
            until { texts.all(::shows) }
        }
        assertAll()
        listOf("getAllNotificationsFlow", "getAllFavorites", "getAllIncognitoSources", "getRecentlyViewed", "observeActivity", "getAllLists").forEach {
            broken.value = setOf(it)
            compose.passTime(160)
            broken.value = emptySet()
            // Tried again after 2 seconds of the main thread
            compose.waitUntil(5_000) {
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
                broken.subscriptionCount.value > 0
            }
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3))
            assertAll()
        }
    }

    @Test
    fun nothing_old_stays_while_it_cannot_be_read_what_is_private() {
        updates.value = listOf(update("Lantern"))
        history.value = listOf(watched("Lantern"))
        favorites.value = listOf(favorite("Lantern"))
        lists.put("Winter", "/a")
        show()
        listOf("getAllLists", "getAllIncognitoSources").forEach { table ->
            listOf(ScreensaverType.CoverCarousel to "Lantern", ScreensaverType.HistoryFeed to "Lantern", ScreensaverType.StatsDashboard to "Favorite")
                .forEach { (kind, text) ->
                    settings.value = settings.value.copy(screensaverType = kind)
                    compose.waitUntil(5_000) {
                        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
                        compose.passTime(80)
                        shows(text)
                    }
                    broken.value = setOf(table)
                    until { !shows(text) }
                    broken.value = emptySet()
                }
        }
    }

    @Test
    fun favorites_without_updates() {
        favorites.value = listOf(favorite("Lantern"), favorite("Secret"), favorite("Marked"))
        lists.put("Locked", "/Secret", locked = true)
        incognito.value = listOf(IncognitoSource("/Marked", "Marked", isIncognito = true))
        // The only updates are private or deleted
        updates.value = listOf(update("Secret"), update("Marked"), update("Harbor").copy(isDeleted = true))
        show()
        assertEquals(setOf("21:41", "Lantern"), textsOf(ScreensaverType.CoverCarousel))

        updates.value += update("New")
        until { shows("New") }
        assertEquals(setOf("21:41", "New", "1 new episode"), textsOf(ScreensaverType.CoverCarousel))
    }

    /** The update goes because it is private, and must not come back as a favorite for a moment. */
    @Test
    fun a_title_that_becomes_private_is_no_favorite_either() = runBlocking {
        updates.value = listOf(update("Lantern"))
        favorites.value = listOf(favorite("Lantern"))
        val private = GlobalContext.get().get<PrivateTitles>()
        val rows = Channel<List<String>>(Channel.UNLIMITED)
        val reading = launch(Dispatchers.Unconfined) {
            ScreensaverItems(GlobalContext.get().get(), private).getAllNotificationsFlow().collect { rows.send(it.map { row -> "${row.notiTitle}:${row.summaryText.isEmpty()}" }) }
        }
        assertEquals(listOf("Lantern:false"), rows.receive())
        lists.put("Secret", "/Lantern", locked = true)
        assertEquals(emptyList<String>(), rows.receive())
        reading.cancel()
    }

    @Test
    fun another_kind_shows_its_own_text_at_once() {
        updates.value = listOf(update("Lantern"))
        history.value = listOf(watched("Lantern"))
        show()
        until { shows("1 new episode") }
        // Both are read now
        settings.value = settings.value.copy(screensaverType = ScreensaverType.HistoryFeed)
        until { shows("Lantern") }
        listOf(ScreensaverType.CoverCarousel to "1 new episode", ScreensaverType.HistoryFeed to "2 hours ago").forEach { (kind, line) ->
            settings.value = settings.value.copy(screensaverType = kind)
            compose.passTime(500)
            assertTrue("${texts()}", shows(line))
        }
    }

    @Test
    fun two_covers_at_a_time() {
        updates.value = List(100) { update("Title $it").copy(createdAt = -it.toLong()) }
        show()
        until { covers.isNotEmpty() }
        val size = compose.onNode(hasTestTag(COVER)).getUnclippedBoundsInRoot()
        assertTrue("${size.width} ${size.height}", size.height in 300.dp..484.dp && size.width in 200.dp..330.dp)
        assertEquals(listOf("Title 0.jpg"), covers)
        repeat(300) { compose.mainClock.advanceTimeBy(1_000) }
        assertEquals(2, mostCovers)
        // Each is loaded once, before it shows
        assertEquals(loads.distinct(), loads)
        assertTrue("${loads.size}", loads.size in 15..17)
    }

    @Test
    fun a_cover_that_fails_is_tried_once() {
        brokenCovers = setOf("Harbor.jpg")
        updates.value = listOf(update("Lantern"), update("Harbor").copy(createdAt = -1), update("Plain", image = "").copy(createdAt = -2))
        show()
        val titles = buildSet {
            repeat(200) {
                addAll(texts())
                compose.mainClock.advanceTimeBy(1_000)
            }
        }
        assertTrue("$titles", titles.containsAll(listOf("Lantern", "Harbor", "Plain")))
        assertEquals(1, loads.count { it == "Harbor.jpg" })

        // The network can be back after an hour
        brokenCovers = emptySet()
        repeat(3_700) { compose.mainClock.advanceTimeBy(1_000) }
        assertTrue(loads.count { it == "Harbor.jpg" } > 1)
        assertFalse("" in loads)
    }

    /** With the app's own image loader. */
    @Test
    fun a_cover_that_cannot_be_loaded() {
        var failures = 0
        compose.setContent { ScreensaverCover("no address", Modifier) { failures++ } }
        until { failures > 0 }
        assertEquals(1, failures)
    }

    /** The app's own image loader, with a picture that needs no network. */
    @Test
    fun a_cover_of_the_image_loader_ends_too() {
        val png = ByteArrayOutputStream().also {
            Bitmap.createBitmap(20, 30, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.WHITE) }.compress(Bitmap.CompressFormat.PNG, 100, it)
        }.toByteArray()
        val fetches = AtomicInteger()
        Glide.get(compose.activity).registry.prepend(GlideUrl::class.java, InputStream::class.java, object : ModelLoaderFactory<GlideUrl, InputStream> {
            override fun teardown() = Unit
            override fun build(multiFactory: MultiModelLoaderFactory) = object : ModelLoader<GlideUrl, InputStream> {
                override fun handles(model: GlideUrl) = true
                override fun buildLoadData(model: GlideUrl, width: Int, height: Int, options: Options) =
                    ModelLoader.LoadData(model, object : DataFetcher<InputStream> {
                        override fun getDataClass() = InputStream::class.java
                        override fun getDataSource() = DataSource.REMOTE
                        override fun cleanup() = Unit
                        override fun cancel() = Unit
                        override fun loadData(priority: Priority, callback: DataFetcher.DataCallback<in InputStream>) {
                            fetches.incrementAndGet()
                            callback.onDataReady(png.inputStream())
                        }
                    })
            }
        })
        try {
            updates.value = List(3) { update("Title $it", image = "https://hoshi.example/$it.png").copy(createdAt = -it.toLong()) }
            compose.setContent { TvScreensaver(moves = true) }
            until { shows("Title 0") && fetches.get() == 1 }
            // Near the right edge of the white cover
            until { compose.onNode(isRoot()).captureToImage().toPixelMap().let { it[it.width * 11 / 12, it.height / 2].red } > .55f }
            compose.runOnUiThread { compose.activity.setContentView(View(compose.activity)) }
            compose.passTime(60_000)
            assertEquals(1, fetches.get())
        } finally {
            Glide.tearDown()
        }
    }

    @Test
    fun the_clock_follows_the_tv() {
        val zone = TimeZone.getDefault()
        try {
            now = at(23, 59) + 59_000
            show()
            assertEquals(listOf("23:59"), texts())
            now += 1_000
            compose.passTime(1_100)
            assertEquals(listOf("00:00"), texts())

            TimeZone.setDefault(TimeZone.getTimeZone(ZoneId.ofOffset("UTC", ZoneOffset.ofTotalSeconds(zone.getOffset(now) / 1_000 + 7_200))))
            compose.passTime(1_100)
            assertEquals(listOf("02:00"), texts())

            android.provider.Settings.System.putString(compose.activity.contentResolver, TIME_12_24, "12")
            compose.passTime(1_100)
            assertTrue("${texts()}", Regex("2:00\\sAM", RegexOption.IGNORE_CASE).matches(texts().single().replace('\u202F', ' ')))
        } finally {
            TimeZone.setDefault(zone)
        }
    }

    /** As Android does it, which gives the service the window of an activity of its own. */
    private fun startService(): TvScreensaverService {
        val service = Robolectric.buildService(TvScreensaverService::class.java).create().get()
        ReflectionHelpers.setField(DreamService::class.java, service, "mWindow", compose.activity.window)
        compose.activity.window.callback = service
        service.onAttachedToWindow()
        return service
    }

    private fun TvScreensaverService.end() {
        compose.activity.window.setContentView(View(compose.activity))
        onDetachedFromWindow()
        onDestroy()
    }

    private fun isShown() = findView(compose.activity.window.decorView) != null
    private fun findView(view: View): ComposeView? = when (view) {
        is ComposeView -> view
        is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { findView(view.getChildAt(it)) }
        else -> null
    }

    @Test
    fun any_key_ends_it() {
        val keys = listOf(
            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,
        )
        keys.forEach { key ->
            var service: TvScreensaverService? = null
            compose.runOnUiThread {
                service = startService()
                assertFalse(shadowOf(service).isStoppedBySelf)
                // Taken, so that it doesn't get to the app
                assertTrue("$key", compose.activity.window.decorView.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key)))
                assertTrue("$key", shadowOf(service).isStoppedBySelf)
                service.end()
            }
        }
        assertFalse(compose.activity.isFinishing)
        assertEquals(null, shadowOf(compose.activity).nextStartedActivity)
    }

    @Test
    fun stops_working_when_it_stops() {
        val stores = listOf(settings, updates, incognito, lists.all)
        updates.value = listOf(update("Lantern", image = ""))
        // Twice in one process
        repeat(2) {
            lateinit var service: TvScreensaverService
            compose.runOnUiThread { service = startService() }
            until { shows("Lantern") }
            assertTrue(stores.all { it.subscriptionCount.value > 0 })
            compose.runOnUiThread { service.end() }
            assertFalse(isShown())
            until { stores.all { it.subscriptionCount.value == 0 } }
        }
    }

    @Test
    fun nothing_runs_after_the_end() {
        updates.value = listOf(update("Lantern"))
        show()
        until { shows("Lantern") }
        clockReads = 0
        compose.passTime(5_000)
        assertTrue(clockReads in 4..7)
        compose.runOnUiThread { compose.activity.setContentView(View(compose.activity)) }
        clockReads = 0
        compose.passTime(60_000)
        assertEquals(0, clockReads)
        assertEquals(emptyList<String>(), covers)
    }

    @Test
    fun the_tv_offers_only_its_own() {
        val services = compose.activity.packageManager.queryIntentServices(Intent(DreamService.SERVICE_INTERFACE), 0).map { it.serviceInfo }
        assertEquals(listOf(TvScreensaverService::class.java.name), services.map { it.name })
        assertEquals("android.permission.BIND_DREAM_SERVICE", services.single().permission)
        assertTrue(services.single().exported)
    }
}
