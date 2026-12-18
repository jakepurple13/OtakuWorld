package com.programmersbox.kmpuiviews.presentation.releasenotes.update

import androidx.compose.runtime.Composable

data class InstallPermission(val granted: Boolean, val request: () -> Unit)

data class AlertsPermission(val granted: Boolean, val request: () -> Unit)

/** Whether this app may install APKs ("Install unknown apps"). Re-read when the app resumes. */
@Composable
expect fun rememberInstallPermission(): InstallPermission

/** Whether update alerts can reach the person: app notifications and the update channel are on. */
@Composable
expect fun rememberAlertsPermission(): AlertsPermission

/** Free bytes in the download location, or null when unknown. */
@Composable
expect fun rememberFreeDownloadBytes(): Long?
