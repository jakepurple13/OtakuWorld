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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.newSingleThreadContext
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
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

    private fun repo(store: InMemoryReleaseNotesStore, ok: Boolean) = ReleaseNotesRepository(
        store = store,
        client = HttpClient(MockEngine {
            if (ok) respond(markdown, HttpStatusCode.OK) else respond("", HttpStatusCode.InternalServerError)
        }),
    )

    private val info = ReleaseNotesBuildInfo("MangaWorld", "33.1.0", isPrerelease = false)

    private fun viewModel(repository: ReleaseNotesRepository) =
        ReleaseNotesViewModel(repository, info).also { viewModelStore.put("list", it) }

    @Test
    fun firstOpenFetchesWhenNothingSaved() = runBlocking {
        val vm = viewModel(repo(InMemoryReleaseNotesStore(), ok = true))
        val state = vm.state.first { !it.isFirstLoad }
        assertEquals(listOf("Unreleased", "33.1.0"), state.cards.map { it.name })
        assertFalse(state.loadFailed)
    }

    @Test
    fun firstOpenFailureShowsLoadFailed() = runBlocking {
        val vm = viewModel(repo(InMemoryReleaseNotesStore(), ok = false))
        vm.messages.test {
            val state = vm.state.first { !it.isFirstLoad }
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
        val before = vm.state.first { !it.isFirstLoad }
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
        val state = vm.state.first { !it.isFirstLoad }
        assertEquals(listOf("33.1.0"), state.cards.filter { it.isInstalled }.map { it.name })
    }

    @Test
    fun detailTabsHideEmptyKinds() = runBlocking {
        val store = InMemoryReleaseNotesStore().apply { write(SavedReleaseNotes(markdown, 1L)) }
        val detailVm = ReleaseNotesDetailViewModel("Unreleased", repo(store, ok = false), info)
            .also { viewModelStore.put("detail", it) }
        val detail = detailVm.detail.first { it != null }
        assertNotNull(detail)
        assertEquals(
            listOf(null to 4, ChangeKind.New to 2, ChangeKind.Fixed to 2),
            detail.tabs.map { it.kind to it.count },
        )
    }
}
