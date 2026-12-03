package com.programmersbox.kmpuiviews.settings

import com.programmersbox.kmpuiviews.presentation.settings.security.LockSummary
import com.programmersbox.kmpuiviews.presentation.settings.security.lockSummary
import kotlin.test.Test
import kotlin.test.assertEquals

class LockSummaryTest {
    @Test
    fun neither() = assertEquals(LockSummary.Off, lockSummary(strong = false, credential = false))

    @Test
    fun strongOnly() = assertEquals(LockSummary.Biometric, lockSummary(strong = true, credential = false))

    @Test
    fun credentialOnly() = assertEquals(LockSummary.Credential, lockSummary(strong = false, credential = true))

    @Test
    fun both() = assertEquals(LockSummary.Both, lockSummary(strong = true, credential = true))
}
