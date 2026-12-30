package com.programmersbox.novel.shared.translate

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.programmersbox.datastore.asState
import com.programmersbox.kmpuiviews.presentation.components.TranslateLemon
import com.programmersbox.kmpuiviews.presentation.components.TranslateLemonInk
import com.programmersbox.kmpuiviews.presentation.components.settings.SectionLabel
import com.programmersbox.kmpuiviews.presentation.components.settings.groupShape
import com.programmersbox.kmpuiviews.presentation.components.translate.OptionSwitchRow
import com.programmersbox.kmpuiviews.translation.fileSize
import com.programmersbox.novel.shared.novelShowOf
import com.programmersbox.novel.shared.novelTranslateNext
import com.programmersbox.novel.shared.novelTranslationShow
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

internal const val NEXT_CHAPTER_SETTING_TAG = "novelSettingsTranslateNext"
internal const val CONFIRM_CLEAR_SAVED_TAG = "confirmClearSavedTranslations"

private const val ROWS = 3

/** Settings › Translation › Novel reader. The first two are the same settings as in the reader's 文A options. */
@Composable
internal fun NovelTranslationSettings(store: NovelTranslationStore = koinInject()) {
    var show by novelTranslationShow.asState()
    var translateNext by novelTranslateNext.asState()
    Column {
        SectionLabel("Novel reader", Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp))
        Column(
            verticalArrangement = Arrangement.spacedBy(3.dp),
            modifier = Modifier.padding(horizontal = 16.dp),
        ) {
            SettingRow(0) { ShowSetting(novelShowOf(show)) { show = it.name } }
            SettingRow(1) {
                OptionSwitchRow(
                    title = "Translate the next chapter",
                    sub = "Gets it ready while you read",
                    checked = translateNext,
                    onCheckedChange = { translateNext = it },
                    tag = NEXT_CHAPTER_SETTING_TAG,
                )
            }
            SettingRow(2) { SavedTranslations(store) }
        }
    }
}

@Composable
private fun SettingRow(index: Int, content: @Composable () -> Unit) {
    Surface(
        shape = groupShape(index, ROWS),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.heightIn(min = 58.dp).padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.Center) {
            content()
        }
    }
}

@Composable
private fun ShowSetting(show: NovelShow, onShow: (NovelShow) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Show", style = MaterialTheme.typography.bodyMedium)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            NovelShow.entries.forEachIndexed { index, choice ->
                SegmentedButton(
                    selected = show == choice,
                    onClick = { onShow(choice) },
                    shape = SegmentedButtonDefaults.itemShape(index, NovelShow.entries.size),
                    colors = SegmentedButtonDefaults.colors(
                        activeContainerColor = TranslateLemon,
                        activeContentColor = TranslateLemonInk,
                    ),
                    icon = {},
                ) {
                    Text(if (choice == NovelShow.SideBySide) "Side by side" else choice.name)
                }
            }
        }
        Text(
            "Side by side applies in wide windows. Narrow ones show Both.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SavedTranslations(store: NovelTranslationStore) {
    // Null until the store has counted, off the main thread
    val usage by remember(store) { store.usage }.collectAsStateWithLifecycle(null)
    var confirming by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Saved translations", style = MaterialTheme.typography.bodyMedium)
            Text(
                usage?.label().orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(
            onClick = { confirming = true },
            enabled = (usage?.chapters ?: 0) > 0,
            modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Clear saved translations" },
        ) { Text("Clear") }
    }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("Clear saved translations?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirming = false
                        scope.launch { store.clear() }
                    },
                    modifier = Modifier.testTag(CONFIRM_CLEAR_SAVED_TAG),
                ) { Text("Clear") }
            },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text("Cancel") } },
        )
    }
}

private fun StoreUsage.label(): String = when (chapters) {
    0 -> "Nothing saved yet"
    1 -> "1 chapter · ${fileSize(bytes)}"
    else -> "$chapters chapters · ${fileSize(bytes)}"
}
