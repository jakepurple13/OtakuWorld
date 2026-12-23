package com.programmersbox.kmpuiviews.domain.aimodel

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ModelCatalogTest {

    @Test
    fun `download url is pinned to the revision`() {
        assertEquals(
            "https://huggingface.co/litert-community/Qwen3-1.7B/resolve/3e71fdc616e563401dead2e0992fbf39c79390f6/Qwen3-1.7B_dynamic_wi4b32_afp32.litertlm",
            ModelCatalog.qwen3.url,
        )
    }

    @Test
    fun `only the downloadable models have a spec`() {
        assertEquals(ModelCatalog.qwen3, ModelCatalog.spec(AiModelId.Qwen3))
        assertEquals(ModelCatalog.qwen3Light, ModelCatalog.spec(AiModelId.Qwen3Light))
        assertNull(ModelCatalog.spec(AiModelId.Nano))
        assertNull(ModelCatalog.spec(AiModelId.Own))
    }

    @Test
    fun `memory picks the model`() {
        assertEquals(Recommendation(AiModelId.Qwen3, false), recommend(DeviceSpecs(7_000_000_000, true), hasNano = false))
        assertEquals(Recommendation(AiModelId.Qwen3Light, false), recommend(DeviceSpecs(6_999_999_999, true), false))
        assertEquals(Recommendation(AiModelId.Qwen3Light, false), recommend(DeviceSpecs(4_000_000_000, true), false))
        assertEquals(Recommendation(AiModelId.Qwen3Light, true), recommend(DeviceSpecs(3_999_999_999, true), false))
    }

    @Test
    fun `nano wins on any phone that has it`() {
        assertEquals(Recommendation(AiModelId.Nano, false), recommend(DeviceSpecs(3_000_000_000, false), true))
        assertEquals(Recommendation(AiModelId.Nano, false), recommend(DeviceSpecs(8_000_000_000, true), true))
    }

    @Test
    fun `32-bit phones without nano get no recommendation`() {
        assertEquals(Recommendation(null, false), recommend(DeviceSpecs(8_000_000_000, false), false))
    }
}
