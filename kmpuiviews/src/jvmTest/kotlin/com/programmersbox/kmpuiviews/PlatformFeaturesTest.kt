package com.programmersbox.kmpuiviews

import kotlin.test.Test
import kotlin.test.assertEquals

class PlatformFeaturesTest {

    /** Desktop showed every one of these before the flags existed. */
    @Test
    fun `desktop has every feature`() {
        assertEquals(
            PlatformFeatures(
                backup = true,
                biometrics = true,
                downloads = true,
                packageCatalogs = true,
                selfUpdate = true,
                chapterNotifications = true,
                aiModels = true,
                translation = true,
                cloudSync = true,
                qrScanning = true,
                libraryCredits = true,
                debugMenu = false,
            ),
            platformFeatures,
        )
    }
}
