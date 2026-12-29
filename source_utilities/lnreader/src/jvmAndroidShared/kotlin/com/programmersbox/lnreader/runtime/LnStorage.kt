package com.programmersbox.lnreader.runtime

import java.io.IOException

/** What one plugin saves through `@libs/storage`: raw JSON text per key. */
interface LnStorage {
    fun get(key: String): String?
    fun set(key: String, value: String)
    fun remove(key: String)
    fun keys(): List<String>

    /** Returns once all values are on the disk. Throws an [IOException] if they cannot be written. */
    fun flush() = Unit
}
