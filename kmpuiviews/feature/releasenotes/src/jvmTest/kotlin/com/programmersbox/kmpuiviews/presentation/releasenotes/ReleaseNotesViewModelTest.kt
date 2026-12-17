package com.programmersbox.kmpuiviews.presentation.releasenotes

import androidx.lifecycle.ViewModelStore
import app.cash.turbine.test
import com.programmersbox.kmpuiviews.releasenotes.ChangeKind
import com.programmersbox.kmpuiviews.releasenotes.InMemoryReleaseNotesStore
import com.programmersbox.kmpuiviews.releasenotes.ReleaseNotesBuildInfo
import com.programmersbox.kmpuiviews.releasenotes.ReleaseNotesRepository
import com.programmersbox.kmpuiviews.releasenotes.SavedReleaseNotes
import com.programmersbox.kmpuiviews.testing.clearAndJoin
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeout
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.newSingleThreadContext
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ReleaseNotesViewModelTest {

    private val markdown = """
        # Changelog

        ## [Unreleased]

        ## Shared (all apps)

        ### All Platforms

        #### New Features

        - **Shiny** thing
        - **Second** thing

        #### Bug Fixes

        - **Fixed A**
        - **Fixed B**

        ## [33.1.0] - 2026-11-12

        ### All Platforms

        #### Bug Fixes

        - **Old fix**
    """.trimIndent()

    private val viewModelStore = ViewModelStore()
    private val mainThread = newSingleThreadContext("release-notes-main")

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

    private fun repo(store: InMemoryReleaseNotesStore, ok: Boolean, body: String = markdown) = ReleaseNotesRepository(
        store = store,
        client = HttpClient(MockEngine {
            if (ok) respond(body, HttpStatusCode.OK) else respond("", HttpStatusCode.InternalServerError)
        }),
    )

    private suspend fun ReleaseNotesViewModel.awaitLoaded() =
        withTimeout(5.seconds) { state.first { !it.isFirstLoad } }

    private val info = ReleaseNotesBuildInfo("MangaWorld", "33.1.0", isPrerelease = false)

    private fun viewModel(repository: ReleaseNotesRepository) =
        ReleaseNotesViewModel(repository, info).also { viewModelStore.put("list", it) }

    @Test
    fun firstOpenFetchesWhenNothingSaved() = runBlocking {
        val vm = viewModel(repo(InMemoryReleaseNotesStore(), ok = true))
        val state = vm.awaitLoaded()
        assertEquals(listOf("Unreleased", "33.1.0"), state.cards.map { it.name })
        assertFalse(state.loadFailed)
    }

    @Test
    fun firstOpenFailureShowsLoadFailed() = runBlocking {
        val vm = viewModel(repo(InMemoryReleaseNotesStore(), ok = false))
        vm.messages.test {
            val state = vm.awaitLoaded()
            assertTrue(state.loadFailed)
            assertTrue(state.cards.isEmpty())
            expectNoEvents()
        }
    }

    @Test
    fun refreshFailureWithSavedEmitsMessage() = runBlocking {
        val store = InMemoryReleaseNotesStore().apply {
            write(SavedReleaseNotes(markdown, 1L))
        }
        val vm = viewModel(repo(store, ok = false))
        val before = vm.awaitLoaded()
        assertEquals(2, before.cards.size)
        vm.messages.test {
            vm.refresh()
            assertEquals(ReleaseNotesMessage.RefreshFailed, awaitItem())
        }
        assertEquals(before.cards, vm.state.value.cards)
        assertFalse(vm.state.value.loadFailed)
    }

    @Test
    fun cardsMarkInstalled() = runBlocking {
        val vm = viewModel(repo(InMemoryReleaseNotesStore(), ok = true))
        val state = vm.awaitLoaded()
        assertEquals(listOf("33.1.0"), state.cards.filter { it.isInstalled }.map { it.name })
    }

    private suspend fun ReleaseNotesDetailViewModel.awaitSettled() =
        withTimeout(5.seconds) { detail.first { it != DetailState.Loading } }

    private fun detailViewModel(version: String, repository: ReleaseNotesRepository) =
        ReleaseNotesDetailViewModel(version, repository, info).also { viewModelStore.put("detail", it) }

    @Test
    fun detailUnknownVersionWithSavedIsNotFound() = runBlocking {
        val store = InMemoryReleaseNotesStore().apply { write(SavedReleaseNotes(markdown, 1L)) }
        val vm = detailViewModel("99.0.0", repo(store, ok = false))
        assertEquals(DetailState.NotFound, vm.awaitSettled())
    }

    @Test
    fun detailNothingSavedAndFetchFailsIsNotFound() = runBlocking {
        val vm = detailViewModel("33.1.0", repo(InMemoryReleaseNotesStore(), ok = false))
        assertEquals(DetailState.NotFound, vm.awaitSettled())
    }

    @Test
    fun detailNothingSavedAndFetchSucceedsIsLoaded() = runBlocking {
        val vm = detailViewModel("33.1.0", repo(InMemoryReleaseNotesStore(), ok = true))
        val state = vm.awaitSettled()
        assertTrue(state is DetailState.Loaded)
        assertEquals("33.1.0", state.detail.version.name)
    }

    @Test
    fun detailTabsHideEmptyKinds() = runBlocking {
        val withOther = """
            ## [Unreleased]

            ## Shared (all apps)

            ### All Platforms

            #### New Features

            - **Shiny** thing

            #### Bug Fixes

            - **Fixed A**
            - **Fixed B**

            #### Misc

            - **Loose** thing
        """.trimIndent()
        val store = InMemoryReleaseNotesStore().apply { write(SavedReleaseNotes(withOther, 1L)) }
        val detailVm = detailViewModel("Unreleased", repo(store, ok = false))
        val detail = (detailVm.awaitSettled() as DetailState.Loaded).detail
        assertEquals(
            listOf(null to 4, ChangeKind.New to 1, ChangeKind.Fixed to 2),
            detail.tabs.map { it.kind to it.count },
        )
    }

    @Test
    fun checkedLabelMovesWithClockTicks() = runBlocking {
        val store = InMemoryReleaseNotesStore().apply { write(SavedReleaseNotes(markdown, 0L)) }
        var nowMillis = 10_000L
        val clock = object : Clock {
            override fun now() = Instant.fromEpochMilliseconds(nowMillis)
        }
        val ticks = MutableStateFlow(0)
        val vm = ReleaseNotesViewModel(
            repo(store, ok = false), info, clock, ticks.map { },
        ).also { viewModelStore.put("list", it) }
        vm.state.test {
            // Collecting runs the combine; wait for the saved copy to be derived.
            var s = awaitItem()
            while (s.isFirstLoad || s.cards.isEmpty()) s = awaitItem()
            assertEquals(CheckedLabel.JustNow, s.checked)
            nowMillis = 5 * 60_000L
            ticks.value = 1
            assertEquals(CheckedLabel.Minutes(5), awaitItem().checked)
        }
    }
}
