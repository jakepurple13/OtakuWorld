package com.programmersbox.animeworldtv.player

import android.app.ActivityManager
import android.app.Application
import android.app.UiModeManager
import android.content.res.Configuration
import android.os.Looper
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.KeyInjectionScope
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.C
import androidx.media3.common.ColorInfo
import androidx.media3.common.Effect
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.media3.exoplayer.RenderersFactory
import com.programmersbox.anime.shared.StorageHolder
import com.programmersbox.anime.shared.episodeVideoScreen
import com.programmersbox.anime.shared.episodeload.EpisodeLoader
import com.programmersbox.anime.shared.hold
import com.programmersbox.anime.shared.link.Control
import com.programmersbox.anime.shared.link.LinkAction
import com.programmersbox.anime.shared.subtitles.InMemorySubtitleSettingsRepository
import com.programmersbox.anime.shared.videoplayer.streamPositions
import com.programmersbox.anime.shared.videoplayer.upscaling.Upscaling
import com.programmersbox.anime.shared.videoplayer.upscaling.UpscalingSupport
import com.programmersbox.anime.shared.videoplayer.videoPlayerUpscaling
import com.programmersbox.animeworldtv.link.PlayerRemote
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.animeworldtv.runUntil
import com.programmersbox.animeworldtv.settings.SettingsScreen
import com.programmersbox.animeworldtv.settings.SettingsSection
import com.programmersbox.animeworldtv.settings.sections.PlayerSection
import com.programmersbox.animeworldtv.ui.TvTheme
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.Settings
import com.programmersbox.datastore.otakuDataStore
import com.programmersbox.favoritesdatabase.ContinueWatching
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpmodels.KmpStorage
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.utils.LocalNav3Actions
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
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
import org.robolectric.shadows.ShadowSystemProperties
import org.robolectric.util.ReflectionHelpers
import java.lang.reflect.Proxy
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList
import javax.net.ssl.HttpsURLConnection

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class UpscalingTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private object Hoshi : KmpApiService {
        override val baseUrl = "https://hoshi.example"
        override val serviceName = "hoshi"
    }

    /** What the GPU can do, once it is known. */
    private val answer = CompletableDeferred<UpscalingSupport>()
    private var questions = 0
    private val probe = UpscalingProbe {
        questions++
        answer.await()
    }

    private val actions = Navigation3Actions()
    private val notifier = DefaultInAppNotifier()
    private val settings = NewSettingsHandling(object : DataStore<Settings> {
        override val data = flowOf(Settings())
        override suspend fun updateData(transform: suspend (Settings) -> Settings) = error("unused")
    })
    private val koin = koinApplication {
        modules(module { single<InAppNotifier> { notifier }; single { DataStoreHandling() }; single { settings }; single { probe } })
    }

    /** Every player that was built, and the renderers each was built with. Null for the normal ones. */
    private val players = mutableListOf<TestPlayer>()
    private val renderers = mutableListOf<RenderersFactory?>()
    private val rows = CopyOnWriteArrayList<ContinueWatching>()
    private lateinit var viewModel: TvPlayerViewModel
    private val remote by lazy { PlayerRemote(compose.activity.applicationContext) }

    private val sdr = video(null)
    private val subtitles = listOf("English", "Signs").map {
        TrackGroup(it, Format.Builder().setSampleMimeType(MimeTypes.TEXT_VTT).setLabel(it).build())
    }

    private fun video(color: ColorInfo?) =
        TrackGroup("video", Format.Builder().setSampleMimeType(MimeTypes.VIDEO_H265).setColorInfo(color).build())

    @Before
    fun loadPreferences() {
        otakuDataStore = TestPreferences()
    }

    private fun store(mode: Upscaling) = runBlocking { videoPlayerUpscaling.set(mode) }
    private fun stored() = runBlocking { videoPlayerUpscaling.get() }

    /** Opens the player's page. [build] makes the player with this number. */
    private fun play(build: (Int) -> TestPlayer = { TestPlayer(groups = listOf(sdr) + subtitles) }) {
        val episode = KmpChapterModel("Part 1", "https://hoshi.example/lantern/1", "", "", Hoshi)
        val show = KmpInfoModel("Lantern Road", "", "https://hoshi.example/lantern", "", listOf(episode), emptyList(), emptyList(), Hoshi)
        val storage = KmpStorage(link = "https://cdn.example/1.mp4")
        val holder = StorageHolder().apply { hold(storage, episode, show) }
        val screen = episodeVideoScreen(storage, episode, show, null)
        actions.navigate(screen)
        val loader = EpisodeLoader()
        compose.setContent {
            KoinIsolatedContext(koin) {
                CompositionLocalProvider(LocalNavActions provides actions) {
                    TvTheme {
                        val context = compose.activity.applicationContext
                        viewModel = viewModel {
                            TvPlayerViewModel(
                                screen, context, holder, InMemorySubtitleSettingsRepository(), idleReadMarker(context),
                                testFavorites(context), testContinueWatchingLog(context, rows::add), remote, probe,
                            ) {
                                renderers += it
                                build(players.size).also(players::add).asExoPlayer()
                            }
                        }
                        // The page is gone after it was left
                        if (screen in actions.backStack) PlayerScreen(screen, viewModel, loader, loadEpisode = { _, _, _ -> })
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    /** The OK that opened the player doesn't count. */
    private fun awaitPlayer() {
        compose.runUntil { viewModel.session.player != null }
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Pause").assertIsFocused()
    }

    private fun openPicture() {
        compose.press(Key.DirectionRight, times = 5)
        compose.onNodeWithContentDescription("Picture and speed").assertIsFocused()
        compose.press(Key.DirectionCenter)
    }

    private fun row(text: String) = compose.onNode(hasText(text) and hasClickAction())

    /** The one in the panel. The row that opened it shows the choice too. */
    private fun option(text: String) = compose.onAllNodes(hasText(text) and hasClickAction()).onLast()
    private fun assertFocused(text: String) = compose.onNode(isFocused() and hasText(text)).assertExists()

    private fun choose(text: String) {
        repeat(8) {
            if (compose.onAllNodes(isFocused() and hasText(text)).fetchSemanticsNodes().isEmpty()) compose.press(Key.DirectionDown)
        }
        assertFocused(text)
        compose.press(Key.DirectionCenter)
    }

    private fun showSettings() {
        compose.setContent {
            KoinIsolatedContext(koin) {
                CompositionLocalProvider(LocalNav3Actions provides actions) {
                    TvTheme { SettingsScreen(mapOf(SettingsSection.Player to PlayerSection)) }
                }
            }
        }
        compose.press(Key.DirectionRight)
        compose.runUntil { compose.onAllNodes(isFocused() and hasText("Player style")).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun shownEffects(player: TestPlayer = players.last()): List<Effect>? = player.effects
    private fun banners() = notifier.banners.value.map { it.title }

    // region Which modes there are

    @Test
    fun hidden_without_support_in_the_player() {
        answer.complete(UpscalingSupport.None)
        store(Upscaling.Anime4k)
        play()
        awaitPlayer()
        assertEquals(listOf<RenderersFactory?>(null), renderers)
        assertNull(shownEffects())

        openPicture()
        row("Speed").assertExists()
        row("Upscaling").assertDoesNotExist()
        assertEquals(Upscaling.Anime4k, stored())
    }

    @Test
    fun hidden_without_support_in_settings() {
        answer.complete(UpscalingSupport.None)
        showSettings()
        compose.runUntil { questions > 0 }
        row("Autoplay next episode").assertExists()
        row("Upscaling").assertDoesNotExist()
    }

    @Test
    fun only_what_is_allowed() {
        answer.complete(UpscalingSupport.FsrOnly)
        store(Upscaling.Anime4k)
        play()
        awaitPlayer()
        assertEquals(Upscaling.Fsr, viewModel.upscaling)
        assertEquals(1, shownEffects()?.size)
        assertEquals(1, players.size)

        openPicture()
        choose("Upscaling")
        option("FSR").assertIsSelected()
        option("Off").assertExists()
        row("Anime4K").assertDoesNotExist()
        assertEquals(Upscaling.Anime4k, stored())
    }

    @Test
    fun settings_store_what_is_chosen_and_say_what_it_costs() {
        answer.complete(UpscalingSupport.Full)
        showSettings()
        compose.runUntil { compose.onAllNodes(hasText("Upscaling")).fetchSemanticsNodes().isNotEmpty() }
        choose("Upscaling")
        assertFocused("Off")
        compose.onNodeWithText("Heavy. Sharper anime lines. May stutter on slower TVs.").assertExists()
        choose("Anime4K")
        compose.runUntil { stored() == Upscaling.Anime4k }
        row("Upscaling").assertIsFocused().assert(hasText("Anime4K"))
    }

    @Test
    fun settings_show_only_what_is_allowed() {
        answer.complete(UpscalingSupport.FsrOnly)
        store(Upscaling.Anime4k)
        showSettings()
        compose.runUntil { compose.onAllNodes(hasText("Upscaling")).fetchSemanticsNodes().isNotEmpty() }
        row("Upscaling").assert(hasText("FSR"))
        choose("Upscaling")
        compose.onNodeWithText("Anime4K").assertDoesNotExist()
        assertEquals(Upscaling.Anime4k, stored())
    }

    @Test
    fun a_row_that_comes_late_leaves_the_focus() {
        showSettings()
        compose.press(Key.DirectionDown, times = 3)
        assertFocused("Ignore SSL errors")
        row("Upscaling").assertDoesNotExist()
        answer.complete(UpscalingSupport.Full)
        compose.runUntil { compose.onAllNodes(hasText("Upscaling")).fetchSemanticsNodes().isNotEmpty() }
        assertFocused("Ignore SSL errors")
    }

    @Test
    fun a_row_that_comes_late_in_the_player_leaves_the_focus() {
        play()
        awaitPlayer()
        openPicture()
        compose.press(Key.DirectionDown, times = 2)
        assertFocused("Server")
        answer.complete(UpscalingSupport.Full)
        compose.runUntil { compose.onAllNodes(hasText("Upscaling")).fetchSemanticsNodes().isNotEmpty() }
        assertFocused("Server")
    }

    // endregion

    // region What the player does

    @Test
    fun off_is_the_stock_player() {
        play()
        // Without waiting for the GPU, which nobody asked about
        awaitPlayer()
        assertEquals(0, questions)
        assertEquals(listOf<RenderersFactory?>(null), renderers)
        assertNull(shownEffects())
        assertEquals(Upscaling.Off, viewModel.upscaling)
    }

    @Test
    fun effects_are_there_before_the_video_is_loaded() {
        answer.complete(UpscalingSupport.Full)
        store(Upscaling.Fsr)
        play()
        awaitPlayer()
        assertNotNull(renderers.single())
        val calls = players.single().calls
        assertEquals(listOf("effects", "source", "prepare"), calls.filter { it in setOf("effects", "source", "prepare") })
    }

    @Test
    fun changes_live() {
        answer.complete(UpscalingSupport.Full)
        play()
        awaitPlayer()
        val first = players.single().apply { positionMs = 90_000 }
        compose.runOnUiThread {
            viewModel.session.selectTextTrack(viewModel.session.textTracks[1])
            viewModel.session.player!!.setPlaybackSpeed(1.5f)
            viewModel.session.player!!.pause()
        }
        openPicture()
        choose("Upscaling")
        choose("FSR")
        compose.runUntil { players.size == 2 }

        // Once, at the same spot
        assertEquals("release", first.calls.last())
        val second = players[1]
        assertNotNull(renderers[1])
        assertSameStream(first, second)
        assertEquals(90_000L, second.positionMs)
        assertEquals(false, second.playWhenReady)
        assertEquals(1.5f, second.playbackParameters.speed)
        assertEquals(listOf("Signs"), viewModel.session.textTracks.filter { it.selected }.map { it.label })
        assertEquals(2, actions.backStack.size)
        assertFocused("FSR")
        option("FSR").assertIsSelected()
        assertEquals(Upscaling.Fsr, stored())

        // Between two modes nothing is built again
        choose("Anime4K")
        compose.runUntil { viewModel.upscaling == Upscaling.Anime4k }
        assertEquals("redraw", second.calls.last())
        assertEquals(2, players.size)

        // Off is a normal player again
        second.positionMs = 95_000
        compose.press(Key.DirectionUp, times = 2)
        choose("Off")
        compose.runUntil { players.size == 3 }
        val third = players[2]
        assertNull(renderers[2])
        assertNull(third.effects)
        assertEquals("release", second.calls.last())
        assertSameStream(second, third)
        assertEquals(95_000L, third.positionMs)
        assertEquals(false, third.playWhenReady)
        assertEquals(1.5f, third.playbackParameters.speed)
        assertEquals(listOf("Signs"), viewModel.session.textTracks.filter { it.selected }.map { it.label })
        assertEquals(Upscaling.Off to Upscaling.Off, stored() to viewModel.upscaling)
        compose.pressBack()
        assertFocused("Upscaling")
    }

    /** Not the same source: the thread of the old player may still have it. */
    private fun assertSameStream(old: TestPlayer, new: TestPlayer) {
        assertNotSame(old.source, new.source)
        assertEquals(old.source!!.mediaItem.localConfiguration!!.uri, new.source!!.mediaItem.localConfiguration!!.uri)
    }

    // Shared code turns the checks of certificates off for the whole process
    @Test
    fun another_player_keeps_the_checks_off_only_until_the_episode_ends() {
        val factory = HttpsURLConnection.getDefaultSSLSocketFactory()
        val verifier = HttpsURLConnection.getDefaultHostnameVerifier()
        fun isChecked() = HttpsURLConnection.getDefaultSSLSocketFactory() === factory &&
                HttpsURLConnection.getDefaultHostnameVerifier() === verifier
        try {
            answer.complete(UpscalingSupport.Full)
            runBlocking { otakuDataStore.edit { it[booleanPreferencesKey("ignore_ssl")] = true } }
            play()
            awaitPlayer()
            store(Upscaling.Fsr)
            compose.runUntil { players.size == 2 }
            assertFalse(isChecked())

            compose.runOnIdle { viewModel.close() }
            assertTrue(isChecked())
        } finally {
            HttpsURLConnection.setDefaultSSLSocketFactory(factory)
            HttpsURLConnection.setDefaultHostnameVerifier(verifier)
        }
    }

    // ExoPlayer tells its listeners about that before release() returns
    @Test
    fun an_old_player_that_is_slow_to_release_doesnt_end_the_episode() {
        answer.complete(UpscalingSupport.Full)
        play()
        awaitPlayer()
        players[0].positionMs = 90_000
        players[0].isSlowToRelease = true
        store(Upscaling.Fsr)
        compose.runUntil { players.size == 2 }
        compose.waitForIdle()

        assertEquals(2, actions.backStack.size)
        assertEquals(emptyList<String>(), banners())
        assertEquals(90_000L to true, players[1].positionMs to players[1].isPlaying)
        assertEquals(2, players.size)
    }

    @Test
    fun effects_that_fail_and_are_slow_to_release() {
        answer.complete(UpscalingSupport.Full)
        store(Upscaling.Fsr)
        play()
        awaitPlayer()
        players[0].isSlowToRelease = true
        compose.runOnIdle { players[0].fail(gpuError()) }
        compose.runUntil { players.size == 2 }
        compose.waitForIdle()
        assertEquals(2, actions.backStack.size)
        assertEquals(listOf("Upscaling is off for this episode"), banners())
        assertEquals(true, players[1].isPlaying)
    }

    @Test
    fun a_page_that_closes_meanwhile_gets_no_new_player() {
        answer.complete(UpscalingSupport.Full)
        play()
        awaitPlayer()
        players[0].positionMs = 90_000
        players[0].onRelease = { viewModel.close() }
        store(Upscaling.Fsr)
        compose.runUntil { "release" in players[0].calls }
        compose.waitForIdle()
        assertEquals(1, players.size)
        assertNull(viewModel.session.player)
        assertEquals(90_000L, compose.activity.streamPositions().getLong("https://hoshi.example/lantern/1", -1))
    }

    @Test
    fun a_change_while_another_episode_is_on_its_way() {
        answer.complete(UpscalingSupport.Full)
        // As a real one, which is idle until it is prepared
        play { TestPlayer(groups = listOf(sdr)).apply { if (it == 1) changeTo(Player.STATE_IDLE) } }
        awaitPlayer()
        players[0].positionMs = 90_000
        compose.runOnUiThread { viewModel.prepareToSwitch() }
        store(Upscaling.Fsr)
        compose.runUntil { players.size == 2 }
        compose.waitForIdle()
        // It takes no decoder from the next one
        assertEquals(false, "prepare" in players[1].calls)
        assertEquals(false, players[1].playWhenReady)

        // The next one doesn't come
        compose.runOnUiThread { viewModel.stay() }
        compose.press(Key.MediaPlay)
        assertEquals(1, players[1].calls.count { it == "prepare" })
        assertEquals(90_000L to true, players[1].positionMs to players[1].isPlaying)
    }

    @Test
    fun jumps_of_a_held_key_go_on_in_the_new_player() {
        answer.complete(UpscalingSupport.Full)
        play()
        awaitPlayer()
        players[0].positionMs = 90_000
        fun input(block: KeyInjectionScope.() -> Unit) = compose.onNode(isRoot()).performKeyInput(block)
        input {
            keyDown(Key.MediaFastForward)
            advanceEventTime(1_000)
        }
        store(Upscaling.Fsr)
        compose.runUntil { players.size == 2 }
        val before = players[1].positionMs
        input { advanceEventTime(600) }
        val target = viewModel.pendingJump.targetMs!!
        assertTrue("$before $target", target > before)
        input { keyUp(Key.MediaFastForward) }
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        assertNull(viewModel.pendingJump.targetMs)
        assertEquals(target, players[1].positionMs)
    }

    // A jump of the time between the change and the next frame, when the page still has the old player
    @Test
    fun a_jump_that_waits_goes_to_the_next_player() {
        val pending = PendingJump().apply { targetMs = 120_000 }
        val old = TestPlayer()
        val new = TestPlayer()
        compose.setContent {
            val scope = rememberCoroutineScope()
            var player by remember { mutableStateOf(old) }
            val state = remember(player) { PlayerUiState(player, pending, HeldKey(), scope) }
            DisposableEffect(state) { onDispose(state.observe()) }
            LaunchedEffect(Unit) { player = new }
        }
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        assertNull(pending.targetMs)
        assertEquals(120_000L, new.positionMs)
    }

    @Test
    fun a_phone_still_knows_the_length_and_can_seek() {
        answer.complete(UpscalingSupport.Full)
        play {
            if (it == 0) TestPlayer(durationMs = 600_000, groups = listOf(sdr))
            else TestPlayer(durationMs = C.TIME_UNSET, seekable = false, groups = listOf(sdr))
        }
        awaitPlayer()
        store(Upscaling.Fsr)
        compose.runUntil { players.size == 2 }
        val state = compose.runOnUiThread { runBlocking { remote.state.first() } }!!
        assertEquals(600_000L, state.durationMs)
        compose.runOnUiThread { remote.control(Control(LinkAction.SeekTo, 700_000, null, null)) }
        assertEquals(600_000L, players[1].positionMs)
        compose.runOnUiThread { remote.control(Control(LinkAction.SeekTo, 120_000, null, null)) }
        assertEquals(120_000L, players[1].positionMs)
    }

    @Test
    fun a_jump_that_waits_is_not_lost() {
        answer.complete(UpscalingSupport.Full)
        play()
        awaitPlayer()
        players[0].positionMs = 90_000
        compose.runOnUiThread { viewModel.pendingJump.targetMs = 120_000 }
        store(Upscaling.Fsr)
        compose.runUntil { players.size == 2 }
        assertEquals(120_000L, players[1].positionMs)
        assertEquals(true, players[1].playWhenReady)
        assertNull(viewModel.pendingJump.targetMs)
    }

    /** Long enough for the position to be reported. */
    private fun letReport() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))

    // The new player doesn't know the length at first
    @Test
    fun the_length_is_known_right_after_the_change() {
        answer.complete(UpscalingSupport.Full)
        play { TestPlayer(durationMs = if (it == 0) 600_000 else C.TIME_UNSET, groups = listOf(sdr)) }
        awaitPlayer()
        players[0].positionMs = 480_000
        letReport()
        store(Upscaling.Fsr)
        compose.runUntil { players.size == 2 }
        players[1].positionMs = 500_000
        letReport()
        compose.runUntil { rows.isNotEmpty() }
        assertEquals(500_000L to 600_000L, rows.last().let { it.positionMs to it.durationMs })

        players[1].positionMs = 595_000
        compose.runOnUiThread { viewModel.close() }
        assertEquals(0L, compose.activity.streamPositions().getLong("https://hoshi.example/lantern/1", -1))
    }

    @Test
    fun hdr_stays_alone() {
        answer.complete(UpscalingSupport.Full)
        store(Upscaling.Fsr)
        val hdr = ColorInfo.Builder().setColorSpace(C.COLOR_SPACE_BT2020).setColorTransfer(C.COLOR_TRANSFER_ST2084).build()
        play { TestPlayer(groups = listOf(video(hdr))) }
        awaitPlayer()
        // What the video is was only known once it was loaded
        assertEquals(2, players.size)
        assertNull(renderers[1])
        assertNull(shownEffects())
        assertSameStream(players[0], players[1])
        assertEquals(emptyList<String>(), banners())

        openPicture()
        row("Upscaling").assert(hasText("FSR, but not for HDR videos"))
        store(Upscaling.Anime4k)
        compose.runUntil { viewModel.upscaling == Upscaling.Anime4k }
        assertEquals(2, players.size)
    }

    private fun gpuError() = ExoPlaybackException.createForRenderer(
        VideoFrameProcessingException("gl"), "MediaCodecVideoRenderer", 0, null, C.FORMAT_HANDLED, null, false,
        PlaybackException.ERROR_CODE_VIDEO_FRAME_PROCESSING_FAILED,
    )

    private fun breaks(error: PlaybackException) {
        answer.complete(UpscalingSupport.Full)
        store(Upscaling.Fsr)
        play()
        awaitPlayer()
        players[0].positionMs = 90_000
        compose.runOnIdle { players[0].fail(error) }
        compose.runUntil { players.size == 2 }

        assertNull(renderers[1])
        assertNull(shownEffects())
        assertEquals(90_000L, players[1].positionMs)
        assertEquals(true, players[1].isPlaying)
        assertEquals("release", players[0].calls.last())
        assertEquals(2, actions.backStack.size)
        assertEquals(listOf("Upscaling is off for this episode"), banners())
        assertEquals(Upscaling.Fsr, stored())
    }

    @Test
    fun a_gpu_that_says_yes_and_then_fails() {
        breaks(gpuError())

        // The same mode can be tried again
        openPicture()
        row("Upscaling").assert(hasText("Off"))
        choose("Upscaling")
        option("Off").assertIsSelected()
        choose("FSR")
        compose.runUntil { players.size == 3 }
        assertNotNull(renderers[2])
        assertEquals(Upscaling.Fsr, viewModel.upscaling)
    }

    @Test
    fun a_decoder_that_cannot_feed_the_effects() = breaks(
        ExoPlaybackException.createForRenderer(
            IllegalStateException("codec"), "MediaCodecVideoRenderer", 0, sdr.getFormat(0), C.FORMAT_HANDLED, null, false,
            PlaybackException.ERROR_CODE_DECODING_FAILED,
        )
    )

    @Test
    fun another_error_still_ends_the_episode() {
        answer.complete(UpscalingSupport.Full)
        store(Upscaling.Fsr)
        play()
        awaitPlayer()
        compose.runOnIdle { players[0].fail("no route to host") }
        compose.runUntil { actions.backStack.size == 1 }
        assertEquals(1, players.size)
        assertEquals(listOf("Playback failed"), banners())
    }

    // endregion

    // region Its size

    /** The size that the effects are made for on a 4K TV. */
    private fun targetOn4k(): Pair<Int, Int> {
        shadowOf(compose.activity.getSystemService(UiModeManager::class.java)).setCurrentModeType(Configuration.UI_MODE_TYPE_TELEVISION)
        ShadowSystemProperties.override("vendor.display-size", "3840x2160")
        answer.complete(UpscalingSupport.Full)
        store(Upscaling.Fsr)
        play()
        awaitPlayer()
        val effect = shownEffects()!!.single()
        return ReflectionHelpers.getField<Int>(effect, "screenW") to ReflectionHelpers.getField<Int>(effect, "screenH")
    }

    // Android draws the UI of many 4K TVs at 1080p
    @Test
    fun the_size_is_that_of_the_screen_and_not_of_the_ui() = assertEquals(3840 to 2160, targetOn4k())

    @Test
    fun a_tv_with_little_memory_makes_no_4k() {
        shadowOf(compose.activity.getSystemService(ActivityManager::class.java)).setIsLowRamDevice(true)
        assertEquals(1920 to 1080, targetOn4k())
    }

    // Media3 would shrink it to the surface, or put bars around it when the picture is stretched
    @Test
    fun the_surface_is_as_big_as_what_the_effects_make() {
        val sizes = mutableListOf<String>()
        val holder = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SurfaceHolder::class.java)) { _, method, args ->
            when (method.name) {
                "setFixedSize" -> sizes += "${args[0]}x${args[1]}"
                "setSizeFromLayout" -> sizes += "layout"
            }
            null
        } as SurfaceHolder
        val view = object : SurfaceView(compose.activity) {
            override fun getHolder() = holder
        }
        compose.runOnUiThread {
            val player = TestPlayer()
            val shown = UpscaledSurface(player)
            shown.setVideoSurfaceView(view)
            assertEquals(emptyList<String>(), sizes)
            player.picture = VideoSize(2560, 1440)
            shadowIdle()
            player.picture = VideoSize(3840, 2160)
            shadowIdle()
            assertEquals(listOf("2560x1440", "3840x2160"), sizes)
            shown.clearVideoSurfaceView(view)
            player.picture = VideoSize(1280, 720)
            shadowIdle()
            assertEquals(listOf("2560x1440", "3840x2160", "layout"), sizes)
            // As when the page comes back
            shown.setVideoSurfaceView(view)
            assertEquals("1280x720", sizes.last())
        }
    }

    private fun shadowIdle() = shadowOf(Looper.getMainLooper()).idle()

    // endregion
}
