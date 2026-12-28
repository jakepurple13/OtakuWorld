package com.programmersbox.animeworldtv.account

import android.util.Log
import com.programmersbox.animeworldtv.setup.SyncProblem
import com.programmersbox.animeworldtv.setup.SyncSignIn
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import com.programmersbox.supabaseintegration.sync.ConnectivityMonitor
import com.programmersbox.supabaseintegration.sync.SyncManager
import com.programmersbox.supabaseintegration.sync.SyncState
import dev.jordond.connectivity.Connectivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicBoolean

/** @param row what the pages call it */
enum class AccountTask(internal val row: String) {
    Check("Test connection"), SignIn("Sign in"), CreateAccount("Create account"), SignOut("Sign out")
}

/**
 * @param running what is being done now
 * @param last what was done before that, unless the user has gone on since
 * @param problem how [last] ended. Null if it went well.
 */
data class AccountWorkState(val running: AccountTask? = null, val last: AccountTask? = null, val problem: SyncProblem? = null)

/**
 * What the user starts on the pages about the sync account, one thing at a time. It goes on when the page is closed, because a
 * sign in that stops halfway would leave the TV half signed in.
 */
class AccountWork(
    private val signIn: SyncSignIn,
    private val sync: SyncManager,
    private val online: ConnectivityMonitor,
    private val notifier: InAppNotifier,
    restored: Flow<Unit>,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _state = MutableStateFlow(AccountWorkState())
    val state: StateFlow<AccountWorkState> = _state.asStateFlow()

    private val isAsked = MutableStateFlow(false)

    /** However the sync was started. */
    val isSyncing: Flow<Boolean> = combine(isAsked, sync.syncState) { isAsked, state -> isAsked || state is SyncState.Syncing }

    /** Asked for by [syncChanges], and not begun. */
    private val hasChanges = AtomicBoolean(false)
    private val oneAtATime = Mutex()

    init {
        restored.onEach { syncChanges() }.launchIn(scope)
    }

    fun check(url: String, key: String) = start(AccountTask.Check) { signIn.check(url, key) }

    fun signIn(url: String, key: String, email: String, password: String) =
        start(AccountTask.SignIn) { signIn.signIn(url, key, email, password).also { if (it == null) syncAfterSignIn() } }

    fun createAccount(url: String, key: String, email: String, password: String) =
        start(AccountTask.CreateAccount) { signIn.createAccount(url, key, email, password).also { if (it == null) syncAfterSignIn() } }

    fun signOut() = start(AccountTask.SignOut) {
        signIn.signOut()
        null
    }

    /** The user has changed something, so the last answer is out of date. */
    fun forgetLast() = _state.update { AccountWorkState(running = it.running) }

    /** How it went is in `PullFirstEngine.outcome`. */
    fun syncNow() {
        if (!startSync()) sayWait("the sync")
    }

    private fun sayWait(until: String) {
        notifier.info("Wait until $until is done", key = "account")
    }

    /** False while a sync runs. */
    private fun startSync(): Boolean {
        if (sync.syncState.value is SyncState.Syncing || !isAsked.compareAndSet(expect = false, update = true)) return false
        scope.launch {
            try {
                // Catches what goes wrong
                sync.triggerSync()
            } finally {
                isAsked.value = false
            }
        }
        return true
    }

    /** Runs after the sync that is running, which may have begun too early to know of the change. */
    fun syncChanges() {
        hasChanges.set(true)
        scope.launch {
            oneAtATime.withLock {
                isSyncing.first { !it }
                if (!hasChanges.getAndSet(false)) return@launch
                isAsked.value = true
                try {
                    sync.triggerSync()
                } finally {
                    isAsked.value = false
                }
            }
        }
    }

    /** Elsewhere the manager does it by itself. On a metered network it waits first, for as long as between two looks. */
    private fun syncAfterSignIn() {
        if ((online.isOnline.value as? Connectivity.Status.Connected)?.metered == true) startSync()
    }

    private fun start(task: AccountTask, work: suspend () -> SyncProblem?) {
        val before = _state.value
        if (before.running != null) return sayWait("“${before.running.row}”")
        if (!_state.compareAndSet(before, AccountWorkState(running = task))) return
        scope.launch {
            val problem = try {
                work()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("AccountWork", "$task failed: ${e::class.simpleName}")
                SyncProblem.Unknown
            }
            _state.value = AccountWorkState(last = task, problem = problem)
        }
    }
}
