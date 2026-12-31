package com.programmersbox.manga.pagetranslate.readers

import com.programmersbox.kmpuiviews.translation.primaryLang
import com.programmersbox.manga.pagetranslate.model.SourceScript
import com.programmersbox.manga.pagetranslate.model.builtInReaderLanguages
import kotlinx.coroutines.flow.StateFlow

/**
 * Which reader reads a language. Japanese is always CharSpot; any other language goes to the
 * user reader that owns it ([UserReaderStore.owner]), else to Paddle's built-in reader when that
 * reads it. A language neither covers has no reader: it never falls back to Paddle.
 */
class ReaderLookup(private val store: UserReaderStore) {

    /** The user's readers; a change can cover or uncover languages. */
    val readers: StateFlow<List<UserReader>> get() = store.readers

    /** The reader for [lang] (a primary language code); null when nothing covers it. */
    fun scriptFor(lang: String): SourceScript? = when {
        lang == "ja" -> SourceScript.Japanese
        else -> store.owner(lang)?.let(SourceScript::User)
            ?: SourceScript.PaddleBuiltIn.takeIf { lang in builtInReaderLanguages }
    }

    /** True when a built-in reader reads [lang] (a primary language code), whatever user readers own. */
    fun hasBuiltInReader(lang: String): Boolean = lang in builtInReaderLanguages

    /** The built-in reader for [lang], ignoring user readers: what auto-detect's first read uses. */
    fun builtInScriptFor(lang: String): SourceScript =
        if (lang == "ja") SourceScript.Japanese else SourceScript.PaddleBuiltIn

    /**
     * The readers a [source] (normalized, null = auto-detect) may need; auto-detect may need either
     * built-in reader. Null when [source] has no reader.
     */
    fun scriptsFor(source: String?): List<SourceScript>? =
        if (source == null) listOf(SourceScript.Japanese, SourceScript.PaddleBuiltIn)
        else scriptFor(source.primaryLang())?.let(::listOf)

    /** False for a user reader whose files are gone from the disk; built-in readers always count as present. */
    fun hasFiles(script: SourceScript): Boolean = (script as? SourceScript.User)?.let { store.hasFiles(it.reader) } ?: true

    /** Languages some reader reads: the built-in ones, then those user readers add. */
    fun covered(): List<String> =
        (builtInReaderLanguages + store.readers.value.flatMap { it.languages }).distinct()

    /** One row per [covered] language, named by the user reader that owns it (null = a built-in reader). */
    fun fromRows(): List<FromRow> = covered().map { FromRow(it, scriptFor(it)?.let(::readerLabel)) }

    /** The name to show for [script]'s reader: the user reader's name; null for built-in readers. */
    fun readerLabel(script: SourceScript): String? = (script as? SourceScript.User)?.reader?.name
}

/** A From list language: [readerName] is the user reader that reads [code], or null for a built-in reader. */
data class FromRow(val code: String, val readerName: String?)
