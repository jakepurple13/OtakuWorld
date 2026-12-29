package com.programmersbox.animeworldtv.setup

import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.CoroutineWorker
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.WorkManagerTestInitHelper
import androidx.work.testing.WorkManagerTestInitHelper.ExecutorsMode
import androidx.work.workDataOf
import com.programmersbox.kmpuiviews.domain.AppUpdateStatusStore
import com.programmersbox.kmpuiviews.presentation.settings.extensions.pendingAfter
import com.programmersbox.kmpuiviews.repository.DownloadAndInstallState
import com.programmersbox.kmpuiviews.repository.InstallStatusRepository
import com.programmersbox.kmpuiviews.utils.DownloadAndInstallStatus
import com.programmersbox.kmpuiviews.utils.DownloadAndInstaller
import com.programmersbox.kmpuiviews.utils.NotificationLogo
import com.programmersbox.kmpuiviews.utils.PackageInstallEngine
import com.programmersbox.kmpuiviews.workers.DownloadAndInstallWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val A = "https://repo.example/a.apk"
private const val B = "https://repo.example/b.apk"

/** What the Extensions screens are told about queued and finished installs, with the real WorkManager. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class DownloadListTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    // WorkManager can still be busy at the end of a test. Rejecting that would throw in the test that comes next
    private val executor = ThreadPoolExecutor(4, 4, 0, TimeUnit.SECONDS, LinkedBlockingQueue(), ThreadPoolExecutor.DiscardPolicy())
    private var createWorker: (Context, WorkerParameters) -> CoroutineWorker = { context, parameters -> Reports(context, parameters, null) }

    /** Reports [progress] and is done, or never ends if that is null. */
    private class Reports(context: Context, parameters: WorkerParameters, private val progress: String?) :
        CoroutineWorker(context, parameters) {
        override suspend fun doWork(): Result {
            setProgress(workDataOf("url" to inputData.getString("url"), "progress" to (progress ?: "downloading")))
            if (progress == null) awaitCancellation()
            return Result.success()
        }
    }

    @Before
    fun setUp() {
        val configuration = Configuration.Builder().setExecutor(executor).setTaskExecutor(executor)
            .setWorkerFactory(object : WorkerFactory() {
                override fun createWorker(context: Context, name: String, parameters: WorkerParameters) = createWorker(context, parameters)
            }).build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, configuration, ExecutorsMode.PRESERVE_EXECUTORS)
    }

    @After
    fun tearDown() {
        executor.shutdown()
    }

    /** Workers start on the main thread, which stands still here unless it is told to go on. */
    private fun test(block: suspend CoroutineScope.() -> Unit) = runBlocking {
        val test = async(Dispatchers.Default, block = block)
        while (!test.isCompleted) {
            shadowOf(Looper.getMainLooper()).idle()
            delay(10.milliseconds)
        }
        test.await()
    }

    private val work get() = WorkManager.getInstance(context)

    private fun install(url: String) = DownloadAndInstallWorker.downloadAndInstall(context, url)

    private fun allowInternet(id: String) = WorkManagerTestInitHelper.getTestDriver(context)!!.setAllConstraintsMet(UUID.fromString(id))

    private suspend fun listWhen(matches: (List<DownloadAndInstallState>) -> Boolean) =
        withTimeout(20.seconds) { DownloadAndInstallWorker.listToDownloads(context).first(matches) }

    private suspend fun works(size: Int, matches: (List<WorkInfo>) -> Boolean = { true }) =
        withTimeout(20.seconds) { work.getWorkInfosForUniqueWorkFlow("downloadAndInstall").first { it.size == size && matches(it) } }

    @Test
    fun a_queued_install_has_its_link() = test {
        install(A)
        works(1)
        val queued = listWhen { it.isNotEmpty() }.single()
        assertEquals(A to DownloadAndInstallStatus.Downloading(0f), queued.url to queued.status)
    }

    @Test
    fun an_install_without_permission_is_not_pending_once_it_ended() = test {
        createWorker = { context, parameters -> Reports(context, parameters, "permissionRequired") }
        install(A)
        allowInternet(works(1).single().id.toString())
        works(1) { it.single().state.isFinished }
        assertEquals(emptySet<String>(), pendingAfter(setOf(A), listWhen { it.isNotEmpty() }))
    }

    @Test
    fun cancelled_installs_are_not_pending() = test {
        install(A)
        val first = works(1).single().id
        install(B)
        works(2)
        allowInternet(first.toString())
        works(2) { list -> list.any { it.state == WorkInfo.State.RUNNING } }
        // Android's WorkManager cancels what waits behind it too
        work.cancelWorkById(first)
        works(2) { list -> list.all { it.state == WorkInfo.State.CANCELLED } }
        assertEquals(emptySet<String>(), pendingAfter(setOf(A, B), listWhen { it.isNotEmpty() }))
    }

    @Test
    fun a_new_try_counts_more_than_the_one_that_ended() = test {
        createWorker = { context, parameters -> Reports(context, parameters, "permissionRequired") }
        repeat(5) { tries ->
            install(A)
            val new = works(tries + 1) { list -> list.any { !it.state.isFinished } }.single { !it.state.isFinished }.id
            assertEquals(setOf(A), pendingAfter(setOf(A), listWhen { it.size == tries + 1 }))
            allowInternet(new.toString())
            works(tries + 1) { list -> list.all { it.state.isFinished } }
        }
    }

    @Test
    fun an_install_that_fails_does_not_take_the_next_with_it() = test {
        val installer = DownloadAndInstaller(context, PackageInstallEngine(context), InstallStatusRepository())
        createWorker = { context, parameters ->
            DownloadAndInstallWorker(context, parameters, NotificationLogo(0), installer, AppUpdateStatusStore())
        }
        // Nothing listens there
        install("http://127.0.0.1:1/broken.apk")
        val first = works(1).single().id
        install(B)
        works(2)
        allowInternet(first.toString())
        val next = works(2) { list -> list.single { it.id == first }.state.isFinished }.single { it.id != first }
        assertEquals(WorkInfo.State.ENQUEUED, next.state)
    }
}
