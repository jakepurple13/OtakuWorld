@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.programmersbox.kmpuiviews.presentation.settings.ai

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.programmersbox.kmpuiviews.domain.aimodel.AiModelId
import com.programmersbox.kmpuiviews.domain.aimodel.DownloadError
import com.programmersbox.kmpuiviews.domain.aimodel.ModelTile
import com.programmersbox.kmpuiviews.domain.aimodel.TileState
import com.programmersbox.kmpuiviews.domain.aitext.AiTextState
import com.programmersbox.kmpuiviews.domain.aitext.modelimport.ImportError
import com.programmersbox.kmpuiviews.presentation.components.ai.AiCard
import com.programmersbox.kmpuiviews.presentation.components.ai.rememberReducedMotion
import com.programmersbox.kmpuiviews.presentation.components.settings.SectionLabel
import com.programmersbox.kmpuiviews.presentation.components.settings.formatModelSize
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.dialogs.FileKitType
import io.github.vinceglb.filekit.dialogs.compose.rememberFilePickerLauncher
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.ai_import_cancel
import otakuworld.kmpuiviews.generated.resources.ai_import_checking
import otakuworld.kmpuiviews.generated.resources.ai_import_checking_desc
import otakuworld.kmpuiviews.generated.resources.ai_import_dismiss
import otakuworld.kmpuiviews.generated.resources.ai_import_err_copy
import otakuworld.kmpuiviews.generated.resources.ai_import_err_load
import otakuworld.kmpuiviews.generated.resources.ai_import_err_load_desc
import otakuworld.kmpuiviews.generated.resources.ai_import_err_space
import otakuworld.kmpuiviews.generated.resources.ai_import_err_space_desc
import otakuworld.kmpuiviews.generated.resources.ai_import_err_type
import otakuworld.kmpuiviews.generated.resources.ai_import_err_type_desc
import otakuworld.kmpuiviews.generated.resources.ai_import_remove
import otakuworld.kmpuiviews.generated.resources.ai_picker_about_gb
import otakuworld.kmpuiviews.generated.resources.ai_picker_built_in
import otakuworld.kmpuiviews.generated.resources.ai_picker_check
import otakuworld.kmpuiviews.generated.resources.ai_picker_check_failed
import otakuworld.kmpuiviews.generated.resources.ai_picker_choose_another
import otakuworld.kmpuiviews.generated.resources.ai_picker_choose_file
import otakuworld.kmpuiviews.generated.resources.ai_picker_connection_desc
import otakuworld.kmpuiviews.generated.resources.ai_picker_crashed_desc
import otakuworld.kmpuiviews.generated.resources.ai_picker_crashed_title
import otakuworld.kmpuiviews.generated.resources.ai_picker_download
import otakuworld.kmpuiviews.generated.resources.ai_picker_err_bad_file
import otakuworld.kmpuiviews.generated.resources.ai_picker_err_space
import otakuworld.kmpuiviews.generated.resources.ai_picker_err_unavailable
import otakuworld.kmpuiviews.generated.resources.ai_picker_err_wont_load
import otakuworld.kmpuiviews.generated.resources.ai_picker_fact_download
import otakuworld.kmpuiviews.generated.resources.ai_picker_fact_good
import otakuworld.kmpuiviews.generated.resources.ai_picker_fact_memory
import otakuworld.kmpuiviews.generated.resources.ai_picker_fact_size
import otakuworld.kmpuiviews.generated.resources.ai_picker_fact_space
import otakuworld.kmpuiviews.generated.resources.ai_picker_fact_weak
import otakuworld.kmpuiviews.generated.resources.ai_picker_fast_failed
import otakuworld.kmpuiviews.generated.resources.ai_picker_from_file
import otakuworld.kmpuiviews.generated.resources.ai_picker_get_light
import otakuworld.kmpuiviews.generated.resources.ai_picker_light_good
import otakuworld.kmpuiviews.generated.resources.ai_picker_light_memory
import otakuworld.kmpuiviews.generated.resources.ai_picker_light_weak
import otakuworld.kmpuiviews.generated.resources.ai_picker_may_not_run
import otakuworld.kmpuiviews.generated.resources.ai_picker_metered_desc
import otakuworld.kmpuiviews.generated.resources.ai_picker_metered_title
import otakuworld.kmpuiviews.generated.resources.ai_picker_mobile_data
import otakuworld.kmpuiviews.generated.resources.ai_picker_nano_asked
import otakuworld.kmpuiviews.generated.resources.ai_picker_nano_downloading
import otakuworld.kmpuiviews.generated.resources.ai_picker_nano_memory
import otakuworld.kmpuiviews.generated.resources.ai_picker_off_desc
import otakuworld.kmpuiviews.generated.resources.ai_picker_off_title
import otakuworld.kmpuiviews.generated.resources.ai_picker_own_desc
import otakuworld.kmpuiviews.generated.resources.ai_picker_progress
import otakuworld.kmpuiviews.generated.resources.ai_picker_qwen3_good
import otakuworld.kmpuiviews.generated.resources.ai_picker_qwen3_memory
import otakuworld.kmpuiviews.generated.resources.ai_picker_qwen3_weak
import otakuworld.kmpuiviews.generated.resources.ai_picker_recommended
import otakuworld.kmpuiviews.generated.resources.ai_picker_replace
import otakuworld.kmpuiviews.generated.resources.ai_picker_slower_desc
import otakuworld.kmpuiviews.generated.resources.ai_picker_slower_title
import otakuworld.kmpuiviews.generated.resources.ai_picker_state_asked
import otakuworld.kmpuiviews.generated.resources.ai_picker_state_checking
import otakuworld.kmpuiviews.generated.resources.ai_picker_state_connection
import otakuworld.kmpuiviews.generated.resources.ai_picker_state_copying
import otakuworld.kmpuiviews.generated.resources.ai_picker_state_download_failed
import otakuworld.kmpuiviews.generated.resources.ai_picker_state_downloading
import otakuworld.kmpuiviews.generated.resources.ai_picker_state_import_failed
import otakuworld.kmpuiviews.generated.resources.ai_picker_state_in_use
import otakuworld.kmpuiviews.generated.resources.ai_picker_state_in_use_slower
import otakuworld.kmpuiviews.generated.resources.ai_picker_state_needs_check
import otakuworld.kmpuiviews.generated.resources.ai_picker_state_none
import otakuworld.kmpuiviews.generated.resources.ai_picker_state_off
import otakuworld.kmpuiviews.generated.resources.ai_picker_state_ready
import otakuworld.kmpuiviews.generated.resources.ai_picker_state_setting_up
import otakuworld.kmpuiviews.generated.resources.ai_picker_state_stopping
import otakuworld.kmpuiviews.generated.resources.ai_picker_state_unsupported
import otakuworld.kmpuiviews.generated.resources.ai_picker_state_wifi
import otakuworld.kmpuiviews.generated.resources.ai_picker_stopping_desc
import otakuworld.kmpuiviews.generated.resources.ai_picker_test_slower
import otakuworld.kmpuiviews.generated.resources.ai_picker_title
import otakuworld.kmpuiviews.generated.resources.ai_picker_try_again
import otakuworld.kmpuiviews.generated.resources.ai_picker_try_anyway
import otakuworld.kmpuiviews.generated.resources.ai_picker_try_fast
import otakuworld.kmpuiviews.generated.resources.ai_picker_unchecked
import otakuworld.kmpuiviews.generated.resources.ai_picker_use
import otakuworld.kmpuiviews.generated.resources.ai_picker_wait_wifi
import otakuworld.kmpuiviews.generated.resources.ai_picker_which
import otakuworld.kmpuiviews.generated.resources.ai_picker_wifi_desc
import otakuworld.kmpuiviews.generated.resources.ai_try_it

// Decimal, like the system file picker shows sizes
private const val MB = 1_000_000L

/** Opens the file picker for a model file. */
@Composable
internal fun rememberModelFilePicker(onPicked: (PlatformFile) -> Unit): () -> Unit {
    // Android has no MIME type for .litertlm, so filtering there would hide the file; the import checks the name
    val launcher = rememberFilePickerLauncher(
        type = FileKitType.File(),
    ) { file -> file?.let { onPicked(it) } }
    return launcher::launch
}

/** A tile per model, and the details of the selected one below. */
@Composable
internal fun ModelPicker(
    ui: ModelPickerUi,
    /** Read only where progress is drawn. */
    progress: () -> Map<AiModelId, TileState.Downloading>,
    enabled: Boolean,
    sample: AiTextState,
    onSelect: (AiModelId) -> Unit,
    onAction: (PanelAction, AiModelId) -> Unit,
    modifier: Modifier = Modifier,
    sampleModifier: Modifier = Modifier,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = modifier.fillMaxWidth()) {
        SectionLabel(stringResource(Res.string.ai_picker_title), Modifier.padding(start = 8.dp))
        // Long words don't fit half the width in large text
        val columns = if (isLargeText()) 1 else 2
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.selectableGroup(),
        ) {
            ui.tiles.chunked(columns).forEach { row ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.height(IntrinsicSize.Min),
                ) {
                    row.forEach { tile ->
                        Tile(
                            tile = tile,
                            selected = tile.id == ui.selected,
                            enabled = enabled,
                            onClick = { onSelect(tile.id) },
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                    }
                }
            }
        }
        ui.tiles.firstOrNull { it.id == ui.selected }?.let { tile ->
            Panel(tile, ui.tiles, progress, enabled, sample, onAction, sampleModifier)
        }
    }
}

@Composable
private fun Tile(
    tile: ModelTile,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val reducedMotion = rememberReducedMotion()
    val corner by animateDpAsState(
        targetValue = cornerOf(if (selected) MaterialTheme.shapes.extraLargeIncreased else MaterialTheme.shapes.largeIncreased),
        animationSpec = if (reducedMotion) snap() else MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "tileCorner",
    )
    val container by animateColorAsState(
        targetValue = if (selected) colors.primaryContainer else colors.surfaceContainer,
        animationSpec = if (reducedMotion) snap() else MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "tileColor",
    )
    // The spring overshoots, and a negative corner crashes
    val shape = RoundedCornerShape(corner.coerceAtLeast(0.dp))
    val muted = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant
    Surface(
        color = container,
        contentColor = if (selected) colors.onPrimaryContainer else colors.onSurface,
        shape = shape,
        modifier = modifier
            .clip(shape)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick),
    ) {
        Column(
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.heightIn(min = 108.dp).padding(14.dp),
        ) {
            Column(Modifier.padding(bottom = 8.dp)) {
                Text(tile.name, style = MaterialTheme.typography.titleMedium)
                Text(subtitleOf(tile), style = MaterialTheme.typography.bodySmall, color = muted)
            }
            val works = tile.inUse && (tile.state is TileState.Ready || tile.state is TileState.ImportFailed)
            Text(
                stateLabel(tile, works),
                style = MaterialTheme.typography.labelMedium,
                color = if (works && !selected) colors.primary else muted,
                // Read out with the rest of the tile, so a finished download names its model
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

@Composable
private fun isLargeText() = LocalDensity.current.fontScale > 1.3f

@Composable
private fun cornerOf(shape: CornerBasedShape): Dp =
    with(LocalDensity.current) { shape.topStart.toPx(Size.Unspecified, this).toDp() }

@Composable
private fun subtitleOf(tile: ModelTile): String {
    if (tile.id == AiModelId.Nano) return stringResource(Res.string.ai_picker_built_in)
    val size = tile.sizeBytes?.let { formatModelSize(it) } ?: return stringResource(Res.string.ai_picker_from_file)
    return if (tile.recommended) stringResource(Res.string.ai_picker_recommended, size) else size
}

@Composable
private fun stateLabel(tile: ModelTile, works: Boolean): String = stringResource(
    when (val state = tile.state) {
        TileState.NotSetUp -> Res.string.ai_picker_state_none
        TileState.Unsupported -> Res.string.ai_picker_state_unsupported
        TileState.WaitingForWifi -> Res.string.ai_picker_state_wifi
        is TileState.Downloading ->
            if (tile.id == AiModelId.Own) Res.string.ai_picker_state_copying else Res.string.ai_picker_state_downloading

        TileState.Checking -> Res.string.ai_picker_state_checking
        TileState.Stopping -> Res.string.ai_picker_state_stopping
        is TileState.SettingUp ->
            if (state.downloading) Res.string.ai_picker_state_setting_up else Res.string.ai_picker_state_asked
        is TileState.ImportFailed -> if (works) Res.string.ai_picker_state_in_use else Res.string.ai_picker_state_import_failed
        is TileState.NeedsCheck -> Res.string.ai_picker_state_needs_check
        is TileState.Ready -> when {
            !works -> Res.string.ai_picker_state_ready
            state.slower -> Res.string.ai_picker_state_in_use_slower
            else -> Res.string.ai_picker_state_in_use
        }

        TileState.TurnedOff -> Res.string.ai_picker_state_off
        is TileState.Failed ->
            if (state.reason == DownloadError.Network) Res.string.ai_picker_state_connection
            else Res.string.ai_picker_state_download_failed
    }
)

@Composable
private fun Panel(
    tile: ModelTile,
    tiles: List<ModelTile>,
    progress: () -> Map<AiModelId, TileState.Downloading>,
    enabled: Boolean,
    sample: AiTextState,
    onAction: (PanelAction, AiModelId) -> Unit,
    sampleModifier: Modifier,
) {
    val reducedMotion = rememberReducedMotion()
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = MaterialTheme.shapes.extraLarge,
        modifier = Modifier.fillMaxWidth(),
    ) {
        AnimatedContent(
            targetState = tile,
            contentKey = { it.id to it.state::class },
            transitionSpec = {
                // The size is animated below, also for changes within one state
                val change = if (reducedMotion) EnterTransition.None togetherWith ExitTransition.None else fadeIn() togetherWith fadeOut()
                change using null
            },
            label = "modelPanel",
            modifier = if (reducedMotion) Modifier else Modifier.animateContentSize(),
        ) { shown ->
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth().padding(16.dp),
            ) {
                Text(shown.name, style = MaterialTheme.typography.titleMedium)
                Facts(shown)
                Status(shown)
                val actions = panelActions(shown, tiles)
                val canTap = enabled && !shown.busy
                if (shown.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (shown.state is TileState.Downloading) {
                    DownloadProgress(progress = { progress()[shown.id] }) { Actions(actions, tiles, shown, canTap, onAction) }
                } else if (actions.isNotEmpty()) {
                    Actions(actions, tiles, shown, canTap, onAction)
                }
                if (shown.inUse && shown.state is TileState.Ready && sample !is AiTextState.Idle) {
                    AiCard(
                        label = stringResource(Res.string.ai_try_it),
                        state = sample,
                        modifier = sampleModifier,
                        onRetry = { onAction(PanelAction.TryIt, shown.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun Facts(tile: ModelTile) {
    val space = tile.spaceBytes?.let { Res.string.ai_picker_fact_space to stringResource(Res.string.ai_picker_about_gb, roughGb(it)) }
    // Nano wasn't tested, so nothing is said about how good it is
    val facts: List<Pair<StringResource, String>> = when (tile.id) {
        AiModelId.Nano -> listOf(
            Res.string.ai_picker_fact_download to stringResource(Res.string.ai_picker_built_in),
            Res.string.ai_picker_fact_memory to stringResource(Res.string.ai_picker_nano_memory),
        )

        AiModelId.Qwen3 -> listOfNotNull(
            Res.string.ai_picker_fact_download to formatModelSize(tile.sizeBytes ?: 0),
            space,
            Res.string.ai_picker_fact_memory to stringResource(Res.string.ai_picker_qwen3_memory),
            Res.string.ai_picker_fact_good to stringResource(Res.string.ai_picker_qwen3_good),
            Res.string.ai_picker_fact_weak to stringResource(Res.string.ai_picker_qwen3_weak),
        )

        AiModelId.Qwen3Light -> listOfNotNull(
            Res.string.ai_picker_fact_download to formatModelSize(tile.sizeBytes ?: 0),
            space,
            Res.string.ai_picker_fact_memory to stringResource(Res.string.ai_picker_light_memory),
            Res.string.ai_picker_fact_good to stringResource(Res.string.ai_picker_light_good),
            Res.string.ai_picker_fact_weak to stringResource(Res.string.ai_picker_light_weak),
        )

        AiModelId.Own -> tile.sizeBytes?.let { listOf(Res.string.ai_picker_fact_size to formatModelSize(it)) }.orEmpty()
    }
    if (tile.state == TileState.TurnedOff) return
    if (tile.id == AiModelId.Own && facts.isEmpty() && tile.state != TileState.Unsupported) {
        Text(
            stringResource(Res.string.ai_picker_own_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (facts.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            facts.forEach { (label, value) -> Fact(stringResource(label), value) }
        }
    }
}

/** Rounded up, so nobody ends up with too little space. */
private fun roughGb(bytes: Long): String = ((bytes + 99_999_999) / 100_000_000).let { "${it / 10}.${it % 10}" }

@Composable
private fun Fact(label: String, value: String) {
    val style = MaterialTheme.typography.bodyMedium
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val merged = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}
    if (isLargeText()) {
        Column(merged) {
            Text(label, style = style, color = muted)
            Text(value, style = style)
        }
    } else Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = merged) {
        Text(label, style = style, color = muted, modifier = Modifier.weight(1f))
        Text(value, style = style, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
    }
}

/** What the state means for the user, when the buttons don't say it. */
@Composable
private fun Status(tile: ModelTile) {
    when (val state = tile.state) {
        TileState.NotSetUp -> if (tile.mayNotRun) Note(stringResource(Res.string.ai_picker_may_not_run))
        TileState.Unsupported -> Note(stringResource(Res.string.ai_picker_state_unsupported))
        TileState.WaitingForWifi ->
            Note(stringResource(Res.string.ai_picker_wifi_desc), title = stringResource(Res.string.ai_picker_state_wifi))

        is TileState.Downloading -> Unit
        TileState.Checking -> Busy(
            stringResource(Res.string.ai_import_checking),
            stringResource(Res.string.ai_import_checking_desc),
        )

        TileState.Stopping -> Busy(
            stringResource(Res.string.ai_picker_state_stopping),
            stringResource(Res.string.ai_picker_stopping_desc),
        )

        is TileState.SettingUp ->
            if (state.downloading) Busy(stringResource(Res.string.ai_picker_nano_downloading))
            else Note(stringResource(Res.string.ai_picker_nano_asked))
        is TileState.NeedsCheck -> {
            if (state.crashed) {
                Note(
                    stringResource(Res.string.ai_picker_crashed_desc),
                    title = stringResource(Res.string.ai_picker_crashed_title),
                )
            } else Note(stringResource(Res.string.ai_picker_unchecked))
            if (tile.checkFailed) Note(stringResource(Res.string.ai_picker_check_failed), error = true)
        }

        is TileState.Ready -> {
            if (state.slower) {
                Note(
                    stringResource(Res.string.ai_picker_slower_desc),
                    title = stringResource(Res.string.ai_picker_slower_title),
                )
            }
            if (tile.checkFailed) {
                Note(
                    stringResource(if (state.slower) Res.string.ai_picker_fast_failed else Res.string.ai_picker_check_failed),
                    error = true,
                )
            }
        }

        TileState.TurnedOff -> {
            Note(
                stringResource(Res.string.ai_picker_off_desc),
                title = stringResource(Res.string.ai_picker_off_title),
                error = true,
            )
            if (tile.checkFailed) Note(stringResource(Res.string.ai_picker_check_failed), error = true)
        }

        is TileState.Failed -> when (state.reason) {
            DownloadError.Network -> Note(
                stringResource(Res.string.ai_picker_connection_desc),
                title = stringResource(Res.string.ai_picker_state_connection),
            )

            DownloadError.NoSpace -> Note(stringResource(Res.string.ai_picker_err_space), error = true)
            DownloadError.Unavailable -> Note(stringResource(Res.string.ai_picker_err_unavailable), error = true)
            DownloadError.BadFile -> Note(stringResource(Res.string.ai_picker_err_bad_file), error = true)
            DownloadError.WontLoad -> Note(stringResource(Res.string.ai_picker_err_wont_load), error = true)
        }

        is TileState.ImportFailed -> ImportErrorNote(state.reason)
    }
}

@Composable
private fun ImportErrorNote(error: ImportError) {
    val (title, detail) = when (error) {
        ImportError.NotAModel -> stringResource(Res.string.ai_import_err_type) to
                stringResource(Res.string.ai_import_err_type_desc)
        is ImportError.NoSpace -> stringResource(Res.string.ai_import_err_space) to
                stringResource(Res.string.ai_import_err_space_desc, (error.needed / MB).toInt(), (error.available / MB).toInt())
        is ImportError.WontLoad -> stringResource(Res.string.ai_import_err_load) to
                stringResource(Res.string.ai_import_err_load_desc)
        is ImportError.CopyFailed -> stringResource(Res.string.ai_import_err_copy) to error.message.orEmpty()
    }
    Note(detail, title = title, error = true)
}

@Composable
internal fun Note(text: String, modifier: Modifier = Modifier, title: String? = null, error: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Surface(
        color = if (error) colors.errorContainer else colors.surfaceContainerHighest,
        contentColor = if (error) colors.onErrorContainer else colors.onSurface,
        shape = MaterialTheme.shapes.medium,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            title?.let { Text(it, style = MaterialTheme.typography.labelLarge) }
            if (text.isNotBlank()) Text(text, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun Busy(text: String, detail: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text, style = MaterialTheme.typography.bodyMedium)
        detail?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LinearProgressIndicator(Modifier.fillMaxWidth())
    }
}

@Composable
private fun DownloadProgress(progress: () -> TileState.Downloading?, cancel: @Composable () -> Unit) {
    // Kept while the panel fades out, when there is no progress any more
    var last by remember { mutableStateOf(TileState.Downloading(0, 0)) }
    val current = progress() ?: last
    SideEffect { last = current }
    Column {
        LinearProgressIndicator(
            progress = { if (current.total > 0) current.done.toFloat() / current.total else 0f },
            modifier = Modifier.fillMaxWidth(),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(Res.string.ai_picker_progress, formatModelSize(current.done), formatModelSize(current.total)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            cancel()
        }
    }
}

@Composable
private fun Actions(
    actions: List<PanelAction>,
    tiles: List<ModelTile>,
    tile: ModelTile,
    enabled: Boolean,
    onAction: (PanelAction, AiModelId) -> Unit,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        actions.forEach { action ->
            val onClick = { onAction(action, tile.id) }
            val label = @Composable { Text(labelOf(action, tile, tiles)) }
            when (action) {
                PanelAction.TryIt -> FilledTonalButton(onClick, enabled = enabled) { label() }

                PanelAction.Download, PanelAction.ChooseFile, PanelAction.UseMobileData, PanelAction.TestSlowerMode,
                PanelAction.CheckModel, PanelAction.Use, PanelAction.GetLight, PanelAction.TryAgain, PanelAction.RetryNow, PanelAction.ChooseAnotherFile,
                    -> Button(onClick, enabled = enabled) { label() }

                PanelAction.WhichModel, PanelAction.Cancel, PanelAction.TryFastMode, PanelAction.Replace, PanelAction.Remove,
                PanelAction.TryAgainAnyway, PanelAction.Dismiss,
                    -> TextButton(onClick, enabled = enabled) { label() }
            }
        }
    }
}

@Composable
private fun labelOf(action: PanelAction, tile: ModelTile, tiles: List<ModelTile>): String {
    fun size(id: AiModelId) = formatModelSize(tiles.firstOrNull { it.id == id }?.sizeBytes ?: 0)
    return when (action) {
        PanelAction.Download -> stringResource(Res.string.ai_picker_download, size(tile.id))
        PanelAction.ChooseFile -> stringResource(Res.string.ai_picker_choose_file)
        PanelAction.WhichModel -> stringResource(Res.string.ai_picker_which)
        PanelAction.UseMobileData -> stringResource(Res.string.ai_picker_mobile_data)
        PanelAction.Cancel -> stringResource(Res.string.ai_import_cancel)
        PanelAction.TestSlowerMode -> stringResource(Res.string.ai_picker_test_slower)
        PanelAction.CheckModel -> stringResource(Res.string.ai_picker_check)
        PanelAction.Use -> stringResource(Res.string.ai_picker_use)
        PanelAction.TryIt -> stringResource(Res.string.ai_try_it)
        PanelAction.TryFastMode -> stringResource(Res.string.ai_picker_try_fast)
        PanelAction.Replace -> stringResource(Res.string.ai_picker_replace)
        PanelAction.Remove -> stringResource(Res.string.ai_import_remove)
        PanelAction.GetLight -> stringResource(Res.string.ai_picker_get_light, size(AiModelId.Qwen3Light))
        PanelAction.TryAgainAnyway -> stringResource(Res.string.ai_picker_try_anyway)
        PanelAction.TryAgain, PanelAction.RetryNow -> stringResource(Res.string.ai_picker_try_again)
        PanelAction.ChooseAnotherFile -> stringResource(Res.string.ai_picker_choose_another)
        PanelAction.Dismiss -> stringResource(Res.string.ai_import_dismiss)
    }
}

/** Asked before a download on a connection that may cost money. */
@Composable
internal fun MeteredDialog(size: String, onAnswer: (allow: Boolean) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.ai_picker_metered_title, size)) },
        text = { Text(stringResource(Res.string.ai_picker_metered_desc)) },
        confirmButton = { TextButton(onClick = { onAnswer(true) }) { Text(stringResource(Res.string.ai_picker_mobile_data)) } },
        dismissButton = { TextButton(onClick = { onAnswer(false) }) { Text(stringResource(Res.string.ai_picker_wait_wifi)) } },
    )
}
