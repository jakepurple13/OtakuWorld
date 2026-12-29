package com.programmersbox.kmpuiviews.utils

import androidx.compose.runtime.Composable

@Composable
actual fun rememberInstallPermission(): InstallPermission = InstallPermission(granted = true, request = {})
