package com.programmersbox.kmpuiviews.domain.aitext.modelimport

import java.io.File

/** The on-device LiteRT engine, as the import flow sees it. */
interface LocalModel {
    /** The model file the engine runs now, or null. */
    suspend fun currentFile(): File?

    /** Loads [file] where it is and runs one short prompt. Throws when the model can't be used. */
    suspend fun verify(file: File)

    /** Puts a [verify]ed file in the models folder as the model to run, in place of [replacing] if given. */
    suspend fun install(file: File, replacing: String?)

    /** Deletes a model file and what was stored for it, once no answer uses it. */
    suspend fun remove(fileName: String)
}
