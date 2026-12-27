package com.programmersbox.animeworldtv.setup

import android.util.Log
import com.programmersbox.anime.shared.link.LinkExtension
import com.programmersbox.anime.shared.link.LinkRefusal
import com.programmersbox.anime.shared.link.SetupData
import com.programmersbox.anime.shared.link.SetupEnd
import com.programmersbox.anime.shared.link.SetupKind
import com.programmersbox.anime.shared.link.SetupOffer
import com.programmersbox.anime.shared.link.SetupProgress
import com.programmersbox.anime.shared.link.SetupRefused
import com.programmersbox.anime.shared.link.SetupStart
import com.programmersbox.anime.shared.link.SetupStatus
import com.programmersbox.anime.shared.link.SetupStep
import com.programmersbox.animeworldtv.link.FromPhone
import com.programmersbox.animeworldtv.link.LinkServer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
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

/** How far the last setup is, or how it ended. */
class SetupState(
    val phoneId: String,
    /** The [SetupOffer.id]. */
    val id: Long,
    val steps: List<SetupStep>,
    /** What the phone has installed. */
    val extensions: List<LinkExtension>,
    /** The links that couldn't be added. */
    val failedRepos: List<String> = emptyList(),
    /** Nothing more happens by itself. */
    val isOver: Boolean = false,
) {
    internal fun with(
        steps: List<SetupStep> = this.steps,
        failedRepos: List<String> = this.failedRepos,
        isOver: Boolean = this.isOver,
    ) = SetupState(phoneId, id, steps, extensions, failedRepos, isOver)
}

/**
 * Takes what a linked phone sends to set up this TV, and restores it once everything is there. Not bound to a page, nor to
 * the connection once the phone has sent everything. Listens from the start.
 *
 * @param folder its own, for the backup until it is restored
 * @param patience how long the phone may send nothing
 * @param settle how long its last messages may take from the server to here after it has left
 * @param sayAgain how often the phone hears that the TV is still at it
 */
class SetupReceiver(
    private val server: LinkServer,
    private val restore: SetupRestore,
    private val folder: File,
    private val freeBytes: () -> Long = { folder.usableSpace },
    private val patience: Duration = 60.seconds,
    private val settle: Duration = 1.seconds,
    private val sayAgain: Duration = 15.seconds,
) {
    private class Transfer(val phoneId: String, val offer: SetupOffer, val out: OutputStream) {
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

    private val _state = MutableStateFlow<SetupState?>(null)

    /** Null: no setup has come in. */
    val state: StateFlow<SetupState?> = _state.asStateFlow()

    private val _fromPhone = MutableStateFlow(false)

    /** Data is still on its way. */
    val fromPhone: StateFlow<Boolean> = _fromPhone.asStateFlow()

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
            else -> Unit
        }
    }

    private suspend fun start(phoneId: String, offer: SetupOffer) {
        val isBusy = isRestoring || transfer?.let { it.phoneId != phoneId } == true
        if (isBusy) return server.send(SetupRefused(LinkRefusal.Busy), phoneId)
        // It starts over
        drop()
        _state.value = SetupState(phoneId, offer.id, stepsOf(offer), offer.extensions)
        when {
            offer.backupBytes !in 0..MAX_BACKUP_BYTES -> return fail(TOO_MUCH)
            // It is there twice while it is checked
            offer.backupBytes * 2 + MIN_FREE_BYTES > freeSpace() -> return fail(NO_SPACE)
        }
        val started = Transfer(phoneId, offer, file.outputStream())
        transfer = started
        _fromPhone.value = true
        started.watch = scope.launch { watch(started) }
    }

    private fun freeSpace(): Long {
        // It has none before it exists
        folder.mkdirs()
        return freeBytes()
    }

    private fun stepsOf(offer: SetupOffer) = buildList {
        if (offer.backupKeys.isNotEmpty() || offer.backupBytes != 0L) add(SetupKind.Backup)
        if (offer.continueWatching.isNotEmpty()) add(SetupKind.Continue)
        if (offer.repos.isNotEmpty() || offer.extensions.isNotEmpty()) add(SetupKind.Extensions)
        if (offer.sync != null) add(SetupKind.Sync)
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

    private suspend fun watch(transfer: Transfer) {
        transfer.pieces.collectLatest {
            withTimeoutOrNull(patience) { server.connected.first { transfer.phoneId !in it } }
            delay(settle)
            if (this.transfer === transfer) fail(PHONE_LEFT)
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
                restore(transfer.offer)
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
        end { steps -> steps.take(1).map { it.copy(status = SetupStatus.Failed, detail = reason) } + steps.drop(1) }
    }

    private suspend fun end(steps: (List<SetupStep>) -> List<SetupStep>) {
        _state.update { it?.with(steps = steps(it.steps), isOver = true) }
        // Here too, because the next setup can replace the state before it is told
        tell()
    }

    // endregion

    // region Restoring

    private suspend fun restore(offer: SetupOffer) {
        step(SetupKind.Backup) {
            val failed = restore.backup(file, offer.backupKeys)
            it.copy(
                status = if (failed.isEmpty()) SetupStatus.Done else SetupStatus.Failed,
                detail = if (failed.isEmpty()) null else "Couldn't restore: ${failed.joinToString()}",
            )
        }
        step(SetupKind.Continue) {
            restore.continueWatching(offer.continueWatching)
            it.copy(status = SetupStatus.Done)
        }
        step(SetupKind.Extensions) {
            val failed = restore.repos(offer.repos)
            _state.update { state -> state?.with(failedRepos = failed) }
            it.copy(
                status = when {
                    offer.extensions.isNotEmpty() -> SetupStatus.Waiting
                    failed.isNotEmpty() -> SetupStatus.Failed
                    else -> SetupStatus.Done
                },
                detail = if (failed.isEmpty()) null else "Couldn't add ${failed.size} of ${offer.repos.size} repos",
            )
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
