package com.programmersbox.anime.shared.videoplayer

import android.app.Application
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.IntSize
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.lifecycle.ViewModelStore
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import com.programmersbox.anime.shared.NowPlaying
import com.programmersbox.anime.shared.StorageHolder
import com.programmersbox.anime.shared.VideoScreen
import com.programmersbox.anime.shared.cast.CastConnection
import com.programmersbox.anime.shared.cast.CastUiRule
import com.programmersbox.anime.shared.cast.CastUiState
import com.programmersbox.anime.shared.episodeload.EpisodeAction
import com.programmersbox.anime.shared.episodeload.EpisodeLoadDecision
import com.programmersbox.anime.shared.episodeload.EpisodeLoader
import com.programmersbox.anime.shared.link.LinkedTv
import com.programmersbox.anime.shared.subtitles.InMemorySubtitleSettingsRepository
import com.programmersbox.anime.shared.subtitles.SubtitleSettingsRoute
import com.programmersbox.anime.shared.videoplayer.spatial.PlayerEpisodes
import com.programmersbox.anime.shared.videoplayer.spatial.ScreenSize
import com.programmersbox.anime.shared.videoplayer.spatial.playerScreenSize
import com.programmersbox.anime.shared.videoplayer.spatial.playerSidePanel
import com.programmersbox.anime.shared.videoplayer.upscaling.Upscaling
import com.programmersbox.anime.shared.videoplayer.upscaling.UpscalingSupport
import com.programmersbox.datastore.otakuDataStore
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpmodels.KmpStorage
import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.runner.RunWith
import org.koin.core.context.loadKoinModules
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w1200dp-h1200dp")
class SpatialPlayerMenusTest {
    private val rule = CastUiRule()

    @get:Rule
    val rules = rule.chain
    private val compose get() = rule.compose

    private val viewModels = ViewModelStore()
    private val settings = InMemorySubtitleSettingsRepository()
    private val calls = mutableListOf<Any?>()
    private var upscaling by mutableStateOf(Upscaling.Off)
    private var support by mutableStateOf(UpscalingSupport.Full)
    private var playing = false
    private var selection = TrackSelectionParameters.DEFAULT
    private lateinit var viewModel: VideoViewModel
    private lateinit var state: SpatialPlayerState

    /** What a click outside the open menu does. */
    private var dismiss: () -> Unit = {}

    private val spatialPlayer = object : SpatialPlayer {
        override fun pictureSize(videoAspectRatio: Float) = IntSize.Zero

        @Composable
        override fun Content(state: SpatialPlayerState) = error("unused")

        @Composable
        override fun Menu(onDismiss: () -> Unit, content: @Composable () -> Unit) {
            dismiss = onDismiss
            Box(Modifier.testTag("menu")) { content() }
        }
    }

    @BeforeTest
    fun setUp() {
        otakuDataStore = object : DataStore<Preferences> {
            override val data = MutableStateFlow(emptyPreferences())
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences) =
                transform(data.value).also { data.value = it }
        }
        // For the battery
        loadKoinModules(module { single { testSettings() } })
    }

    @AfterTest
    fun tearDown() = viewModels.clear()

    @Test
    fun buttons_show_by_the_flat_players_rules() {
        show(tracks = Tracks.EMPTY)
        compose.onNodeWithContentDescription("Upscaling: Off").assertExists()
        compose.onNodeWithContentDescription("Subtitles").assertDoesNotExist()
        compose.onNodeWithContentDescription("Cast").assertDoesNotExist()

        compose.runOnIdle {
            viewModel.updateTextTracks(tracks("en"))
            rule.chromecast.state.value = CastUiState(CastConnection.Disconnected)
            support = UpscalingSupport.None
        }
        compose.onNodeWithContentDescription("Upscaling: Off").assertDoesNotExist()
        compose.onNodeWithContentDescription("Subtitles").assertExists()
        compose.onNodeWithContentDescription("Cast").assertExists()
    }

    @Test
    fun the_upscaling_menu_picks_a_mode_and_opens_its_settings() {
        show()
        press("Upscaling: Off")

        compose.onNodeWithText("FSR").performClick()
        compose.onNodeWithContentDescription("Upscaling: FSR").assertExists()
        assertEquals(Upscaling.Fsr, upscaling)
        assertEquals(1, menus())

        compose.onNodeWithText("Upscaling settings ›").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Drag to compare").assertExists()
        assertEquals(1, menus())
    }

    @Test
    fun the_subtitle_menu_changes_tracks_and_style() {
        show()
        press("Subtitles")

        compose.onNodeWithText("Track es").performScrollTo().performClick()
        assertEquals(listOf("es"), selection.overrides.keys.map { it.getFormat(0).language })
        compose.onNodeWithText("Off").performScrollTo().performClick()
        assertTrue(C.TRACK_TYPE_TEXT in selection.disabledTrackTypes)

        compose.onNodeWithText("A+").performScrollTo().performClick()
        compose.onNodeWithText("110%").assertExists()
        assertEquals(110, runBlocking { settings.style.first().sizePercent })

        compose.onNodeWithText("Subtitle style").performScrollTo().performClick()
        assertEquals(listOf<Any?>("navigate", SubtitleSettingsRoute), calls)
        compose.waitForIdle()
        assertEquals(0, menus())
    }

    @Test
    fun a_new_track_shows_in_the_open_menu() {
        show()
        press("Subtitles")

        compose.runOnIdle { viewModel.updateTextTracks(tracks("en", "fr", selected = "fr")) }

        compose.onNodeWithText("Track fr").assertIsSelected()
        assertTrue(state.hasSubtitles)
    }

    @Test
    fun the_cast_menu_searches_and_starts_once_connected() {
        rule.chromecast.state.value = CastUiState(CastConnection.Disconnected)
        show()
        press("Cast")
        assertEquals(1, rule.tv.openTvs.subscriptionCount.value)
        rule.tv.openTvs.value = listOf(LinkedTv("bedroom", "Bedroom", "token", "secret"))
        compose.onNodeWithText("Bedroom").performClick()
        assertEquals(listOf("bedroom"), rule.tv.chosen)
        assertEquals(emptyList(), calls)

        rule.tv.state.value = CastUiState(CastConnection.Connected, "Bedroom")
        compose.waitUntil { calls.isNotEmpty() }
        assertEquals(listOf<Any?>("cast"), calls)
        compose.waitForIdle()
        assertEquals(0, menus())
        assertEquals(0, rule.tv.openTvs.subscriptionCount.value)

        // It goes there at once from now on
        press("Cast")
        assertEquals(listOf<Any?>("cast", "cast"), calls)
        assertEquals(0, menus())
    }

    @Test
    fun the_screen_size_menu_marks_the_current_size_and_changes_it() {
        show()
        press("Screen size")
        compose.onNodeWithText("Medium").assertIsSelected()

        compose.onNodeWithText("Large").performClick()
        compose.waitForIdle()

        compose.onNodeWithText("Large").assertIsSelected()
        assertEquals(ScreenSize.Large, runBlocking { playerScreenSize.get() })
        assertEquals(1, menus())
    }

    @Test
    fun the_episodes_button_says_what_it_will_do() {
        show(episodes = episodes())
        press("Hide episodes")
        assertFalse(runBlocking { playerSidePanel.get() })

        press("Show episodes")
        assertTrue(runBlocking { playerSidePanel.get() })
        compose.onNodeWithContentDescription("Hide episodes").assertExists()
    }

    @Test
    fun without_a_show_there_is_no_episodes_button() {
        show()
        compose.onNodeWithContentDescription("Hide episodes").assertDoesNotExist()
        compose.onNodeWithContentDescription("Show episodes").assertDoesNotExist()
    }

    @Test
    fun one_menu_is_open_at_a_time() {
        show()
        press("Subtitles")
        press("Upscaling: Off")

        assertEquals(1, menus())
        compose.onNodeWithText("Upscaling settings ›").assertExists()
    }

    @Test
    fun the_button_closes_its_menu_also_after_its_press_did() {
        show()
        press("Subtitles")
        press("Subtitles")
        assertEquals(0, menus())

        press("Subtitles")
        assertEquals(1, menus())
        dismiss()
        press("Subtitles")
        assertEquals(0, menus())
    }

    @Test
    fun back_closes_the_menu_first() {
        show()
        press("Subtitles")

        compose.runOnIdle { state.back() }
        assertNull(state.menus.open)
        assertFalse("back" in calls)

        compose.runOnIdle { state.back() }
        assertEquals(listOf<Any?>("back"), calls)
    }

    @Test
    fun back_while_the_next_episode_loads_cancels_that_and_keeps_the_player() {
        val loader = EpisodeLoader()
        var needsWindow by mutableStateOf(false)
        show(loader = loader) {
            // The app's own, which closes the player
            BackHandler { calls += "closed" }
            SpatialPlayerWindow(state, needsWindow) { Text("controls") }
        }
        val scope = CoroutineScope(Dispatchers.Default)

        // First with the controls still there, then with the window taken
        listOf(false, true).forEach { taken ->
            val load = scope.launch { loader.load(EpisodeAction.Play, episode, series, onResolved = {}) }
            compose.waitUntil { loader.state != null }
            compose.runOnIdle { needsWindow = taken }
            compose.onAllNodesWithText("controls").assertCountEquals(if (taken) 0 else 1)

            compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
            compose.waitUntil { load.isCompleted }
            assertNull(loader.state)
            assertEquals(emptyList(), calls)
            compose.runOnIdle { needsWindow = false }
        }

        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        assertEquals(listOf<Any?>("closed"), calls)
        scope.cancel()
    }

    @Test
    fun play_does_nothing_while_the_next_episode_loads() {
        val loader = EpisodeLoader()
        show(loader = loader)
        val scope = CoroutineScope(Dispatchers.Default)
        val load = scope.launch { loader.load(EpisodeAction.Play, episode, series, onResolved = {}) }
        compose.waitUntil { state.isLoadingEpisode }

        compose.runOnIdle { state.playPause() }
        assertFalse(playing)

        compose.runOnIdle { loader.decide(EpisodeLoadDecision.Cancel) }
        compose.waitUntil { load.isCompleted }
        compose.runOnIdle { state.playPause() }
        assertTrue(playing)
        scope.cancel()
    }

    private fun press(description: String) {
        compose.onNodeWithContentDescription(description).performClick()
        compose.waitForIdle()
    }

    private fun menus() = compose.onAllNodes(hasTestTag("menu")).fetchSemanticsNodes().size

    /** Never answers. */
    private val source = object : KmpApiService {
        override val baseUrl = "https://site"
        override suspend fun chapterInfo(chapterModel: KmpChapterModel): List<KmpStorage> = awaitCancellation()
    }
    private val episode = KmpChapterModel("Episode 1", "https://site/1", "", "https://site/show", source)
    private val series = KmpInfoModel("Show", "", "https://site/show", "", listOf(episode), emptyList(), emptyList(), source)

    private fun episodes() =
        PlayerEpisodes(NowPlaying(series, episode), EpisodeLoader(), CoroutineScope(Dispatchers.Default)) { }

    private fun show(
        tracks: Tracks = tracks("en", "es"),
        episodes: PlayerEpisodes? = null,
        loader: EpisodeLoader? = null,
        content: @Composable () -> Unit = {
            Column {
                Row { SpatialPlayerActions(state) }
                SpatialPlayerMenus(state)
            }
        },
    ) {
        val context = compose.activity.applicationContext
        viewModel = VideoViewModel(
            VideoScreen("/videos/1.mp4", "Part 1", downloadOrStream = true, referer = ""),
            context, StorageHolder(), settings, testReadMarker(context), testContinueWatching(context),
        )
        viewModels.put("player", viewModel)
        viewModel.session.player = player
        viewModel.updateTextTracks(tracks)
        state = SpatialPlayerState(
            viewModel = viewModel,
            hasFirstFrame = { true },
            onBack = { calls += "back" },
            cast = { calls += "cast" },
            upscalingMode = { upscaling },
            upscalingSupport = { support },
            pickUpscaling = { upscaling = it },
            episodes = episodes,
            loader = loader,
        )
        val nav = proxy<NavigationActions> { method, args ->
            calls += method.name
            calls += args.first()
            null
        }
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalNavActions provides nav, LocalSpatialPlayer provides spatialPlayer) {
                    content()
                }
            }
        }
        compose.waitForIdle()
    }

    private fun tracks(vararg languages: String, selected: String? = null) = Tracks(
        languages.map {
            val format = Format.Builder().setId(it).setSampleMimeType("text/vtt").setLanguage(it).setLabel("Track $it").build()
            Tracks.Group(TrackGroup(it, format), false, intArrayOf(C.FORMAT_HANDLED), booleanArrayOf(it == selected))
        }
    )

    private val player: ExoPlayer = proxy { method, args ->
        when (method.name) {
            "getTrackSelectionParameters" -> selection
            "setTrackSelectionParameters" -> selection = args.first() as TrackSelectionParameters
            "getCurrentPosition", "getDuration" -> 0L
            "getPlaybackState" -> 1
            "getPlayWhenReady" -> playing
            "getPlaybackSuppressionReason" -> 0
            "getPlayerError" -> null
            "prepare" -> Unit
            "play" -> playing = true
            "pause" -> playing = false
            "isCurrentMediaItemLive" -> false
            "release" -> Unit
            "equals" -> args.first() === this.player()
            else -> error(method.name)
        }
    }

    private fun player() = player
}
