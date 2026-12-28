package com.programmersbox.animeworldtv.about

import android.app.Application
import android.content.Context
import android.content.pm.PackageInfo
import androidx.test.core.app.ApplicationProvider
import com.programmersbox.kmpuiviews.repository.InstallStatusRepository
import com.programmersbox.kmpuiviews.utils.DownloadAndInstallStatus
import com.programmersbox.kmpuiviews.utils.PackageInstallEngine
import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class TvInstallerTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val file = File(context.cacheDir, "some.apk")
    private var isFree = false
    private val installer = TvInstaller(context, PackageInstallEngine(context), InstallStatusRepository()) { isFree }

    @Before
    fun aFile() {
        file.writeText("apk")
        shadowOf(context.packageManager).setCanRequestPackageInstalls(true)
    }

    private fun contains(name: String) =
        shadowOf(context.packageManager).setPackageArchiveInfo(file.path, PackageInfo().apply { packageName = name })

    private fun firstStatus() = runBlocking { withTimeout(10_000) { installer.install(PlatformFile(file)).first() } }

    @Test
    fun the_app_does_not_update_itself_during_a_video() {
        contains(context.packageName)
        val statuses = runBlocking { withTimeout(10_000) { installer.install(PlatformFile(file)).toList() } }
        assertEquals(listOf(DownloadAndInstallStatus.Cancelled), statuses)
        assertEquals(0, context.packageManager.packageInstaller.allSessions.size)
        // For the button on the page of the update
        assertTrue(file.exists())

        isFree = true
        assertEquals(DownloadAndInstallStatus.Installing, firstStatus())
    }

    // A build for tests has a longer name than the release that it is offered
    @Test
    fun a_debug_build_waits_too() {
        contains(context.packageName.substringBeforeLast('.'))
        assertEquals(DownloadAndInstallStatus.Cancelled, firstStatus())
        // Only whole parts of the name count
        contains(context.packageName.dropLast(1))
        assertEquals(DownloadAndInstallStatus.Installing, firstStatus())
    }

    @Test
    fun only_a_newer_version_of_this_app_waits() {
        val packages = shadowOf(context.packageManager)
        packages.installPackage(PackageInfo().apply { packageName = context.packageName; versionName = "34.0.0-noFirebase" })
        fun waits(name: String, version: String): Boolean {
            packages.setPackageArchiveInfo(file.path, PackageInfo().apply { packageName = name; versionName = version })
            return context.isWaitingUpdate(file)
        }
        assertTrue(waits(context.packageName, "34.1.0-noFirebase"))
        assertFalse(waits(context.packageName, "34.0.0-noFirebase"))
        assertFalse(waits("some.extension", "99.0"))
        // One that isn't complete
        assertFalse(context.isWaitingUpdate(File(context.cacheDir, "half.apk")))
    }

    // They wait on their own
    @Test
    fun an_extension_is_not_its_business() {
        contains("some.extension")
        assertEquals(DownloadAndInstallStatus.Installing, firstStatus())
    }
}
