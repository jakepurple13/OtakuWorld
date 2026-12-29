@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.programmersbox.kmpuiviews.presentation.settings.ai

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.programmersbox.kmpuiviews.domain.aimodel.ModelCatalog
import com.programmersbox.kmpuiviews.domain.aitext.AiTextState
import com.programmersbox.kmpuiviews.domain.aitext.AiToggle
import com.programmersbox.kmpuiviews.presentation.components.settings.CategoryGroupListItem
import com.programmersbox.kmpuiviews.presentation.components.settings.SettingsScaffold
import com.programmersbox.kmpuiviews.presentation.components.settings.categorySetting
import com.programmersbox.kmpuiviews.presentation.components.settings.formatModelSize
import com.programmersbox.kmpuiviews.utils.CategoryGroupScope
import com.programmersbox.kmpuiviews.utils.LocalNavHostPadding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.first
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.ai_feature_daily
import otakuworld.kmpuiviews.generated.resources.ai_feature_daily_desc
import otakuworld.kmpuiviews.generated.resources.ai_feature_describe
import otakuworld.kmpuiviews.generated.resources.ai_feature_describe_desc
import otakuworld.kmpuiviews.generated.resources.ai_feature_errors
import otakuworld.kmpuiviews.generated.resources.ai_feature_errors_desc
import otakuworld.kmpuiviews.generated.resources.ai_feature_lists
import otakuworld.kmpuiviews.generated.resources.ai_feature_lists_desc
import otakuworld.kmpuiviews.generated.resources.ai_feature_moods
import otakuworld.kmpuiviews.generated.resources.ai_feature_moods_desc
import otakuworld.kmpuiviews.generated.resources.ai_feature_not_available
import otakuworld.kmpuiviews.generated.resources.ai_feature_recap
import otakuworld.kmpuiviews.generated.resources.ai_feature_recap_desc
import otakuworld.kmpuiviews.generated.resources.ai_feature_suggested_lists
import otakuworld.kmpuiviews.generated.resources.ai_feature_suggested_lists_desc
import otakuworld.kmpuiviews.generated.resources.ai_feature_tldr
import otakuworld.kmpuiviews.generated.resources.ai_feature_tldr_desc
import otakuworld.kmpuiviews.generated.resources.ai_feature_update_summary
import otakuworld.kmpuiviews.generated.resources.ai_feature_update_summary_desc
import otakuworld.kmpuiviews.generated.resources.ai_feature_writing
import otakuworld.kmpuiviews.generated.resources.ai_feature_writing_desc
import otakuworld.kmpuiviews.generated.resources.ai_group_daily
import otakuworld.kmpuiviews.generated.resources.ai_group_details
import otakuworld.kmpuiviews.generated.resources.ai_group_library
import otakuworld.kmpuiviews.generated.resources.ai_group_reading
import otakuworld.kmpuiviews.generated.resources.ai_group_updates
import otakuworld.kmpuiviews.generated.resources.ai_import_remove
import otakuworld.kmpuiviews.generated.resources.ai_picker_set_up_first
import otakuworld.kmpuiviews.generated.resources.ai_picker_unused
import otakuworld.kmpuiviews.generated.resources.ai_settings_footer
import otakuworld.kmpuiviews.generated.resources.ai_settings_master
import otakuworld.kmpuiviews.generated.resources.ai_settings_master_desc
import otakuworld.kmpuiviews.generated.resources.ai_settings_title

private const val WHICH_MODEL_URL = "https://jakepurple13.github.io/OtakuWorld/tools/model-files/#which-model-should-i-pick"

// Less would show as 0.0 MB
private const val MIN_UNUSED_BYTES = 100_000L

private data class FeatureRow(val toggle: AiToggle, val title: StringResource, val desc: StringResource)

private val featureGroups: List<Pair<StringResource, List<FeatureRow>>> = listOf(
    Res.string.ai_group_details to listOf(
        FeatureRow(AiToggle.Tldr, Res.string.ai_feature_tldr, Res.string.ai_feature_tldr_desc),
    ),
    Res.string.ai_group_reading to listOf(
        FeatureRow(AiToggle.ChapterRecap, Res.string.ai_feature_recap, Res.string.ai_feature_recap_desc),
        FeatureRow(AiToggle.WritingTools, Res.string.ai_feature_writing, Res.string.ai_feature_writing_desc),
    ),
    Res.string.ai_group_library to listOf(
        FeatureRow(AiToggle.DescribeSearch, Res.string.ai_feature_describe, Res.string.ai_feature_describe_desc),
        FeatureRow(AiToggle.MoodTags, Res.string.ai_feature_moods, Res.string.ai_feature_moods_desc),
        FeatureRow(AiToggle.SuggestedLists, Res.string.ai_feature_suggested_lists, Res.string.ai_feature_suggested_lists_desc),
        FeatureRow(AiToggle.ListSuggestions, Res.string.ai_feature_lists, Res.string.ai_feature_lists_desc),
    ),
    Res.string.ai_group_updates to listOf(
        FeatureRow(AiToggle.UpdateSummary, Res.string.ai_feature_update_summary, Res.string.ai_feature_update_summary_desc),
        FeatureRow(AiToggle.ErrorExplanations, Res.string.ai_feature_errors, Res.string.ai_feature_errors_desc),
    ),
)

@Composable
fun AiSettingsScreen(
    viewModel: AiSettingsViewModel = koinViewModel(),
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val sample by viewModel.sample.collectAsStateWithLifecycle()
    val ollama by viewModel.ollamaState.collectAsStateWithLifecycle()
    val askMetered by viewModel.askMetered.collectAsStateWithLifecycle()
    // Read only where progress is drawn
    val progress = viewModel.progress.collectAsStateWithLifecycle()
    val pickFile = rememberModelFilePicker(viewModel::importModel)
    val uriHandler = LocalUriHandler.current

    // Ollama changes outside the app
    LifecycleResumeEffect(viewModel) {
        viewModel.refresh()
        onPauseOrDispose { }
    }

    askMetered?.let { id ->
        MeteredDialog(
            size = formatModelSize(ModelCatalog.spec(id)?.sizeBytes ?: 0),
            onAnswer = viewModel::answerMetered,
            onDismiss = viewModel::dismissMetered,
        )
    }

    val scrollState = rememberScrollState()
    val sampleReveal = rememberSampleReveal(sample, scrollState)

    SettingsScaffold(
        title = stringResource(Res.string.ai_settings_title),
        scrollState = scrollState,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        val state = ui ?: return@SettingsScaffold
        val bodyAlpha by animateFloatAsState(if (state.enabled) 1f else 0.45f, label = "aiBodyAlpha")

        CategoryGroupListItem {
            segmentedListItem(
                onClick = { viewModel.setEnabled(!state.enabled) },
                leadingContent = { Icon(Icons.Default.AutoAwesome, null) },
                supportingContent = { Text(stringResource(Res.string.ai_settings_master_desc)) },
                trailingContent = { Switch(checked = state.enabled, onCheckedChange = viewModel::setEnabled) },
            ) { Text(stringResource(Res.string.ai_settings_master)) }
        }

        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.alpha(bodyAlpha)
        ) {
            val ollamaState = ollama
            if (ollamaState != null) {
                OllamaPanel(
                    ollama = ollamaState,
                    enabled = state.enabled,
                    sample = sample,
                    onSelect = viewModel::selectOllamaModel,
                    onTry = {
                        sampleReveal.start()
                        viewModel.trySample()
                    },
                    onRefresh = viewModel::refresh,
                    modifier = Modifier.padding(horizontal = 16.dp),
                    sampleModifier = sampleReveal.modifier,
                )
            } else state.picker?.let { picker ->
                ModelPicker(
                    ui = picker,
                    progress = { progress.value },
                    enabled = state.enabled,
                    sample = sample,
                    onSelect = viewModel::selectTile,
                    onAction = { action, id ->
                        when (action) {
                            PanelAction.ChooseFile, PanelAction.ChooseAnotherFile, PanelAction.Replace -> pickFile()
                            PanelAction.WhichModel -> uriHandler.openUri(WHICH_MODEL_URL)
                            else -> {
                                if (action == PanelAction.TryIt) sampleReveal.start()
                                viewModel.onPanelAction(action, id)
                            }
                        }
                    },
                    modifier = Modifier.padding(horizontal = 16.dp),
                    sampleModifier = sampleReveal.modifier,
                )
            }

            if (state.unusedBytes >= MIN_UNUSED_BYTES) {
                CategoryGroupListItem {
                    item {
                        ListItem(
                            headlineContent = { Text(stringResource(Res.string.ai_picker_unused)) },
                            supportingContent = { Text(formatModelSize(state.unusedBytes)) },
                            trailingContent = {
                                TextButton(onClick = viewModel::removeUnused, enabled = state.enabled) {
                                    Text(stringResource(Res.string.ai_import_remove))
                                }
                            },
                            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                            modifier = Modifier.clip(MaterialTheme.shapes.extraLarge),
                        )
                    }
                }
            }

            if (state.showsSetUpNote) {
                Note(stringResource(Res.string.ai_picker_set_up_first), Modifier.padding(horizontal = 16.dp))
            }

            featureGroups.forEach { (group, rows) ->
                CategoryGroupListItem {
                    categorySetting { Text(stringResource(group)) }
                    rows.forEach { row -> featureSwitch(row, state, viewModel::setFeature) }
                }
            }

            CategoryGroupListItem {
                categorySetting { Text(stringResource(Res.string.ai_group_daily)) }
                featureSwitch(
                    FeatureRow(AiToggle.DailyOverview, Res.string.ai_feature_daily, Res.string.ai_feature_daily_desc),
                    state,
                    viewModel::setFeature,
                )
            }

            Text(
                stringResource(Res.string.ai_settings_footer),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp)
            )
        }
    }
}

private fun CategoryGroupScope.featureSwitch(
    row: FeatureRow,
    state: AiSettingsUi,
    onChange: (AiToggle, Boolean) -> Unit,
) {
    val on = row.toggle !in state.disabled
    val available = state.isAvailable(row.toggle)
    val enabled = state.enabled && state.featuresReady && available
    segmentedListItem(
        onClick = { onChange(row.toggle, !on) },
        enabled = enabled,
        supportingContent = { Text(stringResource(if (available) row.desc else Res.string.ai_feature_not_available)) },
        trailingContent = {
            Switch(checked = on, enabled = enabled, onCheckedChange = { onChange(row.toggle, it) })
        },
    ) { Text(stringResource(row.title)) }
}

/** Keeps the "Try it" answer in view while it grows, from [start] until it is done or the user scrolls. */
private class SampleReveal {
    val requester = BringIntoViewRequester()
    var active by mutableStateOf(false)
    var size by mutableStateOf(IntSize.Zero)
    val modifier = Modifier
        .bringIntoViewRequester(requester)
        .onSizeChanged { size = it }

    fun start() {
        active = true
    }
}

@Composable
private fun rememberSampleReveal(sample: AiTextState, scrollState: ScrollState): SampleReveal {
    val reveal = remember { SampleReveal() }
    // The page also scrolls behind the bottom bar
    val covered = with(LocalDensity.current) { LocalNavHostPadding.current.calculateBottomPadding().toPx() }
    if (reveal.active) {
        LaunchedEffect(reveal, scrollState) {
            scrollState.interactionSource.interactions.first { it is DragInteraction.Start }
            reveal.active = false
        }
        LaunchedEffect(reveal, scrollState, covered) {
            // The page gets longer a bit later than the card
            snapshotFlow { reveal.size to scrollState.maxValue }.conflate().collect { (size, _) ->
                try {
                    reveal.requester.bringIntoView(Rect(0f, 0f, size.width.toFloat(), size.height + covered))
                } catch (_: CancellationException) {
                    // Also thrown when the page can't scroll that far yet
                    currentCoroutineContext().ensureActive()
                }
            }
        }
        val finished = sample is AiTextState.Done || sample is AiTextState.Error
        LaunchedEffect(finished) {
            if (!finished) return@LaunchedEffect
            // Until the last change of size has been animated
            delay(1_000)
            reveal.active = false
        }
    }
    return reveal
}
