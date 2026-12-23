package com.programmersbox.kmpuiviews.domain.dailyoverview

import com.programmersbox.kmpuiviews.domain.updatecheck.UpdateUnit
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SummaryPromptTest {
    private fun facts(updates: Int = 0) = DailyFacts(
        date = LocalDate(2026, 11, 10),
        unit = UpdateUnit.Chapters,
        readCount = 3,
        titles = listOf(
            TitleRead("A", "https://site/a", "https://img/a.png", "src-a", "1", "3", 3, false, lastReadAt = 1_700_000_000_000),
        ),
        readsByHour = List(24) { if (it == 9) 3 else 0 },
        updates = List(updates) { UpdateItem("U$it", "https://site/u$it", "https://img/u$it", "src-b", "Ch $it") },
        failedSources = listOf("src-c", "src-d"),
    )

    private fun prompt(f: DailyFacts) = Json.parseToJsonElement(SummaryPrompt.user(f)).jsonObject

    @Test
    fun `user prompt carries only the compact facts`() {
        val json = prompt(facts(updates = 2))
        assertEquals(
            setOf("date", "unit", "readCount", "titles", "updates", "updateCount", "failedSourceCount"),
            json.keys,
        )
        assertEquals("2026-11-10", json["date"]!!.jsonPrimitive.content)
        assertEquals(3, json["readCount"]!!.jsonPrimitive.int)
        assertEquals(2, json["failedSourceCount"]!!.jsonPrimitive.int)
        val title = json["titles"]!!.jsonArray.single().jsonObject
        assertEquals(setOf("title", "firstChapter", "lastChapter", "count", "caughtUp"), title.keys)
        assertEquals(listOf("U0", "U1"), json["updates"]!!.jsonArray.map { it.jsonPrimitive.content })
    }

    @Test
    fun `user prompt has no urls, source ids or timestamps`() {
        val text = SummaryPrompt.user(facts(updates = 3))
        listOf("http", "src-", "1700000000000", "readsByHour").forEach {
            assertFalse(it in text, "prompt leaks $it: $text")
        }
    }

    @Test
    fun `updates are capped at ten titles with the total kept`() {
        val json = prompt(facts(updates = 25))
        assertEquals(10, json["updates"]!!.jsonArray.size)
        assertEquals(25, json["updateCount"]!!.jsonPrimitive.int)
    }

    @Test
    fun `system prompt names the unit`() {
        assertTrue("chapters" in SummaryPrompt.system(UpdateUnit.Chapters))
        assertTrue("episodes" in SummaryPrompt.system(UpdateUnit.Episodes))
    }

    private fun read(title: String, first: String, last: String, count: Int, caughtUp: Boolean) =
        TitleRead(title, "u", "i", "s", first, last, count, caughtUp)

    private fun update(title: String) = UpdateItem(title, "u", "i", "s", "Ch 1")

    private val sampleFacts = facts().copy(
        readCount = 9,
        titles = listOf(
            read("Blue Lock", "Chapter 320", "Chapter 326", 7, false),
            read("Frieren", "Chapter 147", "Chapter 148", 2, true),
        ),
        updates = listOf(update("One Piece"), update("Dandadan")),
    )

    @Test
    fun `plain prompt states the facts in sentences`() {
        assertEquals(
            "You write a friendly recap of what someone read yesterday. Write 2 sentences, starting with \"You\". " +
                    "Use only the facts given.",
            SummaryPrompt.plainSystem(UpdateUnit.Chapters),
        )
        assertEquals(
            "Read 9 chapters in total.\nBlue Lock: read 7 chapters, Chapter 320 to Chapter 326. Not caught up yet.\n" +
                    "Frieren: read 2 chapters, Chapter 147 to Chapter 148. Caught up.\nNew chapters are out for One Piece and Dandadan.",
            SummaryPrompt.plainUser(sampleFacts),
        )
    }

    @Test
    fun `one chapter is singular and has no range`() {
        val facts = facts().copy(readCount = 1, titles = listOf(read("Frieren", "Chapter 147", "Chapter 147", 1, true)))
        assertEquals("Read 1 chapter in total.\nFrieren: read 1 chapter, Chapter 147. Caught up.", SummaryPrompt.plainUser(facts))
    }

    @Test
    fun `plain prompt uses episodes and leaves out an unknown total`() {
        val facts = facts().copy(
            unit = UpdateUnit.Episodes,
            readCount = 0,
            titles = emptyList(),
            updates = listOf(update("Re: Zero 2")),
        )
        assertEquals("New episodes are out for Re: Zero 2.", SummaryPrompt.plainUser(facts))
    }

    @Test
    fun `plain prompt says watched for anime`() {
        assertEquals(
            "You write a friendly recap of what someone watched yesterday. Write 2 sentences, starting with \"You\". " +
                    "Use only the facts given.",
            SummaryPrompt.plainSystem(UpdateUnit.Episodes),
        )
        assertEquals(
            "Watched 9 episodes in total.\nBlue Lock: watched 7 episodes, Episode 1 to Episode 7. Caught up.\n" +
                    "Frieren: watched 1 episode, Episode 2. Not caught up yet.",
            SummaryPrompt.plainUser(
                facts().copy(
                    unit = UpdateUnit.Episodes,
                    readCount = 9,
                    titles = listOf(
                        read("Blue Lock", "Episode 1", "Episode 7", 7, true),
                        read("Frieren", "Episode 2", "Episode 2", 1, false),
                    ),
                ),
            ),
        )
    }

    @Test
    fun `plain prompt names at most ten updates and counts the rest`() {
        val facts = facts(updates = 13).copy(readCount = 0, titles = emptyList())
        assertEquals(
            "New chapters are out for U0, U1, U2, U3, U4, U5, U6, U7, U8, U9 and 3 more.",
            SummaryPrompt.plainUser(facts),
        )
    }

    @Test
    fun `a title with a line break stays on its own line`() {
        val facts = facts().copy(readCount = 1, titles = listOf(read("A: \"B\"\n2", "1", "1", 1, false)))
        assertEquals("Read 1 chapter in total.\nA: \"B\" 2: read 1 chapter, 1. Not caught up yet.", SummaryPrompt.plainUser(facts))
    }
}
