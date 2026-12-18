package com.programmersbox.kmpuiviews.presentation.releasenotes.update

import androidx.lifecycle.ViewModelStore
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
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class WhatsNewAfterUpdateViewModelTest {

    private val viewModelStore = ViewModelStore()
    private val mainThread = newSingleThreadContext("whats-new-main")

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

    private fun markdown(newCount: Int = 2) = buildString {
        appendLine("# Changelog")
        appendLine()
        appendLine("## [Unreleased]")
        appendLine()
        appendLine("## Shared (all apps)")
        appendLine()
        appendLine("### All Platforms")
        appendLine()
        appendLine("#### New Features")
        appendLine()
        repeat(newCount) { appendLine("- **New $it**") }
        appendLine()
        appendLine("#### Improvements")
        appendLine()
        appendLine("- **Better thing**")
        appendLine()
        appendLine("#### Bug Fixes")
        appendLine()
        appendLine("- **Fixed thing**")
        appendLine()
        appendLine("### Desktop")
        appendLine()
        appendLine("#### New Features")
        appendLine()
        appendLine("- **Desktop only**")
        appendLine()
        appendLine("## [34.0.0] - 2026-12-18")
        appendLine()
        appendLine("## Shared (all apps)")
        appendLine()
        appendLine("### All Platforms")
        appendLine()
        appendLine("#### New Features")
        appendLine()
        repeat(newCount) { appendLine("- **New $it**") }
        appendLine()
        appendLine("#### Improvements")
        appendLine()
        appendLine("- **Better thing**")
        appendLine()
        appendLine("#### Bug Fixes")
        appendLine()
        appendLine("- **Fixed thing**")
        appendLine()
        appendLine("### Desktop")
        appendLine()
        appendLine("#### New Features")
        appendLine()
        appendLine("- **Desktop only**")
    }

    private val store = InMemoryReleaseNotesStore()
    private val notes = ReleaseNotesRepository(
        store = store,
        client = HttpClient(MockEngine { respond("", HttpStatusCode.InternalServerError) }),
    )

    private fun viewModel(body: String): WhatsNewAfterUpdateViewModel {
        runBlocking { store.write(SavedReleaseNotes(body, 1L)) }
        return WhatsNewAfterUpdateViewModel(
            notes, ReleaseNotesBuildInfo("MangaWorld", "34.0.0", isPrerelease = false),
        ).also { viewModelStore.put("whats-new", it) }
    }

    private suspend fun WhatsNewAfterUpdateViewModel.loaded() =
        withTimeout(5.seconds) { state.first { it.groups.isNotEmpty() } }

    @Test
    fun showsNewAndImprovedForInstalledVersion() = runBlocking {
        val state = viewModel(markdown()).loaded()
        assertEquals("34.0.0", state.version)
        assertEquals(listOf(ChangeKind.New, ChangeKind.Improved), state.groups.map { it.first })
        assertEquals(2, state.groups[0].second.size)
        assertEquals(1, state.groups[1].second.size)
    }

    @Test
    fun capsAtSixEntries() = runBlocking {
        val state = viewModel(markdown(newCount = 8)).loaded()
        assertEquals(6, state.groups.sumOf { it.second.size })
        assertEquals(ChangeKind.New, state.groups.first().first)
    }

    @Test
    fun duplicateEntriesAreDeduped() = runBlocking {
        val body = markdown().replace("- **New 1**", "- **New 0**")
        val state = viewModel(body).loaded()
        assertEquals(1, state.groups[0].second.size)
    }

    @Test
    fun missingVersionGivesEmptyGroups() = runBlocking {
        val vm = viewModel(markdown())
        vm.loaded() // subscribed, and the notes for 34.0.0 are mapped
        // A newer saved copy without 34.0.0: groups can only go empty by mapping these notes
        store.write(SavedReleaseNotes(markdown().replace("## [34.0.0]", "## [33.0.0]"), 2L))
        notes.loadSaved()
        val state = withTimeout(5.seconds) { vm.state.first { it.groups.isEmpty() } }
        assertEquals(emptyList(), state.groups)
        assertEquals(listOf("Unreleased", "33.0.0"), notes.state.value.versions?.map { it.name })
    }
}
