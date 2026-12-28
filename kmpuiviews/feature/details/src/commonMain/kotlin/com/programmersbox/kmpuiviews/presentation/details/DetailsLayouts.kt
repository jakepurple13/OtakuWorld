package com.programmersbox.kmpuiviews.presentation.details

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpuiviews.presentation.components.ShareViaQrCode
import com.programmersbox.kmpuiviews.presentation.components.moods.MoodPickerSheet
import com.programmersbox.kmpuiviews.presentation.notes.DetailsNotesViewModel
import com.programmersbox.kmpuiviews.presentation.notes.NoteBottomSheet
import com.programmersbox.kmpuiviews.utils.composables.SaveableLayout
import org.koin.compose.koinInject

/** What is open on Details, and the chapter order. */
@Stable
class DetailsUiState {
    var reverseChapters by mutableStateOf(false)
    var showMenu by mutableStateOf(false)
    var fabMenuExpanded by mutableStateOf(false)
    var showLists by mutableStateOf(false)
    var showNote by mutableStateOf(false)
    var showShare by mutableStateOf(false)
    var showCover by mutableStateOf(false)
}

/**
 * Shows [layout], the wide or the narrow one. Rotating swaps them, so the [DetailsUiState] and the sheets, with what is
 * typed in them, live here, above both.
 */
@Composable
internal fun DetailsLayouts(
    expanded: Boolean,
    info: KmpInfoModel,
    moods: MoodUi,
    notesVm: DetailsNotesViewModel,
    layout: @Composable (DetailsUiState) -> Unit,
) {
    val ui = remember { DetailsUiState() }
    DetailsSheets(ui, info, moods, notesVm)
    SaveableLayout(expanded) { layout(ui) }
}

@Composable
private fun DetailsSheets(ui: DetailsUiState, info: KmpInfoModel, moods: MoodUi, notesVm: DetailsNotesViewModel) {
    AddToList(
        showLists = ui.showLists,
        showListsChange = { ui.showLists = it },
        info = info,
        listDao = koinInject(),
        scope = rememberCoroutineScope(),
    )

    val currentNote by notesVm.note.collectAsStateWithLifecycle()

    if (ui.showNote) {
        NoteBottomSheet(
            note = currentNote,
            itemTitle = info.title,
            ai = notesVm.ai,
            onDismiss = { content ->
                notesVm.saveNote(content = content)
                ui.showNote = false
            },
            onDelete = {
                notesVm.deleteNote()
                ui.showNote = false
            }
        )
    }

    if (moods.sheetOpen) {
        MoodPickerSheet(info.title, moods.moods, moods.customMoods, moods.onToggle, moods.onCreate, moods.onCloseSheet)
    }

    if (ui.showShare) {
        ShareViaQrCode(
            url = info.url,
            title = info.title,
            imageUrl = info.imageUrl,
            apiService = info.source.serviceName,
            onClose = { ui.showShare = false }
        )
    }
}
