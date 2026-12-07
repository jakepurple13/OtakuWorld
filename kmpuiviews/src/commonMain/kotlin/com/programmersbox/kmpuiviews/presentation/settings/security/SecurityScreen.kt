package com.programmersbox.kmpuiviews.presentation.settings.security

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.programmersbox.kmpuiviews.presentation.components.settings.SettingsScaffold
import com.programmersbox.showcase.annotations.ShowcaseComponent
import org.jetbrains.compose.resources.stringResource
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.lock_title

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SecurityScreen() {
    SettingsScaffold(
        title = stringResource(Res.string.lock_title),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        BiometricSettings()
    }
}

@Composable
expect fun ColumnScope.BiometricSettings()

@ShowcaseComponent(
    name = "Security",
    description = "Security settings.",
    group = "Settings"
)
@Composable
fun BiometricSample() {
    Column {
        BiometricSettings()
    }
}