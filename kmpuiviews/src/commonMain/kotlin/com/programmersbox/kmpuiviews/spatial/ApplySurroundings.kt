package com.programmersbox.kmpuiviews.spatial

import com.programmersbox.kmpuiviews.utils.OtakuLogger
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds

/**
 * What the headset can show around the app. Everything it is asked to show is a preference the system may ignore, and
 * every call may throw.
 */
interface SurroundingsEnvironment<Scene : Any> {
    suspend fun load(): Scene

    /** A scene that was shown may stay behind the room until [clear]. */
    fun showRoom()

    /** Null shows the system's own environment. */
    fun showScene(scene: Scene?)

    /** Leaves the choice to the system, as it was before the app asked for anything. */
    fun clear()

    /** Called after [clear], unless that failed: the scene may still be up then. */
    fun release(scene: Scene)
}

/** The system fades the whole view to black and back for each change, one after the other. */
private val SystemFade = 1.5.seconds

/**
 * Shows the latest of [choices] until it is cancelled. Quick changes don't pile up: after one, the next waits for the
 * system's fade. The scene is loaded when it is first needed, and then kept.
 */
suspend fun <Scene : Any> applySurroundings(choices: Flow<Surroundings>, environment: SurroundingsEnvironment<Scene>) {
    var loaded: Scene? = null
    try {
        coroutineScope {
            // Outside collectLatest, so that a new choice doesn't start the loading over.
            val scene = async(start = CoroutineStart.LAZY) { orNull("load the scene") { environment.load() }.also { loaded = it } }
            var shown: Surroundings? = null
            var fade: Job? = null
            choices.collectLatest { choice ->
                fade?.join()
                if (choice == shown) return@collectLatest
                // Null after a failure: part of the choice may show, so any choice is worth asking for again.
                shown = orNull("show $choice") {
                    when (choice) {
                        Surroundings.MyRoom -> environment.showRoom()
                        Surroundings.Virtual -> environment.showScene(scene.await())
                    }
                    choice
                }
                fade = launch { delay(SystemFade) }
            }
        }
    } finally {
        try {
            environment.clear()
            loaded?.let(environment::release)
        } catch (e: Exception) {
            OtakuLogger.w("Surroundings", "Can't clear the surroundings", e)
        }
    }
}

private suspend fun <T : Any> orNull(what: String, block: suspend () -> T): T? = try {
    block()
} catch (e: Exception) {
    // SceneCore also throws a CancellationException when it gives up by itself.
    currentCoroutineContext().ensureActive()
    OtakuLogger.w("Surroundings", "Can't $what", e)
    null
}
