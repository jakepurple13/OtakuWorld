package com.programmersbox.animeworldtv.setup

import android.util.Log
import androidx.compose.runtime.snapshotFlow
import androidx.navigation3.runtime.NavKey
import com.programmersbox.anime.shared.link.SetupStatus
import com.programmersbox.animeworldtv.home.TvHome
import com.programmersbox.animeworldtv.link.PairPhone
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val TAG = "SetupPages"

/** What a new TV starts with. */
@Serializable
data object WelcomeKey : NavKey

/** The code, for a phone that is about to set the TV up. */
@Serializable
data object SetupPairKey : NavKey

/** How far the setup is. */
@Serializable
data object SetupStepsKey : NavKey

/** The Extensions page, as a step of the way without a phone. */
@Serializable
data object SetupExtensionsKey : NavKey

/** The styles of the player, after the last step of either way. */
@Serializable
data object SetupStyleKey : NavKey

/** Nothing is left to do, and nothing went wrong. */
val SetupState.isFinished get() = isOver && steps.all { it.status == SetupStatus.Done }

private val SetupState.key get() = phoneId to id

/**
 * Leads through the first run, and opens the steps of a setup when one comes in. Lives as long as the app, because Android's
 * install pages can end the activity.
 *
 * @param setups the last setup, or null before the first
 * @param extensions knows what became of the extensions, which can change after the end of a setup
 * @param patience how long the start may wait for the first page
 */
class SetupPages(
    private val navigation: Navigation3Actions,
    private val setups: StateFlow<SetupState?>,
    private val settings: DataStoreHandling,
    private val extensions: ExtensionSetup,
    private val front: TvFront,
    private val use: TvUse,
    private val patience: Duration = 3.seconds,
) {
    private val quietly = CoroutineExceptionHandler { _, e -> Log.e(TAG, "Failed: ${e::class.simpleName}") }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main + quietly)

    private val _isReady = MutableStateFlow(false)

    /** Whether it is known which page is the first. Nothing is drawn before. */
    val isReady: StateFlow<Boolean> = _isReady.asStateFlow()

    /** The setup that the user is done with. */
    private val dismissed = MutableStateFlow<Pair<String, Long>?>(null)

    /** The setup that the steps show. Null while they wait for the phone. */
    val shown: StateFlow<SetupState?> = combine(setups, dismissed, extensions.rows, extensions.isSkipped) { setup, dismissed, rows, isSkipped ->
        setup?.takeIf { it.key != dismissed }?.asOf(rows, isSkipped)
    }.stateIn(scope, SharingStarted.Eagerly, null)

    init {
        scope.launch {
            try {
                chooseFirstPage()
            } finally {
                _isReady.value = true
            }
        }
        scope.launch {
            isReady.first { it }
            shown.filterNotNull().distinctUntilChangedBy { it.key }.collectLatest { openStepsOf(it) }
        }
        scope.launch {
            isReady.first { it }
            shown.map { setup -> setup?.takeIf { it.isFinished }?.key }.distinctUntilChanged().filterNotNull().collectLatest { endFirstRun(it) }
        }
    }

    // region The first page

    private suspend fun chooseFirstPage() {
        val isNew = withTimeoutOrNull(patience) { isNew() }
        when {
            // Somebody with many extensions shouldn't be welcomed. A new TV asks again at its next start.
            isNew == null -> scope.launch { isNew() }
            // Not over something from a phone
            isNew && navigation.backStack.toList() == listOf(TvHome) -> navigation.navBackStack.replaceStack(listOf(WelcomeKey))
        }
    }

    private suspend fun isNew(): Boolean {
        if (settings.hasGoneThroughOnboarding.get()) return false
        if (!use.isUsed()) return true
        // Somebody had this app before it knew a first run
        saveAsSetUp()
        return false
    }

    private suspend fun saveAsSetUp() = settings.hasGoneThroughOnboarding.set(true)

    // endregion

    // region The steps

    private suspend fun openStepsOf(setup: SetupState) {
        val hadToWait = front.isBusy
        front.awaitFree()
        val now = shown.value?.takeIf { it.key == setup.key } ?: return
        // It went well meanwhile
        if (hadToWait && now.isFinished) return
        openSteps()
    }

    /** The first run is over with a setup that went well, but nobody is pulled out of the page they are on. */
    private suspend fun endFirstRun(setup: Pair<String, Long>) {
        if (WelcomeKey !in navigation.backStack) return
        saveAsSetUp()
        snapshotFlow { WelcomeKey !in navigation.backStack || navigation.backStack.last() == WelcomeKey }.first { it }
        // Another one can have come in since
        val isFinished = shown.value?.let { it.key == setup && it.isFinished } == true
        if (isFinished && WelcomeKey in navigation.backStack) {
            // Whoever has left the steps isn't asked for a style
            dismiss()
            navigation.homeScreenNavigate(TvHome)
        }
    }

    /** On top of whatever is open. */
    fun openSteps() {
        if (navigation.backStack.lastOrNull() == SetupStepsKey) return
        // Back from the steps shouldn't lead to a code that was used. The steps may be on the stack only once.
        listOf(SetupPairKey, PairPhone, SetupStepsKey).forEach(navigation::remove)
        navigation.navigate(SetupStepsKey)
    }

    // endregion

    /**
     * For a page that the user chose outside of the app. After what the user types now. Not over the first run or an episode,
     * and not after them either: [onDropped] runs then.
     */
    fun openOnTop(onDropped: () -> Unit = {}, open: () -> Unit) {
        scope.launch {
            isReady.first { it }
            front.awaitTyped()
            if (!front.isBusy && WelcomeKey !in navigation.backStack) open() else onDropped()
        }
    }

    // region What the user chooses

    /** A setup that has ended isn't what comes next. */
    fun showCode() {
        dismiss()
        navigation.remove(SetupStepsKey)
        navigation.navigate(SetupPairKey)
    }

    /** The phone is linked, and asks its user now what to send. */
    fun onLinked() {
        // The user can have left the code by then
        if (SetupPairKey in navigation.backStack) openSteps()
    }

    fun useRemote() {
        navigation.remove(SetupPairKey)
        if (WelcomeKey in navigation.backStack) navigation.navigate(SetupExtensionsKey)
    }

    /** One of the ways ends here. The first run doesn't come again, and goes on with the player's style. */
    fun finish() = end {}

    /** As [finish], for a user who has seen how the setup ended. */
    fun done() = end(::dismiss)

    /** [onEnd] runs together with the change of the page, or the steps would show something else before it. */
    private fun end(onEnd: () -> Unit) {
        if (WelcomeKey !in navigation.backStack) {
            scope.launch { saveAsSetUp() }
            onEnd()
            navigation.remove(SetupStepsKey)
            return
        }
        val page = navigation.backStack.last()
        val setup = setups.value?.key
        // On its own, so that a slow one goes on when nobody waits for it anymore
        val saving = scope.launch { saveAsSetUp() }
        scope.launch {
            // First, so that nothing that happens on the next page can bring the first run back
            withTimeoutOrNull(patience) { saving.join() }
            // The user has gone on, a phone plays something, or the steps show another setup. The way ends there again.
            if (navigation.backStack.last() != page || setups.value?.key != setup) return@launch
            onEnd()
            navigation.homeScreenNavigate(TvHome)
            navigation.navigate(SetupStyleKey)
        }
    }

    private fun dismiss() {
        setups.value?.takeIf { it.isOver }?.let { dismissed.value = it.key }
    }

    // endregion
}
