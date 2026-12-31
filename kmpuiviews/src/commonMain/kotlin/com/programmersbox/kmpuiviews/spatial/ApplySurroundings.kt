package com.programmersbox.kmpuiviews.spatial

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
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

    /** The room at [PausedOpacity] with nothing but black behind it, which is what [dimRoom] lets through. */
    fun showDimmableRoom()

    /** After [showDimmableRoom], and always below 1: a change to or from that blacks out the whole view. */
    fun dimRoom(opacity: Float)

    /** Leaves the choice to the system, as it was before the app asked for anything. */
    fun clear()

    /** Called after [clear], unless that failed: the scene may still be up then. */
    fun release(scene: Scene)
}

/** How bright the room is. All but [Full] need [SurroundingsEnvironment.showDimmableRoom]. */
enum class RoomLight { Full, Paused, Playing }

/** How much of the room is there while an episode is paused. It looks the same as all of it. */
const val PausedOpacity = 0.99f

/** How much of the room is left while an episode plays. */
private const val PlayingOpacity = 0.3f

/** The light for an open episode if the user [dims] the room for it. [playing] is null while none is open. */
fun roomLight(dims: Flow<Boolean>, playing: Flow<Boolean?>): Flow<RoomLight> = combine(dims, playing) { dim, isPlaying ->
    when {
        !dim || isPlaying == null -> RoomLight.Full
        isPlaying -> RoomLight.Playing
        else -> RoomLight.Paused
    }
}

private suspend fun fadeLight(from: Float, to: Float, onOpacity: (Float) -> Unit) =
    animate(from, to, animationSpec = tween(durationMillis = 800)) { value, _ -> onOpacity(value) }

private enum class Shown { Room, DimmableRoom, Scene }

/** The system fades the whole view to black and back for each change of [Shown], one after the other. */
private val SystemFade = 1.5.seconds

/** How often to ask for the room before giving up until the choice or the light changes. */
private const val RoomTries = 3

/**
 * Shows the latest of [choices] until it is cancelled. Quick changes don't pile up: after one, the next waits for the
 * system's fade. The scene is loaded when it is first needed, and then kept.
 *
 * @param light For the room only: a scene can't get darker, because the room would show through it.
 * @param fade Calls back with each opacity on the way, the last one included.
 */
suspend fun <Scene : Any> applySurroundings(
    choices: Flow<Surroundings>,
    environment: SurroundingsEnvironment<Scene>,
    light: Flow<RoomLight> = flowOf(RoomLight.Full),
    fade: suspend (from: Float, to: Float, onOpacity: (Float) -> Unit) -> Unit = ::fadeLight,
) {
    var loaded: Scene? = null
    try {
        coroutineScope {
            // Outside collectLatest, so that a new choice doesn't start the loading over.
            val scene = async(start = CoroutineStart.LAZY) { orNull("load the scene") { environment.load() }.also { loaded = it } }
            var shown: Shown? = null
            var systemFade: Job? = null
            var opacity = PausedOpacity
            // Each preference that is saved sends the same values again, which must not start a fade over
            combine(choices, light, ::Pair).distinctUntilChanged().collectLatest { (choice, light) ->
                systemFade?.join()
                val wanted = when {
                    choice == Surroundings.Virtual -> Shown.Scene
                    light == RoomLight.Full -> Shown.Room
                    else -> Shown.DimmableRoom
                }
                var tries = 0
                while (wanted != shown) {
                    // Null after a failure: part of it may show, so anything is worth asking for again.
                    shown = orNull("show $wanted") {
                        when (wanted) {
                            Shown.Room -> environment.showRoom()
                            Shown.DimmableRoom -> environment.showDimmableRoom()
                            Shown.Scene -> environment.showScene(scene.await())
                        }
                        wanted
                    }
                    opacity = PausedOpacity
                    systemFade = launch { delay(SystemFade) }
                    // The room is tried again, or it would stay dark after an episode
                    if (shown != null || wanted != Shown.Room || ++tries == RoomTries) break
                    systemFade?.join()
                }
                if (shown != Shown.DimmableRoom) return@collectLatest
                val target = if (light == RoomLight.Playing) PlayingOpacity else PausedOpacity
                if (opacity == target) return@collectLatest
                systemFade?.join()
                orNull("dim the room") {
                    fade(opacity, target) {
                        environment.dimRoom(it)
                        opacity = it
                    }
                }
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
