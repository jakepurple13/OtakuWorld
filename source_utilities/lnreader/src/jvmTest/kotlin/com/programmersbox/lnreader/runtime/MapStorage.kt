package com.programmersbox.lnreader.runtime

class MapStorage(vararg initial: Pair<String, String>) : LnStorage {
    val values = mutableMapOf(*initial)

    override fun get(key: String) = values[key]
    override fun set(key: String, value: String) = values.set(key, value)
    override fun remove(key: String) {
        values.remove(key)
    }

    override fun keys() = values.keys.toList()
}
