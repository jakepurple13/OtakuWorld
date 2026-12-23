package com.programmersbox.kmpuiviews.dailyoverview

import com.programmersbox.kmpuiviews.domain.aimodel.LocalModelRunner
import com.programmersbox.kmpuiviews.domain.aitext.modelimport.LocalModel
import com.programmersbox.kmpuiviews.domain.aitext.modelimport.ModelImporter
import com.programmersbox.kmpuiviews.domain.dailyoverview.DailyFacts
import com.programmersbox.kmpuiviews.domain.dailyoverview.EngineStatus
import com.programmersbox.kmpuiviews.domain.dailyoverview.SummaryEngine
import com.programmersbox.kmpuiviews.domain.dailyoverview.SummaryEngineId
import com.programmersbox.kmpuiviews.domain.dailyoverview.SummaryPrompt
import com.programmersbox.kmpuiviews.domain.dailyoverview.liteRtDisplayName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.getString
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.do_label_on_device
import otakuworld.kmpuiviews.generated.resources.do_local_model
import otakuworld.kmpuiviews.generated.resources.do_setup_download_model
import java.io.File

/** The newest `.litertlm` file in [modelsDir], run on this device by [runner]. */
class LocalEngine(
    private val modelsDir: File,
    private val runner: LocalModelRunner,
) : SummaryEngine, LocalModel {
    override val id = SummaryEngineId.Local
    override val onDevice = true

    override suspend fun label(): String = getString(Res.string.do_label_on_device, shortName())

    override suspend fun shortName(): String =
        currentFile()?.let { liteRtDisplayName(it.name) } ?: getString(Res.string.do_local_model)

    override suspend fun status(): EngineStatus =
        if (currentFile() != null) EngineStatus.Ready
        else EngineStatus.NeedsSetup(getString(Res.string.do_setup_download_model))

    override fun summarize(facts: DailyFacts): Flow<String> =
        generate(SummaryPrompt.system(facts.unit), SummaryPrompt.user(facts))

    override fun generate(system: String, user: String): Flow<String> = flow {
        val file = currentFile() ?: error("$id is not set up")
        emitAll(runner.generate(file, fast = false, system, user))
    }

    override suspend fun currentFile(): File? = withContext(Dispatchers.IO) {
        modelsDir.listFiles().orEmpty()
            .filter { it.isFile && it.name.endsWith(ModelImporter.EXTENSION, ignoreCase = true) }
            .maxByOrNull { it.lastModified() }
    }

    override suspend fun verify(file: File) = runner.check(file, fast = false)
}
