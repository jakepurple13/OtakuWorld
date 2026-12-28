package com.programmersbox.animeworldtv.details

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.programmersbox.animeworldtv.ui.QrChoice
import com.programmersbox.animeworldtv.ui.TvPanelFrame
import com.programmersbox.animeworldtv.ui.TvPanelItem
import com.programmersbox.animeworldtv.ui.TvRow
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.TvTextPanel
import com.programmersbox.animeworldtv.ui.cutForQr
import com.programmersbox.animeworldtv.ui.textForPhone

/** The start of a note for a single line, without its line breaks. */
internal fun String.onOneLine() = trim().replace(Regex("\\s+"), " ")

/** The whole [note] about [title], over [items]. Each of those closes the panel first. */
@Composable
internal fun NotePanel(visible: Boolean, title: String, note: String, items: List<TvPanelItem>, onDismiss: () -> Unit) =
    TvPanelFrame(visible, title = "Note", subtitle = title, onDismiss = onDismiss) {
        PanelText(note, Modifier.weight(1f, fill = false))
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(top = 16.dp, bottom = TvSizes.SafeY),
        ) {
            items.forEach { item ->
                TvRow(
                    title = item.title,
                    leading = item.icon,
                    onClick = {
                        onDismiss()
                        item.onClick()
                    },
                )
            }
        }
    }

/** Writes the note about [title]. [onSave] gets a blank text when the note should go. */
@Composable
internal fun WriteNotePanel(visible: Boolean, title: String, note: String, onSave: (String) -> Unit, onDismiss: () -> Unit) =
    TvTextPanel(
        visible = visible,
        title = "Note",
        subtitle = title,
        initial = note,
        button = "Save",
        singleLine = false,
        keyboard = KeyboardType.Text,
        onDone = { text ->
            onSave(text)
            null
        },
        onDismiss = onDismiss,
        placeholder = "Write a note",
        icon = Icons.Default.Check,
    )

/** The code of a note, for any camera. */
internal fun noteForPhone(note: String): QrChoice = textForPhone("Note", note, cutForQr(note))
