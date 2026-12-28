package com.programmersbox.anime.shared.link

import com.programmersbox.anime.shared.cast.CastTrack
import com.programmersbox.kmpmodels.KmpSubtitle
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlin.io.encoding.Base64

const val LINK_VERSION = 1

/**
 * What the phone and the TV say to each other once the link is encrypted. A new kind of message, or a new field with a
 * default, needs no new [LINK_VERSION]: an older app skips or ignores it. `toString` never shows a secret, nor
 * what somebody watches.
 */
@Serializable
sealed interface LinkMessage

// region Phone to TV

@Serializable
@SerialName("PairRequest")
data class PairRequest(
    val code: String,
    val phoneName: String,
    /** It knows [BackupStart]. False from an older app. */
    val takesBackups: Boolean = false,
) : LinkMessage {
    override fun toString() = "PairRequest(phoneName=$phoneName)"
}

@Serializable
@SerialName("Login")
data class Login(
    val token: String,
    /** As in [PairRequest]. */
    val takesBackups: Boolean = false,
) : LinkMessage {
    override fun toString() = "Login(…)"
}

/** The first message of a desktop app that wants to be linked by comparing a number. [name] is the computer's. */
@Serializable
@SerialName("MatchRequest")
data class MatchRequest(val name: String) : LinkMessage

/** The user says that the desktop app shows the same number as the TV. */
@Serializable
@SerialName("MatchConfirmed")
data object MatchConfirmed : LinkMessage

@Serializable
@SerialName("Play")
data class Play(val request: LinkPlayRequest) : LinkMessage

@Serializable
@SerialName("Control")
data class Control(
    val action: LinkAction,
    val positionMs: Long? = null,
    /** For [LinkAction.SelectTrack]; null turns subtitles off. */
    val trackId: Long? = null,
    val volume: Float? = null,
) : LinkMessage

@Serializable
enum class LinkAction { TogglePlay, SeekTo, SelectTrack, SetVolume, Stop }

@Serializable
@SerialName("TypeText")
data class TypeText(
    /** [TypingField.id] of the field it is for. */
    val fieldId: Int,
    /** All of the field's text from now on. Null leaves it as it is: of a password, the phone doesn't know what the TV has. */
    val text: String?,
    val done: Boolean,
    /** Counts the messages of this phone about this field, from 1. */
    val change: Int = 0,
) : LinkMessage {
    override fun toString() = "TypeText(fieldId=$fieldId, done=$done)"
}

@Serializable
@SerialName("SetupStart")
data class SetupStart(val offer: SetupOffer) : LinkMessage

/** The next piece of the backup, once the TV has answered [SetupStart] with a [SetupProgress]. At most [MAX_BYTES], in order. */
@Serializable
@SerialName("SetupData")
class SetupData(@Serializable(with = Base64Bytes::class) val bytes: ByteArray) : LinkMessage {
    init {
        require(bytes.size <= MAX_BYTES) { "A piece of a backup has at most $MAX_BYTES bytes, not ${bytes.size}" }
    }

    override fun equals(other: Any?) = other is SetupData && bytes.contentEquals(other.bytes)
    override fun hashCode() = bytes.contentHashCode()
    override fun toString() = "SetupData(${bytes.size} bytes)"

    companion object {
        const val MAX_BYTES = 64 * 1024
    }
}

@Serializable
@SerialName("SetupEnd")
data object SetupEnd : LinkMessage

/** Another try at the password of [LinkSync], while the step for it is [SetupStatus.NeedsYou]. */
@Serializable
@SerialName("SetupPassword")
data class SetupPassword(
    val password: String,
    /** The [SetupOffer.id]. */
    val id: Long = 0,
) : LinkMessage {
    override fun toString() = "SetupPassword(…)"
}

/** How the phone is doing with the backup of a [BackupStart]. */
@Serializable
@SerialName("BackupReply")
data class BackupReply(
    /** The [BackupStart.id]. */
    val id: Long,
    val status: BackupStatus,
    /** How many bytes it has. */
    val received: Long = 0,
) : LinkMessage

/** All but the first two are the end. */
@Serializable
enum class BackupStatus {
    Receiving,

    /** The phone has everything, and asks its user where to save it. */
    Asking,
    Saved,
    Declined,
    Busy,
    TooBig,

    /** Its storage has no space. */
    Full,

    /** The app isn't in front, so it can't ask. */
    Background,
    Failed,
}

// endregion

// region TV to phone

/** The phone is let in. [token] and [tvId] only come after a [PairRequest] or a [MatchRequest]. */
@Serializable
@SerialName("Welcome")
data class Welcome(
    val tvName: String,
    val token: String? = null,
    /** What the TV announces too, where anybody can say it. Null from an older TV. */
    val tvId: String? = null,
) : LinkMessage {
    override fun toString() = "Welcome(tvName=$tvName)"
}

/** Null: nothing plays. */
@Serializable
@SerialName("PlayerState")
data class PlayerState(val state: LinkPlayerState?) : LinkMessage

@Serializable
@SerialName("PlayFailed")
data class PlayFailed(
    val message: String,
    /** [LinkPlayRequest.id] of what can't be played. */
    val requestId: String? = null,
) : LinkMessage {
    // It can hold the link.
    override fun toString() = "PlayFailed(…)"
}

/** Null: no text field is focused. */
@Serializable
@SerialName("Typing")
data class Typing(
    val field: TypingField?,
    /** The last [TypeText.change] that the TV had from this phone. Later ones replace what this says. */
    val seen: Int = 0,
) : LinkMessage

@Serializable
data class TypingField(
    /** Another one each time a field gets the focus. */
    val id: Int,
    val label: String,
    /** Empty if it [isPassword]. */
    val text: String,
    val isPassword: Boolean,
    val isSingleLine: Boolean = true,
    /** It takes a web address. */
    val isLink: Boolean = false,
) {
    override fun toString() = "TypingField(id=$id, label=$label, isPassword=$isPassword)"
}

/** The longest text that a phone types. */
const val MAX_TYPED = 4_000

private val LineBreak = Regex("\r\n|[\r\u2028\u2029]")

/** With the spaces around them. It starts at the first space only, so that a long row of them takes no time. */
private val LineBreaks = Regex("(?<! ) *\n[ \n]*")

/** What may go into a text field: no control characters, spaces for line breaks if there is only one line, and not too much. */
fun cleanTyped(text: CharSequence, isSingleLine: Boolean): String {
    val lines = text.replace(LineBreak, "\n").filterNot { it != '\n' && it.isISOControl() }
    val clean = if (isSingleLine) lines.replace(LineBreaks, "\n").trim('\n').replace('\n', ' ') else lines
    val end = if (clean.length > MAX_TYPED && clean[MAX_TYPED - 1].isHighSurrogate()) MAX_TYPED - 1 else MAX_TYPED
    return clean.take(end)
}

@Serializable
@SerialName("SetupProgress")
data class SetupProgress(
    val steps: List<SetupStep>,
    /** The TV does nothing more for this setup by itself, whatever state the [steps] are in. */
    val isOver: Boolean = false,
    /** The [SetupOffer.id]. The TV also tells how the last setup ended, for example to a phone that comes back. */
    val id: Long = 0,
) : LinkMessage

/** The answer to a [SetupStart] that the TV doesn't take. */
@Serializable
@SerialName("SetupRefused")
data class SetupRefused(val why: LinkRefusal) : LinkMessage

/**
 * A backup of the TV, for a phone that [takes backups][Login.takesBackups]. Its pieces follow after the first [BackupReply].
 *
 * @param name of the file
 */
@Serializable
@SerialName("BackupStart")
data class BackupStart(val id: Long, val name: String, val bytes: Long) : LinkMessage

/** The next piece, in order. At most [MAX_BYTES], and never more than [MAX_AHEAD] that the phone hasn't replied to. */
@Serializable
@SerialName("BackupData")
class BackupData(@Serializable(with = Base64Bytes::class) val bytes: ByteArray) : LinkMessage {
    init {
        require(bytes.size <= MAX_BYTES) { "A piece of a backup has at most $MAX_BYTES bytes, not ${bytes.size}" }
    }

    override fun equals(other: Any?) = other is BackupData && bytes.contentEquals(other.bytes)
    override fun hashCode() = bytes.contentHashCode()
    override fun toString() = "BackupData(${bytes.size} bytes)"

    companion object {
        const val MAX_BYTES = 64 * 1024
        const val MAX_AHEAD = 8 * MAX_BYTES
    }
}

/** That was all of it. */
@Serializable
@SerialName("BackupEnd")
data class BackupEnd(val id: Long) : LinkMessage

@Serializable
data class SetupStep(val kind: SetupKind, val status: SetupStatus, val detail: String? = null)

@Serializable
enum class SetupKind { Backup, Continue, Extensions, Sync }

@Serializable
enum class SetupStatus { Waiting, Running, Done, NeedsYou, Failed }

// endregion

/** Why the TV doesn't let a phone in. The order is what is sent: only add at the end. */
enum class LinkRefusal {
    PhoneTooOld,
    TvTooOld,
    NotPaired,
    CodeExpired,
    Busy,

    /** The TV plays something, or somebody types there, so it can't ask whether to link. */
    InUse,
}

/**
 * What `CastRequest` holds, except its file and what is only for Chromecast, and what the TV needs for history and Up next, as
 * far as the phone knows it.
 */
@Serializable
data class LinkPlayRequest(
    val showTitle: String,
    val episodeName: String,
    val posterUrl: String?,
    val url: String,
    val mimeType: String?,
    val headers: Map<String, String>,
    val subtitles: List<KmpSubtitle>,
    val selectedSubtitle: Int?,
    val startPositionMs: Long,
    val subtitleOrigin: String = "source",
    val itemUrl: String? = null,
    val episodeUrl: String? = null,
    val source: String? = null,
    val incognito: Boolean = false,
    /** Made up by the phone, to know its episode by. */
    val id: String? = null,
) {
    // The link and its headers can hold a session.
    override fun toString() = "LinkPlayRequest(source=$source)"
}

/** What `CastUiState` holds, except the connection. */
@Serializable
data class LinkPlayerState(
    val showTitle: String? = null,
    val episodeName: String? = null,
    val posterUrl: String? = null,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val playing: Boolean = false,
    val tracks: List<CastTrack> = emptyList(),
    val activeTrackId: Long? = null,
    val volume: Float = 0f,
    val currentCue: String? = null,
    val canSetVolume: Boolean = false,
    /** [LinkPlayRequest.id] of what plays, also when the TV went on from there to the next episode or another server. */
    val requestId: String? = null,
    /** This is another episode than the one with [requestId], which the TV went on to. */
    val isNext: Boolean = false,
) {
    override fun toString() = "LinkPlayerState(positionMs=$positionMs, durationMs=$durationMs, playing=$playing)"
}

private val linkJson = Json { ignoreUnknownKeys = true }

internal fun LinkMessage.encode(): ByteArray = linkJson.encodeToString(LinkMessage.serializer(), this).encodeToByteArray()

/** Null for a kind of message that this version doesn't know, and for anything it can't read. */
internal fun decodeLinkMessage(bytes: ByteArray): LinkMessage? = try {
    linkJson.decodeFromString(LinkMessage.serializer(), bytes.decodeToString())
} catch (_: IllegalArgumentException) { // SerializationException is one
    null
}

/** Base64 instead of a list of numbers, which would be three times as long. */
private object Base64Bytes : KSerializer<ByteArray> {
    override val descriptor = PrimitiveSerialDescriptor("Base64Bytes", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: ByteArray) = encoder.encodeString(Base64.encode(value))
    override fun deserialize(decoder: Decoder): ByteArray = Base64.decode(decoder.decodeString())
}
