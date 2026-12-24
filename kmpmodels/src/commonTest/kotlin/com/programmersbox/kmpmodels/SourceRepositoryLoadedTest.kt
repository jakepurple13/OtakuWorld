package com.programmersbox.kmpmodels

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SourceRepositoryLoadedTest {

    @Test fun startsNotLoaded() = assertFalse(SourceRepository().hasLoaded.value)

    @Test fun emptySetSourcesCountsAsLoaded() {
        val r = SourceRepository()
        r.setSources(emptyList())
        assertTrue(r.hasLoaded.value)
    }

    @Test fun addSourceAloneDoesNotCountAsLoaded() {
        val r = SourceRepository()
        r.addSource(KmpSourceInformation(apiService = ExampleService(), name = "a", icon = null, packageName = "a"))
        assertFalse(r.hasLoaded.value)
    }

    @Test fun failedLoadStillCountsAsLoaded() {
        val r = SourceRepository()
        r.markLoaded()
        assertTrue(r.hasLoaded.value)
        assertTrue(r.list.isEmpty())
    }
}
