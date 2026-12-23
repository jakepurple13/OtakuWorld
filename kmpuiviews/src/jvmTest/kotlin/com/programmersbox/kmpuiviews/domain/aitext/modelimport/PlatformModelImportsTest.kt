package com.programmersbox.kmpuiviews.domain.aitext.modelimport

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.io.File
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class PlatformModelImportsTest {
    private class FakeLocalModel(private val onRemove: suspend (String) -> Unit) : LocalModel {
        override suspend fun currentFile(): File? = null
        override suspend fun verify(file: File) = Unit
        override suspend fun install(file: File, replacing: String?) = Unit
        override suspend fun remove(fileName: String) = onRemove(fileName)
    }

    @Test
    fun `removal goes on after its caller is gone`() = runTest {
        val answer = CompletableDeferred<Unit>()
        val removed = mutableListOf<String>()
        val model = FakeLocalModel { answer.await(); removed += it }
        val imports = PlatformModelImports(ModelImporter(File("m"), File("c"), backgroundScope, {}, { _, _ -> }), model, backgroundScope)
        val page = launch { imports.remove("m.litertlm") }
        runCurrent()
        page.cancelAndJoin()

        answer.complete(Unit)
        runCurrent()

        assertEquals(listOf("m.litertlm"), removed)
    }

    @Test
    fun `failed removal reaches the caller`() = runTest {
        val model = FakeLocalModel { throw IOException("disk") }
        // Its own job, or the failure would end the test's scope
        val scope = kotlinx.coroutines.CoroutineScope(coroutineContext + kotlinx.coroutines.SupervisorJob())
        val imports = PlatformModelImports(ModelImporter(File("m"), File("c"), backgroundScope, {}, { _, _ -> }), model, scope)
        assertFailsWith<IOException> { imports.remove("m.litertlm") }
    }
}
