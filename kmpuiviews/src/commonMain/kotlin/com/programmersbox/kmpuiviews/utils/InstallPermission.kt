package com.programmersbox.kmpuiviews.utils

import androidx.compose.runtime.Composable

data class InstallPermission(val granted: Boolean, val request: () -> Unit)

/** Whether this app may install APKs ("Install unknown apps"). Re-read when the app resumes. */
@Composable
expect fun rememberInstallPermission(): InstallPermission
