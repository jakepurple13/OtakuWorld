package com.programmersbox.animeworldtv.data

import com.programmersbox.anime.shared.link.BackupData
import com.programmersbox.anime.shared.link.BackupEnd
import com.programmersbox.anime.shared.link.BackupReply
import com.programmersbox.anime.shared.link.BackupStart
import com.programmersbox.anime.shared.link.BackupStatus
import com.programmersbox.animeworldtv.link.LinkServer
import com.programmersbox.animeworldtv.link.LinkedPhones
import com.programmersbox.animeworldtv.settings.readAgain
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.InputStream
import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val GONE = "The phone isn't connected"
private const val SILENT = "The phone doesn't answer"

/**
 * Sends backups to the linked phones that are connected.
 *
 * @param patience how long a phone may say nothing
 * @param patienceWithUser the same while it asks its user. Its file picker is another app, so the link ends meanwhile.
 */
class PhoneBackups(
    private val server: LinkServer,
    linkedPhones: LinkedPhones,
    private val patience: Duration = 20.seconds,
    private val patienceWithUser: Duration = 3.minutes,
) {
    /** Without those whose app is too old for it. */
    val phones: Flow<List<BackupPlace.Phone>> = combine(server.takeBackups, linkedPhones.phones.readAgain()) { able, phones ->
        phones.filter { it.id in able }.map { BackupPlace.Phone(it.id, it.name) }
    }

    /** Returns once the phone has saved it. Throws a [BackupException] if it didn't. */
    suspend fun send(file: File, name: String, phone: BackupPlace.Phone): Unit = coroutineScope {
        if (phone.id !in server.takeBackups.value) throw BackupException(GONE)
        val id = Random.nextLong()
        // Null: the connection has ended
        val replies = Channel<BackupReply?>(Channel.UNLIMITED)
        try {
            launch(start = CoroutineStart.UNDISPATCHED) {
                server.messages.collect { from ->
                    (from.message as? BackupReply)?.takeIf { from.phoneId == phone.id && it.id == id }?.let { replies.send(it) }
                }
            }
            // What was on its way is lost, also if the phone is back at once
            val leaving = listOf(
                launch(start = CoroutineStart.UNDISPATCHED) {
                    server.joined.first { it == phone.id }
                    replies.send(null)
                },
                launch {
                    server.connected.first { phone.id !in it }
                    replies.send(null)
                },
            )
            server.send(BackupStart(id, name, file.length()), phone.id)
            replies.next(BackupStatus.Receiving)
            file.inputStream().use { sendPieces(it, phone, replies) }
            server.send(BackupEnd(id), phone.id)
            while (replies.next(BackupStatus.Receiving, BackupStatus.Asking).status != BackupStatus.Asking) Unit
            leaving.forEach { it.cancel() }
            val answer = withTimeoutOrNull(patienceWithUser) {
                var reply: BackupReply?
                do reply = replies.receive() while (reply == null)
                reply
            } ?: throw BackupException("Nobody answered on the phone. Look there whether it was saved.")
            if (answer.status != BackupStatus.Saved) throw BackupException(answer.status.explain())
        } finally {
            coroutineContext.job.cancelChildren()
        }
    }

    /** Never far ahead of the phone: what waits for it is in memory, and a phone with too much of that is disconnected. */
    private suspend fun sendPieces(input: InputStream, phone: BackupPlace.Phone, replies: Channel<BackupReply?>) {
        val buffer = ByteArray(BackupData.MAX_BYTES)
        var sent = 0L
        var received = 0L
        while (true) {
            val count = input.read(buffer)
            if (count < 0) return
            while (sent + count - received > BackupData.MAX_AHEAD) received = replies.next(BackupStatus.Receiving).received
            server.send(BackupData(buffer.copyOf(count)), phone.id)
            sent += count
        }
    }

    /** Throws if it isn't one of the [expected], or if the phone is gone. */
    private suspend fun Channel<BackupReply?>.next(vararg expected: BackupStatus): BackupReply {
        val reply = withTimeoutOrNull(patience) { receiveCatching() } ?: throw BackupException(SILENT)
        val status = (reply.getOrNull() ?: throw BackupException(GONE)).status
        if (status !in expected) throw BackupException(status.explain())
        return reply.getOrThrow()!!
    }

    private fun BackupStatus.explain() = when (this) {
        BackupStatus.Declined -> "Nothing was saved, because the phone said no"
        BackupStatus.Busy -> "The phone still asks about another backup"
        BackupStatus.TooBig -> "This is too big for the phone"
        BackupStatus.Full -> "There isn't enough space on the phone"
        BackupStatus.Background -> "Open AnimeWorld on the phone and try again"
        else -> "The phone couldn't save it"
    }
}
