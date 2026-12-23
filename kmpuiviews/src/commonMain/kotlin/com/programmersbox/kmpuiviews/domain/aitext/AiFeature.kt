package com.programmersbox.kmpuiviews.domain.aitext

import com.programmersbox.kmpuiviews.domain.dailyoverview.PromptStyle
import com.programmersbox.kmpuiviews.domain.updatecheck.plural
import com.programmersbox.kmpuiviews.domain.updatecheck.UpdateUnit

/**
 * A task-specific on-device API (ML Kit GenAI) that can stand in for the Prompt API when Nano is
 * the engine. Only some features have one.
 */
sealed interface NanoTask {
    data object Summarize : NanoTask
    data object Proofread : NanoTask
    data class Rewrite(val style: RewriteStyle) : NanoTask
}

/**
 * Every on-device AI text feature, with everything needed to run it. To add a feature, add an
 * entry here and run it with [AiText.run] or [AiTask.start].
 *
 * @param system the system prompt
 * @param nanoTask the ML Kit API used instead of the Prompt API when Nano is picked and the API is ready
 * @param nanoMaxChars input longer than this (after [prepare]) skips Nano; null means no cap
 */
sealed class AiFeature<in I>(
    val system: String,
    val nanoTask: NanoTask? = null,
    val nanoMaxChars: Int? = null,
) {
    /** The text actually sent to the engine. Its length is the input length used to pick an engine. */
    abstract fun prepare(input: I): String

    /** The user prompt for [prepared] text. */
    open fun userPrompt(prepared: String): String = prepared

    /** The system prompt for the engine that answers. Small models get some reworded. */
    open fun systemFor(style: PromptStyle): String = system

    /** [systemFor] for features whose wording also depends on [input]. */
    open fun systemFor(style: PromptStyle, input: I): String = systemFor(style)

    /** The user prompt for the engine that answers; [prepared] is [prepare] of [input]. */
    open fun userPromptFor(style: PromptStyle, input: I, prepared: String): String = userPrompt(prepared)

    /** Cleans up the finished text. Applied only once generation is done, never to streamed text. */
    open fun finish(raw: String): String = raw

    /** [finish] for features that also check the answer against [input]. */
    open fun finish(raw: String, input: I): String = finish(raw)

    /** The AI settings switch for this feature. Null is only gated by the master switch. */
    abstract val toggle: AiToggle?

    /** Starts without a tap, so it stays off after a crash until the user starts AI themselves. */
    open val automatic: Boolean = false

    /** [AiToggle.needsFacts] of its switch. */
    val needsFacts: Boolean get() = toggle?.needsFacts == true

    data object Recap : AiFeature<String>(
        system = "You recap the end of a story chapter for a reader who is about to start the next one. " +
                "Write 2–3 sentences, plain prose, no preamble.",
    ) {
        // The reader shows the recap bar only when its "Chapter recap" switch (AiToggle.ChapterRecap) is on,
        // so the engine itself isn't gated by it; otherwise the reader could never offer the switch again.
        override val toggle: AiToggle? = null
        override fun prepare(input: String) = AiTextPrompts.recapTail(input)
        override fun userPrompt(prepared: String) = "Chapter ending:\n$prepared"
    }

    data object Tldr : AiFeature<String>(
        system = "You summarize a story description. Write exactly 3 bullets, one per line, " +
                "each starting with \"- \". No preamble.",
        nanoTask = NanoTask.Summarize,
    ) {
        override val toggle = AiToggle.Tldr
        override fun prepare(input: String) = AiTextPrompts.tldrHead(input)
        override fun userPrompt(prepared: String) = "Description:\n$prepared"
    }

    data object Proofread : AiFeature<String>(
        system = "You fix spelling, grammar and punctuation without changing meaning or tone. " +
                "Return only the corrected text.",
        nanoTask = NanoTask.Proofread,
        nanoMaxChars = AiTextPrompts.NANO_TEXT_LIMIT,
    ) {
        override val toggle = AiToggle.WritingTools
        override fun prepare(input: String) = input
    }

    data class Rewrite(val style: RewriteStyle) : AiFeature<String>(
        system = "${rewriteInstruction(style)} Return only the rewritten text.",
        nanoTask = NanoTask.Rewrite(style),
        nanoMaxChars = AiTextPrompts.NANO_TEXT_LIMIT,
    ) {
        override val toggle = AiToggle.WritingTools
        override fun prepare(input: String) = input
    }

    data object ListNames : AiFeature<List<String>>(
        system = "You name a user's custom list of titles. Suggest 3 names, one per line, max 4 words each. " +
                "No numbering, no preamble.",
    ) {
        override val toggle = AiToggle.ListSuggestions
        override fun prepare(input: List<String>) = listTitles(input)
        override fun userPrompt(prepared: String) = listPrompt(prepared)
        override fun systemFor(style: PromptStyle) = if (style == PromptStyle.Small) {
            "You invent a short name for a reader's collection. Describe the theme. Never use a title from the list. " +
                    "Reply with 3 names, one per line."
        } else {
            system
        }

        override fun finish(raw: String) = AiTextPrompts.parseNames(raw).joinToString("\n")

        override fun finish(raw: String, input: List<String>): String {
            val titles = input
                // A title can arrive as "Title (Source)", and the model leaves the source off
                .flatMap { listOf(it, it.replace(sourceSuffix, "")) }
                // Titles are tidied like names too, so a quoted title still matches
                .flatMap { AiTextPrompts.parseNames(it) + it.trim() }
            return finish(raw).lines()
                .filterNot { name -> titles.any { it.equals(name, ignoreCase = true) } }
                .joinToString("\n")
        }
    }

    data object ListDescription : AiFeature<List<String>>(
        system = "You write short descriptions for a user's custom list of titles. " +
                "Write 1–2 sentences describing what the list is about. Return only the description.",
    ) {
        override val toggle = AiToggle.ListSuggestions
        override fun prepare(input: List<String>) = listTitles(input)
        override fun userPrompt(prepared: String) = listPrompt(prepared)
    }

    /** The AI settings page's "Try it": a TL;DR of a fixed sample, gated only by the master switch. */
    data object TrySample : AiFeature<String>(system = Tldr.system) {
        override val toggle: AiToggle? = null
        override fun prepare(input: String) = Tldr.prepare(input)
        override fun userPrompt(prepared: String) = Tldr.userPrompt(prepared)
    }

    /** A short summary of the notifications from the latest update check, shown atop Notifications. */
    data object UpdateSummary : AiFeature<List<UpdateLine>>(
        system = "You summarize new chapter and episode updates for a reader. In 2 short sentences, say which " +
                "titles got the most new chapters or episodes, and anything notable in their names. Use only what's " +
                "given; don't invent plot. Plain prose, no lists, no preamble.",
    ) {
        override val toggle = AiToggle.UpdateSummary
        override val automatic = true
        override fun prepare(input: List<UpdateLine>) = input.take(MAX_UPDATE_LINES).joinToString("\n") { it.text }
        override fun userPrompt(prepared: String) = "New updates:\n$prepared"

        override fun systemFor(style: PromptStyle) = if (style == PromptStyle.Standard) {
            system
        } else {
            plainUpdateSystem(UpdateUnit.Chapters)
        }

        // One app only ever sends one unit
        override fun systemFor(style: PromptStyle, input: List<UpdateLine>) = if (style == PromptStyle.Standard) {
            system
        } else {
            plainUpdateSystem(input.firstOrNull()?.unit ?: UpdateUnit.Chapters)
        }

        override fun userPromptFor(style: PromptStyle, input: List<UpdateLine>, prepared: String) =
            if (style == PromptStyle.Standard) {
                userPrompt(prepared)
            } else {
                input.map { it to it.newCount() }
                    .sortedByDescending { it.second ?: 0 }
                    .take(MAX_UPDATE_LINES)
                    .joinToString("\n") { (line, count) -> line.sentence(count) }
            }
    }

    /** Turns a description like "that isekai where the guy is a slime" into favorites search keywords. */
    data object SearchKeywords : AiFeature<String>(
        system = "You turn a reader's description of a manga, anime or novel into search keywords. Return 3 to " +
                "6 short keywords or title words likely to appear in its title or description, one per line, " +
                "lowercase. No numbering, no explanations.",
    ) {
        override val toggle = AiToggle.DescribeSearch
        override fun prepare(input: String) = input.trim().take(MAX_DESCRIBE_CHARS)
        override fun userPrompt(prepared: String) = "Description: $prepared"
        // Small models often ignore "one per line": accept commas or semicolons, and drop preambles
        // ("Here are the keywords:") and anything without a searchable word.
        override fun finish(raw: String) = raw.lines()
            .filterNot { it.trim().endsWith(':') }
            .map { it.replace(keywordsLabel, "") }
            .flatMap { it.split(',', ';') }
            .map { it.replace(listMarker, "").trim('"', '\'', '“', '”', '`', ' ').lowercase() }
            .filter { searchableWord.containsMatchIn(it) }
            .distinct()
            .take(MAX_KEYWORDS)
            .joinToString("\n")
    }

    /** Suggests up to 3 moods for a favorite from the built-in moods plus the user's own. */
    data object MoodTags : AiFeature<MoodInput>(
        system = "You tag a manga, anime or novel with moods. Pick 1 to 3 moods from the given list that " +
                "best fit it, one per line, written exactly as in the list. No other words.",
    ) {
        override val toggle = AiToggle.MoodTags
        override fun prepare(input: MoodInput) =
            "Title: ${input.title}\nDescription: ${input.description.take(MAX_MOOD_DESCRIPTION_CHARS)}\n" +
                    "Moods to choose from: ${input.choices.joinToString(", ")}"

        override fun systemFor(style: PromptStyle) = moodSystem(style, system)
        override fun userPromptFor(style: PromptStyle, input: MoodInput, prepared: String) = moodPrompt(style, prepared)

        override fun finish(raw: String, input: MoodInput) = pickMoods(finish(raw), input.choices)

        // Splits and tidies; the two-argument finish keeps only names from the list
        override fun finish(raw: String) = raw.lines()
            .flatMap { it.split(',', ';') }
            .map { it.replace(listMarker, "").trim('"', '\'', '“', '”', '`', ' ').lowercase() }
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString("\n")
    }

    /** Suggests up to 3 moods for a custom list from the built-in moods plus the user's own. */
    data object ListMoods : AiFeature<ListMoodInput>(
        system = "You tag a user's list of manga, anime or novels with moods. Pick 1 to 3 moods from the given " +
                "list that best fit the list, one per line, written exactly as in the list. No other words.",
    ) {
        override val toggle = AiToggle.MoodTags
        override fun prepare(input: ListMoodInput) =
            "List: ${input.name}\nDescription: ${input.description.take(MAX_MOOD_DESCRIPTION_CHARS)}\n" +
                    "Titles: ${input.titles.take(MAX_LIST_MOOD_TITLES).joinToString(", ")}\n" +
                    "Moods to choose from: ${input.choices.joinToString(", ")}"

        override fun systemFor(style: PromptStyle) = moodSystem(style, system)
        override fun userPromptFor(style: PromptStyle, input: ListMoodInput, prepared: String) = moodPrompt(style, prepared)

        override fun finish(raw: String) = MoodTags.finish(raw)
        override fun finish(raw: String, input: ListMoodInput) = pickMoods(finish(raw), input.choices)
    }

    /** The [MoodTags] pick for an untagged title, run so the add-to-list sheet can suggest a list. */
    data object SuggestedListMoods : AiFeature<MoodInput>(system = MoodTags.system) {
        override val toggle = AiToggle.SuggestedLists
        override val automatic = true
        override fun prepare(input: MoodInput) = MoodTags.prepare(input)
        override fun systemFor(style: PromptStyle) = MoodTags.systemFor(style)
        override fun userPromptFor(style: PromptStyle, input: MoodInput, prepared: String) =
            MoodTags.userPromptFor(style, input, prepared)

        override fun finish(raw: String) = MoodTags.finish(raw)
        override fun finish(raw: String, input: MoodInput) = MoodTags.finish(raw, input)
    }

    /** Explains an update-check failure that has no fixed explanation. */
    data object ExplainError : AiFeature<ErrorDetails>(
        system = "You explain why an app couldn't check a manga, anime or novel source for new chapters. " +
                "The reader is not technical. In 2 sentences, say what most likely went wrong and one thing " +
                "they can try. Don't mention code, exceptions or stack traces. Return only the explanation.",
    ) {
        override val toggle = AiToggle.ErrorExplanations
        override fun prepare(input: ErrorDetails) =
            "Source: ${input.sourceName}\nError:\n${input.detail.take(MAX_ERROR_DETAIL_CHARS)}"
    }

    /** Explains an error from the Exceptions screen that has no fixed explanation. */
    data object ExplainException : AiFeature<ErrorDetails>(
        system = "You explain an error from a manga, anime or novel reading app. " +
                "The reader is not technical. In 2 sentences, say what most likely went wrong and one thing " +
                "they can try. Don't mention code, exceptions or stack traces. Return only the explanation.",
    ) {
        override val toggle = AiToggle.ErrorExplanations
        override fun prepare(input: ErrorDetails) =
            "Source: ${input.sourceName}\nError:\n${input.detail.take(MAX_ERROR_DETAIL_CHARS)}"
    }

    /** Summarizes the last day's errors: what they have in common and what to do. */
    data object ExceptionDigest : AiFeature<List<String>>(
        system = "You summarize recent errors from a manga, anime or novel reading app for a non-technical reader. " +
                "In 2 or 3 sentences, say what the errors have in common and what to do. Return only the summary.",
    ) {
        override val toggle = AiToggle.ErrorExplanations
        override fun prepare(input: List<String>) = input.take(MAX_DIGEST_LINES).joinToString("\n") { "- $it" }
    }
}

/** A favorite to tag: its title, description and the moods the AI may pick from. */
data class MoodInput(val title: String, val description: String, val choices: List<String>)

/** A custom list to tag: its name, description, some of its titles and the moods the AI may pick from. */
data class ListMoodInput(val name: String, val description: String, val titles: List<String>, val choices: List<String>)

/** One update notification: the title it is about, its text and what the source calls its units. */
data class UpdateLine(val title: String, val text: String, val unit: UpdateUnit)

/** A failed update check: the source's display name and the error detail (message and top stack lines). */
data class ErrorDetails(val sourceName: String, val detail: String)

private const val MAX_ERROR_DETAIL_CHARS = 1_500
private const val MAX_DIGEST_LINES = 20
private const val MAX_UPDATE_LINES = 25
private const val MAX_DESCRIBE_CHARS = 300
private const val MAX_KEYWORDS = 6
private const val MAX_LIST_MOOD_TITLES = 10
private const val MAX_SUGGESTED_MOODS = 3
private const val MAX_MOOD_DESCRIPTION_CHARS = 1_500
private val andWord = Regex("""(?:^|\s)and\s""")
private val listMarker = Regex("""^\s*(?:[-•*]|\d+[.)])\s*""")
private val keywordsLabel = Regex("""^\s*keywords?\s*:\s*""", RegexOption.IGNORE_CASE)
// Letters, digits and combining marks, the same runs FTS5 keeps (see ftsMatch)
private val searchableWord = Regex("""[\p{L}\p{N}\p{M}]""")

private fun moodSystem(style: PromptStyle, standard: String) = if (style == PromptStyle.Standard) {
    standard
} else {
    "You pick moods for a story. Choose the 3 moods that fit best, using only words from the list. " +
            "Reply with exactly 3 lines and nothing else."
}

private fun moodPrompt(style: PromptStyle, prepared: String) =
    if (style == PromptStyle.Standard) prepared else "$prepared\nThe 3 best moods:"

private fun pickMoods(tidied: String, choices: List<String>): String {
    fun find(name: String) = choices.firstOrNull { it.equals(name, ignoreCase = true) }
    return tidied.lines()
        // The whole text first: the user's own mood may contain an "and" or end with a full stop
        .flatMap { pick -> find(pick)?.let(::listOf) ?: pick.split(andWord).mapNotNull { find(it.trim('.', '"', '”', ' ')) } }
        .distinct()
        .take(MAX_SUGGESTED_MOODS)
        .joinToString("\n")
}

/**
 * How many are new, read only from the update checker's "Title · 2 new chapters: range" text. Other texts
 * can end in a chapter name, whose number is not a count.
 */
private fun UpdateLine.newCount(): Int? = if (text.startsWith(title)) {
    checkerCount.find(text.removePrefix(title))?.groupValues?.get(1)?.toIntOrNull()
} else {
    null
}

private fun plainUpdateSystem(unit: UpdateUnit): String {
    val units = unit.plural()
    return "You tell a reader about new $units. Write 2 short sentences. First say which title got the most " +
            "new $units. Then mention the others by name."
}

private fun UpdateLine.sentence(count: Int?): String {
    if (count == null) return text
    val noun = unit.plural().dropLast(1)
    return "${title.replace(lineBreaks, " ")} got $count new $noun${if (count == 1) "" else "s"}."
}

private val checkerCount = Regex("""^ · (\d+) new (?:chapter|episode)s?: """)
private val sourceSuffix = Regex("""\s*\([^()]*\)$""")
private val lineBreaks = Regex("""[\r\n]+""")

private fun rewriteInstruction(style: RewriteStyle) = when (style) {
    RewriteStyle.Rephrase -> "Rephrase the text using different wording but the same meaning."
    RewriteStyle.Shorten -> "Shorten the text, keeping only the key points."
    RewriteStyle.Elaborate -> "Elaborate on the text, adding detail while keeping the same meaning."
    RewriteStyle.Friendly -> "Rewrite the text in a warm, friendly tone."
    RewriteStyle.Professional -> "Rewrite the text in a polished, professional tone."
    RewriteStyle.Emojify -> "Rewrite the text and add fitting emojis."
}

private fun listTitles(titles: List<String>) = titles.take(AiTextPrompts.MAX_LIST_TITLES).joinToString("\n")

private fun listPrompt(prepared: String) = "Titles in the list:\n$prepared"

/** Stable name for analytics; class names are renamed by R8 in release builds. */
val AiFeature<*>.telemetryName: String
    get() = when (this) {
        AiFeature.Recap -> "recap"
        AiFeature.Tldr -> "tldr"
        AiFeature.Proofread -> "proofread"
        is AiFeature.Rewrite -> "rewrite"
        AiFeature.ListNames -> "list_names"
        AiFeature.ListDescription -> "list_description"
        AiFeature.TrySample -> "try_sample"
        AiFeature.UpdateSummary -> "update_summary"
        AiFeature.SearchKeywords -> "search_keywords"
        AiFeature.MoodTags -> "mood_tags"
        AiFeature.ListMoods -> "list_moods"
        AiFeature.SuggestedListMoods -> "suggested_list_moods"
        AiFeature.ExplainError -> "explain_error"
        AiFeature.ExplainException -> "explain_exception"
        AiFeature.ExceptionDigest -> "exception_digest"
    }
