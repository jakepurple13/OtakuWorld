package com.programmersbox.manga.shared.downloads

import com.programmersbox.kmpuiviews.ChapterTranslationUiState
import com.programmersbox.kmpuiviews.ChapterTranslationUiState.None
import com.programmersbox.kmpuiviews.ChapterTranslationUiState.Queued
import com.programmersbox.kmpuiviews.ChapterTranslationUiState.Translated
import com.programmersbox.kmpuiviews.ChapterTranslationUiState.Translating
import com.programmersbox.kmpuiviews.ChapterTranslationUiState.WaitingForWifi
import com.programmersbox.kmpuiviews.downloads.DownloadSidecar
import com.programmersbox.kmpuiviews.presentation.components.SelectionTranslateMode
import com.programmersbox.manga.pagetranslate.cache.ChapterStore
import com.programmersbox.manga.pagetranslate.cache.ChapterTranslationInfo
import com.programmersbox.manga.shared.translate.ChapterTranslateProgress
import com.programmersbox.manga.shared.translate.ChapterTranslateRequests
import com.programmersbox.manga.shared.translate.FakeChapterQueue
import com.programmersbox.manga.shared.translate.FakeChapterSetup
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class DownloadTranslateTest {

    private fun sc(url: String, name: String = url, itemUrl: String = "item") =
        DownloadSidecar(chapterUrl = url, chapterName = name, itemUrl = itemUrl, source = "src")

    /** One page of the chapter in [chapterFolder] of the title folder [title]. */
    private fun page(title: String, chapterFolder: String) = DownloadedChapters(
        name = title,
        id = "$chapterFolder/1.png",
        data = "$chapterFolder/1.png",
        assetFileStringUri = "$chapterFolder/1.png",
        folder = "/root/$title",
        folderName = title,
        chapterFolder = chapterFolder,
        chapterName = File(chapterFolder).name,
    )

    private fun requests(scope: TestScope, queue: FakeChapterQueue) = ChapterTranslateRequests(
        queue = queue,
        setup = FakeChapterSetup(),
        notifier = DefaultInAppNotifier(scope.backgroundScope),
        scope = scope.backgroundScope,
        io = StandardTestDispatcher(scope.testScheduler),
    )

    @Test
    fun translateSelected_groupsByTitle_skipsNoSidecar() {
        val downloaded = mapOf(
            "/root/A" to mapOf(
                "/root/A/c1" to listOf(page("A", "/root/A/c1")),
                "/root/A/c2" to listOf(page("A", "/root/A/c2")),
            ),
            "/root/B" to mapOf("/root/B/c3" to listOf(page("B", "/root/B/c3"))),
        )
        val sidecars = mapOf(
            "/root/A/c1" to sc("u1", "Chapter 1", "ia"),
            "/root/A/c2" to null,
            "/root/B/c3" to sc("u3", "Chapter 3", "ib"),
        )

        val plan = planTranslate(setOf("/root/A/c1", "/root/A/c2", "/root/B/c3"), downloaded, sidecars)

        assertEquals(1, plan.skippedNoSource)
        assertEquals(listOf("A" to "ia", "B" to "ib"), plan.groups.map { it.mangaTitle to it.itemUrl })
        assertEquals(
            listOf(listOf(listOf("Chapter 1", "u1", "", "ia")), listOf(listOf("Chapter 3", "u3", "", "ib"))),
            plan.groups.map { g -> g.chapters.map { listOf(it.name, it.url, it.uploaded, it.sourceUrl) } },
        )
        assertEquals(listOf<Any>(DownloadedChapterSource), plan.groups.flatMap { g -> g.chapters.map { it.source } }.distinct())
    }

    @Test
    fun plan_chapterNameMatchesFolderLookup() {
        val folder = "/root/A/" + "Ch. 4: Start?".sanitize()
        val plan = planTranslate(
            setOf(folder),
            mapOf("/root/A" to mapOf(folder to listOf(page("A", folder)))),
            mapOf(folder to sc("u4", "Ch. 4: Start?")),
        )
        val chapter = plan.groups.single().chapters.single()
        assertEquals("Ch. 4: Start?", chapter.name)
        assertEquals(File(folder).name, chapter.name.sanitize())
    }

    @Test
    fun mode_cancelWhenAllRunning_translateOtherwise() {
        val sidecars = mapOf("a" to sc("ua"), "b" to sc("ub"), "c" to null)
        val selection = setOf("a", "b", "c")
        val running = mapOf<String, ChapterTranslationUiState>("a" to Translating(1, 4), "b" to Queued())
        assertEquals(SelectionTranslateMode.Cancel, selectionTranslateMode(selection, sidecars, running, available = true))
        assertEquals(
            SelectionTranslateMode.Cancel,
            selectionTranslateMode(selection, sidecars, running + ("b" to WaitingForWifi()), available = true),
        )
        assertEquals(
            SelectionTranslateMode.Translate,
            selectionTranslateMode(selection, sidecars, running + ("b" to None), available = true),
        )
        assertEquals(SelectionTranslateMode.Hidden, selectionTranslateMode(selection, sidecars, running, available = false))
    }

    @Test
    fun delete_cancelsTranslationFirst() = runTest {
        val queue = FakeChapterQueue()
        queue.rows.value = listOf(ChapterTranslateProgress("u1", "Chapter 1", "A", Translating(1, 4)))
        val requests = requests(this, queue)
        val chapters = listOf(listOf(page("A", "/root/A/c1")), listOf(page("A", "/root/A/c2")))

        cancelThenDelete(
            chapters = chapters,
            sidecars = mapOf("/root/A/c1" to sc("u1"), "/root/A/c2" to null),
            translation = requests,
            delete = { queue.events += "delete:${it.chapterFolder}" },
        )

        assertEquals(listOf("cancel:u1", "delete:/root/A/c1", "delete:/root/A/c2"), queue.events)
    }

    @Test
    fun folderStates_mapsQueueAndStore() = runTest {
        val root = createTempDirectory("folderStates").toFile().apply { deleteOnExit() }
        fun store(name: String, target: String) = ChapterStore(File(root, name).path).run {
            begin(ChapterTranslationInfo(chapterUrl = name, itemUrl = "i", source = "ja", target = target, pages = 1))
            finish(emptyList())
        }
        val folder1 = File(root, "c1").apply { mkdirs() }.path
        val folder2 = File(root, "c2").apply { mkdirs() }.path
        store("c2", "en")
        val queue = FakeChapterQueue()
        queue.rows.value = listOf(ChapterTranslateProgress("url1", "Chapter 1", "A", Translating(1, 4)))
        val folders = MutableStateFlow(mapOf("url1" to folder1, "url2" to folder2))
        var latest: Map<String, ChapterTranslationUiState> = emptyMap()
        requests(this, queue).observeFolderStates(folders).onEach { latest = it }.launchIn(backgroundScope)
        runCurrent()

        assertEquals(mapOf("url1" to Translating(1, 4), "url2" to Translated("en")), latest)

        // A row turning Succeeded reads the stores again: a finished row defers to the store.
        store("c1", "fr")
        queue.rows.value = listOf(ChapterTranslateProgress("url1", "Chapter 1", "A", Translated("fr")))
        runCurrent()
        assertEquals(mapOf("url1" to Translated("fr"), "url2" to Translated("en")), latest)

        // A deleted folder drops out when the folder map changes.
        folders.value = mapOf("url2" to folder2)
        runCurrent()
        assertEquals(mapOf("url2" to Translated("en")), latest)
    }
}
