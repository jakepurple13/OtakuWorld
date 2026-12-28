package com.programmersbox.kmpuiviews.presentation.tips

import com.programmersbox.kmpuiviews.testing.EveryPlatformFeature
import com.programmersbox.kmpuiviews.testing.NoPlatformFeature
import kotlin.test.Test
import kotlin.test.assertEquals

class SharedTipsTest {
    private fun description(title: String, tips: List<com.programmersbox.kmpuiviews.utils.Tip>) =
        tips.firstOrNull { it.title == title }?.description

    @Test
    fun `the description tip needs translation`() {
        val title = "Hold a description"
        assertEquals("Translates it.", description(title, sharedTips(NoPlatformFeature.copy(translation = true))))
        assertEquals(null, description(title, sharedTips(EveryPlatformFeature.copy(translation = false))))
    }

    @Test
    fun `the notification tip only mentions reminders with chapter notifications`() {
        val title = "Swipe history or notifications"
        assertEquals(
            "Swipe a row to delete it. Swipe a saved notification right to set a reminder.",
            description(title, sharedTips(NoPlatformFeature.copy(chapterNotifications = true))),
        )
        assertEquals("Swipe a row to delete it.", description(title, sharedTips(EveryPlatformFeature.copy(chapterNotifications = false))))
    }
}
