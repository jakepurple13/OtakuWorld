package com.programmersbox.animeworldtv.about

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import com.mikepenz.aboutlibraries.entity.Library
import com.mikepenz.aboutlibraries.entity.License
import com.programmersbox.animeworldtv.ai.NoAiText
import com.programmersbox.animeworldtv.data.DataPage
import com.programmersbox.animeworldtv.library.TestWork
import com.programmersbox.animeworldtv.link.readQrCode
import com.programmersbox.animeworldtv.player.TestPreferences
import com.programmersbox.animeworldtv.pressBack
import com.programmersbox.animeworldtv.runUntil
import com.programmersbox.animeworldtv.settings.sections.AboutSection
import com.programmersbox.animeworldtv.ui.fitsInQr
import com.programmersbox.datastore.otakuDataStore
import com.programmersbox.favoritesdatabase.ExceptionDao
import com.programmersbox.favoritesdatabase.ExceptionItem
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.BuildKonfig
import com.programmersbox.kmpuiviews.domain.exceptions.parseException
import com.programmersbox.kmpuiviews.presentation.settings.exceptions.ExceptionViewModel
import com.programmersbox.kmpuiviews.presentation.settings.workerinfo.WorkerInfoViewModel
import com.programmersbox.kmpuiviews.releasenotes.ReleaseNotesBuildInfo
import com.programmersbox.kmpuiviews.repository.BackgroundWorkHandler
import com.programmersbox.kmpuiviews.repository.WorkRun
import com.programmersbox.kmpuiviews.repository.WorkRunResult
import com.programmersbox.kmpuiviews.workers.ReleaseNotesWorker
import com.programmersbox.kmpuiviews.workers.RestoreWorker
import com.programmersbox.kmpuiviews.workers.UpdateFlowWorker
import com.programmersbox.kmpuiviews.workers.WorkerInfoModel
import com.programmersbox.kmpuiviews.workers.WorkerState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.datetime.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.lang.reflect.Proxy

private val Trace = """
    java.lang.IllegalStateException: token=abc123 for https://project.example
    at evil.example(token.leak)
    	at com.programmersbox.animeworldtv.home.HomeViewModel.load(HomeViewModel.kt:42)
    	at eu.kanade.tachiyomi.animeextension.en.somesite.SomeSite.parse(SomeSite.kt:7)
    	at java.lang.Thread.run(Thread.java:1012)
    Caused by: java.io.IOException: password hunter2
    	at com.programmersbox.kmpuiviews.repository.Loader${'$'}load${'$'}1.invokeSuspend(Loader.kt:9)
    	... 3 more
""".trimIndent()

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [34], qualifiers = "w960dp-h540dp-land-television-notouch")
class DiagnosticsScreensTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val page by lazy { DataPage(compose) }

    @Before
    fun newPreferences() {
        otakuDataStore = TestPreferences()
    }

    // region Errors

    private class TestErrors(vararg messages: String) : ExceptionDao {
        val stored = MutableStateFlow(messages.mapIndexed { i, text -> ExceptionItem(time = 1_000L - i, message = text, id = i + 1L) })
        override fun getAllExceptions(): Flow<List<ExceptionItem>> = stored
        override fun getExceptionCount(): Flow<Int> = stored.map { it.size }
        override suspend fun insertException(model: ExceptionItem) = stored.update { it + model }
        override suspend fun deleteException(model: ExceptionItem) = stored.update { it - model }
        override suspend fun deleteAll() { stored.value = emptyList() }
    }

    private fun showErrors(errors: TestErrors) {
        val koin = koinApplication {
            modules(module {
                single<ExceptionDao> { errors }
                single { ReleaseNotesBuildInfo("AnimeWorldTV", "34.0.0", isPrerelease = false) }
            })
        }
        val viewModel = compose.runOnUiThread { ExceptionViewModel(errors, SourceRepository(), NoAiText, { null }) }
        page.show { KoinIsolatedContext(koin) { ErrorsScreen(viewModel) } }
    }

    @Test
    fun an_error_with_its_details_goes_to_the_phone() {
        showErrors(TestErrors(Trace))
        page.waitForFocus("IllegalStateException")
        page.ok()
        page.waitForFocus("Send to phone")
        page.waitFor("HomeViewModel.load(HomeViewModel.kt:42)")
        page.ok()
        page.waitForFocus("Done")
        assertEquals(
            """
            AnimeWorldTV 34.0.0 (${BuildKonfig.COMMIT_SHA.take(7)})
            IllegalStateException, caused by IOException
            at com.programmersbox.animeworldtv.home.HomeViewModel.load(HomeViewModel.kt:42)
            at com.programmersbox.kmpuiviews.repository.Loader${'$'}load${'$'}1.invokeSuspend(Loader.kt:9)
            """.trimIndent(),
            compose.readQrCode(),
        )
        page.ok()
        page.waitForFocus("Send to phone")
        compose.pressBack()
        page.waitForFocus("IllegalStateException")
    }

    @Test
    fun a_message_never_leaves_the_tv() {
        fun phone(text: String) = errorForPhone(parseException(text), "34.0.0").text
        assertEquals("AnimeWorldTV 34.0.0\nError", phone("secret text without a type"))
        assertEquals("AnimeWorldTV 34.0.0\nError", phone("https://project.example/?token=abc"))
        // A release has short names
        assertEquals("AnimeWorldTV 34.0.0\nb\nat a.b.c(SourceFile:12)", phone("a.b: secret\n\tat a.b.c(SourceFile:12)"))
        val deep = "a.B: x\n" + List(400) { "\tat com.programmersbox.some.where.ClassNumber$it.function(File.kt:$it)" }.joinToString("\n")
        assertTrue(fitsInQr(phone(deep)))
        assertTrue(phone(deep).lines().size <= 8)
    }

    @Test
    fun deleting_asks_first() {
        val errors = TestErrors("a.First: 1", "a.Second: 2", "a.Third: 3")
        showErrors(errors)
        page.waitForFocus("First")
        page.goTo("Second")
        page.ok()
        page.waitForFocus("Send to phone")
        page.goTo("Delete")
        page.ok()
        page.waitForFocus("Cancel")
        page.ok()
        page.waitForFocus("Delete")
        assertEquals(3, errors.stored.value.size)
        page.ok()
        page.waitForFocus("Cancel")
        page.goTo("Delete")
        page.ok()
        compose.runUntil { errors.stored.value.size == 2 }
        page.waitForFocus("Third")

        page.goTo("Delete all errors")
        page.ok()
        page.waitForFocus("Cancel")
        page.goTo("Delete")
        page.ok()
        page.waitFor("No errors")
        page.waitForFocus("Go back")
        assertEquals(0, errors.stored.value.size)
    }

    // endregion

    // region Tasks

    private fun work(
        worker: Class<*>, state: WorkerState, title: String = "phone words", canRun: Boolean = true, history: List<WorkRun> = emptyList(),
    ) = WorkerInfoModel(
        id = worker.simpleName, progress = emptyMap(), status = "", nextScheduleTimeMillis = LocalDateTime(2026, 1, 1, 0, 0),
        tags = emptySet(), isPeriodic = true, workerName = worker.name, title = title, state = state, canRunNow = canRun, history = history,
    )

    private val runs = mutableListOf<String>()

    private fun showTasks(work: Flow<List<WorkerInfoModel>>) {
        val handler = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(BackgroundWorkHandler::class.java)) { _, method, args ->
            when (method.name) {
                "workerInfoFlow" -> work
                "runNow" -> runs.add(args[0] as String)
                else -> error(method.name)
            }
        } as BackgroundWorkHandler
        val viewModel = compose.runOnUiThread { WorkerInfoViewModel(handler, TestWork()) }
        page.show { TasksScreen(viewModel) }
    }

    @Test
    fun background_tasks() {
        val key = UpdateFlowWorker::class.java.name
        val failed = WorkRun(key, "1", 1, System.currentTimeMillis() - 5 * 60_000, WorkRunResult.Failed, "secret message")
        val work = MutableStateFlow(
            listOf(
                work(UpdateFlowWorker::class.java, WorkerState.Scheduled, history = listOf(failed)),
                // Only the phone has a page for it
                work(RestoreWorker::class.java, WorkerState.Succeeded),
                work(ReleaseNotesWorker::class.java, WorkerState.Running),
            )
        )
        showTasks(work)
        page.waitForFocus("Release notes")
        page.waitFor("Release notes", "Running now")
        page.waitFor("New episodes", "Last run failed, 5")
        assertFalse(page.isShown("phone words"))
        assertFalse(page.isShown("secret"))

        page.ok()
        // It runs already
        page.waitForFocus("Close")
        assertFalse(page.isShown("Run now"))
        page.ok()
        page.goTo("New episodes")
        page.ok()
        page.waitForFocus("Run now")
        page.ok()
        assertEquals(listOf(key), runs)
        page.waitForFocus("New episodes")
    }

    // endregion

    // region About

    private fun showAbout() {
        val koin = koinApplication { modules(module { single { testUpdates() } }) }
        page.show { KoinIsolatedContext(koin) { AboutSection.Content(Modifier) } }
    }

    @Test
    fun licenses_and_version() {
        shadowVersion("34.0.0-noFirebase")
        showAbout()
        page.waitForFocus("App update")
        page.goTo("Version 34.0.0-noFirebase")
        page.waitFor("Build 340", "commit ${BuildKonfig.COMMIT_SHA.take(7)}")
        page.goTo("Licenses", Key.DirectionUp)
        page.ok()
        assertEquals(LicensesKey, page.navigation.backStack.last())
    }

    private fun shadowVersion(name: String) {
        val info = compose.activity.packageManager.getPackageInfo(compose.activity.packageName, 0)
        info.versionName = name
        info.longVersionCode = 340
        shadowOf(compose.activity.packageManager).installPackage(info)
    }

    @Test
    fun links_are_codes_for_the_phone() {
        showAbout()
        page.waitForFocus("App update")
        listOf(
            "Help" to "https://jakepurple13.github.io/OtakuWorld/",
            "GitHub" to "https://github.com/jakepurple13/OtakuWorld",
            "Discord" to "https://discord.gg/MhhHMWqryg",
        ).forEach { (name, url) ->
            page.goTo(name)
            page.ok()
            page.waitForFocus("Done")
            assertEquals(url, compose.readQrCode())
            page.ok()
            page.waitForFocus(name)
        }
    }

    @Test
    fun a_license_and_where_it_is_from() {
        val apache = License("Apache License 2.0", "https://apache.example", licenseContent = "The whole text", hash = "apache")
        page.show {
            LicensesContent(
                listOf(
                    library("Alpha", website = "https://alpha.example", apache),
                    library("Beta", website = null),
                )
            )
        }
        page.waitForFocus("Alpha")
        page.waitFor("Alpha", "Apache License 2.0")
        page.ok()
        page.waitForFocus("Website")
        page.waitFor("The whole text")
        page.ok()
        page.waitForFocus("Done")
        assertEquals("https://alpha.example", compose.readQrCode())
        compose.pressBack()
        page.waitForFocus("Website")
        compose.pressBack()
        page.waitForFocus("Alpha")
        page.goTo("Beta")
        page.ok()
        page.waitForFocus("No license given")
    }

    // The plugin of the build writes it
    @Test
    fun the_app_has_its_list_of_libraries() {
        val resources = compose.activity.resources
        val id = resources.getIdentifier("aboutlibraries", "raw", "com.programmersbox.animeworldtv")
            .takeIf { it != 0 } ?: resources.getIdentifier("aboutlibraries", "raw", compose.activity.packageName)
        val text = resources.openRawResource(id).bufferedReader().readText()
        assertTrue(text.contains("androidx.tv"))
    }

    private fun library(name: String, website: String?, vararg licenses: License) = Library(
        uniqueId = name, artifactVersion = "1.0", name = name, description = null, website = website,
        developers = emptyList(), organization = null, scm = null, licenses = licenses.toSet(), funding = emptySet(), tag = null,
    )

    // endregion
}
