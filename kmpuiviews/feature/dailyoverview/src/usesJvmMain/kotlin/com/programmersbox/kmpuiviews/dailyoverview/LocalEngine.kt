package com.programmersbox.kmpuiviews.dailyoverview

import com.programmersbox.kmpuiviews.domain.aimodel.AiModelId
import com.programmersbox.kmpuiviews.domain.aimodel.LocalModels
import com.programmersbox.kmpuiviews.domain.aimodel.ModelCatalog
import com.programmersbox.kmpuiviews.domain.aimodel.RunMode
import com.programmersbox.kmpuiviews.domain.aitext.modelimport.LocalModel
import com.programmersbox.kmpuiviews.domain.dailyoverview.DailyFacts
import com.programmersbox.kmpuiviews.domain.dailyoverview.EngineStatus
import com.programmersbox.kmpuiviews.domain.dailyoverview.EngineTraits
import com.programmersbox.kmpuiviews.domain.dailyoverview.PromptStyle
import com.programmersbox.kmpuiviews.domain.dailyoverview.SummaryEngine
import com.programmersbox.kmpuiviews.domain.dailyoverview.SummaryEngineId
import com.programmersbox.kmpuiviews.domain.dailyoverview.SummaryPrompt
import com.programmersbox.kmpuiviews.domain.dailyoverview.liteRtDisplayName
import kotlinx.coroutines.flow.Flow
import org.jetbrains.compose.resources.getString
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.ai_model_qwen3
import otakuworld.kmpuiviews.generated.resources.ai_model_qwen3_light
import otakuworld.kmpuiviews.generated.resources.do_label_on_device
import otakuworld.kmpuiviews.generated.resources.do_local_model
import otakuworld.kmpuiviews.generated.resources.do_setup_download_model
import java.io.File

/** The model file [models] picked, run on this device. */
class LocalEngine(private val models: LocalModels) : SummaryEngine, LocalModel {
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
            factsChecked = id?.let(ModelCatalog::spec)?.factsChecked ?: true,
            waitsForTap = models.waitsForTap(),
        )
    }

    override suspend fun userStarted() = models.userStarted()

    override fun summarize(facts: DailyFacts): Flow<String> =
        generate(SummaryPrompt.system(facts.unit), SummaryPrompt.user(facts))

    override fun generate(system: String, user: String): Flow<String> = models.generate(system, user)

    // A turned-off own file can't answer, but the user can still replace or remove it.
    override suspend fun currentFile(): File? = models.active()?.file ?: models.fileOf(AiModelId.Own)

    override suspend fun verify(file: File) = models.check(AiModelId.Own, file, RunMode.Slow)

    override suspend fun install(file: File, replacing: String?) = models.install(file, replacing)

    override suspend fun remove(fileName: String) {
        AiModelId.entries.firstOrNull { models.fileOf(it)?.name == fileName }?.let { models.remove(it) }
    }
}
