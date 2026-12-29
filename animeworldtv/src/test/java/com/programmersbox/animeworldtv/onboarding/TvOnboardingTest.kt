package com.programmersbox.animeworldtv.onboarding

import android.app.Application
import android.os.Bundle
import android.os.Looper
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.navigation3.runtime.NavKey
import com.programmersbox.anime.shared.link.LinkExtension
import com.programmersbox.anime.shared.link.SetupKind
import com.programmersbox.anime.shared.link.SetupStatus
import com.programmersbox.anime.shared.link.SetupStep
import com.programmersbox.animeworldtv.data.BackupResult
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
import com.programmersbox.animeworldtv.setup.SetupStepsKey
import com.programmersbox.animeworldtv.setup.SyncFailure
import com.programmersbox.animeworldtv.setup.SyncOutcome
import com.programmersbox.animeworldtv.setup.SyncProblem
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
import kotlinx.coroutines.CompletableDeferred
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
import java.io.IOException
import java.time.Duration
import kotlinx.coroutines.flow.first

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class TvOnboardingTest {

    private val navigation = Navigation3Actions(TvHome)
    private val setups = MutableStateFlow<SetupState?>(null)
    private val sources = SourceRepository()
    private val scope = CoroutineScope(Dispatchers.Default)

    private var isAllowed = true

    /** How each install goes. One without an answer never ends. */
    private var answers = mapOf<String, DownloadAndInstallStatus>()
    private val installer = object : ExtensionInstaller {
        override suspend fun refresh() = Unit
        override val catalogs = flowOf(mapOf("Test" to CatalogUi.Loaded(listOf(remoteItem("a"), remoteItem("b")))))
        override suspend fun installed() = emptySet<String>()
        override fun canInstallApks() = isAllowed
        override suspend fun awaitFront() = true
        override fun install(remote: KmpRemoteSources) = flow {
            emit(DownloadAndInstallStatus.Installing)
            emit(answers[remote.name] ?: awaitCancellation())
        }
    }
    private val extensions = ExtensionSetup(installer)
    private val installs = ExtensionInstalls(installer)
    private lateinit var onboarding: TvOnboarding

    /** Without a phone's setup. */
    private val arrived = MutableStateFlow(false)
    private var isRestoring = false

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
        TvOnboarding(navigation, DataStoreHandling(), setups, extensions, installs, sources, steps, arrived = arrived, isRestoring = { isRestoring })

    /** The same TV in a new process, which knows nothing of the phone's setup. */
    private fun newProcess(state: Bundle?) {
        setups.value = null
        navigation.navBackStack.replaceStack(listOf(TvHome))
        onboarding = onboarding()
        onboarding.restoreFrom(state)
    }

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
        // Without the user's OK there is nothing to watch from it
        install("new", UntrustedSource("new", "unknown", canTrust = true))
        assertWay(Look, Sources, Player, Data, Updates, Tips)
        install("a")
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
    fun a_new_process_goes_on() {
        setup(SetupKind.Backup to SetupStatus.Done)
        onboarding.start(withPhone = true)
        onboarding.next()
        onboarding.next()
        assertEquals(Player, onboarding.step.value)
        val state = Bundle().also(onboarding::saveTo)
        newProcess(state)
        assertTrue(onboarding.goOn())
        assertEquals(Player, onboarding.step.value)
        // The data is still on the TV
        assertWay(Look, Sources, Player, Updates, Tips)
        navigation.navBackStack.replaceStack(listOf(WelcomeKey, OnboardingKey))
        onboarding.back()
        assertEquals(Sources, onboarding.step.value)
    }

    @Test
    fun a_restore_that_was_running_is_known_until_the_setup_is_over() {
        onboarding.start(withPhone = false)
        assertFalse(onboarding.wasRestoring)
        isRestoring = true
        var state = Bundle().also(onboarding::saveTo)
        isRestoring = false
        // Android can end the app again before the user has seen it
        repeat(2) {
            newProcess(state)
            assertTrue(onboarding.goOn())
            assertTrue(onboarding.wasRestoring)
            navigation.navBackStack.replaceStack(listOf(WelcomeKey, OnboardingKey))
            state = Bundle().also(onboarding::saveTo)
        }
        navigation.navBackStack.replaceStack(listOf(WelcomeKey))
        onboarding.start(withPhone = false)
        assertFalse(onboarding.wasRestoring)
        // At home nothing is kept
        navigation.navBackStack.replaceStack(listOf(TvHome))
        isRestoring = true
        newProcess(Bundle().also(onboarding::saveTo))
        assertFalse(onboarding.goOn())
        assertFalse(onboarding.wasRestoring)
    }

    @Test
    fun a_new_process_knows_that_it_has_asked() {
        onboarding.start(withPhone = false)
        assertFalse(onboarding.hasAskedToNotify)
        onboarding.askedToNotify()
        newProcess(Bundle().also(onboarding::saveTo))
        assertTrue(onboarding.goOn())
        assertTrue(onboarding.hasAskedToNotify)
        // Another setup asks again
        navigation.navBackStack.replaceStack(listOf(WelcomeKey))
        onboarding.start(withPhone = false)
        assertFalse(onboarding.hasAskedToNotify)
    }

    @Test
    fun what_was_tried_lasts_as_long_as_the_setup() {
        onboarding.start(withPhone = false)
        onboarding.onTried(Tip.Jump)
        onboarding.next()
        onboarding.back()
        assertEquals(setOf(Tip.Jump), onboarding.triedTips.value)
        newProcess(Bundle().also(onboarding::saveTo))
        assertEquals(emptySet<Tip>(), onboarding.triedTips.value)
        assertTrue(onboarding.goOn())
        assertEquals(setOf(Tip.Jump), onboarding.triedTips.value)
        navigation.navBackStack.replaceStack(listOf(WelcomeKey))
        onboarding.start(withPhone = false)
        assertEquals(emptySet<Tip>(), onboarding.triedTips.value)
    }

    @Test
    fun a_way_saved_before_there_were_tips_goes_on() {
        onboarding.start(withPhone = false)
        onboarding.next()
        onboarding.onTried(Tip.Jump)
        val state = Bundle().also(onboarding::saveTo)
        val key = state.keySet().single()
        val old = state.getString(key)!!.replace(",\"triedTips\":[\"Jump\"]", "")
        assertFalse(old, "triedTips" in old)
        newProcess(Bundle().apply { putString(key, old) })
        assertTrue(onboarding.goOn())
        assertEquals(Sources, onboarding.step.value)
        assertEquals(emptySet<Tip>(), onboarding.triedTips.value)
    }

    @Test
    fun only_a_new_process_goes_on_and_only_with_a_step() {
        assertFalse(onboarding.goOn())
        val none = Bundle().also(onboarding::saveTo)
        onboarding.start(withPhone = false)
        val state = Bundle().also(onboarding::saveTo)
        newProcess(none)
        assertFalse(onboarding.goOn())
        // Another activity of the same process
        onboarding.restoreFrom(state)
        assertFalse(onboarding.goOn())
        // Of another version
        newProcess(Bundle(state).apply { keySet().toList().forEach { putString(it, "{}") } })
        assertFalse(onboarding.goOn())
    }

    @Test
    fun what_waits_for_the_permission_is_not_being_installed() {
        isAllowed = false
        installFromPhone("a", "b") { extensions.needsPermission.value }
        setup(SetupKind.Extensions to SetupStatus.NeedsYou, isOver = false, names = listOf("a", "b"))
        onboarding.start(withPhone = true)
        assertWay(Look, Sources, Player, Data, Updates, Tips)
    }

    @Test
    fun data_stays_when_a_second_setup_has_none() {
        for (kind in listOf(SetupKind.Backup, SetupKind.Sync)) {
            onboarding = onboarding()
            navigation.navBackStack.replaceStack(listOf(WelcomeKey))
            setup(kind to SetupStatus.Done)
            onboarding.start(withPhone = true)
            assertWay(Look, Sources, Player, Updates, Tips)
            setup(SetupKind.Extensions to SetupStatus.Failed, names = listOf("a"))
            assertEquals(listOf(Look, Sources, Player, Updates, Tips), walk())
        }
    }

    @Test
    fun data_that_the_user_brings_counts_too() {
        setup(SetupKind.Backup to SetupStatus.Failed, SetupKind.Sync to SetupStatus.Waiting)
        onboarding.start(withPhone = true)
        repeat(3) { onboarding.next() }
        assertEquals(Data, onboarding.step.value)
        val before = Bundle().also(onboarding::saveTo)
        arrived.value = true
        shadowOf(Looper.getMainLooper()).idle()
        // The user is on it, and Back leads to it
        assertWay(Look, Sources, Player, Data, Updates, Tips)
        onboarding.next()
        assertEquals(Updates, onboarding.step.value)
        onboarding.back()
        assertEquals(Data, onboarding.step.value)
        repeat(4) { onboarding.back() }
        assertEquals(listOf<NavKey>(WelcomeKey), navigation.backStack.toList())

        // Another sync or restore that fails takes nothing away
        arrived.value = false
        shadowOf(Looper.getMainLooper()).idle()
        onboarding.start(withPhone = true)
        assertWay(Look, Sources, Player, Updates, Tips)
        val after = Bundle().also(onboarding::saveTo)

        // Android ends the app, before and after it is there
        for ((state, isThere) in listOf(before to false, after to true)) {
            newProcess(state)
            assertTrue(onboarding.goOn())
            navigation.navBackStack.replaceStack(listOf(WelcomeKey))
            onboarding.start(withPhone = true)
            assertWay(*listOfNotNull(Look, Sources, Player, Data.takeUnless { isThere }, Updates, Tips).toTypedArray())
        }
    }

    @Test
    fun data_that_arrives_before_its_step_leaves_it_out() {
        onboarding.start(withPhone = true)
        assertWay(Look, Sources, Player, Data, Updates, Tips)
        arrived.value = true
        assertWay(Look, Sources, Player, Updates, Tips)
    }

    @Test
    fun a_tv_in_use_collects_nothing_for_the_setup() {
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, arrived.subscriptionCount.value)
        onboarding.start(withPhone = false)
        runUntil { arrived.subscriptionCount.value == 1 }
        // Again, after Home
        onboarding.skip()
        runUntil { navigation.backStack.toList() == listOf(TvHome) }
        navigation.navigate(WelcomeKey)
        onboarding.start(withPhone = false)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1, arrived.subscriptionCount.value)
    }

    @Test
    fun a_new_process_keeps_what_the_phone_brought_before_its_first_page() {
        onboarding.start(withPhone = true)
        assertWay(Look, Sources, Player, Data, Updates, Tips)
        newProcess(Bundle().also(onboarding::saveTo))
        setup(SetupKind.Backup to SetupStatus.Done)
        shadowOf(Looper.getMainLooper()).idle()
        // The phone sends something else before the page is there
        setup(SetupKind.Extensions to SetupStatus.Failed, names = listOf("a"))
        assertTrue(onboarding.goOn())
        // At once, with the step
        assertEquals(listOf(Look, Sources, Player, Updates, Tips), onboarding.way.value)
    }

    @Test
    fun what_counts_as_arrived() = runBlocking {
        val restores = MutableStateFlow<BackupResult?>(null)
        val sync = MutableStateFlow(SyncOutcome())
        suspend fun isThere() = dataArrived(restores, sync).first()
        assertFalse(isThere())
        restores.value = BackupResult("Couldn't restore: Notes", listOf("Favorites"))
        sync.value = SyncOutcome(reading = SyncFailure(SyncProblem.NoAnswer))
        assertFalse(isThere())
        sync.value = SyncOutcome(lastSync = 1)
        assertTrue(isThere())
        sync.value = SyncOutcome()
        restores.value = BackupResult("Restored", listOf("Favorites"), isComplete = true)
        assertTrue(isThere())
    }

    @Test
    fun a_late_next_does_nothing_below_another_page() {
        onboarding.start(withPhone = false)
        navigation.navigate(SetupStepsKey)
        onboarding.next()
        assertEquals(Look, onboarding.step.value)
    }

    @Test
    fun an_end_that_could_not_be_stored_is_tried_again() {
        val stored = otakuDataStore
        var failures = 2
        otakuDataStore = object : DataStore<Preferences> by stored {
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences) =
                if (failures-- > 0) throw IOException("full") else stored.updateData(transform)
        }
        onboarding = onboarding()
        onboarding.start(withPhone = false)
        onboarding.skip()
        runUntil { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1)); navigation.backStack.toList() == listOf(TvHome) }
        runUntil {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5))
            runBlocking { DataStoreHandling().hasGoneThroughOnboarding.get() }
        }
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

    /** A video, or a setup from a phone, opens before the end is stored. */
    @Test
    fun only_an_interrupted_first_run_keeps_its_mark() {
        val stored = otakuDataStore
        for (isFirst in listOf(true, false)) {
            val disk = CompletableDeferred<Unit>()
            otakuDataStore = TestPreferences()
            runBlocking { if (isFirst) DataStoreHandling().tvSetupStarted.set(true) else DataStoreHandling().endTvSetup() }
            val quick = otakuDataStore
            var writes = 0
            otakuDataStore = object : DataStore<Preferences> by quick {
                override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
                    disk.await()
                    return quick.updateData(transform).also { writes++ }
                }
            }
            navigation.navBackStack.replaceStack(listOfNotNull(TvHome.takeUnless { isFirst }, WelcomeKey))
            onboarding = onboarding()
            onboarding.start(withPhone = false)
            onboarding.skip()
            shadowOf(Looper.getMainLooper()).idle()
            navigation.navigate(SetupStepsKey)
            disk.complete(Unit)
            runUntil { !onboarding.isEnding && writes > 0 && runBlocking { DataStoreHandling().tvSetupStarted.get() } == isFirst }
            repeat(5) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1)) }
            assertEquals(SetupStepsKey, navigation.backStack.last())
            assertEquals(isFirst, runBlocking { DataStoreHandling().tvSetupStarted.get() })
        }
        otakuDataStore = stored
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
