package com.programmersbox.kmpuiviews.presentation.settings.security

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import com.programmersbox.kmpuiviews.utils.rememberBiometricPrompting

@Composable
actual fun ColumnScope.BiometricSettings() {
    val biometricPrompting = rememberBiometricPrompting()

    TryLockCard { onResult ->
        biometricPrompting.authenticate(
            onAuthenticationSucceeded = { onResult(true) },
            onAuthenticationFailed = { onResult(false) },
            title = "Testing",
            subtitle = "Biometrics",
            negativeButtonText = "Cancel"
        )
    }
}
