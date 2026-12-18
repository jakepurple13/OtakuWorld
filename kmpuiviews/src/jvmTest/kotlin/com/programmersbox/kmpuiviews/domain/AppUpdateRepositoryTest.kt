package com.programmersbox.kmpuiviews.domain

import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.kmpuiviews.testing.FixedClock
import com.programmersbox.kmpuiviews.testing.createTestDataStoreHandling
import com.programmersbox.kmpuiviews.utils.DownloadAndInstallStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class AppUpdateRepositoryTest {

    private fun updates(version: String) = AppUpdate.AppUpdates(
        updateVersion = null,
        updateRealVersion = version,
        updateUrl = "https://example.com/",
        mangaFile = "manga.apk",
        animeFile = null,
        novelFile = null,
        animetvFile = null,
        otakumanagerFile = null,
        mangaNoFirebaseFile = null,
        animeNoFirebaseFile = null,
        novelNoFirebaseFile = null,
        animetvNoFirebaseFile = null,
        mangaNoCloudFile = null,
        animeNoCloudFile = null,
        novelNoCloudFile = null,
        animetvNoCloudFile = null,
    )

    private fun repo(
        dataStore: DataStoreHandling,
        offered: String,
        installed: String = "33.1.0",
    ) = AppUpdateRepository(
        appUpdateCheck = AppUpdateCheck(),
        dataStoreHandling = dataStore,
        installedVersion = { installed },
        clock = FixedClock(Instant.fromEpochMilliseconds(10_000)),
        fetch = { updates(offered) },
    )

    @Test
    fun shouldPromptWhenNewer() = assertTrue(shouldPrompt("33.1.0", "34.0.0", "", 0, 1_000))

    @Test
    fun shouldPromptFalseWhenSkipped() = assertFalse(shouldPrompt("33.1.0", "34.0.0", "34.0.0", 0, 1_000))

    @Test
    fun newerThanSkippedPromptsAgain() = assertTrue(shouldPrompt("33.1.0", "34.1.0", "34.0.0", 0, 1_000))

    @Test
    fun snoozeHidesUntilExpiry() {
        assertFalse(shouldPrompt("33.1.0", "34.0.0", "", snoozedUntil = 2_000, nowMillis = 1_000))
        assertTrue(shouldPrompt("33.1.0", "34.0.0", "", snoozedUntil = 2_000, nowMillis = 2_001))
    }

    @Test
    fun shouldPromptIgnoresVariantSuffix() = assertFalse(shouldPrompt("34.0.0-noFirebase", "34.0.0", "", 0, 1_000))

    @Test
    fun noOfferNoPrompt() = assertFalse(shouldPrompt("33.1.0", null, "", 0, 1_000))

    @Test
    fun whatsNewOnUpgradeOnly() {
        assertTrue(shouldShowWhatsNew(lastSeenVersionCode = 330, currentVersionCode = 340))
        assertFalse(shouldShowWhatsNew(-1, 340))
        assertFalse(shouldShowWhatsNew(340, 340))
    }

    @Test
    fun snoozeStoresThreeDays() = runTest {
        val dataStore = createTestDataStoreHandling()
        repo(dataStore, "34.0.0").snooze()
        assertEquals(10_000 + 3 * 24 * 60 * 60 * 1000L, dataStore.updateSnoozedUntil.get())
    }

    @Test
    fun checkPublishesOfferAndTime() = runTest {
        val repo = repo(createTestDataStoreHandling(), "34.0.0")
        assertEquals("34.0.0", repo.check()?.updateRealVersion)
        assertEquals("34.0.0", repo.offered.value?.updateRealVersion)
        assertEquals(10_000L, repo.lastCheckedMillis.value)
        assertFalse(repo.isChecking.value)
    }

    @Test
    fun offeredIsNullWhenUpToDate() = runTest {
        val repo = repo(createTestDataStoreHandling(), "33.1.0")
        repo.check()
        assertNull(repo.offered.value)
    }

    @Test
    fun promptedUpdateRespectsSkip() = runTest {
        val repo = repo(createTestDataStoreHandling(), "34.0.0")
        repo.check()
        assertNotNull(repo.promptedUpdate.first())
        repo.skip("34.0.0")
        assertNull(repo.promptedUpdate.first())
        repo.undoSkip()
        assertNotNull(repo.promptedUpdate.first())
    }

    @Test
    fun storeKeepsLastStatusPerUrl() {
        val store = AppUpdateStatusStore()
        store.update("a", DownloadAndInstallStatus.Downloading(.5f))
        store.update("a", DownloadAndInstallStatus.Cancelled)
        assertEquals(DownloadAndInstallStatus.Cancelled, store.statuses.value["a"])
        store.clear("a")
        assertNull(store.statuses.value["a"])
    }

    @Test
    fun staleUpdateWorkIsSkipped() {
        assertTrue(isStaleUpdateWork(installed = "34.0.0", targetVersion = "34.0.0"))
        assertTrue(isStaleUpdateWork(installed = "34.0.1", targetVersion = "34.0.0"))
        assertFalse(isStaleUpdateWork(installed = "33.1.0", targetVersion = "34.0.0"))
        assertFalse(isStaleUpdateWork(installed = "33.1.0", targetVersion = null)) // extension work
    }

    @Test
    fun cachedApkOlderOrEqualIsUnusable() {
        assertFalse(isCachedApkUsable(archiveVersion = "34.0.0", installedVersion = "34.0.0"))
        assertFalse(isCachedApkUsable(archiveVersion = "33.1.0", installedVersion = "34.0.0"))
        assertFalse(isCachedApkUsable(archiveVersion = "34.0.0-noFirebase", installedVersion = "34.0.0-noFirebase"))
    }

    @Test
    fun cachedApkNewerIsUsable() {
        assertTrue(isCachedApkUsable(archiveVersion = "34.1.0", installedVersion = "34.0.0"))
        assertTrue(isCachedApkUsable(archiveVersion = "34.0.1-noFirebase", installedVersion = "34.0.0-noFirebase"))
    }

    @Test
    fun unreadableCachedApkIsUnusable() {
        assertFalse(isCachedApkUsable(archiveVersion = null, installedVersion = "34.0.0"))
        assertFalse(isCachedApkUsable(archiveVersion = "", installedVersion = "34.0.0"))
    }

    @Test
    fun failedCheckSetsLastCheckFailed() = runTest {
        var next: AppUpdate.AppUpdates? = null
        val repo = AppUpdateRepository(
            appUpdateCheck = AppUpdateCheck(),
            dataStoreHandling = createTestDataStoreHandling(),
            installedVersion = { "33.1.0" },
            clock = FixedClock(Instant.fromEpochMilliseconds(10_000)),
            fetch = { next },
        )
        assertFalse(repo.lastCheckFailed.value)
        repo.check()
        assertTrue(repo.lastCheckFailed.value)
        assertNull(repo.lastCheckedMillis.value)
        next = updates("34.0.0")
        repo.check()
        assertFalse(repo.lastCheckFailed.value)
    }

    @Test
    fun failedFetchKeepsPreviousOffer() = runTest {
        var next: AppUpdate.AppUpdates? = updates("34.0.0")
        val clock = FixedClock(Instant.fromEpochMilliseconds(10_000))
        val repo = AppUpdateRepository(
            appUpdateCheck = AppUpdateCheck(),
            dataStoreHandling = createTestDataStoreHandling(),
            installedVersion = { "33.1.0" },
            clock = clock,
            fetch = { next },
        )
        repo.check()
        assertNotNull(repo.offered.value)
        assertEquals(10_000L, repo.lastCheckedMillis.value)

        next = null
        clock.instant = Instant.fromEpochMilliseconds(20_000)
        repo.check()
        assertEquals("34.0.0", repo.offered.value?.updateRealVersion)
        assertEquals(10_000L, repo.lastCheckedMillis.value)
    }
}
