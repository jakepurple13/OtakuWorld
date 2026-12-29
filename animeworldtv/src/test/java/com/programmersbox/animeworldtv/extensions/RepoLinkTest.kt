package com.programmersbox.animeworldtv.extensions

import com.programmersbox.kmpmodels.KmpExternalCustomApiServicesCatalog
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.RepoCheck
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RepoLinkTest {

    private class Catalog(override val name: String, private val check: RepoCheck) : KmpExternalCustomApiServicesCatalog {
        override val hasRemoteSources = true
        override suspend fun initialize() = Unit
        override fun getSources() = emptyList<KmpSourceInformation>()
        override suspend fun checkRepo(url: String) = check
    }

    private val added = mutableListOf<String>()

    private fun add(link: String, vararg checks: RepoCheck, saved: List<String> = emptyList()) = runBlocking {
        val catalogs = checks.mapIndexed { index, check -> Catalog("Catalog $index", check) }
        addRepoLink(link, saved, catalogs) { added += it }
    }

    @Test
    fun a_link_that_a_catalog_can_read_is_added() {
        assertNull(add("https://repo.example", RepoCheck.NotThisFormat, RepoCheck.Found("Repo", emptyList())))
        assertEquals(listOf("https://repo.example"), added)
    }

    @Test
    fun a_link_that_cannot_be_used_says_why_and_is_not_added() {
        val found = RepoCheck.Found("Repo", emptyList())

        assertEquals("Type the link first.", add("", found))
        assertEquals(
            "Only https links are supported. Check the link or try again later.",
            add("http://repo.example", found),
        )
        assertEquals(
            "HTTP 404. Check the link or try again later.",
            add("https://repo.example", RepoCheck.Failed("HTTP 404.\nat somewhere")),
        )
        assertEquals(
            "Neither Catalog 0 nor Catalog 1 can read this link. Supported: Catalog 0, Catalog 1.",
            add("https://repo.example", RepoCheck.NotThisFormat, RepoCheck.NotThisFormat),
        )
        assertEquals(
            "You already added this repo.",
            add("https://repo.example/index.min.json", found, saved = listOf("https://repo.example")),
        )

        assertEquals(emptyList<String>(), added)
    }
}
