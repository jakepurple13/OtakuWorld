package com.programmersbox.anime.shared.downloads

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.os.Environment
import android.system.ErrnoException
import android.system.OsConstants
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import androidx.work.workDataOf
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.runner.RunWith
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowEnvironment
import java.io.File
import java.io.IOException
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class StorageAccessTest {

    private val root = createTempDirectory("drives").toFile()
    private val own = File(root, "own/files").apply { mkdirs() }
    private val usb = File(root, "usb/files").apply { mkdirs() }
    private val server = MockWebServer()

    /** A device with a second drive, and a slot where there is none. */
    private val context: Context = object : ContextWrapper(RuntimeEnvironment.getApplication()) {
        override fun getExternalFilesDirs(type: String?): Array<File?> = arrayOf(own, null, usb)
        override fun getApplicationContext() = this
    }

    @BeforeTest
    fun setUp() {
        startKoin { }
        WorkManagerTestInitHelper.initializeTestWorkManager(RuntimeEnvironment.getApplication())
        listOf(own, usb).forEach { ShadowEnvironment.setExternalStorageState(it, Environment.MEDIA_MOUNTED) }
        server.start()
    }

    @AfterTest
    fun tearDown() {
        stopKoin()
        server.close()
        root.deleteRecursively()
    }

    private fun needsAccess(folder: String) = needsStorageAccess(context, folder)

    @Test
    fun folders_of_the_app_need_no_access() {
        listOf(own, usb, context.filesDir).forEach {
            assertFalse(needsAccess(it.path), it.path)
            assertFalse(needsAccess("${it.path}/"), it.path)
            assertFalse(needsAccess(File(it, "Episodes/more").path), it.path)
        }
    }

    // Otherwise the queue would ask for a permission instead of the drive
    @Test
    fun a_drive_that_is_gone_is_still_the_apps() {
        val name = context.packageName
        assertFalse(needsAccess("/storage/ABCD-1234/Android/data/$name/files/Episodes/"))
        assertTrue(needsAccess("/storage/ABCD-1234/Android/data/$name.other/files/Episodes"))
        assertTrue(needsAccess("/storage/ABCD-1234/Android/data/$name/files/../../../../Movies"))
    }

    @Test
    fun other_folders_need_access() {
        listOf(
            "/storage/emulated/0/Movies",
            "${own.path}2",
            "${context.filesDir.path}-old/Episodes",
            "${own.path}/../../Movies",
        ).forEach { assertTrue(needsAccess(it), it) }
    }

    private fun request(folder: String) = EpisodeDownloadRequest(
        url = server.url("/1.mp4").toString(),
        headers = emptyMap(),
        mimeType = null,
        qualityHint = null,
        subtitles = emptyList(),
        title = "Lantern Road - Part 1",
        folder = folder,
    )

    private fun download(folder: String): ListenableWorker.Result = runBlocking {
        val request = request(folder)
        val file = writeRequestFile(episodeDownloadsDir(context), request.folder + request.title, request)
        TestListenableWorkerBuilder<EpisodeDownloadWorker>(context)
            .setInputData(workDataOf("episodeDownloadRequestFile" to file.path))
            .build()
            .doWork()
    }

    /** Fails with [reason], also in the queue, where it can be tried again. */
    private fun assertFails(reason: String, folder: String) {
        val result = assertIs<ListenableWorker.Result.Failure>(download(folder))
        assertEquals(reason, result.outputData.getString("error"))
        assertEquals(listOf(reason), listFailures(episodeDownloadsDir(context)).map { it.error })
    }

    @Test
    fun an_own_folder_works_without_the_permission() {
        server.enqueue(MockResponse(body = "video"))
        val folder = File(usb, "Episodes")

        assertIs<ListenableWorker.Result.Success>(download(folder.path))

        assertEquals("video", File(folder, "Lantern Road - Part 1.mp4").readText())
    }

    // Android asks a list of volumes that Robolectric leaves empty
    @Implements(Environment::class)
    class AllFilesAccess : ShadowEnvironment() {
        companion object {
            var isAllowed = false

            @JvmStatic
            @Implementation
            fun isExternalStorageManager() = isAllowed
        }
    }

    @Test
    @Config(shadows = [AllFilesAccess::class])
    fun a_public_folder_needs_all_files_access() {
        val folder = File(root, "Movies")
        assertFails("All files access is needed to save downloads", folder.path)

        AllFilesAccess.isAllowed = true
        server.enqueue(MockResponse(body = "video"))
        assertIs<ListenableWorker.Result.Success>(download(folder.path))
    }

    @Test
    @Config(sdk = [28])
    fun a_public_folder_needs_the_storage_permission() =
        assertFails("Storage permission is needed to save downloads", File(root, "Movies").path)

    private fun pullOut() {
        ShadowEnvironment.setExternalStorageState(usb, Environment.MEDIA_REMOVED)
        usb.parentFile!!.deleteRecursively()
    }

    @Test
    fun a_missing_drive_is_the_reason() {
        pullOut()

        assertFails("The USB drive isn't connected", File(usb, "Episodes").path)

        assertEquals(0, server.requestCount)
        assertFalse(usb.exists())
        assertEquals(emptyList(), own.walk().filter { it.isFile }.toList())
    }

    @Test
    fun a_drive_that_goes_while_it_downloads_is_the_reason() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = MockResponse(body = "video").also { pullOut() }
        }

        assertFails("The USB drive isn't connected", File(usb, "Episodes").path)

        assertEquals(1, server.requestCount)
        assertEquals(emptyList(), own.walk().filter { it.isFile }.toList())
    }

    @Test
    fun a_full_drive_is_the_reason() {
        val full = IOException("write failed", ErrnoException("write", OsConstants.ENOSPC))
        assertEquals("Not enough space", ownFolderProblem(context, usb.path, full))
        assertNull(ownFolderProblem(context, usb.path, IOException("HTTP 503")))
        // As before for the phone's folder
        assertNull(ownFolderProblem(context, File(root, "Movies").path, full))
    }
}
