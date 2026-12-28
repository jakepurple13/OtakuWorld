package com.programmersbox.jsextensionloader

import app.cash.zipline.QuickJs
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.seconds

/** Caps one extension's QuickJs heap. */
private const val JS_MEMORY_LIMIT = 128L * 1024 * 1024

/** Longest a single evaluate() may run before QuickJs interrupts it. */
private val JS_EVAL_TIMEOUT = 30.seconds

class JSExtensionLoader internal constructor(
    private val hostBridge: HostBridge,
    /** Lets a test see that a context that never became a [JsExtension] was freed. */
    private val onDiscarded: () -> Unit,
) {
    constructor(hostBridge: HostBridge) : this(hostBridge, {})

    suspend fun load(scriptText: String, fileName: String, companionManifestJson: String?): JsExtension {
        val sourceId = fileName.substringBeforeLast(".")
        val manifest = ExtensionManifestParser.parse(scriptText, companionManifestJson, sourceId)
        val isTypeScript = fileName.endsWith(".ts")
        val transpiled = if (isTypeScript) TsTranspiler.transpile(scriptText) else scriptText

        val dispatcher = singleThreadQuickJsDispatcher("quickjs-$sourceId")
        // Kept out here: a load cancelled while evaluating never returns what was built inside.
        var created: QuickJs? = null
        return try {
            withContext(dispatcher) {
                val quickJs = QuickJs.create()
                created = quickJs
                val deadline = JsEvalDeadline(JS_EVAL_TIMEOUT)
                quickJs.memoryLimit = JS_MEMORY_LIMIT
                quickJs.interruptHandler = deadline
                deadline.guard { quickJs.evaluate(transpiled, fileName) }

                val missing = deadline.guard { ExtensionValidator.validate(quickJs) }
                if (missing.isNotEmpty()) throw ExtensionValidationException(missing)

                JsExtension(manifest, quickJs, hostBridge, dispatcher, deadline)
            }
        } catch (t: Throwable) {
            // Script errors, validation errors and cancellation must not leak the context or the thread.
            // Both inside NonCancellable: coming back from another dispatcher to a cancelled caller throws,
            // which would skip whatever followed.
            withContext(NonCancellable) {
                withContext(dispatcher) {
                    created?.let {
                        it.close()
                        onDiscarded()
                    }
                }
                closeQuickJsDispatcher(dispatcher)
            }
            throw t
        }
    }
}
