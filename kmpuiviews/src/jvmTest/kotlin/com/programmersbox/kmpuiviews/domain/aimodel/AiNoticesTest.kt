package com.programmersbox.kmpuiviews.domain.aimodel

import com.programmersbox.kmpuiviews.testing.createTestDataStoreHandling
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

class AiNoticesTest {
    private val dataStore = createTestDataStoreHandling()
    private val notices = AiNotices(dataStore)

    // These are on people's phones: a changed name drops the message
    private val stored = mapOf(
        """{"type":"GemmaRemoved"}""" to AiNotice.GemmaRemoved,
        """{"type":"CheckCrashed","id":"Qwen3"}""" to AiNotice.CheckCrashed(AiModelId.Qwen3),
        """{"type":"NowSlower","id":"Qwen3"}""" to AiNotice.NowSlower(AiModelId.Qwen3),
        """{"type":"TurnedOff","id":"Qwen3","switchedTo":null}""" to AiNotice.TurnedOff(AiModelId.Qwen3, null),
        """{"type":"TurnedOff","id":"Qwen3","switchedTo":"Qwen3Light"}""" to
            AiNotice.TurnedOff(AiModelId.Qwen3, AiModelId.Qwen3Light),
        """{"type":"OwnFileCrashed"}""" to AiNotice.OwnFileCrashed,
        """{"type":"TryLight"}""" to AiNotice.TryLight,
    )

    @Test
    fun `crash notices keep their stored form`() = runBlocking {
        dataStore.aiNotices.set(emptySet())
        stored.values.forEach { notices.add(it) }
        assertEquals(stored.keys, dataStore.aiNotices.get())
    }

    @Test
    fun `entries it can't read are skipped`() = runBlocking {
        dataStore.aiNotices.set(stored.keys + """{"type":"FromTheFuture"}""" + """{"type":"NowSlower","id":"Qwen9"}""" + "garbage")
        assertEquals(stored.values.toSet(), notices.pending.first().toSet())
    }
}
