package com.programmersbox.kmpuiviews.presentation

import androidx.compose.ui.graphics.vector.ImageVector
import com.programmersbox.kmpuiviews.domain.aimodel.AiModelId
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

        assertEquals(1, sent.size)
    }

    @Test
    fun `two waiting notices are both on screen`() = runBlocking {
        val notices = AiNotices(createTestDataStoreHandling())
        notices.add(AiNotice.ProviderRemoved)
        notices.add(AiNotice.NowSlower(AiModelId.Qwen3))
        val notifier = DefaultInAppNotifier(this)

        val job = launch { showAiNotices(notices, notifier) { } }
        withTimeout(5_000) { notices.pending.first { it.isEmpty() } }
        job.cancel()

        assertEquals(2, notifier.banners.value.size)
        notifier.dismissAll()
    }

    @Test
    fun `notices name the model and never the hardware`() = runBlocking {
        assertEquals(
            listOf(
                "Gemma was removed because it was too heavy for most phones. Pick a new model to keep using AI.",
                "Qwen3 closed the app while it was being tested. You can test slower mode.",
                "Qwen3 closed the app. It will use slower mode from now on.",
                "Qwen3 Light was turned off because it closed the app.",
                "Qwen3 was turned off because it closed the app. Switched to your own model.",
                "That model file closed the app, so it wasn’t added.",
                "Your phone ran out of memory twice while using AI. Qwen3 Light needs less.",
            ),
            listOf(
                AiNotice.GemmaRemoved,
                AiNotice.CheckCrashed(AiModelId.Qwen3),
                AiNotice.NowSlower(AiModelId.Qwen3),
                AiNotice.TurnedOff(AiModelId.Qwen3Light, null),
                AiNotice.TurnedOff(AiModelId.Qwen3, AiModelId.Own),
                AiNotice.OwnFileCrashed,
                AiNotice.TryLight,
            ).map { it.text() },
        )
    }
}
