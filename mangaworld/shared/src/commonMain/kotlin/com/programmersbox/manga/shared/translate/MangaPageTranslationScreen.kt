package com.programmersbox.manga.shared.translate

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import com.programmersbox.kmpuiviews.presentation.components.BackButton
import com.programmersbox.kmpuiviews.presentation.components.OtakuScaffold
import com.programmersbox.sharedcomponents.components.HideNavBarWhileOnScreen
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject

/** Settings > Translation > Manga page translation. */
@Serializable
data object MangaPageTranslationRoute : NavKey

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MangaPageTranslationScreen() {
    HideNavBarWhileOnScreen()
    val section = koinInject<PageTranslationSettingsSection>()
    OtakuScaffold(
        topBar = {
            TopAppBar(
                title = { Text("Manga page translation") },
                navigationIcon = { BackButton() },
            )
        },
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets,
    ) { padding ->
        section.Content(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(padding)
                .padding(horizontal = 16.dp)
                .fillMaxWidth()
        )
    }
}
