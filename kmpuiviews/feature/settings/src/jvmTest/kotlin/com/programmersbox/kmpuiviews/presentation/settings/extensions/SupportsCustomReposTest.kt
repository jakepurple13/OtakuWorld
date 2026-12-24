package com.programmersbox.kmpuiviews.presentation.settings.extensions

import com.programmersbox.kmpmodels.ExampleService
import com.programmersbox.kmpmodels.KmpExternalCustomApiServicesCatalog
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.NativeCatalogs
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SupportsCustomReposTest {
    private object Catalog : KmpExternalCustomApiServicesCatalog {
        override val name = "Catalog"
        override val hasRemoteSources = true
        override suspend fun initialize() = Unit
        override fun getSources(): List<KmpSourceInformation> = emptyList()
    }

    private val none = NativeCatalogs(emptyList())
    private val source = ExampleService.getSourceInformation()

    @Test
    fun `a built in catalog is enough without any source`() {
        assertTrue(supportsCustomRepos(NativeCatalogs(listOf(Catalog)), emptyList()))
    }

    @Test
    fun `without a built in catalog only the bridge counts`() {
        assertFalse(supportsCustomRepos(none, emptyList()))
        assertFalse(supportsCustomRepos(none, listOf(source.copy(catalog = Catalog))))
        assertTrue(supportsCustomRepos(none, listOf(source.copy(name = "Custom Tachiyomi Bridge", catalog = Catalog))))
    }
}
