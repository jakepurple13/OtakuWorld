package com.programmersbox.kmpuiviews.presentation.components.moods

import kotlin.test.Test
import kotlin.test.assertEquals

class MoodPillsTest {
    @Test
    fun `shared moods go first`() {
        assertEquals(listOf("epic", "cozy") to 1, pillOrder(listOf("cozy", "dark", "epic"), listOf("epic"), 2))
    }

    @Test
    fun `no overflow when it fits`() {
        assertEquals(listOf("cozy") to 0, pillOrder(listOf("cozy"), emptyList(), 2))
    }

    @Test
    fun `shared match ignores case`() {
        assertEquals(listOf("Epic", "cozy") to 1, pillOrder(listOf("cozy", "dark", "Epic"), listOf("epic"), 2))
    }
}
