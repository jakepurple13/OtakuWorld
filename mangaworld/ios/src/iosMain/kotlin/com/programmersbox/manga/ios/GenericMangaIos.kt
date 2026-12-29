package com.programmersbox.manga.ios

import androidx.compose.runtime.Composable
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpuiviews.PlatformGenericInfo
import com.programmersbox.kmpuiviews.domain.AppUpdate
import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions
import com.programmersbox.kmpuiviews.utils.AppConfig
import com.programmersbox.manga.shared.ChapterHolder
import com.programmersbox.manga.shared.GenericSharedManga
import com.programmersbox.manga.shared.downloads.MangaDownloadManager
import com.programmersbox.manga.shared.reader.ReadViewModel
import com.programmersbox.mangasettings.MangaNewSettingsHandling

class GenericMangaIos(
    private val chapterHolder: ChapterHolder,
    settingsHandling: NewSettingsHandling,
    mangaSettingsHandling: MangaNewSettingsHandling,
    appConfig: AppConfig,
    navigationActions: NavigationActions,
    mangaDownloadManager: MangaDownloadManager,
) : GenericSharedManga(
    settingsHandling = settingsHandling,
    mangaSettingsHandling = mangaSettingsHandling,
    appConfig = appConfig,
    navigationActions = navigationActions,
    mangaDownloadManager = mangaDownloadManager,
), PlatformGenericInfo {

    override val apkString: AppUpdate.AppUpdates.() -> String? = { "" }

    override suspend fun chapterOnClick(
        model: KmpChapterModel,
        allChapters: List<KmpChapterModel>,
        infoModel: KmpInfoModel,
        navController: NavigationActions,
        seedColor: Int?,
    ) {
        chapterHolder.chapters = allChapters
        chapterHolder.chapterModel = model
        ReadViewModel.navigateToMangaReader(
            navController,
            infoModel.title,
            model.url,
            model.sourceUrl,
            seedColor = seedColor
        )
    }

    @Composable
    override fun ProfileIcon(): String = ""
}
