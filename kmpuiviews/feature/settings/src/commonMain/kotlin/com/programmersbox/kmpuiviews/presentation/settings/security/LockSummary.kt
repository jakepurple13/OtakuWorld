package com.programmersbox.kmpuiviews.presentation.settings.security

enum class LockSummary { Off, Biometric, Credential, Both }

fun lockSummary(strong: Boolean, credential: Boolean): LockSummary = when {
    strong && credential -> LockSummary.Both
    strong -> LockSummary.Biometric
    credential -> LockSummary.Credential
    else -> LockSummary.Off
}
