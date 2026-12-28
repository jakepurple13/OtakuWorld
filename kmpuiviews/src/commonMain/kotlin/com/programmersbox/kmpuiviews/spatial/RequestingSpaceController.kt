package com.programmersbox.kmpuiviews.spatial

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

enum class SpaceResult { Success, Unsupported, Error }

/** A switch takes about half a second. The system's own request has no limit and could wait forever. */
private val SwitchTimeout = 5.seconds

/** Asks for one space at a time. Only the system decides which space the app is in. */
@Stable
class RequestingSpaceController(
    private val scope: CoroutineScope,
    private val request: suspend (Space) -> SpaceResult,
    private val onFailed: () -> Unit,
) : SpaceController {
    private val systemSpace = MutableStateFlow(Space.Home)

    override var space by mutableStateOf(Space.Home)
        private set
    override var switching by mutableStateOf(false)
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

    private fun switchTo(target: Space) {
        if (switching || space == target) return
        switching = true
        scope.launch {
            try {
                val arrived = withTimeoutOrNull(SwitchTimeout) {
                    val accepted = request(target) == SpaceResult.Success
                    // Success can come while the app is still leaving the other space.
                    if (accepted) systemSpace.first { it == target }
                    accepted
                }
                if (arrived != true) onFailed()
            } finally {
                switching = false
            }
        }
    }
}
