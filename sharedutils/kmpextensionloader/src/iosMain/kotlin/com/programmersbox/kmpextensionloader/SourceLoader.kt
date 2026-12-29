package com.programmersbox.kmpextensionloader

import com.programmersbox.kmpmodels.SourceRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** iOS can't load packages at runtime, so its only sources are the scripts that [reload] loads again. */
actual class SourceLoader(
    private val reload: suspend () -> Unit,
    private val sourceRepository: SourceRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    actual fun load() {
        scope.launch {
            try {
                blockingLoad()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    actual suspend fun blockingLoad() {
        try {
            reload()
        } finally {
            sourceRepository.markLoaded()
        }
    }
}
