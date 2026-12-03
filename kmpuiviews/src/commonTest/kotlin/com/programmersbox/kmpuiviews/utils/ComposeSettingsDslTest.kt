package com.programmersbox.kmpuiviews.utils

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ComposeSettingsDslTest {

    @Test fun hasPlayerSettingsFalseByDefault() = assertFalse(ComposeSettingsDsl().hasPlayerSettings)

    @Test fun hasPlayerSettingsTrueAfterBlock() {
        val dsl = ComposeSettingsDsl()
        dsl.playerSettings {}
        assertTrue(dsl.hasPlayerSettings)
    }
}
