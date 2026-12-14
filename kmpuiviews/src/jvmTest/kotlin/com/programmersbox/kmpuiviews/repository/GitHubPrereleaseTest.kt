package com.programmersbox.kmpuiviews.repository

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GitHubPrereleaseTest {
    private fun release(tag: String) = GitHubPrerelease(
        url = "https://example.com",
        prerelease = true,
        assets = emptyList(),
        createdAt = "2026-12-10T00:00:00Z",
        publishedAt = "2026-12-10T00:00:00Z",
        name = tag,
        tagName = tag,
    )

    @Test
    fun `bergamot tags are tool releases`() {
        assertTrue(release(tag = "bergamot-jni-0.1.0").isToolRelease)
        assertTrue(release(tag = "bergamot-cli-0.1.1").isToolRelease)
        assertFalse(release(tag = "nightly_2026_12_10").isToolRelease)
    }
}
