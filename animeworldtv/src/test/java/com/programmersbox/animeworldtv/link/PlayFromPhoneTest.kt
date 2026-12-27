package com.programmersbox.animeworldtv.link

import android.app.Application
import android.content.Context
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
import com.programmersbox.anime.shared.link.LinkedTvs
import com.programmersbox.anime.shared.link.OpenTv
import com.programmersbox.anime.shared.link.Play
import com.programmersbox.anime.shared.link.PlayFailed
import com.programmersbox.anime.shared.link.PlayerState
import com.programmersbox.anime.shared.link.TvFinder
import com.programmersbox.anime.shared.link.TvLink
import com.programmersbox.anime.shared.subtitles.InMemorySubtitleSettingsRepository
import com.programmersbox.anime.shared.videoplayer.streamPositions
import com.programmersbox.animeworldtv.GenericAnimeTv
import com.programmersbox.animeworldtv.downloads.EpisodeFiles
import com.programmersbox.animeworldtv.home.TvHome
import com.programmersbox.animeworldtv.player.PlayerScreen
import com.programmersbox.animeworldtv.player.TestPlayer
import com.programmersbox.animeworldtv.player.TestPreferences
import com.programmersbox.animeworldtv.player.TvPlayerViewModel
import com.programmersbox.animeworldtv.player.WatchLog
import com.programmersbox.animeworldtv.player.idleReadMarker
import com.programmersbox.animeworldtv.player.testContinueWatchingLog
import com.programmersbox.animeworldtv.player.testFavorites
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.animeworldtv.runUntil
import com.programmersbox.animeworldtv.shell.FullScreenMetadata
import com.programmersbox.animeworldtv.shell.TvShell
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
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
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
            return listOf(KmpStorage(link = "https://cdn.example/${chapterModel.name}.mp4"))
        }
    }

    private fun showOf(title: String): KmpInfoModel {
        val episodes = (3 downTo 1).map { KmpChapterModel("Part $it", "$SHOW/$it", "", "", hoshi) }
        return KmpInfoModel(title, "", SHOW, "", episodes, emptyList(), emptyList(), hoshi)
    }

    private fun gate() = CountDownLatch(1).also { gates += it }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val actions = Navigation3Actions(TvHome)
    private val holder = StorageHolder()
    private val notifier = DefaultInAppNotifier(scope)
    private val koin = koinApplication { modules(module { single<InAppNotifier> { notifier }; single { DataStoreHandling() } }) }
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
        private val link = TvLink(LinkedTvs(TestPreferences().let { store -> { store } }), none, scope, name, localAddress = { it })

        fun connect() {
            scope.launch(start = CoroutineStart.UNDISPATCHED) { link.messages.collect { received += it } }
            runBlocking(Dispatchers.Default) {
                withTimeout(30.seconds) {
                    link.setForeground(true)
                    val before = server.connected.value.size
                    link.pair(server.invite()!!).getOrThrow()
                    server.connected.first { it.size > before }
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
        server.stop()
    }

    private val pages = entryProvider<NavKey> {
        entry<TvHome> {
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
                    testContinueWatchingLog(context, continuing::add), remote,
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
            remote = PlayerRemote(context)
            PhonePlayback(server, remote, PlayFromPhone(sources, tv, remote, patience), actions)
        }
        server.start("127.0.0.1")
        pixel.connect()
        galaxy.connect()
        compose.setContent {
            KoinIsolatedContext(koin) {
                CompositionLocalProvider(LocalNavActions provides actions) { TvTheme { TvShell(actions, tv.episodeLoader, pages) } }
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
        sourceHeaders = emptyMap(),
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

        // Nothing plays anymore
        galaxy.control(LinkAction.Stop)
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

    private companion object {
        const val SHOW = "https://hoshi.example/lantern"
    }
}
