package com.programmersbox.kmpuiviews.presentation.settings.lists.imports

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.programmersbox.favoritesdatabase.CustomListItem
import com.programmersbox.kmpuiviews.PlatformFeatures
import org.jetbrains.compose.resources.stringResource
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.import_list_lock_unavailable

/** Says that [item] was locked where it came from, when this device can't lock it. */
@Composable
internal fun ImportedLockNote(item: CustomListItem, features: PlatformFeatures, modifier: Modifier = Modifier) {
    if (!item.useBiometric || features.biometrics) return
    Text(
        stringResource(Res.string.import_list_lock_unavailable),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
        modifier = modifier,
    )
}
