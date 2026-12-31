package com.programmersbox.novel.shared.reader.translate

import com.programmersbox.kmpuiviews.presentation.shortcuts.ShortcutEntry
import com.programmersbox.kmpuiviews.presentation.shortcuts.ShortcutSection

/** For the desktop shortcuts dialog. Keep in step with [novelTranslateKeys]. */
fun novelReaderShortcutSection() = ShortcutSection(
    "Novel reader",
    listOf(
        ShortcutEntry(listOf("T"), "Translate chapter"),
        ShortcutEntry(listOf("Shift+T"), "Translation options"),
    ),
)
