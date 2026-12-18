package com.programmersbox.kmpuiviews.presentation.releasenotes.update

import androidx.lifecycle.ViewModelStore
import com.programmersbox.kmpuiviews.domain.AppUpdate
import com.programmersbox.kmpuiviews.domain.AppUpdateCheck
import com.programmersbox.kmpuiviews.domain.AppUpdateRepository
import com.programmersbox.kmpuiviews.domain.AppUpdateStatusStore
import com.programmersbox.kmpuiviews.releasenotes.InMemoryReleaseNotesStore
import com.programmersbox.kmpuiviews.releasenotes.ReleaseNotesBuildInfo
import com.programmersbox.kmpuiviews.releasenotes.ReleaseNotesRepository
import com.programmersbox.kmpuiviews.testing.FakeDownloadStateInterface
import com.programmersbox.kmpuiviews.testing.FakeKmpGenericInfo
import com.programmersbox.kmpuiviews.testing.FixedClock
import com.programmersbox.kmpuiviews.testing.clearAndJoin
import com.programmersbox.kmpuiviews.testing.createTestDataStoreHandling
import com.programmersbox.kmpuiviews.utils.DownloadAndInstallStatus
import com.programmersbox.kmpuiviews.utils.InstallErrorReason
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.newSingleThreadContext
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class AppUpdateViewModelTest {

    private val viewModelStore = ViewModelStore()
    private val mainThread = newSingleThreadContext("app-update-main")

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(mainThread)
    }

    @AfterTest
    fun tearDown() {
        viewModelStore.clearAndJoin()
        Dispatchers.resetMain()
        mainThread.close()
    }

    private fun updates(version: String) = AppUpdate.AppUpdates(
        updateVersion = null,
        updateRealVersion = version,
        updateUrl = "https://example.com/",
        mangaFile = "manga.apk",
        animeFile = null,
        novelFile = null,
        animetvFile = null,
        otakumanagerFile = null,
        mangaNoFirebaseFile = null,
        animeNoFirebaseFile = null,
        novelNoFirebaseFile = null,
        animetvNoFirebaseFile = null,
        mangaNoCloudFile = null,
        animeNoCloudFile = null,
        novelNoCloudFile = null,
        animetvNoCloudFile = null,
    )

    private class Fixture(installed: String) {
        val client = HttpClient(MockEngine { respond("", HttpStatusCode.OK, headers = headersOf("Content-Length", "1234")) })
        val store = AppUpdateStatusStore()
        val downloads = FakeDownloadStateInterface()
        val info = ReleaseNotesBuildInfo("MangaWorld", installed, isPrerelease = false)
    }

    private fun viewModel(
        offered: String? = "34.0.0",
        installed: String = "33.1.0",
        startDownload: Boolean = false,
        fixture: Fixture = Fixture(installed),
        notesClient: HttpClient = HttpClient(MockEngine { respond("", HttpStatusCode.InternalServerError) }),
    ): Pair<AppUpdateViewModel, Fixture> {
        val repository = AppUpdateRepository(
            appUpdateCheck = AppUpdateCheck(),
            dataStoreHandling = createTestDataStoreHandling(),
            installedVersion = { installed },
            clock = FixedClock(Instant.fromEpochMilliseconds(10_000)),
            fetch = { offered?.let(::updates) },
            client = fixture.client,
        )
        val notes = ReleaseNotesRepository(
            store = InMemoryReleaseNotesStore(),
            client = notesClient,
        )
        val vm = AppUpdateViewModel(
            startDownload, repository, notes, fixture.store, fixture.downloads, FakeKmpGenericInfo(), fixture.info,
        ).also { viewModelStore.put("update", it) }
        return vm to fixture
    }

    private val url = "https://example.com/null"

    private suspend fun AppUpdateViewModel.await(predicate: (AppUpdateUiState) -> Boolean) =
        withTimeout(5.seconds) { state.first(predicate) }

    private suspend fun awaitCalls(f: Fixture, predicate: (List<String>) -> Boolean) = withTimeout(5.seconds) {
        while (!predicate(f.downloads.calls.toList())) delay(10)
    }

    @Test
    fun downloadEnqueuesAppUpdateWork() = runBlocking {
        val (vm, f) = viewModel()
        vm.await { it.offeredVersion != null }
        vm.download()
        awaitCalls(f) { it.any { c -> c.startsWith("download:") } }
        assertEquals(listOf("download:$url"), f.downloads.calls)
    }

    @Test
    fun storeStatusDrivesPhase() = runBlocking {
        val (vm, f) = viewModel()
        vm.await { it.offeredVersion != null }
        f.store.update(url, DownloadAndInstallStatus.Downloading(.4f))
        assertEquals(UpdatePhase.Downloading(.4f), vm.await { it.phase is UpdatePhase.Downloading }.phase)
        f.store.update(url, DownloadAndInstallStatus.PendingUserAction)
        assertEquals(UpdatePhase.WaitingForConfirmation, vm.await { it.phase == UpdatePhase.WaitingForConfirmation }.phase)
    }

    @Test
    fun cancelReturnsToIdle() = runBlocking {
        val (vm, f) = viewModel()
        vm.await { it.offeredVersion != null }
        vm.download()
        f.store.update(url, DownloadAndInstallStatus.Error(InstallErrorReason.UNKNOWN, "x"))
        vm.cancelDownload()
        assertEquals(UpdatePhase.Idle, vm.await { it.phase == UpdatePhase.Idle }.phase)
        awaitCalls(f) { "cancel:$url" in it }
    }

    @Test
    fun startDownloadFlagDownloadsOnce() = runBlocking {
        val (vm, f) = viewModel(startDownload = true)
        vm.await { it.offeredVersion != null }
        awaitCalls(f) { it.any { c -> c.startsWith("download:") } }
        vm.check()
        vm.await { !it.isChecking }
        assertEquals(1, f.downloads.calls.count { it.startsWith("download:") })
    }

    @Test
    fun upToDateWhenNoOffer() = runBlocking {
        val (vm, _) = viewModel(offered = "33.1.0")
        val s = vm.await { it.phase == UpdatePhase.UpToDate }
        assertNull(s.offeredVersion)
    }

    @Test
    fun failedFirstCheckShowsCheckFailed() = runBlocking {
        val (vm, _) = viewModel(offered = null)
        val s = vm.await { it.phase == UpdatePhase.CheckFailed }
        assertNull(s.offeredVersion)
    }

    @Test
    fun skipMarksSkippedAndUndo() = runBlocking {
        val (vm, _) = viewModel()
        vm.await { it.offeredVersion != null }
        vm.skip()
        assertTrue(vm.await { it.skipped }.skipped)
        vm.undoSkip()
        assertEquals(false, vm.await { !it.skipped }.skipped)
    }

    @Test
    fun initialPhaseIsCheckingNotUpToDate() = runBlocking {
        val (vm, _) = viewModel(offered = "33.1.0")
        assertEquals(UpdatePhase.Checking, vm.state.value.phase)
    }

    @Test
    fun sizeComesFromHead() = runBlocking {
        val (vm, _) = viewModel()
        assertEquals(1234L, vm.await { it.sizeBytes != null }.sizeBytes)
    }

    @Test
    fun refreshesNotesWhenOfferedVersionMissing() = runBlocking {
        val changelog = buildString {
            appendLine("# Changelog")
            appendLine()
            appendLine("## [34.0.0] - 2026-12-18")
            appendLine()
            appendLine("## Shared (all apps)")
            appendLine()
            appendLine("### All Platforms")
            appendLine()
            appendLine("#### New Features")
            appendLine()
            appendLine("- **Fresh notes**")
        }
        val (vm, _) = viewModel(notesClient = HttpClient(MockEngine { respond(changelog, HttpStatusCode.OK) }))
        assertEquals("34.0.0", vm.await { it.notesAvailable }.notes.first().name)
    }
}
