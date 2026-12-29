package com.programmersbox.animeworldtv.shell

import android.app.Application
import android.content.pm.PackageInfo
import android.graphics.Bitmap
import android.os.Bundle
import android.os.Looper
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.navigation3.runtime.NavKey
import androidx.startup.AppInitializer
import androidx.startup.Initializer
import com.programmersbox.anime.shared.StorageHolder
import com.programmersbox.anime.shared.VideoScreen
import com.programmersbox.anime.shared.downloads.DownloadQueueSource
import com.programmersbox.anime.shared.episodeload.EpisodeAction
import com.programmersbox.anime.shared.episodeload.EpisodeLoadDecision
import com.programmersbox.anime.shared.episodeload.EpisodeLoadStep
import com.programmersbox.anime.shared.episodeload.EpisodeLoader
import com.programmersbox.anime.shared.link.LinkExtension
import com.programmersbox.anime.shared.link.LinkInvite
import com.programmersbox.anime.shared.link.openAsPhone
import com.programmersbox.anime.shared.link.OpenResult
import com.programmersbox.anime.shared.link.MatchRequest
import com.programmersbox.anime.shared.link.MatchConfirmed
import com.programmersbox.anime.shared.link.LinkMode
import com.programmersbox.anime.shared.link.LINK_PATH
import com.programmersbox.anime.shared.link.LinkStatus
import com.programmersbox.anime.shared.link.LinkedTvs
import com.programmersbox.anime.shared.link.OpenTv
import com.programmersbox.anime.shared.link.SetupEnd
import com.programmersbox.anime.shared.link.SetupOffer
import com.programmersbox.anime.shared.link.SetupStart
import com.programmersbox.anime.shared.link.SetupStatus
import com.programmersbox.anime.shared.link.TvFinder
import com.programmersbox.anime.shared.link.TvLink
import com.programmersbox.anime.shared.subtitles.InMemorySubtitleSettingsRepository
import com.programmersbox.anime.shared.subtitles.SubtitleSettingsRepository
import com.programmersbox.anime.shared.videoplayer.PlayerStyle
import com.programmersbox.anime.shared.videoplayer.streamPositions
import com.programmersbox.anime.shared.videoplayer.videoPlayerStyle
import com.programmersbox.animeworldtv.GenericAnimeTv
import com.programmersbox.animeworldtv.about.TestDownloads
import com.programmersbox.animeworldtv.about.WantedUpdate
import com.programmersbox.animeworldtv.about.release
import com.programmersbox.animeworldtv.about.testNotes
import com.programmersbox.animeworldtv.account.TestSync
import com.programmersbox.animeworldtv.about.testUpdates
import com.programmersbox.animeworldtv.ai.NoAiText
import com.programmersbox.animeworldtv.ai.TestAi
import com.programmersbox.animeworldtv.ai.TvAi
import com.programmersbox.animeworldtv.details.StartEpisode
import com.programmersbox.animeworldtv.details.TitleEdits
import com.programmersbox.animeworldtv.downloads.DownloadsViewModel
import com.programmersbox.animeworldtv.downloads.EpisodeFiles
import com.programmersbox.animeworldtv.downloads.FilesContext
import com.programmersbox.animeworldtv.extensions.ExtensionInstalls
import com.programmersbox.animeworldtv.extensions.ReposViewModel
import com.programmersbox.animeworldtv.extensions.remoteItem
import com.programmersbox.animeworldtv.hold
import com.programmersbox.animeworldtv.home.HomeViewModel
import com.programmersbox.animeworldtv.home.TvHome
import com.programmersbox.animeworldtv.library.TestWork
import com.programmersbox.animeworldtv.link.LinkServer
import com.programmersbox.animeworldtv.link.LinkServerTest
import com.programmersbox.animeworldtv.link.LinkTyping
import com.programmersbox.animeworldtv.link.LinkedPhones
import com.programmersbox.animeworldtv.link.LinkedPhonesKey
import com.programmersbox.animeworldtv.link.PlayerRemote
import com.programmersbox.animeworldtv.link.readInvite
import com.programmersbox.animeworldtv.onboarding.OnboardingKey
import com.programmersbox.animeworldtv.onboarding.OnboardingStep
import com.programmersbox.animeworldtv.onboarding.OnboardingSteps
import com.programmersbox.animeworldtv.onboarding.TvOnboarding
import com.programmersbox.animeworldtv.passTime
import com.programmersbox.animeworldtv.player.TestPlayer
import com.programmersbox.animeworldtv.player.TestPreferences
import com.programmersbox.animeworldtv.player.TvPlayerViewModel
import com.programmersbox.animeworldtv.player.WatchLog
import com.programmersbox.animeworldtv.player.idleReadMarker
import com.programmersbox.animeworldtv.player.testContinueWatchingLog
import com.programmersbox.animeworldtv.player.testUpscaling
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.animeworldtv.runUntil
import com.programmersbox.animeworldtv.settings.PlayerStyleKey
import com.programmersbox.animeworldtv.settings.SettingsSection
import com.programmersbox.animeworldtv.settings.SubtitleStyleKey
import com.programmersbox.animeworldtv.setup.ExtensionInstaller
import com.programmersbox.animeworldtv.setup.ExtensionSetup
import com.programmersbox.animeworldtv.setup.SetupPages
import com.programmersbox.animeworldtv.setup.SetupPairKey
import com.programmersbox.animeworldtv.setup.SetupReceiver
import com.programmersbox.animeworldtv.setup.SetupRestore
import com.programmersbox.animeworldtv.setup.SetupStepsKey
import com.programmersbox.animeworldtv.setup.TvFront
import com.programmersbox.animeworldtv.setup.TvUse
import com.programmersbox.animeworldtv.setup.WelcomeKey
import com.programmersbox.animeworldtv.setup.isFinished
import com.programmersbox.animeworldtv.titles.TestLists
import com.programmersbox.animeworldtv.titles.TitlesViewModel
import com.programmersbox.animeworldtv.titles.noListFit
import com.programmersbox.animeworldtv.ui.TvAppearance
import com.programmersbox.animeworldtv.ui.TvCardSize
import com.programmersbox.animeworldtv.ui.TvColors
import com.programmersbox.animeworldtv.ui.TvThemeColor
import com.programmersbox.animeworldtv.ui.tvCardSize
import com.programmersbox.animeworldtv.ui.tvColors
import com.programmersbox.animeworldtv.ui.tvThemeColor
import com.programmersbox.animeworldtv.updates.UpdatesViewModel
import com.programmersbox.datastore.ColorBlindnessType
import com.programmersbox.datastore.ColorVisionMode
import com.programmersbox.animeworldtv.setup.testJsImporter
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.PlatformDataStoreHandling
import com.programmersbox.datastore.Settings
import com.programmersbox.datastore.otakuDataStore
import com.programmersbox.favoritesdatabase.ActivityDao
import com.programmersbox.favoritesdatabase.BlurHashDao
import com.programmersbox.favoritesdatabase.ContinueWatching
import com.programmersbox.favoritesdatabase.HeatMapDao
import com.programmersbox.favoritesdatabase.HistoryDao
import com.programmersbox.favoritesdatabase.IncognitoSource
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.favoritesdatabase.NoteItem
import com.programmersbox.favoritesdatabase.NotesDao
import com.programmersbox.kmpextensionloader.SourceLoader
import com.programmersbox.kmpmodels.ExampleService
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpExternalCustomApiServicesCatalog
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpmodels.KmpRemoteSources
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.KmpStorage
import com.programmersbox.kmpmodels.NativeCatalogs
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.BuildType
import com.programmersbox.kmpuiviews.DateTimeFormatHandler
import com.programmersbox.kmpuiviews.KmpGenericInfo
import com.programmersbox.kmpuiviews.OtakuWorldCatalog
import com.programmersbox.kmpuiviews.SystemAlerter
import com.programmersbox.kmpuiviews.domain.AppUpdate
import com.programmersbox.kmpuiviews.domain.AppUpdateRepository
import com.programmersbox.kmpuiviews.domain.AppUpdateStatusStore
import com.programmersbox.kmpuiviews.domain.TranslationHandler
import com.programmersbox.kmpuiviews.domain.TranslationModelHandler
import com.programmersbox.kmpuiviews.domain.aimodel.AiNotices
import com.programmersbox.kmpuiviews.domain.aimodel.AiSettingsMigration
import com.programmersbox.kmpuiviews.domain.aimodel.DeviceSpecs
import com.programmersbox.kmpuiviews.domain.aitext.AiFeature
import com.programmersbox.kmpuiviews.domain.aitext.AiText
import com.programmersbox.kmpuiviews.domain.aitext.DataStoreAiSettings
import com.programmersbox.kmpuiviews.domain.dailyoverview.DailyOverviewSettings
import com.programmersbox.kmpuiviews.domain.moodtags.MoodRepository
import com.programmersbox.kmpuiviews.domain.updatecheck.UpdateCheckReportStore
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.details.DetailsViewModel
import com.programmersbox.kmpuiviews.presentation.details.TldrCache
import com.programmersbox.kmpuiviews.presentation.favorite.FavoriteViewModel
import com.programmersbox.kmpuiviews.presentation.globalsearch.GlobalSearchViewModel
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.presentation.notes.DetailsNotesViewModel
import com.programmersbox.kmpuiviews.presentation.notifications.NotificationScreenViewModel
import com.programmersbox.kmpuiviews.presentation.notifications.UpdateSummaryCache
import com.programmersbox.kmpuiviews.presentation.onboarding.motion.LocalColorSweep
import com.programmersbox.kmpuiviews.presentation.recent.RecentViewModel
import com.programmersbox.kmpuiviews.presentation.releasenotes.update.AppUpdateViewModel
import com.programmersbox.kmpuiviews.presentation.settings.extensions.CatalogUi
import com.programmersbox.kmpuiviews.presentation.settings.extensions.ExtensionListViewModel
import com.programmersbox.kmpuiviews.presentation.settings.extensions.ExtensionShareHandler
import com.programmersbox.kmpuiviews.presentation.settings.notifications.NotificationSettingsViewModel
import com.programmersbox.kmpuiviews.releasenotes.ReleaseNotesBuildInfo
import com.programmersbox.kmpuiviews.repository.BookmarkRepository
import com.programmersbox.kmpuiviews.repository.CurrentSourceRepository
import com.programmersbox.kmpuiviews.repository.DownloadAndInstallState
import com.programmersbox.kmpuiviews.repository.DownloadStateInterface
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.kmpuiviews.repository.FavoritesSearchRepository
import com.programmersbox.kmpuiviews.repository.IncognitoRepository
import com.programmersbox.kmpuiviews.repository.InstallStatusRepository
import com.programmersbox.kmpuiviews.repository.NotificationRepository
import com.programmersbox.kmpuiviews.repository.SourceInfoRepository
import com.programmersbox.kmpuiviews.utils.AppConfig
import com.programmersbox.kmpuiviews.utils.Backup
import com.programmersbox.kmpuiviews.utils.Cached
import com.programmersbox.kmpuiviews.utils.DownloadAndInstallStatus
import com.programmersbox.kmpuiviews.utils.DownloadAndInstaller
import com.programmersbox.kmpuiviews.utils.ImageModifier
import com.programmersbox.kmpuiviews.utils.LocalCurrentSource
import com.programmersbox.kmpuiviews.utils.LocalNav3Actions
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.kmpuiviews.utils.LocalNavHostPadding
import com.programmersbox.kmpuiviews.utils.LocalSettingsHandling
import com.programmersbox.kmpuiviews.utils.LocalWindowSizeClass
import com.programmersbox.kmpuiviews.utils.PackageInstallEngine
import com.programmersbox.kmpuiviews.utils.Zipper
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.SharedCoverBitmaps
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.SharedItemKey
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import com.programmersbox.supabaseintegration.repository.ActivityRepository
import com.programmersbox.telemetry.Analytics
import com.programmersbox.telemetry.CrashReporter
import com.programmersbox.telemetry.NoOpAnalytics
import com.programmersbox.telemetry.NoOpCrashReporter
import com.programmersbox.telemetry.events.OpenedFrom
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocketSession
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.compose.KoinIsolatedContext
import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.bind
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import org.koin.dsl.navigation3.navigation
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import com.programmersbox.animeworldtv.account.proxy as testProxy
import com.programmersbox.animeworldtv.data.TV_SETTINGS_KEY
import com.programmersbox.animeworldtv.data.TestBackups
import java.io.File
import java.io.IOException
import java.lang.reflect.Proxy
import java.net.InetSocketAddress
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import kotlin.time.Duration.Companion.milliseconds
import java.net.Proxy as NetworkProxy

/** The real root with the real navigation graph. */
@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class TvRootTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var actions = Navigation3Actions(TvHome)
    private var release: AppUpdate.AppUpdates? = null
    private lateinit var updates: AppUpdateRepository
    private var storedSettings: Flow<Settings> = flowOf(Settings())
    private val settings = NewSettingsHandling(
        object : DataStore<Settings> {
            override val data get() = storedSettings
            override suspend fun updateData(transform: suspend (Settings) -> Settings) =
                (storedSettings as? MutableStateFlow<Settings>)?.let { transform(it.value).also { new -> it.value = new } } ?: error("unused")
        }
    )
    private val currentSource = CurrentSourceRepository()
    private val systemProxies = ProxySelector.getDefault()
    private var sources = SourceRepository()

    private class Source(override val serviceName: String) : KmpApiService {
        override val baseUrl = "https://$serviceName.example"

        // A real source does repeat items
        override suspend fun recent(page: Int) =
            listOf(0, 1, 2, 1, 0).map { KmpItemModel("$serviceName $it", "", "$baseUrl/$it", "", this) }

        override suspend fun allList(page: Int) = listOf(KmpItemModel("$serviceName all", "", "$baseUrl/all", "", this))

        // Only Hoshi has details
        override suspend fun itemInfo(model: KmpItemModel): KmpInfoModel {
            check(serviceName == "Hoshi") { "down" }
            val episodes = listOf(3, 2, 1).map { KmpChapterModel("Part $it", "${model.url}/$it", "", "", this) }
            return KmpInfoModel(model.title, description, model.url, "", episodes, emptyList(), emptyList(), this)
        }

        var description = ""

        /** The streams of every episode. */
        var qualities: List<String?> = listOf(null)

        /** While set, a stream is resolved only once this is open, and nothing can cancel that. */
        var gate: CountDownLatch? = null

        /** Fails as an extension does that was made for another version of the app. */
        var isOutdated = false

        override suspend fun chapterInfo(chapterModel: KmpChapterModel) =
            qualities.map { KmpStorage(link = "https://videos.example/${it ?: "video"}.mp4", quality = it) }

        override suspend fun resolve(storage: KmpStorage): KmpStorage {
            gate?.await()
            if (isOutdated) throw NoSuchMethodError("resolve")
            return storage
        }

        override suspend fun search(searchText: CharSequence, page: Int, list: List<KmpItemModel>) =
            listOf(KmpItemModel("$serviceName result", "", "$baseUrl/result", "", this))
    }

    private val hoshi = Source("Hoshi")
    private val kitsune = Source("Kitsune")

    @Before
    fun startConnectivity() {
        // The app's manifest starts it. The view model watches the network.
        val initializer = Class.forName("dev.jordond.connectivity.tools.ContextProviderInitializer")
        @Suppress("UNCHECKED_CAST")
        AppInitializer.getInstance(compose.activity).initializeComponent(initializer as Class<Initializer<Any>>)
    }

    // The extension list always asks GitHub for its catalog
    @Before
    fun goOffline() = ProxySelector.setDefault(
        object : ProxySelector() {
            // Nothing listens on this port. The phone still finds the TV.
            override fun select(uri: URI?) = listOf(
                if (uri?.host == "127.0.0.1") NetworkProxy.NO_PROXY else NetworkProxy(NetworkProxy.Type.HTTP, InetSocketAddress("127.0.0.1", 9))
            )
            override fun connectFailed(uri: URI?, address: SocketAddress?, error: IOException?) = Unit
        }
    )

    @After
    fun goOnline() = ProxySelector.setDefault(systemProxies)

    /** The app remembers what it loaded, with the sources of the test before. */
    @Before
    fun forgetWhatWasLoaded() = runBlocking { repeat(3) { Cached.cache.remove("https://Hoshi.example/$it") } }

    @Before
    fun addSources() {
        sources.setSources(listOf(hoshi, kitsune).map { KmpSourceInformation(it, it.serviceName, null, it.serviceName) })
        currentSource.tryEmit(hoshi)
        otakuDataStore = object : DataStore<Preferences> {
            override val data = MutableStateFlow(emptyPreferences())
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences) =
                transform(data.value).also { data.value = it }
        }
        // Most tests are about a TV that is in use
        runBlocking { DataStoreHandling().hasGoneThroughOnboarding.set(true) }
    }

    private val favorites by lazy {
        FavoritesRepository(
            dao = itemDao,
            systemAlerter = SystemAlerter(itemDao, compose.activity, "tv"),
            authManager = unused(),
            sourceRepository = sources,
        )
    }

    private val watched = CopyOnWriteArrayList<String>()
    private val historyDao = proxy<HistoryDao> { watched += it }
    private val heatMapDao = proxy<HeatMapDao> { watched += it }

    private val continuing = MutableStateFlow(emptyList<ContinueWatching>())

    private fun watching(title: String, source: String = "Hoshi") = ContinueWatching(
        itemUrl = "https://$source.example/$title", source = source, title = title, imageUrl = "",
        episodeUrl = "https://$source.example/$title/2", episodeName = "Part 2", positionMs = 60_000, durationMs = 600_000, time = 0,
    )

    private var catalogs = emptyList<KmpExternalCustomApiServicesCatalog>()

    /** Every install that was started. */
    private val installs = CopyOnWriteArrayList<String>()

    /** Has an update for both sources. Installs .cs3 files itself, which never ends. */
    private inner class Updates(private val fileType: String) : KmpExternalCustomApiServicesCatalog {
        override val name = "Updates"
        override val hasRemoteSources = true
        override suspend fun initialize() = Unit
        override fun getSources() = emptyList<KmpSourceInformation>()
        override suspend fun getRemoteSources(customUrls: List<String>) = listOf("Hoshi", "Kitsune")
            .map { KmpRemoteSources(it, it, "2.0.0", "", "https://repo.example/$it.$fileType", emptyList()) }

        override suspend fun install(remote: KmpRemoteSources): Boolean {
            if (fileType != "cs3") return false
            installs += remote.name
            awaitCancellation()
        }
    }

    private var aiText: AiText = NoAiText
    private val noReport = proxy<UpdateCheckReportStore> { if (it == "getReport") flowOf(null) else error(it) }

    private val bookmarks = BookmarkRepository(
        dao = proxy { if (it == "getBookmarksForDetail") flowOf(emptyList<Any>()) else error(it) },
        authManager = unused(),
    )
    private val startEpisode = StartEpisode()

    private var savedNote: NoteItem? = null

    /** While set, the note is read only once this is complete. */
    private var noteGate: CompletableDeferred<Unit>? = null
    private val notesDao = proxy<NotesDao> {
        if (it == "getNote") flow<NoteItem?> { noteGate?.await(); emit(savedNote) } else error(it)
    }

    /** What the translator answers. Null fails, as while offline. */
    private var translation: String? = null
    private var canTranslate = false

    private lateinit var anime: GenericAnimeTv

    private val linkedPhones = LinkedPhones(TestPreferences().let { store -> { store } })
    private val server = LinkServer(linkedPhones, "Living room")
    private val phoneScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val phone = TvLink(
        LinkedTvs(TestPreferences().let { store -> { store } }),
        object : TvFinder { override val open = MutableStateFlow(emptyList<OpenTv>()) },
        phoneScope, { "Pixel 9" }, localAddress = { it },
    )

    @After
    fun stopLink() {
        phoneScope.cancel()
        server.stop()
    }

    /** Offers the extensions called "a" and "b", and the test answers Android's questions about them in this order. */
    private val prompts = Channel<Channel<DownloadAndInstallStatus>>(Channel.UNLIMITED)
    private val installer = object : ExtensionInstaller {
        override suspend fun refresh() = Unit
        override val catalogs = flowOf(mapOf("Test" to CatalogUi.Loaded(listOf(remoteItem("a"), remoteItem("b")))))
        override suspend fun installed() = emptySet<String>()
        override fun canInstallApks() = true
        override suspend fun awaitFront() = true
        override fun install(remote: KmpRemoteSources) = flow {
            val answers = Channel<DownloadAndInstallStatus>()
            prompts.send(answers)
            emit(DownloadAndInstallStatus.PendingUserAction)
            emit(answers.receive())
        }
    }

    // Its phone sends no backup, so nothing of this is used
    private fun setupRestore() = SetupRestore(
        itemDao, unused(), unused(), unused(), unused(), unused(), favorites,
        Backup(
            unused(),
            Zipper(compose.activity, emptyList(), unused()),
            DataStoreHandling().let { AiSettingsMigration(it, { error("no key store") }, DataStoreAiSettings(it), AiNotices(it)) },
            null,
        ),
        settings,
    ) { emptyList() }

    private var favoriteCount = 0
    private val covers = SharedCoverBitmaps()

    /** Of a TV without extensions that don't load. */
    private fun use() = TvUse(itemDao, proxy { emptyList<Any>() }, proxy { emptyList<Any>() }, settings, sources, { emptyList() }) { false }

    private lateinit var setupReceiver: () -> SetupReceiver
    private lateinit var setupPages: () -> SetupPages

    /** Seconds that were watched. */
    private val secondsWatched = CopyOnWriteArrayList<Long>()
    private val activity = testProxy<ActivityDao> { method, args ->
        when (method) {
            "incrementSeconds" -> secondsWatched.add(args[0] as Long)
            "markDirtyNow" -> Unit
            else -> error(method)
        }.let { }
    }

    private val subtitles = InMemorySubtitleSettingsRepository()
    private val sync by lazy { TestSync() }
    private val lazyBackups = lazy { TestBackups() }
    private val backups by lazyBackups

    @After
    fun closeBackups() {
        if (lazyBackups.isInitialized()) backups.close()
    }

    /** The steps of the setup. One is enough for most of these tests. */
    private var steps = setOf(OnboardingStep.Sources)

    /** New on each use, because a module keeps what it has made. */
    private val surroundings get() = module {
        single { actions }
        single { server }
        single { LinkTyping(server) }
        single { linkedPhones }
        single { sync.signIn }
        single { sync.work }
        single { sync.engine }
        single { sync.manager }
        single { backups.places }
        single { backups.restore }
        single { backups.work }
        single<ActivityDao> { activity }
        single { ActivityRepository(activity, get(), TestSync().manager) }
        single { ExtensionSetup(installer) }
        single {
            ExtensionInstalls(object : ExtensionInstaller by installer {
                override fun install(remote: KmpRemoteSources) = flow<DownloadAndInstallStatus> {
                    installs += remote.name
                    awaitCancellation()
                }
            })
        }
        viewModel { ReposViewModel(settings) { emptyList() } }
        viewModel { NotificationSettingsViewModel(get(), settings, get(), TestWork(), noReport) }
        single {
            SetupReceiver(
                server, setupRestore(), get(),
                signIn = { null }, withoutSending = { it() }, catchUp = {},
                folder = File(compose.activity.cacheDir, "setup"), settle = 1.milliseconds,
            )
        }
        single { TvFront(actions, get<GenericAnimeTv>().episodeLoader) }
        single { TvOnboarding(actions, get(), get<SetupReceiver>().state, get(), get(), sources, steps) }
        single<SubtitleSettingsRepository> { subtitles }
        single { SetupPages(actions, get<SetupReceiver>().state, get(), get(), get(), use(), get()) }
        single<InAppNotifier> { DefaultInAppNotifier() }
        single { settings }
        single { testUpdates { release }.also { updates = it } }
        single<DownloadStateInterface> { TestDownloads() }
        single { AppUpdateStatusStore() }
        single { WantedUpdate(compose.activity) }
        viewModel {
            val build = ReleaseNotesBuildInfo("AnimeWorldTV", "34.0.0", isPrerelease = false)
            AppUpdateViewModel(it.get(), get(), testNotes(), get(), get(), get(), build)
        }
        single { TvAppearance(get()) }
        single { currentSource }
        single { sources }
        single { DateTimeFormatHandler(compose.activity) }
        single<ItemDao> { itemDao }
        single { DataStoreHandling() }
        single { DailyOverviewSettings(get()) }
        single { testUpscaling() }
        single { TvAi(DeviceSpecs(0, runsLocalModels = false)) {} }
        single<Analytics> { NoOpAnalytics }
        single<CrashReporter> { NoOpCrashReporter }
        viewModel {
            RecentViewModel(
                dao = itemDao,
                sourceRepository = sources,
                currentSourceRepository = currentSource,
                settings = settings,
                favoritesRepository = favorites,
                exceptionDao = unused(),
                notifier = get(),
                crashReporter = unused(),
            )
        }
        single { TestLists(compose.activity).repository }
        viewModel {
            HomeViewModel(
                historyDao = proxy { if (it == "getContinueWatching") continuing else error(it) },
                itemDao = itemDao,
                listRepository = get(),
                favoritesRepository = favorites,
                sourceRepository = sources,
            )
        }
        viewModel { TitlesViewModel(sources, favorites) }
        viewModel { UpdatesViewModel(itemDao, favorites, noReport, TestWork()) }
        viewModel {
            val repository = NotificationRepository(compose.activity, itemDao)
            NotificationScreenViewModel(itemDao, repository, aiText, noReport, UpdateSummaryCache(), get())
        }
        viewModel {
            FavoriteViewModel(
                sourceRepository = sources,
                favoritesRepository = favorites,
                searchRepository = FavoritesSearchRepository(itemDao, unused()),
                aiText = aiText,
                moodRepository = MoodRepository(itemDao, aiText),
            )
        }
        single { covers }
        single { StorageHolder() }
        single { startEpisode }
        single { IncognitoRepository(itemDao, SystemAlerter(itemDao, compose.activity, "tv")) }
        single { noListFit() }
        single { TitleEdits(bookmarks, MoodRepository(itemDao, aiText), favorites, get()) }
        viewModel { DetailsNotesViewModel(it.get(0), it.get(1), get(), aiText, unused()) }
        single<NotesDao> { notesDao }
        single<TranslationModelHandler> { proxy { if (it == "isAvailable") canTranslate else error(it) } }
        single<TranslationHandler> {
            proxy { if (it == "translate") translation ?: throw IllegalStateException("offline") else Unit }
        }
        viewModel {
            TvPlayerViewModel(
                videoScreen = it.get(),
                context = compose.activity.applicationContext,
                storageHolder = get(),
                subtitleSettings = InMemorySubtitleSettingsRepository(),
                downloadReadMarker = idleReadMarker(compose.activity),
                favoritesRepository = favorites,
                continueWatching = testContinueWatchingLog(compose.activity),
                remote = PlayerRemote(compose.activity),
                upscalingProbe = testUpscaling(),
                buildPlayer = { TestPlayer().asExoPlayer() },
            )
        }
        single { EpisodeFiles(FilesContext(compose.activity)) { flowOf(emptyList()) } }
        single { DownloadQueueSource(compose.activity) }
        viewModel {
            val history = proxy<HistoryDao> { if (it == "getRecentlyViewed") flowOf(emptyList<Any>()) else error(it) }
            DownloadsViewModel(get(), get(), DataStoreHandling(), favorites, history, sources, get())
        }
        single {
            GenericAnimeTv(
                context = compose.activity,
                storageHolder = get(),
                watchLog = WatchLog(historyDao, heatMapDao, favorites, DataStoreHandling()),
                episodeFiles = get(),
                downloadQueue = get(),
                dataStoreHandling = DataStoreHandling(),
                notifier = get(),
                appConfig = AppConfig("AnimeWorld", BuildType.NoFirebase, isDebug = true),
            ).also { anime = it }
        } bind KmpGenericInfo::class
        viewModel { parameters ->
            DetailsViewModel(
                details = parameters.get(),
                genericInfo = get(),
                blurHashDao = proxy { if (it == "getHash") flowOf(null) else error(it) },
                sourceRepository = sources,
                favoritesRepository = favorites,
                translationHandler = proxy { if (it != "clear") error(it) },
                exceptionDao = proxy { },
                imageModifier = ImageModifier(compose.activity),
                bookmarkRepository = bookmarks,
                sharedCoverBitmaps = get(),
                aiText = aiText,
                tldrCache = TldrCache(),
                moodRepository = MoodRepository(itemDao, aiText),
                crashReporter = unused(),
                settings = settings,
            )
        }
        viewModel {
            ExtensionListViewModel(
                sourceRepository = sources,
                sourceLoader = SourceLoader(compose.activity.application, compose.activity, "anime", sources),
                otakuWorldCatalog = OtakuWorldCatalog("Anime"),
                settingsHandling = settings,
                downloadAndInstaller = DownloadAndInstaller(
                    compose.activity,
                    PackageInstallEngine(compose.activity),
                    InstallStatusRepository(),
                ),
                downloadStateRepository = proxy {
                    when (it) {
                        "getDownloadList" -> flowOf(emptyList<DownloadAndInstallState>())
                        "downloadAndInstall" -> installs += "APK"
                        else -> error(it)
                    }
                },
                extensionShareHandler = ExtensionShareHandler(compose.activity, unused()),
                nativeCatalogs = NativeCatalogs(catalogs),
                sourceInfoRepository = SourceInfoRepository(compose.activity),
                jsExtensionImporter = testJsImporter(compose.activity),
                notifier = get(),
            )
        }
        single<BlurHashDao> { unused() }
        single<HistoryDao> { proxy { if (it == "getAllHistory") flowOf(emptyList<Any>()) else Unit } }
        single { favorites }
        single { PlatformDataStoreHandling() }
        viewModel {
            GlobalSearchViewModel(it.get(), sources, get(), favorites, proxy { }, settings, connected = flowOf(true))
        }
    }

    private inline fun <reified T> unused() = proxy<T> { error(it) }

    private inline fun <reified T> proxy(crossinline answer: (String) -> Any?) = proxyWithArguments<T> { method, _ -> answer(method) }

    private inline fun <reified T> proxyWithArguments(crossinline answer: (String, Array<Any?>) -> Any?) =
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(T::class.java)) { self, method, args ->
            // Compose compares what it remembers
            if (method.name == "equals") self === args[0] else answer(method.name, args ?: emptyArray())
        } as T

    private val incognito = MutableStateFlow(emptyList<IncognitoSource>())
    private val itemDao = proxyWithArguments<ItemDao> { method, args ->
        when (method) {
            "getSourceOrder", "getAllFavorites", "getAllNotificationsFlow" -> flowOf(emptyList<Any>())
            "getAllNotificationCount" -> flowOf(0)
            "getAllFavoritesSync" -> List(favoriteCount) { it }
            "getAllChaptersSync" -> emptyList<Any>()
            "getAllIncognitoSources" -> incognito
            "insertIncognitoSource" -> incognito.update { it + args[0] as IncognitoSource }
            "updateIncognitoSource" -> incognito.update { rows ->
                rows.map { if (it.source == args[0]) it.copy(isIncognito = args[1] as Boolean) else it }
            }
            "deleteIncognitoSource" -> incognito.update { rows -> rows.filterNot { it.source == args[0] } }
            "getIncognitoSourceByName" -> emptyFlow<Any>()
            "getIncognitoSourceSync" -> null
            "doesIncognitoSourceExistSync" -> false
            "containsItem" -> flowOf(false)
            "getAllChapters", "favoriteMoodRows", "listMoodsFlow", "getSkippedUpdateSources" -> flowOf(emptyList<Any>())
            "getDbModel", "moodsFlow" -> flowOf(null)
            else -> error(method)
        }
    }

    private fun showHome(focused: String) {
        val koin = koinApplication { modules(surroundings, tvNavGraph()) }
        setupReceiver = { koin.koin.get() }
        setupPages = { koin.koin.get() }
        compose.setContent { KoinIsolatedContext(koin) { TvRoot() } }
        waitFor(isFocused() and hasText(focused))
    }

    /** Browse, on its first cover. */
    private fun show(firstCover: String = "Hoshi 0") {
        actions.homeScreenNavigate(TvDestination.Browse.key)
        showHome(firstCover)
    }

    /** Sources load on another thread. */
    private fun waitFor(matcher: SemanticsMatcher) =
        compose.waitUntil(5_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun the_app_starts_on_home_and_the_menu_reaches_every_destination() {
        showHome("Hoshi 0")
        compose.onNodeWithText("Recent on Hoshi").assertExists()

        compose.press(Key.DirectionLeft)
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionCenter)
        waitFor(isFocused() and hasText("a"))
        assertEquals(listOf(TvHome, Screen.GlobalSearchScreen()), actions.backStack.toList())

        compose.press(Key.DirectionLeft)
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionCenter)
        waitFor(isFocused() and hasText("Hoshi 0"))
        assertEquals(listOf(TvHome, Screen.GlobalSearchScreen(), Screen.RecentScreen), actions.backStack.toList())
        compose.onNodeWithText("All").assertExists()

        compose.press(Key.DirectionLeft)
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionCenter)
        waitFor(isFocused() and hasText("Browse titles"))
        compose.press(Key.DirectionUp)

        compose.press(Key.DirectionLeft)
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionCenter)
        waitFor(isFocused() and hasText("Check now"))
        assertEquals(TvDestination.Updates.key, actions.backStack.last())

        compose.press(Key.DirectionLeft)
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionCenter)
        waitFor(isFocused() and hasText("Open Library"))
        compose.press(Key.DirectionUp)

        compose.press(Key.DirectionLeft)
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionCenter)
        waitFor(isFocused() and hasText("Account and sync"))
        waitFor(isFocused() and hasText("No linked devices"))
        assertEquals(TvDestination.Settings.key, actions.backStack.last())

        compose.pressBack()
        waitFor(isFocused() and hasText("Hoshi 0"))
        assertEquals(listOf(TvHome), actions.backStack.toList())
    }

    @Test
    fun an_update_is_on_home_until_it_is_put_off() {
        release = release()
        // Another test may have allowed it
        shadowOf(compose.activity.packageManager).setCanRequestPackageInstalls(false)
        showHome("Hoshi 0")
        runBlocking { updates.check() }
        waitFor(hasText("App update"))
        waitForFocus("Hoshi 0")
        compose.press(Key.DirectionDown)
        waitForFocus("Update")
        ok()
        waitForFocus("Allow installs")
        assertEquals(listOf(TvHome, Screen.AppUpdate(startDownload = false)), actions.backStack.toList())

        compose.press(Key.DirectionDown)
        waitForFocus("Remind me later")
        ok()
        // Its row is gone, and focus is on what was above it
        waitForFocus("Hoshi 0")
        compose.runUntil { compose.onAllNodes(hasText("App update")).fetchSemanticsNodes().isEmpty() }
        waitForFocus("Hoshi 0")
        assertEquals(listOf(TvHome), actions.backStack.toList())
    }

    @Test
    fun settings_opens_extensions_and_linked_phones() {
        actions.homeScreenNavigate(TvDestination.Settings.key)
        showHome("Account and sync")
        compose.press(Key.DirectionRight)
        waitFor(isFocused() and hasText("Sync account") and hasText("Not signed in"))
        compose.press(Key.DirectionDown, times = 2)
        waitFor(isFocused() and hasText("Linked devices"))
        ok()
        waitForFocus("Link a phone")
        assertEquals(listOf(TvHome, Screen.Settings, LinkedPhonesKey), actions.backStack.toList())
        compose.pressBack()
        waitForFocus("Linked devices")

        compose.pressBack()
        waitForFocus("Account and sync")
        compose.press(Key.DirectionDown)
        waitForFocus("2 installed")
        compose.press(Key.DirectionRight)
        waitForFocus("Install, update, remove")
        ok()
        waitForFocus("Hoshi")
        assertEquals(listOf(TvHome, Screen.Settings, Screen.ExtensionListScreen), actions.backStack.toList())
        compose.pressBack()
        waitForFocus("Install, update, remove")
    }

    @Test
    fun settings_opens_the_incognito_page() {
        actions.homeScreenNavigate(TvDestination.Settings.key)
        showHome("Account and sync")
        repeat(SettingsSection.entries.size) {
            if (compose.onAllNodes(isFocused() and hasText("Privacy")).fetchSemanticsNodes().isEmpty()) compose.press(Key.DirectionDown)
        }
        waitForFocus("Nothing is incognito")
        compose.press(Key.DirectionRight)
        waitForFocus("Incognito")
        ok()
        waitForFocus("Hoshi")
        assertEquals(listOf(TvHome, Screen.Settings, Screen.IncognitoScreen), actions.backStack.toList())
        ok()
        compose.runUntil { incognito.value.isNotEmpty() }
        compose.pressBack()
        waitFor(isFocused() and hasText("Incognito") and hasText("1 incognito"))
        assertEquals(listOf(TvHome, Screen.Settings), actions.backStack.toList())
    }

    @Test
    fun settings_opens_the_player_styles() {
        actions.homeScreenNavigate(TvDestination.Settings.key)
        showHome("Account and sync")
        compose.press(Key.DirectionDown, times = 2)
        waitForFocus("Player")
        compose.press(Key.DirectionRight)
        waitForFocus("Player style")
        ok()
        waitForFocus("Full-width bars that slide in")
        assertEquals(listOf(TvHome, Screen.Settings, PlayerStyleKey), actions.backStack.toList())
        compose.press(Key.DirectionRight)
        compose.pressBack()
        waitForFocus("Player style")
        assertEquals(PlayerStyle.Classic, runBlocking { videoPlayerStyle.get() })

        ok()
        waitForFocus("Full-width bars that slide in")
        compose.press(Key.DirectionRight)
        ok()
        waitFor(isFocused() and hasText("Player style") and hasText("Floating"))
        assertEquals(listOf(TvHome, Screen.Settings), actions.backStack.toList())
        assertEquals(PlayerStyle.Floating, runBlocking { videoPlayerStyle.get() })
    }

    @Test
    fun a_search_from_browse_opens_a_title_and_back_returns_through_it() {
        show()
        compose.press(Key.DirectionUp)
        compose.press(Key.DirectionRight, times = 3)
        compose.onNode(isFocused() and hasText("Search")).assertExists()
        compose.press(Key.DirectionCenter)
        waitFor(isFocused() and hasText("a"))
        assertEquals(listOf(TvHome, Screen.RecentScreen, Screen.GlobalSearchScreen()), actions.backStack.toList())

        // A real keyboard
        compose.press(Key.H)
        compose.press(Key.O)
        compose.mainClock.advanceTimeBy(600)
        waitFor(hasText("Hoshi result"))
        compose.press(Key.DirectionRight, times = 6)
        compose.press(Key.DirectionCenter)
        compose.runUntil { actions.backStack.last() is Screen.DetailsScreen.Details }
        assertEquals(OpenedFrom.SEARCH, (actions.backStack.last() as Screen.DetailsScreen.Details).from)
        compose.pressBack()
        waitFor(hasText("Hoshi result"))

        compose.pressBack()
        waitFor(isFocused() and hasText("Search"))
        assertEquals(listOf(TvHome, Screen.RecentScreen), actions.backStack.toList())
    }

    @Test
    fun browse_goes_back_to_an_open_search() {
        actions.homeScreenNavigate(TvDestination.Search.key)
        show()
        compose.press(Key.DirectionUp)
        compose.press(Key.DirectionRight, times = 3)

        compose.press(Key.DirectionCenter)

        // Never twice on the stack
        assertEquals(listOf(TvHome, Screen.GlobalSearchScreen()), actions.backStack.toList())
        waitFor(isFocused() and hasText("a"))
    }

    @Test
    fun home_goes_on_with_an_episode_and_back_returns_to_its_card() {
        continuing.value = listOf(watching("0"), watching("1"))
        showHome("0")
        compose.press(Key.DirectionRight)

        compose.press(Key.DirectionCenter)
        waitFor(isFocused() and hasContentDescription("Pause"))
        assertEquals("https://Hoshi.example/1/2", (actions.backStack.last() as VideoScreen).episodeUrl)
        // The database has the show that was watched last first
        continuing.value = continuing.value.reversed()

        // The first one hides the bars
        compose.pressBack()
        compose.pressBack()
        waitFor(isFocused() and hasText("1"))
        compose.onNodeWithText("Cancel").assertDoesNotExist()
    }

    @Test
    fun back_cancels_an_episode_from_home_while_its_source_holds_its_thread() {
        continuing.value = listOf(watching("0"))
        val answer = CountDownLatch(1).also { hoshi.gate = it }
        try {
            showHome("0")
            compose.press(Key.DirectionCenter)
            compose.waitUntil(5_000) {
                compose.waitForIdle()
                anime.episodeLoader.state?.step is EpisodeLoadStep.Resolving
            }
            // The loading screen covers the page by now, which counts on the looper's clock
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))

            compose.pressBack()

            compose.onNodeWithText("Cancel").assertDoesNotExist()
            compose.onNode(isFocused() and hasText("0")).assertExists()
            assertEquals(listOf(TvHome), actions.backStack.toList())

            // The loader still waits for that source, so it takes no other episode
            compose.press(Key.DirectionCenter)
            waitFor(hasText("The last episode is still stopping"))
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
            compose.onNode(isFocused() and hasText("0")).assertExists()
            compose.onNodeWithText("Cancel").assertDoesNotExist()
        } finally {
            answer.countDown()
        }
    }

    @Test
    fun home_explains_a_loader_that_is_busy_without_showing_anything() {
        continuing.value = listOf(watching("0"))
        showHome("0")
        val show = runBlocking { hoshi.itemInfo(KmpItemModel("1", "", "https://Hoshi.example/1", "", hoshi)) }
        val playerOpens = CompletableDeferred<Unit>()
        val last = CoroutineScope(Dispatchers.IO).launch {
            anime.episodeLoader.load(EpisodeAction.Play, show.chapters.first(), show, onResolved = { playerOpens.await() })
        }
        try {
            compose.waitUntil(5_000) { anime.episodeLoader.state?.step == EpisodeLoadStep.OpeningPlayer }
            // The state is gone at once, but the loader is taken until the player is there
            anime.episodeLoader.decide(EpisodeLoadDecision.Cancel)
            waitFor(isFocused() and hasText("0"))

            compose.press(Key.DirectionCenter)

            waitFor(hasText("The last episode is still stopping"))
            waitFor(isFocused() and hasText("0"))
            assertEquals(listOf(TvHome), actions.backStack.toList())
        } finally {
            playerOpens.complete(Unit)
            runBlocking { last.join() }
        }
    }

    @Test
    fun home_explains_a_card_whose_extension_is_gone() {
        continuing.value = listOf(watching("Lantern", source = "Old"))
        showHome("Lantern")

        compose.press(Key.DirectionCenter)
        waitFor(isFocused() and hasText("Get extensions"))
        compose.onNodeWithText("The extension for Lantern isn't installed").assertExists()

        compose.pressBack()
        compose.onNode(isFocused() and hasText("Lantern")).assertExists()
        assertEquals(listOf(TvHome), actions.backStack.toList())
    }

    @Test
    fun an_episode_that_crashes_leaves_home_as_it_was() {
        continuing.value = listOf(watching("0"))
        // The loader catches only exceptions
        hoshi.isOutdated = true
        showHome("0")

        compose.press(Key.DirectionCenter)

        waitFor(hasText("Couldn't play Part 2"))
        waitFor(isFocused() and hasText("0"))
        compose.onNodeWithText("Cancel").assertDoesNotExist()
    }

    @Test
    fun a_page_the_tv_does_not_have_says_so_and_goes_back() {
        show()
        compose.press(Key.DirectionRight)

        compose.runOnIdle { actions.navigate(Screen.HistoryScreen) }
        compose.onNodeWithText("This page isn't on TV yet").assertExists()
        compose.onNodeWithText("Go back").assertIsFocused()
        compose.press(Key.DirectionCenter)

        compose.onNodeWithText("This page isn't on TV yet").assertDoesNotExist()
        compose.onNodeWithText("Hoshi 1").assertIsFocused()
    }

    @Test
    fun browse_opens_the_details_of_a_cover() {
        show()
        compose.press(Key.DirectionRight)
        compose.press(Key.DirectionCenter)

        val details = actions.backStack.last() as Screen.DetailsScreen.Details
        assertEquals("Hoshi 1", details.title)
        assertEquals(OpenedFrom.RECENT, details.from)
    }

    @Test
    fun a_cover_of_the_second_list_is_opened_from_there() {
        show()
        compose.press(Key.DirectionUp)
        compose.press(Key.DirectionRight, times = 2)
        compose.press(Key.DirectionCenter)
        waitFor(hasText("Hoshi all"))
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionCenter)

        val details = actions.backStack.last() as Screen.DetailsScreen.Details
        assertEquals("Hoshi all", details.title)
        assertEquals(OpenedFrom.ALL, details.from)
    }

    @Test
    fun an_episode_goes_to_the_player_and_back_returns_through_details_to_the_cover() {
        compose.activity.streamPositions().edit().putLong("https://Hoshi.example/1/2", 90_000).commit()
        show()
        compose.press(Key.DirectionRight)
        compose.press(Key.DirectionCenter)
        waitFor(isFocused() and hasText("Resume episode 2"))
        compose.press(Key.DirectionRight, times = 2)
        compose.press(Key.DirectionUp)
        compose.onNode(isFocused() and hasText("Part 3")).assertExists()

        compose.press(Key.DirectionCenter)
        waitFor(isFocused() and hasContentDescription("Pause"))
        compose.onNodeWithText("Cancel").assertDoesNotExist()
        compose.onNodeWithText("Hoshi 1").assertExists()
        compose.runUntil { watched.size == 3 }
        assertEquals(listOf("insertRecentlyViewed", "removeOldData", "upsertHeatMap"), watched)
        assertEquals("https://Hoshi.example/1/3", (actions.backStack.last() as VideoScreen).episodeUrl)

        // The first one hides the bars
        compose.pressBack()
        compose.pressBack()
        compose.onNode(isFocused() and hasText("Part 3")).assertExists()
        compose.pressBack()
        compose.onNodeWithText("Hoshi 1").assertIsFocused()
    }

    @Test
    fun next_plays_from_the_same_server_and_says_when_it_cannot_yet() {
        hoshi.qualities = listOf("1080p", "720p")
        show()
        compose.press(Key.DirectionCenter)
        waitFor(isFocused() and hasText("Play episode 1"))
        compose.press(Key.DirectionCenter)
        waitFor(isFocused() and hasText("1080p"))
        // The panel ignores a quick second OK
        compose.mainClock.advanceTimeBy(500)
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionCenter)
        waitFor(isFocused() and hasContentDescription("Pause"))
        // It ends on its own thread, and the page may be there before
        compose.runUntil { !anime.episodeLoader.isBusy }
        compose.mainClock.advanceTimeBy(500)

        compose.press(Key.MediaNext)
        compose.waitUntil(5_000) {
            compose.waitForIdle()
            (actions.backStack.last() as? VideoScreen)?.episodeName == "Part 2"
        }
        assertEquals("https://videos.example/720p.mp4", (actions.backStack.last() as VideoScreen).showPath)
        waitFor(isFocused() and hasContentDescription("Pause"))
        compose.runUntil { !anime.episodeLoader.isBusy }
        compose.mainClock.advanceTimeBy(500)

        val answer = CountDownLatch(1).also { hoshi.gate = it }
        try {
            compose.press(Key.MediaNext)
            waitFor(isFocused() and hasText("Cancel"))
            // Before that, the load would end at once
            compose.runUntil { anime.episodeLoader.state?.step is EpisodeLoadStep.Resolving }
            compose.pressBack()
            compose.press(Key.MediaNext)
            waitFor(hasText("The last episode is still stopping"))
        } finally {
            answer.countDown()
        }
    }

    @Test
    fun a_title_that_does_not_load_opens_from_another_source_in_its_place() {
        currentSource.tryEmit(kitsune)
        show("Kitsune 0")
        compose.press(Key.DirectionCenter)
        waitFor(isFocused() and hasText("Try again"))

        // The settings here can't be written, so this also shows that searching doesn't change them
        compose.press(Key.DirectionRight)
        compose.press(Key.DirectionCenter)
        waitFor(hasText("Hoshi result"))
        compose.press(Key.DirectionRight)
        compose.press(Key.DirectionCenter)

        waitFor(isFocused() and hasText("Play episode 1"))
        compose.pressBack()
        compose.onNodeWithText("Kitsune 0").assertIsFocused()
    }

    /** From Play, to the round button below it. */
    private fun chooseIcon(description: String) {
        compose.press(Key.DirectionDown)
        repeat(5) {
            if (compose.onAllNodes(isFocused() and hasContentDescription(description)).fetchSemanticsNodes().isEmpty()) {
                compose.press(Key.DirectionRight)
            }
        }
        compose.onNode(isFocused() and hasContentDescription(description)).assertExists()
        compose.press(Key.DirectionCenter)
    }

    @Test
    fun find_in_other_sources() {
        show()
        compose.press(Key.DirectionCenter)
        waitFor(isFocused() and hasText("Play episode 1"))
        chooseIcon("Find in other sources")
        waitFor(hasText("Kitsune result"))
        compose.onNode(hasText("Hoshi 0")).assertExists()

        compose.pressBack()
        waitFor(isFocused() and hasContentDescription("Find in other sources"))
    }

    /** Back to the page with the button that is now focused. Its [title] is on screen too. */
    private fun backToFind(title: String) {
        compose.pressBack()
        waitFor(isFocused() and hasContentDescription("Find in other sources"))
        assertEquals(title, (actions.backStack.last() as Screen.DetailsScreen.Details).title)
    }

    private fun assertEveryPageIsThereOnce() = assertEquals(actions.backStack.distinct(), actions.backStack.toList())

    @Test
    fun back_from_a_second_search_for_the_same_title() {
        show()
        fun show(path: String) = KmpItemModel("Lantern", "", "https://Hoshi.example/$path", "", hoshi)
        compose.runOnIdle { actions.details(show("lantern"), OpenedFrom.RECENT) }
        waitFor(isFocused() and hasText("Play episode 1"))
        chooseIcon("Find in other sources")
        waitFor(isFocused() and hasText("a"))
        // Another search on that page
        compose.press(Key.DirectionCenter)
        compose.onNode(hasText("Lanterna")).assertExists()
        compose.runOnIdle { actions.goToDetails(show("lantern-2"), OpenedFrom.SEARCH) }
        waitFor(isFocused() and hasText("Play episode 1"))
        val second = actions.backStack.last()

        chooseIcon("Find in other sources")
        waitFor(isFocused() and hasText("a"))
        compose.onNode(hasText("Lantern")).assertExists()
        assertEveryPageIsThereOnce()

        backToFind("Lantern")
        assertEquals(second, actions.backStack.last())
        compose.pressBack()
        waitFor(hasText("Lanterna"))
        backToFind("Lantern")
        compose.pressBack()
        waitFor(isFocused() and hasText("Hoshi 0"))
    }

    @Test
    fun back_from_a_second_search_in_another_part_of_the_menu() {
        show()
        val item = KmpItemModel("Lantern", "", "https://Hoshi.example/lantern", "", hoshi)
        compose.runOnIdle { actions.details(item, OpenedFrom.RECENT) }
        waitFor(isFocused() and hasText("Play episode 1"))
        chooseIcon("Find in other sources")
        waitFor(isFocused() and hasText("a"))

        compose.runOnIdle { actions.goToMenuPage(TvDestination.Settings.key) }
        compose.runOnIdle { actions.goToDetails(item, OpenedFrom.RECENT) }
        // The page moved up as it was
        waitFor(isFocused() and hasContentDescription("Find in other sources"))
        val second = actions.backStack.last()
        compose.press(Key.DirectionCenter)
        waitFor(isFocused() and hasText("a"))
        assertEveryPageIsThereOnce()

        backToFind("Lantern")
        assertEquals(second, actions.backStack.last())
        compose.pressBack()
        compose.waitForIdle()
        assertEquals(TvDestination.Settings.key, actions.backStack.last())
        // From a page of the menu it goes home
        compose.pressBack()
        waitFor(isFocused() and hasText("Hoshi 0"))
        assertEquals(listOf(TvHome), actions.backStack.toList())
    }

    @Test
    fun finding_a_title_that_came_from_that_search() {
        show()
        // As if a search found it
        val found = KmpItemModel("Hoshi result", "", "https://Hoshi.example/result", "", hoshi)
        compose.runOnIdle { actions.details(found, OpenedFrom.SEARCH) }
        waitFor(isFocused() and hasText("Play episode 1"))
        val first = actions.backStack.last()

        // Its own search has the same title again
        chooseIcon("Find in other sources")
        val search = actions.backStack.last()
        // Hoshi's, above any other result. Its text alone is in the search field too.
        waitFor(hasText("Best match"))
        waitFor(isFocused() and hasText("a"))
        compose.press(Key.DirectionRight, times = 6)
        compose.press(Key.DirectionCenter)
        waitFor(isFocused() and hasContentDescription("Find in other sources"))
        assertEquals(listOf(search, first), actions.backStack.takeLast(2))
        assertEveryPageIsThereOnce()

        compose.pressBack()
        // The best match has focus on its source
        waitFor(isFocused() and hasText("Hoshi"))
        assertEquals(search, actions.backStack.last())
        compose.pressBack()
        waitFor(isFocused() and hasText("Hoshi 0"))
    }

    @Test
    fun a_title_that_is_open_in_another_part_of_the_menu() {
        show()
        val found = KmpItemModel("Hoshi result", "", "https://Hoshi.example/result", "", hoshi)
        compose.runOnIdle { actions.details(found, OpenedFrom.SEARCH) }
        waitFor(isFocused() and hasText("Play episode 1"))
        val details = actions.backStack.last()
        compose.runOnIdle { actions.goToMenuPage(TvDestination.Settings.key) }
        compose.runOnIdle { actions.goToDetails(found, OpenedFrom.SEARCH) }
        waitFor(isFocused() and hasText("Play episode 1"))
        assertEquals(listOf(TvDestination.Settings.key, details), actions.backStack.takeLast(2))
        assertEveryPageIsThereOnce()

        compose.pressBack()
        compose.waitForIdle()
        assertEquals(TvDestination.Settings.key, actions.backStack.last())

        // The part it was in before still works
        compose.runOnIdle { actions.goToMenuPage(TvDestination.Browse.key) }
        waitFor(isFocused() and hasText("Hoshi 0"))
        assertEquals(listOf(TvHome, TvDestination.Browse.key), actions.backStack.toList())
        compose.pressBack()
        compose.waitForIdle()
        assertEquals(listOf(TvHome), actions.backStack.toList())
    }

    @Test
    fun browse_opens_a_title_that_is_open_further_down() {
        actions.details(KmpItemModel("Hoshi 1", "", "https://Hoshi.example/1", "", hoshi), OpenedFrom.RECENT)
        val details = actions.backStack.last()
        show()
        compose.press(Key.DirectionRight)
        compose.press(Key.DirectionCenter)

        waitFor(isFocused() and hasText("Play episode 1"))
        assertEquals(listOf(TvHome, TvDestination.Browse.key, details), actions.backStack.toList())
    }

    @Test
    fun another_source_opens_a_title_that_is_open_further_down() {
        actions.details(KmpItemModel("Hoshi result", "", "https://Hoshi.example/result", "", hoshi), OpenedFrom.DETAILS)
        val details = actions.backStack.last()
        currentSource.tryEmit(kitsune)
        show("Kitsune 0")
        compose.press(Key.DirectionCenter)
        waitFor(isFocused() and hasText("Try again"))
        compose.press(Key.DirectionRight)
        compose.press(Key.DirectionCenter)
        waitFor(hasText("Hoshi result"))
        // Left over from a page that never asked for it
        startEpisode.put("https://Hoshi.example/result", "https://Hoshi.example/result/2")
        compose.press(Key.DirectionRight)
        compose.press(Key.DirectionCenter)

        waitFor(isFocused() and hasText("Play episode 1"))
        assertEquals(listOf(TvHome, TvDestination.Browse.key, details), actions.backStack.toList())
    }

    @Test
    fun browse_and_search_do_not_start_on_an_episode_that_was_meant_for_another_visit() {
        // Or the first result would be from the source that answers first
        sources.setSources(listOf(KmpSourceInformation(hoshi, hoshi.serviceName, null, hoshi.serviceName)))
        show()
        startEpisode.put("https://Hoshi.example/0", "https://Hoshi.example/0/2")
        compose.press(Key.DirectionCenter)
        waitFor(isFocused() and hasText("Play episode 1"))

        startEpisode.put("https://Hoshi.example/result", "https://Hoshi.example/result/2")
        chooseIcon("Find in other sources")
        waitFor(hasText("Hoshi result"))
        waitFor(isFocused() and hasText("a"))
        compose.press(Key.DirectionRight, times = 6)
        compose.press(Key.DirectionCenter)
        waitFor(isFocused() and hasText("Play episode 1"))
    }

    @Test
    fun a_note_that_loads_late_is_not_replaced() {
        savedNote = NoteItem("https://Hoshi.example/0", "Hoshi 0", "Watch it in the winter")
        val answer = CompletableDeferred<Unit>().also { noteGate = it }
        show()
        compose.press(Key.DirectionCenter)
        waitFor(isFocused() and hasText("Play episode 1"))
        chooseIcon("Notes")
        compose.onNode(hasSetTextAction()).assertDoesNotExist()

        answer.complete(Unit)
        waitFor(isFocused() and hasText("Edit"))
        compose.press(Key.DirectionCenter)
        compose.onNode(hasSetTextAction()).assert(hasText("Watch it in the winter"))
    }

    @Test
    fun without_a_note_the_editor_opens_once_that_is_known() {
        val answer = CompletableDeferred<Unit>().also { noteGate = it }
        show()
        compose.press(Key.DirectionCenter)
        waitFor(isFocused() and hasText("Play episode 1"))
        chooseIcon("Notes")
        compose.onNode(hasSetTextAction()).assertDoesNotExist()

        answer.complete(Unit)
        waitFor(isFocused() and hasSetTextAction())
    }

    @Test
    fun details_open_on_an_episode_only_once() {
        show()
        val url = "https://Hoshi.example/1"
        compose.runOnIdle {
            startEpisode.put(url, "$url/2")
            actions.details(KmpItemModel("Hoshi 1", "", url, "", hoshi))
        }
        waitFor(isFocused() and hasText("Part 2"))
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionCenter)
        waitFor(isFocused() and hasContentDescription("Pause"))
        compose.pressBack()
        compose.pressBack()
        waitFor(isFocused() and hasText("Part 1"))
        compose.pressBack()

        compose.runOnIdle { actions.details(KmpItemModel("Hoshi 1", "", url, "", hoshi)) }
        waitFor(isFocused() and hasText("Play episode 1"))
    }

    @Test
    fun a_description_is_translated() {
        hoshi.description = "Una calle con faroles"
        canTranslate = true
        show()
        compose.press(Key.DirectionCenter)
        waitFor(isFocused() and hasText("Play episode 1"))
        chooseIcon("Translate")
        waitFor(hasText("Couldn't translate the description"))
        compose.onNodeWithText("Una calle con faroles").assertExists()

        translation = "A street with lanterns"
        compose.press(Key.DirectionCenter)
        waitFor(hasText("A street with lanterns"))
        compose.onNode(isFocused() and hasContentDescription("Translate")).assertExists()
    }

    @Test
    fun without_a_description_there_is_nothing_to_translate() {
        canTranslate = true
        show()
        compose.press(Key.DirectionCenter)
        waitFor(isFocused() and hasText("Play episode 1"))
        compose.onNode(hasContentDescription("Notes")).assertExists()
        compose.onNode(hasContentDescription("Translate")).assertDoesNotExist()
    }

    @Test
    fun a_model_sums_up_a_description_unless_it_is_incognito() {
        val ai = TestAi(AiFeature.Tldr to "- A street\n- A lantern")
        aiText = ai
        hoshi.description = "A street with lanterns. ".repeat(20)
        fun openMore() {
            chooseIcon("More")
            waitFor(isFocused() and hasText("Read description"))
        }
        show()
        compose.press(Key.DirectionCenter)
        waitFor(isFocused() and hasText("Play episode 1"))
        openMore()
        waitFor(hasText("Short summary"))
        incognito.value = listOf(IncognitoSource("https://Hoshi.example/0", "Hoshi 0", isIncognito = true))
        compose.runUntil { compose.onAllNodes(hasText("Short summary")).fetchSemanticsNodes().isEmpty() }
        assertEquals(emptyList<String>(), ai.prompts)

        incognito.value = emptyList()
        waitFor(hasText("Short summary"))
        repeat(8) {
            if (compose.onAllNodes(isFocused() and hasText("Short summary")).fetchSemanticsNodes().isEmpty()) compose.press(Key.DirectionDown)
        }
        compose.press(Key.DirectionCenter)
        waitFor(hasText("- A lantern", substring = true))
        assertEquals(1, ai.prompts.size)
    }

    @Test
    fun a_title_becomes_incognito_and_back() {
        val says = hasText("Incognito", substring = true) and !hasClickAction()
        fun choose(text: String) {
            waitFor(isFocused() and hasText("Read description"))
            repeat(8) {
                if (compose.onAllNodes(isFocused() and hasText(text)).fetchSemanticsNodes().isEmpty()) compose.press(Key.DirectionDown)
            }
            compose.press(Key.DirectionCenter)
        }
        show()
        compose.press(Key.DirectionCenter)
        waitFor(isFocused() and hasText("Play episode 1"))
        compose.onNode(says).assertDoesNotExist()
        chooseIcon("More")
        choose("Make incognito")
        compose.runUntil { compose.onAllNodes(says).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(listOf(IncognitoSource("https://Hoshi.example/0", "Hoshi 0", isIncognito = true)), incognito.value)
        waitFor(isFocused() and hasContentDescription("More"))
        compose.press(Key.DirectionCenter)
        choose("Turn off incognito")
        compose.runUntil { compose.onAllNodes(says).fetchSemanticsNodes().isEmpty() }
        assertEquals(emptyList<IncognitoSource>(), incognito.value)

        incognito.value = listOf(IncognitoSource("Hoshi", "Hoshi", isIncognito = true))
        waitFor(hasText("Incognito source", substring = true))
        incognito.value = listOf(IncognitoSource("https://Hoshi.example/1", "Hoshi 1", isIncognito = true))
        // Another title
        compose.runUntil { compose.onAllNodes(says).fetchSemanticsNodes().isEmpty() }
    }

    @Test
    fun incognito_has_a_page() {
        show()
        compose.runOnIdle { actions.incognito() }
        waitFor(isFocused() and hasText("Hoshi"))
        compose.onNode(hasText("Kitsune") and hasClickAction()).assertExists()
    }

    @Test
    fun a_title_whose_extension_is_gone_says_so() {
        show()
        compose.runOnIdle { actions.details("Old show", "", "https://old.example", "", "old", OpenedFrom.OTHER) }

        compose.onNodeWithText("The extension for this title isn't installed").assertExists()
        compose.onNodeWithText("Go back").assertIsFocused()
    }

    @Test
    fun browse_stores_the_source_that_was_picked() {
        show()
        compose.press(Key.DirectionUp)
        compose.press(Key.DirectionCenter)
        compose.press(Key.DirectionDown)
        compose.press(Key.DirectionCenter)

        assertEquals("Kitsune", runBlocking { DataStoreHandling().currentService.asFlow().first() })
    }

    @Test
    fun browse_offers_extensions_when_the_only_one_is_broken() {
        val broken = object : KmpApiService by hoshi {
            override val notWorking = true
        }
        sources.setSources(listOf(KmpSourceInformation(broken, "Hoshi", null, "Hoshi")))
        // As SetupRepository does
        currentSource.tryEmit(null)

        show("Get extensions")
    }

    @Test
    fun get_extensions_is_never_there_twice() {
        sources.setSources(emptyList())
        currentSource.tryEmit(null)
        actions.homeScreenNavigate(TvDestination.Settings.key)
        actions.extensionList()
        show("Get extensions")

        ok()
        waitForFocus("Repos")
        assertEquals(listOf(TvHome, Screen.Settings, Screen.RecentScreen, Screen.ExtensionListScreen), actions.backStack.toList())

        compose.pressBack()
        waitForFocus("Get extensions")
    }

    /** Presses OK twice on "Update all", the second time before the rows show that anything started. */
    private fun updateAllTwice(fileType: String) {
        catalogs = listOf(Updates(fileType))
        val packages = shadowOf(compose.activity.packageManager)
        packages.setCanRequestPackageInstalls(true)
        listOf("Hoshi", "Kitsune").forEach {
            packages.installPackage(PackageInfo().apply { packageName = it; versionName = "1.0.0" })
        }
        show()
        compose.runOnIdle { actions.extensionList() }
        waitFor(hasText("Update all (2)"))
        compose.press(Key.DirectionUp)
        compose.press(Key.DirectionRight, times = 4)
        compose.onNode(isFocused() and hasText("Update all (2)")).assertExists()

        // Without giving the UI a turn in between
        compose.runOnUiThread {
            listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP, KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP).forEach {
                compose.activity.dispatchKeyEvent(KeyEvent(it, KeyEvent.KEYCODE_DPAD_CENTER))
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun a_second_ok_on_update_all_does_not_start_a_catalogs_installs_again() {
        updateAllTwice("cs3")
        compose.runUntil { installs.isNotEmpty() }
        // One after the other, and the first never ends
        assertEquals(listOf("Hoshi"), installs)
    }

    @Test
    fun a_second_ok_on_update_all_does_not_start_the_downloads_again() {
        updateAllTwice("apk")
        compose.runUntil { installs.isNotEmpty() }
        assertEquals(listOf("Hoshi"), installs)
    }

    // region The first run

    /** Before anything is on it. */
    private fun newTv() = runBlocking {
        DataStoreHandling().hasGoneThroughOnboarding.clear()
        sources.setSources(emptyList())
    }

    private fun isSetUp() = runBlocking { DataStoreHandling().hasGoneThroughOnboarding.get() }
    private fun isMarked() = runBlocking { DataStoreHandling().tvSetupStarted.get() }

    private fun onboarding(navigation: Navigation3Actions) = TvOnboarding(
        navigation, DataStoreHandling(), MutableStateFlow(null), ExtensionSetup(installer), ExtensionInstalls(installer), sources,
    )

    @Test
    fun a_page_from_a_notification_waits_for_the_first_page() {
        val navigation = Navigation3Actions(TvHome)
        val front = TvFront(navigation, EpisodeLoader())
        val pages = SetupPages(navigation, MutableStateFlow(null), DataStoreHandling(), ExtensionSetup(installer), front, use(), onboarding(navigation))
        pages.openOnTop { navigation.goToDailyOverview() }
        compose.runUntil { navigation.backStack.size == 2 }
        assertTrue(pages.isReady.value)
        assertEquals(listOf(TvHome, Screen.DailyOverview()), navigation.backStack.toList())
    }

    // It would open by itself at the end of the episode, long after somebody asked for it
    @Test
    fun a_page_from_a_notification_does_not_wait_for_the_end_of_an_episode() {
        val navigation = Navigation3Actions(TvHome)
        val front = TvFront(navigation, EpisodeLoader())
        val pages = SetupPages(navigation, MutableStateFlow(null), DataStoreHandling(), ExtensionSetup(installer), front, use(), onboarding(navigation))
        compose.runUntil { pages.isReady.value }
        navigation.navigate(VideoScreen("https://videos.example/1.mp4", "Part 1", true, ""))
        pages.openOnTop { navigation.goToDailyOverview() }
        showNothing()
        compose.waitForIdle()
        navigation.popBackStack()
        compose.waitForIdle()
        // One that is asked for later opens, so the first had its chance
        pages.openOnTop { navigation.navigate(Screen.Settings) }
        compose.runUntil { navigation.backStack.last() == Screen.Settings }
        assertEquals(listOf(TvHome, Screen.Settings), navigation.backStack.toList())
    }

    @Test
    fun a_page_from_a_notification_waits_until_nothing_is_typed() {
        val navigation = Navigation3Actions(TvHome)
        val front = TvFront(navigation, EpisodeLoader())
        val pages = SetupPages(navigation, MutableStateFlow(null), DataStoreHandling(), ExtensionSetup(installer), front, use(), onboarding(navigation))
        compose.runUntil { pages.isReady.value }
        front.textPanels++
        var isDropped = false
        pages.openOnTop(onDropped = { isDropped = true }) { navigation.goToDailyOverview() }
        showNothing()
        compose.waitForIdle()
        assertEquals(listOf<NavKey>(TvHome), navigation.backStack.toList())
        front.textPanels--
        compose.runUntil { navigation.backStack.size == 2 }
        assertEquals(listOf(TvHome, Screen.DailyOverview()), navigation.backStack.toList())
        assertFalse(isDropped)
    }

    // Its pages lead to a TV that can be used
    @Test
    fun a_page_from_a_notification_does_not_cover_the_first_run() {
        newTv()
        val navigation = Navigation3Actions(TvHome)
        val front = TvFront(navigation, EpisodeLoader())
        val pages = SetupPages(navigation, MutableStateFlow(null), DataStoreHandling(), ExtensionSetup(installer), front, use(), onboarding(navigation))
        pages.openOnTop { navigation.goToDailyOverview() }
        compose.runUntil { pages.isReady.value }
        showNothing()
        compose.waitForIdle()
        assertEquals(listOf<NavKey>(WelcomeKey), navigation.backStack.toList())
    }

    /** For tests without a page. `waitForIdle` waits two seconds for content when there is none. */
    private fun showNothing() = compose.setContent {}

    /** The page that the next start of the app begins with. */
    private fun nextStart(): NavKey {
        val navigation = Navigation3Actions(TvHome)
        val front = TvFront(navigation, EpisodeLoader())
        val pages = SetupPages(navigation, MutableStateFlow(null), DataStoreHandling(), ExtensionSetup(installer), front, use(), onboarding(navigation))
        compose.runUntil { pages.isReady.value }
        return navigation.backStack.single()
    }

    private fun waitForFocus(text: String) = compose.runUntil {
        compose.onAllNodes(isFocused() and hasText(text)).fetchSemanticsNodes().isNotEmpty()
    }
    private fun ok() = compose.press(Key.DirectionCenter)
    private fun hasLeft() = compose.activity.isFinishing || shadowOf(compose.activity).isTaskMovedToBack()

    private fun pair(invite: LinkInvite = server.invite()!!) {
        phone.setForeground(true)
        val pairing = phoneScope.async { phone.pair(invite) }
        // Pairing alone may take the phone 10 seconds
        compose.waitUntil(30_000) {
            compose.waitForIdle()
            pairing.isCompleted && phone.status.value is LinkStatus.Connected && server.connected.value.isNotEmpty()
        }
        assertTrue(pairing.getCompleted().isSuccess)
    }

    private var offers = 0L

    /** As after "Set up this TV" on the phone. */
    private fun sendSetup(vararg names: String) = runBlocking {
        val extensions = names.map { LinkExtension("package.$it", it) }
        assertTrue(phone.send(SetupStart(SetupOffer(emptySet(), 0, emptyList(), emptyList(), extensions, null, ++offers))))
        assertTrue(phone.send(SetupEnd))
    }

    private fun answer(status: DownloadAndInstallStatus) = runBlocking { withTimeout(10_000) { prompts.receive().send(status) } }

    @Test
    fun starts_with_welcome() {
        newTv()
        showHome("Set up with phone")
        compose.onNodeWithText("AnimeWorld,\non the big screen").assertIsDisplayed()
        // Neither the menu nor another page
        compose.press(Key.DirectionLeft)
        compose.onNode(isFocused() and hasText("Set up with phone")).assertExists()
        assertEquals(listOf(WelcomeKey), actions.backStack.toList())
        assertFalse(isSetUp())
    }

    @Test
    fun nothing_is_shown_before_it_is_known_what_comes_first() {
        runBlocking { DataStoreHandling().hasGoneThroughOnboarding.clear() }
        sources = SourceRepository()
        val koin = koinApplication { modules(surroundings, tvNavGraph()) }
        compose.setContent { KoinIsolatedContext(koin) { TvRoot() } }
        compose.waitForIdle()
        compose.onNode(isFocused()).assertDoesNotExist()
        compose.onAllNodes(hasClickAction()).assertCountEquals(0)

        sources.setSources(emptyList())
        waitForFocus("Set up with phone")
    }

    private fun picture() = compose.onNode(isRoot()).captureToImage().toPixelMap()
    private fun PixelMap.has(color: Color) = (0 until width).any { x -> (0 until height).any { y -> this[x, y] == color } }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun the_stored_look_reaches_the_app() {
        runBlocking {
            tvThemeColor.set(TvThemeColor.Green)
            tvCardSize.set(TvCardSize.Large)
        }
        val shared = MutableStateFlow(Settings(amoledMode = true))
        val disk = CompletableDeferred<Unit>()
        // Setup doesn't need these
        storedSettings = shared.onStart { disk.await() }
        val koin = koinApplication { modules(surroundings, tvNavGraph()) }
        compose.setContent { KoinIsolatedContext(koin) { TvRoot() } }
        compose.runUntil { koin.koin.get<SetupPages>().isReady.value }
        compose.waitForIdle()
        compose.onAllNodes(hasClickAction()).assertCountEquals(0)

        disk.complete(Unit)
        compose.waitUntil(5_000) {
            compose.mainClock.advanceTimeByFrame()
            compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().isNotEmpty()
        }
        // The current page in the menu
        val green = tvColors(TvThemeColor.Green, Color.Black, amoled = true).secondary
        picture().let {
            assertTrue(it.has(green))
            assertFalse(it.has(tvColors(TvThemeColor.Crimson, Color.Black, amoled = true).secondary))
            assertEquals(Color.Black, it[5, it.height - 5])
        }
        waitForFocus("Hoshi 0")
        assertEquals(TvCardSize.Large.cover.width, compose.onNode(isFocused()).getBoundsInRoot().width)

        shared.value = shared.value.copy(
            colorBlindnessType = ColorBlindnessType.Protanopia, colorVisionMode = ColorVisionMode.Simulate, colorVisionStrength = 1f,
        )
        compose.runUntil { !picture().has(green) }
    }

    private data object LookPage : NavKey

    /** In the middle of the change, outside of the circle: the old picture, with its color vision correction made once. */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun a_new_theme_sweeps_over_the_whole_app_but_not_over_a_video() {
        storedSettings = flowOf(
            Settings(colorBlindnessType = ColorBlindnessType.Protanopia, colorVisionMode = ColorVisionMode.Simulate, colorVisionStrength = 1f)
        )
        lateinit var sweep: (Offset, () -> Unit) -> Unit
        val page = module { navigation<LookPage> { sweep = LocalColorSweep.current!! } }
        val koin = koinApplication { modules(surroundings, tvNavGraph(), page) }
        val appearance = koin.koin.get<TvAppearance>()
        compose.setContent { KoinIsolatedContext(koin) { TvRoot() } }
        waitForFocus("Hoshi 0")
        actions.navigate(LookPage)
        compose.waitForIdle()
        // The closed menu is over the page on this side
        fun left() = picture().let { picture -> (4 until picture.height step 8).map { picture[32, it] } }
        val before = left()
        assertTrue(before.toSet().size > 1)

        fun change(theme: TvThemeColor) = compose.runOnUiThread {
            CoroutineScope(Dispatchers.Main).launch { appearance.change(appearance.look.copy(theme = theme), Offset(900f, 270f), sweep) }
        }
        compose.mainClock.autoAdvance = false
        change(TvThemeColor.Green)
        compose.waitUntil(5_000) {
            compose.passTime(16)
            // The sweep waits for the app to be drawn, which only this does here
            picture()
            appearance.colors !== TvColors
        }
        compose.passTime(160)
        assertEquals(before, left())
        compose.passTime(1_000)
        assertFalse(before == left())
        compose.mainClock.autoAdvance = true

        actions.navigate(VideoScreen("https://videos.example/1.mp4", "Part 1", true, ""))
        var applied = false
        compose.runOnUiThread {
            sweep(Offset.Zero) { applied = true }
            assertTrue(applied)
        }
    }

    @Test
    fun a_new_activity_does_not_wait_for_the_stored_look_again() {
        var activity by mutableStateOf(0)
        val koin = koinApplication { modules(surroundings, tvNavGraph()) }
        setupReceiver = { koin.koin.get() }
        compose.setContent { KoinIsolatedContext(koin) { key(activity) { TvRoot() } } }
        waitForFocus("Hoshi 0")
        storedSettings = flow { awaitCancellation() }
        activity++
        compose.waitForIdle()
        compose.onNode(isFocused()).assertExists()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun details_take_their_colors_from_the_cover_if_the_user_wants_that() {
        val shared = MutableStateFlow(Settings(usePalette = false))
        storedSettings = shared
        show()
        val cover = Bitmap.createBitmap(32, 48, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF1040C0.toInt()) }.asImageBitmap()
        covers.offer(SharedItemKey("https://Hoshi.example/0", "Hoshi"), cover)
        compose.press(Key.DirectionCenter)
        waitFor(isFocused() and hasText("Play episode 1"))
        fun top() = picture().let { it[it.width * 11 / 20, 5] }
        // Until the page has come in
        compose.runUntil { top() == TvColors.background }
        shared.value = shared.value.copy(usePalette = true)
        // They are found on another thread
        compose.runUntil { top().let { it.blue > it.red * 2 } }
        shared.value = shared.value.copy(usePalette = false)
        compose.runUntil { top() == TvColors.background }
    }

    // Many extensions can take long, and their owner has seen this TV before
    @Test
    fun a_slow_start_is_not_held_up() {
        runBlocking { DataStoreHandling().hasGoneThroughOnboarding.clear() }
        val installed = sources.list
        sources = SourceRepository()
        val koin = koinApplication { modules(surroundings, tvNavGraph()) }
        compose.setContent { KoinIsolatedContext(koin) { TvRoot() } }
        compose.waitForIdle()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4))
        compose.runUntil { koin.koin.get<SetupPages>().isReady.value }
        assertEquals(listOf(TvHome), actions.backStack.toList())
        assertFalse(isSetUp())

        sources.setSources(installed)
        compose.runUntil { isSetUp() }
        assertEquals(listOf(TvHome), actions.backStack.toList())
    }

    @Test
    fun an_existing_user() {
        newTv()
        favoriteCount = 1
        assertEquals(TvHome, nextStart())
        compose.runUntil { isSetUp() }

        // Even if the last one goes later
        favoriteCount = 0
        assertEquals(TvHome, nextStart())

        newTv()
        sources.setSources(listOf(KmpSourceInformation(hoshi, "Hoshi", null, "Hoshi")))
        assertEquals(TvHome, nextStart())
        compose.runUntil { isSetUp() }
    }

    // The phone can start something in the meantime
    @Test
    fun welcome_replaces_nothing_but_the_first_page() {
        newTv()
        sources = SourceRepository()
        val navigation = Navigation3Actions(TvHome)
        val front = TvFront(navigation, EpisodeLoader())
        val pages = SetupPages(navigation, MutableStateFlow(null), DataStoreHandling(), ExtensionSetup(installer), front, use(), onboarding(navigation))
        showNothing()
        compose.waitForIdle()
        assertFalse(pages.isReady.value)
        navigation.navigate(Screen.RecentScreen)
        sources.setSources(emptyList())
        compose.runUntil { pages.isReady.value }
        assertEquals(listOf(TvHome, Screen.RecentScreen), navigation.backStack.toList())
        assertFalse(isSetUp())

        // A mark of an earlier start would welcome somebody who has used the TV by the next one
        runBlocking { DataStoreHandling().tvSetupStarted.set(true) }
        val next = SetupPages(navigation, MutableStateFlow(null), DataStoreHandling(), ExtensionSetup(installer), front, use(), onboarding(navigation))
        compose.runUntil { next.isReady.value }
        compose.runUntil { !isMarked() }
        assertEquals(listOf(TvHome, Screen.RecentScreen), navigation.backStack.toList())
    }

    @Test
    fun a_start_that_took_too_long_leaves_no_mark() {
        newTv()
        runBlocking { DataStoreHandling().tvSetupStarted.set(true) }
        val stored = otakuDataStore
        val disk = CompletableDeferred<Unit>()
        otakuDataStore = object : DataStore<Preferences> by stored {
            override val data = stored.data.onStart { disk.await() }
        }
        val navigation = Navigation3Actions(TvHome)
        val front = TvFront(navigation, EpisodeLoader())
        val pages = SetupPages(navigation, MutableStateFlow(null), DataStoreHandling(), ExtensionSetup(installer), front, use(), onboarding(navigation))
        showNothing()
        compose.waitForIdle()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4))
        compose.runUntil { pages.isReady.value }
        assertEquals(listOf(TvHome), navigation.backStack.toList())
        disk.complete(Unit)
        compose.runUntil { !isMarked() }
        assertFalse(isSetUp())
        favoriteCount = 1
        assertEquals(TvHome, nextStart())
    }

    @Test
    fun settings_that_cannot_be_read_do_not_hold_up_the_start() {
        otakuDataStore = object : DataStore<Preferences> {
            override val data = flow<Preferences> { awaitCancellation() }
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences) = error("unused")
        }
        val navigation = Navigation3Actions(TvHome)
        val front = TvFront(navigation, EpisodeLoader())
        val pages = SetupPages(navigation, MutableStateFlow(null), DataStoreHandling(), ExtensionSetup(installer), front, use(), onboarding(navigation))
        showNothing()
        compose.waitForIdle()
        assertFalse(pages.isReady.value)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4))
        compose.runUntil { pages.isReady.value }
        assertEquals(listOf(TvHome), navigation.backStack.toList())
    }

    // Debug builds add them at every start
    @Test
    fun the_examples_are_not_an_extension_of_the_user() {
        newTv()
        sources.addSource(ExampleService.getSourceInformation("anime"))
        sources.addSource(KmpSourceInformation(hoshi, "Example Anime", null, "js.example_anime"))
        assertEquals(WelcomeKey, nextStart())
    }

    /** The end of the first run. */
    private fun waitForHome() {
        compose.runUntil { actions.backStack.toList() == listOf(TvHome) }
        compose.runUntil { isSetUp() }
        assertEquals(TvHome, nextStart())
    }

    private fun waitForSources() = waitForStep("Plug in sources")

    /** Until its buttons work. */
    private fun waitForStep(title: String) {
        waitForFocus("Next")
        compose.onNodeWithText(title).assertIsDisplayed()
        assertEquals(listOf(WelcomeKey, OnboardingKey), actions.backStack.toList().takeLast(2))
        compose.passTime(500)
    }

    /** The only one of most of these tests. */
    private fun toTheLastStep(disk: CompletableDeferred<Unit>? = null) {
        newTv()
        disk?.let(::slowDisk)
        showHome("Set up with phone")
        compose.press(Key.DirectionRight)
        ok()
        waitForSources()
    }

    // What a restore brings, and what it can say about the phone that it came from
    @Test
    fun closed_in_the_middle() {
        newTv()
        assertEquals(WelcomeKey, nextStart())
        compose.runUntil { isMarked() }
        favoriteCount = 1
        sources.setSources(listOf(KmpSourceInformation(hoshi, "Hoshi", null, "Hoshi")))
        runBlocking { DataStoreHandling().hasGoneThroughOnboarding.set(true) }
        assertEquals(WelcomeKey, nextStart())
        runBlocking { DataStoreHandling().endTvSetup() }
        assertEquals(TvHome, nextStart())
    }

    @Test
    fun a_tv_in_use_never_sees_it() {
        // Its first run was one of an older version, and nothing is on it anymore
        newTv()
        runBlocking { DataStoreHandling().hasGoneThroughOnboarding.set(true) }
        assertEquals(TvHome, nextStart())
        assertFalse(isMarked())
    }

    @Test
    fun the_menu_stays_away_from_pages_that_a_step_opens() {
        toTheLastStep()
        compose.press(Key.DirectionUp)
        waitForFocus("Allow installs")
        compose.press(Key.DirectionDown, times = 2)
        waitForFocus("Pick extensions")
        ok()
        waitForFocus("Repos")
        compose.press(Key.DirectionLeft, times = 6)
        compose.onNodeWithText("Settings").assertDoesNotExist()
        compose.pressBack()
        waitForFocus("Pick extensions")
        compose.passTime(500)
        compose.pressBack()
        waitForFocus("Set up with remote")
        assertFalse(isSetUp())
    }

    @Test
    fun skipping_ends_the_first_run() {
        toTheLastStep()
        compose.press(Key.DirectionRight)
        ok()
        waitForFocus("Go on")
        compose.press(Key.DirectionDown)
        ok()
        waitForHome()
    }

    @Test
    fun the_phone_comes_in_during_a_step() {
        server.start("127.0.0.1")
        toTheLastStep()
        compose.press(Key.DirectionUp)
        compose.press(Key.DirectionDown)
        waitForFocus("Add a repo")
        pair()
        sendSetup("gone")
        waitForFocus("Done")
        assertEquals(listOf(WelcomeKey, OnboardingKey, SetupStepsKey), actions.backStack.toList())
        compose.passTime(500)
        ok()
        waitForFocus("Add a repo")
        assertEquals(listOf(WelcomeKey, OnboardingKey), actions.backStack.toList())
        assertFalse(isSetUp())
    }

    @Test
    fun the_code_over_a_step_leads_back_to_it() {
        toTheLastStep()
        compose.runOnIdle { setupPages().showCode() }
        waitForFocus("Use remote instead")
        ok()
        waitForSources()
    }

    @Test
    fun what_opens_over_a_step_leads_back_to_that_step() {
        newTv()
        val navigation = Navigation3Actions(TvHome)
        val front = TvFront(navigation, EpisodeLoader())
        val onboarding = TvOnboarding(
            navigation, DataStoreHandling(), MutableStateFlow(null), ExtensionSetup(installer), ExtensionInstalls(installer), sources,
            steps = OnboardingStep.entries.toSet(),
        )
        val pages = SetupPages(navigation, MutableStateFlow(null), DataStoreHandling(), ExtensionSetup(installer), front, use(), onboarding)
        compose.runUntil { pages.isReady.value }
        pages.useRemote()
        onboarding.next()
        onboarding.next()
        listOf({ pages.openSteps() } to pages::done, { pages.showCode() } to pages::useRemote).forEach { (open, close) ->
            open()
            assertEquals(3, navigation.backStack.size)
            close()
            assertEquals(listOf(WelcomeKey, OnboardingKey), navigation.backStack.toList())
            assertEquals(OnboardingStep.Player, onboarding.step.value)
        }
    }

    /** Storing takes until [disk] is done, or fails with it. */
    private fun slowDisk(disk: CompletableDeferred<Unit>) {
        val stored = otakuDataStore
        otakuDataStore = object : DataStore<Preferences> by stored {
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
                disk.await()
                return stored.updateData(transform)
            }
        }
    }

    // Or a power cut there would bring the first run back
    @Test
    fun home_waits_until_the_first_run_is_saved_as_done() {
        val disk = CompletableDeferred<Unit>()
        toTheLastStep(disk)
        ok()
        assertEquals(listOf(WelcomeKey, OnboardingKey), actions.backStack.toList())
        disk.complete(Unit)
        waitForHome()
    }

    // It may still have to store what the phone sent
    @Test
    fun a_disk_that_is_very_slow_still_stores_the_end_of_the_first_run() {
        val disk = CompletableDeferred<Unit>()
        toTheLastStep(disk)
        ok()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4))
        compose.runUntil { actions.backStack.toList() == listOf(TvHome) }
        assertFalse(isSetUp())
        disk.complete(Unit)
        waitForHome()
    }

    // Or the next start would show Home to somebody who has seen one step
    @Test
    fun the_mark_of_a_first_run_is_tried_again() {
        newTv()
        val stored = otakuDataStore
        var failures = 2
        otakuDataStore = object : DataStore<Preferences> by stored {
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences) =
                if (failures-- > 0) throw IOException("full") else stored.updateData(transform)
        }
        assertEquals(WelcomeKey, nextStart())
        compose.runUntil {
            // The clock of the test, past both waits
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(10))
            isMarked()
        }
    }

    // The button goes away at the first press, but not the thumb
    @Test
    fun a_second_press_on_the_last_button_opens_nothing_on_home() {
        continuing.value = listOf(watching("Lantern"))
        toTheLastStep()
        // Or the animations of Home take longer than somebody who presses twice
        compose.mainClock.autoAdvance = false
        ok()
        compose.waitUntil(5_000) {
            compose.mainClock.advanceTimeByFrame()
            compose.onAllNodes(isFocused() and hasText("Lantern")).fetchSemanticsNodes().isNotEmpty()
        }
        ok()
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.onNodeWithText("The extension for Lantern isn't installed").assertDoesNotExist()
        compose.onNode(isFocused() and hasText("Lantern")).assertExists()
        compose.passTime(500)
        ok()
        waitForFocus("Get extensions")
    }

    /** What the user does, or gets to see, before the end of the first run is stored. */
    private fun whileItIsStored(meanwhile: () -> Unit): List<NavKey> {
        val disk = CompletableDeferred<Unit>()
        toTheLastStep(disk)
        ok()
        meanwhile()
        compose.waitForIdle()
        val pages = actions.backStack.toList()
        disk.complete(Unit)
        // The way didn't end, so the setup isn't over
        compose.runUntil { isSetUp() && isMarked() }
        compose.waitForIdle()
        assertEquals(pages, actions.backStack.toList())
        return pages
    }

    @Test
    fun home_never_closes_a_video_that_the_phone_started() {
        val video = VideoScreen("https://videos.example/1.mp4", "Part 1", true, "")
        val pages = whileItIsStored { compose.runOnIdle { actions.navigate(video) } }
        assertEquals(listOf(WelcomeKey, OnboardingKey, video), pages)
        compose.pressBack()
        compose.pressBack()
        waitForSources()
        ok()
        waitForHome()
    }

    @Test
    fun a_page_over_the_sample_player_leads_back_to_its_step() {
        steps = setOf(OnboardingStep.Tips)
        newTv()
        showHome("Set up with phone")
        compose.press(Key.DirectionRight)
        ok()
        waitForStep("Three things to try")
        compose.press(Key.DirectionUp)
        compose.press(Key.DirectionDown, times = 2)
        ok()
        compose.press(Key.DirectionRight)
        waitFor(isFocused() and hasContentDescription("Sample player", substring = true))
        compose.runOnIdle { actions.navigate(VideoScreen("https://videos.example/1.mp4", "Part 1", true, "")) }
        compose.runUntil { compose.onAllNodes(hasContentDescription("Sample player", substring = true)).fetchSemanticsNodes().isEmpty() }
        compose.pressBack()
        compose.pressBack()
        waitForFocus("Left and Right in the player")
        assertEquals(listOf(WelcomeKey, OnboardingKey), actions.backStack.toList())
        compose.onNode(hasText("Left and Right in the player") and hasStateDescription("Tried")).assertExists()
        // It opens again, and the step goes on
        ok()
        waitFor(isFocused() and hasContentDescription("Sample player", substring = true))
        compose.pressBack()
        waitForFocus("Left and Right in the player")
        compose.press(Key.DirectionLeft)
        waitForFocus("Next")
        compose.passTime(500)
        ok()
        waitForHome()
    }

    @Test
    fun presses_do_nothing_while_the_end_is_stored() {
        val disk = CompletableDeferred<Unit>()
        toTheLastStep(disk)
        ok()
        compose.passTime(500)
        compose.pressBack()
        ok()
        compose.press(Key.DirectionRight)
        ok()
        compose.onNodeWithText("Skip the setup?").assertDoesNotExist()
        compose.onNode(isFocused() and hasText("Next")).assertExists()
        assertEquals(listOf(WelcomeKey, OnboardingKey), actions.backStack.toList())
        disk.complete(Unit)
        waitForHome()
        assertFalse(isMarked())
    }

    // The first save is still under way when the way ends for the second time
    @Test
    fun a_way_that_ends_after_all_is_stored_as_done() {
        val disk = CompletableDeferred<Unit>()
        toTheLastStep(disk)
        ok()
        compose.runOnIdle { actions.navigate(VideoScreen("https://videos.example/1.mp4", "Part 1", true, "")) }
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4))
        while (actions.backStack.last() != OnboardingKey) compose.pressBack()
        waitForSources()
        ok()
        disk.complete(Unit)
        waitForHome()
        compose.waitForIdle()
        assertFalse(isMarked())
    }

    /** Android ends the app and opens it again with what it had saved. Returns the stack of the new process. */
    private fun afterProcessDeath(withState: Boolean = true, isAgain: Boolean = false, meanwhile: () -> Unit = {}): List<NavKey> {
        val restoration = StateRestorationTester(compose)
        val bundle = Bundle()
        var processes = 0
        lateinit var current: TvOnboarding
        lateinit var pages: SetupPages
        restoration.setContent {
            val koin = remember {
                if (processes++ > 0) actions = Navigation3Actions(TvHome)
                koinApplication { modules(surroundings, tvNavGraph()) }.also {
                    current = it.koin.get()
                    current.restoreFrom(bundle.takeIf { withState && processes == 2 })
                    pages = it.koin.get()
                }
            }
            KoinIsolatedContext(koin) { TvRoot() }
        }
        if (isAgain) {
            compose.runUntil { pages.isReady.value }
            compose.runOnIdle { pages.runAgain() }
        }
        waitForFocus("Set up with phone")
        compose.press(Key.DirectionRight)
        ok()
        waitForSources()
        compose.press(Key.DirectionUp)
        compose.press(Key.DirectionDown, times = 2)
        waitForFocus("Pick extensions")
        ok()
        waitForFocus("Repos")
        compose.runOnIdle { current.saveTo(bundle) }
        meanwhile()
        restoration.emulateSavedInstanceStateRestore()
        compose.runUntil { processes == 2 && pages.isReady.value }
        return actions.backStack.toList()
    }

    @Test
    fun a_process_that_android_ended_goes_on_at_the_same_row() {
        newTv()
        assertEquals(listOf(WelcomeKey, OnboardingKey), afterProcessDeath())
        waitForFocus("Pick extensions")
        compose.passTime(500)
        compose.pressBack()
        waitForFocus("Set up with remote")
        assertFalse(isSetUp())
    }

    @Test
    fun an_app_that_was_closed_begins_at_welcome() {
        newTv()
        assertEquals(listOf<NavKey>(WelcomeKey), afterProcessDeath(withState = false))
    }

    @Test
    fun a_tv_in_use_does_not_get_the_steps_of_an_old_state() {
        newTv()
        assertEquals(listOf<NavKey>(TvHome), afterProcessDeath { runBlocking { DataStoreHandling().endTvSetup() } })
    }

    @Test
    fun a_second_setup_of_the_phone_during_a_step() {
        server.start("127.0.0.1")
        toTheLastStep()
        compose.press(Key.DirectionUp)
        waitForFocus("Allow installs")
        pair()
        listOf("gone", "gone 2").forEach {
            sendSetup(it)
            waitForFocus("Done")
            assertEquals(listOf(WelcomeKey, OnboardingKey, SetupStepsKey), actions.backStack.toList())
            compose.onNodeWithText(it).assertExists()
            compose.passTime(500)
            ok()
            waitForFocus("Allow installs")
            assertEquals(listOf(WelcomeKey, OnboardingKey), actions.backStack.toList())
        }
        assertFalse(isSetUp())
    }

    @Test
    fun home_does_not_close_the_steps_of_a_new_setup() {
        server.start("127.0.0.1")
        val pages = whileItIsStored {
            pair()
            sendSetup("a")
            waitForFocus("a")
        }
        assertEquals(listOf(WelcomeKey, OnboardingKey, SetupStepsKey), pages)
        compose.onNode(isFocused() and hasText("a")).assertExists()
    }

    @Test
    fun a_disk_that_fails_does_not_hold_up_the_end_of_the_first_run() {
        toTheLastStep(CompletableDeferred<Unit>().apply { completeExceptionally(IOException("full")) })
        ok()
        compose.runUntil { actions.backStack.toList() == listOf(TvHome) }
    }

    @Test
    fun with_the_remote() {
        steps = OnboardingSteps.keys
        newTv()
        showHome("Set up with phone")
        compose.press(Key.DirectionRight)
        ok()
        goThrough("Make it yours", "Plug in sources", "Set up the player", "Bring your data", "Never miss an episode", "Three things to try")
        waitForHome()
    }

    /** With nothing but Next, to the last page and past it. */
    private fun goThrough(vararg steps: String, isFirstRun: Boolean = true) {
        steps.forEach {
            waitForStep(it)
            assertEquals(!isFirstRun, isSetUp())
            ok()
        }
        waitForFocus("Start watching")
        compose.onNodeWithText("You're all set").assertIsDisplayed()
        assertEquals(!isFirstRun, isSetUp())
        compose.passTime(500)
        ok()
    }

    // region The setup once more

    private val allSteps = arrayOf(
        "Make it yours", "Plug in sources", "Set up the player", "Bring your data", "Never miss an episode", "Three things to try",
    )
    private val overSettings = listOf(TvHome, Screen.Settings, WelcomeKey)

    /** From Settings, on a TV that is in use. */
    private fun runAgain() {
        actions.homeScreenNavigate(TvDestination.Settings.key)
        showHome("Account and sync")
        repeat(SettingsSection.entries.size) {
            if (compose.onAllNodes(isFocused() and hasText("About")).fetchSemanticsNodes().isEmpty()) compose.press(Key.DirectionDown)
        }
        waitForFocus("About")
        compose.press(Key.DirectionRight)
        waitForFocus("App update")
        repeat(12) {
            if (compose.onAllNodes(isFocused() and hasText("Run setup again")).fetchSemanticsNodes().isEmpty()) compose.press(Key.DirectionDown)
        }
        waitForFocus("Run setup again")
        ok()
        waitForFocus("Set up with phone")
        assertEquals(overSettings, actions.backStack.toList())
    }

    private fun assertStartsAtHome() {
        compose.waitForIdle()
        assertTrue(isSetUp())
        assertFalse(isMarked())
        assertEquals(TvHome, nextStart())
        assertFalse(isMarked())
    }

    @Test
    fun run_setup_again() {
        steps = OnboardingSteps.keys
        favoriteCount = 1
        runBlocking { tvThemeColor.set(TvThemeColor.Green) }
        storedSettings = MutableStateFlow(Settings())
        val installed = sources.list
        // Nothing of it as a new TV has it
        val before = runBlocking {
            settings.mediaCheckerSettings.run { set(get().copy(shouldRun = false, interval = 6)) }
            subtitles.update { it.copy(preferredLanguages = listOf("de", "ja")) }
            videoPlayerStyle.set(PlayerStyle.Theater)
            Triple(otakuDataStore.data.first(), storedSettings.first(), subtitles.style.first())
        }
        runAgain()
        // Neither the menu nor another page
        compose.press(Key.DirectionLeft)
        compose.onNode(isFocused() and hasText("Set up with phone")).assertExists()
        compose.press(Key.DirectionRight)
        ok()
        waitForStep("Make it yours")
        compose.press(Key.DirectionUp)
        waitFor(isFocused() and hasContentDescription("Green"))
        compose.press(Key.DirectionLeft, times = 7)
        waitForFocus("Next")
        // With the remote every step is there, also those that have nothing left to do
        goThrough(*allSteps, isFirstRun = false)
        compose.runUntil { actions.backStack.toList() == listOf(TvHome) }
        assertStartsAtHome()
        assertEquals(before, runBlocking { Triple(otakuDataStore.data.first(), storedSettings.first(), subtitles.style.first()) })
        assertEquals(installed, sources.list)
    }

    @Test
    fun back_from_welcome() {
        runAgain()
        compose.pressBack()
        waitForFocus("Run setup again")
        assertEquals(listOf(TvHome, Screen.Settings), actions.backStack.toList())

        // Also after a step
        ok()
        waitForFocus("Set up with phone")
        compose.press(Key.DirectionRight)
        ok()
        waitForSources()
        compose.pressBack()
        waitForFocus("Set up with remote")
        compose.pressBack()
        waitForFocus("Run setup again")

        ok()
        waitForFocus("Set up with phone")
        compose.press(Key.DirectionRight)
        ok()
        waitForSources()
        compose.press(Key.DirectionRight)
        ok()
        waitForFocus("Go on")
        compose.press(Key.DirectionDown)
        ok()
        compose.runUntil { actions.backStack.toList() == listOf(TvHome) }
        assertStartsAtHome()
    }

    @Test
    fun closed_while_running_again() {
        // So that nothing but what is stored tells that this TV is in use
        sources.setSources(emptyList())
        runAgain()
        assertStartsAtHome()
        compose.press(Key.DirectionRight)
        ok()
        waitForSources()
        assertStartsAtHome()

        // The phone starts a video just as the setup ends
        val disk = CompletableDeferred<Unit>()
        slowDisk(disk)
        ok()
        val video = VideoScreen("https://videos.example/1.mp4", "Part 1", true, "")
        compose.runOnIdle { actions.navigate(video) }
        disk.complete(Unit)
        compose.waitForIdle()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4))
        compose.waitForIdle()
        assertEquals(overSettings + OnboardingKey + video, actions.backStack.toList())
        assertStartsAtHome()
        while (actions.backStack.last() != OnboardingKey) compose.pressBack()
        waitForSources()
        ok()
        compose.runUntil { actions.backStack.toList() == listOf(TvHome) }
        assertStartsAtHome()
    }

    @Test
    fun a_process_that_android_ended_while_running_again() {
        sources.setSources(emptyList())
        assertEquals(listOf<NavKey>(TvHome), afterProcessDeath(isAgain = true))
        assertStartsAtHome()
    }

    @Test
    fun with_the_phone_again() {
        steps = OnboardingSteps.keys
        server.start("127.0.0.1")
        runAgain()
        pair()
        sendSetup("a", "gone")
        waitForFocus("a")
        assertEquals(overSettings + SetupStepsKey, actions.backStack.toList())
        answer(DownloadAndInstallStatus.Installed)
        waitForFocus("Done")
        compose.passTime(500)
        ok()
        // The TV has extensions
        goThrough("Make it yours", "Set up the player", "Bring your data", "Never miss an episode", "Three things to try", isFirstRun = false)
        compose.runUntil { actions.backStack.toList() == listOf(TvHome) }
        assertStartsAtHome()
    }

    // What it has sent before this run doesn't leave out anything
    @Test
    fun with_the_remote_after_the_phone_was_used_before() {
        steps = OnboardingSteps.keys
        server.start("127.0.0.1")
        actions.homeScreenNavigate(TvDestination.Settings.key)
        showHome("Account and sync")
        pair()
        sendSetup("gone")
        waitForFocus("Done")
        compose.passTime(500)
        ok()
        waitForFocus("Account and sync")
        compose.runOnIdle { setupPages().runAgain() }
        waitForFocus("Set up with phone")
        compose.press(Key.DirectionRight)
        ok()
        goThrough(*allSteps, isFirstRun = false)
        compose.runUntil { actions.backStack.toList() == listOf(TvHome) }
    }

    /** Somebody left the page with Back, long ago. */
    private fun runAgainAfterTheSetupOf(extension: String, focused: String) {
        server.start("127.0.0.1")
        actions.homeScreenNavigate(TvDestination.Settings.key)
        showHome("Account and sync")
        pair()
        sendSetup(extension)
        waitForFocus(focused)
        compose.passTime(500)
        compose.pressBack()
        waitForFocus("Account and sync")
        compose.runOnIdle { setupPages().runAgain() }
    }

    @Test
    fun an_old_result_of_the_phone_is_not_part_of_a_run_again() {
        runAgainAfterTheSetupOf("gone", focused = "Done")
        waitForFocus("Set up with phone")
        ok()
        waitForFocus("Use remote instead")
        assertEquals(overSettings + SetupPairKey, actions.backStack.toList())
    }

    @Test
    fun a_setup_that_is_running_goes_on_in_a_run_again() {
        runAgainAfterTheSetupOf("a", focused = "a")
        waitForFocus("Continue setup")
        ok()
        waitForFocus("a")
        assertEquals(overSettings + SetupStepsKey, actions.backStack.toList())
    }

    @Test
    fun the_phone_comes_in_while_running_again() {
        server.start("127.0.0.1")
        runAgain()
        compose.press(Key.DirectionRight)
        ok()
        waitForSources()
        compose.press(Key.DirectionUp)
        waitForFocus("Allow installs")
        pair()
        sendSetup("gone")
        waitForFocus("Done")
        assertEquals(overSettings + OnboardingKey + SetupStepsKey, actions.backStack.toList())
        compose.passTime(500)
        ok()
        waitForFocus("Allow installs")
        assertStartsAtHome()
    }

    // The first run keeps them away, but this user knows the app
    @Test
    fun a_page_from_a_notification_while_running_again() {
        runAgain()
        compose.press(Key.DirectionRight)
        ok()
        waitForSources()
        val page = Screen.AppUpdate(startDownload = false)
        var isDropped = false
        compose.runOnIdle { setupPages().openOnTop(onDropped = { isDropped = true }) { actions.navigate(page) } }
        compose.runUntil { actions.backStack.last() == page }
        assertFalse(isDropped)
        compose.runOnIdle { actions.popBackStack() }
        waitForSources()
    }

    // endregion

    @Test
    fun the_subtitle_page_leads_back_to_its_row() {
        steps = setOf(OnboardingStep.Player)
        newTv()
        showHome("Set up with phone")
        compose.press(Key.DirectionRight)
        ok()
        waitForStep("Set up the player")
        compose.press(Key.DirectionUp)
        waitForFocus("Classic")
        compose.press(Key.DirectionDown, times = 3)
        waitForFocus("Size, font and color")
        ok()
        waitForFocus("Size")
        assertEquals(SubtitleStyleKey, actions.backStack.last())
        compose.pressBack()
        waitForFocus("Size, font and color")
    }

    @Test
    fun a_backup_from_the_data_step() {
        steps = setOf(OnboardingStep.Data)
        backups.write("a.zip", "favorites.json" to "[]", TV_SETTINGS_KEY to "{}")
        newTv()
        showHome("Set up with phone")
        compose.press(Key.DirectionRight)
        ok()
        waitForStep("Bring your data")
        compose.press(Key.DirectionUp)
        waitForFocus("Sign in to sync")
        compose.press(Key.DirectionDown)
        waitForFocus("Restore a backup")
        ok()
        waitForFocus("a.zip")
        ok()
        waitForFocus("Restore")
        compose.onNode(hasText("Settings") and hasClickAction()).assertIsOff()
        compose.onNode(hasText("Favorites") and hasClickAction()).assertIsOn()
        compose.pressBack()
        waitForFocus("a.zip")
        compose.pressBack()
        waitForFocus("Restore a backup")
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun with_the_phone() {
        steps = OnboardingSteps.keys
        newTv()
        server.start("127.0.0.1")
        showHome("Set up with phone")
        ok()
        val invite = compose.readInvite()
        assertTrue(invite.forSetup)
        pair(invite)
        waitFor(hasText("Linked with Pixel 9"))
        compose.mainClock.advanceTimeBy(4_000)
        waitForFocus("Show the code again")
        compose.onNodeWithText("Choose on your phone what to send").assertIsDisplayed()

        sendSetup("a", "b", "gone")
        waitForFocus("a")
        answer(DownloadAndInstallStatus.Installed)
        waitForFocus("b")
        assertFalse(isSetUp())
        answer(DownloadAndInstallStatus.Installed)
        waitForFocus("Done")
        compose.onNodeWithText("Couldn't install 1 of 3 extensions").assertExists()
        compose.passTime(500)
        ok()
        // The test's installer adds no source
        goThrough("Make it yours", "Plug in sources", "Set up the player", "Bring your data", "Never miss an episode", "Three things to try")
        waitForHome()
    }

    @Test
    fun a_phone_that_brought_the_extensions_leaves_out_their_step() {
        steps = OnboardingSteps.keys
        newTv()
        server.start("127.0.0.1")
        showHome("Set up with phone")
        pair()
        sendSetup("a")
        waitForFocus("a")
        sources.setSources(listOf(KmpSourceInformation(hoshi, "Hoshi", null, "Hoshi")))
        answer(DownloadAndInstallStatus.Installed)
        waitForFocus("Done")
        compose.passTime(500)
        ok()
        goThrough("Make it yours", "Set up the player", "Bring your data", "Never miss an episode", "Three things to try")
        waitForHome()
    }

    @Test
    fun back_doesnt_trap() {
        newTv()
        server.start("127.0.0.1")
        showHome("Set up with phone")
        ok()
        waitForFocus("Use remote instead")
        compose.pressBack()
        waitForFocus("Set up with phone")

        // During the steps it asks nothing, and they go on
        pair()
        sendSetup("a")
        waitForFocus("a")
        compose.pressBack()
        waitForFocus("Continue setup")
        ok()
        waitForFocus("a")
        compose.pressBack()
        waitForFocus("Continue setup")
        assertFalse(isSetUp())
        // All is there now, and there is nothing left to continue
        answer(DownloadAndInstallStatus.Installed)
        waitForSources()
        assertFalse(isSetUp())
        // Nor does Welcome lead there by itself again
        compose.pressBack()
        waitForFocus("Set up with phone")
        compose.waitForIdle()
        assertEquals(listOf<NavKey>(WelcomeKey), actions.backStack.toList())
    }

    @Test
    fun back_leaves_the_app_from_welcome() {
        newTv()
        showHome("Set up with phone")
        assertFalse(hasLeft())
        compose.pressBack()
        assertTrue(hasLeft())
    }

    @Test
    fun back_after_a_good_end_is_done() {
        newTv()
        server.start("127.0.0.1")
        showHome("Set up with phone")
        pair()
        sendSetup("a")
        waitForFocus("a")
        answer(DownloadAndInstallStatus.Installed)
        waitForFocus("Done")
        compose.pressBack()
        waitForSources()
        ok()
        waitForHome()

        // Nor does the old result come back later
        compose.runOnIdle { setupPages().openSteps() }
        waitForFocus("Show the code again")
        compose.onNodeWithText("Choose on your phone what to send").assertIsDisplayed()
    }

    // Whoever has gone on without the phone isn't pulled out of what they do
    @Test
    fun a_good_end_during_a_step() {
        server.start("127.0.0.1")
        toTheLastStep()
        pair()
        sendSetup("a")
        waitForFocus("a")
        compose.pressBack()
        waitForSources()
        compose.press(Key.DirectionUp)
        waitForFocus("Allow installs")
        answer(DownloadAndInstallStatus.Installed)
        compose.runUntil { setupReceiver().state.value?.isFinished == true }
        compose.waitForIdle()
        assertEquals(listOf(WelcomeKey, OnboardingKey), actions.backStack.toList())
        compose.onNode(isFocused() and hasText("Allow installs")).assertExists()
        // Its result is no news anymore
        compose.runOnIdle { setupPages().openSteps() }
        waitForFocus("Show the code again")
        compose.pressBack()
        waitForFocus("Allow installs")

        // Nor does Welcome lead back here
        compose.pressBack()
        waitForFocus("Set up with remote")
        compose.waitForIdle()
        assertEquals(listOf<NavKey>(WelcomeKey), actions.backStack.toList())
        assertFalse(isSetUp())
    }

    // The page is the same one then, but what it shows isn't what "Done" was about
    @Test
    fun a_new_setup_right_after_done_goes_on() {
        newTv()
        val disk = CompletableDeferred<Unit>()
        slowDisk(disk)
        server.start("127.0.0.1")
        showHome("Set up with phone")
        pair()
        sendSetup("gone")
        waitForFocus("Done")
        // So that there is no step left
        sources.setSources(listOf(KmpSourceInformation(hoshi, "Hoshi", null, "Hoshi")))
        compose.passTime(500)
        ok()
        assertEquals(listOf(WelcomeKey, SetupStepsKey), actions.backStack.toList())
        sendSetup("b")
        waitForFocus("b")
        disk.complete(Unit)
        compose.runUntil { isSetUp() && isMarked() }
        compose.waitForIdle()
        assertEquals(listOf(WelcomeKey, SetupStepsKey), actions.backStack.toList())
        compose.onNode(isFocused() and hasText("b")).assertExists()
    }

    // Not all went well, so Back goes back, and Welcome offers the result again
    @Test
    fun back_after_a_bad_end_goes_back() {
        newTv()
        server.start("127.0.0.1")
        showHome("Set up with phone")
        pair()
        sendSetup("gone")
        waitForFocus("Done")
        compose.pressBack()
        waitForFocus("Continue setup")
        ok()
        waitForFocus("Done")
        compose.pressBack()
        waitForFocus("Continue setup")
        assertFalse(isSetUp())
    }

    @Test
    fun use_remote_instead_leads_to_the_steps() {
        newTv()
        showHome("Set up with phone")
        ok()
        waitForFocus("Use remote instead")
        ok()
        waitForSources()
        compose.pressBack()
        waitForFocus("Set up with phone")
    }

    @Test
    fun a_cut_connection() {
        newTv()
        server.start("127.0.0.1")
        showHome("Set up with phone")
        pair()
        // It never says that this is all
        runBlocking { phone.send(SetupStart(SetupOffer(emptySet(), 10, emptyList(), emptyList(), emptyList(), null, ++offers))) }
        waitForFocus("Your data")
        phone.setForeground(false)
        waitForFocus("Show the code again")
        compose.onNodeWithText("The phone left. Try again from the phone.").assertIsDisplayed()
        ok()
        waitForFocus("Use remote instead")
        // The old one doesn't come back
        compose.pressBack()
        waitForFocus("Set up with phone")

        pair()
        runBlocking { phone.send(SetupStart(SetupOffer(emptySet(), 10, emptyList(), emptyList(), emptyList(), null, ++offers))) }
        waitForFocus("Your data")
        phone.setForeground(false)
        waitForFocus("Show the code again")
        // "Go on without it"
        compose.press(Key.DirectionRight)
        ok()
        waitForSources()
        ok()
        waitForHome()
    }

    @Test
    fun set_up_again_later() {
        server.start("127.0.0.1")
        show()
        pair()
        sendSetup("a")
        waitForFocus("a")
        assertEquals(listOf(TvHome, Screen.RecentScreen, SetupStepsKey), actions.backStack.toList())
        compose.pressBack()
        waitForFocus("Hoshi 0")

        // The way back while it needs somebody
        compose.runOnIdle { actions.extensionList() }
        waitForFocus("Hoshi")
        compose.press(Key.DirectionUp, times = 2)
        waitForFocus("Continue setup")
        ok()
        waitForFocus("a")
        answer(DownloadAndInstallStatus.Installed)
        waitForFocus("Done")
        compose.passTime(500)
        ok()
        waitForFocus("Hoshi")
        compose.onNodeWithText("Continue setup").assertDoesNotExist()

        // Another one, over any page
        sendSetup("b")
        waitForFocus("b")
    }

    @Test
    fun watching_counts_the_time() {
        continuing.value = listOf(watching("0"))
        showHome("0")
        ok()
        waitFor(isFocused() and hasContentDescription("Pause"))
        compose.mainClock.advanceTimeBy(5_000)
        assertEquals(emptyList<Long>(), secondsWatched.toList())
        // The first one can close the controls
        repeat(2) { if (actions.backStack.last() is VideoScreen) compose.pressBack() }
        waitForFocus("0")
        compose.runUntil { secondsWatched.sum() >= 5 }
    }

    @Test
    fun a_setup_never_covers_a_video() {
        continuing.value = listOf(watching("0"))
        server.start("127.0.0.1")
        showHome("0")
        pair()
        ok()
        waitFor(isFocused() and hasContentDescription("Pause"))

        // It ends well meanwhile, so nobody has to see it
        sendSetup("a")
        answer(DownloadAndInstallStatus.Installed)
        compose.runUntil { setupReceiver().state.value?.isOver == true }
        assertTrue(actions.backStack.last() is VideoScreen)
        compose.pressBack()
        compose.pressBack()
        waitForFocus("0")
        assertEquals(listOf(TvHome), actions.backStack.toList())

        ok()
        waitFor(isFocused() and hasContentDescription("Pause"))
        sendSetup("b")
        compose.runUntil { setupReceiver().state.value?.steps?.any { it.status == SetupStatus.NeedsYou } == true }
        assertTrue(actions.backStack.last() is VideoScreen)
        compose.pressBack()
        compose.pressBack()
        waitForFocus("b")
    }

    @Test
    fun a_setup_never_covers_an_episode_that_loads() {
        val gate = CountDownLatch(1)
        hoshi.gate = gate
        continuing.value = listOf(watching("0"))
        server.start("127.0.0.1")
        showHome("0")
        pair()
        ok()
        waitForFocus("Cancel")
        sendSetup("a")
        compose.runUntil { setupReceiver().state.value?.steps?.any { it.status == SetupStatus.NeedsYou } == true }
        compose.waitForIdle()
        assertEquals(listOf(TvHome), actions.backStack.toList())

        gate.countDown()
        waitFor(isFocused() and hasContentDescription("Pause"))
        assertTrue(actions.backStack.last() is VideoScreen)
        assertFalse(SetupStepsKey in actions.backStack)
        compose.pressBack()
        compose.pressBack()
        waitForFocus("a")
    }

    @Test
    fun a_setup_never_covers_what_is_typed() {
        server.start("127.0.0.1")
        actions.homeScreenNavigate(Screen.ExtensionListScreen)
        showHome("Hoshi")
        pair()
        compose.press(Key.DirectionUp)
        compose.press(Key.DirectionRight, times = 3)
        waitForFocus("Repos")
        ok()
        waitForFocus("Add a repo link")
        ok()
        compose.runUntil { compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasSetTextAction()).performTextInput("https://repo.example/in")
        sendSetup("a")
        compose.runUntil { setupReceiver().state.value?.steps?.any { it.status == SetupStatus.NeedsYou } == true }
        compose.waitForIdle()
        assertFalse(SetupStepsKey in actions.backStack)
        compose.onNode(hasSetTextAction()).assert(hasText("https://repo.example/in"))
        compose.pressBack()
        waitForFocus("a")
    }

    @Test
    fun a_setup_over_the_code_of_a_title() {
        server.start("127.0.0.1")
        showHome("Hoshi 0")
        pair()
        compose.press(Key.DirectionRight)
        compose.hold(Key.DirectionCenter)
        compose.press(Key.DirectionDown, times = 3)
        waitForFocus("Open on phone")
        ok()
        waitForFocus("Done")
        sendSetup("a")
        waitForFocus("a")
        compose.pressBack()
        waitForFocus("Hoshi 1")
        compose.onNodeWithText("Open on phone").assertDoesNotExist()
    }

    @Test
    fun continue_setup_goes_once_everything_is_there() {
        server.start("127.0.0.1")
        actions.homeScreenNavigate(Screen.ExtensionListScreen)
        showHome("Hoshi")
        pair()
        sendSetup("a")
        waitForFocus("a")
        answer(DownloadAndInstallStatus.Cancelled)
        waitForFocus("Done")
        compose.passTime(500)
        compose.press(Key.DirectionDown, times = 2)
        waitForFocus("a")
        ok()
        answer(DownloadAndInstallStatus.Installed)
        waitFor(hasText("Everything from your phone is here."))
        compose.pressBack()
        waitForFocus("Hoshi")
        compose.onNodeWithText("Continue setup").assertDoesNotExist()
    }

    // endregion

    // region The question about a computer

    /** Runs [block] with the first second of the question over. Its channel is the computer's. */
    private fun whileAComputerAsks(block: (OpenResult.Open) -> Unit) {
        server.mayAsk = { true }
        server.start("127.0.0.1")
        val client = HttpClient(CIO) { install(WebSockets) }
        try {
            val computer = phoneScope.async {
                val session = client.webSocketSession(host = "127.0.0.1", port = server.port!!, path = LINK_PATH)
                val opened = openAsPhone(LinkServerTest.KtorTransport(session), "mac", LinkMode.Match, null) as OpenResult.Open
                opened.also { it.channel.send(MatchRequest("MacBook")) }
            }
            waitForFocus("Don't link")
            compose.passTime(1_000)
            block(computer.getCompleted())
        } finally {
            client.close()
        }
    }

    private fun awaitNoQuestion() = compose.runUntil {
        server.question.value == null && compose.onAllNodes(hasText("Link this computer?")).fetchSemanticsNodes().isEmpty()
    }

    // The open menu holds on to its focus, and everything else has to wait for it
    @Test
    fun a_computer_asks_over_the_open_menu() {
        showHome("Hoshi 0")
        compose.press(Key.DirectionLeft)
        compose.press(Key.DirectionDown)
        waitForFocus("Search")
        whileAComputerAsks { opened ->
            compose.onNodeWithText(opened.match!!.number).assertIsDisplayed()
            compose.onNodeWithText("“MacBook”").assertIsDisplayed()
            compose.press(Key.DirectionRight)
            waitForFocus("Link")
            ok()
            waitFor(hasText("Now confirm on the computer."))
            runBlocking { opened.channel.send(MatchConfirmed) }
            compose.runUntil { server.connected.value == setOf("mac") }
            awaitNoQuestion()
            waitForFocus("Search")
            assertEquals(listOf(TvHome), actions.backStack.toList())
        }
    }

    // The source of a download can answer at any time
    @Test
    fun the_choice_of_a_server_waits_under_the_question() {
        hoshi.qualities = listOf("1080p", "720p")
        showHome("Hoshi 0")
        whileAComputerAsks {
            val show = runBlocking { hoshi.itemInfo(hoshi.recent(1).first()) }
            phoneScope.launch { anime.episodeLoader.load(EpisodeAction.Download, show.chapters.first(), show, onResolved = {}) }
            compose.runUntil { anime.episodeLoader.state?.step is EpisodeLoadStep.ChooseSource }
            waitFor(hasText("1080p"))
            compose.passTime(1_000)
            waitForFocus("Don't link")
            compose.press(Key.DirectionDown)
            waitForFocus("Don't link")
            compose.press(Key.DirectionRight)
            waitForFocus("Link")

            compose.pressBack()
            awaitNoQuestion()
            assertTrue(anime.episodeLoader.state?.step is EpisodeLoadStep.ChooseSource)
            waitForFocus("1080p")
            compose.pressBack()
            waitForFocus("Hoshi 0")
            compose.runUntil { anime.episodeLoader.state == null }
        }
    }

    @Test
    fun a_page_that_opens_under_the_question_gets_its_focus_afterwards() {
        showHome("Hoshi 0")
        whileAComputerAsks {
            compose.runOnUiThread { actions.navigate(LinkedPhonesKey) }
            waitFor(hasText("Link a phone"))
            compose.passTime(1_000)
            waitForFocus("Don't link")
            ok()
            awaitNoQuestion()
            waitForFocus("Link a phone")
            assertEquals(listOf(TvHome, LinkedPhonesKey), actions.backStack.toList())
            compose.pressBack()
            waitForFocus("Hoshi 0")
        }
    }

    // endregion

    @OptIn(KoinExperimentalAPI::class)
    @Test
    fun screens_get_what_shared_code_reads() {
        var checked = false
        val screen = module {
            navigation<TvHome> {
                assertSame(actions, LocalNavActions.current)
                assertSame(actions, LocalNav3Actions.current)
                assertSame(settings, LocalSettingsHandling.current)
                assertSame(currentSource, LocalCurrentSource.current)
                assertEquals(0.dp, LocalNavHostPadding.current.calculateBottomPadding())
                assertEquals(WindowWidthSizeClass.Expanded, LocalWindowSizeClass.current.widthSizeClass)
                checked = true
            }
        }
        val koin = koinApplication { modules(surroundings, screen) }
        compose.setContent { KoinIsolatedContext(koin) { TvRoot() } }

        compose.runOnIdle { assertEquals(true, checked) }
    }
}
