package com.programmersbox.kmpuiviews.utils

import com.programmersbox.favoritesdatabase.CustomList
import com.programmersbox.sharedcomponents.backup.BackupDataSummary
import com.programmersbox.sharedcomponents.backup.BackupUiInfo
import com.programmersbox.sharedcomponents.backup.ItemResult
import io.github.vinceglb.filekit.PlatformFile

/** Every request fails until backups come to iOS. Its entry points are hidden by `PlatformFeatures.backup`. */
actual class Zipper {
    actual suspend fun zipFile(
        platformFile: PlatformFile,
        selectedKeys: Set<String>,
        selectedListIds: Set<String>?,
        onItemComplete: suspend (ItemResult) -> Unit,
    ): List<ItemResult> = failAll(selectedKeys, onItemComplete)

    actual suspend fun readZip(
        platformFile: PlatformFile,
        selectedKeys: Set<String>,
        selectedListIds: Set<String>?,
        onItemComplete: suspend (ItemResult) -> Unit,
    ): List<ItemResult> = failAll(selectedKeys, onItemComplete)

    actual suspend fun peekZip(
        platformFile: PlatformFile,
        uiInfos: List<BackupUiInfo>,
    ): Map<String, BackupDataSummary> = emptyMap()

    actual suspend fun peekListContents(platformFile: PlatformFile): List<CustomList> = emptyList()

    private suspend fun failAll(keys: Set<String>, onItemComplete: suspend (ItemResult) -> Unit): List<ItemResult> =
        keys.map { key ->
            ItemResult(key, success = false, timeTaken = "", error = "Backups aren't available on iOS yet").also { onItemComplete(it) }
        }
}
