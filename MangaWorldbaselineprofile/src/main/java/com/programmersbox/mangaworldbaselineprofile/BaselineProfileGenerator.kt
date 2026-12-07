package com.programmersbox.mangaworldbaselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Generates a Baseline Profile for MangaWorld covering:
 * 1. Cold startup (app launch to first meaningful frame)
 * 2. First-scroll on the main browse list
 * 3. Navigate to a detail screen and back
 *
 * Run via: ./gradlew :mangaworld:generateNoFirebaseReleaseBaselineProfile
 *
 * Add Modifier.testTag("browse_list") to the main LazyColumn/LazyVerticalGrid in
 * kmpuiviews and Modifier.testTag("detail_screen") to the detail screen composable
 * to make the journey more precise.
 */
@RunWith(AndroidJUnit4::class)
@LargeTest
class BaselineProfileGenerator {

    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun startup() = rule.collect(packageName = targetAppId, includeInStartupProfile = true) {
        grantNotificationPermission()
        pressHome()
        startActivityAndWait()
        waitForRecent()
    }

    @Test
    fun browseAndOpen() = rule.collect(packageName = targetAppId) {
        grantNotificationPermission()
        pressHome()
        startActivityAndWait()
        waitForRecent()
        browseAndOpen()
    }
}
