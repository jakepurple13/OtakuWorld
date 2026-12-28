package com.programmersbox.animeworldtv.setup

import android.util.Log
import androidx.compose.runtime.snapshotFlow
import androidx.navigation3.runtime.NavKey
import com.programmersbox.anime.shared.link.SetupStatus
import com.programmersbox.animeworldtv.home.TvHome
import com.programmersbox.animeworldtv.link.PairPhone
import com.programmersbox.animeworldtv.onboarding.OnboardingKey
import com.programmersbox.animeworldtv.onboarding.TvOnboarding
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

/** Nothing is left to do, and nothing went wrong. */
val SetupState.isFinished get() = isOver && steps.all { it.status == SetupStatus.Done }

internal val SetupState.key get() = phoneId to id

/**
 * Welcomes a new user, whom [TvOnboarding] leads on from there, and opens the steps of a setup when one comes in. Lives as
 * long as the app, because Android's install pages can end the activity.
 *
 * @param setups the last setup, or null before the first
 * @param extensions knows what became of the extensions, which can change after the end of a setup
 * @param onboarding what comes after either way
 * @param patience how long the start may wait for the first page
 */
class SetupPages(
    private val navigation: Navigation3Actions,
    private val setups: StateFlow<SetupState?>,
    private val settings: DataStoreHandling,
    private val extensions: ExtensionSetup,
    private val front: TvFront,
    private val use: TvUse,
    private val onboarding: TvOnboarding,
    private val patience: Duration = 3.seconds,
) {
    private val quietly = CoroutineExceptionHandler { _, e -> Log.e(TAG, "Failed: ${e::class.simpleName}") }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main + quietly)

    private val _isReady = MutableStateFlow(false)

    /** Whether it is known which page is the first. Nothing is drawn before. */
    val isReady: StateFlow<Boolean> = _isReady.asStateFlow()

    /** The setup that was there before the user began anew with [runAgain]. */
    private var earlier: Pair<String, Long>? = null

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
            shown.map { setup -> setup?.takeIf { it.isFinished }?.key }.distinctUntilChanged().filterNotNull().collectLatest { goOnAfter(it) }
        }
    }

    // region The first page

    private suspend fun chooseFirstPage() {
        val isNew = withTimeoutOrNull(patience) { isNew() }
        when {
            // Somebody with many extensions shouldn't be welcomed. A new TV asks again at its next start.
            isNew == null -> scope.launch { if (isNew()) letInWithoutWelcome() }
            !isNew -> Unit
            // Not over something from a phone
            navigation.backStack.toList() != listOf(TvHome) -> scope.launch { letInWithoutWelcome() }
            else -> {
                // Android had ended the process on a step
                navigation.navBackStack.replaceStack(if (onboarding.goOn()) listOf(WelcomeKey, OnboardingKey) else listOf(WelcomeKey))
                // Not before Welcome is there: somebody who was let in without it has a TV in use. Nor does Welcome wait for it.
                scope.launch { settings.tvSetupStarted.set(true) }
            }
        }
    }

    /** The user can use the TV now, so the next start has to look at that and not at the mark of an earlier one. */
    private suspend fun letInWithoutWelcome() = settings.tvSetupStarted.clear()

    private suspend fun isNew(): Boolean {
        // Before the other one, which a restore can bring in the middle of the setup
        if (settings.tvSetupStarted.get()) return true
        if (settings.hasGoneThroughOnboarding.get()) return false
        if (!use.isUsed()) return true
        // Somebody had this app before it knew a first run
        settings.endTvSetup()
        return false
    }

    // endregion

    // region The steps

    private suspend fun openStepsOf(setup: SetupState) {
        onboarding.followPhone()
        val hadToWait = front.isBusy
        front.awaitFree()
        val now = shown.value?.takeIf { it.key == setup.key } ?: return
        // It went well meanwhile
        if (hadToWait && now.isFinished) return
        openSteps()
    }

    /** A setup that went well leads on by itself, but nobody is pulled out of the page they are on. */
    private suspend fun goOnAfter(setup: Pair<String, Long>) {
        fun isOnStep() = navigation.backStack.last() == OnboardingKey
        snapshotFlow { WelcomeKey !in navigation.backStack || navigation.backStack.last() == WelcomeKey || isOnStep() }.first { it }
        // Another one can have come in since
        val isFinished = shown.value?.let { it.key == setup && it.isFinished } == true
        if (!isFinished || WelcomeKey !in navigation.backStack) return
        // The page with the steps of the setup doesn't show an old one
        dismiss()
        if (!isOnStep()) onboarding.start(withPhone = true)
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
     * and not after them either: [onDropped] runs then. Somebody who runs the setup again knows the app, and comes back to it.
     */
    fun openOnTop(onDropped: () -> Unit = {}, open: () -> Unit) {
        scope.launch {
            isReady.first { it }
            front.awaitTyped()
            if (!front.isBusy && navigation.backStack.first() != WelcomeKey) open() else onDropped()
        }
    }

    // region What the user chooses

    /**
     * The way of a first run, over whatever is open. Nothing is deleted or reset, and nothing is stored about it: this TV is set
     * up, so its next start is as always.
     */
    fun runAgain() {
        if (WelcomeKey in navigation.backStack) return
        earlier = setups.value?.key
        // Or Welcome would offer its result. One that is still running goes on.
        dismiss()
        navigation.navigate(WelcomeKey)
    }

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

    /** Leads through the steps, or back to the one that the code was opened over. */
    fun useRemote() {
        navigation.remove(SetupPairKey)
        // What a phone has sent during this run still counts
        if (isWelcoming) onboarding.start(withPhone = setups.value.let { it != null && it.key != earlier })
    }

    /** For a user who has seen how the setup ended, or goes on without it. */
    fun done() {
        if (isWelcoming) {
            onboarding.start(withPhone = true)
        } else {
            if (WelcomeKey !in navigation.backStack) scope.launch { settings.endTvSetup() }
            navigation.remove(SetupStepsKey)
        }
        // Together with the change of the page, or the steps would show something else before it
        dismiss()
    }

    /** Whether the user hasn't come to a step yet. */
    private val isWelcoming get() = WelcomeKey in navigation.backStack && OnboardingKey !in navigation.backStack

    private fun dismiss() {
        setups.value?.takeIf { it.isOver }?.let { dismissed.value = it.key }
    }

    // endregion
}
