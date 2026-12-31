package com.programmersbox.novel.shared.reader.translate

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import com.programmersbox.kmpuiviews.presentation.components.TranslateLemon
import com.programmersbox.kmpuiviews.presentation.components.TranslateLemonInk
import com.programmersbox.kmpuiviews.presentation.components.translate.TRANSLATE_LABEL
import com.programmersbox.kmpuiviews.presentation.components.translate.onHold

/** The reader bar's 文A; lemon while translation is on. [popover] holds the options, which open from it. */
@Composable
internal fun RowScope.NovelTranslateBarItem(
    on: Boolean,
    onClick: () -> Unit,
    onHold: () -> Unit,
    popover: @Composable () -> Unit,
) {
    // The popover anchors to this row
    Row(Modifier.weight(1f)) {
        NavigationBarItem(
            selected = on,
            onClick = onClick,
            icon = { Text(TRANSLATE_LABEL, fontWeight = if (on) FontWeight.Bold else null) },
            label = { Text("Translate") },
            colors = NavigationBarItemDefaults.colors(
                indicatorColor = TranslateLemon,
                selectedIconColor = TranslateLemonInk,
            ),
            modifier = Modifier
                .onHold(onHold)
                .semantics {
                    contentDescription = "Translate chapter. Hold for options"
                    onLongClick("Translation options") {
                        onHold()
                        true
                    }
                },
        )
        popover()
    }
}

/**
 * The reader's keyboard shortcuts: T turns translation on or off, Shift+T opens its options. Keys with
 * Cmd, Ctrl or Alt belong to app shortcuts. The text fields of the options and sheets are in layers of
 * their own, so what is typed there never comes here.
 */
internal fun Modifier.novelTranslateKeys(onToggle: () -> Unit, onOptions: () -> Unit): Modifier =
    onPreviewKeyEvent { event ->
        val ours = event.type == KeyEventType.KeyDown && event.key == Key.T &&
            !event.isCtrlPressed && !event.isMetaPressed && !event.isAltPressed
        if (ours) {
            if (event.isShiftPressed) onOptions() else onToggle()
        }
        ours
    }
