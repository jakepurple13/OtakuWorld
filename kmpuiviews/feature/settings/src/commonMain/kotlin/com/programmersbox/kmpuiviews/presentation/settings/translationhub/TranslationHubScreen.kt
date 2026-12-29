package com.programmersbox.kmpuiviews.presentation.settings.translationhub

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.programmersbox.datastore.ChapterLanguageMode
import com.programmersbox.kmpuiviews.PlatformFeatures
import com.programmersbox.kmpuiviews.platformFeatures
import com.programmersbox.kmpuiviews.presentation.components.settings.CategoryGroupListItem
import com.programmersbox.kmpuiviews.presentation.components.settings.SettingsScaffold
import com.programmersbox.kmpuiviews.presentation.settings.translationmodels.LanguagePicker
import com.programmersbox.kmpuiviews.translation.TranslationHubOptions
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.kmpuiviews.presentation.components.OtakuScaffold
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.IconButton
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.TopAppBar
import org.jetbrains.compose.resources.stringResource
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.translation_translate_into
import com.programmersbox.sharedcomponents.components.HideNavBarWhileOnScreen
import org.koin.compose.getKoin
import org.koin.compose.viewmodel.koinViewModel

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalComposeUiApi::class)
@Composable
fun TranslationHubScreen(
    vm: TranslationHubViewModel = koinViewModel(),
    features: PlatformFeatures = platformFeatures,
) {
    HideNavBarWhileOnScreen()
    val state by vm.state.collectAsStateWithLifecycle()
    val navActions = LocalNavActions.current
    val options = getKoin().getOrNull<TranslationHubOptions>() ?: TranslationHubOptions()

    var pickerOpen by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    BackHandler(enabled = pickerOpen) { pickerOpen = false }

    AnimatedContent(targetState = pickerOpen, label = "hubPicker") { picking ->
        if (picking) {
            val languages = remember(query, state.models) {
                state.models.filter {
                    query.isBlank() ||
                            it.language.englishName.contains(query.trim(), ignoreCase = true) ||
                            it.language.nativeName.contains(query.trim(), ignoreCase = true)
                }
            }
            OtakuScaffold(
                topBar = {
                    TopAppBar(
                        title = { Text(stringResource(Res.string.translation_translate_into)) },
                        navigationIcon = {
                            IconButton(onClick = { pickerOpen = false }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, null)
                            }
                        },
                    )
                },
                contentWindowInsets = ScaffoldDefaults.contentWindowInsets,
            ) { padding ->
                LanguagePicker(
                    languages = languages,
                    targetCode = state.target.code,
                    query = query,
                    onQueryChange = { query = it },
                    onPick = {
                        vm.setTarget(it)
                        pickerOpen = false
                    },
                    contentPadding = padding,
                    showDownloadNote = state.downloadsOnPick,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        } else {
            SettingsScaffold(
                title = "Translation",
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (options.chapterLanguageMode) {
                    SectionLabel("Chapter translation")
                    Column(Modifier.padding(horizontal = 16.dp)) {
                        Text("Choosing languages", style = MaterialTheme.typography.bodyLarge)
                        val modes = listOf(
                            ChapterLanguageMode.AskEveryTime to "Ask every time",
                            ChapterLanguageMode.HoldToPick to "Hold to pick",
                        )
                        SingleChoiceSegmentedButtonRow(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp)
                        ) {
                            modes.forEachIndexed { index, (mode, label) ->
                                SegmentedButton(
                                    selected = state.mode == mode,
                                    onClick = { vm.setMode(mode) },
                                    shape = SegmentedButtonDefaults.itemShape(index, modes.size),
                                ) { Text(label) }
                            }
                        }
                        Text(
                            text = when (state.mode) {
                                ChapterLanguageMode.AskEveryTime ->
                                    "Every Translate opens a sheet with From and To filled in. Change them or just tap Translate."

                                else ->
                                    "Tap 文A to translate right away: from Auto-detect to your default below. Press and hold 文A to pick other languages."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.animateContentSize(),
                        )
                    }
                }

                CategoryGroupListItem {
                    segmentedListItem(
                        content = { Text("Translate to") },
                        supportingContent = { Text("Default language for chapters and pages") },
                        leadingContent = { Icon(Icons.Default.Translate, null) },
                        trailingContent = { Text(state.target.englishName) },
                        onClick = {
                            query = ""
                            pickerOpen = true
                        },
                    )
                }

                options.section?.invoke()

                SectionLabel("More")
                CategoryGroupListItem {
                    if (features.translation) {
                        segmentedListItem(
                            content = { Text("Translation models") },
                            supportingContent = { Text("Language packs for translating text") },
                            leadingContent = { Icon(Icons.Default.Download, null) },
                            trailingContent = { Icon(Icons.Default.ChevronRight, null) },
                            onClick = { navActions.translationModels() },
                        )
                    }
                    options.links.forEach { link ->
                        segmentedListItem(
                            content = { Text(link.title) },
                            supportingContent = { Text(link.subtitle) },
                            trailingContent = { Icon(Icons.Default.ChevronRight, null) },
                            onClick = { navActions.navigateTo(link.key) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = 16.dp),
    )
}
