package com.programmersbox.manga.shared

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import ca.gosyer.appdirs.AppDirs
import com.programmersbox.favoritesdatabase.ItemDatabase
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.BuildType
import com.programmersbox.kmpuiviews.MangaDesktopSettings
import com.programmersbox.kmpuiviews.PlatformFeatures
import com.programmersbox.kmpuiviews.SystemAlerter
import com.programmersbox.kmpuiviews.downloads.DownloadReadMarker
import com.programmersbox.kmpuiviews.presentation.components.settings.CategoryGroupListItem
import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions
import com.programmersbox.kmpuiviews.repository.FavoritesRepository
import com.programmersbox.kmpuiviews.testing.EveryPlatformFeature
import com.programmersbox.kmpuiviews.testing.FakeAuthManager
import com.programmersbox.kmpuiviews.testing.NoPlatformFeature
import com.programmersbox.kmpuiviews.testing.createTestDataStoreHandling
import com.programmersbox.kmpuiviews.testing.createTestItemDatabase
import com.programmersbox.kmpuiviews.testing.createTestNewSettingsHandling
import com.programmersbox.kmpuiviews.utils.AppConfig
import com.programmersbox.kmpuiviews.utils.ComposeSettingsDsl
import com.programmersbox.kmpuiviews.utils.buildTips
import com.programmersbox.manga.shared.downloads.MangaDownloadManager
import com.programmersbox.mangasettings.MangaNewSettingsHandling
import com.programmersbox.sharedcomponents.notify.DesktopNotificationType
import com.programmersbox.sharedcomponents.notify.DesktopNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import java.lang.reflect.Proxy
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class GenericSharedMangaFeaturesTest {
    private val database: ItemDatabase = createTestItemDatabase()

    @AfterTest
    fun tearDown() = database.close()

    private fun manga(features: PlatformFeatures): GenericSharedManga {
        // MangaDesktopSettings reads the store this creates
        createTestDataStoreHandling()
        val settings = createTestNewSettingsHandling()
        val favorites = FavoritesRepository(database.itemDao(), SystemAlerter(), FakeAuthManager(), SourceRepository())
        val downloads = MangaDownloadManager(
            // Cancelled, so it never looks at the real downloads folder
            scope = CoroutineScope(Job().apply { cancel() }),
            mangaDesktopSettings = MangaDesktopSettings(
                AppDirs {
                    appName = "GenericSharedMangaFeaturesTest"
                    appAuthor = "jakepurple13"
                }
            ),
            notifier = object : DesktopNotifier {
                override fun notify(title: String, message: String, type: DesktopNotificationType) = Unit
            },
            readMarker = DownloadReadMarker(favorites, settings),
        )
        val actions = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(NavigationActions::class.java)) { _, _, _ -> null }
        return object : GenericSharedManga(
            mangaSettingsHandling = MangaNewSettingsHandling(FakeMangaSettingsStore()),
            settingsHandling = settings,
            appConfig = AppConfig("Test", BuildType.NoFirebase, isDebug = false),
            navigationActions = actions as NavigationActions,
            mangaDownloadManager = downloads,
            features = features,
        ) {
            override suspend fun chapterOnClick(
                model: KmpChapterModel,
                allChapters: List<KmpChapterModel>,
                infoModel: KmpInfoModel,
                navController: NavigationActions,
                seedColor: Int?,
            ) = Unit

            @Composable
            override fun ProfileIcon(): String = ""
        }
    }

    private fun assertDownloads(features: PlatformFeatures, shown: Boolean) = runComposeUiTest {
        val manga = manga(features)
        val dsl = ComposeSettingsDsl().apply(manga.composeCustomPreferences())
        setContent {
            MaterialTheme { CategoryGroupListItem { apply(dsl.viewSettings) } }
        }
        onNodeWithText("Manga Reader Settings").assertExists()
        assertEquals(shown, onAllNodesWithText("Downloads").fetchSemanticsNodes().isNotEmpty())
        assertEquals(shown, buildTips(dsl.tips).any { it.title == "Swipe a download" })
        assertEquals(shown, manga.supportsBatchDownload)
    }

    @Test
    fun `no Downloads row where nothing can be downloaded`() = assertDownloads(NoPlatformFeature, shown = false)

    @Test
    fun `Downloads row where chapters can be downloaded`() = assertDownloads(EveryPlatformFeature, shown = true)
}
