package com.programmersbox.novel.shared.translate

import com.programmersbox.kmpuiviews.translation.TranslatorPack
import com.programmersbox.novel.shared.reader.html.ChapterBlock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow

/** How the reader shows a translated chapter. */
enum class NovelShow { Translation, Both, SideBySide }

/**
 * Primary subtags. [source] null = auto-detect. [target] is what the title is translated to now, [globalTarget]
 * the default from Translation settings. [detected]: the language auto-detect found in the open chapter, null
 * with a stated [source]. [remember]: the title keeps its own languages.
 */
data class NovelLanguages(
    val source: String?,
    val target: String?,
    val globalTarget: String,
    val detected: String?,
    val remember: Boolean,
)

/** What the reader asks before translation can turn on. */
sealed interface NovelSetup {
    /**
     * Nothing is saved for the title yet: confirm the languages with [NovelTranslation.start]. [detected] and
     * [packs] (what still has to be downloaded for these languages) fill in after the sheet shows.
     */
    data class FirstRun(
        val source: String?,
        val detected: String?,
        val target: String,
        val packs: List<TranslatorPack>,
    ) : NovelSetup

    /** No translator is set up. */
    data object NoEngine : NovelSetup
}

/** Translation of the open chapter, for the reader's UI. Call everything on the main thread. */
interface NovelTranslation {
    /** On for the open chapter. Stays on while chapters change; off for a chapter already in the target language. */
    val enabled: StateFlow<Boolean>
    val setup: StateFlow<NovelSetup?>

    /** Null until the title's saved languages are read. */
    val languages: StateFlow<NovelLanguages?>

    /** The open chapter only. Null while off, while a chapter loads, and while its language is being found. */
    val status: StateFlow<RunStatus?>

    /** The next chapter is translated and saved. */
    val nextReady: StateFlow<Boolean>

    /** The open chapter's translated name; null = show the original. */
    val chapterTitle: StateFlow<String?>

    /** Block [index] of the open chapter; null = show the original. The same flow for as long as the reader is open. */
    fun block(index: Int): StateFlow<BlockState?>

    /** Off stops all work, downloads included. On may ask first, see [setup]. */
    fun toggle()

    /** Answers [NovelSetup.FirstRun] and turns translation on. */
    fun start(source: String?, target: String)

    /** Closes the setup sheet; nothing is saved. */
    fun dismissSetup()

    /** Tries again what failed. */
    fun retry()

    /** Applies at once, but never turns translation on. With [remember] false the pick is for this reader only. */
    fun setLanguages(source: String?, target: String, remember: Boolean)

    /** On saves the current languages for the title. Off forgets them, but keeps them in this reader. */
    fun setRemember(remember: Boolean)

    /** Replaces a [BlockState.Done] block's text. */
    fun edit(index: Int, text: String)

    /** Translates a [BlockState.Done] block again, dropping its edit. */
    fun retranslate(index: Int)

    /** Drops the chapter's saved text, edits included, and translates it again if translation is on. */
    fun retranslateChapter()
    fun onPosition(position: ReadPosition)

    /** Target languages picked before, most recent first. */
    suspend fun recentTargets(): List<String>

    /**
     * The downloads to translate from [source] (null = auto-detect) to [target], for languages picked but not yet
     * set. Empty when nothing is needed or it can't be told. Saves nothing.
     */
    suspend fun packsFor(source: String?, target: String): List<TranslatorPack>

    /** Those of [codes] whose language pack isn't on the device. */
    suspend fun packsNeeded(codes: List<String>): Set<String>
}

/** A chapter's original text. [blocks] are as shown: their positions are the indexes [NovelTranslation] uses. */
class NovelChapter(val url: String, val name: String, val blocks: List<ChapterBlock>)

/** Null when this build can't translate, so the reader shows no button. */
fun interface NovelTranslationFactory {
    /** [scope] runs on the main thread; cancelling it closes the controller. */
    fun create(scope: CoroutineScope): NovelTranslationController?
}
