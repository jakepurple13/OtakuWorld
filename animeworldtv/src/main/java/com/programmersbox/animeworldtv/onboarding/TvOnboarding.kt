package com.programmersbox.animeworldtv.onboarding

import android.os.Bundle
import android.util.Log
import androidx.navigation3.runtime.NavKey
import com.programmersbox.anime.shared.link.SetupKind
import com.programmersbox.anime.shared.link.SetupStatus
import com.programmersbox.animeworldtv.extensions.ExtensionInstalls
import com.programmersbox.animeworldtv.extensions.canStartAgain
import com.programmersbox.animeworldtv.extensions.isBuiltIn
import com.programmersbox.animeworldtv.home.TvHome
import com.programmersbox.animeworldtv.setup.ExtensionInstall
import com.programmersbox.animeworldtv.setup.ExtensionSetup
import com.programmersbox.animeworldtv.setup.InstallStatus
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.IOException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val TAG = "TvOnboarding"
private const val SAVED_WAY = "onboarding"

/** After the disk hasn't taken something. */
private val TRY_AGAIN = 5.seconds

/** The steps between Welcome and Home. One page for all of them, which shows [TvOnboarding.step]. */
@Serializable
data object OnboardingKey : NavKey

/** In the order of the way. */
enum class OnboardingStep { Look, Sources, Player, Data, Updates, Tips, Done }

/** What the user can try on [OnboardingStep.Tips]. */
enum class Tip { Hold, Jump, Episodes }

/** What Android keeps of the way when it ends the process. */
@Serializable
private data class SavedWay(
    val step: OnboardingStep,
    val reached: Set<OnboardingStep>,
    val withPhone: Boolean,
    val hasData: Boolean,
    val isRestoring: Boolean = false,
    val hasAskedToNotify: Boolean = false,
    val triedTips: Set<Tip> = emptySet(),
    val isChanging: Boolean = false,
)

/** Those that are being installed, and those that don't go on before the user allows installs. */
internal fun List<ExtensionInstall>.open(needsPermission: Boolean) =
    filter { it.isOpen }.partition { !needsPermission || it.status == InstallStatus.Installing }

/** Whether the phone's extensions are still to come, before any of them is being installed. */
internal fun SetupState?.bringsExtensions(isSkipped: Boolean) = this != null &&
    // One that ended without the rest of the setup says how
    !isOver && extensions.isNotEmpty() && !isSkipped &&
    steps.any { it.kind == SetupKind.Extensions && it.status == SetupStatus.Waiting && it.detail == null }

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
 * @param isRestoring whether a backup is being restored now
 * @param arrived whether the user has brought a backup or an account without a phone's setup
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
    arrived: Flow<Boolean> = emptyFlow(),
    private val isRestoring: () -> Boolean = { false },
) {
    private val quietly = CoroutineExceptionHandler { _, e -> Log.e(TAG, "Failed: ${e::class.simpleName}") }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main + quietly)

    private val _step = MutableStateFlow(OnboardingStep.Look)
    val step: StateFlow<OnboardingStep> = _step.asStateFlow()

    private val _isChanging = MutableStateFlow(false)

    /** Whether the user has opened [step] from the last page, to change something. It leads back there and not to the next one. */
    val isChanging: StateFlow<Boolean> = _isChanging.asStateFlow()

    /** The steps that the user has seen. They stay on the way, also when nothing is missing there anymore. */
    private val reached = MutableStateFlow(emptySet<OnboardingStep>())

    /** Whether a phone sends what it has, so that some steps may have nothing left to do. */
    private val withPhone = MutableStateFlow(false)

    /** Whether a backup or an account has arrived. A later setup without them takes nothing away. */
    private val hasData = MutableStateFlow(false)

    /** Whether a backup was being restored when Android ended the app during this setup. It can have ended well after that. */
    var wasRestoring = false
        private set

    /** Whether the user was asked about notifications during this setup, whatever the answer. */
    var hasAskedToNotify = false
        private set

    /** What the user has tried during this setup. */
    private val _triedTips = MutableStateFlow(emptySet<Tip>())
    val triedTips: StateFlow<Set<Tip>> = _triedTips.asStateFlow()

    /** Whether the user has come to the last page of this setup before. */
    private var hasCelebrated = false

    private var isRestored = false
    private var saved: SavedWay? = null

    /** What is to be stored about the first run. Null before the first end. */
    private val isOver = MutableStateFlow<Boolean?>(null)

    /** The last of it that the disk was asked to take, even if it couldn't. */
    private val tried = MutableStateFlow<Boolean?>(null)

    /** The [place] that Home is about to replace. */
    private var ending: Any? = null

    /** Whether Home comes next, so that nothing else may. */
    val isEnding get() = ending != null && ending == place()

    init {
        scope.launch { isOver.filterNotNull().collect(::store) }
        scope.launch { setup.collect { if (it.bringsData) hasData.value = true } }
        scope.launch { arrived.collect { if (it) hasData.value = true } }
    }

    /** The steps of the way the user is on, without [OnboardingStep.Done]. For the progress bar. */
    val way: StateFlow<List<OnboardingStep>> = combine(
        step, isChanging, reached, withPhone, hasData, setup, extensions.rows, extensions.isSkipped, extensions.needsPermission, installs.states, sources.sources,
    ) { currentWay() }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    private fun currentWay(): List<OnboardingStep> {
        val place = if (isChanging.value) OnboardingStep.Done else step.value
        return OnboardingStep.entries.filter {
            it in steps && it != OnboardingStep.Done && (it in reached.value || (it > place && isNeeded(it)))
        }
    }

    /**
     * Begins with the first step, in place of whatever is open over Welcome.
     *
     * @param withPhone leaves out what a phone has brought
     */
    fun start(withPhone: Boolean) {
        if (isEnding) return
        this.withPhone.value = withPhone
        wasRestoring = false
        hasAskedToNotify = false
        _triedTips.value = emptySet()
        hasCelebrated = false
        _isChanging.value = false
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

    /** Whether a press on [step] still counts. It can come late. */
    fun isOn(step: OnboardingStep) = !isEnding && step == this.step.value && navigation.backStack.last() == OnboardingKey

    fun next() {
        if (!isOn(step.value)) return
        if (isChanging.value) return back()
        nextStep(after = step.value)?.let(::go) ?: finish()
    }

    /** To the step before, or from the first one to the page below. From a step that [change] has opened, to the last page. */
    fun back() {
        if (isEnding) return
        if (isChanging.value) {
            _isChanging.value = false
            _step.value = OnboardingStep.Done
            return
        }
        val before = reached.value.filter { it < step.value }.maxOrNull()
        if (before != null) _step.value = before else navigation.remove(OnboardingKey)
    }

    /** Opens [step] from the last page, also one that was left out of the way. It stays left out. False if the press came late. */
    fun change(step: OnboardingStep): Boolean {
        if (!isOn(OnboardingStep.Done) || step == OnboardingStep.Done || step !in steps) return false
        _isChanging.value = true
        _step.value = step
        return true
    }

    /** True only the first time that the last page asks during this setup. */
    fun celebrate(): Boolean = !hasCelebrated.also { hasCelebrated = true }

    /** Call it before the question opens, because Android can end the app during it. */
    fun askedToNotify() {
        hasAskedToNotify = true
    }

    fun onTried(tip: Tip) {
        _triedTips.value += tip
    }

    /** What the user hasn't chosen keeps its default. */
    fun skip() = finish()

    /** Goes to Home. The first run doesn't come again. */
    fun finish() {
        if (isEnding) return
        val place = place()
        ending = place
        isOver.value = true
        scope.launch {
            // First, so that nothing that happens on Home can bring the first run back
            withTimeoutOrNull(patience) { tried.first { it == true } }
            // Another end has begun since
            if (ending !== place) return@launch
            if (isEnding) {
                navigation.homeScreenNavigate(TvHome)
            } else {
                // Something from a phone has opened. A first run, which has nothing below Welcome, ends there again. A TV that was
                // set up before stays so.
                isOver.value = navigation.backStack.first() != WelcomeKey
            }
            ending = null
        }
    }

    /** Where the user is, and what the phone has sent. An end that began at another place doesn't count. */
    private fun place() = Triple(navigation.backStack.last(), step.value, setup.value?.key)

    /** Until the disk has it, or a later one takes its place. */
    private suspend fun store(isOver: Boolean) {
        while (this.isOver.value == isOver) {
            val isStored = try {
                if (isOver) settings.endTvSetup() else settings.tvSetupStarted.set(true)
                true
            } catch (e: IOException) {
                Log.w(TAG, "Couldn't be stored: ${e::class.simpleName}")
                false
            }
            tried.value = isOver
            if (isStored) return
            delay(TRY_AGAIN)
        }
    }

    // region When Android ends the process

    /** For [restoreFrom]. Nothing while the user isn't on the way. */
    fun saveTo(state: Bundle) {
        if (OnboardingKey !in navigation.backStack) return
        val way = SavedWay(
            step.value, reached.value, withPhone.value, hasArrived, isRestoring() || wasRestoring, hasAskedToNotify, triedTips.value,
            isChanging.value,
        )
        state.putString(SAVED_WAY, Json.encodeToString(way))
    }

    /** Call it for each new activity. Only the first one of a process can bring something back. */
    fun restoreFrom(state: Bundle?) {
        if (isRestored) return
        isRestored = true
        saved = state?.getString(SAVED_WAY)?.let {
            // Of another version of the app
            try { Json.decodeFromString<SavedWay>(it) } catch (_: SerializationException) { null }
        }?.takeIf { it.step in steps }
    }

    /** To the step from [restoreFrom]. False if there is none. The caller opens the page. */
    fun goOn(): Boolean {
        val way = saved ?: return false
        saved = null
        reached.value = way.reached
        withPhone.value = way.withPhone
        hasData.value = way.hasData
        wasRestoring = way.isRestoring
        hasAskedToNotify = way.hasAskedToNotify
        _triedTips.value = way.triedTips
        hasCelebrated = OnboardingStep.Done in way.reached
        _isChanging.value = way.isChanging
        _step.value = way.step
        return true
    }

    // endregion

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
        OnboardingStep.Data -> !hasArrived
        else -> true
    }

    private fun isInstalling(): Boolean {
        val isComing = setup.value.bringsExtensions(extensions.isSkipped.value)
        val (running, _) = extensions.rows.value.open(extensions.needsPermission.value)
        return isComing || running.isNotEmpty() || installs.states.value.values.any { !it.canStartAgain }
    }

    /** Also when nobody has collected the setup yet. */
    private val hasArrived get() = hasData.value || setup.value.bringsData

    private val SetupState?.bringsData
        get() = this?.steps.orEmpty().any { (it.kind == SetupKind.Backup || it.kind == SetupKind.Sync) && it.status == SetupStatus.Done }
}
