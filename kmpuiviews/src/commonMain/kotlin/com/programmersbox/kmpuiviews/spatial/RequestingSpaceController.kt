package com.programmersbox.kmpuiviews.spatial

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.programmersbox.kmpuiviews.utils.OtakuLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds

enum class SpaceResult { Success, Unsupported, Error }

/**
 * A switch takes about half a second. The system's own request has no limit and could wait forever.
 * Only time in front counts, because the system waits with the switch while its own dialog covers the app.
 */
private val SwitchTimeout = 5.seconds

/**
 * Asks for one space at a time. Only the system decides which space the app is in. [centerWindow] returns once the app
 * window is where Home Space should open, which has to be true while [leavingFullSpace].
 */
@Stable
class RequestingSpaceController(
    private val scope: CoroutineScope,
    private val request: suspend (Space) -> SpaceResult,
    private val onFailed: () -> Unit,
    private val centerWindow: suspend () -> Unit = {},
) : SpaceController {
    private val systemSpace = MutableStateFlow(Space.Home)
    private val resumed = MutableStateFlow(false)

    override var space by mutableStateOf(Space.Home)
        private set
    override var switching by mutableStateOf(false)
        private set

    var leavingFullSpace by mutableStateOf(false)
        private set

    private var savedSurroundings by mutableStateOf(Surroundings.MyRoom)
    override val surroundings: Surroundings get() = savedSurroundings

    init {
        scope.launch { xrSurroundings.asFlow().collect { savedSurroundings = it } }
    }

    override fun enterFullSpace() = switchTo(Space.Full)

    override fun exitFullSpace() = switchTo(Space.Home)

    override fun setSurroundings(value: Surroundings) {
        scope.launch { xrSurroundings.set(value) }
    }

    /** Called from the composition when spatial UI turns on or off. */
    fun onSystemSpace(space: Space) {
        this.space = space
        systemSpace.value = space
    }

    /** Called when the app comes to the front, and when something covers it. */
    fun onResumed(resumed: Boolean) {
        this.resumed.value = resumed
    }

    private fun switchTo(target: Space) {
        if (switching || space == target) return
        switching = true
        leavingFullSpace = target == Space.Home
        scope.launch {
            try {
                val arrived = merge(flow { emit(arrive(target)) }, timeout()).first()
                if (!arrived) onFailed()
            } finally {
                switching = false
                leavingFullSpace = false
            }
        }
    }

    private suspend fun arrive(target: Space): Boolean {
        if (target == Space.Home) centerWindow()
        if (requestOrError(target) != SpaceResult.Success) return false
        // Success can come while the app is still leaving the other space.
        systemSpace.first { it == target }
        return true
    }

    private suspend fun requestOrError(target: Space): SpaceResult = try {
        request(target)
    } catch (e: Exception) {
        // Only our own cancellation goes on. The system's request may also throw one when it gives up by itself.
        currentCoroutineContext().ensureActive()
        OtakuLogger.w("SpaceController", "Can't switch to $target", e)
        SpaceResult.Error
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun timeout(): Flow<Boolean> = resumed.transformLatest { resumed ->
        if (resumed) {
            delay(SwitchTimeout)
            emit(false)
        }
    }
}
