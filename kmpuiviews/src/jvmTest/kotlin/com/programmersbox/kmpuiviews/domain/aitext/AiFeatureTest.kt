package com.programmersbox.kmpuiviews.domain.aitext

import com.programmersbox.kmpuiviews.domain.dailyoverview.PromptStyle
import com.programmersbox.kmpuiviews.domain.updatecheck.UpdateUnit
import com.programmersbox.kmpuiviews.domain.moodtags.Moods
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AiFeatureTest {
    private fun update(title: String, text: String, unit: UpdateUnit = UpdateUnit.Chapters) = UpdateLine(title, text, unit)

    private fun <I> prompt(feature: AiFeature<I>, style: PromptStyle, input: I) =
        feature.userPromptFor(style, input, feature.prepare(input))

    private fun lines(vararg lines: UpdateLine) = prompt(AiFeature.UpdateSummary, PromptStyle.Small, lines.toList())

    @Test
    fun `each rewrite style has its own prompt`() {
        val prompts = RewriteStyle.entries.map { AiFeature.Rewrite(it).system }
        assertEquals(RewriteStyle.entries.size, prompts.toSet().size)
        assertTrue(prompts.all { it.isNotBlank() })
    }

    @Test
    fun `tldr prepares head and wraps prompt`() {
        val prepared = AiFeature.Tldr.prepare("a ".repeat(3_000))
        assertTrue(prepared.length <= AiTextPrompts.NANO_TEXT_LIMIT)
        assertTrue(AiFeature.Tldr.userPrompt(prepared).startsWith("Description:\n"))
    }

    @Test
    fun `recap prepares tail and wraps prompt`() {
        val prepared = AiFeature.Recap.prepare("b ".repeat(3_000))
        assertTrue(prepared.length <= AiTextPrompts.RECAP_TAIL_CHARS)
        assertTrue(AiFeature.Recap.userPrompt(prepared).startsWith("Chapter ending:\n"))
    }

    @Test
    fun `list names caps titles and parses on finish`() {
        assertEquals(AiTextPrompts.MAX_LIST_TITLES, AiFeature.ListNames.prepare(List(40) { "t$it" }).lines().size)
        assertTrue(AiFeature.ListNames.userPrompt("x").startsWith("Titles in the list:\n"))
        assertEquals("A\nB", AiFeature.ListNames.finish("1. A\n2. a\n- B", listOf("t")))
    }

    @Test
    fun `list description keeps raw output`() {
        assertEquals("A nice list.", AiFeature.ListDescription.finish("A nice list."))
        assertTrue(AiFeature.ListDescription.userPrompt("x").startsWith("Titles in the list:\n"))
    }

    @Test
    fun `only proofread and rewrite cap nano length`() {
        assertEquals(AiTextPrompts.NANO_TEXT_LIMIT, AiFeature.Proofread.nanoMaxChars)
        assertEquals(AiTextPrompts.NANO_TEXT_LIMIT, AiFeature.Rewrite(RewriteStyle.Shorten).nanoMaxChars)
        listOf(AiFeature.Recap, AiFeature.Tldr, AiFeature.ListNames, AiFeature.ListDescription)
            .forEach { assertNull(it.nanoMaxChars) }
    }

    @Test
    fun `explain error prepares source and capped detail`() {
        val prepared = AiFeature.ExplainError.prepare(ErrorDetails("MangaDex", "x".repeat(5_000)))
        assertTrue(prepared.startsWith("Source: MangaDex\nError:\n"))
        assertEquals("Source: MangaDex\nError:\n".length + 1_500, prepared.length)
        assertNull(AiFeature.ExplainError.nanoTask)
        assertNull(AiFeature.ExplainError.nanoMaxChars)
    }

    @Test
    fun `nano tasks map to ml kit apis`() {
        assertEquals(NanoTask.Summarize, AiFeature.Tldr.nanoTask)
        assertEquals(NanoTask.Proofread, AiFeature.Proofread.nanoTask)
        assertEquals(NanoTask.Rewrite(RewriteStyle.Emojify), AiFeature.Rewrite(RewriteStyle.Emojify).nanoTask)
        listOf(AiFeature.Recap, AiFeature.ListNames, AiFeature.ListDescription).forEach { assertNull(it.nanoTask) }
    }

    @Test
    fun `update summary prepares at most 25 lines and wraps prompt`() {
        val prepared = AiFeature.UpdateSummary.prepare(List(40) { update("Title $it", "Title $it · 1 new chapter: Ch $it") })
        assertEquals(25, prepared.lines().size)
        assertTrue(AiFeature.UpdateSummary.userPrompt(prepared).startsWith("New updates:\n"))
        assertNull(AiFeature.UpdateSummary.nanoTask)
        assertTrue("episodes" in AiFeature.UpdateSummary.system)
    }

    @Test
    fun `search keywords finish cleans and caps`() {
        assertEquals(
            "slime\nreincarnated\nisekai\nmonster\nnation\ngoblin",
            AiFeature.SearchKeywords.finish("1. Slime\n- \"reincarnated\"\n* Isekai\nslime\n\nmonster\nnation\ngoblin\nextra"),
        )
        assertEquals(300, AiFeature.SearchKeywords.prepare("a".repeat(500)).length)
        assertTrue(AiFeature.SearchKeywords.userPrompt("x").startsWith("Description: "))
    }

    @Test
    fun `search keywords finish handles comma and preamble replies`() {
        assertEquals("slime\nisekai\nreincarnation", AiFeature.SearchKeywords.finish("slime, isekai, reincarnation"))
        assertEquals("slime\nisekai", AiFeature.SearchKeywords.finish("Here are the keywords:\nslime\nisekai"))
        assertEquals("slime\nisekai", AiFeature.SearchKeywords.finish("Keywords: slime; isekai"))
        assertEquals("", AiFeature.SearchKeywords.finish("***\n—\n\"\""))
    }

    @Test
    fun explainExceptionPrepareTrims() {
        val p = AiFeature.ExplainException.prepare(ErrorDetails("Comick", "x".repeat(2000)))
        assertTrue(p.startsWith("Source: Comick\nError:\n"))
        assertEquals(1500, p.substringAfter("Error:\n").length)
    }

    @Test
    fun digestTakesTwenty() {
        val p = AiFeature.ExceptionDigest.prepare(List(30) { "line $it" })
        assertEquals(20, p.lines().size)
        assertEquals("- line 0", p.lines().first())
    }

    @Test
    fun exceptionFeaturesUseErrorToggle() {
        assertEquals(AiToggle.ErrorExplanations, AiFeature.ExplainException.toggle)
        assertEquals(AiToggle.ErrorExplanations, AiFeature.ExceptionDigest.toggle)
    }

    @Test
    fun exceptionTelemetryNames() {
        assertEquals("explain_exception", AiFeature.ExplainException.telemetryName)
        assertEquals("exception_digest", AiFeature.ExceptionDigest.telemetryName)
    }

    @Test
    fun `small models get the reworded mood prompts`() {
        val input = MoodInput("T", "D", listOf("dark", "tense"))
        val list = ListMoodInput("L", "D", listOf("A"), listOf("dark"))
        listOf(PromptStyle.Qwen3, PromptStyle.Small).forEach { style ->
            listOf(AiFeature.MoodTags, AiFeature.SuggestedListMoods, AiFeature.ListMoods).forEach {
                assertEquals(
                    "You pick moods for a story. Choose the 3 moods that fit best, using only words from the list. " +
                            "Reply with exactly 3 lines and nothing else.",
                    it.systemFor(style),
                )
            }
            assertEquals(AiFeature.MoodTags.prepare(input) + "\nThe 3 best moods:", prompt(AiFeature.MoodTags, style, input))
            assertEquals(AiFeature.MoodTags.prepare(input) + "\nThe 3 best moods:", prompt(AiFeature.SuggestedListMoods, style, input))
            assertEquals(AiFeature.ListMoods.prepare(list) + "\nThe 3 best moods:", prompt(AiFeature.ListMoods, style, list))
        }
    }

    @Test
    fun `only the smallest models get the reworded list name prompt`() {
        assertEquals(AiFeature.ListNames.system, AiFeature.ListNames.systemFor(PromptStyle.Qwen3))
        assertEquals(
            "You invent a short name for a reader's collection. Describe the theme. Never use a title from the list. " +
                    "Reply with 3 names, one per line.",
            AiFeature.ListNames.systemFor(PromptStyle.Small),
        )
        assertEquals("Titles in the list:\nA", prompt(AiFeature.ListNames, PromptStyle.Small, listOf("A")))
    }

    @Test
    fun `other features keep their prompts on small models`() {
        listOf(AiFeature.Recap, AiFeature.Tldr, AiFeature.ListDescription, AiFeature.SearchKeywords).forEach {
            assertEquals(it.system, it.systemFor(PromptStyle.Small))
        }
        assertEquals("Description:\nx", AiFeature.Tldr.userPromptFor(PromptStyle.Small, "x", "x"))
    }

    @Test
    fun `update summary states each count, most first`() {
        assertEquals(
            "You tell a reader about new chapters. Write 2 short sentences. First say which title got the most new " +
                    "chapters. Then mention the others by name.",
            AiFeature.UpdateSummary.systemFor(PromptStyle.Qwen3),
        )
        assertEquals(AiFeature.UpdateSummary.systemFor(PromptStyle.Qwen3), AiFeature.UpdateSummary.systemFor(PromptStyle.Small))
        assertEquals(
            "Blue Lock got 4 new chapters.\nFrieren got 1 new chapter.",
            lines(
                update("Frieren", "Frieren · 1 new chapter: Chapter 148"),
                update("Blue Lock", "Blue Lock · 4 new chapters: Chapter 323 – Chapter 326"),
            ),
        )
        assertEquals(
            "Frieren got 2 new episodes.",
            lines(update("Frieren", "Frieren · 2 new episodes: Episode 1 – Episode 2", UpdateUnit.Episodes)),
        )
    }

    @Test
    fun `update summary asks about episodes for anime`() {
        val input = listOf(update("Frieren", "Frieren · 2 new episodes: Episode 1 – Episode 2", UpdateUnit.Episodes))
        assertEquals(
            "You tell a reader about new episodes. Write 2 short sentences. First say which title got the most new " +
                    "episodes. Then mention the others by name.",
            AiFeature.UpdateSummary.systemFor(PromptStyle.Small, input),
        )
        assertEquals(AiFeature.UpdateSummary.system, AiFeature.UpdateSummary.systemFor(PromptStyle.Standard, input))
        assertEquals(
            AiFeature.UpdateSummary.systemFor(PromptStyle.Small),
            AiFeature.UpdateSummary.systemFor(PromptStyle.Small, listOf(update("A", "A · 1 new chapter: 1"))),
        )
    }

    @Test
    fun `numbers and colons in a title are not the count`() {
        assertEquals(
            "Solo Leveling 2 got 3 new chapters.",
            lines(update("Solo Leveling 2", "Solo Leveling 2 · 3 new chapters: Chapter 7 – Chapter 9")),
        )
        assertEquals(
            "86: Eighty-Six got 5 new chapters.",
            lines(update("86: Eighty-Six", "86: Eighty-Six · 5 new chapters: Chapter 1 – Chapter 5")),
        )
        assertEquals(
            "A \"B\" 7 got 2 new chapters.",
            lines(update("A \"B\"\n7", "A \"B\"\n7 · 2 new chapters: Chapter 1 – Chapter 2")),
        )
    }

    @Test
    fun `a chapter name is never read as the count`() {
        assertEquals(
            "C got 3 new chapters.\nB got 1 new chapter.\nFrieren had an update. Chapter 148\nRe: Zero had an update. Ch 4: Title",
            lines(
                update("Frieren", "Frieren had an update. Chapter 148"),
                update("Re: Zero", "Re: Zero had an update. Ch 4: Title"),
                update("B", "B · 1 new chapter: Ch 4: Title"),
                update("C", "C · 3 new chapters: Ch 1 – Ch 3"),
            ),
        )
    }

    @Test
    fun `update summary keeps the 25 titles with the most`() {
        val input = List(30) { update("T$it", "T$it · ${it + 1} new chapters: x") }
        val sent = prompt(AiFeature.UpdateSummary, PromptStyle.Small, input).lines()
        assertEquals(25, sent.size)
        assertEquals("T29 got 30 new chapters.", sent.first())
        assertEquals("T5 got 6 new chapters.", sent.last())
    }

    @Test
    fun `suggested list names that are a title are dropped`() {
        assertEquals("Quiet Journeys", AiFeature.ListNames.finish("frieren\nQuiet Journeys", listOf("Frieren")))
        assertEquals("Cozy", AiFeature.ListNames.finish("\"Oshi no Ko\"\nCozy", listOf("\"Oshi no Ko\"")))
    }

    @Test
    fun `a title sent with its source is still a title`() {
        val titles = listOf("Frieren (MangaDex)", "Dungeon Meshi (Color) (Comick)")
        assertEquals("Cozy", AiFeature.ListNames.finish("frieren\nDungeon Meshi (Color)\nCozy", titles))
    }

    @Test
    fun `fourteen moods are cut to three`() {
        val choices = listOf("dark", "tense", "epic", "Cozy Vibes", "funny", "sad")
        val raw = "nonsense\nDARK\ndark, cozy vibes\n" + List(10) { choices[it % choices.size] }.joinToString("\n")
        assertEquals("dark\nCozy Vibes\ntense", AiFeature.MoodTags.finish(raw, MoodInput("T", "D", choices)))
        assertEquals("dark\nCozy Vibes\ntense", AiFeature.SuggestedListMoods.finish(raw, MoodInput("T", "D", choices)))
        assertEquals("dark\nCozy Vibes\ntense", AiFeature.ListMoods.finish(raw, ListMoodInput("L", "D", listOf("A"), choices)))
    }

    @Test
    fun `moods survive an and or a full stop`() {
        // Answers of Qwen3 and Qwen3 Light on a phone
        mapOf(
            "cozy, heartwarming, bittersweet" to "cozy\nheartwarming\nbittersweet",
            "cozy, lighthearted, and heartwarming" to "cozy\nlighthearted\nheartwarming",
            "heartwarming, cozy, found family." to "heartwarming\ncozy\nfound family",
            "heartwarming, lighthearted, cozy." to "heartwarming\nlighthearted\ncozy",
            "Dark and tense." to "dark\ntense",
            "sandy, and a brand new mood, and epic." to "epic",
            "dark, tense, epic, and funny." to "dark\ntense\nepic",
        ).forEach { (raw, moods) ->
            assertEquals(moods, AiFeature.MoodTags.finish(raw, MoodInput("T", "D", Moods.builtIn)), raw)
            assertEquals(moods, AiFeature.SuggestedListMoods.finish(raw, MoodInput("T", "D", Moods.builtIn)), raw)
            assertEquals(moods, AiFeature.ListMoods.finish(raw, ListMoodInput("L", "D", listOf("A"), Moods.builtIn)), raw)
        }
    }

    @Test
    fun `the user's own mood may contain an and or a full stop`() {
        val choices = listOf("slice and dice", "Zzz...", "dice")
        assertEquals("slice and dice\nZzz...", AiFeature.MoodTags.finish("Slice and dice, zzz...", MoodInput("T", "D", choices)))
    }
}
