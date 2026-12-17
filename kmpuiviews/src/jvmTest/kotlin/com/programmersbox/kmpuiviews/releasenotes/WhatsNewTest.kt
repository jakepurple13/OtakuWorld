package com.programmersbox.kmpuiviews.releasenotes

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WhatsNewTest {
    private fun version(name: String) = ChangelogVersion(name, null, emptyList(), emptyList(), emptyList())

    private val versions = listOf(version("Unreleased"), version("33.1.0"))

    @Test
    fun whatsNewFindsOfferedVersion() {
        assertEquals("33.1.0", whatsNewTarget(versions, "33.1.0"))
    }

    @Test
    fun whatsNewStripsPrefixAndSuffix() {
        assertEquals("33.1.0", whatsNewTarget(versions, "v33.1.0-beta"))
    }

    @Test
    fun whatsNewNullWhenMissing() {
        assertNull(whatsNewTarget(versions, "34.0.0"))
        assertNull(whatsNewTarget(null, "33.1.0"))
        assertNull(whatsNewTarget(versions, null))
    }
}
