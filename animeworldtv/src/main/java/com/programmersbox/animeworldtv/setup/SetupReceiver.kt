package com.programmersbox.animeworldtv.setup

import android.util.Log
import com.programmersbox.anime.shared.link.LinkExtension
import com.programmersbox.anime.shared.link.LinkRefusal
import com.programmersbox.anime.shared.link.LinkSync
import com.programmersbox.anime.shared.link.SetupData
import com.programmersbox.anime.shared.link.SetupEnd
import com.programmersbox.anime.shared.link.SetupKind
import com.programmersbox.anime.shared.link.SetupOffer
import com.programmersbox.anime.shared.link.SetupPassword
import com.programmersbox.anime.shared.link.SetupProgress
import com.programmersbox.anime.shared.link.SetupRefused
import com.programmersbox.anime.shared.link.SetupStart
import com.programmersbox.anime.shared.link.SetupStatus
import com.programmersbox.anime.shared.link.SetupStep
import com.programmersbox.animeworldtv.link.FromPhone
import com.programmersbox.animeworldtv.extensions.isBuiltIn
import com.programmersbox.animeworldtv.link.LinkServer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.io.OutputStream
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val TAG = "SetupReceiver"

private const val MAX_BACKUP_BYTES = 200_000_000L

/** What has to stay free: a TV with full storage misbehaves, and the databases grow by more than the size of the file. */
private const val MIN_FREE_BYTES = 150_000_000L

private const val PHONE_LEFT = "The phone left. Try again from the phone."
private const val INCOMPLETE = "Something got lost on the way. Try again from the phone."
private const val NO_SPACE = "There isn't enough space on the TV."
private const val TOO_MUCH = "This is too much for the TV."
private const val WENT_WRONG = "Something went wrong on the TV."

/** A step that ends as [SetupStatus.Waiting] was skipped, by the user or because nobody was there. */
private const val SKIPPED = "Skipped"

private const val MAX_EXTENSIONS = 200
private const val MAX_PACKAGE_NAME = 255
private const val MAX_NAME = 100
private const val MAX_SIGN_INS = 5

/**
 * How the step for extensions and repos ends, or would end if it did now.
 *
 * @param isAllSkipped only matters without [rows]
 */
internal fun SetupStep.endWith(rows: List<ExtensionInstall>, failedRepos: Int, repos: Int, isAllSkipped: Boolean): SetupStep {
    val failed = rows.count { it.status == InstallStatus.Failed || it.status == InstallStatus.Missing }
    val skipped = rows.count { it.status == InstallStatus.Skipped }
    val hasNone = rows.isEmpty() && isAllSkipped
    return copy(
        status = when {
            failedRepos > 0 || failed > 0 -> SetupStatus.Failed
            skipped > 0 || hasNone -> SetupStatus.Waiting
            else -> SetupStatus.Done
        },
        detail = listOfNotNull(
            "Couldn't add $failedRepos of $repos repos".takeIf { failedRepos > 0 },
            "Couldn't install $failed of ${rows.size} extensions".takeIf { failed > 0 },
            "Skipped $skipped of ${rows.size} extensions".takeIf { skipped > 0 },
            SKIPPED.takeIf { hasNone },
        ).joinToString(". ").ifEmpty { null },
    )
}

/** How far the last setup is, or how it ended. */
class SetupState(
    val phoneId: String,
    /** The [SetupOffer.id]. */
    val id: Long,
    val steps: List<SetupStep>,
    /** What the phone has installed. */
    val extensions: List<LinkExtension>,
    /** How many links it sent. */
    val repos: Int = 0,
    /** The links that couldn't be added. */
    val failedRepos: List<String> = emptyList(),
    /** Nothing more happens by itself. */
    val isOver: Boolean = false,
    /** Why nothing of it could be restored. */
    val problem: String? = null,
) {
    internal fun with(
        steps: List<SetupStep> = this.steps,
        failedRepos: List<String> = this.failedRepos,
        isOver: Boolean = this.isOver,
        problem: String? = this.problem,
    ) = SetupState(phoneId, id, steps, extensions, repos, failedRepos, isOver, problem)

    /** With the step for the extensions as it is now: after the end, the user can still try one again. */
    internal fun asOf(rows: List<ExtensionInstall>, isSkipped: Boolean): SetupState = if (!isOver) this else with(
        steps = steps.map { step ->
            when {
                step.kind == SetupKind.Extensions && rows.any { it.isOpen } -> step.copy(status = SetupStatus.Running, detail = null)
                step.kind == SetupKind.Extensions && rows.isNotEmpty() -> step.endWith(rows, failedRepos.size, repos, isSkipped)
                // Nothing waits anymore
                step.status == SetupStatus.Waiting -> step.copy(detail = step.detail ?: SKIPPED)
                else -> step
            }
        },
    )
}

/**
 * Takes what a linked phone sends to set up this TV, and restores it once everything is there. Not bound to a page, nor to
 * the connection once the phone has sent everything. Listens from the start.
 *
 * @param signIn null, or what went wrong. [WRONG_PASSWORD] asks the phone for another one.
 * @param withoutSending runs what writes older rows, and keeps the sync from sending them before it has read the account
 * @param catchUp syncs what was restored if the TV is signed in, for a setup that doesn't get to [signIn]
 * @param folder its own, for the backup until it is restored
 * @param patience how long the phone may send nothing
 * @param settle how long its last messages may take from the server to here after it has left
 * @param sayAgain how often the phone hears that the TV is still at it
 * @param waiting how long it waits for another password
 */
class SetupReceiver(
    private val server: LinkServer,
    private val restore: SetupRestore,
    private val extensions: ExtensionSetup,
    private val signIn: suspend (LinkSync) -> String?,
    private val withoutSending: suspend (suspend () -> Unit) -> Unit,
    private val catchUp: suspend () -> Unit,
    private val folder: File,
    private val freeBytes: () -> Long = { folder.usableSpace },
    private val patience: Duration = 60.seconds,
    private val settle: Duration = 1.seconds,
    private val sayAgain: Duration = 15.seconds,
    private val waiting: Duration = 9.minutes,
) {
    /** @param sync apart from the [offer], because it holds a password */
    private class Transfer(val phoneId: String, val offer: SetupOffer, val sync: LinkSync?, val out: OutputStream) {
        var received = 0L
        val pieces = MutableStateFlow(0)
        var watch: Job? = null
    }

    private val quietly = CoroutineExceptionHandler { _, e -> Log.e(TAG, "Failed: ${e::class.simpleName}") }

    // One after the other. All that changes is only used here, and what takes long runs elsewhere: the server's messages
    // wait for it, those of the other phones too.
    private val oneByOne = Dispatchers.IO.limitedParallelism(1)
    private val scope = CoroutineScope(SupervisorJob() + oneByOne + quietly)

    private val file get() = File(folder, "received.zip")
    private var transfer: Transfer? = null
    private var isRestoring = false

    /** While the phone is asked for another password. Null in it: the user skips that. */
    @Volatile
    private var password: CompletableDeferred<String?>? = null

    @Volatile
    private var isSyncSkipped = false

    private val _state = MutableStateFlow<SetupState?>(null)

    /** Null: no setup has come in. */
    val state: StateFlow<SetupState?> = _state.asStateFlow()

    private val _fromPhone = MutableStateFlow(false)

    /** Data is still on its way. */
    val fromPhone: StateFlow<Boolean> = _fromPhone.asStateFlow()

    private val _isReadingAccount = MutableStateFlow(false)

    /** It reads what is new in the sync account that this TV had before. Up to five minutes, and Android's prompts wait for it. */
    val isReadingAccount: StateFlow<Boolean> = _isReadingAccount.asStateFlow()

    init {
        // The app may have been killed in the middle of a setup
        scope.launch { folder.deleteRecursively() }
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            server.messages.collect {
                try {
                    handle(it)
                } catch (e: IOException) {
                    Log.w(TAG, "Can't be saved: ${e::class.simpleName}")
                    fail(NO_SPACE)
                }
            }
        }
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            // It may have left in the middle, or come back after its connection was lost
            server.joined.collect { phoneId -> if (_state.value?.phoneId == phoneId) tell() }
        }
        scope.launch {
            _state.filterNotNull().collectLatest { state ->
                tell()
                while (!state.isOver) {
                    delay(sayAgain)
                    tell()
                }
            }
        }
    }

    /** Tells the phone how it is now. Only called on [oneByOne], so an older state never comes after a newer one. */
    private suspend fun tell() {
        val state = _state.value ?: return
        server.send(SetupProgress(state.steps, state.isOver, state.id), state.phoneId)
    }

    // region Receiving

    private suspend fun handle(from: FromPhone) {
        when (val message = from.message) {
            is SetupStart -> start(from.phoneId, message.offer)
            is SetupData -> transfer?.takeIf { it.phoneId == from.phoneId }?.let { save(it, message.bytes) }
            is SetupEnd -> transfer?.takeIf { it.phoneId == from.phoneId }?.let { finish(it) }
            is SetupPassword -> _state.value?.let {
                if (it.phoneId == from.phoneId && it.id == message.id) password?.complete(message.password)
            }

            else -> Unit
        }
    }

    private suspend fun start(phoneId: String, sent: SetupOffer) {
        val isBusy = isRestoring || transfer?.let { it.phoneId != phoneId } == true
        if (isBusy) return server.send(SetupRefused(LinkRefusal.Busy), phoneId)
        // It starts over
        drop()
        extensions.forget()
        isSyncSkipped = false
        val offer = sent.copy(extensions = sent.extensions.usable(), sync = null)
        _state.value = SetupState(phoneId, offer.id, stepsOf(offer, sent.sync), offer.extensions, offer.repos.size)
        when {
            offer.backupBytes !in 0..MAX_BACKUP_BYTES -> return fail(TOO_MUCH)
            // It is there twice while it is checked
            offer.backupBytes * 2 + MIN_FREE_BYTES > freeSpace() -> return fail(NO_SPACE)
        }
        val started = Transfer(phoneId, offer, sent.sync, file.outputStream())
        transfer = started
        // At once, or it could miss that the phone comes back
        started.watch = scope.launch(start = CoroutineStart.UNDISPATCHED) { watch(started) }
        _fromPhone.value = true
    }

    private fun freeSpace(): Long {
        // It has none before it exists
        folder.mkdirs()
        return freeBytes()
    }

    private fun List<LinkExtension>.usable() = filter { it.packageName.isNotBlank() && it.packageName.length <= MAX_PACKAGE_NAME }
        .filterNot { isBuiltIn(it.packageName) }
        .distinctBy { it.packageName }
        .take(MAX_EXTENSIONS)
        .map { it.copy(name = it.name.take(MAX_NAME)) }

    private fun stepsOf(offer: SetupOffer, sync: LinkSync?) = buildList {
        if (offer.backupKeys.isNotEmpty() || offer.backupBytes != 0L) add(SetupKind.Backup)
        if (offer.continueWatching.isNotEmpty()) add(SetupKind.Continue)
        if (offer.repos.isNotEmpty() || offer.extensions.isNotEmpty()) add(SetupKind.Extensions)
        if (sync != null) add(SetupKind.Sync)
    }.map { SetupStep(it, SetupStatus.Waiting) }

    private suspend fun save(transfer: Transfer, piece: ByteArray) {
        // Nothing, so it doesn't count as progress either
        if (piece.isEmpty()) return
        // Never more than there was space for
        if (transfer.received + piece.size > transfer.offer.backupBytes) return fail(INCOMPLETE)
        transfer.out.write(piece)
        transfer.received += piece.size
        transfer.pieces.value++
    }

    private suspend fun watch(transfer: Transfer): Unit = coroutineScope {
        // The phone doesn't go on after a lost connection, also if it is back before the TV has noticed
        val isBack = MutableStateFlow(false)
        launch(start = CoroutineStart.UNDISPATCHED) {
            server.joined.first { it == transfer.phoneId }
            isBack.value = true
        }
        transfer.pieces.collectLatest {
            withTimeoutOrNull(patience) {
                combine(server.connected, isBack) { connected, isBack -> isBack || transfer.phoneId !in connected }.first { it }
            }
            delay(settle)
            if (this@SetupReceiver.transfer === transfer) fail(PHONE_LEFT)
        }
    }

    private suspend fun finish(transfer: Transfer) {
        // A piece that couldn't be read never got here
        if (transfer.received != transfer.offer.backupBytes) return fail(INCOMPLETE)
        transfer.out.close()
        transfer.watch?.cancel()
        this.transfer = null
        _fromPhone.value = false
        isRestoring = true
        scope.launch(Dispatchers.IO) {
            try {
                restore(transfer.offer, transfer.sync)
            } finally {
                folder.deleteRecursively()
                withContext(oneByOne) {
                    isRestoring = false
                    end { it }
                }
            }
        }
    }

    private fun drop() {
        transfer?.let {
            it.watch?.cancel()
            // It writes nothing on closing
            it.out.close()
        }
        transfer = null
        _fromPhone.value = false
        folder.deleteRecursively()
    }

    private suspend fun fail(reason: String) {
        drop()
        end(reason) { steps -> steps.take(1).map { it.copy(status = SetupStatus.Failed, detail = reason) } + steps.drop(1) }
    }

    private suspend fun end(problem: String? = null, steps: (List<SetupStep>) -> List<SetupStep>) {
        _state.update { it?.with(steps = steps(it.steps), isOver = true, problem = problem) }
        // Here too, because the next setup can replace the state before it is told
        tell()
    }

    // endregion

    // region Restoring

    private suspend fun restore(offer: SetupOffer, sync: LinkSync?) {
        step(SetupKind.Backup) {
            var failed = emptyList<String>()
            withoutSending { failed = restore.backup(file, offer.backupKeys) }
            it.copy(
                status = if (failed.isEmpty()) SetupStatus.Done else SetupStatus.Failed,
                detail = if (failed.isEmpty()) null else "Couldn't restore: ${failed.joinToString()}",
            )
        }
        step(SetupKind.Continue) {
            restore.continueWatching(offer.continueWatching)
            it.copy(status = SetupStatus.Done)
        }
        // The rest can wait for the user, and the backup must not lie around for that long
        folder.deleteRecursively()
        coroutineScope {
            val isAsked = CompletableDeferred<Unit>()
            launch {
                try {
                    if (sync != null) step(SetupKind.Sync) { signInStep(it, sync, isAsked) } else readAccount()
                } finally {
                    isAsked.complete(Unit)
                }
            }
            step(SetupKind.Extensions) { extensionStep(it, offer, isAsked) }
        }
    }

    private suspend fun readAccount() {
        _isReadingAccount.value = true
        try {
            catchUp()
        } finally {
            _isReadingAccount.value = false
        }
    }

    /** @param isAsked complete when it waits for the user */
    private suspend fun signInStep(step: SetupStep, sent: LinkSync, isAsked: CompletableDeferred<Unit>): SetupStep {
        var sync = sent
        if (isSyncSkipped) {
            readAccount()
            return step.copy(detail = SKIPPED)
        }
        for (attempt in 1..MAX_SIGN_INS) {
            val problem = signIn(sync) ?: return step.copy(status = SetupStatus.Done)
            if (problem != WRONG_PASSWORD || attempt == MAX_SIGN_INS) return step.copy(status = SetupStatus.Failed, detail = problem)
            val next = CompletableDeferred<String?>()
            password = next
            // While it was signing in, which goes on until its end
            if (isSyncSkipped) return step.copy(detail = SKIPPED)
            show(step.copy(status = SetupStatus.NeedsYou, detail = problem))
            isAsked.complete(Unit)
            val typed = try {
                withTimeoutOrNull(waiting) { next.await() }
            } finally {
                password = null
            }
            sync = sync.copy(password = typed ?: return step.copy(detail = SKIPPED))
            show(step.copy(status = SetupStatus.Running))
        }
        return step
    }

    /** @param isSignedIn as far as that goes without the user. An install page ends the connection to the phone. */
    private suspend fun extensionStep(step: SetupStep, offer: SetupOffer, isSignedIn: CompletableDeferred<Unit>): SetupStep = coroutineScope {
        val failedRepos = unlessSkipped { restore.repos(offer.repos) }.orEmpty()
        _state.update { state -> state?.with(failedRepos = failedRepos) }
        val following = launch {
            extensions.asks.collect { show(step.copy(status = if (it) SetupStatus.NeedsYou else SetupStatus.Running)) }
        }
        if (offer.extensions.isNotEmpty()) extensions.setUp(offer.extensions, beforePrompts = { isSignedIn.await() })
        following.cancelAndJoin()

        step.endWith(extensions.rows.value, failedRepos.size, offer.repos.size, isAllSkipped = extensions.isSkipped.value)
    }

    /** Null if the user doesn't want the extensions. */
    private suspend fun <T : Any> unlessSkipped(action: suspend () -> T): T? = coroutineScope {
        // Before it begins, because it could be done before the skip cancels it
        if (extensions.isSkipped.value) return@coroutineScope null
        val running = async { action() }
        val skipping = launch {
            extensions.isSkipped.first { it }
            running.cancel()
        }
        try {
            running.await()
        } catch (_: CancellationException) {
            currentCoroutineContext().ensureActive()
            null
        } finally {
            skipping.cancel()
        }
    }

    /** The user doesn't want this step. At any time, but a sign in that has begun goes on: only no password is asked for. */
    fun skip(kind: SetupKind) {
        when (kind) {
            SetupKind.Extensions -> extensions.skip()
            SetupKind.Sync -> {
                isSyncSkipped = true
                password?.complete(null)
            }

            SetupKind.Backup, SetupKind.Continue -> Unit
        }
    }

    /** Does nothing if the phone didn't ask for this. A step that fails doesn't stop the others. */
    private suspend fun step(kind: SetupKind, action: suspend (SetupStep) -> SetupStep) {
        val step = _state.value?.steps?.find { it.kind == kind } ?: return
        show(step.copy(status = SetupStatus.Running))
        show(
            try {
                action(step)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                // Also if the memory isn't enough. Without the message, which can hold a title.
                Log.e(TAG, "${kind.name} failed: ${e::class.simpleName}")
                step.copy(status = SetupStatus.Failed, detail = WENT_WRONG)
            }
        )
    }

    private fun show(step: SetupStep) = _state.update { state ->
        state?.with(steps = state.steps.map { if (it.kind == step.kind) step else it })
    }

    // endregion
}
