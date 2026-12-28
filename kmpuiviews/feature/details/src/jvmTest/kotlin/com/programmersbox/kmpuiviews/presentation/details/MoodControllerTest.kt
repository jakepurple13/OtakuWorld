package com.programmersbox.kmpuiviews.presentation.details

import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import com.programmersbox.favoritesdatabase.ItemDatabase
import com.programmersbox.kmpuiviews.domain.moodtags.MoodRepository
import com.programmersbox.kmpuiviews.testing.FakeAiText
import com.programmersbox.kmpuiviews.testing.createTestItemDatabase
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

class MoodControllerTest {
    private lateinit var database: ItemDatabase
    private val favorite = MutableStateFlow(true)

    private fun kotlinx.coroutines.CoroutineScope.controller(ai: FakeAiText = FakeAiText(output = { _, _ -> flowOf("cozy") })) =
        MoodController(MoodRepository(database.itemDao(), ai), ai, this, "u1", favorite)

    private suspend fun <T> StateFlow<T>.await(predicate: (T) -> Boolean): T =
        withContext(Dispatchers.Default) { withTimeout(5_000) { first(predicate) } }

    @BeforeTest
    fun setUp() {
        database = createTestItemDatabase()
    }

    @AfterTest
    fun tearDown() = database.close()

    // runTest cancels backgroundScope without joining it, so a Room query still running on Room's
    // own thread would hit tearDown's close() ("statement is closed"). Join the controller's work first.
    private fun moodTest(block: suspend TestScope.(CoroutineScope) -> Unit) = runTest {
        val scope = backgroundScope + Job(backgroundScope.coroutineContext.job)
        try {
            block(scope)
        } finally {
            scope.coroutineContext.job.cancelAndJoin()
        }
    }

    @Test
    fun `suggest chip shows for favorites without moods`() = moodTest { scope ->
        val c = scope.controller()
        c.canSuggest.await { it }
        favorite.value = false
        c.canSuggest.await { !it }
    }

    @Test
    fun `suggesting adds moods and hides the chip`() = moodTest { scope ->
        val c = scope.controller()
        c.canSuggest.await { it }
        c.suggest("Frieren", "An elf mage")
        c.moods.await { it == listOf("cozy") }
        c.canSuggest.await { !it }
    }

    @Test
    fun `suggesting stays on until the moods arrive`() = moodTest { scope ->
        // Real time: the wait for the moods has a timeout, which virtual time would skip straight past
        val c = (scope + Dispatchers.Default).controller()
        c.canSuggest.await { it }
        c.suggest("Frieren", "An elf mage")
        c.suggesting.await { !it }
        assertEquals(listOf("cozy"), c.moods.value)
    }

    @Test
    fun `chip is hidden while suggesting`() = moodTest { scope ->
        val gate = CompletableDeferred<Unit>()
        val c = scope.controller(FakeAiText(output = { _, _ -> flow { gate.await(); emit("cozy") } }))
        c.canSuggest.await { it }
        c.suggest("Frieren", "An elf mage")
        c.suggesting.await { it }
        c.canSuggest.await { !it }
        gate.complete(Unit)
        c.suggesting.await { !it }
    }

    @Test
    fun `a stopped suggestion adds nothing and can start again`() = moodTest { scope ->
        val gate = CompletableDeferred<Unit>()
        val stopped = CompletableDeferred<Unit>()
        val ai = FakeAiText(output = { _, _ ->
            flow {
                try {
                    gate.await()
                } finally {
                    stopped.complete(Unit)
                }
                emit("cozy")
            }
        })
        val c = scope.controller(ai)
        c.stopSuggesting()
        c.canSuggest.await { it }
        c.suggest("Frieren", "An elf mage")
        c.suggesting.await { it }
        withContext(Dispatchers.Default) { withTimeout(5_000) { while (ai.runs.isEmpty()) kotlinx.coroutines.delay(5) } }
        c.stopSuggesting()
        withContext(Dispatchers.Default) { withTimeout(5_000) { stopped.await() } }
        c.canSuggest.await { it }
        assertEquals(emptyList(), c.moods.value)

        gate.complete(Unit)
        c.suggest("Frieren", "An elf mage")
        c.moods.await { it == listOf("cozy") }
    }

    @Test
    fun `removing the last mood brings the chip back`() = moodTest { scope ->
        val c = scope.controller()
        c.toggle("dark")
        c.canSuggest.await { !it }
        c.remove("dark")
        c.canSuggest.await { it }
    }

    @Test
    fun `chip hidden when ai is off but moods still work`() = moodTest { scope ->
        database.itemDao().insertFavorite(com.programmersbox.favoritesdatabase.DbModel("T", "D", "u1", "", "S"))
        val ai = FakeAiText(engine = null)
        val c = scope.controller(ai)
        c.create("comfort read")
        c.moods.await { it == listOf("comfort read") }
        assertEquals(false, c.canSuggest.value)
        c.customMoods.await { it == listOf("comfort read") }
    }

    @Test
    fun `failed suggestion is reported`() = moodTest { scope ->
        val c = scope.controller(FakeAiText(output = { _, _ -> flowOf("nothing usable") }))
        c.canSuggest.await { it }
        val failed = kotlinx.coroutines.CompletableDeferred<Unit>()
        backgroundScope.launch(Dispatchers.Default) { c.suggestFailed.first(); failed.complete(Unit) }
        c.suggest("Frieren", "An elf mage")
        withContext(Dispatchers.Default) { withTimeout(5_000) { failed.await() } }
    }

    @Test
    fun `add sheet state survives in the controller`() = moodTest { scope ->
        val c = scope.controller()
        assertEquals(false, c.sheetOpen.value)
        c.openSheet()
        assertEquals(true, c.sheetOpen.value)
        c.closeSheet()
        assertEquals(false, c.sheetOpen.value)
    }
}
