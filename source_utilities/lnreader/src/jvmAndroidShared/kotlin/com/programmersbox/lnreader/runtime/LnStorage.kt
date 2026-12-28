package com.programmersbox.lnreader.runtime

/** What one plugin saves through `@libs/storage`: raw JSON text per key. */
interface LnStorage {
    fun get(key: String): String?
    fun set(key: String, value: String)
    fun remove(key: String)
    fun keys(): List<String>
}
