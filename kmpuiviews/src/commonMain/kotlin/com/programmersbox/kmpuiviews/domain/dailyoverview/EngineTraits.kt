package com.programmersbox.kmpuiviews.domain.dailyoverview

/** How prompts are worded. [Small] is for Qwen3 Light and the user's own file. */
enum class PromptStyle { Standard, Qwen3, Small }

data class EngineTraits(
    val promptStyle: PromptStyle = PromptStyle.Standard,
    /** False when the model got facts wrong in testing, so features that state facts stay off. */
    val factsChecked: Boolean = true,
    /** True after a crash, until the user starts AI themselves. */
    val waitsForTap: Boolean = false,
)
