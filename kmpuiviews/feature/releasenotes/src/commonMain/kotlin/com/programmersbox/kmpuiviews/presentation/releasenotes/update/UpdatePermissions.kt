package com.programmersbox.kmpuiviews.presentation.releasenotes.update

import androidx.compose.runtime.Composable

data class AlertsPermission(val granted: Boolean, val request: () -> Unit)

/** Whether update alerts can reach the person: app notifications and the update channel are on. */
@Composable
expect fun rememberAlertsPermission(): AlertsPermission

/** Free bytes in the download location, or null when unknown. */
@Composable
expect fun rememberFreeDownloadBytes(): Long?
