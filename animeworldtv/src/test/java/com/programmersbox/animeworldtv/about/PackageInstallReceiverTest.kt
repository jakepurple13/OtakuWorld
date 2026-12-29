package com.programmersbox.animeworldtv.about

import android.app.Application
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import androidx.test.core.app.ApplicationProvider
import com.programmersbox.kmpuiviews.receivers.PackageInstallReceiver
import com.programmersbox.kmpuiviews.repository.InstallStatusRepository
import com.programmersbox.kmpuiviews.utils.DownloadAndInstallStatus
import com.programmersbox.kmpuiviews.utils.DownloadAndInstaller
import com.programmersbox.kmpuiviews.utils.PackageInstallEngine
import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/** What happens when Android has read the file and wants to ask, seconds after the install began. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class PackageInstallReceiverTest {

    private val context: Application = ApplicationProvider.getApplicationContext()
    private val file = File(context.cacheDir, "some.apk")
    private val statuses = InstallStatusRepository()
    private var isFree = true
    private val tvInstaller = TvInstaller(context, PackageInstallEngine(context), statuses) { isFree }

    @Before
    fun aFile() {
        file.writeText("apk")
        shadowOf(context.packageManager).setCanRequestPackageInstalls(true)
        contains(context.packageName)
    }

    @After
    fun stop() = stopKoin()

    private fun contains(name: String) =
        shadowOf(context.packageManager).setPackageArchiveInfo(file.path, PackageInfo().apply { packageName = name })

    private fun start(installer: DownloadAndInstaller) {
        startKoin {
            modules(module {
                single { statuses }
                single { installer }
            })
        }
    }

    private fun session() = context.packageManager.packageInstaller
        .createSession(PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL))

    private fun androidAsks(session: Int) = PackageInstallReceiver().onReceive(
        context,
        Intent()
            .putExtra(PackageInstaller.EXTRA_SESSION_ID, session)
            .putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_PENDING_USER_ACTION)
            .putExtra(Intent.EXTRA_INTENT, Intent("confirm")),
    )

    private fun status(session: Int) = runBlocking { withTimeout(10_000) { statuses.flowFor(session).first() } }

    private fun assertAsked(session: Int, flags: Int = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK) {
        val prompt = shadowOf(context).nextStartedActivity
        assertEquals("confirm", prompt.action)
        assertEquals(flags, prompt.flags)
        assertEquals(DownloadAndInstallStatus.PendingUserAction, status(session))
        assertNotNull(context.packageManager.packageInstaller.getSessionInfo(session))
    }

    // As on the phone, and in the other apps
    @Test
    fun without_a_rule_of_the_app_the_prompt_opens() {
        isFree = false
        start(DownloadAndInstaller(context, PackageInstallEngine(context), statuses))
        val session = session()
        statuses.registerTempFile(session, file)
        androidAsks(session)
        assertAsked(session)
        // Still there for the end of the install
        assertEquals(file, statuses.consumeTempFile(session))

        val unknown = session()
        androidAsks(unknown)
        assertAsked(unknown)
    }

    @Test
    fun a_prompt_that_was_left_can_be_opened_again() {
        val installer = DownloadAndInstaller(context, PackageInstallEngine(context), statuses)
        start(installer)
        val url = "https://repo.example/${file.name.removeSuffix(".apk")}"
        val session = session()
        statuses.registerTempFile(session, file)
        installer.showPrompt(url)
        assertNull(shadowOf(context).nextStartedActivity)
        androidAsks(session)
        assertAsked(session)
        installer.showPrompt("https://repo.example/other")
        assertNull(shadowOf(context).nextStartedActivity)
        installer.showPrompt(url)
        // The open one, not a new one in its place
        assertAsked(session, Intent.FLAG_ACTIVITY_NEW_TASK)
        // It was answered
        statuses.clear(session)
        installer.showPrompt(url)
        assertNull(shadowOf(context).nextStartedActivity)
    }

    @Test
    fun the_tv_asks_when_nobody_is_busy() {
        start(tvInstaller)
        val session = session()
        statuses.registerTempFile(session, file)
        androidAsks(session)
        assertAsked(session)
    }

    // They wait on their own
    @Test
    fun an_extension_still_asks() {
        isFree = false
        contains("some.extension")
        start(tvInstaller)
        val session = session()
        statuses.registerTempFile(session, file)
        androidAsks(session)
        assertAsked(session)
    }

    @Test
    fun a_video_that_began_during_the_copy_is_not_covered() {
        start(tvInstaller)
        runBlocking {
            val hasBegun = CompletableDeferred<Unit>()
            val all = async(Dispatchers.IO) {
                tvInstaller.install(PlatformFile(file))
                    .onEach { if (it == DownloadAndInstallStatus.Installing) hasBegun.complete(Unit) }
                    .toList()
            }
            withTimeout(10_000) { hasBegun.await() }
            val installer = context.packageManager.packageInstaller
            val session = installer.allSessions.single().sessionId
            isFree = false
            androidAsks(session)
            assertNull(shadowOf(context).nextStartedActivity)
            assertEquals(DownloadAndInstallStatus.Cancelled, withTimeout(10_000) { all.await() }.last())
            assertNull(installer.getSessionInfo(session))
        }
        // For the button on the page of the update
        assertTrue(file.exists())
    }
}
