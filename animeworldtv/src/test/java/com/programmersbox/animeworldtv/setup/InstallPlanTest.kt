package com.programmersbox.animeworldtv.setup

import com.programmersbox.anime.shared.link.LinkExtension
import com.programmersbox.animeworldtv.extensions.remote
import com.programmersbox.animeworldtv.extensions.remoteItem
import com.programmersbox.kmpmodels.KmpRemoteSources
import com.programmersbox.kmpuiviews.presentation.settings.extensions.CatalogUi
import com.programmersbox.kmpuiviews.utils.DownloadAndInstallStatus
import com.programmersbox.kmpuiviews.utils.InstallErrorReason
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [34])
class InstallPlanTest {

    private fun wanted(vararg names: String) = names.map { LinkExtension("package.$it", it) }
    private fun loaded(vararg remotes: KmpRemoteSources) = CatalogUi.Loaded(remotes.map { remoteItem(it.name, remote = it) })
    private fun plugin(name: String) = remote(name, link = "https://repo.example/$name.cs3?v=1")

    /** Installs what the test says, when it says so. */
    private inner class FakeInstaller(vararg catalogs: Pair<String, CatalogUi>) : ExtensionInstaller {
        override val catalogs = MutableStateFlow(catalogs.toMap())
        var installed = emptySet<String>()

        /** Each install, in order. A test answers it by sending how it goes on. */
        val started = Channel<Pair<String, Channel<DownloadAndInstallStatus>>>(Channel.UNLIMITED)
        val cancelled = CopyOnWriteArrayList<String>()
        val allowed = MutableStateFlow(true)
        val front = MutableStateFlow(true)

        override suspend fun refresh() = Unit
        override suspend fun installed() = installed
        override fun canInstallApks() = allowed.value

        /** What waiting for [front] does. It can also take long, or give up. */
        var waitForFront: suspend () -> Boolean = { front.first { it } }
        override suspend fun awaitFront() = waitForFront()
        override fun install(remote: KmpRemoteSources): Flow<DownloadAndInstallStatus> = flow {
            val answers = Channel<DownloadAndInstallStatus>(Channel.UNLIMITED)
            started.send(remote.name to answers)
            var isOver = false
            try {
                for (status in answers) {
                    isOver = status == DownloadAndInstallStatus.Installed || status == DownloadAndInstallStatus.Cancelled ||
                        status is DownloadAndInstallStatus.Error
                    emit(status)
                    if (isOver) return@flow
                }
            } finally {
                if (!isOver) cancelled += remote.name
            }
        }

        suspend fun next(name: String): Channel<DownloadAndInstallStatus> {
            val (started, answers) = started.receive()
            assertEquals(name, started)
            return answers
        }
    }

    private fun test(block: suspend CoroutineScope.() -> Unit) = runBlocking(Dispatchers.Default) { withTimeout(60.seconds, block) }

    private fun setup(installer: ExtensionInstaller, waiting: Duration = 30.seconds, repoTime: Duration = 30.seconds) =
        ExtensionSetup(installer, repoTime = repoTime, waiting = waiting, askAgain = 1.milliseconds)

    private fun ExtensionSetup.states() = rows.value.associate { it.name to it.status }
    private suspend fun ExtensionSetup.until(name: String, status: InstallStatus) = rows.first { rows -> rows.any { it.name == name && it.status == status } }

    private val prompt = DownloadAndInstallStatus.PendingUserAction
    private val installed = DownloadAndInstallStatus.Installed
    private val refused = DownloadAndInstallStatus.Cancelled

    // region The plan

    @Test
    fun sorts_the_extensions() {
        val plan = installPlan(
            wanted("here", "plugin", "apk", "nowhere", "broken"),
            listOf(
                loaded(remote("here"), remote("apk"), remote("another"), remote("broken", link = "")),
                CatalogUi.Loading,
                loaded(plugin("plugin")),
                CatalogUi.Error("HTTP 500"),
            ),
            installed = setOf("package.here", "package.other"),
        )
        assertEquals(wanted("here"), plan.installed)
        assertEquals(listOf("plugin"), plan.automatic.map { it.name })
        assertEquals(listOf("apk"), plan.confirm.map { it.name })
        assertEquals(wanted("nowhere", "broken"), plan.missing)
    }

    // The one that is higher up on the Extensions page
    @Test
    fun two_repos_with_the_same_extension() {
        val first = remote("apk", version = "1", link = "https://one.example/apk.apk")
        val second = remote("apk", version = "2", link = "https://two.example/apk.apk")
        val plan = installPlan(wanted("apk"), listOf(loaded(first), loaded(second)), emptySet())
        assertEquals(listOf(first), plan.confirm)
    }

    // endregion

    @Test
    fun waits_for_the_repos() = test {
        val installer = FakeInstaller("Aniyomi" to CatalogUi.Loading, "CloudStream" to CatalogUi.Loading)
        val setup = setup(installer)
        val running = launch { setup.setUp(wanted("apk", "plugin")) }
        setup.rows.first { it.size == 2 }
        installer.catalogs.value = mapOf("Aniyomi" to loaded(remote("apk")), "CloudStream" to CatalogUi.Loading)
        assertTrue(installer.started.tryReceive().isFailure)
        assertEquals(mapOf("apk" to InstallStatus.Waiting, "plugin" to InstallStatus.Waiting), setup.states())

        installer.catalogs.value = mapOf("Aniyomi" to loaded(remote("apk")), "CloudStream" to CatalogUi.Error("HTTP 500"))
        installer.next("apk").send(installed)
        running.join()
        assertEquals(mapOf("apk" to InstallStatus.Installed, "plugin" to InstallStatus.Missing), setup.states())
        assertEquals("Couldn't load CloudStream", setup.rows.value.last().detail)
    }

    @Test
    fun a_repo_that_never_answers() = test {
        val installer = FakeInstaller("Aniyomi" to loaded(remote("here")), "CloudStream" to CatalogUi.Loading)
        installer.installed = setOf("package.here")
        val setup = setup(installer, repoTime = 50.milliseconds)
        setup.setUp(wanted("here", "plugin"))
        assertEquals(mapOf("here" to InstallStatus.Installed, "plugin" to InstallStatus.Missing), setup.states())
        assertEquals("Couldn't load CloudStream", setup.rows.value.last().detail)
    }

    @Test
    fun one_prompt_at_a_time() = test {
        val installer = FakeInstaller("Aniyomi" to loaded(remote("a"), remote("b"), remote("c")), "CloudStream" to loaded(plugin("p")))
        val setup = setup(installer)
        val before = CompletableDeferred<Unit>()
        val running = launch { setup.setUp(wanted("a", "p", "b", "c"), beforePrompts = { before.await() }) }
        // Those that ask nobody come first
        installer.next("p").send(installed)
        setup.until("p", InstallStatus.Installed)
        assertTrue(installer.started.tryReceive().isFailure)
        before.complete(Unit)

        val a = installer.next("a")
        a.send(DownloadAndInstallStatus.Downloading(.5f))
        a.send(prompt)
        setup.until("a", InstallStatus.Confirm)
        assertTrue(installer.started.tryReceive().isFailure)
        assertEquals(InstallStatus.Waiting, setup.states()["b"])
        a.send(installed)

        val b = installer.next("b")
        b.send(prompt)
        assertTrue(installer.started.tryReceive().isFailure)
        b.send(refused)

        installer.next("c").send(DownloadAndInstallStatus.Error(InstallErrorReason.STORAGE, "full"))
        running.join()
        assertEquals(
            mapOf("a" to InstallStatus.Installed, "p" to InstallStatus.Installed, "b" to InstallStatus.Skipped, "c" to InstallStatus.Failed),
            setup.states(),
        )
    }

    // A catalog can be of another time than this app
    @Test
    fun an_error_ends_one_install_and_not_the_setup() = test {
        val installer = FakeInstaller("Aniyomi" to loaded(remote("a"), remote("b")))
        val setup = setup(installer)
        launch {
            installer.next("a").close(NoSuchMethodError("extension of another time"))
            installer.next("b").send(installed)
        }
        setup.setUp(wanted("a", "b"))
        assertEquals(mapOf("a" to InstallStatus.Failed, "b" to InstallStatus.Installed), setup.states())
    }

    // Android's prompt is another app. It has nothing to show itself over while the TV shows something else.
    @Test
    fun goes_on_after_a_prompt() = test {
        val installer = FakeInstaller("Aniyomi" to loaded(remote("a"), remote("b")))
        val setup = setup(installer)
        val running = launch { setup.setUp(wanted("a", "b")) }
        val a = installer.next("a")
        a.send(prompt)
        setup.until("a", InstallStatus.Confirm)
        val before = setup.rows.value
        installer.front.value = false
        a.send(installed)
        setup.until("a", InstallStatus.Installed)
        assertTrue(installer.started.tryReceive().isFailure)
        assertEquals(before.map { it.packageName }, setup.rows.value.map { it.packageName })
        installer.front.value = true
        installer.next("b").send(installed)
        running.join()
        assertEquals(listOf(InstallStatus.Installed, InstallStatus.Installed), setup.rows.value.map { it.status })
    }

    @Test
    fun refused_is_not_failed() = test {
        val installer = FakeInstaller("Aniyomi" to loaded(remote("a")))
        val setup = setup(installer)
        launch { installer.next("a").send(refused) }
        setup.setUp(wanted("a"))
        val row = setup.rows.value.single()
        assertEquals(InstallStatus.Skipped to "Skipped", row.status to row.detail)
        assertTrue(row.canTryAgain)

        setup.tryAgain("package.a")
        // Pressed twice
        setup.tryAgain("package.a")
        installer.next("a").send(installed)
        setup.until("a", InstallStatus.Installed)
        assertTrue(installer.started.tryReceive().isFailure)
        assertFalse(setup.rows.value.single().canTryAgain)
        setup.tryAgain("package.a")
        setup.tryAgain("unknown")
        assertEquals(mapOf("a" to InstallStatus.Installed), setup.states())
    }

    // The user can install it on the Extensions page too, or Android can say so late
    @Test
    fun trying_again_looks_first_whether_it_is_installed() = test {
        val installer = FakeInstaller("Aniyomi" to loaded(remote("a")))
        val setup = setup(installer)
        launch { installer.next("a").send(refused) }
        setup.setUp(wanted("a"))
        installer.installed = setOf("package.a")
        setup.tryAgain("package.a")
        withTimeout(10.seconds) { setup.until("a", InstallStatus.Installed) }
        assertTrue(installer.started.tryReceive().isFailure)
    }

    @Test
    fun nobody_answers() = test {
        val installer = FakeInstaller("Aniyomi" to loaded(remote("a"), remote("b")))
        val setup = setup(installer, waiting = 300.milliseconds)
        launch { installer.next("a").send(prompt) }
        setup.setUp(wanted("a", "b"))
        assertEquals(mapOf("a" to InstallStatus.Skipped, "b" to InstallStatus.Skipped), setup.states())
        // Its prompt doesn't come back later, and there is no second one
        assertEquals(listOf("a"), installer.cancelled.toList())
        assertTrue(installer.started.tryReceive().isFailure)
        assertTrue(setup.rows.value.all { it.canTryAgain })
    }

    // The time is for answering Android, and nobody is asked during a video
    @Test
    fun a_video_that_is_longer_than_the_user_has_to_answer() = test {
        val installer = FakeInstaller("Aniyomi" to loaded(remote("a"), remote("b")))
        installer.waitForFront = {
            delay(1_500)
            true
        }
        val setup = setup(installer, waiting = 1.seconds)
        launch {
            installer.next("a").send(installed)
            installer.next("b").send(installed)
        }
        setup.setUp(wanted("a", "b"))
        assertEquals(mapOf("a" to InstallStatus.Installed, "b" to InstallStatus.Installed), setup.states())
    }

    // Android's settings can still cover the app when installs are allowed. Leaving them takes as long as it takes.
    @Test
    fun allowed_long_before_the_settings_are_closed() = test {
        val installer = FakeInstaller("Aniyomi" to loaded(remote("a")))
        installer.allowed.value = false
        val setup = setup(installer, waiting = 1.seconds)
        val running = launch { setup.setUp(wanted("a")) }
        setup.needsPermission.first { it }
        val isClosed = CompletableDeferred<Unit>()
        installer.waitForFront = {
            isClosed.await()
            delay(1_500)
            true
        }
        installer.allowed.value = true
        assertTrue(installer.started.tryReceive().isFailure)
        isClosed.complete(Unit)
        installer.next("a").send(installed)
        running.join()
        assertEquals(mapOf("a" to InstallStatus.Installed), setup.states())
    }

    @Test
    fun nobody_comes_back_to_the_app() = test {
        val installer = FakeInstaller("Aniyomi" to loaded(remote("a"), remote("b")))
        installer.waitForFront = { false }
        val setup = setup(installer)
        setup.setUp(wanted("a", "b"))
        assertEquals(mapOf("a" to InstallStatus.Skipped, "b" to InstallStatus.Skipped), setup.states())
        assertTrue(installer.started.tryReceive().isFailure)
        assertTrue(setup.rows.value.all { it.canTryAgain })
    }

    @Test
    fun the_user_skips_the_rest() = test {
        val installer = FakeInstaller("Aniyomi" to loaded(remote("a"), remote("b")))
        val setup = setup(installer)
        val running = launch { setup.setUp(wanted("a", "b")) }
        installer.next("a").send(prompt)
        setup.until("a", InstallStatus.Confirm)
        setup.skip()
        running.join()
        assertEquals(mapOf("a" to InstallStatus.Skipped, "b" to InstallStatus.Skipped), setup.states())
        assertEquals(listOf("a"), installer.cancelled.toList())
    }

    @Test
    fun skipped_while_the_repos_load() = test {
        val installer = FakeInstaller("Aniyomi" to CatalogUi.Loading)
        val setup = setup(installer)
        val running = launch { setup.setUp(wanted("a")) }
        installer.catalogs.subscriptionCount.first { it > 0 }
        setup.skip()
        withTimeout(10.seconds) { running.join() }
        assertEquals(mapOf("a" to InstallStatus.Skipped), setup.states())

        installer.catalogs.value = mapOf("Aniyomi" to loaded(remote("a")))
        setup.tryAgain("package.a")
        installer.next("a").send(installed)
        setup.until("a", InstallStatus.Installed)
    }

    @Test
    fun skipped_while_a_plugin_is_installed() = test {
        val installer = FakeInstaller("Aniyomi" to loaded(remote("a")), "CloudStream" to loaded(plugin("p")))
        val setup = setup(installer)
        val running = launch { setup.setUp(wanted("p", "a")) }
        installer.next("p")
        setup.skip()
        withTimeout(10.seconds) { running.join() }
        assertEquals(mapOf("p" to InstallStatus.Skipped, "a" to InstallStatus.Skipped), setup.states())
        assertTrue(installer.started.tryReceive().isFailure)
    }

    @Test
    fun trying_again_after_the_repos_could_not_be_read() = test {
        val installer = FakeInstaller("Aniyomi" to loaded(remote("a")))
        var isBroken = true
        val setup = setup(object : ExtensionInstaller by installer {
            override suspend fun refresh() = if (isBroken) throw IOException("broken") else Unit
        })
        assertTrue(runCatching { setup.setUp(wanted("a", "nowhere")) }.isFailure)
        assertEquals(mapOf("a" to InstallStatus.Skipped, "nowhere" to InstallStatus.Skipped), setup.states())

        // Still broken
        setup.tryAgain("package.a")
        setup.until("a", InstallStatus.Skipped)
        isBroken = false
        setup.tryAgain("package.a")
        installer.next("a").send(installed)
        setup.until("a", InstallStatus.Installed)
        assertEquals(InstallStatus.Missing, setup.states()["nowhere"])
    }

    @Test
    fun installs_have_to_be_allowed_first() = test {
        val installer = FakeInstaller("Aniyomi" to loaded(remote("a")), "CloudStream" to loaded(plugin("p")))
        installer.allowed.value = false
        val setup = setup(installer)
        val running = launch { setup.setUp(wanted("a", "p")) }
        installer.next("p").send(installed)
        setup.needsPermission.first { it }
        assertEquals(InstallStatus.Confirm, setup.states()["a"])
        assertTrue(installer.started.tryReceive().isFailure)
        installer.allowed.value = true
        installer.next("a").send(installed)
        running.join()
        assertFalse(setup.needsPermission.value)
        assertEquals(mapOf("a" to InstallStatus.Installed, "p" to InstallStatus.Installed), setup.states())
    }

    @Test
    fun one_that_goes_wrong_does_not_stop_the_others() = test {
        val installer = FakeInstaller("Aniyomi" to loaded(remote("a"), remote("b")))
        val setup = setup(object : ExtensionInstaller by installer {
            override fun install(remote: KmpRemoteSources) = if (remote.name == "a") flow { error("no") } else installer.install(remote)
        })
        launch { installer.next("b").send(installed) }
        setup.setUp(wanted("a", "b"))
        assertEquals(mapOf("a" to InstallStatus.Failed, "b" to InstallStatus.Installed), setup.states())
    }

    @Test
    fun a_new_setup_starts_over() = test {
        val installer = FakeInstaller("Aniyomi" to loaded(remote("a"), remote("b")))
        val setup = setup(installer)
        launch { installer.next("a").send(refused) }
        setup.setUp(wanted("a"))
        setup.tryAgain("package.a")
        installer.next("a").send(prompt)
        setup.until("a", InstallStatus.Confirm)
        setup.forget()
        assertEquals(emptyList<ExtensionInstall>(), setup.rows.value)
        launch { installer.next("b").send(installed) }
        setup.setUp(wanted("b"))
        assertEquals(mapOf("b" to InstallStatus.Installed), setup.states())
        assertEquals(listOf("a"), installer.cancelled.toList())
    }
}
