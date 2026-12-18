package com.programmersbox.kmpuiviews.presentation.releasenotes.update

import androidx.compose.runtime.Composable

@Composable
actual fun rememberInstallPermission(): InstallPermission = InstallPermission(granted = true, request = {})

@Composable
actual fun rememberAlertsPermission(): AlertsPermission = AlertsPermission(granted = true, request = {})

@Composable
actual fun rememberFreeDownloadBytes(): Long? = null
