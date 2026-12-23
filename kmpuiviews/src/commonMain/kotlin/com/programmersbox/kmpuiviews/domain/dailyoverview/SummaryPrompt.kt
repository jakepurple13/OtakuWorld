package com.programmersbox.kmpuiviews.domain.dailyoverview

import com.programmersbox.kmpuiviews.domain.updatecheck.UpdateUnit
import com.programmersbox.kmpuiviews.domain.updatecheck.plural
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

object SummaryPrompt {
    /** Update titles named in the prompt; [PromptFacts.updateCount] keeps the full count. */
    internal const val MAX_UPDATES = 10

    fun system(unit: UpdateUnit): String {
        val noun = unit.plural()
        return "You write a short recap of someone's reading yesterday. " +
                "Write 2-3 sentences in the second person, in plain words. " +
                "Use only numbers that appear in the JSON facts you are given, and never invent or calculate new ones. " +
                "Call each unit \"$noun\". " +
                "Do not mention anything that is not in the facts."
    }

    /** Only what the recap needs: no URLs, image URLs, source ids or timestamps leave the device. */
    fun user(facts: DailyFacts): String = Json.encodeToString(PromptFacts.serializer(), facts.toPrompt())

    /** For small models, which copy facts from sentences more reliably than from JSON. */
    fun plainSystem(unit: UpdateUnit): String = "You write a friendly recap of what someone ${unit.pastVerb()} yesterday. " +
            "Write 2 sentences, starting with \"You\". Use only the facts given."

    /** The facts of [user] as sentences, with the counting already done. */
    fun plainUser(facts: DailyFacts): String {
        val units = facts.unit.plural()
        val verb = facts.unit.pastVerb()
        fun counted(count: Int) = "$count ${if (count == 1) units.dropLast(1) else units}"
        fun oneLine(title: String) = title.replace(lineBreaks, " ")

        return buildList {
            // The count can be 0 while chapters were still read, so 0 is not stated
            if (facts.readCount > 0) add("${verb.replaceFirstChar { it.uppercase() }} ${counted(facts.readCount)} in total.")
            facts.titles.forEach {
                val range = if (it.count == 1 || it.firstChapter == it.lastChapter) {
                    it.lastChapter
                } else {
                    "${it.firstChapter} to ${it.lastChapter}"
                }
                val caughtUp = if (it.caughtUp) "Caught up." else "Not caught up yet."
                add("${oneLine(it.title)}: $verb ${counted(it.count)}, ${oneLine(range)}. $caughtUp")
            }
            if (facts.updates.isNotEmpty()) {
                val named = facts.updates.take(MAX_UPDATES).map { oneLine(it.title) }
                val rest = facts.updates.size - named.size
                val names = when {
                    rest > 0 -> "${named.joinToString(", ")} and $rest more"
                    named.size == 1 -> named.single()
                    else -> "${named.dropLast(1).joinToString(", ")} and ${named.last()}"
                }
                add("New $units are out for $names.")
            }
        }.joinToString("\n")
    }

    private fun UpdateUnit.pastVerb() = when (this) {
        UpdateUnit.Chapters -> "read"
        UpdateUnit.Episodes -> "watched"
    }

    private val lineBreaks = Regex("""[\r\n]+""")

    @Serializable
    private data class PromptTitle(
        val title: String,
        val firstChapter: String,
        val lastChapter: String,
        val count: Int,
        val caughtUp: Boolean,
    )

    @Serializable
    private data class PromptFacts(
        val date: LocalDate,
        val unit: UpdateUnit,
        val readCount: Int,
        val titles: List<PromptTitle>,
        val updates: List<String>,
        val updateCount: Int,
        val failedSourceCount: Int,
    )

    private fun DailyFacts.toPrompt() = PromptFacts(
        date = date,
        unit = unit,
        readCount = readCount,
        titles = titles.map { PromptTitle(it.title, it.firstChapter, it.lastChapter, it.count, it.caughtUp) },
        updates = updates.take(MAX_UPDATES).map { it.title },
        updateCount = updates.size,
        failedSourceCount = failedSources.size,
    )
}
