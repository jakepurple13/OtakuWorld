package com.programmersbox.animeworldtv.onboarding

import android.app.Application
import android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES
import androidx.activity.ComponentActivity
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.datastore.core.DataStore
import androidx.lifecycle.Lifecycle
import com.programmersbox.anime.shared.link.LinkExtension
import com.programmersbox.anime.shared.link.SetupKind
import com.programmersbox.anime.shared.link.SetupStatus
import com.programmersbox.anime.shared.link.SetupStep
import com.programmersbox.animeworldtv.extensions.ExtensionInstalls
import com.programmersbox.animeworldtv.extensions.FakeSource
import com.programmersbox.animeworldtv.extensions.ReposViewModel
import com.programmersbox.animeworldtv.extensions.UntrustedSource
import com.programmersbox.animeworldtv.extensions.remote
import com.programmersbox.animeworldtv.extensions.remoteItem
import com.programmersbox.animeworldtv.home.TvHome
import com.programmersbox.animeworldtv.isCutOff
import com.programmersbox.animeworldtv.passTime
import com.programmersbox.animeworldtv.player.TestPreferences
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.animeworldtv.runUntil
import com.programmersbox.animeworldtv.setup.ExtensionInstaller
import com.programmersbox.animeworldtv.setup.ExtensionSetup
import com.programmersbox.animeworldtv.setup.SetupState
import com.programmersbox.animeworldtv.setup.WelcomeKey
import com.programmersbox.animeworldtv.textsOf
import com.programmersbox.animeworldtv.ui.TvCardSize
import com.programmersbox.animeworldtv.ui.TvColors
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.TvTheme
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.Settings
import com.programmersbox.datastore.otakuDataStore
import com.programmersbox.kmpextensionloader.ANIYOMI_BRIDGE
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpExternalCustomApiServicesCatalog
import com.programmersbox.kmpmodels.KmpRemoteSources
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.presentation.onboarding.motion.LocalReducedMotionOverride
import com.programmersbox.kmpuiviews.presentation.settings.extensions.CatalogUi
import com.programmersbox.kmpuiviews.utils.DownloadAndInstallStatus
import com.programmersbox.kmpuiviews.utils.LocalNav3Actions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val ALLOW = "Allow installs"
private const val REPO = "Add a repo"
private const val PICK = "Pick extensions"

@RunWith(RobolectricTestRunner::class)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class SourcesStepTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val restoration = StateRestorationTester(compose)
    private val navigation = Navigation3Actions(TvHome)
    private val sources = SourceRepository()
    private val setups = MutableStateFlow<SetupState?>(null)
    private val stored = MutableStateFlow(Settings())
    private val settings = NewSettingsHandling(
        object : DataStore<Settings> {
            override val data = stored
            override suspend fun updateData(transform: suspend (Settings) -> Settings) = transform(stored.value).also { stored.value = it }
        }
    )

    /** Reads every link of repo.example. */
    private val catalog = object : KmpExternalCustomApiServicesCatalog {
        override val name = "Aniyomi"
        override val hasRemoteSources = true
        override suspend fun initialize() = Unit
        override fun getSources() = emptyList<KmpSourceInformation>()
        override suspend fun getRemoteSources(customUrls: List<String>) =
            if (customUrls.any { "repo.example" in it }) listOf(remote("a"), remote("b")) else emptyList()
    }
    private var offered = emptyMap<String, CatalogUi>()
    private val installer = object : ExtensionInstaller {
        override suspend fun refresh() = Unit
        override val catalogs = flow { emit(offered) }
        override suspend fun installed() = emptySet<String>()
        override fun canInstallApks() = false
        override suspend fun awaitFront() = true
        override fun install(remote: KmpRemoteSources) = flow<DownloadAndInstallStatus> { awaitCancellation() }
    }
    private val extensions = ExtensionSetup(installer)
    private val installs = ExtensionInstalls(installer)
    private lateinit var onboarding: TvOnboarding

    @Before
    fun newTv() {
        otakuDataStore = TestPreferences()
        navigation.navBackStack.replaceStack(listOf(WelcomeKey))
        sources.setSources(emptyList())
        allow(false)
    }

    private fun allow(isAllowed: Boolean) = shadowOf(compose.activity.packageManager).setCanRequestPackageInstalls(isAllowed)

    private fun show(fontScale: Float = 1f, cards: TvCardSize = TvCardSize.Normal) {
        onboarding = TvOnboarding(navigation, DataStoreHandling(), setups, extensions, installs, sources, setOf(OnboardingStep.Sources))
        onboarding.start(withPhone = false)
        val koin = koinApplication {
            modules(
                module {
                    single { onboarding }
                    single { sources }
                    single { installs }
                    single { extensions }
                    single<InAppNotifier> { DefaultInAppNotifier() }
                    viewModel { ReposViewModel(settings) { listOf(catalog) } }
                }
            )
        }
        restoration.setContent {
            KoinIsolatedContext(koin) {
                CompositionLocalProvider(
                    LocalNav3Actions provides navigation,
                    LocalReducedMotionOverride provides true,
                    LocalDensity provides Density(LocalDensity.current.density, fontScale),
                ) {
                    TvTheme(TvColors, cards) { Box(Modifier.focusGroup()) { OnboardingScreen(onboarding, OnboardingSteps) } }
                }
            }
        }
        compose.waitForIdle()
        compose.passTime(500)
    }

    private fun row(text: String) = compose.onNode(hasText(text) and hasClickAction())
    private fun ok() = compose.press(Key.DirectionCenter)
    private fun waitForRow(title: String, text: String) = compose.runUntil {
        compose.onAllNodes(hasText(title) and hasText(text, substring = true) and hasClickAction()).fetchSemanticsNodes().isNotEmpty()
    }

    private fun install(name: String, source: KmpApiService = FakeSource(name), packageName: String = "package.$name") =
        sources.addSource(KmpSourceInformation(source, name, null, packageName))

    /** Android's page covers the app, and the user comes back from it. */
    private fun whileAway(block: () -> Unit) {
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        block()
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitForIdle()
    }

    @Test
    fun says_what_extensions_are() {
        show()
        compose.onNodeWithText("Plug in sources").assertIsDisplayed()
        compose.onNodeWithText(
            "AnimeWorld has no titles of its own. Extensions connect it to sites that do, and you choose which ones to add."
        ).assertIsDisplayed()
        compose.press(Key.DirectionUp)
        listOf(ALLOW, REPO, PICK).forEach {
            row(it).assertIsFocused()
            compose.press(Key.DirectionDown)
        }
        row(PICK).assert(hasText("None yet"))
    }

    @Test
    fun allow_installs() {
        show()
        row(ALLOW).assert(hasText("CloudStream plugins work without it", substring = true))
        compose.press(Key.DirectionUp)
        ok()
        assertEquals(ACTION_MANAGE_UNKNOWN_APP_SOURCES, shadowOf(compose.activity).nextStartedActivity.action)
        whileAway { allow(true) }
        row(ALLOW).assert(hasText("Allowed")).assertIsFocused()
        // Taken back in Android's settings
        whileAway { allow(false) }
        compose.onNodeWithText("Allowed").assertDoesNotExist()
    }

    @Test
    fun allowed_while_the_activity_was_gone() {
        show()
        compose.press(Key.DirectionUp)
        ok()
        allow(true)
        restoration.emulateSavedInstanceStateRestore()
        compose.waitForIdle()
        row(ALLOW).assert(hasText("Allowed")).assertIsFocused()
        assertEquals(OnboardingStep.Sources, onboarding.step.value)
    }

    @Test
    fun a_tv_without_an_install_page() {
        shadowOf(compose.activity.application).checkActivities(true)
        show()
        compose.press(Key.DirectionUp)
        ok()
        compose.onNodeWithText("Allow installs first").assertIsDisplayed()
        compose.onNodeWithText("then come back and go on here.", substring = true).assertIsDisplayed()
        ok()
        row(ALLOW).assertIsFocused()
    }

    @Test
    fun add_a_repo() {
        show()
        compose.press(Key.DirectionUp)
        compose.press(Key.DirectionDown)
        ok()
        compose.onNodeWithText("Add a repo link").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performTextInput("https://repo.example/index.json")
        compose.press(Key.DirectionDown)
        compose.onNode(isFocused()).assert(hasText("Add"))
        ok()
        waitForRow(REPO, "1 repo")
        row(REPO).assertIsFocused()
        assertEquals(listOf("https://repo.example/index.json"), stored.value.customUrls)
    }

    @Test
    fun pick_extensions() {
        install("Hoshi")
        // Its second source
        install("Hoshi 2", packageName = "package.Hoshi")
        install("Old", UntrustedSource("old", "old", canTrust = false))
        install("Aniyomi Bridge", UntrustedSource("bridge", "old", canTrust = false), ANIYOMI_BRIDGE)
        install("Example Anime", packageName = "js.example_anime")
        show()
        row(PICK).assert(hasText("1 installed, 1 can't run on this TV"))
        install("Kitsune", UntrustedSource("kitsune", "unknown", canTrust = true))
        waitForRow(PICK, "1 installed, 1 waits for your OK, 1 can't run on this TV")
        install("Neko", UntrustedSource("neko", "unknown", canTrust = true))
        waitForRow(PICK, "1 installed, 2 wait for your OK, 1 can't run on this TV")
        installs.start(listOf(remote("new")))
        waitForRow(PICK, "Installing 1 more")
        compose.press(Key.DirectionUp)
        compose.press(Key.DirectionDown, times = 2)
        ok()
        assertEquals(listOf(WelcomeKey, OnboardingKey, Screen.ExtensionListScreen), navigation.backStack.toList())
    }

    @Test
    fun an_extension_that_cannot_run_is_not_an_installed_one() {
        install("Old", UntrustedSource("old", "old", canTrust = false))
        show()
        row(PICK).assert(hasText("1 can't run on this TV"))
        compose.onNodeWithText("installed", substring = true).assertDoesNotExist()
    }

    @Test
    fun what_waits_for_the_permission() {
        offered = mapOf("Test" to CatalogUi.Loaded(listOf(remoteItem("a"), remoteItem("b"))))
        val scope = CoroutineScope(Dispatchers.Default)
        try {
            scope.launch { extensions.setUp(listOf("a", "b").map { LinkExtension("package.$it", it) }) }
            compose.runUntil { extensions.needsPermission.value }
            show()
            waitForRow(PICK, "2 wait until you allow installs")
            compose.onNodeWithText("Installing", substring = true).assertDoesNotExist()
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun what_the_phone_could_not_bring() {
        // No repo has them
        runBlocking { extensions.setUp(listOf("a", "b", "c").map { LinkExtension("package.$it", it) }) }
        setups.value = SetupState(
            "pixel", 1, listOf(SetupStep(SetupKind.Extensions, SetupStatus.Failed)), emptyList(), repos = 2,
            failedRepos = listOf("https://repo.example/index.json"), isOver = true,
        )
        show()
        waitForRow(PICK, "3 from your phone aren't here")
        waitForRow(REPO, "1 from your phone couldn't be added")
        listOf("a", "b").forEach(::install)
        waitForRow(PICK, "1 from your phone isn't here")
        // The user typed it here
        stored.value = stored.value.copy(customUrls = listOf("https://repo.example/index.json"))
        waitForRow(REPO, "1 repo")
        compose.onNodeWithText("couldn't be added", substring = true).assertDoesNotExist()
        install("c")
        waitForRow(PICK, "3 installed")
        compose.onNodeWithText("from your phone", substring = true).assertDoesNotExist()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun large_text_and_large_cards() {
        // The longest that the rows can say
        listOf("a", "b", "c").map { LinkExtension("package.$it", it) }.let { runBlocking { extensions.setUp(it) } }
        setups.value = SetupState("pixel", 1, emptyList(), emptyList(), repos = 2, failedRepos = listOf("https://repo.example/index.json"), isOver = true)
        install("Hoshi")
        listOf("Kitsune", "Neko").forEach { install(it, UntrustedSource(it, "unknown", canTrust = true)) }
        install("Old", UntrustedSource("old", "old", canTrust = false))
        installs.start(listOf(remote("new")))
        show(fontScale = 1.3f, TvCardSize.Large)
        waitForRow(PICK, "1 installed, 2 wait for your OK, 1 can't run on this TV")
        waitForRow(PICK, "Installing 1 more. 3 from your phone aren't here")
        waitForRow(REPO, "1 from your phone couldn't be added")
        val next = compose.onNode(hasText("Next") and hasClickAction()).getBoundsInRoot()
        val text = compose.onNodeWithText("AnimeWorld has no titles", substring = true).getBoundsInRoot()
        assertTrue("$text $next", text.bottom <= next.top && next.bottom <= 542.dp - TvSizes.SafeY)
        compose.press(Key.DirectionUp)
        listOf(ALLOW, REPO, PICK).forEach {
            row(it).assertIsFocused()
            assertTrue(row(it).getBoundsInRoot().bottom <= 542.dp - TvSizes.SafeY)
            compose.textsOf(it).forEach { text -> assertFalse(text, compose.isCutOff(text)) }
            compose.press(Key.DirectionDown)
        }
        compose.pressBack()
        assertEquals(listOf(WelcomeKey), navigation.backStack.toList())
    }
}
