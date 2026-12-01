package com.programmersbox.kmpuiviews.presentation.components.storagegate

import com.programmersbox.kmpuiviews.presentation.components.storagegate.StorageAccess.Ask
import com.programmersbox.kmpuiviews.presentation.components.storagegate.StorageAccess.Blocked
import com.programmersbox.kmpuiviews.presentation.components.storagegate.StorageAccess.Checking
import com.programmersbox.kmpuiviews.presentation.components.storagegate.StorageAccess.Denied
import com.programmersbox.kmpuiviews.presentation.components.storagegate.StorageAccess.Granted
import com.programmersbox.kmpuiviews.presentation.components.storagegate.StorageAccess.Partial
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StorageAccessTest {
    @Test
    fun fullGrantWins() = assertEquals(
        Granted,
        nextStorageAccess(Ask, fullGranted = true, partialGranted = true, showRationale = false, fromRequest = true)
    )

    @Test
    fun partialWhenOnlySelected() = assertEquals(Partial, nextStorageAccess(Ask, false, true, false, true))

    @Test
    fun rationaleMeansDenied() = assertEquals(Denied, nextStorageAccess(Ask, false, false, true, true))

    @Test
    fun requestDeniedWithoutRationaleIsBlocked() =
        assertEquals(Blocked, nextStorageAccess(Denied, false, false, false, fromRequest = true))

    @Test
    fun neverAskedIsAsk() = assertEquals(Ask, nextStorageAccess(Checking, false, false, false, false))

    @Test
    fun blockedStaysBlockedOnResume() =
        assertEquals(Blocked, nextStorageAccess(Blocked, false, false, false, fromRequest = false))

    @Test
    fun openAndLocked() {
        assertTrue(Partial.isOpen && Granted.isOpen)
        assertTrue(Ask.isLocked && Denied.isLocked && Blocked.isLocked)
        assertFalse(Checking.isOpen || Checking.isLocked)
    }

    @Test
    fun video34() = assertEquals(
        StoragePermissionSet(
            request = listOf("android.permission.READ_MEDIA_VIDEO", "android.permission.READ_MEDIA_VISUAL_USER_SELECTED"),
            full = listOf("android.permission.READ_MEDIA_VIDEO"),
            partial = "android.permission.READ_MEDIA_VISUAL_USER_SELECTED",
        ),
        storagePermissionSet(MediaKind.Video, 34)
    )

    @Test
    fun images33() = assertEquals(
        StoragePermissionSet(
            listOf("android.permission.READ_MEDIA_IMAGES"),
            listOf("android.permission.READ_MEDIA_IMAGES"),
            null
        ),
        storagePermissionSet(MediaKind.Images, 33)
    )

    @Test
    fun legacy32() = assertEquals(
        StoragePermissionSet(
            listOf("android.permission.READ_EXTERNAL_STORAGE"),
            listOf("android.permission.READ_EXTERNAL_STORAGE"),
            null
        ),
        storagePermissionSet(MediaKind.Video, 32)
    )

    @Test
    fun legacy29() = assertEquals(
        StoragePermissionSet(
            listOf("android.permission.READ_EXTERNAL_STORAGE", "android.permission.WRITE_EXTERNAL_STORAGE"),
            listOf("android.permission.READ_EXTERNAL_STORAGE"),
            null
        ),
        storagePermissionSet(MediaKind.Images, 29)
    )

    @Test
    fun groupLabels() {
        assertEquals("Photos and videos", settingsGroupLabel(33))
        assertEquals("Files and media", settingsGroupLabel(32))
    }
}
