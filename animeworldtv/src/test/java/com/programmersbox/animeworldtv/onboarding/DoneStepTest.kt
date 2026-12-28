package com.programmersbox.animeworldtv.onboarding

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.datastore.core.DataStore
import com.programmersbox.anime.shared.link.LinkExtension
import com.programmersbox.anime.shared.link.SetupKind
import com.programmersbox.anime.shared.link.SetupStatus
import com.programmersbox.anime.shared.link.SetupStep
import com.programmersbox.anime.shared.subtitles.InMemorySubtitleSettingsRepository
import com.programmersbox.anime.shared.subtitles.SubtitleSettingsRepository
import com.programmersbox.anime.shared.videoplayer.PlayerStyle
import com.programmersbox.anime.shared.videoplayer.videoPlayerStyle
import com.programmersbox.animeworldtv.account.OFFLINE
import com.programmersbox.animeworldtv.account.TestCredentials
import com.programmersbox.animeworldtv.account.TestSync
import com.programmersbox.animeworldtv.account.startSupabase
import com.programmersbox.animeworldtv.data.BackupParts
import com.programmersbox.animeworldtv.data.TestBackups
import com.programmersbox.animeworldtv.extensions.ExtensionInstalls
import com.programmersbox.animeworldtv.extensions.FakeSource
import com.programmersbox.animeworldtv.extensions.ReposViewModel
import com.programmersbox.animeworldtv.extensions.UntrustedSource
import com.programmersbox.animeworldtv.extensions.remote
import com.programmersbox.animeworldtv.home.TvHome
import com.programmersbox.animeworldtv.isCutOff
import com.programmersbox.animeworldtv.library.TestWork
import com.programmersbox.animeworldtv.passTime
import com.programmersbox.animeworldtv.player.TestPreferences
import com.programmersbox.animeworldtv.press
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.animeworldtv.runUntil
import com.programmersbox.animeworldtv.setup.ExtensionInstaller
import com.programmersbox.animeworldtv.setup.ExtensionSetup
import com.programmersbox.animeworldtv.setup.SetupState
import com.programmersbox.animeworldtv.setup.SyncProblem
import com.programmersbox.animeworldtv.setup.WelcomeKey
import com.programmersbox.animeworldtv.textsOf
import com.programmersbox.animeworldtv.ui.TvAppearance
import com.programmersbox.animeworldtv.ui.TvCardSize
import com.programmersbox.animeworldtv.ui.TvColors
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.TvTheme
import com.programmersbox.animeworldtv.ui.TvThemeColor
import com.programmersbox.animeworldtv.ui.allowChannel
import com.programmersbox.animeworldtv.ui.allowNotifications
import com.programmersbox.animeworldtv.ui.askedForNotifications
import com.programmersbox.animeworldtv.ui.tvCardSize
import com.programmersbox.animeworldtv.ui.tvThemeColor
import com.programmersbox.animeworldtv.ui.whileAway
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.Settings
import com.programmersbox.datastore.SettingsSerializer
import com.programmersbox.datastore.otakuDataStore
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpRemoteSources
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.DateTimeFormatHandler
import com.programmersbox.kmpuiviews.domain.updatecheck.UpdateCheckReport
import com.programmersbox.kmpuiviews.domain.updatecheck.UpdateCheckReportStore
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.presentation.onboarding.motion.LocalReducedMotionOverride
import com.programmersbox.kmpuiviews.presentation.settings.notifications.NotificationSettingsViewModel
import com.programmersbox.kmpuiviews.utils.DownloadAndInstallStatus
import com.programmersbox.kmpuiviews.utils.LocalNav3Actions
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.kmpuiviews.utils.NotificationChannels
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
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
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

private const val START = "Start watching"
private const val LOOK = "Make it yours"
private const val SOURCES = "Plug in sources"
private const val PLAYER = "Set up the player"
private const val DATA = "Bring your data"
private const val UPDATES = "Never miss an episode"
private const val WARNING = "Something is missing"

/** The last page with the real steps that it sums up. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class DoneStepTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val restoration = StateRestorationTester(compose)
    private val navigation = Navigation3Actions(TvHome)
    private val setups = MutableStateFlow<SetupState?>(null)
    private val sources = SourceRepository()
    private val stored = MutableStateFlow(SettingsSerializer().defaultValue)
    private val settings = NewSettingsHandling(
        object : DataStore<Settings> {
            override val data = stored
            override suspend fun updateData(transform: suspend (Settings) -> Settings) = transform(stored.value).also { stored.value = it }
        }
    )
    private val reports = object : UpdateCheckReportStore {
        override val report = MutableStateFlow<UpdateCheckReport?>(null)
        override suspend fun current() = report.value
        override suspend fun save(report: UpdateCheckReport) = error("unused")
    }
    private val installer = object : ExtensionInstaller {
        override suspend fun refresh() = Unit
        override val catalogs = emptyFlow<Nothing>()
        override suspend fun installed() = emptySet<String>()
        override fun canInstallApks() = true
        override suspend fun awaitFront() = true
        override fun install(remote: KmpRemoteSources) = flow<DownloadAndInstallStatus> { awaitCancellation() }
    }
    private val extensions = ExtensionSetup(installer)
    private val installs = ExtensionInstalls(installer)
    private val sync by lazy { TestSync(TestCredentials(), isOnline = true) }
    private val backups by lazy { TestBackups() }
    private lateinit var onboarding: TvOnboarding

    @Before
    fun newTv() {
        otakuDataStore = TestPreferences()
        startSupabase()
        navigation.navBackStack.replaceStack(listOf(WelcomeKey))
        sources.setSources(emptyList())
    }

    @After
    fun tearDown() = try {
        sync.close()
    } finally {
        backups.close()
    }

    private fun install(name: String, source: KmpApiService = FakeSource(name)) =
        sources.addSource(KmpSourceInformation(source, name, null, "package.$name"))

    private fun newOnboarding() = TvOnboarding(navigation, DataStoreHandling(), setups, extensions, installs, sources)

    /** @param toTheEnd whether to press Next until the last page */
    private fun show(
        withPhone: Boolean = false,
        fontScale: Float = 1f,
        cards: TvCardSize = TvCardSize.Normal,
        isReduced: Boolean = true,
        toTheEnd: Boolean = true,
        saved: Bundle? = null,
    ) {
        onboarding = newOnboarding()
        onboarding.restoreFrom(saved)
        if (onboarding.goOn()) navigation.navBackStack.replaceStack(listOf(WelcomeKey, OnboardingKey)) else onboarding.start(withPhone)
        if (toTheEnd) while (onboarding.step.value != OnboardingStep.Tips) onboarding.next()
        val appearance = TvAppearance(settings)
        compose.runUntil { appearance.isKnown }
        val koin = koinApplication {
            modules(module {
                single { onboarding }
                single { settings }
                single { DataStoreHandling() }
                single { appearance }
                single { sources }
                single { installs }
                single { extensions }
                single { sync.signIn }
                single { sync.work }
                single { sync.engine }
                single { sync.manager }
                single { backups.work }
                single<SubtitleSettingsRepository> { InMemorySubtitleSettingsRepository() }
                single<InAppNotifier> { DefaultInAppNotifier() }
                viewModel { ReposViewModel(settings) { emptyList() } }
                viewModel { NotificationSettingsViewModel(DataStoreHandling(), settings, DateTimeFormatHandler(compose.activity), TestWork(), reports) }
            })
        }
        restoration.setContent {
            KoinIsolatedContext(koin) {
                CompositionLocalProvider(
                    LocalNav3Actions provides navigation,
                    LocalNavActions provides navigation,
                    LocalReducedMotionOverride provides isReduced,
                    LocalDensity provides Density(LocalDensity.current.density, fontScale),
                ) {
                    TvTheme(TvColors, cards) {
                        Box(Modifier.focusGroup()) { if (OnboardingKey in navigation.backStack) OnboardingScreen(onboarding) }
                    }
                }
            }
        }
        compose.waitForIdle()
        settle()
        if (toTheEnd) {
            ok()
            assertStep(OnboardingStep.Done)
            if (isReduced) settle()
        }
    }

    /** Until the next press counts. */
    private fun settle() = compose.passTime(500)
    private fun ok() = compose.press(Key.DirectionCenter)
    /** So quickly that the page can't change in between. */
    private fun pressTwice() = compose.onNode(isRoot()).performKeyInput {
        repeat(2) {
            keyDown(Key.DirectionCenter)
            keyUp(Key.DirectionCenter)
        }
    }

    private fun row(text: String) = compose.onNode(hasText(text) and hasClickAction())
    private fun count(matcher: SemanticsMatcher) = compose.onAllNodes(matcher).fetchSemanticsNodes().size
    private fun waitForLine(title: String, text: String) = compose.runUntil { count(hasText(title) and hasText(text) and hasClickAction()) == 1 }
    private fun waitForFocus(text: String) = compose.runUntil { count(isFocused() and hasText(text)) == 1 }
    private fun isMissing(title: String) = count(hasText(title) and hasContentDescription(WARNING) and hasClickAction()) == 1
    private fun assertStep(step: OnboardingStep) {
        compose.waitForIdle()
        assertEquals(step, onboarding.step.value)
    }

    private fun goTo(title: String) {
        if (count(isFocused() and hasText(START)) == 1) compose.press(Key.DirectionUp)
        compose.press(Key.DirectionUp, times = 5)
        repeat(5) { if (count(isFocused() and hasText(title)) == 0) compose.press(Key.DirectionDown) }
        row(title).assertIsFocused()
    }

    private fun setCheck(isOn: Boolean) = runBlocking { settings.mediaCheckerSettings.run { set(get().copy(shouldRun = isOn)) } }

    @Test
    fun a_line_for_each_step() {
        install("Hoshi")
        setups.value = SetupState("pixel", 1, listOf(SetupStep(SetupKind.Backup, SetupStatus.Done)), emptyList(), isOver = true)
        show(withPhone = true)
        compose.onNodeWithText("You're all set").assertIsDisplayed()
        // Both were left out of the way
        waitForLine(SOURCES, "1 installed")
        waitForLine(DATA, "From your phone")
        waitForLine(LOOK, "Crimson, normal cards")
        waitForLine(PLAYER, "Classic")
        waitForLine(UPDATES, "Every hour")
        row("Three things to try").assertDoesNotExist()
        assertEquals(0, count(hasContentDescription(WARNING)))
        assertEquals(0, count(hasText("Skip setup")))

        // What is set now, and not what it was when the page opened
        runBlocking {
            tvThemeColor.set(TvThemeColor.Green)
            tvCardSize.set(TvCardSize.Small)
            videoPlayerStyle.set(PlayerStyle.Theater)
        }
        install("Kitsune")
        setCheck(false)
        waitForLine(LOOK, "Green, small cards")
        waitForLine(PLAYER, "Cinematic")
        waitForLine(SOURCES, "2 installed")
        waitForLine(UPDATES, "Off")
    }

    @Test
    fun the_line_about_data() {
        show()
        waitForLine(DATA, "Only on this TV")
        backups.write("a.zip", "favorites.json" to """[{"title":"T","description":"","url":"u","imageUrl":"","source":"s"}]""")
        backups.work.restore(File(backups.folder(), "a.zip").path, setOf("favorites.json"))
        waitForLine(DATA, "Restored: Favorites")
        sync.work.signIn("https://project.example", "key", "me@example.com", "right")
        waitForLine(DATA, "Syncs with me@example.com")
        waitForLine(DATA, "Restored: Favorites")
        sync.loseNetwork()
        waitForLine(DATA, "Syncs with me@example.com. $OFFLINE")
        assertFalse(isMissing(DATA))
    }

    @Test
    fun the_line_about_data_that_did_not_come() {
        show()
        sync.work.signIn("https://project.example", "key", "me@example.com", "wrong")
        compose.runUntil { sync.work.state.value.last != null }
        sync.hasNoSession()
        waitForLine(DATA, "The sign in didn't work. ${SyncProblem.WrongPassword.text}")
        backups.write("a.zip", "favorites.json" to """[{"title":"T","description":"","url":"u","imageUrl":"","source":"s"}]""")
        backups.work.restore(File(backups.folder(), "a.zip").path, setOf("favorites.json"))
        waitForLine(DATA, "Restored: Favorites")
        waitForLine(DATA, "The sign in didn't work. ${SyncProblem.WrongPassword.text}")
        backups.work.restore("gone.zip", setOf("favorites.json"))
        // What came in before is still here
        waitForLine(DATA, "This backup isn't there any more\nRestored: Favorites")
        waitForLine(DATA, "The sign in didn't work. ${SyncProblem.WrongPassword.text}")
    }

    @Test
    fun the_phones_answer_goes_with_a_sign_in_here() {
        setups.value = SetupState(
            "pixel", 1, listOf(SetupStep(SetupKind.Sync, SetupStatus.Failed, "The phone's problem")), emptyList(), isOver = true,
        )
        show(withPhone = true)
        waitForLine(DATA, "From your phone: The phone's problem")
        sync.work.signIn("https://project.example", "key", "me@example.com", "right")
        waitForLine(DATA, "Syncs with me@example.com")
        sync.work.signOut()
        waitForLine(DATA, "Only on this TV")
        assertEquals(0, count(hasText("From your phone", substring = true)))
    }

    @Test
    fun extensions_that_are_still_to_come() {
        fun setup(isOver: Boolean) = SetupState(
            "pixel", 1, listOf(SetupStep(SetupKind.Extensions, SetupStatus.Waiting)),
            listOf("a", "b").map { LinkExtension("package.$it", it) }, isOver = isOver,
        )
        setups.value = setup(isOver = false)
        show(withPhone = true)
        waitForLine(SOURCES, "2 to come from your phone")
        assertFalse(isMissing(SOURCES))
        // Without them
        setups.value = setup(isOver = true)
        waitForLine(SOURCES, "None yet. Without one there is nothing to watch.")
        assertTrue(isMissing(SOURCES))
    }

    @Test
    fun the_notifications_of_new_episodes_are_off() {
        compose.allowNotifications(true)
        show()
        waitForLine(UPDATES, "Every hour")
        compose.whileAway { compose.allowChannel(NotificationChannels.Otaku, false) }
        waitForLine(UPDATES, "Every hour. Notifications are off.")
        assertTrue(isMissing(UPDATES))
    }

    @Test
    fun what_is_missing() {
        compose.allowNotifications(false)
        show()
        waitForLine(SOURCES, "None yet. Without one there is nothing to watch.")
        assertTrue(isMissing(SOURCES))
        waitForLine(UPDATES, "Every hour. Notifications are off.")
        assertTrue(isMissing(UPDATES))
        assertFalse(isMissing(LOOK) || isMissing(PLAYER) || isMissing(DATA))

        setCheck(false)
        waitForLine(UPDATES, "Off")
        assertFalse(isMissing(UPDATES))
        setCheck(true)
        waitForLine(UPDATES, "Every hour. Notifications are off.")
        compose.whileAway { compose.allowNotifications(true) }
        waitForLine(UPDATES, "Every hour")
        assertFalse(isMissing(UPDATES))
    }

    @Test
    fun only_an_extension_that_runs_is_a_source() {
        show()
        install("Old", UntrustedSource("old", "old", canTrust = false))
        waitForLine(SOURCES, "1 can't run on this TV")
        assertTrue(isMissing(SOURCES))
        install("New", UntrustedSource("new", "unknown", canTrust = true))
        waitForLine(SOURCES, "1 waits for your OK, 1 can't run on this TV")
        assertTrue(isMissing(SOURCES))
        installs.start(listOf(remote("coming")))
        waitForLine(SOURCES, "Installing 1, 1 waits for your OK, 1 can't run on this TV")
        // It comes by itself
        assertFalse(isMissing(SOURCES))
        install("Hoshi")
        waitForLine(SOURCES, "1 installed, installing 1, 1 waits for your OK, 1 can't run on this TV")
        assertFalse(isMissing(SOURCES))
    }

    @Test
    fun ok_goes_back_to_a_step() {
        // Two of them weren't on the way
        install("Hoshi")
        setups.value = SetupState("pixel", 1, listOf(SetupStep(SetupKind.Backup, SetupStatus.Done)), emptyList(), isOver = true)
        show(withPhone = true)
        val titles = listOf(LOOK, SOURCES, PLAYER, DATA, UPDATES)
        titles.forEachIndexed { index, title ->
            goTo(title)
            pressTwice()
            assertStep(OnboardingStep.entries[index])
            compose.onNodeWithText(title).assertIsDisplayed()
            row("Done").assertIsFocused()
            row("Next").assertDoesNotExist()
            row("Skip setup").assertDoesNotExist()
            assertEquals(0, count(hasContentDescription("Step ", substring = true)))
            settle()
            if (index % 2 == 0) pressTwice() else {
                // From a row, and Back doesn't go to the buttons first
                compose.press(Key.DirectionRight)
                compose.runUntil { count(isFocused() and hasText("Done")) == 0 }
                compose.pressBack()
            }
            assertStep(OnboardingStep.Done)
            waitForFocus(title)
            row(START).assertExists()
            settle()
        }
        // They aren't on the way because of that
        compose.pressBack()
        assertStep(OnboardingStep.Tips)
        compose.onNode(hasContentDescription("Step 4 of 4")).assertExists()
        row("Next").assertIsFocused()
        settle()
        repeat(2) {
            compose.pressBack()
            settle()
        }
        assertStep(OnboardingStep.Player)
        compose.pressBack()
        assertStep(OnboardingStep.Look)
    }

    @Test
    fun a_changed_step_shows_in_its_line() {
        compose.allowNotifications(false)
        show()
        goTo(UPDATES)
        ok()
        settle()
        // Next would ask here
        ok()
        assertStep(OnboardingStep.Done)
        assertNull(compose.askedForNotifications())
        waitForFocus(UPDATES)
        settle()
        ok()
        settle()
        compose.press(Key.DirectionUp)
        waitForFocus("Check for new episodes")
        ok()
        compose.runUntil { !stored.value.let { runBlocking { settings.mediaCheckerSettings.get() } }.shouldRun }
        compose.press(Key.DirectionLeft)
        waitForFocus("Done")
        ok()
        waitForLine(UPDATES, "Off")
        waitForFocus(UPDATES)
    }

    @Test
    fun a_line_pressed_by_an_air_mouse() {
        show()
        row(PLAYER).performMouseInput { click() }
        assertStep(OnboardingStep.Player)
        row("Done").assertIsFocused()
        settle()
        row("Done").performMouseInput { click() }
        assertStep(OnboardingStep.Done)
        waitForFocus(PLAYER)
    }

    @Test
    fun start_watching() {
        runBlocking { DataStoreHandling().tvSetupStarted.set(true) }
        show()
        row(START).assertIsFocused()
        // It leads to the lines, as there is no other button
        compose.press(Key.DirectionRight)
        waitForFocus(LOOK)
        compose.press(Key.DirectionLeft)
        row(START).assertIsFocused()
        pressTwice()
        compose.runUntil { navigation.backStack.toList() == listOf(TvHome) }
        runBlocking {
            assertTrue(DataStoreHandling().hasGoneThroughOnboarding.get())
            assertFalse(DataStoreHandling().tvSetupStarted.get())
        }
        compose.waitForIdle()
        assertEquals(listOf(TvHome), navigation.backStack.toList())
    }

    private fun isConfettiThere() = count(hasStateDescription("particles=90")) == 1

    @Test
    fun confetti_only_with_motion() {
        show(isReduced = true)
        // Not even as something that never moves
        val hasParticles = SemanticsMatcher("has particles") {
            it.config.getOrNull(SemanticsProperties.StateDescription).orEmpty().startsWith("particles=")
        }
        assertEquals(0, count(hasParticles))
    }

    @Test
    fun confetti_takes_neither_focus_nor_clicks() {
        show(isReduced = false, toTheEnd = false)
        while (onboarding.step.value != OnboardingStep.Tips) onboarding.next()
        compose.passTime(1_000)
        compose.mainClock.autoAdvance = false
        compose.onNode(isRoot()).performKeyInput {
            keyDown(Key.DirectionCenter)
            keyUp(Key.DirectionCenter)
        }
        compose.passTime(500)
        assertEquals(OnboardingStep.Done, onboarding.step.value)
        assertTrue(isConfettiThere())
        row(START).assertIsFocused()
        // In the middle of it
        val line = row(PLAYER).fetchSemanticsNode().boundsInRoot.center
        compose.onNode(isRoot()).performMouseInput { click(line) }
        compose.passTime(500)
        assertEquals(OnboardingStep.Player, onboarding.step.value)

        // Once is enough. The clock stays stopped, or the confetti would be over before anybody can look.
        fun assertBack() {
            compose.passTime(500)
            assertEquals(OnboardingStep.Done, onboarding.step.value)
            row(START).assertExists()
            assertFalse(isConfettiThere())
        }
        ok()
        assertBack()
        compose.pressBack()
        compose.passTime(500)
        assertEquals(OnboardingStep.Tips, onboarding.step.value)
        ok()
        assertBack()
    }

    @Test
    fun a_new_activity_while_a_step_is_changed() {
        show()
        goTo(PLAYER)
        ok()
        settle()
        restoration.emulateSavedInstanceStateRestore()
        assertStep(OnboardingStep.Player)
        waitForFocus("Done")
        settle()
        ok()
        assertStep(OnboardingStep.Done)
        waitForFocus(PLAYER)
        restoration.emulateSavedInstanceStateRestore()
        assertStep(OnboardingStep.Done)
        waitForFocus(PLAYER)
    }

    @Test
    fun a_new_process_while_a_step_is_changed() {
        val before = newOnboarding()
        before.start(withPhone = false)
        repeat(OnboardingStep.entries.size - 1) { before.next() }
        assertEquals(OnboardingStep.Done, before.step.value)
        assertTrue(before.celebrate())
        assertTrue(before.change(OnboardingStep.Player))
        val state = Bundle().also(before::saveTo)
        show(toTheEnd = false, saved = state)
        assertStep(OnboardingStep.Player)
        waitForFocus("Done")
        // It was there before
        assertFalse(onboarding.celebrate())
        ok()
        assertStep(OnboardingStep.Done)
        settle()
        compose.pressBack()
        assertStep(OnboardingStep.Tips)
    }

    @Test
    fun large_text_and_large_cards() {
        compose.allowNotifications(false)
        // The longest that the lines can say
        listOf("Kitsune", "Neko").forEach { install(it, UntrustedSource(it, "unknown", canTrust = true)) }
        install("Old", UntrustedSource("old", "old", canTrust = false))
        show(fontScale = 1.3f, cards = TvCardSize.Large)
        sync.work.signIn("https://project.example", "key", "me@example.com", "wrong")
        compose.runUntil { sync.work.state.value.last != null }
        sync.hasNoSession()
        waitForLine(DATA, "The sign in didn't work. ${SyncProblem.WrongPassword.text}")
        val (path, missing) = backups.writeBroken()
        backups.work.restore(path, BackupParts.keys)
        waitForLine(DATA, "$missing\nRestored: Favorites")
        val start = row(START).getBoundsInRoot()
        val text = compose.onNodeWithText("Here is what is set now", substring = true).getBoundsInRoot()
        assertTrue("$text $start", text.bottom <= start.top && start.bottom <= 542.dp - TvSizes.SafeY)
        compose.press(Key.DirectionUp)
        for (title in listOf(LOOK, SOURCES, PLAYER, DATA, UPDATES)) {
            val bounds = row(title).assertIsFocused().getBoundsInRoot()
            assertTrue("$title $bounds", bounds.top >= 0.dp && bounds.bottom <= 542.dp - TvSizes.SafeY)
            compose.textsOf(title).forEach { assertFalse(it, compose.isCutOff(it)) }
            compose.press(Key.DirectionDown)
        }
    }

    @Test
    fun another_run_begins_anew() {
        show()
        goTo(PLAYER)
        ok()
        assertTrue(onboarding.isChanging.value)
        compose.runOnUiThread { onboarding.start(withPhone = false) }
        assertStep(OnboardingStep.Look)
        settle()
        row("Next").assertIsFocused()
        ok()
        assertStep(OnboardingStep.Sources)
        assertTrue(onboarding.celebrate())
        assertFalse(onboarding.celebrate())
    }
}
