package com.programmersbox.animeworldtv.onboarding

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.programmersbox.anime.shared.link.SetupKind
import com.programmersbox.anime.shared.link.SetupStatus
import com.programmersbox.anime.shared.link.SetupStep
import com.programmersbox.anime.shared.videoplayer.PlayerStyle
import com.programmersbox.anime.shared.videoplayer.videoPlayerStyle
import com.programmersbox.animeworldtv.account.AccountKey
import com.programmersbox.animeworldtv.account.AccountScreen
import com.programmersbox.animeworldtv.account.SignInKey
import com.programmersbox.animeworldtv.account.SignInScreen
import com.programmersbox.animeworldtv.account.TestCredentials
import com.programmersbox.animeworldtv.account.TestSync
import com.programmersbox.animeworldtv.account.proxy
import com.programmersbox.animeworldtv.account.startSupabase
import com.programmersbox.animeworldtv.data.BackupParts
import com.programmersbox.animeworldtv.data.BackupWork
import com.programmersbox.animeworldtv.data.RestoreContentsKey
import com.programmersbox.animeworldtv.data.RestoreContentsScreen
import com.programmersbox.animeworldtv.data.RestoreKey
import com.programmersbox.animeworldtv.data.RestoreScreen
import com.programmersbox.animeworldtv.data.TV_SETTINGS_KEY
import com.programmersbox.animeworldtv.data.TestBackups
import com.programmersbox.animeworldtv.extensions.ExtensionInstalls
import com.programmersbox.animeworldtv.home.TvHome
import com.programmersbox.animeworldtv.isCutOff
import com.programmersbox.animeworldtv.link.LinkedPhones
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
import com.programmersbox.animeworldtv.ui.TvCardSize
import com.programmersbox.animeworldtv.ui.TvColors
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.TvTheme
import com.programmersbox.animeworldtv.ui.TvThemeColor
import com.programmersbox.animeworldtv.ui.tvCardSize
import com.programmersbox.animeworldtv.ui.tvThemeColor
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.otakuDataStore
import com.programmersbox.favoritesdatabase.BackupPreferenceDao
import com.programmersbox.favoritesdatabase.BackupPreferenceEntity
import com.programmersbox.kmpmodels.KmpRemoteSources
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.presentation.onboarding.motion.LocalReducedMotionOverride
import com.programmersbox.kmpuiviews.utils.DownloadAndInstallStatus
import com.programmersbox.kmpuiviews.utils.LocalNav3Actions
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import com.programmersbox.supabaseintegration.sync.BackupPreferenceRepository
import com.programmersbox.supabaseintegration.sync.syncprocessor.FavoritesSyncer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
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
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.IOException

private const val SYNC = "Sign in to sync"
private const val RESTORE = "Restore a backup"
private const val EMAIL = "me@example.com"
private const val PROJECT = "https://project.example"

/** The step with the pages that it opens, a real sync without a real project, and real databases. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    application = Application::class,
    sdk = [34],
    qualifiers = "w960dp-h540dp-land-television-notouch",
)
class DataStepTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val navigation = Navigation3Actions(TvHome)
    private val setups = MutableStateFlow<SetupState?>(null)
    private val backups by lazy { TestBackups() }
    private val sync by lazy {
        val preferences = BackupPreferenceRepository(
            proxy<BackupPreferenceDao> { method, args ->
                if (method == "getPreference") BackupPreferenceEntity(args[0] as String, isTableOn) else error(method)
            }
        )
        TestSync(TestCredentials(), listOf(FavoritesSyncer(backups.tv.items, preferences)), isOnline = true)
    }

    /** While set, a restore waits for it, and no sync can send anything. */
    private var restoreGate: CompletableDeferred<Unit>? = null
    private val restoreBegan = CompletableDeferred<Unit>()

    /** What the project was asked while the last restore ran. Null before its end. */
    @Volatile
    private var requestsDuringRestore: List<String>? = null
    private var beforeSync: () -> Unit = {}

    @Volatile
    private var isTableOn = true
    private val restores by lazy {
        BackupWork(
            backups.places, backups.restore, File(backups.cache, "step"),
            withoutSending = { onWait, restore ->
                sync.signIn.withoutSending(onWait) {
                    val before = sync.requests.size
                    restoreBegan.complete(Unit)
                    restoreGate?.await()
                    restore(it)
                    requestsDuringRestore = sync.requests.drop(before)
                }
            },
            onRestored = {
                beforeSync()
                sync.work.syncChanges()
            },
        )
    }
    private val installer = object : ExtensionInstaller {
        override suspend fun refresh() = Unit
        override val catalogs = emptyFlow<Nothing>()
        override suspend fun installed() = emptySet<String>()
        override fun canInstallApks() = true
        override suspend fun awaitFront() = true
        override fun install(remote: KmpRemoteSources) = emptyFlow<DownloadAndInstallStatus>()
    }
    private lateinit var onboarding: TvOnboarding

    @Before
    fun newTv() {
        otakuDataStore = TestPreferences()
        startSupabase()
        navigation.navBackStack.replaceStack(listOf(WelcomeKey))
    }

    @After
    fun tearDown() {
        restoreGate?.complete(Unit)
        try {
            // A restore can wait for the sync, and asks for one at its end
            sync.close()
            compose.runUntil { restores.state.value.running == null }
        } finally {
            backups.close()
        }
    }

    private fun newOnboarding(arrived: Flow<Boolean> = emptyFlow(), isRestoring: Boolean = false) = TvOnboarding(
        navigation, DataStoreHandling(), setups, ExtensionSetup(installer), ExtensionInstalls(installer), SourceRepository(),
        setOf(OnboardingStep.Data, OnboardingStep.Updates), arrived = arrived, isRestoring = { isRestoring },
    )

    /** What Android keeps when it ends the app during a restore from the step. */
    private fun savedDuringARestore() = Bundle().also {
        newOnboarding(isRestoring = true).apply { start(withPhone = false) }.saveTo(it)
    }

    private fun show(fontScale: Float = 1f, cardSize: TvCardSize = TvCardSize.Normal, saved: Bundle? = null) {
        onboarding = newOnboarding(dataArrived(restores.lastRestore, sync.engine.outcome))
        onboarding.restoreFrom(saved)
        if (!onboarding.goOn()) onboarding.start(withPhone = false)
        val koin = koinApplication {
            modules(module {
                single { onboarding }
                single { sync.signIn }
                single { sync.work }
                single { sync.engine }
                single { sync.manager }
                single { restores }
                single<InAppNotifier> { DefaultInAppNotifier() }
            })
        }
        val phones = LinkedPhones(TestPreferences().let { store -> { store } })
        compose.setContent {
            KoinIsolatedContext(koin) {
                CompositionLocalProvider(
                    LocalNav3Actions provides navigation,
                    LocalNavActions provides navigation,
                    LocalReducedMotionOverride provides true,
                    LocalDensity provides Density(LocalDensity.current.density, fontScale),
                ) {
                    TvTheme(TvColors, cardSize) {
                        Box(Modifier.focusGroup()) {
                            val page = navigation.backStack.last()
                            // As the app does it
                            BackHandler(enabled = page != OnboardingKey) { navigation.popBackStack() }
                            rememberSaveableStateHolder().SaveableStateProvider("$page") {
                                when (page) {
                                    OnboardingKey -> OnboardingScreen(
                                        onboarding, OnboardingSteps + (OnboardingStep.Updates to TestStep(OnboardingStep.Updates)),
                                    )
                                    AccountKey -> AccountScreen(
                                        config = sync.config, linkedPhones = phones, connected = MutableStateFlow(emptySet()), showCode = {},
                                    )
                                    SignInKey -> SignInScreen()
                                    is RestoreKey -> RestoreScreen(backups.places, page.isSetup)
                                    is RestoreContentsKey -> RestoreContentsScreen(
                                        page.path, backups.places, backups.restore, isSetup = page.isSetup,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.passTime(500)
    }

    private fun row(title: String) = compose.onNode(hasText(title) and hasClickAction())
    private fun ok() = compose.press(Key.DirectionCenter)
    private fun shows(text: String) = compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
    private fun hasFocus(text: String) = compose.onAllNodes(isFocused() and hasText(text)).fetchSemanticsNodes().isNotEmpty()
    private fun waitForFocus(text: String) = compose.runUntil { hasFocus(text) }
    private fun waitForRow(title: String, text: String) = compose.runUntil {
        compose.onAllNodes(hasText(title) and hasText(text, substring = true) and hasClickAction()).fetchSemanticsNodes().isNotEmpty()
    }

    private fun goTo(text: String) {
        repeat(12) { if (!hasFocus(text)) compose.press(Key.DirectionDown) }
        repeat(12) { if (!hasFocus(text)) compose.press(Key.DirectionUp) }
        row(text).assertIsFocused()
    }

    /** From Next. */
    private fun open(title: String) {
        compose.press(Key.DirectionUp)
        goTo(title)
        ok()
    }

    private fun type(field: String, text: String) {
        waitForFocus("Project address")
        goTo(field)
        ok()
        compose.runUntil { compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasSetTextAction()).performTextReplacement(text)
        compose.onNode(hasSetTextAction()).performImeAction()
        waitForFocus(field)
        compose.press(Key.DirectionUp, times = 6)
    }

    /** From the account page. */
    private fun signIn(password: String) {
        waitForFocus("Sign in with your phone")
        compose.onNodeWithText("Type it with the remote").assertIsDisplayed()
        goTo("Type it with the remote")
        ok()
        type("Project address", PROJECT)
        type("Project key", "key")
        type("Email address", EMAIL)
        type("Password", password)
        goTo("Sign in")
        ok()
    }

    /** From the step: opens the only backup, and restores it after [choose]. */
    private fun restore(choose: () -> Unit = {}) {
        open(RESTORE)
        waitForFocus("a.zip")
        ok()
        waitForFocus("Restore")
        choose()
        goTo("Restore")
        ok()
        waitForFocus("Cancel")
        compose.press(Key.DirectionDown)
        ok()
    }

    private fun backToTheStep(row: String) {
        repeat(3) { if (navigation.backStack.last() != OnboardingKey) compose.pressBack() }
        assertEquals(listOf(WelcomeKey, OnboardingKey), navigation.backStack.toList())
        waitForFocus(row)
    }

    private fun assertNextGoesOn() {
        compose.press(Key.DirectionLeft)
        waitForFocus("Next")
        compose.passTime(500)
        ok()
        assertEquals(OnboardingStep.Updates, onboarding.step.value)
        compose.passTime(500)
    }

    private fun favorite(url: String) = """{"title":"Hidden name","description":"","url":"$url","imageUrl":"","source":"s"}"""
    private fun write(vararg parts: Pair<String, String>) = backups.write("a.zip", *parts)
    private fun signInBefore(password: String = "right") {
        sync.work.signIn(PROJECT, "key", EMAIL, password)
        compose.runUntil { sync.work.state.value.last != null }
    }

    @Test
    fun both_rows() {
        val answer = CompletableDeferred<Unit>()
        sync.beforeRows = { answer.await() }
        write("favorites.json" to "[${favorite("u")}]", "lists.json" to "[]")
        show()
        compose.onNodeWithText("Bring your data").assertIsDisplayed()
        waitForRow(SYNC, "Not signed in")
        open(SYNC)
        assertEquals(listOf(WelcomeKey, OnboardingKey, AccountKey), navigation.backStack.toList())
        signIn("right")
        compose.runUntil { navigation.backStack.last() == AccountKey }
        backToTheStep(SYNC)
        waitForRow(SYNC, EMAIL)
        waitForRow(SYNC, "Syncing…")
        answer.complete(Unit)
        waitForRow(SYNC, "Last sync at")
        row(SYNC).assert(hasText(EMAIL)).assertIsFocused()

        compose.press(Key.DirectionDown)
        waitForFocus(RESTORE)
        compose.press(Key.DirectionLeft)
        restore()
        compose.runUntil { shows("Restored") }
        backToTheStep(RESTORE)
        waitForRow(RESTORE, "Restored")
        // The backup has no lists
        row(RESTORE).assert(hasText("Favorites"))
        assertNextGoesOn()
    }

    /** Those of a TV, and those of a phone. Both also have what a TV should keep. */
    private fun settings(switches: String) = arrayOf(
        TV_SETTINGS_KEY to """{"switches":$switches,"numbers":{"tvThemeColor":1,"tvCardSize":1}}""",
        "backupsettings.json" to """{"stringSettings":{"tvThemeColor":"Teal","video_player_style":"Theater"},"intSettings":{},"longSettings":{},
            "doubleSettings":{},"byteArraySettings":{},"booleanSettings":$switches}""",
        "settings" to "{}",
    )

    /** What the user has just chosen on the steps before. */
    private fun assertLookStayed() = runBlocking {
        assertEquals(PlayerStyle.Floating, videoPlayerStyle.get())
        assertFalse(backups.tv.settings.preferences.data.first().amoledMode)
    }

    @Test
    fun a_restore_leaves_settings_out() {
        write("favorites.json" to "[${favorite("u")}]", *settings("""{"autoplayNextEpisode":false,"amoledMode":true}"""))
        runBlocking {
            DataStoreHandling().autoplayNextEpisode.set(true)
            videoPlayerStyle.set(PlayerStyle.Floating)
        }
        show()
        restore { row("Settings").assertIsOff() }
        compose.runUntil { shows("Restored") }
        assertTrue(runBlocking { DataStoreHandling().autoplayNextEpisode.get() })
        assertLookStayed()
        assertEquals(1, runBlocking { backups.tv.items.getAllFavoritesSync().size })
        backToTheStep(RESTORE)
        row(RESTORE).assert(hasText("Favorites"))
        assertFalse(shows("Settings"))
    }

    @Test
    fun restored_settings_dont_end_the_setup() {
        val all = """{"hasGoneThroughOnboarding":true,"tvSetupStarted":false,"autoplayNextEpisode":false,"amoledMode":true}"""
        write(
            "favorites.json" to "[${favorite("u")}]",
            *settings(all),
        )
        val stored = DataStoreHandling()
        runBlocking {
            stored.tvSetupStarted.set(true)
            stored.autoplayNextEpisode.set(true)
            tvThemeColor.set(TvThemeColor.Magenta)
            tvCardSize.set(TvCardSize.Large)
            videoPlayerStyle.set(PlayerStyle.Floating)
        }
        show()
        restore {
            goTo("Settings")
            ok()
            row("Settings").assertIsOn()
        }
        compose.runUntil { shows("Restored") }
        assertFalse(runBlocking { stored.autoplayNextEpisode.get() })
        backToTheStep(RESTORE)
        assertEquals(OnboardingStep.Data, onboarding.step.value)
        row(RESTORE).assert(hasText("Favorites, Settings"))
        runBlocking {
            assertTrue(stored.tvSetupStarted.get())
            assertFalse(stored.hasGoneThroughOnboarding.get())
            assertEquals(TvThemeColor.Magenta, tvThemeColor.get())
            assertEquals(TvCardSize.Large, tvCardSize.get())
        }
        assertLookStayed()
        assertNextGoesOn()
    }

    @Test
    fun restore_after_sign_in() {
        write("favorites.json" to "[${favorite("u")}]")
        signInBefore()
        compose.runUntil { sync.engine.outcome.value.lastSync != null }
        restoreGate = CompletableDeferred()
        show()
        waitForRow(SYNC, EMAIL)
        restore()
        compose.runUntil { restoreBegan.isCompleted }
        sync.requests.clear()
        restoreGate!!.complete(Unit)
        compose.runUntil { "POST favorite_items" in sync.requests }
        assertEquals(listOf("GET favorite_items", "POST favorite_items"), sync.requests.take(2))
    }

    /** The other way round, with the restore still running when the user signs in. */
    @Test
    fun sign_in_during_a_restore() {
        write("favorites.json" to "[${favorite("u")}]")
        restoreGate = CompletableDeferred()
        show()
        restore()
        backToTheStep(RESTORE)
        waitForRow(RESTORE, "Restoring…")
        compose.runUntil { restoreBegan.isCompleted }
        // Nobody is signed in yet, so it would be over at once if it didn't have to wait for the restore
        val sending = CoroutineScope(Dispatchers.Unconfined).launch { sync.engine.pushLocalChanges() }
        assertFalse(sending.isCompleted)
        sync.work.signIn(PROJECT, "key", EMAIL, "right")
        restoreGate!!.complete(Unit)
        waitForRow(RESTORE, "Restored")
        assertEquals(emptyList<String>(), requestsDuringRestore)
        compose.runUntil { sending.isCompleted }
        compose.runUntil { "POST favorite_items" in sync.requests }
        assertEquals("GET favorite_items", sync.requests.first())
        waitForRow(SYNC, "Last sync at")
    }

    @Test
    fun an_error_stays_in_the_row() {
        show()
        open(SYNC)
        signIn("wrong")
        compose.runUntil { shows(SyncProblem.WrongPassword.text) }
        backToTheStep(SYNC)
        waitForRow(SYNC, "Looking for your account…")
        sync.hasNoSession()
        waitForRow(SYNC, SyncProblem.WrongPassword.text)
        row(SYNC).assert(hasText("It didn't work"))

        // One that can't be read as a whole, and then one that is gone
        write("favorites.json" to "[${favorite("u")}]")
        restores.restore(File(backups.folder(), "a.zip").path, setOf("favorites.json", "notes.json"))
        waitForRow(RESTORE, "Couldn't restore: Notes")
        waitForRow(RESTORE, "Restored: Favorites")
        restores.restore("gone.zip", setOf("favorites.json"))
        waitForRow(RESTORE, "This backup isn't there any more")
        // They are still here
        waitForRow(RESTORE, "Restored: Favorites")

        // The way to try again
        goTo(RESTORE)
        ok()
        assertEquals(RestoreKey(isSetup = true), navigation.backStack.last())
        backToTheStep(RESTORE)
        goTo(SYNC)
        ok()
        assertEquals(AccountKey, navigation.backStack.last())
        backToTheStep(SYNC)
        assertNextGoesOn()
    }

    @Test
    fun a_first_sync_that_fails() {
        sync.beforeRows = { throw IOException("hidden-answer") }
        signInBefore()
        compose.runUntil { sync.engine.outcome.value.problem != null }
        show()
        waitForRow(SYNC, SyncProblem.NoAnswer.text)
        row(SYNC).assert(hasText(EMAIL))
        assertFalse(shows("hidden-answer"))
        assertFalse(shows("Last sync"))
    }

    @Test
    fun next_does_not_wait() {
        val answer = CompletableDeferred<Unit>()
        sync.beforeRows = { answer.await() }
        write("favorites.json" to "[${favorite("u")}]")
        restoreGate = CompletableDeferred()
        signInBefore()
        show()
        restore()
        backToTheStep(RESTORE)
        waitForRow(SYNC, "Syncing…")
        waitForRow(RESTORE, "Waiting for the sync to finish…")
        // A press leads to the page also now
        ok()
        assertEquals(RestoreKey(isSetup = true), navigation.backStack.last())
        backToTheStep(RESTORE)
        assertNextGoesOn()

        answer.complete(Unit)
        restoreGate!!.complete(Unit)
        compose.runUntil { restores.lastRestore.value?.isComplete == true }
        assertEquals(1, runBlocking { backups.tv.items.getAllFavoritesSync().size })
        compose.pressBack()
        waitForRow(RESTORE, "Restored")
        waitForRow(SYNC, "Last sync at")
    }

    @Test
    fun what_the_phone_could_not_bring() {
        fun setup(backup: SetupStep, account: SetupStep, isOver: Boolean = true) {
            setups.value = SetupState("pixel", 1, listOf(backup, account), emptyList(), isOver = isOver)
        }
        setup(
            SetupStep(SetupKind.Backup, SetupStatus.Running),
            SetupStep(SetupKind.Sync, SetupStatus.Waiting), isOver = false,
        )
        show()
        waitForRow(RESTORE, "From your phone: Working on it")
        waitForRow(SYNC, "From your phone: Waiting")
        setup(
            SetupStep(SetupKind.Backup, SetupStatus.Failed, "Couldn't restore: Notes"),
            SetupStep(SetupKind.Sync, SetupStatus.Waiting, "Skipped"),
        )
        waitForRow(RESTORE, "From your phone: Couldn't restore: Notes")
        waitForRow(SYNC, "From your phone: Skipped")
        // One that ended before its turn
        setup(SetupStep(SetupKind.Backup, SetupStatus.Done), SetupStep(SetupKind.Sync, SetupStatus.Waiting))
        waitForRow(RESTORE, "From this TV or a USB drive")
        waitForRow(SYNC, "From your phone: Skipped")
        // What the user did here since is what counts
        signInBefore("wrong")
        sync.hasNoSession()
        waitForRow(SYNC, SyncProblem.WrongPassword.text)
        write("favorites.json" to "[${favorite("u")}]")
        restores.restore(File(backups.folder(), "a.zip").path, setOf("favorites.json"))
        waitForRow(RESTORE, "Restored")
        assertFalse(shows("From your phone"))
    }

    /** Any account after the phone's try is another one, also when it is gone again. */
    @Test
    fun the_phones_answer_is_about_its_own_try() {
        setups.value = SetupState(
            "pixel", 1, listOf(SetupStep(SetupKind.Sync, SetupStatus.Failed, "The phone's problem")), emptyList(), isOver = true,
        )
        show()
        waitForRow(SYNC, "From your phone: The phone's problem")
        val answer = CompletableDeferred<Unit>()
        sync.beforeSignIn = { answer.await() }
        sync.work.signIn(PROJECT, "key", EMAIL, "right")
        waitForRow(SYNC, "Signing in…")
        assertFalse(shows("From your phone"))
        answer.complete(Unit)
        waitForRow(SYNC, "Last sync at")
        sync.work.signOut()
        waitForRow(SYNC, "Not signed in")
        assertFalse(shows("From your phone"))
    }

    private fun favorite(url: String, chapters: Int, updatedAt: Long, isDirty: Boolean = true) =
        """{"title":"T","description":"","url":"$url","imageUrl":"","source":"s","numChapters":$chapters,"updatedAt":$updatedAt,"isDirty":$isDirty}"""

    @Test
    fun a_newer_row_of_an_account_that_was_not_read_survives() {
        sync.rows = """[{"user_id":"me","app":"animeworld","url":"both","title":"T","description":"","image_url":"","source":"s",
            "num_chapters":12,"should_check_for_update":true,"updated_at":100,"is_deleted":false}]"""
        write("favorites.json" to "[${favorite("both", 1, updatedAt = 50)},${favorite("new", 1, updatedAt = 50)}]")
        sync.beforeRows = { throw IOException() }
        signInBefore()
        compose.runUntil { sync.engine.outcome.value.problem != null }
        show()
        beforeSync = { sync.beforeRows = {} }
        restore()
        compose.runUntil { sync.engine.outcome.value.lastSync != null }
        val here = runBlocking { backups.tv.items.getAllFavoritesSync() }.associate { it.url to it.numChapters }
        assertEquals(mapOf("both" to 12, "new" to 1), here)
        assertTrue(sync.sent.any { "\"new\"" in it })
        assertFalse(sync.sent.any { "\"both\"" in it })
    }

    /** All that was here is marked before the sign in, so the restore has to mark what comes after that. */
    @Test
    fun a_restore_while_the_sign_in_waits_for_its_answer() {
        write("favorites.json" to "[${favorite("u", 1, updatedAt = 50, isDirty = false)}]")
        val asked = CompletableDeferred<Unit>()
        val answer = CompletableDeferred<Unit>()
        sync.beforeSignIn = {
            asked.complete(Unit)
            answer.await()
        }
        show()
        sync.work.signIn(PROJECT, "key", EMAIL, "right")
        compose.runUntil { asked.isCompleted }
        restore()
        compose.runUntil { restores.lastRestore.value != null }
        answer.complete(Unit)
        compose.runUntil { sync.engine.outcome.value.lastSync != null }
        assertTrue("${sync.sent}", sync.sent.any { "\"u\"" in it })
    }

    @Test
    fun a_part_that_cannot_be_read() {
        write("favorites.json" to "[${favorite("u")}]", "notes.json" to "not a list")
        show()
        restore()
        compose.runUntil { shows("Couldn't restore: Notes") }
        backToTheStep(RESTORE)
        waitForRow(RESTORE, "Couldn't restore: Notes")
        waitForRow(RESTORE, "Restored: Favorites")
        assertEquals(false, restores.lastRestore.value?.isComplete)
    }

    @Test
    fun a_backup_without_entries() {
        write("favorites.json" to "[]", "lists.json" to "[]")
        show()
        restore()
        backToTheStep(RESTORE)
        waitForRow(RESTORE, "There was nothing in it")
        assertFalse(shows("Favorites"))
    }

    @Test
    fun a_restore_that_android_ended() {
        // It is only there while one runs
        File(backups.cache, "step").mkdirs()
        show(saved = savedDuringARestore())
        waitForRow(RESTORE, "The restore was interrupted. Start it again.")
        write("favorites.json" to "[${favorite("u")}]")
        restore()
        backToTheStep(RESTORE)
        waitForRow(RESTORE, "Restored")
        assertFalse(shows("interrupted"))
    }

    /** Of a setup that has ended, or from Settings. */
    @Test
    fun another_restore_that_android_ended() {
        File(backups.cache, "step").mkdirs()
        show()
        waitForRow(RESTORE, "From this TV or a USB drive")
        assertFalse(shows("interrupted"))
    }

    @Test
    fun a_restore_that_was_done_before_android_ended_the_app() {
        show(saved = savedDuringARestore())
        waitForRow(RESTORE, "From this TV or a USB drive")
        assertFalse(shows("interrupted"))
    }

    /** The TV read the account, then a phone changed a title, and then the user restores a backup from in between. */
    private fun assertChangeOfThePhoneSurvives(isOnline: Boolean) {
        fun row(chapters: Int, updatedAt: Long) =
            """[{"user_id":"me","app":"animeworld","url":"both","title":"T","description":"","image_url":"","source":"s",
                "num_chapters":$chapters,"should_check_for_update":true,"updated_at":$updatedAt,"is_deleted":false}]"""
        sync.rows = row(chapters = 1, updatedAt = 10)
        signInBefore()
        compose.runUntil { sync.engine.outcome.value.lastSync != null }
        sync.rows = row(chapters = 12, updatedAt = 100)
        sync.sent.clear()
        write("favorites.json" to "[${favorite("both", 5, updatedAt = 50)},${favorite("new", 1, updatedAt = 50)}]")
        show()
        if (!isOnline) sync.beforeRows = { throw IOException() }
        beforeSync = { sync.beforeRows = {} }
        restore()
        compose.runUntil { sync.sent.any { "\"new\"" in it } }
        compose.runUntil { runBlocking { sync.engine.countUnsent() } == 0 }
        val here = runBlocking { backups.tv.items.getAllFavoritesSync() }.associate { it.url to it.numChapters }
        assertEquals(mapOf("both" to 12, "new" to 1), here)
        assertFalse(sync.sent.any { "\"both\"" in it })
    }

    @Test
    fun a_change_since_the_last_look_survives() = assertChangeOfThePhoneSurvives(isOnline = true)

    @Test
    fun a_change_since_the_last_look_survives_offline() = assertChangeOfThePhoneSurvives(isOnline = false)

    @Test
    fun a_table_that_is_turned_on_after_the_restore() {
        isTableOn = false
        sync.rows = """[{"user_id":"me","app":"animeworld","url":"both","title":"T","description":"","image_url":"","source":"s",
            "num_chapters":12,"should_check_for_update":true,"updated_at":100,"is_deleted":false}]"""
        signInBefore()
        runBlocking { sync.signIn.catchUp() }
        write("favorites.json" to "[${favorite("both", 5, updatedAt = 50)}]")
        show()
        restore()
        compose.runUntil { restores.lastRestore.value != null }
        assertEquals(listOf(5), runBlocking { backups.tv.items.getAllFavoritesSync() }.map { it.numChapters })
        isTableOn = true
        runBlocking { sync.signIn.catchUp() }
        assertEquals(listOf(12), runBlocking { backups.tv.items.getAllFavoritesSync() }.map { it.numChapters })
        assertEquals(emptyList<String>(), sync.sent)
    }

    @Test
    fun large_text_and_large_cards() {
        // The longest that the rows can say
        sync.beforeRows = { throw IOException() }
        signInBefore()
        compose.runUntil { sync.engine.outcome.value.problem != null }
        show(fontScale = 1.3f, TvCardSize.Large)
        waitForRow(SYNC, SyncProblem.NoAnswer.text)
        compose.textsOf(SYNC).forEach { assertFalse(it, compose.isCutOff(it)) }
        val (path, missing) = backups.writeBroken()
        restores.restore(path, BackupParts.keys)
        waitForRow(RESTORE, missing)
        compose.textsOf(RESTORE).forEach { assertFalse(it, compose.isCutOff(it)) }
        val next = compose.onNode(hasText("Next") and hasClickAction()).getBoundsInRoot()
        val text = compose.onNodeWithText(DataStep.text).getBoundsInRoot()
        assertTrue("$text $next", text.bottom <= next.top && next.bottom <= 542.dp - TvSizes.SafeY)
        compose.press(Key.DirectionUp)
        for (title in listOf(SYNC, RESTORE)) {
            goTo(title)
            val bounds = row(title).getBoundsInRoot()
            assertTrue("$title $bounds", bounds.top >= 0.dp && bounds.bottom <= 542.dp - TvSizes.SafeY)
        }
    }
}
