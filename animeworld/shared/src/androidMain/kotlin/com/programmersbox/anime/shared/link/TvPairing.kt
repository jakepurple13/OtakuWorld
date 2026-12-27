package com.programmersbox.anime.shared.link

import com.programmersbox.kmpuiviews.presentation.navactions.ExtraQrCode
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What became of the code that was scanned last. */
sealed interface PairingState {
    data object Nothing : PairingState

    /** Waits for [TvPairing.start]. */
    class Scanned(val tvName: String) : PairingState
    class Linking(val tvName: String) : PairingState
    /** @param wantsSetup the TV waits to be set up, and the user wasn't asked yet */
    class Linked(val tv: LinkedTv, val wantsSetup: Boolean = false) : PairingState

    /** The [message] is for the user. */
    class Failed(val message: String) : PairingState
}

/**
 * Links the TV whose code was scanned. A code works once, so this lives longer than the page, which can be made anew at any
 * time. Only for the main thread.
 *
 * @param scope on the main thread
 * @param pair see [TvLink.pair]
 */
class TvPairing(private val scope: CoroutineScope, private val pair: suspend (LinkInvite) -> Result<LinkedTv>) {
    private val _state = MutableStateFlow<PairingState>(PairingState.Nothing)
    val state: StateFlow<PairingState> = _state.asStateFlow()

    private var invite: LinkInvite? = null
    private var job: Job? = null

    /** Takes the [text] of a TV's code. Does nothing while the same one is in use. */
    fun offer(text: String) {
        val offered = LinkInvite.decode(text) ?: return
        val isInUse = _state.value.let { it is PairingState.Scanned || it is PairingState.Linking }
        if (isInUse && offered == invite) return
        job?.cancel()
        invite = offered
        _state.value = PairingState.Scanned(offered.tvName)
    }

    fun start() {
        val invite = invite?.takeIf { _state.value is PairingState.Scanned } ?: return
        _state.value = PairingState.Linking(invite.tvName)
        job = scope.launch {
            _state.value = pair(invite).fold({ PairingState.Linked(it, invite.forSetup) }, { PairingState.Failed(it.message.orEmpty()) })
        }
    }

    /** The user is asked now what to send, so that it doesn't happen again. */
    fun setupOpened() = _state.update { if (it is PairingState.Linked) PairingState.Linked(it.tv) else it }

    /** Forgets the code, and stops linking if that isn't done. */
    fun cancel() {
        job?.cancel()
        invite = null
        _state.value = PairingState.Nothing
    }
}

/** Lets the app's scanner read a TV's code. */
class TvQrCode(private val pairing: TvPairing) : ExtraQrCode {
    override val hint = "Point at a shared QR code, or at the one on your TV"

    override fun accepts(text: String) = LinkInvite.decode(text) != null

    override fun open(text: String, navController: NavigationActions) {
        val pages = (navController as? Navigation3Actions)?.backStack.orEmpty()
        pairing.offer(text)
        if (pages.lastOrNull() != LinkTv) {
            // It may be there only once
            navController.remove(LinkTv)
            navController.navigate(LinkTv)
        }
    }
}
