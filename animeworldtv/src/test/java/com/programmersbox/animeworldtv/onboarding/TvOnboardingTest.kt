package com.programmersbox.animeworldtv.onboarding

import android.app.Application
import android.os.Looper
import androidx.navigation3.runtime.NavKey
import com.programmersbox.anime.shared.link.LinkExtension
import com.programmersbox.anime.shared.link.SetupKind
import com.programmersbox.anime.shared.link.SetupStatus
import com.programmersbox.anime.shared.link.SetupStep
import com.programmersbox.animeworldtv.extensions.ExtensionInstalls
import com.programmersbox.animeworldtv.extensions.FakeSource
import com.programmersbox.animeworldtv.extensions.UntrustedSource
import com.programmersbox.animeworldtv.extensions.remote
import com.programmersbox.animeworldtv.extensions.remoteItem
import com.programmersbox.animeworldtv.home.TvHome
import com.programmersbox.animeworldtv.onboarding.OnboardingStep.Data
import com.programmersbox.animeworldtv.onboarding.OnboardingStep.Look
import com.programmersbox.animeworldtv.onboarding.OnboardingStep.Player
import com.programmersbox.animeworldtv.onboarding.OnboardingStep.Sources
import com.programmersbox.animeworldtv.onboarding.OnboardingStep.Tips
import com.programmersbox.animeworldtv.onboarding.OnboardingStep.Updates
import com.programmersbox.animeworldtv.player.TestPreferences
import com.programmersbox.animeworldtv.setup.ExtensionInstaller
import com.programmersbox.animeworldtv.setup.ExtensionSetup
import com.programmersbox.animeworldtv.setup.InstallStatus
import com.programmersbox.animeworldtv.setup.SetupState
import com.programmersbox.animeworldtv.setup.WelcomeKey
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.otakuDataStore
import com.programmersbox.kmpextensionloader.ANIYOMI_BRIDGE
import com.programmersbox.kmpmodels.KmpApiService
import com.programmersbox.kmpmodels.KmpRemoteSources
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.presentation.settings.extensions.CatalogUi
import com.programmersbox.kmpuiviews.utils.DownloadAndInstallStatus
import com.programmersbox.kmpuiviews.utils.backupproccesor.BackupSettingsProcessor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class TvOnboardingTest {

    private val navigation = Navigation3Actions(TvHome)
    private val setups = MutableStateFlow<SetupState?>(null)
    private val sources = SourceRepository()
    private val scope = CoroutineScope(Dispatchers.Default)

    /** How each install goes. One without an answer never ends. */
    private var answers = mapOf<String, DownloadAndInstallStatus>()
    private val installer = object : ExtensionInstaller {
        override suspend fun refresh() = Unit
        override val catalogs = flowOf(mapOf("Test" to CatalogUi.Loaded(listOf(remoteItem("a"), remoteItem("b")))))
        override suspend fun installed() = emptySet<String>()
        override fun canInstallApks() = true
        override suspend fun awaitFront() = true
        override fun install(remote: KmpRemoteSources) = flow {
            emit(DownloadAndInstallStatus.Installing)
            emit(answers[remote.name] ?: awaitCancellation())
        }
    }
    private val extensions = ExtensionSetup(installer)
    private val installs = ExtensionInstalls(installer)
    private lateinit var onboarding: TvOnboarding

    @Before
    fun newTv() {
        otakuDataStore = TestPreferences()
        navigation.navBackStack.replaceStack(listOf(WelcomeKey))
        sources.setSources(emptyList())
        onboarding = onboarding()
    }

    @After
    fun stop() = scope.cancel()

    private fun onboarding(steps: Set<OnboardingStep> = AllSteps.toSet()) =
        TvOnboarding(navigation, DataStoreHandling(), setups, extensions, installs, sources, steps)

    private fun runUntil(condition: () -> Boolean) = runBlocking {
        withTimeout(10_000) {
            while (!condition()) {
                shadowOf(Looper.getMainLooper()).idle()
                yield()
            }
        }
    }

    private fun install(name: String, source: KmpApiService = FakeSource(name), packageName: String = "package.$name") =
        sources.addSource(KmpSourceInformation(source, name, null, packageName))

    /** What came from the phone. */
    private fun setup(vararg steps: Pair<SetupKind, SetupStatus>, isOver: Boolean = true, names: List<String> = emptyList()) {
        setups.value = SetupState(
            "pixel", 1, steps.map { (kind, status) -> SetupStep(kind, status) }, names.map { LinkExtension("package.$it", it) }, isOver = isOver,
        )
    }

    private fun installFromPhone(vararg names: String, until: () -> Boolean) {
        scope.launch { extensions.setUp(names.map { LinkExtension("package.$it", it) }) }
        runUntil(until)
    }

    /** The steps from the start to Home. */
    private fun walk(): List<OnboardingStep> = buildList {
        while (navigation.backStack.last() == OnboardingKey) {
            add(onboarding.step.value)
            val before = onboarding.step.value
            onboarding.next()
            if (onboarding.step.value == before) runUntil { navigation.backStack.toList() == listOf(TvHome) }
        }
    }

    private fun assertWay(vararg steps: OnboardingStep) {
        runUntil { onboarding.way.value == steps.toList() }
    }

    @Test
    fun with_the_remote() {
        install("a")
        setup(SetupKind.Backup to SetupStatus.Done)
        onboarding.start(withPhone = false)
        assertEquals(listOf(WelcomeKey, OnboardingKey), navigation.backStack.toList())
        assertWay(Look, Sources, Player, Data, Updates, Tips)
        assertEquals(AllSteps, walk())
        assertTrue(runBlocking { DataStoreHandling().hasGoneThroughOnboarding.get() })
    }

    @Test
    fun steps_that_are_not_there_are_left_out() {
        onboarding = onboarding(setOf(Sources, Updates))
        onboarding.start(withPhone = false)
        assertWay(Sources, Updates)
        assertEquals(listOf(Sources, Updates), walk())
    }

    @Test
    fun with_the_phone() {
        install("a")
        setup(SetupKind.Backup to SetupStatus.Done, SetupKind.Sync to SetupStatus.Failed)
        onboarding.start(withPhone = true)
        assertWay(Look, Player, Updates, Tips)
        assertEquals(listOf(Look, Player, Updates, Tips), walk())

        // Either of the two is enough
        navigation.navBackStack.replaceStack(listOf(WelcomeKey))
        setup(SetupKind.Sync to SetupStatus.Done)
        onboarding.start(withPhone = true)
        assertWay(Look, Player, Updates, Tips)
    }

    @Test
    fun with_the_phone_that_brought_nothing() {
        onboarding.start(withPhone = true)
        assertEquals(AllSteps, walk())
    }

    @Test
    fun nothing_left_to_do_after_the_phone() {
        install("a")
        onboarding = onboarding(setOf(Sources))
        onboarding.start(withPhone = true)
        runUntil { navigation.backStack.toList() == listOf(TvHome) }
        assertTrue(runBlocking { DataStoreHandling().hasGoneThroughOnboarding.get() })
    }

    @Test
    fun a_part_that_failed_counts_as_missing() {
        // One that waits for a password, or isn't through yet, isn't there either
        for (status in SetupStatus.entries - SetupStatus.Done) {
            setup(SetupKind.Backup to status, SetupKind.Sync to status, SetupKind.Continue to SetupStatus.Done)
            onboarding.start(withPhone = true)
            assertWay(Look, Sources, Player, Data, Updates, Tips)
        }
        answers = mapOf("a" to DownloadAndInstallStatus.Cancelled)
        installFromPhone("a", "gone") { extensions.rows.value.map { it.status } == listOf(InstallStatus.Skipped, InstallStatus.Missing) }
        setup(SetupKind.Extensions to SetupStatus.Failed, names = listOf("a", "gone"))
        onboarding.start(withPhone = true)
        assertWay(Look, Sources, Player, Data, Updates, Tips)
    }

    @Test
    fun what_is_being_installed_counts() {
        // The phone has sent it, but its turn hasn't come
        setup(SetupKind.Extensions to SetupStatus.Waiting, isOver = false, names = listOf("a"))
        onboarding.start(withPhone = true)
        assertWay(Look, Player, Data, Updates, Tips)

        installFromPhone("a") { extensions.rows.value.singleOrNull()?.status == InstallStatus.Installing }
        setup(SetupKind.Extensions to SetupStatus.Running, isOver = false, names = listOf("a"))
        assertWay(Look, Player, Data, Updates, Tips)
        extensions.skip()
        assertWay(Look, Sources, Player, Data, Updates, Tips)

        // By the user
        installs.start(listOf(remote("b")))
        assertWay(Look, Player, Data, Updates, Tips)
    }

    @Test
    fun only_an_extension_that_can_be_used_counts() {
        onboarding.start(withPhone = true)
        install("Aniyomi Bridge", UntrustedSource("bridge", "old", canTrust = false), ANIYOMI_BRIDGE)
        install("outdated", UntrustedSource("outdated", "old", canTrust = false))
        install("Example Anime", packageName = "js.example_anime")
        assertWay(Look, Sources, Player, Data, Updates, Tips)
        install("new", UntrustedSource("new", "unknown", canTrust = true))
        assertWay(Look, Player, Data, Updates, Tips)
    }

    @Test
    fun decided_when_it_is_reached() {
        onboarding.start(withPhone = true)
        assertWay(Look, Sources, Player, Data, Updates, Tips)
        install("a")
        assertWay(Look, Player, Data, Updates, Tips)
        onboarding.next()
        assertEquals(Player, onboarding.step.value)

        // It is gone again, but nothing is added to what the user has passed
        sources.removeSource(sources.list.single())
        assertWay(Look, Player, Data, Updates, Tips)
        onboarding.back()
        assertEquals(Look, onboarding.step.value)
        onboarding.next()
        assertEquals(Sources, onboarding.step.value)
    }

    @Test
    fun a_step_does_not_go_because_the_user_did_it() {
        onboarding.start(withPhone = true)
        onboarding.next()
        assertEquals(Sources, onboarding.step.value)
        install("a")
        assertWay(Look, Sources, Player, Data, Updates, Tips)
        onboarding.next()
        assertEquals(Player, onboarding.step.value)
        onboarding.back()
        assertEquals(Sources, onboarding.step.value)
    }

    @Test
    fun back() {
        onboarding.start(withPhone = false)
        onboarding.next()
        onboarding.next()
        assertEquals(Player, onboarding.step.value)
        onboarding.back()
        assertEquals(Sources, onboarding.step.value)
        onboarding.back()
        assertEquals(Look, onboarding.step.value)
        onboarding.back()
        assertEquals(listOf<NavKey>(WelcomeKey), navigation.backStack.toList())
        assertFalse(runBlocking { DataStoreHandling().hasGoneThroughOnboarding.get() })
    }

    @Test
    fun the_phone_comes_in_during_a_step() {
        install("a")
        onboarding.start(withPhone = false)
        assertWay(Look, Sources, Player, Data, Updates, Tips)
        setup(SetupKind.Backup to SetupStatus.Done)
        onboarding.followPhone()
        assertWay(Look, Player, Updates, Tips)
        assertEquals(Look, onboarding.step.value)
    }

    @Test
    fun skip_ends_the_first_run() {
        runBlocking { DataStoreHandling().tvSetupStarted.set(true) }
        onboarding.start(withPhone = false)
        onboarding.skip()
        runUntil { navigation.backStack.toList() == listOf(TvHome) }
        val stored = runBlocking { DataStoreHandling().run { hasGoneThroughOnboarding.get() to tvSetupStarted.get() } }
        assertEquals(true to false, stored)
    }

    // Another TV has its own first run
    @Test
    fun no_backup_has_the_mark_and_no_restore_writes_it() = runBlocking {
        val processor = BackupSettingsProcessor()
        val settings = DataStoreHandling()
        settings.tvSetupStarted.set(true)
        assertFalse(DataStoreHandling.TV_SETUP_STARTED in Buffer().also { processor.backup(it) }.readUtf8())
        fun backup(isStarted: Boolean) = """{"stringSettings":{},"intSettings":{},"longSettings":{},"doubleSettings":{},"byteArraySettings":{},
            "booleanSettings":{"${DataStoreHandling.TV_SETUP_STARTED}":$isStarted,"hasGoneThroughOnboarding":true}}"""
        processor.restore(backup(isStarted = false), Buffer())
        assertTrue(settings.tvSetupStarted.get())
        assertTrue(settings.hasGoneThroughOnboarding.get())
        settings.endTvSetup()
        processor.restore(backup(isStarted = true), Buffer())
        assertFalse(settings.tvSetupStarted.get())
    }
}
