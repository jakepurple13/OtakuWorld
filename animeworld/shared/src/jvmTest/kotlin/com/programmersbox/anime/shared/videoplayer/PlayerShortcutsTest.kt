package com.programmersbox.anime.shared.videoplayer

import kotlin.test.Test
import kotlin.test.assertEquals

class PlayerShortcutsTest {
    @Test
    fun keysTextMatchesTodaysSheet() {
        assertEquals(
            listOf(
                "Space / K", "← / →", "J / L", "S", "↑ / ↓ / wheel", "M", "F / double-click", "C", "Shift + C", "U", "[ / ]",
                "Z", "Shift + Z", "+ / -", "Ctrl/⌘ + wheel", "0–9", "H / click", "?", "Esc",
            ),
            PlayerShortcuts.map { it.keysText },
        )
        assertEquals(
            listOf("Picture size: next preset", "Picture size: reset", "Zoom in / out", "Zoom around the pointer"),
            PlayerShortcuts.subList(11, 15).map { it.label },
        )
        assertEquals("This sheet", PlayerShortcuts.single { it.keys == listOf("?") }.label)
        assertEquals("Player shortcuts sheet", PlayerShortcuts.single { it.keys == listOf("?") }.listLabel)
    }

    @Test
    fun sectionTitle() {
        assertEquals("Video player", playerShortcutSection().title)
    }
}
