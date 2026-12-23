package com.programmersbox.kmpuiviews.domain.dailyoverview

import kotlinx.coroutines.CancellationException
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

    /** The first ready engine in [order], or Template when there is none. */
    suspend fun resolve(order: List<SummaryEngineId>): SummaryEngine =
        order.firstNotNullOfOrNull { ready(it) } ?: template

    /** True after a crash. Nothing may start by itself then, whichever engine would run. */
    suspend fun waitsForTap(): Boolean = engines.any { it.traits().waitsForTap }

    /** Call when the user starts AI themselves. */
    suspend fun userStarted() = engines.forEach { it.userStarted() }

    /** The registered engine for [id], or Template when this platform does not have it. */
    fun engine(id: SummaryEngineId): SummaryEngine = byId[id] ?: template

    private suspend fun ready(id: SummaryEngineId): SummaryEngine? =
        byId[id]?.takeIf { it.safeStatus() == EngineStatus.Ready }

    /** A status check that throws (e.g. an unreadable model folder) counts as needing setup. */
    private suspend fun SummaryEngine.safeStatus(): EngineStatus = try {
        status()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        EngineStatus.NeedsSetup(getString(Res.string.do_setup_error))
    }
}
