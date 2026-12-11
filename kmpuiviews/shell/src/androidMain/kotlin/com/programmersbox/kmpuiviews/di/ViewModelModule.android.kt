package com.programmersbox.kmpuiviews.di

import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.navigation.SettingsSceneKey
import com.programmersbox.kmpuiviews.presentation.settings.translationmodels.TranslationModelsScreen
import com.programmersbox.kmpuiviews.screensaver.CoverCarouselViewModel
import com.programmersbox.kmpuiviews.screensaver.CustomListRotationViewModel
import com.programmersbox.kmpuiviews.screensaver.HistoryFeedViewModel
import com.programmersbox.kmpuiviews.screensaver.ScreensaverViewModel
import com.programmersbox.kmpuiviews.screensaver.StatsDashboardViewModel
import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module
import org.koin.dsl.navigation3.navigation

@OptIn(KoinExperimentalAPI::class, ExperimentalMaterial3AdaptiveApi::class)
actual fun platformViewModels(): Module = module {
    viewModelOf(::ScreensaverViewModel)
    viewModelOf(::CoverCarouselViewModel)
    viewModelOf(::HistoryFeedViewModel)
    viewModelOf(::StatsDashboardViewModel)
    viewModelOf(::CustomListRotationViewModel)
    navigation<Screen.Settings.TranslationModels>(metadata = ListDetailSceneStrategy.detailPane(SettingsSceneKey)) { TranslationModelsScreen() }
}