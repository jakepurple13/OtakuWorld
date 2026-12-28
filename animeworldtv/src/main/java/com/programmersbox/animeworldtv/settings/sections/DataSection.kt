package com.programmersbox.animeworldtv.settings.sections

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Restore
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.programmersbox.animeworldtv.data.BackupKey
import com.programmersbox.animeworldtv.data.RestoreKey
import com.programmersbox.animeworldtv.data.StorageKey
import com.programmersbox.animeworldtv.downloads.EpisodeFiles
import com.programmersbox.animeworldtv.downloads.TvDownloads
import com.programmersbox.animeworldtv.downloads.sizeText
import com.programmersbox.animeworldtv.settings.OpenRow
import com.programmersbox.animeworldtv.settings.SectionContent
import com.programmersbox.animeworldtv.settings.SettingsRows
import com.programmersbox.animeworldtv.settings.stored
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.kmpuiviews.utils.LocalNav3Actions
import org.koin.compose.koinInject

internal object DataSection : SectionContent {
    // Not how much is used: that would read every file while the page is open
    @Composable
    override fun state(): String? =
        koinInject<EpisodeFiles>().stored { observeDrives() }?.firstOrNull()?.let { "${sizeText(it.freeBytes)} free" }

    @Composable
    override fun Content(modifier: Modifier) {
        val navActions = checkNotNull(LocalNav3Actions.current)
        val drives = koinInject<EpisodeFiles>().stored { observeDrives() }
        val chosen = koinInject<DataStoreHandling>().tvDownloadDrive.stored { asFlow() }
        SettingsRows(
            listOf(
                OpenRow(
                    key = "backup",
                    title = "Back up",
                    detail = "To this TV, a USB drive or your phone",
                    icon = Icons.Default.Backup,
                ) { navActions.navigate(BackupKey) },
                OpenRow(
                    key = "restore",
                    title = "Restore",
                    detail = "From a backup on this TV or a USB drive",
                    icon = Icons.Default.Restore,
                ) { navActions.navigate(RestoreKey()) },
                OpenRow(
                    key = "folder",
                    title = "Download folder",
                    detail = "Where new downloads go",
                    icon = Icons.Default.Folder,
                    // Downloads go to the TV while the drive isn't there
                    value = drives?.let { all -> (all.find { it.id == chosen } ?: all.firstOrNull())?.name },
                ) { navActions.navigate(TvDownloads) },
                OpenRow(
                    key = "space",
                    title = "Free up space",
                    detail = "Images, downloads, subtitles and leftovers",
                    icon = Icons.Default.CleaningServices,
                ) { navActions.navigate(StorageKey) },
            ),
            modifier,
        )
    }
}
