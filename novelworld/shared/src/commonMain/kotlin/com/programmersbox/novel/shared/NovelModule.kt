package com.programmersbox.novel.shared

import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.utils.composables.transitions.ChapterOpenMotion
import com.programmersbox.kmpuiviews.utils.composables.transitions.chapterOpenTransition
import com.programmersbox.kmpuiviews.utils.composables.transitions.rememberChapterRevealOrigin
import com.programmersbox.novel.shared.reader.NovelReadView
import com.programmersbox.novel.shared.reader.ReadViewModel
import com.programmersbox.novel.shared.settings.PluginSettingsScreen
import com.programmersbox.novel.shared.settings.PluginSettingsStore
import com.programmersbox.novel.shared.settings.PluginSettingsViewModel
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.module.Module
import org.koin.core.module.dsl.singleOf
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.core.parameter.parametersOf
import org.koin.dsl.module
import org.koin.dsl.navigation3.navigation

@OptIn(ExperimentalAnimationApi::class, ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
fun novelSharedModule(): Module = module {
    singleOf(::ChapterHolder)
    viewModel { (reader: ReadViewModel.NovelReader) ->
        // Without a factory (iOS) the reader has no translation
        ReadViewModel(reader, get(), get(), get(), get(), get(), get(), translationFactory = getOrNull())
    }
    navigation<ReadViewModel.NovelReader>(metadata = ChapterOpenMotion.readerMetadata()) {
        val origin = rememberChapterRevealOrigin(it.novelUrl)
        Box(Modifier.fillMaxSize().chapterOpenTransition(origin, it)) {
            NovelReadView(
                viewModel = koinViewModel { parametersOf(it) }
            )
        }
    }
    single { PluginSettingsStore(access = getOrNull(), notifier = get()) }
    viewModelOf(::PluginSettingsViewModel)
    navigation<Screen.SourcePreferences> { PluginSettingsScreen(it.serviceName) }
}
