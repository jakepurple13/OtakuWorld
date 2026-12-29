package com.programmersbox.animeworldtv.link

import android.app.Application
import android.content.Context
import android.media.AudioManager
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.TrackGroup
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import com.programmersbox.anime.shared.StorageHolder
import com.programmersbox.anime.shared.VideoScreen
import com.programmersbox.anime.shared.downloads.DownloadQueueSource
import com.programmersbox.anime.shared.episodeload.EpisodeLoadStep
import com.programmersbox.anime.shared.link.Control
import com.programmersbox.anime.shared.link.LinkAction
import com.programmersbox.anime.shared.link.LinkMessage
import com.programmersbox.anime.shared.link.LinkPlayRequest
import com.programmersbox.anime.shared.link.LinkStatus
import com.programmersbox.anime.shared.link.LinkedTvs
import com.programmersbox.anime.shared.link.OpenTv
import com.programmersbox.anime.shared.link.Play
import com.programmersbox.anime.shared.link.PlayFailed
import com.programmersbox.anime.shared.link.PlayerState
import com.programmersbox.anime.shared.link.SetupEnd
import com.programmersbox.anime.shared.link.TvFinder
import com.programmersbox.anime.shared.link.TvLink
import com.programmersbox.anime.shared.subtitles.InMemorySubtitleSettingsRepository
import com.programmersbox.anime.shared.videoplayer.streamPositions
import com.programmersbox.animeworldtv.GenericAnimeTv
import com.programmersbox.animeworldtv.details.StartEpisode
import com.programmersbox.animeworldtv.downloads.EpisodeFiles
import com.programmersbox.animeworldtv.home.TvHome
import com.programmersbox.animeworldtv.passTime
import com.programmersbox.animeworldtv.player.PlayerScreen
import com.programmersbox.animeworldtv.player.TestPlayer
import com.programmersbox.animeworldtv.player.TestPreferences
import com.programmersbox.animeworldtv.player.TvPlayerViewModel
import com.programmersbox.animeworldtv.player.WatchLog
import com.programmersbox.animeworldtv.player.idleReadMarker
import com.programmersbox.animeworldtv.player.testContinueWatchingLog
import com.programmersbox.animeworldtv.player.testFavorites
import com.programmersbox.animeworldtv.player.testUpscaling
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.animeworldtv.runUntil
import com.programmersbox.animeworldtv.shell.FullScreenMetadata
import com.programmersbox.animeworldtv.shell.TvShell
import com.programmersbox.animeworldtv.titles.TitleActions
import com.programmersbox.animeworldtv.titles.TitleCard
import com.programmersbox.animeworldtv.titles.TitleOpener
import com.programmersbox.animeworldtv.titles.rememberTitleActions
import com.programmersbox.animeworldtv.ui.RestoreFocus
import com.programmersbox.animeworldtv.ui.TvButton
import com.programmersbox.animeworldtv.ui.TvPanel
import com.programmersbox.animeworldtv.ui.TvPanelItem
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.TvTheme
import com.programmersbox.animeworldtv.ui.focusMemory
import com.programmersbox.animeworldtv.ui.rememberTvFocusMemory
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.otakuDataStore
import com.programmersbox.favoritesdatabase.ContinueWatching
import com.programmersbox.favoritesdatabase.HeatMapDao
import com.programmersbox.favoritesdatabase.HistoryDao
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.KmpStorage
import com.programmersbox.kmpmodels.KmpSubtitle
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.BuildType
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.utils.AppConfig
import com.programmersbox.kmpuiviews.utils.LocalNav3Actions
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** Two phones that are linked for real, and the TV's shell with its player. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class PlayFromPhoneTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    /** While set, the source answers only once this is open. Nothing can cancel that. */
    @Volatile
    private var infoGate: CountDownLatch? = null

    @Volatile
    private var streamGate: CountDownLatch? = null

    /** Each offers every episode. The one without a name says nothing about itself. */
    @Volatile
    private var servers = listOf<String?>(null)
    private val gates = CopyOnWriteArrayList<CountDownLatch>()

    /** How often the source was asked for a show. */
    private val lookups = CopyOnWriteArrayList<String>()

    private val hoshi = object : KmpApiService {
        override val baseUrl = "https://hoshi.example"
        override val serviceName = "hoshi"
        override suspend fun itemInfo(model: KmpItemModel): KmpInfoModel {
            lookups += model.url
            infoGate?.await()
            return showOf(model.title)
        }

        override suspend fun chapterInfo(chapterModel: KmpChapterModel): List<KmpStorage> {
            streamGate?.await()
            return servers.map { KmpStorage(link = "https://cdn.example/${chapterModel.name}.mp4", server = it) }
        }
    }

    private fun showOf(title: String): KmpInfoModel {
        val episodes = (3 downTo 1).map { KmpChapterModel("Part $it", "$SHOW/$it", "", "", hoshi) }
        return KmpInfoModel(title, "", SHOW, "", episodes, emptyList(), emptyList(), hoshi)
    }

    private fun gate() = CountDownLatch(1).also { gates += it }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mainScope = MainScope()
    private val actions = Navigation3Actions(TvHome)
    private val holder = StorageHolder()
    private val notifier = DefaultInAppNotifier(scope)
    private val koin = koinApplication { modules(module { single<InAppNotifier> { notifier }; single { DataStoreHandling() }; single { StartEpisode() }; single { tv } }) }
    private val sources = SourceRepository()

    /** What was written to the history and the heat map. */
    private val history = CopyOnWriteArrayList<String>()
    private val continuing = CopyOnWriteArrayList<ContinueWatching>()
    private val players = mutableListOf<TestPlayer>()
    private var playedOver = false
    private val viewModels = mutableListOf<TvPlayerViewModel>()

    private val subtitleGroup = TrackGroup(Format.Builder().setSampleMimeType(MimeTypes.TEXT_VTT).setLabel("English").build())

    private lateinit var context: Context
    private lateinit var tv: GenericAnimeTv
    private lateinit var remote: PlayerRemote
    private val server = LinkServer(LinkedPhones(TestPreferences().let { store -> { store } }), "Living room")
    private val pixel = Phone("Pixel")
    private val galaxy = Phone("Galaxy")

    private inner class Phone(name: String) {
        val received = CopyOnWriteArrayList<LinkMessage>()
        private val none = object : TvFinder { override val open = MutableStateFlow(emptyList<OpenTv>()) }
        private val tvs = LinkedTvs(TestPreferences().let { store -> { store } })
        private val link = TvLink(tvs, none, scope, { name }, localAddress = { it })

        fun connect() {
            scope.launch(start = CoroutineStart.UNDISPATCHED) { link.messages.collect { received += it } }
            runBlocking(Dispatchers.Default) {
                withTimeout(30.seconds) {
                    link.setForeground(true)
                    link.pair(server.invite()!!).getOrThrow()
                    // The connection that linked it ends, and its login follows. The TV has that one once it hears something from it
                    link.status.first { it is LinkStatus.Connected }
                    val heard = async(start = CoroutineStart.UNDISPATCHED) { server.messages.first { it.phoneId == tvs.phoneId() } }
                    send(SetupEnd)
                    heard.await()
                }
            }
        }

        fun send(message: LinkMessage) = runBlocking(Dispatchers.Default) { assertTrue(link.send(message)) }
        fun play(request: LinkPlayRequest) = send(Play(request))
        fun control(action: LinkAction) = send(Control(action))
        val states get() = received.filterIsInstance<PlayerState>().map { it.state }
        val failures get() = received.filterIsInstance<PlayFailed>().map { it.message }
    }

    private inline fun <reified T> recording() =
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(T::class.java)) { _, method, _ -> history.add(method.name).let { } } as T

    @Before
    fun setUp() {
        otakuDataStore = TestPreferences()
        context = compose.activity.applicationContext
        sources.setSources(listOf(KmpSourceInformation(hoshi, "Hoshi", null, "com.hoshi")))
        tv = GenericAnimeTv(
            context = context,
            storageHolder = holder,
            watchLog = WatchLog(recording<HistoryDao>(), recording<HeatMapDao>(), testFavorites(context), DataStoreHandling()),
            episodeFiles = EpisodeFiles(context) { flowOf(emptyList()) },
            downloadQueue = DownloadQueueSource(context),
            dataStoreHandling = DataStoreHandling(),
            notifier = notifier,
            appConfig = AppConfig("AnimeWorld", BuildType.NoFirebase, isDebug = true),
        )
    }

    @After
    fun tearDown() {
        gates.forEach(CountDownLatch::countDown)
        scope.cancel()
        mainScope.cancel()
        server.stop()
    }

    /** What Home does with its cards, and whose sources have not loaded yet. */
    private val lateSources = SourceRepository()
    private lateinit var opener: TitleOpener
    private lateinit var titles: TitleActions
    private var isShown by mutableStateOf(true)

    private val pages = entryProvider<NavKey> {
        entry<TvHome> {
            titles = rememberTitleActions(opener)
            val memory = rememberTvFocusMemory()
            // As on the real pages, where a panel is closed once the user comes back
            var panelOpen by remember { mutableStateOf(false) }
            Row(Modifier.padding(start = TvSizes.ContentStart, top = 60.dp)) {
                TvButton("Options", onClick = { panelOpen = true }, modifier = Modifier.focusMemory(memory, "options"))
                TvButton(
                    "Watch",
                    onClick = {
                        val show = showOf("Tea House")
                        scope.launch(Dispatchers.IO) { tv.chapterOnClick(show.chapters.last(), show.chapters, show, actions, null) }
                    },
                    modifier = Modifier.focusMemory(memory, "watch"),
                )
            }
            RestoreFocus(memory, listOf("options", "watch"), "options")
            TvPanel(panelOpen, "Options", null, listOf(TvPanelItem("row", "Row") {}), onDismiss = { panelOpen = false })
        }
        entry<PairPhone> {
            val memory = rememberTvFocusMemory()
            TvButton("Use remote instead", onClick = {}, modifier = Modifier.focusMemory(memory, "remote"))
            RestoreFocus(memory, listOf("remote"), "remote")
        }
        entry<VideoScreen>(metadata = FullScreenMetadata) { key ->
            val viewModel = viewModel {
                TvPlayerViewModel(
                    key, context, holder, InMemorySubtitleSettingsRepository(), idleReadMarker(context), testFavorites(context),
                    testContinueWatchingLog(context, continuing::add), remote, testUpscaling(),
                ) {
                    // Two at once would be heard over each other
                    playedOver = playedOver || players.any { it.isPlaying }
                    TestPlayer(groups = listOf(subtitleGroup)).also { players += it }.asExoPlayer()
                }.also { viewModels += it }
            }
            PlayerScreen(key, viewModel, tv.episodeLoader, loadEpisode = { episode, show, fromSameServer ->
                if (fromSameServer) tv.playFromSameServer(episode, show, actions) else tv.chapterOnClick(episode, show.chapters, show, actions, null)
            })
        }
    }

    private fun start(patience: Duration = 5.seconds, sources: SourceRepository = this.sources) {
        compose.runOnUiThread {
            opener = TitleOpener(lateSources, testFavorites(context), mainScope)
            remote = PlayerRemote(context)
            PhonePlayback(server, remote, PlayFromPhone(sources, tv, remote, patience), actions).follow(compose.activity.lifecycle)
        }
        server.start("127.0.0.1")
        pixel.connect()
        galaxy.connect()
        compose.setContent {
            KoinIsolatedContext(koin) {
                CompositionLocalProvider(LocalNavActions provides actions, LocalNav3Actions provides actions) {
                    TvTheme { if (isShown) TvShell(actions, tv.episodeLoader, pages) }
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Options").assertIsFocused()
    }

    private fun request(episode: Int = 1) = LinkPlayRequest(
        showTitle = "Lantern Road",
        episodeName = "Part $episode",
        posterUrl = "https://hoshi.example/cover.jpg",
        url = "https://phone.example/$episode.mp4",
        mimeType = "video/mp4",
        headers = mapOf("X-Key" to "7"),
        subtitles = emptyList(),
        selectedSubtitle = null,
        startPositionMs = 90_000,
        itemUrl = SHOW,
        episodeUrl = "$SHOW/$episode",
        source = "hoshi",
    )

    private val playing get() = actions.backStack.last() as? VideoScreen
    private fun waitFor(matcher: SemanticsMatcher) = compose.runUntil { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }

    /** Waits until the player for [url] has focus and answers keys. */
    private fun waitForPlayer(url: String) {
        compose.runUntil { playing?.showPath == url }
        waitFor(isFocused() and hasContentDescription("Pause"))
        compose.runUntil { !tv.episodeLoader.isBusy || gates.any { it.count > 0 } }
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
    }

    private fun play(episode: Int = 1, request: LinkPlayRequest = request(episode)) {
        pixel.play(request)
        waitForPlayer(request.url)
    }

    private fun leavePlayer() {
        // The first one hides the bars
        compose.pressBack()
        compose.pressBack()
        compose.runUntil { playing == null }
    }

    /** Waits until the TV has done everything that [galaxy] sent before this. */
    private fun waitForControls() {
        val audio = context.getSystemService(AudioManager::class.java)
        val other = if (audio.getStreamVolume(AudioManager.STREAM_MUSIC) == 0) 1f else 0f
        galaxy.send(Control(LinkAction.SetVolume, volume = other))
        waitWithoutFrames { (audio.getStreamVolume(AudioManager.STREAM_MUSIC) == 0) == (other == 0f) }
    }

    /** While the clock stands still nothing is composed, so a page that opens has no player yet. */
    private fun waitWithoutFrames(condition: () -> Boolean) {
        val end = System.nanoTime() + 10_000_000_000
        while (!condition()) {
            check(System.nanoTime() < end) { "Timed out" }
            Thread.sleep(1)
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private fun saved(episode: Int = 1) = context.streamPositions().getLong("$SHOW/$episode", -1)

    @Test
    fun plays_with_everything() {
        start()
        val subtitles = listOf(
            KmpSubtitle("https://cdn.example/en.vtt", "English", mapOf("X-Sub" to "1")),
            KmpSubtitle("https://cdn.example/es.vtt", "Spanish"),
        )
        play(request = request().copy(subtitles = subtitles, selectedSubtitle = 1))

        val session = viewModels.single().session
        assertEquals("7", session.requestHeaders["X-Key"])
        assertEquals(subtitles, session.subtitles)
        assertEquals(1, session.defaultSubtitle)
        assertFalse(C.TRACK_TYPE_TEXT in players.single().trackSelectionParameters.disabledTrackTypes)
        assertEquals(listOf(90_000L), players.single().seeks)
        val item = players.single().source!!.mediaItem.localConfiguration!!
        assertEquals("https://phone.example/1.mp4" to "video/mp4", item.uri.toString() to item.mimeType)
        assertEquals(listOf(0, C.SELECTION_FLAG_DEFAULT), item.subtitleConfigurations.map { it.selectionFlags })
        compose.onNodeWithText("Lantern Road").assertExists()
        compose.onNodeWithText("Part 1").assertExists()
    }

    @Test
    fun only_uses_what_is_safe() {
        start()
        val asked = request().copy(
            url = "http://192.168.1.7:4000/f/token",
            showTitle = "Lantern\nRoad" + "!".repeat(5_000),
            posterUrl = "file:///data/cover.jpg",
            headers = mapOf("X-Key" to "7", "X-Bad" to "1\r\nX-Other: 2", "X Bad" to "1", "" to "1", "X-Letter" to "é"),
            subtitles = listOf("file:///data/a.vtt", "content://a/b.vtt", "https://cdn.example/en.vtt")
                .map { KmpSubtitle(it, "English", mapOf("X-Bad" to "\n", "X-Sub" to "1")) },
            selectedSubtitle = 2,
            startPositionMs = Long.MAX_VALUE,
        )
        play(request = asked)

        val viewModel = viewModels.single()
        assertEquals(setOf("X-Key"), viewModel.session.requestHeaders.keys.filter { it.startsWith("X", ignoreCase = true) }.toSet())
        assertEquals(listOf(KmpSubtitle("https://cdn.example/en.vtt", "English", mapOf("X-Sub" to "1"))), viewModel.session.subtitles)
        assertEquals(0, viewModel.session.defaultSubtitle)
        assertNull(viewModel.posterUrl)
        assertEquals("LanternRoad" + "!".repeat(189), viewModel.showTitle)
        assertEquals(0L, players.single().positionMs)
    }

    @Test
    fun other_links_are_refused() {
        start()
        val links = listOf("file:///data/data/a.db", "content://media/1", "intent://a#Intent;end", "/sdcard/1.mp4", "https://", "")
        links.forEachIndexed { index, link ->
            pixel.play(request().copy(url = link))
            compose.runUntil { pixel.failures.size == index + 1 }
        }
        assertEquals(listOf<NavKey>(TvHome), actions.backStack.toList())
        assertEquals(emptyList<String>(), galaxy.failures)
        assertEquals(setOf("The TV can't open this link"), pixel.failures.toSet())
    }

    @Test
    fun finds_the_show() {
        start()
        play()

        assertEquals(SHOW to "$SHOW/1", viewModels.single().nowPlaying?.let { it.show.url to it.episode.url })
        compose.runUntil { "upsertHeatMap" in history }
        assertTrue("insertRecentlyViewed" in history)

        // The one that is already open doesn't count again
        play(request = request().copy(url = "https://phone.example/again.mp4"))
        compose.press(Key.MediaNext)
        waitForPlayer("https://cdn.example/Part 2.mp4")
        compose.runUntil { history.count { it == "upsertHeatMap" } == 2 }
        assertEquals(2, actions.backStack.size)
    }

    @Test
    fun without_the_source() {
        start()
        play(request = request().copy(source = "kitsune"))

        assertNull(viewModels.single().nowPlaying)
        compose.onNodeWithText("Lantern Road").assertExists()
        compose.onNodeWithContentDescription("Next episode").assertDoesNotExist()
        players.single().positionMs = 120_000
        leavePlayer()
        assertEquals(120_000L, saved())
        assertEquals(emptyList<String>(), history)
    }

    @Test
    fun a_slow_source_doesnt_hold_it_up() {
        infoGate = gate()
        start(patience = 50.milliseconds)
        play()

        assertEquals(listOf(SHOW), lookups)
        assertNull(viewModels.single().nowPlaying)
        compose.onNodeWithContentDescription("Next episode").assertDoesNotExist()
    }

    @Test
    fun sources_that_dont_load_dont_hold_it_up() {
        start(patience = 50.milliseconds, sources = SourceRepository())
        play()
        assertNull(viewModels.single().nowPlaying)
    }

    @Test
    fun a_newer_request_wins_and_stop_ends_one_that_waits() {
        start()
        val first = gate().also { infoGate = it }
        pixel.play(request(1))
        compose.runUntil { lookups.size == 1 }
        infoGate = null
        galaxy.play(request(2))
        waitForPlayer("https://phone.example/2.mp4")

        val second = gate().also { infoGate = it }
        pixel.play(request(3))
        compose.runUntil { lookups.size == 3 }
        galaxy.control(LinkAction.Stop)
        compose.runUntil { playing == null }
        infoGate = null
        first.countDown()
        second.countDown()
        pixel.play(request(1))
        waitForPlayer("https://phone.example/1.mp4")

        // One for each episode that opened
        assertEquals(listOf("Part 2", "Part 1"), viewModels.map { it.episodeName })
    }

    @Test
    fun replaces_what_plays() {
        start()
        play(1)
        players[0].positionMs = 200_000
        play(2)
        compose.runUntil { "release" in players[0].calls }

        assertFalse(playedOver)
        assertEquals(200_000L, saved(1))
        assertEquals(1, players[0].calls.count { it == "release" })
        assertEquals(2, actions.backStack.size)
        assertTrue(players[1].isPlaying)
        // The phone never hears that nothing plays
        val states = pixel.states.dropWhile { it == null }
        assertFalse(null in states)
        leavePlayer()
        compose.onNodeWithText("Options").assertIsFocused()
    }

    @Test
    fun opens_over_any_page() {
        start()
        compose.press(Key.DirectionCenter)
        waitFor(isFocused() and hasText("Row"))
        play(1)
        compose.press(Key.DirectionCenter)
        assertFalse(players[0].isPlaying)
        leavePlayer()
        assertEquals(listOf<NavKey>(TvHome), actions.backStack.toList())
        waitFor(isFocused() and hasText("Options"))

        // The source of this load holds its thread, so the loader is busy all the time
        val answer = gate().also { streamGate = it }
        compose.press(Key.DirectionRight)
        compose.press(Key.DirectionCenter)
        waitFor(isFocused() and hasText("Cancel"))
        compose.runUntil { tv.episodeLoader.state?.step == EpisodeLoadStep.FetchingSources }
        play(2)
        compose.onNodeWithText("Cancel").assertDoesNotExist()
        assertTrue(tv.episodeLoader.isBusy)
        answer.countDown()
        compose.runUntil { !tv.episodeLoader.isBusy }
        assertEquals("https://phone.example/2.mp4", playing?.showPath)
        leavePlayer()
        assertEquals(listOf<NavKey>(TvHome), actions.backStack.toList())
        waitFor(isFocused() and hasText("Watch"))
    }

    @Test
    fun opens_over_the_menu_and_the_pairing_page() {
        start()
        compose.press(Key.DirectionLeft)
        waitFor(isFocused() and hasText("Home"))
        play()
        leavePlayer()
        waitFor(isFocused() and hasText("Options"))

        compose.runOnUiThread { actions.navigate(PairPhone) }
        waitFor(isFocused() and hasText("Use remote instead"))
        play(2)
        leavePlayer()
        assertEquals(listOf(TvHome, PairPhone), actions.backStack.toList())
        waitFor(isFocused() and hasText("Use remote instead"))
    }

    @Test
    fun opens_over_a_panel_of_the_player() {
        start()
        play(1)
        compose.press(Key.DirectionRight, times = 5)
        compose.press(Key.DirectionCenter)
        waitFor(isFocused() and hasText("Picture size"))
        play(2)
        compose.press(Key.DirectionCenter)
        assertFalse(players[1].isPlaying)
        assertEquals(2, actions.backStack.size)
    }

    @Test
    fun a_dead_link_says_so() {
        start()
        play()
        compose.runOnUiThread { players.single().fail("no route to host") }
        compose.runUntil { playing == null && pixel.failures.isNotEmpty() && pixel.states.last() == null }

        assertEquals(listOf("no route to host"), pixel.failures)
        assertEquals(emptyList<String>(), galaxy.failures)
        assertEquals(listOf("Playback failed" to "no route to host"), notifier.banners.value.map { it.title to it.subtitle })
        compose.onNodeWithText("Options").assertIsFocused()
    }

    @Test
    fun what_follows_still_belongs_to_the_request() {
        start()
        play(request = request().copy(id = "from-pixel"))
        compose.runUntil { galaxy.states.last()?.episodeName == "Part 1" }
        compose.press(Key.MediaNext)
        waitForPlayer("https://cdn.example/Part 2.mp4")
        compose.runUntil { pixel.states.last()?.episodeName == "Part 2" }

        // Never a moment without a player, which would end the phone's session
        val told = pixel.states.dropWhile { it == null }
        assertEquals(setOf("from-pixel"), told.map { it?.requestId }.toSet())
        told.filter { it?.episodeName != null }.forEach { assertEquals(it!!.episodeName == "Part 2", it.isNext) }
        compose.runOnUiThread { players.last().fail("no route to host") }
        compose.runUntil { pixel.received.any { it is PlayFailed } }
        assertEquals("from-pixel", pixel.received.filterIsInstance<PlayFailed>().single().requestId)
    }

    @Test
    fun another_server_is_the_same_episode() {
        start()
        play(request = request().copy(id = "from-pixel"))
        val show = showOf("Lantern Road")
        scope.launch(Dispatchers.IO) { tv.chapterOnClick(show.chapters.last(), show.chapters, show, actions, null) }
        waitForPlayer("https://cdn.example/Part 1.mp4")
        compose.runUntil { pixel.states.last()?.let { it.episodeName == "Part 1" && it.requestId == "from-pixel" && !it.isNext } == true }
        assertEquals(2, viewModels.size)
    }

    @Test
    fun an_episode_from_a_page_belongs_to_nobody() {
        start()
        play(request = request().copy(id = "from-pixel"))
        leavePlayer()
        compose.runUntil { pixel.states.last() == null }
        compose.press(Key.DirectionRight)
        compose.press(Key.DirectionCenter)
        waitForPlayer("https://cdn.example/Part 1.mp4")
        compose.runUntil { pixel.states.last()?.episodeName == "Part 1" }
        assertNull(pixel.states.last()!!.requestId)
    }

    // It is sent back in every state
    @Test
    fun an_endless_id_is_dropped() {
        start()
        play(request = request().copy(id = "a".repeat(100_000)))
        compose.runUntil { pixel.states.last()?.episodeName == "Part 1" }
        assertNull(pixel.states.last()!!.requestId)
    }

    @Test
    fun every_control_works() {
        start()
        compose.runUntil { pixel.states.isNotEmpty() && galaxy.states.isNotEmpty() }
        assertNull(galaxy.states.last())
        play()
        compose.runUntil { listOf(pixel, galaxy).all { it.states.last()?.episodeName == "Part 1" && it.states.last()!!.playing } }

        galaxy.control(LinkAction.TogglePlay)
        compose.runUntil { pixel.states.last()?.playing == false }
        assertFalse(players.single().isPlaying)
        galaxy.send(Control(LinkAction.SeekTo, positionMs = Long.MAX_VALUE))
        compose.runUntil { pixel.states.last()?.positionMs == 600_000L }
        galaxy.send(Control(LinkAction.SeekTo, positionMs = -1))
        compose.runUntil { pixel.states.last()?.positionMs == 0L }
        galaxy.send(Control(LinkAction.SelectTrack, trackId = 0))
        compose.runUntil { pixel.states.last()?.activeTrackId == 0L }
        galaxy.send(Control(LinkAction.SelectTrack, trackId = null))
        compose.runUntil { pixel.states.last()!!.activeTrackId == null }
        galaxy.send(Control(LinkAction.SetVolume, volume = 0f))
        compose.runUntil { pixel.states.last()?.volume == 0f }
        galaxy.send(Control(LinkAction.SetVolume, volume = 1f))
        compose.runUntil { pixel.states.last()?.volume == 1f }
        players.single().positionMs = 200_000
        galaxy.control(LinkAction.Stop)
        compose.runUntil { playing == null && pixel.states.last() == null }
        assertEquals(200_000L, saved())
        compose.onNodeWithText("Options").assertIsFocused()

        // Nothing plays anymore. From the same phone, or it could arrive after the episode and cancel that
        pixel.control(LinkAction.Stop)
        play(2)
        assertEquals(2, actions.backStack.size)
    }

    @Test
    fun stop_while_the_next_episode_loads() {
        start()
        play()
        val answer = gate().also { streamGate = it }
        compose.press(Key.MediaNext)
        waitFor(isFocused() and hasText("Cancel"))
        pixel.control(LinkAction.Stop)
        compose.runUntil { playing == null }
        answer.countDown()
        compose.runUntil { !tv.episodeLoader.isBusy }

        assertEquals(listOf<NavKey>(TvHome), actions.backStack.toList())
        waitFor(isFocused() and hasText("Options"))
    }

    @Test
    fun incognito_leaves_no_trace() {
        start()
        play(request = request().copy(incognito = true))
        assertEquals(90_000L, players.single().positionMs)
        listOf(90_000L, 120_000L, 560_000L).forEach {
            players.single().positionMs = it
            compose.mainClock.advanceTimeBy(600)
            compose.waitForIdle()
        }
        // The episodes after it too
        compose.press(Key.MediaNext)
        waitForPlayer("https://cdn.example/Part 2.mp4")
        players.last().positionMs = 200_000
        leavePlayer()
        compose.runUntil { pixel.states.last() == null }

        assertEquals(-1L to -1L, saved(1) to saved(2))
        val told = (pixel.states + galaxy.states).filterNotNull()
        assertTrue(told.isNotEmpty())
        told.forEach { assertEquals(listOf(null, null, null), listOf(it.showTitle, it.episodeName, it.posterUrl)) }

        // What comes next is written after what they would have written
        play(3)
        compose.runUntil { "upsertHeatMap" in history }
        assertEquals(1, history.count { it == "insertRecentlyViewed" })
        assertEquals(emptyList<ContinueWatching>(), continuing)
    }

    // Such as when the activity goes while a download keeps the process
    @Test
    fun a_page_that_is_built_again_still_plays_what_the_phone_sent() {
        start()
        play(request = request().copy(incognito = true))
        players.single().positionMs = 200_000
        compose.runOnUiThread { isShown = false }
        compose.waitForIdle()
        compose.runOnUiThread { compose.activity.viewModelStore.clear() }
        compose.runUntil { "release" in players[0].calls }
        compose.runOnUiThread { isShown = true }
        waitForPlayer("https://phone.example/1.mp4")
        compose.runUntil { viewModels.size == 2 && players.size == 2 }

        assertEquals("7", viewModels[1].session.requestHeaders["X-Key"])
        assertEquals(200_000L, players[1].positionMs)
        compose.onNodeWithText("Lantern Road").assertExists()
        listOf(202_000L, 215_000L, 560_000L).forEach {
            players[1].positionMs = it
            compose.mainClock.advanceTimeBy(600)
            compose.waitForIdle()
        }
        compose.runUntil { pixel.states.last()?.positionMs == 560_000L }
        leavePlayer()
        compose.runUntil { pixel.states.last() == null }
        assertEquals(-1L, saved())
        (pixel.states + galaxy.states).filterNotNull().forEach { assertNull(it.showTitle ?: it.episodeName) }

        play(3)
        compose.runUntil { "upsertHeatMap" in history }
        assertEquals(emptyList<ContinueWatching>(), continuing)
    }

    @Test
    fun only_stop_and_volume_work_while_the_next_episode_loads() {
        start()
        play()
        streamGate = gate()
        compose.press(Key.MediaNext)
        waitFor(isFocused() and hasText("Cancel"))
        compose.runUntil { tv.episodeLoader.state?.step == EpisodeLoadStep.FetchingSources }
        galaxy.control(LinkAction.TogglePlay)
        galaxy.send(Control(LinkAction.SeekTo, positionMs = 300_000))
        galaxy.send(Control(LinkAction.SelectTrack, trackId = 0))
        waitForControls()
        compose.waitForIdle()
        assertFalse(players.single().isPlaying)
        assertEquals(1, players.single().calls.count { it == "prepare" })
        assertEquals(listOf(90_000L), players.single().seeks)

        // The source still holds its thread, but the page is back
        compose.pressBack()
        compose.runUntil { compose.onAllNodes(hasText("Cancel")).fetchSemanticsNodes().isEmpty() }
        galaxy.control(LinkAction.TogglePlay)
        compose.runUntil { players.single().isPlaying }

        // Again, because this time a load was cancelled before
        gates.forEach(CountDownLatch::countDown)
        compose.runUntil { !tv.episodeLoader.isBusy }
        streamGate = gate()
        compose.press(Key.MediaNext)
        compose.runUntil { tv.episodeLoader.state?.step == EpisodeLoadStep.FetchingSources }
        galaxy.control(LinkAction.TogglePlay)
        waitForControls()
        assertFalse(players.single().isPlaying)

        // Also once the next page is there, but not yet its player
        compose.mainClock.autoAdvance = false
        gates.forEach(CountDownLatch::countDown)
        waitWithoutFrames { playing?.showPath == "https://cdn.example/Part 2.mp4" }
        waitForControls()
        galaxy.control(LinkAction.TogglePlay)
        waitForControls()
        assertEquals(1, viewModels.size)
        assertFalse(players.single().isPlaying)
    }

    @Test
    fun a_page_without_its_player_yet_is_stopped_too() {
        start()
        play(1)
        compose.mainClock.autoAdvance = false
        pixel.play(request(2))
        waitWithoutFrames { playing?.showPath == "https://phone.example/2.mp4" }
        assertEquals(1, viewModels.size)
        galaxy.control(LinkAction.TogglePlay)
        waitForControls()
        assertFalse(players.single().isPlaying)
        galaxy.control(LinkAction.Stop)
        waitForControls()
        compose.mainClock.autoAdvance = true

        compose.runUntil { viewModels.size == 2 && playing == null }
        assertEquals(listOf<NavKey>(TvHome), actions.backStack.toList())
        // Only that one
        play(3)
        assertEquals(2, actions.backStack.size)
    }

    @Test
    fun opens_over_the_card_of_the_next_episode() {
        start()
        play(1)
        players[0].positionMs = 595_000
        // Otherwise the card would count down while the test waits
        compose.mainClock.autoAdvance = false
        compose.passTime(2_000)
        compose.onNodeWithText("Play now").assertIsFocused()
        pixel.play(request(2))
        waitWithoutFrames { playing?.showPath == "https://phone.example/2.mp4" }
        compose.passTime(2_000)
        compose.mainClock.autoAdvance = true
        compose.runUntil { players.size == 2 && "release" in players[0].calls }
        compose.press(Key.DirectionCenter)
        assertFalse(players[1].isPlaying)
        assertEquals(2, actions.backStack.size)
    }

    @Test
    fun nothing_opens_once_the_app_is_left() {
        start(patience = 50.milliseconds)
        infoGate = gate()
        pixel.play(request())
        compose.runUntil { lookups.size == 1 }
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        // Longer than the TV waits for the source
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1))
        assertNull(playing)
        // The server may still be there for a moment
        var arrived = 0
        // On the main thread and after the TV itself, so it has got the message by then
        mainScope.launch { server.messages.collect { arrived++ } }
        shadowOf(Looper.getMainLooper()).idle()
        pixel.play(request().copy(source = null))
        waitWithoutFrames { arrived == 1 }
        assertNull(playing)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        play(2)
        // The number of the page: no other was opened before it
        assertEquals(1, playing?.seedColor)
    }

    @Test
    fun next_asks_for_a_server_and_not_for_that_of_another_show() {
        servers = listOf("Vidwave", "Streamtape")
        start()
        compose.press(Key.DirectionRight)
        compose.press(Key.DirectionCenter)
        compose.runUntil { tv.episodeLoader.state?.step is EpisodeLoadStep.ChooseSource }
        waitFor(isFocused() and hasText("Stream 1", substring = true))
        compose.mainClock.advanceTimeBy(500)
        compose.press(Key.DirectionCenter)
        waitForPlayer("https://cdn.example/Part 1.mp4")
        leavePlayer()

        play()
        compose.press(Key.MediaNext)
        waitFor(isFocused() and hasText("Stream 1", substring = true))
        compose.mainClock.advanceTimeBy(500)
        compose.press(Key.DirectionCenter)
        waitForPlayer("https://cdn.example/Part 2.mp4")
        // From here on the server is known
        compose.press(Key.MediaNext)
        waitForPlayer("https://cdn.example/Part 3.mp4")
    }

    @Test
    fun a_card_that_was_still_loading_stays_behind_the_player() {
        start()
        val card = TitleCard("tea", "Tea House", "", SHOW, "", "hoshi", source = null)
        compose.runOnUiThread { titles.open(card) }
        play(request = request().copy(source = null))
        compose.runOnUiThread { lateSources.setSources(sources.sources.value) }
        compose.runUntil { opener.state == null }
        assertEquals("https://phone.example/1.mp4", playing?.showPath)
        leavePlayer()

        infoGate = gate()
        val saved = ContinueWatching(SHOW, "hoshi", "Tea House", "", "$SHOW/1", "Part 1", 60_000, 600_000, 0)
        compose.runOnUiThread { titles.resume(card.copy(resume = saved)) }
        compose.runUntil { lookups.size == 1 }
        play(request = request(2).copy(source = null))
        gates.forEach(CountDownLatch::countDown)
        compose.runUntil { opener.state == null }
        assertEquals("https://phone.example/2.mp4", playing?.showPath)
        assertEquals(0, tv.episodeLoader.loadNumber)
    }

    private companion object {
        const val SHOW = "https://hoshi.example/lantern"
    }
}
