package com.programmersbox.kmpuiviews.presentation

import androidx.compose.ui.graphics.vector.ImageVector
import com.programmersbox.kmpuiviews.domain.aimodel.AiNotice
import com.programmersbox.kmpuiviews.domain.aimodel.AiNotices
import com.programmersbox.kmpuiviews.testing.createTestDataStoreHandling
import com.programmersbox.sharedcomponents.notifier.BannerId
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals

class AiNoticeEffectTest {

    @Test
    fun `a pending notice is sent once and then cleared`() = runBlocking {
        val notices = AiNotices(createTestDataStoreHandling())
        notices.add(AiNotice.ProviderRemoved)
        val sent = mutableListOf<String?>()
        val notifier = object : InAppNotifier by DefaultInAppNotifier(this) {
            override fun info(
                title: String, subtitle: String?, icon: ImageVector?, action: String?,
                key: String?, durationMillis: Long?, onAction: suspend () -> Unit,
            ) = BannerId(0).also { sent += key }
        }

        val job = launch { showAiNotices(notices, notifier) { } }
        withTimeout(5_000) { notices.pending.first { it.isEmpty() } }
        // Anything sent twice would show up by now
        delay(200)
        job.cancel()

        assertEquals(listOf<String?>("ai-notice"), sent)
    }
}
