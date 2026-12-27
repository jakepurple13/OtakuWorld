package com.programmersbox.animeworldtv.setup

import android.util.Log
import androidx.compose.runtime.snapshotFlow
import androidx.navigation3.runtime.NavKey
import com.programmersbox.anime.shared.VideoScreen
import com.programmersbox.anime.shared.link.SetupStatus
import com.programmersbox.animeworldtv.home.TvHome
import com.programmersbox.animeworldtv.link.PairPhone
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.kmpmodels.ExampleService
import com.programmersbox.kmpmodels.KmpSourceInformation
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
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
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

/** Nothing is left to do, and nothing went wrong. */
val SetupState.isFinished get() = isOver && steps.all { it.status == SetupStatus.Done }

private val SetupState.key get() = phoneId to id

/** Debug builds come with these, on a new TV too. */
private val KmpSourceInformation.isExample get() = apiService is ExampleService || packageName == "js.example_anime"

/** Suspends while a video plays: nothing that opens by itself may cover it. */
suspend fun Navigation3Actions.awaitNoVideo() {
    snapshotFlow { backStack.lastOrNull() is VideoScreen }.first { !it }
}

/**
 * Leads through the first run, and opens the steps of a setup when one comes in. Lives as long as the app, because Android's
 * install pages can end the activity.
 *
 * @param setups the last setup, or null before the first
 * @param patience how long the start may wait for the installed extensions
 */
class SetupPages(
    private val navigation: Navigation3Actions,
    private val setups: StateFlow<SetupState?>,
    private val settings: DataStoreHandling,
    private val sources: SourceRepository,
    private val items: ItemDao,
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
    val shown: StateFlow<SetupState?> = combine(setups, dismissed, ::notDismissed)
        .stateIn(scope, SharingStarted.Eagerly, notDismissed(setups.value, null))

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
            setups.filterNotNull().distinctUntilChangedBy { it.key }.collectLatest { openStepsOf(it) }
        }
    }

    private fun notDismissed(setup: SetupState?, dismissed: Pair<String, Long>?) = setup?.takeIf { it.key != dismissed }

    // region The first page

    private suspend fun chooseFirstPage() {
        if (settings.hasGoneThroughOnboarding.get()) return
        when (withTimeoutOrNull(patience) { isUsed() }) {
            true -> saveAsSetUp()
            false -> navigation.navBackStack.replaceStack(listOf(WelcomeKey))
            // Somebody with many extensions shouldn't be welcomed. A new TV asks again at its next start.
            null -> scope.launch { if (isUsed()) saveAsSetUp() }
        }
    }

    /** Whether somebody had this app before it knew a first run. */
    private suspend fun isUsed(): Boolean = items.getAllFavoritesCount().first() > 0 ||
        combine(sources.sources, sources.hasLoaded) { installed, hasLoaded ->
            // The list is set before it counts as loaded
            if (installed.any { !it.isExample }) true else if (hasLoaded) false else null
        }.filterNotNull().first()

    private suspend fun saveAsSetUp() = settings.hasGoneThroughOnboarding.set(true)

    // endregion

    // region The steps

    private suspend fun openStepsOf(setup: SetupState) {
        val isPlaying = navigation.backStack.lastOrNull() is VideoScreen
        navigation.awaitNoVideo()
        val now = setups.value
        // It went well while the video played
        if (isPlaying && now?.key == setup.key && now.isFinished) return
        openSteps()
    }

    /** On top of whatever is open. */
    fun openSteps() {
        if (navigation.backStack.lastOrNull() == SetupStepsKey) return
        // Back from the steps shouldn't lead to a code that was used. The steps may be on the stack only once.
        listOf(SetupPairKey, PairPhone, SetupStepsKey).forEach(navigation::remove)
        navigation.navigate(SetupStepsKey)
    }

    // endregion

    // region What the user chooses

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

    /** One of the ways ends here. The first run doesn't come again. */
    fun finish() {
        scope.launch { saveAsSetUp() }
        if (WelcomeKey in navigation.backStack) navigation.homeScreenNavigate(TvHome) else navigation.remove(SetupStepsKey)
    }

    /** As [finish], for a user who has seen how the setup ended. */
    fun done() {
        dismiss()
        finish()
    }

    private fun dismiss() {
        setups.value?.takeIf { it.isOver }?.let { dismissed.value = it.key }
    }

    // endregion
}
