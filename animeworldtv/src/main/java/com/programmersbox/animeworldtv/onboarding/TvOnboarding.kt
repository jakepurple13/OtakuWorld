package com.programmersbox.animeworldtv.onboarding

import android.util.Log
import androidx.navigation3.runtime.NavKey
import com.programmersbox.anime.shared.link.SetupKind
import com.programmersbox.anime.shared.link.SetupStatus
import com.programmersbox.animeworldtv.extensions.ExtensionInstalls
import com.programmersbox.animeworldtv.extensions.canStartAgain
import com.programmersbox.animeworldtv.extensions.isBuiltIn
import com.programmersbox.animeworldtv.home.TvHome
import com.programmersbox.animeworldtv.setup.ExtensionSetup
import com.programmersbox.animeworldtv.setup.SetupState
import com.programmersbox.animeworldtv.setup.WelcomeKey
import com.programmersbox.animeworldtv.setup.isExample
import com.programmersbox.animeworldtv.setup.key
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.KmpUntrustedApiService
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val TAG = "TvOnboarding"

/** The steps between Welcome and Home. One page for all of them, which shows [TvOnboarding.step]. */
@Serializable
data object OnboardingKey : NavKey

/** In the order of the way. */
enum class OnboardingStep { Look, Sources, Player, Data, Updates, Tips, Done }

/** The extensions that the user has: those that run, and those that only wait for the user's trust. */
internal fun List<KmpSourceInformation>.ofUser() = filter {
    !it.isExample && !isBuiltIn(it.packageName) && (it.apiService as? KmpUntrustedApiService)?.canTrust != false
}

/**
 * Leads a new user through the steps. Lives as long as the app, because Android's pages can end the activity. Only for the
 * main thread.
 *
 * @param setup the last setup from a phone, or null before the first
 * @param steps those that there are. The others are left out.
 * @param patience how long Home may wait until the end is stored
 */
class TvOnboarding(
    private val navigation: Navigation3Actions,
    private val settings: DataStoreHandling,
    val setup: StateFlow<SetupState?>,
    private val extensions: ExtensionSetup,
    private val installs: ExtensionInstalls,
    private val sources: SourceRepository,
    private val steps: Set<OnboardingStep> = OnboardingSteps.keys,
    private val patience: Duration = 3.seconds,
) {
    private val quietly = CoroutineExceptionHandler { _, e -> Log.e(TAG, "Failed: ${e::class.simpleName}") }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main + quietly)

    private val _step = MutableStateFlow(OnboardingStep.Look)
    val step: StateFlow<OnboardingStep> = _step.asStateFlow()

    /** The steps that the user has seen. They stay on the way, also when nothing is missing there anymore. */
    private val reached = MutableStateFlow(emptySet<OnboardingStep>())

    /** Whether a phone sends what it has, so that some steps may have nothing left to do. */
    private val withPhone = MutableStateFlow(false)

    /** The steps of the way the user is on, without [OnboardingStep.Done]. For the progress bar. */
    val way: StateFlow<List<OnboardingStep>> = combine(
        step, reached, withPhone, setup, extensions.rows, extensions.isSkipped, installs.states, sources.sources,
    ) { currentWay() }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    private fun currentWay() = OnboardingStep.entries.filter {
        it in steps && it != OnboardingStep.Done && (it in reached.value || (it > step.value && isNeeded(it)))
    }

    /**
     * Begins with the first step, in place of whatever is open over Welcome.
     *
     * @param withPhone leaves out what a phone has brought
     */
    fun start(withPhone: Boolean) {
        this.withPhone.value = withPhone
        reached.value = emptySet()
        val first = nextStep(after = null) ?: return finish()
        go(first)
        navigation.popBackStack(WelcomeKey, inclusive = false)
        navigation.navigate(OnboardingKey)
    }

    /** From now on, what the phone brings is left out. Not the steps that the user has seen. */
    fun followPhone() {
        withPhone.value = true
    }

    fun next() {
        nextStep(after = step.value)?.let(::go) ?: finish()
    }

    /** To the step before, or from the first one to the page below. */
    fun back() {
        val before = reached.value.filter { it < step.value }.maxOrNull()
        if (before != null) _step.value = before else navigation.remove(OnboardingKey)
    }

    /** What the user hasn't chosen keeps its default. */
    fun skip() = finish()

    /** Goes to Home. The first run doesn't come again. */
    fun finish() {
        val page = navigation.backStack.last()
        val step = step.value
        val setup = setup.value?.key
        // On its own, so that a slow one goes on when nobody waits for it anymore
        val saving = scope.launch { settings.endTvSetup() }
        scope.launch {
            // First, so that nothing that happens on Home can bring the first run back
            withTimeoutOrNull(patience) { saving.join() }
            // The user has gone back, or something from a phone has opened. The way ends there again.
            val isSamePage = navigation.backStack.last() == page && this@TvOnboarding.step.value == step
            if (isSamePage && this@TvOnboarding.setup.value?.key == setup) navigation.homeScreenNavigate(TvHome)
        }
    }

    private fun go(step: OnboardingStep) {
        reached.value += step
        _step.value = step
    }

    private fun nextStep(after: OnboardingStep?) = OnboardingStep.entries.firstOrNull {
        it in steps && (after == null || it > after) && (it in reached.value || isNeeded(it))
    }

    /** Asked when a step would be next, because a phone's setup goes on during the steps before. */
    private fun isNeeded(step: OnboardingStep) = !withPhone.value || when (step) {
        OnboardingStep.Sources -> sources.list.ofUser().isEmpty() && !isInstalling()
        OnboardingStep.Data -> setup.value?.steps.orEmpty()
            .none { (it.kind == SetupKind.Backup || it.kind == SetupKind.Sync) && it.status == SetupStatus.Done }

        else -> true
    }

    private fun isInstalling(): Boolean {
        val isComing = setup.value?.let { setup ->
            // One that ended without the rest of the setup says how
            !setup.isOver && setup.extensions.isNotEmpty() && !extensions.isSkipped.value &&
                setup.steps.any { it.kind == SetupKind.Extensions && it.status == SetupStatus.Waiting && it.detail == null }
        } == true
        return isComing || extensions.rows.value.any { it.isOpen } || installs.states.value.values.any { !it.canStartAgain }
    }
}
