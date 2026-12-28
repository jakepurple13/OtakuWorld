package com.programmersbox.datastore

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathDirectory
import platform.Foundation.NSUserDomainMask

/** The app's folders. Only [documents] is meant for files the user sees. */
object IosPaths {
    /** Where databases and settings live. iOS doesn't make this folder itself, so asking for it does. */
    fun applicationSupport(): String = directory(NSApplicationSupportDirectory)

    fun documents(): String = directory(NSDocumentDirectory)

    fun caches(): String = directory(NSCachesDirectory)

    @OptIn(ExperimentalForeignApi::class)
    private fun directory(directory: NSSearchPathDirectory): String {
        val url = NSFileManager.defaultManager.URLForDirectory(
            directory = directory,
            inDomain = NSUserDomainMask,
            appropriateForURL = null,
            create = true,
            error = null,
        )
        return requireNotNull(url?.path)
    }
}
