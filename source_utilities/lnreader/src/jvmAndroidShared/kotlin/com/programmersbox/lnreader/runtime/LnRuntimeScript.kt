package com.programmersbox.lnreader.runtime

/** The script generated from `runtime-js`, which supplies the globals and modules that plugins expect. */
internal object LnRuntimeScript {
    const val FILE_NAME = "lnreader/runtime.js"

    val source: String by lazy {
        val stream = checkNotNull(LnRuntimeScript::class.java.getResourceAsStream("/$FILE_NAME")) { "$FILE_NAME is missing" }
        stream.use { it.readBytes().decodeToString() }
    }
}
