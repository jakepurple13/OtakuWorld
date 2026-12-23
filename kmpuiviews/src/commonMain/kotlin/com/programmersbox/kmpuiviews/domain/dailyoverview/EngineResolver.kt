package com.programmersbox.kmpuiviews.domain.dailyoverview

import com.programmersbox.kmpuiviews.domain.aimodel.AiModelId
import com.programmersbox.kmpuiviews.domain.aitext.engineOrder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import org.jetbrains.compose.resources.getString
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.do_setup_error

/** Automatic order for this platform. Template is always the final fallback. */
expect val platformAutomaticOrder: List<SummaryEngineId>

class EngineResolver(
    private val engines: List<SummaryEngine>,
) {
    private val byId = engines.associateBy { it.id }
    private val template = byId[SummaryEngineId.Template] ?: TemplateEngine()

    /**
     * The first ready engine on [platform], or Template when there is none. The [picked] model file goes
     * first, but only when it is the one that would answer: another file must not jump ahead of Nano.
     */
    suspend fun resolve(platform: List<SummaryEngineId>, picked: suspend () -> AiModelId?): SummaryEngine {
        engines.forEach { it.prepare() }
        val first = picked()?.takeIf { model -> engines.any { it.safeRuns(model) } }
        return engineOrder(first, platform).firstNotNullOfOrNull { ready(it) } ?: template
    }

    /** True after a crash. Nothing may start by itself then, whichever engine would run. */
    suspend fun waitsForTap(): Boolean = engines.any { it.traits().waitsForTap }

    /** [waitsForTap] as it changes. */
    val waiting: Flow<Boolean> = combine(engines.map { it.waiting } + flowOf(false)) { waits -> waits.any { it } }

    /** Call when the user starts AI themselves. */
    suspend fun userStarted() = engines.forEach { it.userStarted() }

    /** The registered engine for [id], or Template when this platform does not have it. */
    fun engine(id: SummaryEngineId): SummaryEngine = byId[id] ?: template

    private suspend fun ready(id: SummaryEngineId): SummaryEngine? =
        byId[id]?.takeIf { it.safeStatus() == EngineStatus.Ready }

    private suspend fun SummaryEngine.safeRuns(model: AiModelId): Boolean = try {
        runs(model)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

    /** A status check that throws (e.g. an unreadable model folder) counts as needing setup. */
    private suspend fun SummaryEngine.safeStatus(): EngineStatus = try {
        status()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        EngineStatus.NeedsSetup(getString(Res.string.do_setup_error))
    }
}
