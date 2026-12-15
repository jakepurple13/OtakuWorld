package com.programmersbox.manga.shared.reader.bar

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BorderBottom
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.programmersbox.kmpuiviews.presentation.components.settings.PreferenceSetting

/** The "Reader bar" row shared by Reader Settings and the in-reader settings sheet. */
@Composable
internal fun ReaderBarSetting(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PreferenceSetting(
        settingTitle = { Text("Reader bar") },
        summaryValue = { Text("Choose the buttons and look of the reader's floating bar") },
        settingIcon = { Icon(Icons.Default.BorderBottom, null, modifier = Modifier.fillMaxSize()) },
        modifier = modifier,
        onClick = onClick,
    )
}
