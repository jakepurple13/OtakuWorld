package com.programmersbox.manga.shared.translate

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import com.programmersbox.kmpuiviews.presentation.components.BackButton
import com.programmersbox.kmpuiviews.presentation.components.OtakuScaffold
import com.programmersbox.kmpuiviews.presentation.components.plus
import com.programmersbox.manga.shared.translate.readers.AddReaderDialog
import com.programmersbox.manga.shared.translate.readers.AddReaderFlow
import com.programmersbox.manga.shared.translate.readers.UserReadersViewModel
import com.programmersbox.sharedcomponents.components.HideNavBarWhileOnScreen
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/** Settings > Translation > Manga page translation. */
@Serializable
data object MangaPageTranslationRoute : NavKey

/** The add-reader steps cover this page, so the nav bar hidden here stays hidden for them. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MangaPageTranslationScreen() {
    HideNavBarWhileOnScreen()
    val section = koinInject<PageTranslationSettingsSection>()
    val readersVm = koinViewModel<UserReadersViewModel>()
    val readers by readersVm.state.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize()) {
        OtakuScaffold(
            topBar = {
                TopAppBar(
                    title = { Text("Manga page translation") },
                    navigationIcon = { BackButton() },
                )
            },
            contentWindowInsets = ScaffoldDefaults.contentWindowInsets,
        ) { padding ->
            section.Content(padding + PaddingValues(horizontal = 16.dp), readers, readersVm)
        }
        if (section.table) AddReaderDialog(readers, readersVm, onDismiss = readersVm::cancel) else AddReaderFlow(readers, readersVm)
    }
}
