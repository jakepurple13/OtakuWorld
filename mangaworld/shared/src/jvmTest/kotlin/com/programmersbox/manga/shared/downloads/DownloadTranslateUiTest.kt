package com.programmersbox.manga.shared.downloads

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import com.programmersbox.kmpuiviews.ChapterTranslationUiState
import com.programmersbox.kmpuiviews.downloads.DownloadSidecar
import com.programmersbox.kmpuiviews.presentation.components.SelectionTranslateMode
import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.manga.shared.ChapterHolder
import org.koin.compose.KoinApplication
import org.koin.dsl.module
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class DownloadTranslateUiTest {

    private val folder = "/dl/Manga/Ch 1"
    private val pages = listOf(
        DownloadedChapters(
            name = "001.png", id = "1", data = "", assetFileStringUri = "",
            folder = "/dl/Manga", folderName = "Manga", chapterFolder = folder, chapterName = "Ch 1",
        ),
    )
    private val sidecar = DownloadSidecar(chapterUrl = "u", chapterName = "Ch 1", itemUrl = "i", source = "s")

    private fun ComposeUiTest.setBar(
        mode: SelectionTranslateMode,
        onTranslate: (Boolean) -> Unit = {},
        onCancel: () -> Unit = {},
    ) = setContent {
        SelectionBar(
            chapterCount = 2,
            mangaCount = 1,
            allSelected = false,
            enabled = true,
            canMarkRead = true,
            canMarkUnread = true,
            onSelectAll = {},
            onMarkRead = {},
            translateMode = mode,
            onTranslate = onTranslate,
            onCancelTranslate = onCancel,
            onDelete = {},
        )
    }

    private fun ComposeUiTest.setItem(
        states: Map<String, ChapterTranslationUiState>,
        sidecars: Map<String, DownloadSidecar?>,
    ) = setContent {
        val nav = Proxy.newProxyInstance(
            NavigationActions::class.java.classLoader,
            arrayOf(NavigationActions::class.java),
        ) { _, _, _ -> null } as NavigationActions
        KoinApplication(application = { modules(module { single { ChapterHolder() } }) }) {
            CompositionLocalProvider(LocalNavActions provides nav) {
                Item(states, sidecars)
            }
        }
    }

    @Composable
    private fun Item(states: Map<String, ChapterTranslationUiState>, sidecars: Map<String, DownloadSidecar?>) {
        ChapterItem(
            file = mapOf("Manga" to mapOf(folder to pages)).entries.first(),
            onDeleted = {},
            selecting = false,
            selection = emptySet(),
            onSelectionChange = {},
            onStartSelecting = {},
            dissolving = null,
            readStates = emptyMap(),
            filter = DownloadFilter.All,
            onSetRead = { _, _, _ -> },
            translationStates = states,
            sidecars = sidecars,
            canTranslate = true,
            onTranslate = {},
            onCancelTranslate = {},
        )
    }

    @Test
    fun bar_showsTranslateBetweenUnreadAndDelete() = runComposeUiTest {
        setBar(SelectionTranslateMode.Translate)
        val unread = onNodeWithText("Unread").fetchSemanticsNode().boundsInRoot
        val translate = onNodeWithContentDescription("Translate 2 chapters").fetchSemanticsNode().boundsInRoot
        val delete = onNodeWithText("Delete").fetchSemanticsNode().boundsInRoot
        assertTrue(translate.left > unread.right, "translate $translate unread $unread")
        assertTrue(translate.right < delete.left, "translate $translate delete $delete")
    }

    @Test
    fun bar_tap_and_hold() = runComposeUiTest {
        val picks = mutableListOf<Boolean>()
        setBar(SelectionTranslateMode.Translate, onTranslate = { picks += it })
        onNodeWithContentDescription("Translate 2 chapters").performClick()
        onNodeWithContentDescription("Translate 2 chapters").performTouchInput { longClick() }
        assertEquals(listOf(false, true), picks)
    }

    @Test
    fun bar_cancelMode_callsCancel() = runComposeUiTest {
        var cancels = 0
        setBar(SelectionTranslateMode.Cancel, onCancel = { cancels++ })
        onNodeWithContentDescription("Cancel translation").performClick()
        assertEquals(1, cancels)
    }

    @Test
    fun bar_hidden_hasNoTranslateButton() = runComposeUiTest {
        setBar(SelectionTranslateMode.Hidden)
        onNodeWithContentDescription("Translate 2 chapters").assertDoesNotExist()
    }

    @Test
    fun row_showsBadge() = runComposeUiTest {
        setItem(mapOf(folder to ChapterTranslationUiState.Translated("en")), mapOf(folder to sidecar))
        onNodeWithText("Manga").performClick()
        onNodeWithText("EN").assertIsDisplayed()
    }

    @Test
    fun row_showsStatusLine() = runComposeUiTest {
        setItem(mapOf(folder to ChapterTranslationUiState.Queued()), mapOf(folder to sidecar))
        onNodeWithText("Manga").performClick()
        onNodeWithText("Queued").assertIsDisplayed()
    }

    @Test
    fun row_noSidecar_showsTag() = runComposeUiTest {
        setItem(emptyMap(), mapOf(folder to null))
        onNodeWithText("Manga").performClick()
        onNodeWithText("no source info").assertIsDisplayed()
    }

    @Test
    fun header_summarizes() = runComposeUiTest {
        val two = mapOf("a" to pages, "b" to pages)
        setContent {
            val nav = Proxy.newProxyInstance(
                NavigationActions::class.java.classLoader,
                arrayOf(NavigationActions::class.java),
            ) { _, _, _ -> null } as NavigationActions
            KoinApplication(application = { modules(module { single { ChapterHolder() } }) }) {
                CompositionLocalProvider(LocalNavActions provides nav) {
                    ChapterItem(
                        file = mapOf("Manga" to two).entries.first(),
                        onDeleted = {}, selecting = false, selection = emptySet(), onSelectionChange = {},
                        onStartSelecting = {}, dissolving = null, readStates = emptyMap(), filter = DownloadFilter.All,
                        onSetRead = { _, _, _ -> },
                        translationStates = mapOf(
                            "a" to ChapterTranslationUiState.Translated("en"),
                            "b" to ChapterTranslationUiState.Translated("en-US"),
                        ),
                        sidecars = emptyMap(), canTranslate = true, onTranslate = {}, onCancelTranslate = {},
                    )
                }
            }
        }
        onNodeWithText("2 in EN", substring = true).assertIsDisplayed()
    }

    @Test
    fun header_translatingCount() {
        val states = mapOf("a" to ChapterTranslationUiState.Translating(1, 3), "b" to ChapterTranslationUiState.None)
        assertEquals(" · 1 translating", translationHeaderSuffix(listOf("a", "b"), states))
        assertEquals("", translationHeaderSuffix(listOf("b"), states))
    }
}
