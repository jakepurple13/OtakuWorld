package com.programmersbox.kmpuiviews.dailyoverview

import com.programmersbox.kmpuiviews.domain.aimodel.AiModelId
import com.programmersbox.kmpuiviews.domain.aimodel.LocalModels
import com.programmersbox.kmpuiviews.domain.aimodel.ModelCatalog
import com.programmersbox.kmpuiviews.domain.dailyoverview.DailyFacts
import com.programmersbox.kmpuiviews.domain.dailyoverview.EngineStatus
import com.programmersbox.kmpuiviews.domain.dailyoverview.EngineTraits
import com.programmersbox.kmpuiviews.domain.dailyoverview.PromptStyle
import com.programmersbox.kmpuiviews.domain.dailyoverview.SummaryEngine
import com.programmersbox.kmpuiviews.domain.dailyoverview.SummaryEngineId
import com.programmersbox.kmpuiviews.domain.dailyoverview.SummaryPrompt
import com.programmersbox.kmpuiviews.domain.dailyoverview.liteRtDisplayName
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import org.jetbrains.compose.resources.getString
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.ai_model_qwen3
import otakuworld.kmpuiviews.generated.resources.ai_model_qwen3_light
import otakuworld.kmpuiviews.generated.resources.do_label_on_device
import otakuworld.kmpuiviews.generated.resources.do_local_model
import otakuworld.kmpuiviews.generated.resources.do_setup_download_model

/** The model file [models] picked, run on this device. */
class LocalEngine(private val models: LocalModels) : SummaryEngine {
    override val id = SummaryEngineId.Local
    override val onDevice = true

    override suspend fun label(): String = getString(Res.string.do_label_on_device, shortName())

    override suspend fun shortName(): String {
        val model = models.active()
        return when (model?.id) {
            AiModelId.Qwen3 -> getString(Res.string.ai_model_qwen3)
            AiModelId.Qwen3Light -> getString(Res.string.ai_model_qwen3_light)
            AiModelId.Own -> liteRtDisplayName(model.file.name)
            AiModelId.Nano, null -> getString(Res.string.do_local_model)
        }
    }

    override suspend fun status(): EngineStatus =
        if (models.active() != null) EngineStatus.Ready
        else EngineStatus.NeedsSetup(getString(Res.string.do_setup_download_model))

    override suspend fun prepare() = models.start()

    override suspend fun runs(model: AiModelId) = models.active()?.id == model

    override suspend fun traits(): EngineTraits {
        val id = models.active()?.id
        return EngineTraits(
            promptStyle = when (id) {
                AiModelId.Qwen3 -> PromptStyle.Qwen3
                AiModelId.Qwen3Light, AiModelId.Own -> PromptStyle.Small
                AiModelId.Nano, null -> PromptStyle.Standard
            },
            factsChecked = id == null || ModelCatalog.factsChecked(id),
            waitsForTap = models.waitsForTap(),
        )
    }

    override val waiting get() = models.waiting

    override suspend fun userStarted() = models.userStarted()

    override fun summarize(facts: DailyFacts): Flow<String> = flow {
        if (traits().promptStyle == PromptStyle.Standard) {
            emitAll(generate(SummaryPrompt.system(facts.unit), SummaryPrompt.user(facts)))
        } else {
            emitAll(generate(SummaryPrompt.plainSystem(facts.unit), SummaryPrompt.plainUser(facts)))
        }
    }

    override fun generate(system: String, user: String): Flow<String> = models.generate(system, user)
}
