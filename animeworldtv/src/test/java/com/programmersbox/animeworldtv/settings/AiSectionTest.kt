package com.programmersbox.animeworldtv.settings

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.datastore.core.DataStore
import com.programmersbox.anime.shared.VideoScreen
import com.programmersbox.anime.shared.episodeload.EpisodeLoader
import com.programmersbox.animeworldtv.ai.NoAiText
import com.programmersbox.animeworldtv.ai.TvAi
import com.programmersbox.animeworldtv.ai.TvModelPicker
import com.programmersbox.animeworldtv.downloads.DownloadDrive
import com.programmersbox.animeworldtv.home.TvHome
import com.programmersbox.animeworldtv.player.TestPreferences
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.animeworldtv.runUntil
import com.programmersbox.animeworldtv.settings.sections.AiSection
import com.programmersbox.animeworldtv.settings.sections.deleteText
import com.programmersbox.animeworldtv.settings.sections.downloadText
import com.programmersbox.animeworldtv.setup.TvFront
import com.programmersbox.animeworldtv.ui.TvTheme
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.Settings
import com.programmersbox.datastore.SettingsSerializer
import com.programmersbox.datastore.otakuDataStore
import com.programmersbox.kmpuiviews.domain.TranslationModel
import com.programmersbox.kmpuiviews.domain.TranslationModelHandler
import com.programmersbox.kmpuiviews.domain.aimodel.AiModelId
import com.programmersbox.kmpuiviews.domain.aimodel.DeviceSpecs
import com.programmersbox.kmpuiviews.domain.aimodel.DownloadError
import com.programmersbox.kmpuiviews.domain.aimodel.DownloadState
import com.programmersbox.kmpuiviews.domain.aimodel.ModelCatalog
import com.programmersbox.kmpuiviews.domain.aimodel.ModelPickerActions
import com.programmersbox.kmpuiviews.domain.aimodel.ModelTile
import com.programmersbox.kmpuiviews.domain.aimodel.ModelTiles
import com.programmersbox.kmpuiviews.domain.aimodel.RunMode
import com.programmersbox.kmpuiviews.domain.aimodel.TileState
import com.programmersbox.kmpuiviews.domain.aitext.AiToggle
import com.programmersbox.kmpuiviews.domain.aitext.DataStoreAiSettings
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.presentation.settings.ai.AiSettingsViewModel
import com.programmersbox.kmpuiviews.utils.LocalNav3Actions
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import com.programmersbox.supabaseintegration.sync.ConnectivityMonitor
import dev.jordond.connectivity.Connectivity
import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.compose.KoinIsolatedContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class AiSectionTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val stored = MutableStateFlow(SettingsSerializer().defaultValue)
    private val settings = NewSettingsHandling(object : DataStore<Settings> {
        override val data = stored
        override suspend fun updateData(transform: suspend (Settings) -> Settings) = transform(stored.value).also { stored.value = it }
    })
    private val aiSettings by lazy { DataStoreAiSettings(DataStoreHandling()) }
    private val notifier = DefaultInAppNotifier()
    private var memory = 3_800_000_000L
    private var is64Bit = true
    private var loads = true
    private var partialBytes = 0L
    private val front = Navigation3Actions(TvHome)
    private var hasTranslator = false
    private var freeBytes = 6_000_000_000L
    private val online = MutableStateFlow<Connectivity.Status>(Connectivity.Status.Connected(metered = false))

    /** How often the section asked for the models. */
    private var viewModels = 0

    /** What the shared code does with the models. */
    private val models = object : ModelPickerActions {
        val states = MutableStateFlow(AiModelId.entries.filter { it != AiModelId.Nano }.associateWith<AiModelId, TileState> { TileState.NotSetUp })
        val inUse = MutableStateFlow<AiModelId?>(null)
        val downloads = MutableStateFlow(emptyMap<AiModelId, DownloadState>())
        val calls = mutableListOf<String>()

        override val tiles = combine(states, inUse) { states, inUse ->
            ModelTiles(
                states.map { (id, state) ->
                    ModelTile(
                        id = id,
                        name = if (id == AiModelId.Qwen3Light) "Qwen3 Light" else id.name,
                        sizeBytes = ModelCatalog.spec(id)?.sizeBytes,
                        state = state,
                        inUse = id == inUse,
                        recommended = id == AiModelId.Qwen3Light,
                        mayNotRun = true,
                    )
                }
            )
        }

        fun set(state: TileState, download: DownloadState? = null) {
            states.update { it + (AiModelId.Qwen3Light to state) }
            downloads.value = download?.let { mapOf(AiModelId.Qwen3Light to it) }.orEmpty()
        }

        override fun download(id: AiModelId, allowMetered: Boolean) {
            calls += "download $id metered=$allowMetered"
        }

        override fun retry(id: AiModelId) {
            calls += "retry $id"
        }

        override fun cancel(id: AiModelId) {
            calls += "cancel $id"
        }

        override fun isMetered() = error("Android says a cable is metered")
        override suspend fun use(id: AiModelId) = Unit
        override suspend fun remove(id: AiModelId) {
            calls += "remove $id"
        }

        override suspend fun check(id: AiModelId, mode: RunMode) = Unit
        override fun import(file: PlatformFile) = Unit
        override fun dismissError(id: AiModelId) {
            calls += "dismiss $id"
        }
    }

    private val translator = object : TranslationModelHandler {
        override val isAvailable get() = hasTranslator
        override val models = MutableStateFlow(emptyList<TranslationModel>())
        override suspend fun refresh() = Unit
        override fun download(code: String) = Unit
        override fun cancelDownload(code: String) = Unit
        override suspend fun delete(codes: Set<String>) = Unit
    }

    @Before
    fun setUp() {
        otakuDataStore = TestPreferences()
    }

    private fun show() {
        val ai = TvAi(DeviceSpecs(memory, is64Bit)) { if (!loads) throw UnsatisfiedLinkError() }
        val connectivity = object : ConnectivityMonitor {
            override val isOnline = online
        }
        val picker = TvModelPicker(
            all = models,
            downloads = models.downloads,
            ai = ai,
            connectivity = connectivity,
            partialBytes = { partialBytes },
            ownStorage = { DownloadDrive("", "This TV", File("/"), freeBytes, 8_000_000_000) },
            notifier = notifier,
            scope = CoroutineScope(Dispatchers.Unconfined),
        )
        val koin = koinApplication {
            modules(module {
                single { settings }
                single { DataStoreHandling() }
                single { ai }
                single<ConnectivityMonitor> { connectivity }
                single { TvFront(front, EpisodeLoader()) }
                single<TranslationModelHandler> { translator }
                single<InAppNotifier> { notifier }
                viewModel {
                    viewModels++
                    AiSettingsViewModel(aiSettings, NoAiText, picker)
                }
            })
        }
        compose.setContent {
            KoinIsolatedContext(koin) {
                CompositionLocalProvider(LocalNav3Actions provides Navigation3Actions(TvHome)) {
                    TvTheme { SettingsScreen(mapOf(SettingsSection.Ai to AiSection)) }
                }
            }
        }
        waitForFocus("AI and translation")
        compose.press(Key.DirectionRight)
    }

    private fun row(text: String) = compose.onNode(hasText(text) and hasClickAction())
    private fun exists(text: String) = compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
    private fun waitForFocus(text: String) = compose.runUntil {
        compose.onAllNodes(hasText(text) and isFocused()).fetchSemanticsNodes().isNotEmpty()
    }

    private fun waitForText(text: String) = compose.runUntil { exists(text) }
    private fun ok() = compose.press(Key.DirectionCenter)
    private fun down(times: Int = 1) = compose.press(Key.DirectionDown, times)
    private fun messages() = notifier.banners.value.map { it.title }

    private fun assertNoAi() {
        show()
        waitForFocus("On-device AI")
        row("On-device AI").assert(hasText("Needs a TV with 4 GB memory"))
        row("AI and translation").assert(hasText("Not on this TV"))
        down()
        waitForFocus("On-device AI")
        ok()
        assertFalse(exists("Qwen3"))
        assertFalse(exists("Use AI features"))
        assertEquals(0, viewModels)
        assertEquals(emptyList<String>(), models.calls)
    }

    @Test
    fun not_on_a_small_tv() {
        memory = 3_499_999_999
        assertNoAi()
    }

    @Test
    fun only_translation_on_a_small_tv() {
        memory = 3_499_999_999
        hasTranslator = true
        show()
        waitForFocus("On-device AI")
        row("AI and translation").assert(hasText("Translation only"))
    }

    @Test
    fun not_on_a_32_bit_system() {
        memory = 8_000_000_000
        is64Bit = false
        assertNoAi()
    }

    @Test
    fun not_when_the_library_does_not_load() {
        loads = false
        show()
        waitForFocus("On-device AI")
        row("On-device AI").assert(hasText("The AI models don't run on this TV"))
        assertFalse(exists("4 GB"))
        row("AI and translation").assert(hasText("Not on this TV"))
    }

    @Test
    fun a_test_waits_for_the_end_of_an_episode() {
        show()
        waitForFocus("Use AI features")
        row("AI and translation").assert(hasText("On"))
        models.set(TileState.Checking, DownloadState.Checking)
        waitForText("Testing it")
        front.navigate(VideoScreen("https://videos.example/1.mp4", "Part 1", true, ""))
        waitForText("Waits for the end of the episode")
        assertFalse(exists("Testing it"))
        front.popBackStack()
        waitForText("Testing it")
    }

    @Test
    fun a_download_without_a_network() {
        show()
        waitForFocus("Use AI features")
        online.value = Connectivity.Status.Disconnected
        models.set(TileState.WaitingForWifi, DownloadState.WaitingForWifi)
        waitForText("Waiting for a network")
        assertFalse(exists("isn't metered"))
        online.value = Connectivity.Status.Connected(metered = true)
        waitForText("Waiting for a network that isn't metered")
    }

    @Test
    fun the_model() {
        show()
        waitForFocus("Use AI features")
        down()
        waitForFocus("Qwen3 Light")
        // The larger one needs more memory, and there is no file to choose
        assertFalse(exists("Own"))
        assertEquals(1, compose.onAllNodes(hasText("Qwen3", substring = true) and hasClickAction()).fetchSemanticsNodes().size)
        row("Qwen3 Light").assert(hasText("682 MB", substring = true))
        ok()
        waitForFocus("Download")
        ok()
        compose.runUntil { models.calls.isNotEmpty() }
        assertEquals(listOf("download Qwen3Light metered=false"), models.calls)

        models.set(TileState.Downloading(171_745_280, 343_490_560), DownloadState.Running(171_745_280, 343_490_560))
        waitForText("50%")
        waitForFocus("Qwen3 Light")
        ok()
        waitForFocus("Cancel download")
        ok()
        assertEquals("cancel Qwen3Light", models.calls.last())

        // Its page may be closed by then
        models.set(TileState.Failed(DownloadError.BadFile), DownloadState.Failed(DownloadError.BadFile))
        compose.runUntil { messages().isNotEmpty() }
        assertEquals(listOf("The AI model wasn't downloaded"), messages())
        waitForText("The downloaded file was damaged")

        models.inUse.value = AiModelId.Qwen3Light
        models.set(TileState.Ready(slower = false))
        waitForText("In use")
        ok()
        waitForFocus("Delete")
        ok()
        waitForFocus("Cancel")
        assertFalse(models.calls.any { it.startsWith("remove") })
        down()
        ok()
        compose.runUntil { models.calls.last() == "remove Qwen3Light" }
        waitForFocus("Qwen3 Light")
    }

    @Test
    fun a_size_that_is_not_known_is_left_out() {
        val end = "The download goes on when you leave this page."
        assertEquals("Downloads 1 GB and takes 2 GB of the TV's storage in all. $end", downloadText("1 GB", "2 GB"))
        assertEquals("Downloads 1 GB. $end", downloadText("1 GB", null))
        assertEquals(end, downloadText(null, null))
        assertEquals("This frees up to 2 GB. You can download it again.", deleteText("2 GB"))
        assertEquals("You can download it again.", deleteText(null))
    }

    @Test
    fun a_large_tv_has_both_models() {
        memory = 7_500_000_000
        show()
        waitForFocus("Use AI features")
        assertEquals(2, compose.onAllNodes(hasText("Qwen3", substring = true) and hasClickAction()).fetchSemanticsNodes().size)
        assertFalse(exists("Own"))
    }

    @Test
    fun a_metered_network_asks_first() {
        online.value = Connectivity.Status.Connected(metered = true)
        show()
        waitForFocus("Use AI features")
        down()
        ok()
        waitForFocus("Download")
        ok()
        waitForText("Your connection may charge for data")
        assertEquals(emptyList<String>(), models.calls)
        compose.pressBack()
        waitForFocus("Qwen3 Light")
        assertEquals(emptyList<String>(), models.calls)
        ok()
        waitForFocus("Download")
        ok()
        waitForText("Your connection may charge for data")
        waitForFocus("Wait for another network")
        ok()
        compose.runUntil { models.calls.isNotEmpty() }
        assertEquals(listOf("download Qwen3Light metered=false"), models.calls)
        waitForFocus("Qwen3 Light")

        models.set(TileState.WaitingForWifi, DownloadState.WaitingForWifi)
        waitForText("Waiting for a network that isn't metered")
        ok()
        waitForFocus("Download now")
        ok()
        compose.runUntil { models.calls.size == 2 }
        assertEquals("download Qwen3Light metered=true", models.calls.last())
    }

    // 682 MB for the model, and 500 MB that every download leaves
    @Test
    fun the_drive_needs_space_for_the_model_and_its_cache() {
        freeBytes = 1_100_000_000
        show()
        waitForFocus("Use AI features")
        down()
        ok()
        waitForFocus("Download")
        ok()
        compose.runUntil { messages().isNotEmpty() }
        assertEquals(listOf("Not enough space"), messages())
        assertEquals(emptyList<String>(), models.calls)
    }

    @Test
    fun what_is_downloaded_already_needs_no_space() {
        freeBytes = 1_100_000_000
        partialBytes = 100_000_000
        show()
        waitForFocus("Use AI features")
        down()
        ok()
        waitForFocus("Download")
        ok()
        compose.runUntil { models.calls.isNotEmpty() || messages().isNotEmpty() }
        assertEquals(listOf("download Qwen3Light metered=false"), models.calls)
    }

    @Test
    fun features() {
        show()
        waitForFocus("Use AI features")
        // They do nothing without a model
        assertFalse(exists("Short summary"))
        models.inUse.value = AiModelId.Qwen3Light
        models.set(TileState.Ready(slower = false))
        waitForText("Short summary")
        val shown = listOf("Short summary", "Describe to search", "Mood suggestions", "Suggested lists", "List suggestions", "Error explanations")
        shown.forEach { title ->
            repeat(10) { if (compose.onAllNodes(hasText(title) and isFocused()).fetchSemanticsNodes().isEmpty()) down() }
            row(title).assertIsOn()
        }
        ok()
        compose.runUntil { runBlocking { aiSettings.disabled.first() } == setOf(AiToggle.ErrorExplanations) }
        row("Error explanations").assertIsOff()
        // The model gets facts wrong, there is no reader here, and nothing to write longer texts with
        listOf("Update summary", "AI summary", "Chapter recap", "Writing tools").forEach { assertFalse(it, exists(it)) }

        compose.press(Key.DirectionUp, times = 10)
        waitForFocus("Use AI features")
        ok()
        compose.runUntil { !exists("Short summary") }
        assertFalse(runBlocking { aiSettings.enabled.first() })
        // Or its files would stay for good
        assertTrue(exists("Qwen3 Light"))
    }

    @Test
    fun translate_to() {
        memory = 2_000_000_000
        hasTranslator = true
        show()
        waitForFocus("On-device AI")
        down()
        waitForFocus("Translate descriptions to")
        row("Translate descriptions to").assert(hasText("English"))
        ok()
        waitForFocus("English")
        compose.press(Key.DirectionDown)
        waitForFocus("Esperanto")
        ok()
        waitForFocus("Translate descriptions to")
        row("Translate descriptions to").assert(hasText("Esperanto"))
        // What the "Translate" of Details reads
        assertEquals("eo", runBlocking { settings.translationTargetLanguage.get() })
    }
}
