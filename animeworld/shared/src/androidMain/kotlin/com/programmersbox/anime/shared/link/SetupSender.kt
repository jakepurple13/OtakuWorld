package com.programmersbox.anime.shared.link

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val TAG = "SetupSender"

/** The offer has to fit in one message. */
private const val MAX_OFFER_BYTES = 100 * 1024
private const val MAX_ROW_BYTES = 10 * 1024

private const val NOT_SENT = "The connection to the TV ended. Try again."
private const val SENT_BUT_GONE = "The connection to the TV ended. Look there how far it is."
private const val SIGNED_OUT = "This phone isn't signed in to sync anymore. Try again without your sync account."
private const val NO_ANSWER = "The TV doesn't answer. Update AnimeWorld on the TV and try again."
private const val SILENT = "The TV doesn't answer anymore. Look there how far it is."
internal const val NOT_READ = "Couldn't read what is on this phone."

sealed interface SendPhase {
    /** Reads what is on the phone, and asks the TV. */
    data object Preparing : SendPhase
    class Sending(val fraction: Float) : SendPhase

    /** The TV has everything. */
    class Working(val steps: List<SetupStep>) : SendPhase
    class Over(val steps: List<SetupStep>) : SendPhase

    /** The [message] is for the user. */
    class Failed(val message: String) : SendPhase
}

class SendState(val tv: LinkedTv, val phase: SendPhase) {
    val isUnderWay get() = phase !is SendPhase.Over && phase !is SendPhase.Failed
}

/** The TV waits for another password. */
internal val List<SetupStep>.needPassword get() = any { it.kind == SetupKind.Sync && it.status == SetupStatus.NeedsYou }

/**
 * Sends what is on this phone to a TV. Lives longer than the page that starts it, so it goes on when that is closed.
 *
 * @param folder its own, for the backup while it is sent
 * @param patience how long the TV may say nothing
 * @param patienceWithUser the same while it waits for its user. Android's own pages, which install an extension, stop the
 * link for as long as they are open.
 */
class SetupSender(
    private val link: TvLink,
    private val phone: PhoneContents,
    private val folder: File,
    private val scope: CoroutineScope,
    private val patience: Duration = 60.seconds,
    private val patienceWithUser: Duration = 10.minutes,
) {
    private val _state = MutableStateFlow<SendState?>(null)

    /** Null if nothing was sent, or the user has seen how it ended. */
    val state: StateFlow<SendState?> = _state.asStateFlow()

    /** The [SetupOffer.id] of the last one. */
    @Volatile
    private var lastId = 0L

    // The app may have been killed while it sent something
    private var job: Job = scope.launch { folder.deleteRecursively() }

    suspend fun contents(): SetupContents = phone.read()

    /**
     * Sends these [parts] to [tv], which has to be connected. Does nothing while something else is sent, and nothing with
     * [SetupPart.Sync] but without a [password].
     */
    @Synchronized
    fun send(tv: LinkedTv, parts: Set<SetupPart>, password: String = "") {
        if (_state.value?.isUnderWay == true || (SetupPart.Sync in parts && password.isEmpty())) return
        _state.value = SendState(tv, SendPhase.Preparing)
        // Not kept longer than it takes to send it
        var secret: String? = password
        val before = job
        job = scope.launch {
            before.join()
            val end = try {
                send(tv, parts) { secret.orEmpty().also { secret = null } }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Without the message, which can hold a title
                Log.w(TAG, "The setup can't be sent: ${e::class.simpleName}")
                SendPhase.Failed(NOT_READ)
            } finally {
                secret = null
                folder.deleteRecursively()
            }
            _state.value = SendState(tv, end)
        }
    }

    /** Another try to sign in, for a TV that asks for it. False if it couldn't be sent. */
    suspend fun sendPassword(password: String): Boolean {
        val asked = _state.value ?: return false
        val steps = (asked.phase as? SendPhase.Working)?.steps?.takeIf { it.needPassword } ?: return false
        val connection = connectionTo(asked.tv) ?: return false
        if (!link.send(SetupPassword(password, lastId), connection)) return false
        // Until the TV answers. If it never got it, it asks again.
        val trying = steps.map { if (it.kind == SetupKind.Sync) SetupStep(it.kind, SetupStatus.Running) else it }
        _state.compareAndSet(asked, SendState(asked.tv, SendPhase.Working(trying)))
        return true
    }

    /** The user knows how it ended. */
    @Synchronized
    fun forget() {
        if (_state.value?.isUnderWay == false) _state.value = null
    }

    private suspend fun send(tv: LinkedTv, parts: Set<SetupPart>, password: () -> String): SendPhase = coroutineScope {
        val connection = connectionTo(tv) ?: return@coroutineScope SendPhase.Failed(NOT_SENT)
        val id = Random.nextLong()
        lastId = id
        // Null: the connection has ended
        val answers = Channel<LinkMessage?>(Channel.UNLIMITED)
        launch(start = CoroutineStart.UNDISPATCHED) {
            link.messages.collect { if (it is SetupProgress && it.id == id || it is SetupRefused) answers.send(it) }
        }
        launch {
            link.status.first { it !== connection }
            answers.send(null)
        }
        try {
            folder.mkdirs()
            val file = File(folder, "backup.zip")
            val keys = setupKeys(parts)
            if (keys.isNotEmpty()) phone.backup(file, keys)
            val offer = offer(id, parts, keys, file.length(), password())
                ?: return@coroutineScope SendPhase.Failed(SIGNED_OUT)
            if (!link.send(SetupStart(offer), connection)) return@coroutineScope SendPhase.Failed(NOT_SENT)

            val answer = withTimeoutOrNull(patience) { answers.receiveCatching() }
                ?: return@coroutineScope SendPhase.Failed(NO_ANSWER)
            endOf(answer.getOrNull())?.let { return@coroutineScope it }
            if (keys.isNotEmpty()) sendPieces(tv, connection, file, answers)?.let { return@coroutineScope it }
            if (!link.send(SetupEnd, connection)) return@coroutineScope SendPhase.Failed(NOT_SENT)
            file.delete()
            waitForTheTv(tv, answers)
        } finally {
            coroutineContext.job.cancelChildren()
        }
    }

    private fun connectionTo(tv: LinkedTv) = (link.status.value as? LinkStatus.Connected)?.takeIf { it.tv.deviceId == tv.deviceId }

    /** How it ends with this [answer], before everything is sent. Null if it goes on. */
    private fun endOf(answer: LinkMessage?): SendPhase? = when (answer) {
        null -> SendPhase.Failed(NOT_SENT)
        is SetupRefused -> SendPhase.Failed(answer.why.explain())
        is SetupProgress -> if (answer.isOver) SendPhase.Over(answer.steps) else null
        else -> null
    }

    /** Null once all are sent. */
    private suspend fun sendPieces(
        tv: LinkedTv,
        connection: LinkStatus.Connected,
        file: File,
        answers: Channel<LinkMessage?>,
    ): SendPhase? {
        val size = file.length()
        var sent = 0L
        val buffer = ByteArray(SetupData.MAX_BYTES)
        file.inputStream().use { input ->
            while (true) {
                val count = input.read(buffer)
                if (count < 0) return null
                while (true) {
                    val answer = answers.tryReceive()
                    if (answer.isFailure) break
                    endOf(answer.getOrNull())?.let { return it }
                }
                // Waits while the TV is slow
                if (!link.send(SetupData(buffer.copyOf(count)), connection)) return SendPhase.Failed(NOT_SENT)
                sent += count
                _state.value = SendState(tv, SendPhase.Sending(sent.toFloat() / size))
            }
        }
    }

    /** The TV says how far it is, also if nothing changes, and when the phone comes back after a lost connection. */
    private suspend fun waitForTheTv(tv: LinkedTv, answers: Channel<LinkMessage?>): SendPhase {
        _state.value = SendState(tv, SendPhase.Working(emptyList()))
        var steps = emptyList<SetupStep>()
        while (true) {
            val patience = if (steps.any { it.status == SetupStatus.NeedsYou }) patienceWithUser else patience
            val progress = withTimeoutOrNull(patience) { answers.receiveAsFlow().filterIsInstance<SetupProgress>().first() }
                ?: return SendPhase.Failed(if (connectionTo(tv) == null) SENT_BUT_GONE else SILENT)
            if (progress.isOver) return SendPhase.Over(progress.steps)
            steps = progress.steps
            _state.value = SendState(tv, SendPhase.Working(steps))
        }
    }

    /** Null if the sync account is chosen, but not there anymore. */
    private suspend fun offer(id: Long, parts: Set<SetupPart>, keys: Set<String>, bytes: Long, password: String): SetupOffer? {
        val contents = phone.read()
        if (SetupPart.Sync in parts && contents.account == null) return null
        val offer = SetupOffer(
            backupKeys = keys,
            backupBytes = bytes,
            continueWatching = if (SetupPart.History in parts) contents.continueWatching.filter { it.fits() } else emptyList(),
            repos = if (SetupPart.Extensions in parts) contents.repos else emptyList(),
            extensions = if (SetupPart.Extensions in parts) contents.extensions else emptyList(),
            sync = if (SetupPart.Sync in parts) contents.account?.copy(password = password) else null,
            id = id,
        )
        // The newest come first
        return generateSequence(offer) { it.copy(continueWatching = it.continueWatching.dropLast(1)) }
            .first { it.continueWatching.isEmpty() || SetupStart(it).encode().size <= MAX_OFFER_BYTES }
    }

    private fun ContinueRow.fits() =
        listOf(itemUrl, source, title, imageUrl, episodeUrl, episodeName).sumOf { it.length } <= MAX_ROW_BYTES
}
