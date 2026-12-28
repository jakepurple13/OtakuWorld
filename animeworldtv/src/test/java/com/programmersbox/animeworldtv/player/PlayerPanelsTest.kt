package com.programmersbox.animeworldtv.player

import android.app.Application
import android.view.KeyEvent
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import com.programmersbox.anime.shared.StorageHolder
import com.programmersbox.anime.shared.episodeVideoScreen
import com.programmersbox.anime.shared.episodeload.EpisodeLoader
import com.programmersbox.anime.shared.hold
import com.programmersbox.anime.shared.subtitles.InMemorySubtitleSettingsRepository
import com.programmersbox.anime.shared.videoplayer.PlayerStyle
import com.programmersbox.anime.shared.videoplayer.videoPlayerStyle
import com.programmersbox.animeworldtv.link.PlayerRemote
import com.programmersbox.animeworldtv.passTime
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.animeworldtv.runUntil
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.TvTheme
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.otakuDataStore
import com.programmersbox.favoritesdatabase.ChapterWatched
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpmodels.KmpStorage
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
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
import java.util.concurrent.CopyOnWriteArrayList

/** The panels over the player, on its page. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class PlayerPanelsTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private object Hoshi : KmpApiService {
        override val baseUrl = "https://hoshi.example"
        override val serviceName = "hoshi"
    }

    private val actions = Navigation3Actions()
    private val holder = StorageHolder()
    private val subtitles = InMemorySubtitleSettingsRepository()
    private val watched = MutableStateFlow(emptyList<ChapterWatched>())
    private val koin = koinApplication { modules(module { single<InAppNotifier> { DefaultInAppNotifier() }; single { DataStoreHandling() } }) }

    /** What was loaded, and the last thing the player had been told by then. */
    private val loads = CopyOnWriteArrayList<Pair<String, String>>()
    private lateinit var player: TestPlayer
    private lateinit var viewModel: TvPlayerViewModel

    @Before
    fun loadPreferences() {
        otakuDataStore = TestPreferences()
    }

    private fun autoplays() = runBlocking { DataStoreHandling().autoplayNextEpisode.get() }

    private fun format(mime: String?, language: String?, label: String?) =
        Format.Builder().setSampleMimeType(mime).setLanguage(language).setLabel(label).build()

    private fun text(label: String, language: String? = null) = TrackGroup(label, format(MimeTypes.TEXT_VTT, language, label))
    private fun audio(id: String, language: String? = null, label: String? = null) =
        TrackGroup(id, format(MimeTypes.AUDIO_AAC, language, label))

    private val video = TrackGroup("video", format(MimeTypes.VIDEO_H264, null, null))

    /** A show whose source lists its [count] episodes the newest first. */
    private fun showOf(count: Int) = KmpInfoModel(
        "Lantern Road", "", "https://hoshi.example/lantern", "",
        (count downTo 1).map { KmpChapterModel("Part $it", "https://hoshi.example/lantern/$it", "", "", Hoshi) },
        emptyList(), emptyList(), Hoshi,
    )

    /** Opens the player for an episode of [show], with the bars and Pause focused. */
    private fun start(
        vararg groups: TrackGroup,
        show: KmpInfoModel = showOf(3),
        number: Int = 2,
        knowsShow: Boolean = true,
        adaptive: Boolean = false,
    ) {
        player = TestPlayer(groups = listOf(video) + groups, adaptive = adaptive)
        val episode = show.chapters.first { it.name == "Part $number" }
        val storage = KmpStorage(link = "https://cdn.example/$number.mp4", server = "Vidwave", quality = "1080p")
        if (knowsShow) holder.hold(storage, episode, show)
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
                                screen, context, holder, subtitles, idleReadMarker(context), testFavorites(context, watched),
                                testContinueWatchingLog(context), PlayerRemote(context), testUpscaling(),
                            ) { player.asExoPlayer() }
                        }
                        PlayerScreen(screen, viewModel, loader, loadEpisode = { it, _, _ -> loads += it.name to player.calls.last() })
                    }
                }
            }
        }
        compose.runUntil { viewModel.session.player != null }
        // The OK that opened the player doesn't count
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        button("Pause").assertIsFocused()
    }

    private fun button(description: String) = compose.onNodeWithContentDescription(description)
    private fun row(text: String) = compose.onNodeWithText(text, substring = true)
    private fun assertFocusedRow(vararg texts: String) =
        texts.forEach { compose.onNode(isFocused() and hasText(it, substring = true)).assertExists() }

    private fun assertNoPanel(title: String) = compose.onNodeWithText(title).assertDoesNotExist()

    private fun openSubtitles() {
        compose.press(Key.DirectionRight, times = 4)
        button("Subtitles").assertIsFocused()
        compose.press(Key.DirectionCenter)
    }

    private fun openPicture() {
        compose.press(Key.DirectionRight, times = 5)
        button("Picture and speed").assertIsFocused()
        compose.press(Key.DirectionCenter)
    }

    private fun openEpisodes(hasPrevious: Boolean = true) {
        compose.press(Key.DirectionLeft, times = if (hasPrevious) 3 else 2)
        button("Episodes").assertIsFocused()
        compose.press(Key.DirectionCenter)
    }

    /** Moves down to the row with [text] and presses OK. */
    private fun choose(text: String) {
        repeat(12) {
            if (compose.onAllNodes(isFocused() and hasText(text)).fetchSemanticsNodes().isEmpty()) compose.press(Key.DirectionDown)
        }
        assertFocusedRow(text)
        compose.press(Key.DirectionCenter)
    }

    private fun selected(type: Int) = player.currentTracks.groups.filter { it.type == type && it.isSelected }
        .map { it.getTrackFormat(0).label ?: it.mediaTrackGroup.id }

    @Test
    fun another_style_leaves_the_focus_in_an_open_panel() {
        start()
        openPicture()
        compose.press(Key.DirectionDown)
        val row = compose.onNode(isFocused()).fetchSemanticsNode().id
        val left = button("Episodes").getBoundsInRoot().left
        runBlocking { videoPlayerStyle.set(PlayerStyle.Floating) }
        compose.runUntil { button("Episodes").getBoundsInRoot().left > left }
        assertEquals(row, compose.onNode(isFocused()).fetchSemanticsNode().id)

        compose.pressBack()
        button("Picture and speed").assertIsFocused()
    }

    // Subtitles

    @Test
    fun subtitles_lists_every_track_and_off() {
        start(text("English"), text("Signs and songs"))
        openSubtitles()

        assertFocusedRow("English")
        row("English").assertIsSelected()
        listOf("Signs and songs", "Off").forEach { row(it).assertIsDisplayed().assert(!isSelected()) }
    }

    @Test
    fun choosing_subtitles_applies_and_the_panel_stays() {
        start(text("English"), text("Signs and songs"))
        openSubtitles()

        choose("Signs and songs")

        assertEquals(listOf("Signs and songs"), selected(C.TRACK_TYPE_TEXT))
        assertFocusedRow("Signs and songs")
        row("Signs and songs").assertIsSelected()
        row("English").assert(!isSelected())
    }

    @Test
    fun subtitles_that_are_off_stay_off() {
        start(text("English"), audio("a", "ja"), audio("b", "en"))
        openSubtitles()
        choose("Off")
        assertEquals(emptyList<String>(), selected(C.TRACK_TYPE_TEXT))
        row("Off").assertIsSelected()

        compose.pressBack()
        compose.press(Key.DirectionRight)
        compose.press(Key.DirectionCenter)
        choose("Audio track")
        choose("English")
        compose.pressBack()
        compose.press(Key.DirectionUp)
        choose("Speed")
        choose("1.5×")

        assertEquals(listOf("b"), selected(C.TRACK_TYPE_AUDIO))
        assertEquals(emptyList<String>(), selected(C.TRACK_TYPE_TEXT))
    }

    @Test
    fun subtitles_can_be_turned_on_again() {
        start(text("English"))
        openSubtitles()
        choose("Off")

        compose.press(Key.DirectionUp)
        compose.press(Key.DirectionCenter)

        assertEquals(listOf("English"), selected(C.TRACK_TYPE_TEXT))
    }

    @Test
    fun without_subtitles_the_panel_says_so() {
        start()
        openSubtitles()

        row("This video has no subtitles").assertIsDisplayed()
        assertFocusedRow("Off")
        row("Off").assertIsSelected()
        row("Size").assertDoesNotExist()
    }

    @Test
    fun a_broken_track_is_no_choice() {
        start(TrackGroup("broken", Format.Builder().setContainerMimeType(MimeTypes.TEXT_VTT).setLabel("English").build()))
        openSubtitles()

        row("This video has no subtitles").assertIsDisplayed()
        row("English").assertDoesNotExist()
        assertFocusedRow("Off")
    }

    @Test
    fun left_and_right_change_the_size_and_the_height() {
        start(text("English"))
        openSubtitles()
        compose.press(Key.DirectionDown, times = 2)
        assertFocusedRow("Size", "100%")

        compose.press(Key.DirectionRight, times = 2)
        assertFocusedRow("Size", "120%")
        compose.press(Key.DirectionLeft)
        assertFocusedRow("Size", "110%")

        compose.press(Key.DirectionDown)
        assertFocusedRow("Raise from bottom", "6%")
        compose.press(Key.DirectionRight)
        assertFocusedRow("Raise from bottom", "7%")

        val style = runBlocking { subtitles.style.first() }
        assertEquals(110 to 7, style.sizePercent to style.raisePercent)
        assertEquals(emptyList<Long>(), player.seeks)
    }

    @Test
    fun subtitles_move_out_from_under_the_panel() {
        start(text("English"))
        openSubtitles()

        val shown = compose.onNodeWithTag(SUBTITLES_TAG).getBoundsInRoot()
        assertEquals(960.dp - TvSizes.PanelWidth, shown.right)

        compose.pressBack()
        assertEquals(960.dp - TvSizes.SafeX, compose.onNodeWithTag(SUBTITLES_TAG).getBoundsInRoot().right)
    }

    @Test
    fun off_is_not_marked_while_the_tracks_are_unknown() {
        start(text("English"))
        player.knowsTracks = false
        openSubtitles()
        row("isn't loaded yet").assertIsDisplayed()
        assertFocusedRow("Off")
        compose.onNode(isSelected()).assertDoesNotExist()

        compose.runOnUiThread { player.knowsTracks = true }
        compose.waitForIdle()
        compose.onNode(isFocused() and isSelected()).assert(hasText("English"))
    }

    @Test
    fun off_is_marked_before_the_tracks_are_known_when_it_was_chosen() {
        start(text("English"))
        player.knowsTracks = false
        openSubtitles()

        compose.press(Key.DirectionCenter)
        row("Off").assertIsSelected()

        compose.runOnUiThread { player.knowsTracks = true }
        compose.waitForIdle()
        row("Off").assertIsSelected()
        assertEquals(emptyList<String>(), selected(C.TRACK_TYPE_TEXT))
    }

    /** Opens the page with every subtitle option from the panel. */
    private fun openStyles() {
        openSubtitles()
        choose("Font, color and edge")
        assertFocusedRow("Size", "100%")
        compose.onNodeWithContentDescription("Preview").assertExists()
    }

    @Test
    fun opens_from_the_player() {
        start(text("English"))
        player.positionMs = 90_000
        openStyles()
        assertEquals(false, player.playWhenReady)
        compose.press(Key.DirectionRight)
        // A panel of that page
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionCenter)
        choose("Bold")
        assertFocusedRow("Font", "Bold")

        compose.pressBack()

        compose.onNodeWithContentDescription("Preview").assertDoesNotExist()
        assertFocusedRow("Font, color and edge")
        row("Size").assert(hasText("110%", substring = true))
        assertEquals(true, player.isPlaying)
        assertEquals(90_000L, player.positionMs)
        assertEquals(1, player.calls.count { it == "prepare" })
        assertEquals(0, player.calls.count { it == "release" || it == "stop" })
        assertEquals(110, runBlocking { subtitles.style.first() }.sizePercent)
        compose.pressBack()
        button("Subtitles").assertIsFocused()
    }

    @Test
    fun a_paused_episode_stays_paused_after_the_styles() {
        start(text("English"))
        compose.press(Key.DirectionCenter)
        openStyles()
        compose.pressBack()
        assertFocusedRow("Font, color and edge")
        assertEquals(false, player.playWhenReady)
    }

    @Test
    fun home_on_the_page_of_the_styles_and_back() {
        start(text("English"))
        openStyles()
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitForIdle()
        assertFocusedRow("Size", "100%")
        assertEquals(false, player.playWhenReady)
        compose.pressBack()
        assertEquals(true, player.isPlaying)
    }

    private fun assertStylesClosed() {
        compose.onNodeWithContentDescription("Preview").assertDoesNotExist()
        assertFocusedRow("Font, color and edge")
    }

    // It would be heard behind the page
    @Test
    fun a_phone_that_plays_closes_the_page_of_the_styles() {
        start(text("English"))
        openStyles()
        compose.runOnUiThread { viewModel.session.player!!.play() }
        compose.waitForIdle()
        assertStylesClosed()
        assertEquals(true, player.isPlaying)

        // Back closes the panel then, and the last command counts
        compose.runOnUiThread { viewModel.session.player!!.pause() }
        compose.pressBack()
        button("Subtitles").assertIsFocused()
        assertEquals(false, player.isPlaying)
    }

    @Test
    fun media_keys_that_play_close_the_page_of_the_styles() {
        start(text("English"))
        openSubtitles()
        choose("Font, color and edge")
        listOf(Key.MediaPlay, Key.MediaPlayPause).forEach { key ->
            assertFocusedRow("Size", "100%")
            // Also from a panel of that page
            compose.press(Key.DirectionDown)
            compose.press(Key.DirectionCenter)
            compose.press(key)
            assertStylesClosed()
            assertEquals(true, player.isPlaying)
            compose.press(Key.DirectionCenter)
        }
    }

    @Test
    fun the_pause_key_on_the_page_of_the_styles_counts() {
        start(text("English"))
        openStyles()
        compose.press(Key.MediaPause)
        assertFocusedRow("Size", "100%")
        compose.pressBack()
        assertStylesClosed()
        assertEquals(false, player.playWhenReady)
    }

    // Android gives a key that nobody took to the last app that played something
    @Test
    fun no_media_key_leaves_the_page_of_the_styles() {
        start(text("English"))
        openStyles()
        listOf(
            KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_MEDIA_REWIND,
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, KeyEvent.KEYCODE_MEDIA_PAUSE,
        ).forEach { code ->
            listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP).forEach { action ->
                assertEquals("$code $action", true, compose.runOnUiThread { compose.activity.dispatchKeyEvent(KeyEvent(action, code)) })
            }
        }
        compose.waitForIdle()
        assertFocusedRow("Size", "100%")
        assertEquals(emptyList<Long>(), player.seeks)
        assertEquals(0, loads.size)

        val pages = actions.backStack.size
        compose.press(Key.MediaStop)
        assertEquals(pages - 1, actions.backStack.size)
    }

    @Test
    fun a_phone_can_stop_the_episode_from_the_page_of_the_styles() {
        start(text("English"))
        openStyles()
        val pages = actions.backStack.size
        compose.runOnUiThread { viewModel.requestLeave() }
        compose.waitForIdle()
        assertEquals(pages - 1, actions.backStack.size)
        assertEquals("release", player.calls.last())
    }

    // Audio

    private fun tracks(vararg groups: TrackGroup, adaptive: Boolean = false) =
        TestPlayer(groups = groups.toList(), adaptive = adaptive).apply { prepare() }.currentTracks

    /** A group with one audio in each of [bitrates]. One below 0 stands for a format this TV can't play. */
    private fun audioFormats(language: String?, label: String?, vararg bitrates: Int) = bitrates.map {
        Format.Builder()
            .setContainerMimeType(MimeTypes.AUDIO_MP4)
            .setSampleMimeType(MimeTypes.AUDIO_AAC.takeIf { _ -> it > 0 })
            .setLanguage(language).setLabel(label).setAverageBitrate(kotlin.math.abs(it))
            .build()
    }

    private fun group(id: String, vararg formats: List<Format>) = TrackGroup(id, *formats.flatMap { it }.toTypedArray())

    private fun summary(options: List<AudioOption>) = options.map { Triple(it.label, it.trackIndices, it.selected) }

    @Test
    fun one_audio_in_several_bitrates_is_one_choice() {
        val japanese = group("a", audioFormats("ja", null, 64_000, 128_000, 256_000))
        val english = group("b", audioFormats("en", null, 64_000, 128_000))
        val options = audioOptions(tracks(japanese, english, adaptive = true))

        assertEquals(
            listOf(Triple("Japanese", listOf(0, 1, 2), true), Triple("English", listOf(0, 1), false)),
            summary(options),
        )
    }

    @Test
    fun different_audio_in_one_group_stays_apart() {
        val mixed = group(
            "a",
            audioFormats("ja", null, 64_000), audioFormats("en", null, 64_000),
            audioFormats("ja", null, 128_000), audioFormats("en", "Commentary", 64_000),
        )
        assertEquals(
            listOf(
                Triple("Japanese", listOf(0, 2), true),
                Triple("English", listOf(1), false),
                Triple("Commentary", listOf(3), false),
            ),
            summary(audioOptions(tracks(mixed, adaptive = true))),
        )
    }

    @Test
    fun one_language_of_two_countries_is_two_choices() {
        val mixed = group("a", audioFormats("pt-BR", null, 64_000), audioFormats("pt-PT", null, 64_000))
        assertEquals(
            listOf("Portuguese (Brazil)", "Portuguese (Portugal)"),
            audioOptions(tracks(mixed, adaptive = true)).map { it.label },
        )
    }

    // A label may say nothing about the language
    @Test
    fun one_label_in_two_languages_is_two_choices() {
        val mixed = group("a", audioFormats("ja", "Stereo", 64_000), audioFormats("en", "Stereo", 64_000))
        assertEquals(
            listOf(Triple("Stereo (Track 1)", listOf(0), true), Triple("Stereo (Track 2)", listOf(1), false)),
            summary(audioOptions(tracks(mixed, adaptive = true))),
        )
    }

    @Test
    fun formats_that_the_tv_cannot_play_are_left_out_of_a_choice() {
        val some = group("a", audioFormats("ja", null, -64_000, 128_000, -192_000, 256_000))
        val none = group("b", audioFormats("en", null, -64_000, -128_000))
        assertEquals(
            listOf(Triple("Japanese", listOf(1, 3), true)),
            summary(audioOptions(tracks(some, none, adaptive = true))),
        )
    }

    @Test
    fun the_same_audio_from_two_groups_can_be_told_apart() {
        val options = audioOptions(tracks(audio("a", "en"), audio("b", "ja"), audio("c", "en")))
        assertEquals(listOf("English (Track 1)", "Japanese", "English (Track 3)"), options.map { it.label })
    }

    @Test
    fun bitrates_alone_are_no_choice_of_audio() {
        start(group("a", audioFormats("ja", null, 64_000, 128_000)), adaptive = true)
        openPicture()
        row("Audio track").assertDoesNotExist()
    }

    @Test
    fun choosing_audio_keeps_all_its_bitrates() {
        start(
            group("a", audioFormats("ja", null, 64_000, 128_000)),
            group("b", audioFormats("en", null, 64_000, -96_000, 128_000)),
            adaptive = true,
        )
        openPicture()
        choose("Audio track")
        choose("English")

        val english = player.currentTracks.groups.single { it.mediaTrackGroup.id == "b" }
        assertEquals(listOf(true, false, true), (0..2).map(english::isTrackSelected))
        compose.onNode(isFocused() and isSelected()).assert(hasText("English"))
        assertEquals(listOf("b"), player.currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO && it.isSelected }.map { it.mediaTrackGroup.id })
    }

    @Test
    fun audio_is_named_by_label_then_language_then_number() {
        assertEquals(
            listOf("Track 1", "Track 2"),
            audioOptions(tracks(video, audio("a"), text("English"), audio("b", "und"))).map { it.label },
        )
        val options = audioOptions(tracks(audio("a", "ja"), audio("b", "en", "Commentary"), audio("c")))
        assertEquals(listOf("Japanese", "Commentary", "Track 3"), options.map { it.label })
        assertEquals(listOf(true, false, false), options.map { it.selected })
        assertEquals(emptyList<AudioOption>(), audioOptions(Tracks.EMPTY))
    }

    @Test
    fun audio_that_the_tv_cannot_play_is_no_choice() {
        val unknown = TrackGroup("c", Format.Builder().setContainerMimeType(MimeTypes.AUDIO_AAC).setLabel("Surround").build())
        assertEquals(listOf("Japanese"), audioOptions(tracks(audio("a", "ja"), unknown)).map { it.label })
    }

    @Test
    fun audio_is_offered_only_when_there_is_a_choice() {
        start(audio("a", "ja"))
        openPicture()
        row("Audio track").assertDoesNotExist()
    }

    @Test
    fun choosing_audio_applies() {
        start(audio("a"), audio("b"))
        openPicture()
        choose("Audio track")
        compose.onNode(isFocused() and isSelected()).assert(hasText("Track 1"))

        choose("Track 2")
        assertEquals(listOf("b"), selected(C.TRACK_TYPE_AUDIO))

        compose.pressBack()
        assertFocusedRow("Audio track", "Track 2")
    }

    // Picture and speed

    @Test
    fun speed_starts_at_1_and_changes_at_once() {
        start()
        openPicture()
        assertFocusedRow("Picture size", "Fit")
        choose("Speed")
        compose.onNode(isFocused() and isSelected()).assert(hasText("1×"))

        choose("1.5×")
        assertEquals(1.5f, player.playbackParameters.speed)
        assertFocusedRow("1.5×")

        compose.pressBack()
        assertFocusedRow("Speed", "1.5×")
        compose.pressBack()
        assertNoPanel("Speed")
        button("Picture and speed").assertIsFocused()
    }

    @Test
    fun the_picture_can_fill_the_screen() {
        start()
        // 4:3 on a screen of 960 x 540
        compose.runOnUiThread { player.picture = VideoSize(1_440, 1_080) }
        openPicture()
        choose("Picture size")
        assertFocusedRow("Fit")
        assertEquals(720 to 540, pictureOnScreen())

        choose("Fill")
        assertEquals(960 to 720, pictureOnScreen())
        choose("Stretch")
        assertEquals(960 to 540, pictureOnScreen())

        compose.pressBack()
        assertFocusedRow("Picture size", "Stretch")
    }

    /** The size of what the video is drawn on. */
    private fun pictureOnScreen(): Pair<Int, Int> = compose.runOnIdle {
        fun View.surfaces(): List<SurfaceView> = when (this) {
            is SurfaceView -> listOf(this)
            is ViewGroup -> (0 until childCount).flatMap { getChildAt(it).surfaces() }
            else -> emptyList()
        }
        compose.activity.window.decorView.surfaces().single().let { it.width to it.height }
    }

    // Episodes

    @Test
    fun episodes_opens_on_the_one_that_plays() {
        watched.value = listOf(ChapterWatched("https://hoshi.example/lantern/1", "Part 1", "https://hoshi.example/lantern"))
        start()
        openEpisodes()

        assertFocusedRow("Part 2", "Playing")
        compose.onNode(hasText("Part 1") and hasText("Watched")).assertExists()
        compose.onNode(hasText("Part 3") and hasText("Watched")).assertDoesNotExist()
        // The newest first, as Details
        compose.press(Key.DirectionUp)
        assertFocusedRow("Part 3")
    }

    @Test
    fun episodes_of_a_long_show_open_on_the_one_that_plays() {
        start(show = showOf(1_000), number = 371)
        openEpisodes()

        assertFocusedRow("Part 371", "Playing")
        compose.onNode(isFocused()).assertIsDisplayed()
        compose.press(Key.DirectionDown)
        assertFocusedRow("Part 370")
        compose.press(Key.DirectionUp, times = 2)
        assertFocusedRow("Part 372")
    }

    @Test
    fun another_episode_stops_this_one_and_then_loads() {
        start()
        openEpisodes()
        compose.press(Key.DirectionDown)
        assertFocusedRow("Part 1")

        compose.press(Key.DirectionCenter)
        compose.runUntil { loads.isNotEmpty() }

        assertEquals(listOf("Part 1" to "stop"), loads)
        row("Playing").assertDoesNotExist()
    }

    @Test
    fun the_playing_episode_only_closes_the_panel() {
        start()
        openEpisodes()
        compose.press(Key.DirectionCenter)

        row("Playing").assertDoesNotExist()
        button("Episodes").assertIsFocused()
        assertEquals(true, player.isPlaying)
        assertEquals(emptyList<Any>(), loads)
    }

    @Test
    fun without_a_known_show_there_are_no_episodes_and_no_server() {
        start(knowsShow = false)
        openEpisodes(hasPrevious = false)
        row("Open the show again").assertIsDisplayed()
        compose.pressBack()
        button("Episodes").assertIsFocused()

        compose.press(Key.DirectionRight, times = 6)
        compose.press(Key.DirectionCenter)
        row("Picture size").assertExists()
        row("Server").assertDoesNotExist()
    }

    @Test
    fun server_loads_the_same_episode_again() {
        start()
        openPicture()
        row("Vidwave 1080p").assertExists()
        choose("Server")
        compose.runUntil { loads.isNotEmpty() }

        assertEquals(listOf("Part 2" to "stop"), loads)
        assertNoPanel("Server")
    }

    // The bars, the keys and the end

    @Test
    fun the_bars_stay_while_a_panel_is_open() {
        start()
        openSubtitles()
        compose.mainClock.advanceTimeBy(20_000)
        compose.waitForIdle()
        button("Episodes").assertExists()

        compose.pressBack()
        button("Subtitles").assertIsFocused()
        compose.mainClock.advanceTimeBy(6_000)
        compose.waitForIdle()
        button("Episodes").assertDoesNotExist()
    }

    @Test
    fun a_panel_opened_with_down_closes_to_the_video_alone() {
        start()
        compose.pressBack()
        compose.press(Key.DirectionDown)
        assertFocusedRow("Part 2")
        button("Subtitles").assertDoesNotExist()

        compose.pressBack()

        button("Subtitles").assertDoesNotExist()
        button("Video").assertIsFocused()
        assertEquals(2, actions.backStack.size)
    }

    // The list would run away under the key
    @Test
    fun holding_down_only_opens_the_panel() {
        start(show = showOf(20), number = 10)
        compose.pressBack()
        compose.onNode(isRoot()).performKeyInput {
            keyDown(Key.DirectionDown)
            advanceEventTime(3_000)
            keyUp(Key.DirectionDown)
        }
        compose.waitForIdle()
        assertFocusedRow("Part 10")

        compose.press(Key.DirectionDown)
        assertFocusedRow("Part 9")
        compose.onNode(isRoot()).performKeyInput {
            keyDown(Key.DirectionDown)
            advanceEventTime(700)
            keyUp(Key.DirectionDown)
        }
        compose.waitForIdle()
        // Its next press may be held as usual
        compose.onNode(isFocused()).assert(!hasText("Part 9") and !hasText("Part 8"))
    }

    @Test
    fun media_keys_work_in_a_panel_and_the_others_belong_to_it() {
        start()
        compose.pressBack()
        compose.press(Key.DirectionDown)

        compose.press(Key.MediaPause)
        assertEquals(false, player.playWhenReady)
        assertFocusedRow("Part 2")
        compose.press(Key.MediaPlay)
        assertEquals(true, player.isPlaying)

        compose.press(Key.DirectionRight)
        compose.press(Key.DirectionLeft)
        assertEquals(emptyList<Long>(), player.seeks)
        assertFocusedRow("Part 2")

        compose.press(Key.MediaStop)
        assertEquals(1, actions.backStack.size)
        assertTrue("release" in player.calls)
    }

    // Part 3 is the last one
    @Test
    fun the_end_closes_the_player_with_its_panel() {
        start(number = 3)
        openEpisodes()

        compose.runOnUiThread { player.changeTo(Player.STATE_ENDED) }
        compose.waitForIdle()

        assertEquals(1, actions.backStack.size)
    }

    // Up next

    /** The video goes on to its last 30 seconds. */
    private fun reachTheLast30Seconds() {
        player.positionMs = 570_000
        // Otherwise the test would wait for the countdown, like for every other animation
        compose.mainClock.autoAdvance = false
        compose.passTime(1_000)
    }

    @Test
    fun autoplay_is_turned_off_and_on_in_the_open_panel() {
        start()
        openPicture()
        choose("Autoplay next episode")
        assertFocusedRow("Autoplay next episode", "Off")
        assertEquals(false, autoplays())

        compose.press(Key.DirectionCenter)
        assertFocusedRow("Autoplay next episode", "On")
        assertEquals(true, autoplays())
    }

    @Test
    fun turning_autoplay_off_in_a_panel_means_no_card_after_it() {
        start()
        openPicture()
        reachTheLast30Seconds()
        compose.mainClock.autoAdvance = true
        choose("Autoplay next episode")

        compose.pressBack()

        compose.onNodeWithText("Up next").assertDoesNotExist()
        button("Picture and speed").assertIsFocused()
    }

    @Test
    fun the_card_waits_for_the_panel_to_close() {
        start()
        openPicture()
        reachTheLast30Seconds()
        compose.runOnUiThread { player.changeTo(Player.STATE_ENDED) }
        compose.passTime(60_000)
        compose.onNodeWithText("Up next").assertDoesNotExist()
        assertFocusedRow("Picture size")

        compose.pressBack()
        compose.passTime(1_000)

        assertFocusedRow("Play now")
        compose.onNodeWithText("Part 3").assertExists()
        assertEquals(emptyList<Any>(), loads)
        compose.passTime(8_000)
        assertEquals(emptyList<Any>(), loads)
        compose.passTime(2_000)
        compose.runUntil { loads.isNotEmpty() }
        assertEquals(listOf("Part 3" to "stop"), loads)
    }

    @Test
    fun subtitles_end_left_of_the_card() {
        start(text("English"))
        reachTheLast30Seconds()

        val card = compose.onNodeWithTag(UP_NEXT_TAG).getBoundsInRoot()
        assertEquals(960.dp - 48.dp, card.right)
        assertEquals(960.dp - 48.dp - 360.dp, card.left)
        assertEquals(540.dp - 36.dp, card.bottom)
        assertTrue(compose.onNodeWithTag(SUBTITLES_TAG).getBoundsInRoot().right < card.left)
        button("Episodes").assertDoesNotExist()
    }

    @Test
    fun a_video_paused_in_a_panel_keeps_its_bars_until_it_plays_again() {
        start()
        openPicture()
        reachTheLast30Seconds()
        compose.press(Key.MediaPause)
        compose.passTime(300)

        compose.pressBack()
        compose.passTime(1_000)
        compose.onNodeWithText("Up next").assertDoesNotExist()
        button("Picture and speed").assertIsFocused()

        compose.press(Key.MediaPlay)
        compose.passTime(1_000)
        assertFocusedRow("Play now")
        // It stays from then on
        compose.press(Key.MediaPause)
        compose.passTime(1_000)
        assertFocusedRow("Play now")
    }

    @Test
    fun turning_autoplay_off_after_the_end_keeps_the_panel_open() {
        start()
        openPicture()
        compose.runOnUiThread { player.changeTo(Player.STATE_ENDED) }
        choose("Autoplay next episode")
        compose.waitForIdle()

        assertFocusedRow("Autoplay next episode", "Off")
        assertEquals(2, actions.backStack.size)

        compose.pressBack()
        compose.waitForIdle()
        assertEquals(1, actions.backStack.size)
        assertEquals(emptyList<Any>(), loads)
    }
}
