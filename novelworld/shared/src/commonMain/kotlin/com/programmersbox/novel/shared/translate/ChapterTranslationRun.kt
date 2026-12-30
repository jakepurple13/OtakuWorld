package com.programmersbox.novel.shared.translate

import com.programmersbox.kmpuiviews.domain.TranslationHandler
import com.programmersbox.kmpuiviews.domain.TranslatorUnavailable
import com.programmersbox.kmpuiviews.translation.LanguagePacks
import com.programmersbox.kmpuiviews.translation.TranslatorPack
import com.programmersbox.kmpuiviews.translation.downloadOrStall
import com.programmersbox.kmpuiviews.translation.normalizeLang
import com.programmersbox.kmpuiviews.translation.packTimeoutMessage
import com.programmersbox.kmpuiviews.translation.primaryLang
import com.programmersbox.kmpuiviews.translation.statedLanguage
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.seconds

sealed interface BlockState {
    data object Working : BlockState
    data class Done(val text: String, val edited: Boolean) : BlockState
    data object Failed : BlockState
}

sealed interface RunStatus {
    /** [fraction] is null when the pack's size isn't known. */
    data class DownloadingPack(val label: String, val fraction: Float?) : RunStatus
    data class WaitingForWifi(val label: String) : RunStatus

    /** [number] is the block being worked on, counting the ones already translated. */
    data class Translating(val number: Int, val total: Int) : RunStatus
    data object Finished : RunStatus
    data class Incomplete(val failed: Int) : RunStatus
    data class Stopped(val message: String, val retryable: Boolean) : RunStatus
    data object SameLanguage : RunStatus
    data object UnknownLanguage : RunStatus
}

/** [first]: first visible block index. [limit]: blocks at or past this index aren't laid out yet. */
data class ReadPosition(val first: Int, val limit: Int)

/** Chosen again before each block, so the run follows the reader. */
internal fun nextBlock(pending: Collection<Int>, position: ReadPosition): Int? =
    pending.filter { it >= position.first && it < position.limit }.minOrNull()
        ?: pending.filter { it < position.first }.minOrNull()
        ?: pending.minOrNull()

/** Translates one chapter, block by block. Safe to call from any coroutine. */
class ChapterTranslationRun(
    val itemUrl: String,
    val chapterUrl: String,
    val blocks: List<TranslatableBlock>,
    private val translator: TranslationHandler,
    private val packs: LanguagePacks,
    private val store: NovelTranslationStore,
    /** Whether Wi-Fi is connected; null when that can't be told. */
    private val onWifi: suspend () -> Boolean?,
) {
    // Locks are taken in this order. [run] holds the first throughout, so a new run starts after a cancelled one is tidied up.
    private val running = Mutex()

    /** One translator call or pack download at a time. Only its holder makes a block [BlockState.Working]. */
    private val translating = Mutex()

    /** Guards the fields below and the order of saves. Never held while translating. */
    private val writing = Mutex()
    private var target: String? = null

    /** The language the texts in [states] were translated from. Null while [target]'s text isn't loaded. */
    private var textSource: String? = null

    /** Whether detection said so. If not, [textSource] was stated and auto-detect can't trust the texts. */
    private var textDetected = false

    /** What the store holds. */
    private var saved: SavedChapter? = null

    /** Saved edits of text the chapter doesn't have now. A source may serve something else once, so they stay saved. */
    private var otherEdits = emptyMap<String, SavedBlock>()

    /** The text a block had before [retranslate] made it [BlockState.Working]: saved until the new one is there. */
    private var replacing: Pair<Int, BlockState.Done>? = null

    /** The language detection found; only [run] uses it. */
    private var detected: String? = null

    /** Auto-detect is on for texts of a stated language and hasn't confirmed it yet. */
    private var unconfirmed = false

    private val byIndex = blocks.associateBy { it.index }
    private val states = blocks.associate { it.index to MutableStateFlow<BlockState?>(null) }
    private val noBlock = MutableStateFlow<BlockState?>(null)
    private val _status = MutableStateFlow<RunStatus?>(null)
    private val _found = MutableStateFlow<String?>(null)

    /** Null while nothing runs, after a cancel, and while the language is being found. */
    val status: StateFlow<RunStatus?> = _status.asStateFlow()

    /** The chapter's language when it isn't stated: what detection or the saved text says, once known. */
    val found: StateFlow<String?> = _found.asStateFlow()

    /** Null: not translated. */
    fun block(index: Int): StateFlow<BlockState?> = states[index] ?: noBlock

    /**
     * Loads saved text, then translates what is missing from [source] (null or "auto": detect it) to
     * [target]. Returns when done or stopped. Cancel the caller to stop. A second call waits for the first.
     */
    suspend fun run(source: String?, target: String, position: () -> ReadPosition) = running.withLock {
        _status.value = null
        var end: RunStatus? = null
        try {
            end = guarded {
                coroutineScope {
                    val finished = Channel<Unit>(Channel.CONFLATED)
                    // A save rewrites the whole chapter, so blocks that finish quickly share one
                    val saver = launch {
                        for (block in finished) {
                            change { }
                            delay(SAVE_INTERVAL)
                        }
                    }
                    translateMissing(statedLanguage(source), target, position) { finished.trySend(Unit) }.also { saver.cancel() }
                }
            }.getOrElse { it.stopped() }
        } finally {
            change {
                // Counted here, as an edit may have come since
                _status.value = if (end == RunStatus.Finished) outcome() else end
            }
        }
    }

    /** Replaces the translation of a block. Does nothing until a [run] has shown text. */
    suspend fun edit(index: Int, text: String) {
        val state = states[index] ?: return
        val edit = text.trim().ifEmpty { return }
        change { if (textSource != null) state.value = BlockState.Done(edit, edited = true) }
    }

    /**
     * Translates a block again, dropping its edit, after the block in progress. Returns why it failed, and
     * the block then keeps the translation it had. Null when it worked, and when it did nothing: no such
     * block, no [run] has shown text yet, or the languages or the block changed meanwhile. [asked] is the block's
     * state when the reader asked for this, so an edit made while this waits stays.
     */
    suspend fun retranslate(index: Int, asked: BlockState? = block(index).value): RunStatus.Stopped? {
        val block = byIndex[index] ?: return null
        return translating.withLock {
            val (from, to) = writing.withLock { textSource to target }
            if (from == null || to == null) return null
            preparePacksAgain(from, to)?.let { return it }
            writing.withLock {
                // The languages changed meanwhile, so the block is translated again anyway
                if (textSource != from || target != to) return null
                if (!states.getValue(index).compareAndSet(asked, BlockState.Working)) return null
                if (asked is BlockState.Done) replacing = index to asked
            }
            try {
                translate(block, before = asked, from, to)?.stopped()
            } finally {
                change { replacing = null }
            }
        }
    }

    /** Failed blocks may run again. */
    fun clearFailures() = states.values.forEach { it.compareAndSet(BlockState.Failed, null) }

    /** [RunStatus.Finished] when no block is left to try, whether or not some failed. */
    private suspend fun translateMissing(
        requested: String?,
        target: String,
        position: () -> ReadPosition,
        onBlock: () -> Unit,
    ): RunStatus {
        val targetLang = target.normalizeLang().primaryLang()
        val known = requested ?: detected
        if (requested != null) _found.value = null
        if (known == targetLang) return sameLanguage(known, target, requested)
        val unsure = writing.withLock {
            open(target, known, detected = requested == null)
            unconfirmed = known == null && textSource != null && !textDetected
            if (requested == null) _found.value = textSource.takeIf { !unconfirmed }
            unconfirmed
        }
        if (pending().isEmpty() && !unsure) return RunStatus.Finished

        val language = known
            ?: guarded { translating.withLock { translator.detectLanguage(detectionSample(blocks)) } }
                .getOrElse { return it.stopped() }
                .let(::statedLanguage)
                ?.also { detected = it }
            // Not recognised this time: the saved text says what it was
            ?: writing.withLock { textSource }
            ?: return RunStatus.UnknownLanguage
        if (language == targetLang) return sameLanguage(language, target, requested)
        // Saved at once: a chapter that lost texts isn't complete any more, and a confirmed language needs no other check
        change {
            unconfirmed = false
            use(language, detected = requested == null && detected != null)
            if (requested == null) _found.value = language.takeIf { textDetected }
        }
        if (pending().isEmpty()) return RunStatus.Finished
        translating.withLock { preparePacks(language, target) }?.let { return it }

        var failures = 0
        while (true) {
            val failure = translating.withLock {
                val pending = pending()
                val index = nextBlock(pending, position()) ?: return RunStatus.Finished
                // False when the reader edited it just now
                if (!states.getValue(index).compareAndSet(null, BlockState.Working)) return@withLock null
                _status.value = RunStatus.Translating(blocks.size - pending.size + 1, blocks.size)
                translate(byIndex.getValue(index), before = null, language, target)
            }
            onBlock()
            if (failure == null) failures = 0
            else if (failure.endsRun() || ++failures == MAX_FAILURES) return failure.stopped()
        }
    }

    private fun pending(): List<Int> = states.mapNotNull { (index, state) -> index.takeIf { state.value == null } }

    /** Nothing to show. What is saved stays as it is: picking another language loads it again. */
    private suspend fun sameLanguage(language: String, target: String, requested: String?): RunStatus = writing.withLock {
        this.target = target
        textSource = null
        saved = null
        show(emptyMap())
        if (requested == null) _found.value = language
        RunStatus.SameLanguage
    }

    /**
     * Translates [block], which is [BlockState.Working]; returns the failure. [before] is what it goes back
     * to when cancelled, when the run ends with it, and instead of losing a translation it had.
     */
    private suspend fun translate(block: TranslatableBlock, before: BlockState?, source: String, target: String): Throwable? {
        var after = before
        try {
            val result = guarded { translateText(block.text, source, target.normalizeLang()) }
            val failure = result.exceptionOrNull()
            after = when {
                failure == null -> BlockState.Done(result.getOrThrow(), edited = false)
                failure.endsRun() || before is BlockState.Done -> before
                else -> BlockState.Failed
            }
            return failure
        } finally {
            // An edit or other languages came first: not Working any more, and this result is late
            states.getValue(block.index).compareAndSet(BlockState.Working, after)
        }
    }

    private suspend fun translateText(text: String, source: String, target: String): String {
        val space = if (target.primaryLang() in UNSPACED) "" else " "
        val result = StringBuilder()
        for (part in splitLongText(text)) {
            if (part.isBlank()) continue
            val translation = withTimeout(TRANSLATE_TIMEOUT) { translator.translate(part.trim(), source, target) }.trim()
            check(translation.isNotEmpty()) { "Blank translation" }
            result.append(translation)
            // Translators drop the space a part ended with
            result.append(if (part.takeLastWhile(Char::isWhitespace).contains('\n')) "\n" else space)
        }
        return result.trim().toString()
    }

    /** Downloads what is missing, as its own step: inside a translation it would wait silently, maybe forever. */
    private suspend fun preparePacks(source: String, target: String): RunStatus.Stopped? {
        val missing = guarded { packs.missing(source, target.normalizeLang().primaryLang()) }.getOrElse { return it.stopped() }
        for (pack in missing) {
            val arrived = guarded {
                // A pack without a size is ML Kit's, which waits for Wi-Fi without saying so
                while (pack.bytes == null && onWifi() == false) {
                    _status.value = RunStatus.WaitingForWifi(pack.label)
                    delay(WIFI_CHECK)
                }
                showDownload(pack, done = 0)
                packs.downloadOrStall(pack) { showDownload(pack, it) }
            }.getOrElse { return it.stopped() }
            if (!arrived) return RunStatus.Stopped(packTimeoutMessage(pack), retryable = true)
        }
        return null
    }

    /** [preparePacks] outside a run, putting back the status it replaced. */
    private suspend fun preparePacksAgain(source: String, target: String): RunStatus.Stopped? {
        val before = _status.value.takeIf { it !is RunStatus.Translating }
        try {
            return preparePacks(source, target)
        } finally {
            val now = _status.value
            if (now is RunStatus.DownloadingPack || now is RunStatus.WaitingForWifi) _status.compareAndSet(now, before)
        }
    }

    private fun showDownload(pack: TranslatorPack, done: Long) {
        val fraction = pack.bytes?.takeIf { it > 0 }?.let { (done.toFloat() / it).coerceIn(0f, 1f) }
        _status.value = RunStatus.DownloadingPack(pack.label, fraction)
    }

    // Everything below needs [writing], which [change] takes.

    /** Changes texts, then saves them if they differ from the store. Finishes even when cancelled. */
    private suspend fun change(block: suspend () -> Unit) = withContext(NonCancellable) {
        writing.withLock {
            block()
            save()
            val now = _status.value
            if (now == RunStatus.Finished || now is RunStatus.Incomplete) _status.value = outcome()
            // Only set once a run has ended
            if (now is RunStatus.Stopped && !unconfirmed && outcome() == RunStatus.Finished) _status.value = RunStatus.Finished
        }
    }

    /**
     * Loads [target]'s saved text, or keeps what is here, without what [source] makes out of date. [detected]: whether
     * detection found [source].
     */
    private suspend fun open(target: String, source: String?, detected: Boolean) {
        if (this.target != target || textSource == null) {
            var loaded: SavedChapter? = null
            bestEffort("loaded") { loaded = store.load(itemUrl, chapterUrl, target) }
            this.target = target
            saved = loaded
            val usable = if (source == null) loaded else loaded?.validFor(source)
            textSource = usable?.source ?: source
            textDetected = usable?.detected == true || source != null && detected
            val keys = blocks.mapTo(mutableSetOf()) { it.key }
            otherEdits = usable?.blocks.orEmpty().filter { (key, block) -> block.edited && key !in keys }
            show(usable?.blocks.orEmpty())
        } else if (source != null) {
            use(source, detected)
        }
    }

    /** The texts are from [source] from now on. Those from another language go, unless edited. */
    private fun use(source: String, detected: Boolean) {
        val current = snapshot()
        val kept = current?.validFor(source)
        if (kept != null && kept !== current) show(kept.blocks)
        textSource = kept?.source ?: source
        textDetected = kept?.detected == true || detected
    }

    private fun show(texts: Map<String, SavedBlock>) = blocks.forEach { block ->
        states.getValue(block.index).value = texts[block.key]?.let { BlockState.Done(it.text, it.edited) }
    }

    /** What [block] is translated as, also while that is being replaced. */
    private fun text(block: TranslatableBlock): BlockState.Done? = when (val state = states.getValue(block.index).value) {
        is BlockState.Done -> state
        BlockState.Working -> replacing?.takeIf { it.first == block.index }?.second
        else -> null
    }

    private fun snapshot(): SavedChapter? {
        val source = textSource ?: return null
        val target = target ?: return null
        val texts = blocks.mapNotNull { block ->
            text(block)?.let { block.key to SavedBlock(it.text, it.edited) }
        }.toMap()
        return SavedChapter(
            itemUrl = itemUrl,
            chapterUrl = chapterUrl,
            source = source,
            target = target,
            blocks = otherEdits + texts,
            complete = texts.size == blocks.size,
            detected = textDetected,
        )
    }

    private suspend fun save() {
        val chapter = snapshot() ?: return
        if (chapter == saved || chapter.blocks.isEmpty() && saved == null) return
        bestEffort("saved") {
            store.save(chapter)
            saved = chapter
        }
    }

    /** Null when there is still something to translate. */
    private fun outcome(): RunStatus? {
        val missing = blocks.filter { text(it) == null }
        return when {
            missing.isEmpty() -> RunStatus.Finished
            missing.any { states.getValue(it.index).value == null } -> null
            else -> RunStatus.Incomplete(missing.size)
        }
    }

    private companion object {
        const val MAX_FAILURES = 3
        val SAVE_INTERVAL = 1.seconds
        val WIFI_CHECK = 3.seconds

        /** One translator call, as for MangaWorld's pages. */
        val TRANSLATE_TIMEOUT = 90.seconds

        /** Languages without spaces between sentences. */
        val UNSPACED = setOf("ja", "zh")
    }
}

/** Runs [block], turning everything it throws into a failed [Result]. Only our own cancellation goes on. */
private suspend inline fun <T> guarded(block: () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (e: Throwable) {
        currentCoroutineContext().ensureActive()
        Result.failure(e)
    }

/** Trying another block won't help: there is no translator, or something like memory is short. */
private fun Throwable.endsRun() = this is TranslatorUnavailable || this is Error

/** The disk failing mustn't stop a translation. */
private suspend inline fun bestEffort(what: String, block: () -> Unit) {
    guarded(block).onFailure { println("novel translations: chapter not $what: $it") }
}

private fun Throwable.stopped(): RunStatus.Stopped {
    println("novel translations: stopped: $this")
    return when (this) {
        is TimeoutCancellationException -> RunStatus.Stopped("Translation timed out.", retryable = true)
        // Pack steps and engines say what went wrong
        is TranslatorUnavailable -> RunStatus.Stopped(message.orEmpty(), retryable)
        else -> RunStatus.Stopped("Couldn't translate this text.", retryable = true)
    }
}
