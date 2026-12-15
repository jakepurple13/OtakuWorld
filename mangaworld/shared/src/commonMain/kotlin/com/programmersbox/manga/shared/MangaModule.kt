package com.programmersbox.manga.shared

import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import com.programmersbox.kmpuiviews.utils.composables.transitions.ChapterOpenMotion
import com.programmersbox.kmpuiviews.utils.composables.transitions.chapterOpenTransition
import com.programmersbox.kmpuiviews.utils.composables.transitions.rememberChapterRevealOrigin
import com.programmersbox.kmpuiviews.di.backupProcessorWithUiInfo
import com.programmersbox.kmpuiviews.presentation.navigation.settingsDetailPaneMetadata
import com.programmersbox.manga.shared.downloads.DownloadRoute
import com.programmersbox.manga.shared.downloads.DownloadScreen
import com.programmersbox.manga.shared.downloads.DownloadViewModel
import com.programmersbox.manga.shared.reader.ReadView
import com.programmersbox.manga.shared.reader.ReadViewModel
import com.programmersbox.manga.shared.settings.ImageLoaderSettings
import com.programmersbox.manga.shared.translate.MangaPageTranslationRoute
import com.programmersbox.manga.shared.translate.MangaPageTranslationScreen
import com.programmersbox.manga.shared.settings.ImageLoaderSettingsRoute
import com.programmersbox.manga.shared.settings.ReaderSettings
import com.programmersbox.manga.shared.settings.ReaderSettingsScreen
import com.programmersbox.manga.shared.settings.readerbar.ReaderBarSettings
import com.programmersbox.manga.shared.settings.readerbar.ReaderBarSettingsRoute
import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.module.dsl.singleOf
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.core.parameter.parametersOf
import org.koin.dsl.module
import org.koin.dsl.navigation3.navigation

@OptIn(ExperimentalAnimationApi::class, ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
fun mangaSharedModule() = module {
    backupProcessorWithUiInfo("manga_settings", ::MangaNewSettingsBackupProcessor)
    singleOf(::ChapterHolder)
    viewModelOf(::ReadViewModel)
    viewModel { DownloadViewModel(get(), get(), get(), getOrNull()) }

    navigation<ReadViewModel.MangaReader>(metadata = ChapterOpenMotion.readerMetadata()) {
        val origin = rememberChapterRevealOrigin(it.mangaUrl ?: it.filePath)
        Box(Modifier.fillMaxSize().chapterOpenTransition(origin, it)) {
            ReadView(
                viewModel = koinViewModel { parametersOf(it) }
            )
        }
    }

    navigation<DownloadRoute> {
        DownloadScreen()
    }

    navigation<ImageLoaderSettingsRoute> {
        ImageLoaderSettings(koinInject())
    }

    navigation<MangaPageTranslationRoute>(metadata = settingsDetailPaneMetadata()) {
        MangaPageTranslationScreen()
    }

    navigation<ReaderSettingsScreen> {
        val navigationActions = koinInject<NavigationActions>()
        ReaderSettings(
            mangaSettingsHandling = koinInject(),
            settingsHandling = koinInject(),
            onReaderBarClick = { navigationActions.navigateTo(ReaderBarSettingsRoute) },
        )
    }

    navigation<ReaderBarSettingsRoute> {
        ReaderBarSettings(koinInject())
    }
}