package com.programmersbox.kmpuiviews.presentation.details

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.remember
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.kmpmodels.ExampleService
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpuiviews.PlatformFeatures
import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions
import com.programmersbox.kmpuiviews.testing.EveryPlatformFeature
import com.programmersbox.kmpuiviews.testing.NoPlatformFeature
import com.programmersbox.kmpuiviews.testing.createTestNewSettingsHandling
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import java.lang.reflect.Proxy
import kotlin.test.Test

/** What Details leaves out on a platform that can't do it. */
@OptIn(ExperimentalTestApi::class, ExperimentalMaterial3Api::class)
class PlatformFeaturesDetailsTest {
    private val service = ExampleService()

    private val chapter = KmpChapterModel(
        name = "Chapter 1",
        url = "https://example.com/1",
        uploaded = "",
        sourceUrl = "https://example.com/",
        source = service,
    )

    private val info = KmpInfoModel(
        title = "Starlight Witch",
        description = "",
        url = "https://example.com/",
        imageUrl = "",
        chapters = listOf(chapter),
        genres = emptyList(),
        alternativeNames = emptyList(),
        source = service,
    )

    private val actions = DetailsActions(
        onClick = {},
        onDownload = {},
        onDeleteDownload = {},
        shareChapter = {},
        markAsRead = { _, _ -> },
        favoriteAction = {},
        notifyChange = {},
        globalSearch = {},
        addToList = { false },
        addToSaved = {},
        removeFromSaved = {},
        rereadClick = {},
        selection = ChapterSelectionActions(selectedUrls = setOf(chapter.url), supportsBatchDownload = true),
    )

    private inline fun <reified T> proxy() = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(T::class.java)) { _, _, _ -> null } as T

    private fun ComposeUiTest.showToolbar(features: PlatformFeatures) = setContent {
        MaterialTheme {
            ChapterSelectionToolbarHost(
                visible = true,
                chapters = listOf(chapter),
                read = emptyList(),
                detailsActions = actions,
                downloadStates = emptyMap(),
                canDownload = true,
                notifier = proxy<InAppNotifier>(),
                features = features,
            )
        }
    }

    @Test
    fun `selected chapters have no download action without downloads`() = runComposeUiTest {
        showToolbar(NoPlatformFeature)
        onNodeWithContentDescription("Bookmark").assertExists()
        onNodeWithContentDescription("Download").assertDoesNotExist()
    }

    @Test
    fun `selected chapters have a download action with downloads`() = runComposeUiTest {
        showToolbar(EveryPlatformFeature)
        onNodeWithContentDescription("Download").assertExists()
    }

    private fun ComposeUiTest.showFabMenu(features: PlatformFeatures) {
        val koinModule = module { single<NewSettingsHandling> { createTestNewSettingsHandling() } }
        setContent {
            KoinIsolatedContext(remember { koinApplication { modules(koinModule) } }) {
                MaterialTheme {
                    DetailFloatingActionButtonMenu(
                        navController = proxy<NavigationActions>(),
                        fabMenuExpanded = true,
                        onFabMenuExpandedChange = {},
                        isVisible = true,
                        onShowLists = {},
                        info = info,
                        removeFromSaved = {},
                        addToSaved = {},
                        isSaved = false,
                        canNotify = true,
                        notifyAction = {},
                        isFavorite = true,
                        onFavoriteClick = {},
                        features = features,
                    )
                }
            }
        }
    }

    @Test
    fun `the menu has no update check without chapter notifications`() = runComposeUiTest {
        showFabMenu(NoPlatformFeature)
        onNodeWithText("Save for Later", ignoreCase = true).assertExists()
        onNodeWithText("Check for updates", ignoreCase = true).assertDoesNotExist()
    }

    @Test
    fun `the menu has an update check with chapter notifications`() = runComposeUiTest {
        showFabMenu(EveryPlatformFeature)
        waitUntil(timeoutMillis = 5_000) {
            onAllNodes(hasText("Check for updates", ignoreCase = true)).fetchSemanticsNodes().isNotEmpty()
        }
    }
}
