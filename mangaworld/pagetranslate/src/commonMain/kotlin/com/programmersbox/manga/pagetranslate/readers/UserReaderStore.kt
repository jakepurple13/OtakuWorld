package com.programmersbox.manga.pagetranslate.readers

import com.programmersbox.kmpuiviews.translation.files.currentTimeMillis
import com.programmersbox.kmpuiviews.translation.files.deleteRecursively
import com.programmersbox.kmpuiviews.translation.files.readFileBytes
import com.programmersbox.kmpuiviews.translation.files.synchronizedOn
import com.programmersbox.kmpuiviews.translation.files.writeFileAtomically
import com.programmersbox.manga.pagetranslate.models.fileLength
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlin.random.Random

/**
 * The user's readers, kept in `<modelsDir>/readers.json`; their files live in `<modelsDir>/readers/<id>/`.
 * One reader per language: the newest ([UserReader.addedAt]) reader listing a language owns it.
 * Japanese is always the built-in reader, so no user reader owns it. Blocking file IO; call writes
 * from Dispatchers.IO.
 */
class UserReaderStore(
    private val modelsDir: String,
    private val clock: () -> Long = { currentTimeMillis() },
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val serializer = ListSerializer(UserReader.serializer())
    private val file = "$modelsDir/readers.json"
    private val _readers = MutableStateFlow(read())
    val readers: StateFlow<List<UserReader>> = _readers.asStateFlow()

    private fun read(): List<UserReader> = runCatching {
        json.decodeFromString(serializer, readFileBytes(file)?.decodeToString() ?: return emptyList())
    }.getOrDefault(emptyList())

    /** Held while a change is applied and saved, so `readers.json` writes land in the order the changes did. */
    private val lock = Any()

    /** Applies [change] to the list, then saves the result. */
    private fun edit(change: (List<UserReader>) -> List<UserReader>) = synchronizedOn(lock) {
        val list = _readers.updateAndGet(change)
        writeFileAtomically(file, json.encodeToString(serializer, list).encodeToByteArray())
    }

    /** The newest reader listing [lang]; null for Japanese and for languages no reader lists. */
    fun owner(lang: String): UserReader? =
        if (lang == "ja") null else _readers.value.filter { lang in it.languages }.maxByOrNull { it.addedAt }

    /** [reader]'s languages that no newer reader takes over. */
    fun ownedLanguages(reader: UserReader): List<String> = reader.languages.filter { owner(it)?.id == reader.id }

    /** Adds [reader], or replaces the one with the same id. */
    fun save(reader: UserReader) = edit { list -> list.filter { it.id != reader.id } + reader }

    fun rename(id: String, name: String) = update(id) { it.copy(name = name, updatedAt = clock()) }

    fun setLanguages(id: String, languages: List<String>) = update(id) { it.copy(languages = languages, updatedAt = clock()) }

    /** Removes the reader's metadata and its files. */
    fun delete(id: String) {
        edit { list -> list.filter { it.id != id } }
        deleteRecursively(readerDir(id))
    }

    fun readerDir(id: String): String = "$modelsDir/readers/$id"

    /** True when [reader]'s model and dictionary are on the disk at their recorded sizes. */
    fun hasFiles(reader: UserReader): Boolean =
        fileLength("$modelsDir/${reader.model}") == reader.modelBytes &&
            fileLength("$modelsDir/${reader.dictionary}") == reader.dictionaryBytes

    fun newId(): String = Random.nextBytes(8).joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }

    private fun update(id: String, change: (UserReader) -> UserReader) =
        edit { list -> list.map { if (it.id == id) change(it) else it } }
}
