package com.programmersbox.kmpuiviews.presentation.components.storagegate

enum class StorageAccess { Checking, Ask, Denied, Blocked, Partial, Granted }

val StorageAccess.isOpen: Boolean
    get() = this == StorageAccess.Partial || this == StorageAccess.Granted

val StorageAccess.isLocked: Boolean
    get() = this == StorageAccess.Ask || this == StorageAccess.Denied || this == StorageAccess.Blocked

fun nextStorageAccess(
    previous: StorageAccess,
    fullGranted: Boolean,
    partialGranted: Boolean,
    showRationale: Boolean,
    fromRequest: Boolean,
): StorageAccess = when {
    fullGranted -> StorageAccess.Granted
    partialGranted -> StorageAccess.Partial
    showRationale -> StorageAccess.Denied
    fromRequest || previous == StorageAccess.Blocked -> StorageAccess.Blocked
    else -> StorageAccess.Ask
}

enum class MediaKind { Video, Images }

data class StoragePermissionSet(
    val request: List<String>,
    val full: List<String>,
    val partial: String?,
)

private const val READ_MEDIA_VIDEO = "android.permission.READ_MEDIA_VIDEO"
private const val READ_MEDIA_IMAGES = "android.permission.READ_MEDIA_IMAGES"
private const val READ_MEDIA_VISUAL_USER_SELECTED = "android.permission.READ_MEDIA_VISUAL_USER_SELECTED"
private const val READ_EXTERNAL_STORAGE = "android.permission.READ_EXTERNAL_STORAGE"
private const val WRITE_EXTERNAL_STORAGE = "android.permission.WRITE_EXTERNAL_STORAGE"

fun storagePermissionSet(kind: MediaKind, sdkInt: Int): StoragePermissionSet {
    val media = when (kind) {
        MediaKind.Video -> READ_MEDIA_VIDEO
        MediaKind.Images -> READ_MEDIA_IMAGES
    }
    return when {
        sdkInt >= 34 -> StoragePermissionSet(
            request = listOf(media, READ_MEDIA_VISUAL_USER_SELECTED),
            full = listOf(media),
            partial = READ_MEDIA_VISUAL_USER_SELECTED,
        )

        sdkInt == 33 -> StoragePermissionSet(listOf(media), listOf(media), null)
        // Android 9/10 still write downloads through plain File APIs, so ask for WRITE too, but only READ unlocks.
        sdkInt <= 29 -> StoragePermissionSet(
            request = listOf(READ_EXTERNAL_STORAGE, WRITE_EXTERNAL_STORAGE),
            full = listOf(READ_EXTERNAL_STORAGE),
            partial = null,
        )

        else -> StoragePermissionSet(listOf(READ_EXTERNAL_STORAGE), listOf(READ_EXTERNAL_STORAGE), null)
    }
}

fun settingsGroupLabel(sdkInt: Int): String =
    if (sdkInt >= 33) "Photos and videos" else "Files and media"
