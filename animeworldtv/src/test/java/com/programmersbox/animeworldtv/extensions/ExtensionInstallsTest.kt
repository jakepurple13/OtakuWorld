package com.programmersbox.animeworldtv.extensions

import android.app.Application
import com.programmersbox.animeworldtv.setup.ExtensionInstaller
import com.programmersbox.kmpmodels.KmpRemoteSources
import com.programmersbox.kmpuiviews.presentation.settings.extensions.CatalogUi
import com.programmersbox.kmpuiviews.utils.DownloadAndInstallStatus
import com.programmersbox.kmpuiviews.utils.InstallErrorReason
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class ExtensionInstallsTest {

    /** What was started, and the way to answer it. */
    private val started = Channel<Pair<String, Channel<DownloadAndInstallStatus>>>(Channel.UNLIMITED)
    private var front = CompletableDeferred(true)
    private val isWaitingForFront = CompletableDeferred<Unit>()

    private val installer = object : ExtensionInstaller {
        override suspend fun refresh() = error("Would ask every repo again")
        override val catalogs = flowOf(emptyMap<String, CatalogUi>())
        override suspend fun installed() = emptySet<String>()
        override fun canInstallApks() = true
        override suspend fun awaitFront(): Boolean {
            isWaitingForFront.complete(Unit)
            return front.await()
        }
        override fun install(remote: KmpRemoteSources): Flow<DownloadAndInstallStatus> = flow {
            if (remote.name == "old") throw NoSuchMethodError("extension of another time")
            if (remote.name == "broken") throw IOException("https://user:secret@repo.example")
            emit(DownloadAndInstallStatus.Installing)
            val answers = Channel<DownloadAndInstallStatus>()
            started.send(remote.name to answers)
            if (remote.name == "silent") awaitCancellation()
            emit(answers.receive())
        }
    }

    private fun installs(waiting: Duration = 30.seconds) = ExtensionInstalls(installer, waiting)
    private fun plugin(name: String) = remote(name, link = "https://repo.example/$name.cs3")
    private suspend fun next() = withTimeout(10.seconds) { started.receive() }
    private suspend fun ExtensionInstalls.await(name: String, status: DownloadAndInstallStatus?) =
        withTimeout(10.seconds) { states.first { it[remote(name).downloadLink] == status } }

    @Test
    fun android_asks_about_one_after_the_other_and_a_no_stays() = runBlocking {
        val installs = installs()
        installs.start(listOf(remote("a"), remote("b"), remote("c")))
        val (a, answerA) = next()
        assertEquals("a", a)
        installs.await("a", DownloadAndInstallStatus.Installing)
        installs.await("b", WaitingToInstall)
        assertNull(started.tryReceive().getOrNull())

        answerA.send(DownloadAndInstallStatus.Cancelled)
        val (b, answerB) = next()
        assertEquals("b", b)
        val failed = DownloadAndInstallStatus.Error(InstallErrorReason.STORAGE, "No space")
        answerB.send(failed)
        val (c, answerC) = next()
        assertEquals("c", c)
        answerC.send(DownloadAndInstallStatus.Installed)
        installs.await("c", null)

        assertEquals(
            mapOf(remote("a").downloadLink to DownloadAndInstallStatus.Cancelled, remote("b").downloadLink to failed),
            installs.states.value,
        )
    }

    @Test
    fun what_is_under_way_does_not_start_twice_but_a_refused_one_can() = runBlocking {
        val installs = installs()
        installs.start(listOf(remote("a"), remote("b")))
        installs.start(listOf(remote("a"), remote("b")))
        next().second.send(DownloadAndInstallStatus.Cancelled)
        next().second.send(DownloadAndInstallStatus.Installed)
        installs.await("b", null)
        assertNull(started.tryReceive().getOrNull())

        installs.start(listOf(remote("a")))
        assertEquals("a", next().first)
    }

    @Test
    fun a_plugin_does_not_wait_for_an_answer_to_android() = runBlocking {
        val installs = installs()
        installs.start(listOf(remote("a"), plugin("p")))
        assertEquals(setOf("a", "p"), setOf(next().first, next().first))
    }

    @Test
    fun it_waits_until_android_may_ask() = runBlocking {
        front = CompletableDeferred()
        val installs = installs()
        installs.start(listOf(remote("a")))
        withTimeout(10.seconds) { isWaitingForFront.await() }
        assertNull(started.tryReceive().getOrNull())
        assertEquals(WaitingToInstall, installs.states.value[remote("a").downloadLink])
        front.complete(true)
        assertEquals("a", next().first)
    }

    @Test
    fun if_nobody_answers_the_rest_is_not_asked() = runBlocking {
        val installs = installs(waiting = 50.milliseconds)
        installs.start(listOf(remote("silent"), remote("b")))
        assertEquals("silent", next().first)
        installs.await("b", DownloadAndInstallStatus.Cancelled)
        installs.await("silent", DownloadAndInstallStatus.Cancelled)
        assertNull(started.tryReceive().getOrNull())
    }

    // A catalog can be of another time than this app
    @Test
    fun an_error_ends_one_install_and_not_the_app() = runBlocking {
        val installs = installs()
        installs.start(listOf(remote("old"), remote("b")))
        assertEquals("b", next().first)
        installs.await("old", DownloadAndInstallStatus.Error(InstallErrorReason.GENERIC, "Couldn't be installed"))
        Unit
    }

    // Its message can have a link with a password
    @Test
    fun an_exception_ends_one_install_and_is_not_shown() = runBlocking {
        val installs = installs()
        installs.start(listOf(remote("broken"), remote("b")))
        assertEquals("b", next().first)
        installs.await("broken", DownloadAndInstallStatus.Error(InstallErrorReason.GENERIC, "Couldn't be installed"))
        Unit
    }
}
