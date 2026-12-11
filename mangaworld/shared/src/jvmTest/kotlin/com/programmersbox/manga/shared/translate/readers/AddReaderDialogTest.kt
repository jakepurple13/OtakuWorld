package com.programmersbox.manga.shared.translate.readers

import androidx.compose.runtime.getValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.programmersbox.kmpuiviews.testing.clearAndJoin
import com.programmersbox.manga.pagetranslate.readers.CheckResult
import com.programmersbox.manga.pagetranslate.readers.ReaderCheck
import com.programmersbox.manga.pagetranslate.readers.UserReaderInstaller
import com.programmersbox.manga.pagetranslate.readers.UserReaderStore
import io.github.vinceglb.filekit.PlatformFile
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class AddReaderDialogTest {

    private val viewModelStore = ViewModelStore()
    private val dir = createTempDirectory("addReaderDialog").toFile()
    private val picked = createTempDirectory("picked").toFile()
    private val store = UserReaderStore(dir.absolutePath)

    /** What the checks were run on: the staged model's file name and the dictionary's entries. */
    @Volatile
    private var checked: Pair<String, List<String>>? = null

    /** Completed once the checks ran, after [checked] is set. */
    private val checksRan = CompletableDeferred<Unit>()

    private val installer = UserReaderInstaller(
        store = store,
        client = HttpClient(MockEngine { error("no request expected") }),
        check = object : ReaderCheck {
            override suspend fun run(modelPath: String, dictionary: List<String>): List<CheckResult> {
                checked = File(modelPath).name to dictionary
                checksRan.complete(Unit)
                return listOf(CheckResult("Model opens", true, ""), CheckResult("Dictionary matches the model", true, ""))
            }
        },
        modelsDir = dir.absolutePath,
    )

    private val vm = UserReadersViewModel(store, installer, MutableStateFlow(false))
        .also { viewModelStore.put("vm", it) }

    private fun file(name: String, text: String) = PlatformFile(File(picked, name).apply { writeText(text) })

    @AfterTest
    fun tearDown() {
        viewModelStore.clearAndJoin()
        dir.deleteRecursively()
        picked.deleteRecursively()
    }

    @Test
    fun droppingBothFilesStartsImport() = runComposeUiTest {
        setContent {
            val state by vm.state.collectAsStateWithLifecycle()
            AddReaderDialog(state, vm, onDismiss = vm::cancel)
        }
        runOnIdle { vm.add() }

        runOnIdle { vm.dropFiles(listOf(file("rec.onnx", "model"), file("dict.txt", "가\n나\n"))) }

        runBlocking { checksRan.await() }
        assertEquals("rec.onnx", checked?.first)
        assertEquals(listOf("가", "나"), checked?.second)
    }

    @Test
    fun droppingOnlyModelAsksForDictionary() = runComposeUiTest {
        setContent {
            val state by vm.state.collectAsStateWithLifecycle()
            AddReaderDialog(state, vm, onDismiss = vm::cancel)
        }
        runOnIdle { vm.add() }

        runOnIdle { vm.dropFiles(listOf(file("rec.onnx", "model"))) }

        onNodeWithText("Pick the .txt dictionary that came with the model").assertIsDisplayed()
        onNodeWithText("rec.onnx").assertIsDisplayed()
        assertTrue(checked == null, "nothing imported before the dictionary")
    }
}
