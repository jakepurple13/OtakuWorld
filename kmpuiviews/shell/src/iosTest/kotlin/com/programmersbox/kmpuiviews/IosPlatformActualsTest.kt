package com.programmersbox.kmpuiviews

import com.programmersbox.kmpuiviews.repository.PlatformRepository
import com.programmersbox.kmpuiviews.utils.BiometricPrompting
import com.programmersbox.kmpuiviews.utils.DownloadAndInstallStatus
import com.programmersbox.kmpuiviews.utils.DownloadAndInstaller
import com.programmersbox.kmpuiviews.utils.Zipper
import com.programmersbox.sharedcomponents.backup.ItemResult
import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** What isn't built on iOS yet answers with a failure or nothing. It never throws. */
class IosPlatformActualsTest {

    @Test
    fun everyUnbuiltFeatureIsOff() {
        assertEquals(
            PlatformFeatures(
                backup = false,
                biometrics = false,
                downloads = false,
                packageCatalogs = false,
                selfUpdate = false,
                chapterNotifications = false,
                aiModels = false,
                translation = false,
                cloudSync = false,
                qrScanning = false,
                libraryCredits = false,
                debugMenu = false,
            ),
            platformFeatures,
        )
    }

    @Test
    fun backupsReportEveryPickedItemAsFailed() = runTest {
        val file = PlatformFile("/nowhere/backup.zip")
        val reported = mutableListOf<ItemResult>()
        val saved = Zipper().zipFile(file, setOf("favorites", "lists")) { reported += it }
        assertEquals(listOf("favorites", "lists"), saved.map { it.key })
        assertTrue(saved.none { it.success })
        assertEquals(saved, reported)

        val restored = Zipper().readZip(file, setOf("favorites")) {}
        assertFalse(restored.single().success)
        assertTrue(Zipper().peekZip(file, emptyList()).isEmpty())
        assertTrue(Zipper().peekListContents(file).isEmpty())
    }

    @Test
    fun installingReportsAnError() = runTest {
        val statuses = DownloadAndInstaller().downloadAndInstall("https://example.com/a.apk").toList()
        assertIs<DownloadAndInstallStatus.Error>(statuses.single())
    }

    @Test
    fun biometricPromptsFail() {
        assertFalse(PlatformRepository().hasBiometric())
        var failed = false
        BiometricPrompting().authenticate(onAuthenticationSucceeded = { error("Unlocked") }, onAuthenticationFailed = { failed = true })
        assertTrue(failed)
    }

    @Test
    fun textThatIsNotAUrlIsIgnored() {
        listOf("", "http://[", "not a url %").forEach { CustomUriHandler().openUri(it) }
    }
}
