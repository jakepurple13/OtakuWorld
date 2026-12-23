package com.programmersbox.kmpuiviews.domain.aitext

import com.programmersbox.kmpuiviews.domain.dailyoverview.DailyFacts
import com.programmersbox.kmpuiviews.domain.dailyoverview.PromptStyle
import com.programmersbox.kmpuiviews.domain.dailyoverview.SummaryPrompt
import com.programmersbox.kmpuiviews.domain.dailyoverview.TitleRead
import com.programmersbox.kmpuiviews.domain.dailyoverview.UpdateItem
import com.programmersbox.kmpuiviews.domain.updatecheck.UpdateUnit
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

/** The prompts Gemini Nano and Ollama get, held as literals so rewording for small models can't change them. */
class StandardPromptsTest {
    private fun <I> prompts(feature: AiFeature<I>, input: I) =
        feature.systemFor(PromptStyle.Standard) to feature.userPromptFor(PromptStyle.Standard, input, feature.prepare(input))

    private val moodSystem = "You tag a manga, anime or novel with moods. Pick 1 to 3 moods from the given list that " +
            "best fit it, one per line, written exactly as in the list. No other words."
    private val moodInput = MoodInput("Re: Zero 2", "A boy \"returns\".\nAgain.", listOf("dark", "tense"))
    private val moodUser = "Title: Re: Zero 2\nDescription: A boy \"returns\".\nAgain.\nMoods to choose from: dark, tense"

    @Test
    fun `mood prompts did not change`() {
        assertEquals(moodSystem to moodUser, prompts(AiFeature.MoodTags, moodInput))
        assertEquals(moodSystem to moodUser, prompts(AiFeature.SuggestedListMoods, moodInput))
        assertEquals(
            ("You tag a user's list of manga, anime or novels with moods. Pick 1 to 3 moods from the given " +
                    "list that best fit the list, one per line, written exactly as in the list. No other words.") to
                    "List: Sports\nDescription: Ball games\nTitles: Blue Lock, Haikyu!!\nMoods to choose from: dark, tense",
            prompts(AiFeature.ListMoods, ListMoodInput("Sports", "Ball games", listOf("Blue Lock", "Haikyu!!"), listOf("dark", "tense"))),
        )
    }

    @Test
    fun `list name prompt did not change`() {
        assertEquals(
            ("You name a user's custom list of titles. Suggest 3 names, one per line, max 4 words each. " +
                    "No numbering, no preamble.") to "Titles in the list:\nBlue Lock\nRe: Zero",
            prompts(AiFeature.ListNames, listOf("Blue Lock", "Re: Zero")),
        )
    }

    @Test
    fun `update summary prompt did not change`() {
        val lines = listOf(
            UpdateLine("Blue Lock", "Blue Lock · 4 new chapters: Ch 1 – Ch 4", UpdateUnit.Chapters),
            UpdateLine("Re: Zero", "Re: Zero · 1 new chapter: Ch 9", UpdateUnit.Chapters),
        )
        assertEquals(
            ("You summarize new chapter and episode updates for a reader. In 2 short sentences, say which " +
                    "titles got the most new chapters or episodes, and anything notable in their names. Use only what's " +
                    "given; don't invent plot. Plain prose, no lists, no preamble.") to
                    "New updates:\nBlue Lock · 4 new chapters: Ch 1 – Ch 4\nRe: Zero · 1 new chapter: Ch 9",
            prompts(AiFeature.UpdateSummary, lines),
        )
    }

    @Test
    fun `daily overview prompt did not change`() {
        val facts = DailyFacts(
            date = LocalDate(2026, 11, 10),
            unit = UpdateUnit.Chapters,
            readCount = 3,
            titles = listOf(TitleRead("Re: Zero", "u", "i", "s", "Ch 1", "Ch 3", 3, false, lastReadAt = 1)),
            readsByHour = List(24) { 0 },
            updates = listOf(UpdateItem("Frieren", "u", "i", "s", "Ch 9")),
            failedSources = listOf("src"),
        )
        assertEquals(
            "You write a short recap of someone's reading yesterday. Write 2-3 sentences in the second person, " +
                    "in plain words. Use only numbers that appear in the JSON facts you are given, and never invent or " +
                    "calculate new ones. Call each unit \"chapters\". Do not mention anything that is not in the facts.",
            SummaryPrompt.system(facts.unit),
        )
        assertEquals(
            """{"date":"2026-11-10","unit":"Chapters","readCount":3,"titles":[{"title":"Re: Zero","firstChapter":"Ch 1",""" +
                    """"lastChapter":"Ch 3","count":3,"caughtUp":false}],"updates":["Frieren"],"updateCount":1,"failedSourceCount":1}""",
            SummaryPrompt.user(facts),
        )
    }
}
