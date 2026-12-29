package com.programmersbox.novel.shared.settings

import androidx.lifecycle.ViewModelStore
import com.programmersbox.kmpuiviews.testing.clearAndJoin
import com.programmersbox.lnreader.LnPluginSetting
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import java.io.IOException
import javax.swing.SwingUtilities
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class PluginSettingsViewModelTest {
    private val access = FakeSettingsAccess(url, password, adult, sort, genres)
    private val fixture = PluginSettingsFixture(access)
    private val viewModels = ViewModelStore()

    @AfterTest
    fun tearDown() {
        viewModels.clearAndJoin()
    }

    /** On the main thread, like the screen. */
    private fun test(block: suspend () -> Unit) = runBlocking { withContext(Dispatchers.Main) { withTimeout(10.seconds) { block() } } }

    private suspend fun waitFor(condition: () -> Boolean) {
        while (!condition()) delay(5)
    }

    private suspend fun waitUntilSaved() = waitFor { fixture.store.unsaved.value.isEmpty() }

    private fun open(from: PluginSettingsFixture = fixture, serviceName: String = SERVICE) =
        from.viewModel(serviceName).also { viewModels.put("vm${viewModels.keys().size}", it) }

    private fun PluginSettingsViewModel.value(key: String): Any = when (val setting = state.settings.single { it.key == key }) {
        is LnPluginSetting.Text -> setting.value
        is LnPluginSetting.Switch -> setting.value
        is LnPluginSetting.Select -> setting.value
        is LnPluginSetting.CheckboxGroup -> setting.value
    }

    @Test
    fun `each type is saved as its own JSON type and never on the main thread`() = test {
        fixture.load()
        val viewModel = open()
        listOf(
            url.copy(value = "https://new.example") to JsonPrimitive("https://new.example"),
            adult.copy(value = false) to JsonPrimitive(false),
            sort.copy(value = "top") to JsonPrimitive("top"),
            genres.copy(value = listOf("m", "a")) to JsonArray(listOf(JsonPrimitive("m"), JsonPrimitive("a"))),
        ).forEach { (setting, json) ->
            viewModel.change(setting)
            waitUntilSaved()
            assertEquals(setting.key to json, access.saves.last())
        }
        assertEquals(4, access.saves.size)
        assertTrue(SwingUtilities.isEventDispatchThread())
        assertTrue(Thread.currentThread() !in access.saveThreads)
    }

    @Test
    fun `a change shows at once and stays while and after it is saved`() = test {
        fixture.load()
        val gate = CompletableDeferred<Unit>()
        access.onSave = { gate.await() }
        val viewModel = open()
        viewModel.change(adult.copy(value = false))
        assertEquals(false, viewModel.value("adult"))
        waitFor { access.saves.isNotEmpty() }
        assertEquals(false, viewModel.value("adult"))
        gate.complete(Unit)
        waitUntilSaved()
        repeat(10) {
            assertEquals(false, viewModel.value("adult"))
            delay(5)
        }
    }

    @Test
    fun `a failed save brings the saved value back and tells the user without the value`() = test {
        fixture.load()
        access.onSave = { throw IOException("could not write secret-value") }
        val viewModel = open()
        viewModel.change(password.copy(value = "secret-value"))
        waitFor { viewModel.value("pass") == "lantern" }
        waitFor { fixture.notifier.banners.value.isNotEmpty() }
        val banner = fixture.notifier.banners.value.single()
        assertEquals("Couldn't save Password", banner.title)
        assertFalse("secret-value" in "${banner.title} ${banner.subtitle}")
    }

    @Test
    fun `an Error during a save counts as a failed save`() = test {
        fixture.load()
        access.onSave = { throw LinkageError("no class") }
        val viewModel = open()
        viewModel.change(adult.copy(value = false))
        waitUntilSaved()
        waitFor { viewModel.value("adult") == true }
        waitFor { fixture.notifier.banners.value.isNotEmpty() }
        assertEquals("Couldn't save Hide adult novels", fixture.notifier.banners.value.single().title)
        // The setting can be changed again
        access.onSave = {}
        viewModel.change(adult.copy(value = false))
        waitUntilSaved()
        assertEquals(false, viewModel.value("adult"))
    }

    @Test
    fun `a save that fails because the plugin or the setting is gone says nothing`() = test {
        fixture.load()
        listOf(emptyMap(), mapOf(SERVICE to listOf(url))).forEach { left ->
            access.installed = mapOf(SERVICE to listOf(url, adult))
            access.onSave = {
                access.installed = left
                throw IllegalArgumentException("gone")
            }
            fixture.store.change(SERVICE, adult.copy(value = false))
            waitUntilSaved()
            delay(50)
            assertEquals(emptyList(), fixture.notifier.banners.value)
        }
    }

    @Test
    fun `nothing is saved when nothing changed`() = test {
        fixture.load()
        val viewModel = open()
        listOf(url, password, adult, sort, genres).forEach(viewModel::change)
        delay(50)
        assertEquals(emptyList(), access.saves.toList())
    }

    @Test
    fun `quick changes end with the last value`() = test {
        fixture.load()
        // The first save takes longest, so saves that run side by side would end with its value.
        access.onSave = { delay(if (access.saves.size == 1) 200 else 1) }
        val viewModel = open()
        listOf("a", "b", "c").forEach { viewModel.change(url.copy(value = it)) }
        waitUntilSaved()
        assertEquals("c", viewModel.value("url"))
        assertEquals(JsonPrimitive("c"), access.saves.last().second)
    }

    @Test
    fun `changing a value back while it is saved ends with the first value`() = test {
        fixture.load()
        val gate = CompletableDeferred<Unit>()
        access.onSave = { gate.await() }
        val viewModel = open()
        viewModel.change(adult.copy(value = false))
        waitFor { access.saves.isNotEmpty() }
        viewModel.change(adult)
        gate.complete(Unit)
        waitUntilSaved()
        assertEquals(listOf(JsonPrimitive(false), JsonPrimitive(true)), access.saves.map { it.second })
        assertEquals(adult, access.settings(SERVICE)?.single { it.key == "adult" })
    }

    @Test
    fun `a failed save does not undo a newer one`() = test {
        fixture.load()
        val gate = CompletableDeferred<Unit>()
        access.onSave = {
            if (it == JsonPrimitive("a")) {
                gate.await()
                throw IOException("full")
            }
        }
        val viewModel = open()
        viewModel.change(url.copy(value = "a"))
        waitFor { access.saves.isNotEmpty() }
        viewModel.change(url.copy(value = "b"))
        gate.complete(Unit)
        waitUntilSaved()
        waitFor { viewModel.value("url") == "b" }
        assertEquals(emptyList(), fixture.notifier.banners.value)
    }

    @Test
    fun `a save goes on after the screen closes and a new screen shows its value`() = test {
        fixture.load()
        val gate = CompletableDeferred<Unit>()
        access.onSave = { gate.await() }
        open().change(url.copy(value = "https://new.example"))
        viewModels.clear()
        assertEquals("https://new.example", open().value("url"))
        gate.complete(Unit)
        waitUntilSaved()
        assertEquals(url.copy(value = "https://new.example"), access.settings(SERVICE)?.first())
    }

    @Test
    fun `an uninstall while the screen is open leaves no settings`() = test {
        fixture.load()
        val viewModel = open()
        assertEquals("Lantern Library", viewModel.state.title)
        access.installed = emptyMap()
        fixture.load(name = null)
        waitFor { viewModel.state.settings.isEmpty() }
        assertEquals(PluginSettingsState("Lantern Library", emptyList(), loading = false), viewModel.state)
        viewModel.change(url.copy(value = "late"))
        delay(50)
        assertEquals(emptyList(), access.saves.toList())
        assertEquals(emptyList(), fixture.notifier.banners.value)
    }

    @Test
    fun `an update while the screen is open shows its settings`() = test {
        fixture.load()
        val viewModel = open()
        access.installed = mapOf(SERVICE to listOf(adult, url.copy(label = "Address")))
        fixture.load(name = "Lantern 2")
        waitFor { viewModel.state.title == "Lantern 2" }
        assertEquals(listOf(adult, url.copy(label = "Address")), viewModel.state.settings)
    }

    @Test
    fun `a restored tab waits for the sources`() = test {
        val restored = PluginSettingsFixture(FakeSettingsAccess(url).also { it.installed = emptyMap() })
        val viewModel = open(restored)
        assertEquals(PluginSettingsState("", emptyList(), loading = true), viewModel.state)
        restored.access!!.installed = mapOf(SERVICE to listOf(url))
        restored.load()
        waitFor { !viewModel.state.loading }
        assertEquals(PluginSettingsState("Lantern Library", listOf(url), loading = false), viewModel.state)
    }

    @Test
    fun `without plugins there are no settings`() = test {
        val none = PluginSettingsFixture(access = null)
        none.load()
        val viewModel = open(none)
        assertEquals(emptyList(), viewModel.state.settings)
        assertFalse(viewModel.state.loading)
        viewModel.change(url)
    }
}
