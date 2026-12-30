package com.programmersbox.novel.shared.translate

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.programmersbox.datastore.asState
import com.programmersbox.kmpuiviews.presentation.components.TranslateLemon
import com.programmersbox.kmpuiviews.presentation.components.TranslateLemonInk
import com.programmersbox.kmpuiviews.presentation.components.settings.CategoryGroupListItem
import com.programmersbox.kmpuiviews.translation.fileSize
import com.programmersbox.novel.shared.novelShowOf
import com.programmersbox.novel.shared.novelTranslateNext
import com.programmersbox.novel.shared.novelTranslationShow
import com.programmersbox.novel.shared.reader.translate.NovelShowButtons
import com.programmersbox.novel.shared.reader.translate.TRANSLATE_NEXT_SUB
import com.programmersbox.novel.shared.reader.translate.TRANSLATE_NEXT_TITLE
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject

internal const val NEXT_CHAPTER_SETTING_TAG = "novelSettingsTranslateNext"
internal const val CONFIRM_CLEAR_SAVED_TAG = "confirmClearSavedTranslations"

private const val ROWS = 3

/** Settings › Translation › Novel reader. The first two are the same settings as in the reader's 文A options. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun NovelTranslationSettings(store: NovelTranslationStore = koinInject()) {
    var show by novelTranslationShow.asState()
    var translateNext by novelTranslateNext.asState()
    // Null until the store has counted, off the main thread
    val usage by remember(store) { store.usage }.collectAsStateWithLifecycle(null)
    var confirming by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    // Read here: the group is rebuilt only when a value its builder captured changes
    val canClear = (usage?.chapters ?: 0) > 0
    // The header and rows of the Translation page around this section
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            "Novel reader",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        CategoryGroupListItem {
            // Nothing to tap on the row itself, only the buttons in it
            item(includeDivider = false) {
                ListItem(
                    headlineContent = { Text("Show") },
                    supportingContent = { ShowSetting(novelShowOf(show)) { show = it.name } },
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    modifier = Modifier.clip(ListItemDefaults.segmentedShapes(0, ROWS).shape),
                )
            }
            segmentedListItem(
                content = { Text(TRANSLATE_NEXT_TITLE) },
                supportingContent = { Text(TRANSLATE_NEXT_SUB) },
                trailingContent = {
                    Switch(
                        checked = translateNext,
                        onCheckedChange = { translateNext = it },
                        colors = SwitchDefaults.colors(
                            checkedTrackColor = TranslateLemon,
                            checkedThumbColor = TranslateLemonInk,
                        ),
                        modifier = Modifier
                            .testTag(NEXT_CHAPTER_SETTING_TAG)
                            .semantics { contentDescription = TRANSLATE_NEXT_TITLE },
                    )
                },
                onClick = { translateNext = !translateNext },
            )
            segmentedListItem(
                content = { Text("Saved translations") },
                supportingContent = { Text(usage?.label().orEmpty()) },
                trailingContent = {
                    Text(
                        "Clear",
                        style = MaterialTheme.typography.labelLarge,
                        // Disabled, the row greys it
                        color = if (canClear) MaterialTheme.colorScheme.primary else Color.Unspecified,
                    )
                },
                enabled = canClear,
                onClick = { confirming = true },
            )
        }
    }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("Clear saved translations?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirming = false
                        // Leaving the page must not drop a confirmed Clear that is still waiting for its turn
                        scope.launch(start = CoroutineStart.UNDISPATCHED) { withContext(NonCancellable) { store.clear() } }
                    },
                    modifier = Modifier.testTag(CONFIRM_CLEAR_SAVED_TAG),
                ) { Text("Clear") }
            },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun ShowSetting(show: NovelShow, onShow: (NovelShow) -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.padding(top = 6.dp),
    ) {
        NovelShowButtons(NovelShow.entries, show, onShow)
        Text("Side by side applies in wide windows. Narrow ones show Both.")
    }
}

private fun StoreUsage.label(): String = when (chapters) {
    0 -> "Nothing saved yet"
    1 -> "1 chapter · ${fileSize(bytes)}"
    else -> "$chapters chapters · ${fileSize(bytes)}"
}
