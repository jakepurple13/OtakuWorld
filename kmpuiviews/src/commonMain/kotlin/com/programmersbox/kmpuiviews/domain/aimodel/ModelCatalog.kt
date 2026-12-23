package com.programmersbox.kmpuiviews.domain.aimodel

/** Declaration order is the tile order, which is also the fallback order. */
enum class AiModelId { Nano, Qwen3, Qwen3Light, Own }

enum class RunMode { Fast, Slow }

data class ModelSpec(
    val id: AiModelId,
    val repo: String,
    val revision: String,
    val fileName: String,
    val sizeBytes: Long,
    val sha256: String,
    /** Weight cache the runtime writes next to the model, measured on one phone. Only the modes it runs in. */
    val cacheBytes: Map<RunMode, Long>,
    val fastFirst: Boolean,
    val factsChecked: Boolean,
) {
    // Pinned to the revision: these repos replace files under the same name.
    val url: String get() = "https://huggingface.co/$repo/resolve/$revision/$fileName"
}

object ModelCatalog {
    val qwen3 = ModelSpec(
        id = AiModelId.Qwen3,
        repo = "litert-community/Qwen3-1.7B",
        revision = "3e71fdc616e563401dead2e0992fbf39c79390f6",
        fileName = "Qwen3-1.7B_dynamic_wi4b32_afp32.litertlm",
        sizeBytes = 977184032,
        sha256 = "2a72330b504a6596d53a2c00923c57173b10f1b83e6a541213ffec08d1fc5de8",
        cacheBytes = mapOf(RunMode.Fast to 865_000_000, RunMode.Slow to 974_000_000),
        fastFirst = true,
        factsChecked = false,
    )

    val qwen3Light = ModelSpec(
        id = AiModelId.Qwen3Light,
        repo = "litert-community/Qwen3-0.6B",
        revision = "8d42ab5f1db14cad987fac57aeb17d070f9e180d",
        fileName = "Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm",
        sizeBytes = 343490560,
        sha256 = "bf1aba9ce8d963124407353c6aa4cbf72eba78db21ae133de983eac672ce83e0",
        cacheBytes = mapOf(RunMode.Slow to 339_000_000),
        fastFirst = false,
        factsChecked = false,
    )

    fun spec(id: AiModelId): ModelSpec? = when (id) {
        AiModelId.Qwen3 -> qwen3
        AiModelId.Qwen3Light -> qwen3Light
        AiModelId.Nano, AiModelId.Own -> null
    }

    /** False when the model got facts wrong in testing. Models that don't come from here count as checked. */
    fun factsChecked(id: AiModelId): Boolean = spec(id)?.factsChecked ?: true
}

data class DeviceSpecs(val totalMemoryBytes: Long, val runsLocalModels: Boolean)

data class Recommendation(val id: AiModelId?, val mayNotRun: Boolean)

// Phones sold as 8 GB report a bit under it. An estimate from one phone.
private const val QWEN3_MIN_MEMORY = 7_000_000_000L
private const val LIGHT_MIN_MEMORY = 4_000_000_000L

fun recommend(device: DeviceSpecs, hasNano: Boolean): Recommendation = when {
    hasNano -> Recommendation(AiModelId.Nano, mayNotRun = false)
    !device.runsLocalModels -> Recommendation(null, mayNotRun = false)
    device.totalMemoryBytes >= QWEN3_MIN_MEMORY -> Recommendation(AiModelId.Qwen3, mayNotRun = false)
    else -> Recommendation(AiModelId.Qwen3Light, mayNotRun = device.totalMemoryBytes < LIGHT_MIN_MEMORY)
}
