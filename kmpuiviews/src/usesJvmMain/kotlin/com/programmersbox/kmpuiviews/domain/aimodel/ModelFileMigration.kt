package com.programmersbox.kmpuiviews.domain.aimodel

import androidx.datastore.preferences.core.stringPreferencesKey
import com.programmersbox.datastore.DataStoreHandler
import com.programmersbox.datastore.DataStoreHandling
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.file.Files

/**
 * Moves the model files and the model choice of older versions over. The files only once, at the first start
 * that finishes it: Gemma files are deleted, and one other file becomes the user's own model. A choice comes
 * back when an old backup is restored, so that part runs every time.
 */
class ModelFileMigration(
    private val modelsDir: File,
    private val cacheDir: File,
    private val dataStore: DataStoreHandling,
    private val notices: AiNotices,
    /** [DeviceSpecs.runsLocalModels]. When false, no file becomes the own model. */
    private val runsLocalModels: Boolean,
) {
    private val mutex = Mutex()

    /** Whether the answer changes what [run] does. Asking for Nano can start its download. */
    suspend fun asksForNano(): Boolean {
        val preference = dataStore.aiEnginePreference.get()
        if (preference == "Nano") return true
        if (dataStore.aiGemmaFilesDeleted.get()) return false
        val files = withContext(Dispatchers.IO) { findFiles() }
        return files.gemmaWasOnlyModel || (preference != "Gemma" && files.own != null && dataStore.aiModel.get().isEmpty())
    }

    /**
     * Throws when a step fails. Running it again goes on from there.
     * [nanoReady] is null when Android gave no answer. Then no pick is made, and none means Nano first,
     * but the user still hears that Gemma is gone.
     */
    suspend fun run(nanoReady: Boolean?, ownTurnedOff: Boolean = false) = mutex.withLock {
        withContext(Dispatchers.IO) {
            val firstRun = !dataStore.aiGemmaFilesDeleted.get()
            val finished = !firstRun || moveFiles(nanoReady)
            movePick(nanoReady, ownTurnedOff, firstRun)
            // Last, so a run that was cut off is repeated.
            if (firstRun && finished) dataStore.aiGemmaFilesDeleted.set(true)
        }
    }

    private class OldFiles(val gemma: List<File>, val own: File?, val gemmaWasOnlyModel: Boolean)

    private suspend fun findFiles(): OldFiles {
        if (modelsDir.exists() && modelsDir.listFiles() == null) throw IOException("Can't read $modelsDir")
        val files = modelsDir.modelFiles()
        val ownName = dataStore.aiOwnModelFile.get()
        // Set by an earlier run that didn't finish, or imported since then. That one may be a Gemma file.
        val claimed = files.firstOrNull { it.name == ownName }
        val (gemma, others) = (files - setOfNotNull(claimed)).partition { it.name.startsWith("gemma", ignoreCase = true) }
        val own = claimed ?: if (runsLocalModels) usedBefore(others) else null
        val downloaded = AiModelId.entries.mapNotNull(ModelCatalog::spec).any { LocalModels.catalogFile(modelsDir, it).isFile }
        // Where no model file runs, Gemma never did, and there is no new one to pick.
        return OldFiles(gemma, own, gemmaWasOnlyModel = runsLocalModels && gemma.isNotEmpty() && own == null && !downloaded)
    }

    /** Returns false when a Gemma file is still there. */
    private suspend fun moveFiles(nanoReady: Boolean?): Boolean {
        val files = findFiles()
        val deleted = deleteGemma(files.gemma, notify = files.gemmaWasOnlyModel && nanoReady != true)
        if (files.own != null) dataStore.aiOwnModelFile.set(files.own.name)
        return deleted
    }

    /** The file AI Helper used, else the newest, as in the older versions. */
    private suspend fun usedBefore(files: List<File>): File? {
        val aiHelperModel = DataStoreHandler(stringPreferencesKey(OLD_MODEL_KEY), "").get()
        return files.firstOrNull { it.name == aiHelperModel } ?: files.maxByOrNull { it.lastModified() }
    }

    private suspend fun deleteGemma(files: List<File>, notify: Boolean): Boolean {
        // Before deleting, because afterwards a new start couldn't tell that there was one.
        if (notify) notices.add(AiNotice.GemmaRemoved)
        val deleted = files.count { model ->
            try {
                // The model goes last, so its caches are found again when one of them can't be deleted.
                cacheDir.regularFiles().filter { modelNameOf(it.name) == model.name }.forEach { Files.delete(it.toPath()) }
                Files.delete(model.toPath())
                true
            } catch (e: Exception) {
                e.printStackTrace()
                false
            }
        }
        if (notify && deleted == 0) notices.shown(AiNotice.GemmaRemoved)
        return deleted == files.size
    }

    private suspend fun movePick(nanoReady: Boolean?, ownTurnedOff: Boolean, firstRun: Boolean) {
        val preference = dataStore.aiEnginePreference.get()
        val nano = AiModelId.Nano.takeIf { nanoReady == true }
        val own = AiModelId.Own.takeIf { runsLocalModels && !ownTurnedOff && hasOwnFile() }
        val pick = when (preference) {
            "Nano" -> nano
            "Gemma" -> own
            else -> if (firstRun && nanoReady != null && dataStore.aiModel.get().isEmpty()) nano ?: own else null
        }
        if (pick != null) dataStore.aiModel.set(pick.name)
        if (preference != AUTOMATIC) dataStore.aiEnginePreference.set(AUTOMATIC)
    }

    private suspend fun hasOwnFile(): Boolean {
        val name = dataStore.aiOwnModelFile.get()
        return modelsDir.modelFiles().any { it.name == name }
    }

    private companion object {
        const val AUTOMATIC = "Automatic"
        const val OLD_MODEL_KEY = "koogModel"
    }
}
