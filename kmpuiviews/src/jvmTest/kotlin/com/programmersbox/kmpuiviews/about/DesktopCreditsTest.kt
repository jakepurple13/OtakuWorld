package com.programmersbox.kmpuiviews.about

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DesktopCreditsTest {
    @Test
    fun `desktop credits name bergamot and the firefox models`() {
        val ids = desktopCredits.map { it.uniqueId }
        assertTrue("mozilla:bergamot-translator" in ids)
        assertTrue("mozilla:firefox-translations-models" in ids)

        val engine = desktopCredits.first { it.uniqueId == "mozilla:bergamot-translator" }
        val engineLicences = engine.licenses.map { it.name }
        assertTrue("Mozilla Public License 2.0" in engineLicences)
        assertTrue("MIT License" in engineLicences)

        val models = desktopCredits.first { it.uniqueId == "mozilla:firefox-translations-models" }
        assertEquals(listOf("Mozilla Public License 2.0"), models.licenses.map { it.name })
    }
}
