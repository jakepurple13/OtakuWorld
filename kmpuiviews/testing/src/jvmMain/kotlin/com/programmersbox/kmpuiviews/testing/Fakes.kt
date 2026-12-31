package com.programmersbox.kmpuiviews.testing

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.datastore.SettingsSerializer
import com.programmersbox.datastore.createProtobuf
import com.programmersbox.datastore.otakuDataStore
import com.programmersbox.favoritesdatabase.DbModel
import com.programmersbox.favoritesdatabase.ExceptionDao
import com.programmersbox.favoritesdatabase.ExceptionItem
import com.programmersbox.favoritesdatabase.HeatMapDatabase
import com.programmersbox.favoritesdatabase.HistoryDatabase
import com.programmersbox.favoritesdatabase.ItemDatabase
import com.programmersbox.favoritesdatabase.NotesDatabase
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpuiviews.KmpGenericInfo
import com.programmersbox.kmpuiviews.domain.AppUpdate
import com.programmersbox.kmpuiviews.domain.ModelState
import com.programmersbox.kmpuiviews.domain.TranslationModel
import com.programmersbox.kmpuiviews.domain.TranslationHandler
import com.programmersbox.kmpuiviews.domain.TranslationModelHandler
import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions
import com.programmersbox.kmpuiviews.workers.WorkerInfoModel
import com.programmersbox.kmpuiviews.repository.BackgroundWorkHandler
import com.programmersbox.kmpuiviews.repository.DownloadAndInstallState
import com.programmersbox.kmpuiviews.repository.DownloadStateInterface
import com.programmersbox.kmpuiviews.repository.WorkInfoKmp
import com.programmersbox.kmpuiviews.utils.ComponentState
import com.programmersbox.kmpuiviews.utils.DownloadAndInstallStatus
import com.programmersbox.sharedcomponents.backup.ItemResult
import com.programmersbox.supabaseintegration.auth.AuthManager
import com.programmersbox.supabaseintegration.auth.AuthState
import io.github.jan.supabase.auth.providers.OAuthProvider
import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import okio.Path.Companion.toPath
import java.io.File
import kotlin.time.Clock
import kotlin.time.Instant

fun createTestItemDatabase(): ItemDatabase {
    val dbFile = File.createTempFile("kmpuiviews-test", ".db").also { it.deleteOnExit() }
    return Room.databaseBuilder<ItemDatabase>(name = dbFile.absolutePath)
        .setDriver(BundledSQLiteDriver())
        .build()
}

fun createTestHeatMapDatabase(): HeatMapDatabase {
    val dbFile = File.createTempFile("kmpuiviews-heatmap-test", ".db").also { it.deleteOnExit() }
    return Room.databaseBuilder<HeatMapDatabase>(name = dbFile.absolutePath)
        .setDriver(BundledSQLiteDriver())
        .build()
}

fun createTestHistoryDatabase(): HistoryDatabase {
    val dbFile = File.createTempFile("kmpuiviews-history-test", ".db").also { it.deleteOnExit() }
    return Room.databaseBuilder<HistoryDatabase>(name = dbFile.absolutePath)
        .setDriver(BundledSQLiteDriver())
        .build()
}

fun createTestNotesDatabase(): NotesDatabase {
    val dbFile = File.createTempFile("kmpuiviews-notes-test", ".db").also { it.deleteOnExit() }
    return Room.databaseBuilder<NotesDatabase>(name = dbFile.absolutePath)
        .setDriver(BundledSQLiteDriver())
        .build()
}

class FakeAuthManager(
    private val loggedIn: Boolean = false,
) : AuthManager {
    override val authState = MutableStateFlow<AuthState>(AuthState.Unauthenticated)
    override fun isLoggedIn(): Boolean = loggedIn
    override suspend fun signInWithEmail(email: String, password: String, context: Any?) {}
    override suspend fun signUpWithEmail(email: String, password: String, context: Any?) {}
    override suspend fun signInWithOAuth(provider: OAuthProvider) {}
    override suspend fun signInWithMagicLink(email: String) {}
    override suspend fun signInWithPhone(phone: String, otp: String) {}
    override suspend fun signInAnonymously() {}
    override suspend fun signOut() {}
    override suspend fun deleteAccount() {}
    override suspend fun refreshSession() {}

    /*override suspend fun startPasskeyRegistration(): PasskeyRegistrationResponse =
        throw NotImplementedError("startPasskeyRegistration is not faked")
    override suspend fun verifyPasskeyRegistration(challengeId: String, credentialJson: String): PasskeyRegistrationVerifyResponse =
        throw NotImplementedError("verifyPasskeyRegistration is not faked")*/
    override fun reportError(message: String) {}
}

fun createTestDataStoreHandling(): DataStoreHandling {
    val file = File.createTempFile("datastore-test", ".preferences_pb").also {
        it.delete()
        it.deleteOnExit()
    }
    otakuDataStore = PreferenceDataStoreFactory.createWithPath(
        produceFile = { file.absolutePath.toPath() }
    )
    return DataStoreHandling()
}

fun createTestNewSettingsHandling(): NewSettingsHandling {
    val file = File.createTempFile("settings-test", ".preferences_pb").also {
        it.delete()
        it.deleteOnExit()
    }
    return NewSettingsHandling(
        createProtobuf(
            serializer = SettingsSerializer(),
            fileName = file.absolutePath,
        )
    )
}

open class FakeKmpGenericInfo : KmpGenericInfo {
    override val apkString: AppUpdate.AppUpdates.() -> String? = { null }

    /** Chapter translation calls, e.g. "translate:<url>,<url>" and "cancelTranslate:<url>". */
    val calls = mutableListOf<String>()

    override fun translateChapters(chapters: List<KmpChapterModel>, infoModel: KmpInfoModel, pick: Boolean) {
        calls += "translate:" + chapters.joinToString(",") { it.url }
    }

    override fun cancelChapterTranslation(chapter: KmpChapterModel) {
        calls += "cancelTranslate:${chapter.url}"
    }

    override suspend fun chapterOnClick(
        model: KmpChapterModel,
        allChapters: List<KmpChapterModel>,
        infoModel: KmpInfoModel,
        navController: NavigationActions,
        seedColor: Int?,
    ) {
    }

    override fun downloadChapter(
        model: KmpChapterModel,
        allChapters: List<KmpChapterModel>,
        infoModel: KmpInfoModel,
        navController: NavigationActions,
    ) {
    }

    @Composable
    override fun ComposeShimmerItem() {
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    override fun ItemListView(
        list: List<KmpItemModel>,
        favorites: List<DbModel>,
        listState: LazyGridState,
        onLongPress: (KmpItemModel, ComponentState) -> Unit,
        modifier: Modifier,
        paddingValues: PaddingValues,
        onClick: (KmpItemModel) -> Unit,
    ) {
    }

    @Composable
    override fun ProfileIcon(): String = ""
}

class FakeBackgroundWorkHandler : BackgroundWorkHandler {
    override fun localToCloudListener(): Flow<List<WorkInfoKmp>> = flowOf(emptyList())
    override fun cloudToLocalListener(): Flow<List<WorkInfoKmp>> = flowOf(emptyList())
    override fun syncLocalToCloud() {}
    override fun syncCloudToLocal() {}
    override fun setupPeriodicCheckers() {}
    override fun workerInfoFlow(): Flow<List<WorkerInfoModel>> = flowOf(emptyList())
    override fun sourceUpdate() {}
    override fun runNow(workerKey: String): Boolean = false

    override fun cancel(uuid: String) {}
    override fun startBackup(file: PlatformFile, selectedKeys: Set<String>, selectedListIds: Set<String>?) {}
    override fun startRestore(file: PlatformFile, selectedKeys: Set<String>, selectedListIds: Set<String>?) {}
    override fun backupResultsFlow(): Flow<List<ItemResult>> = flowOf(emptyList())
    override fun restoreResultsFlow(): Flow<List<ItemResult>> = flowOf(emptyList())
}

class FakeTranslationModelHandler(
    override val isAvailable: Boolean = true,
    initial: List<TranslationModel> = emptyList(),
    private val deleteError: Exception? = null,
    private val refreshError: Exception? = null,
) : TranslationModelHandler {
    override val models = MutableStateFlow(initial)
    val deleted = mutableListOf<Set<String>>()
    val downloads = mutableListOf<String>()
    val cancelled = mutableListOf<String>()
    @Volatile var refreshCount = 0

    /** When set, the next [refresh] publishes these rows, like a model downloaded elsewhere. */
    @Volatile var onRefresh: List<TranslationModel>? = null

    override suspend fun refresh() {
        refreshCount++
        refreshError?.let { throw it }
        onRefresh?.let { models.value = it }
    }

    override fun download(code: String) {
        downloads += code
    }

    override fun cancelDownload(code: String) {
        cancelled += code
    }

    override suspend fun delete(codes: Set<String>) {
        deleteError?.let { throw it }
        deleted += codes
        models.value = models.value.map {
            if (it.language.code in codes) it.copy(state = ModelState.NotDownloaded) else it
        }
    }
}

class FakeTranslationHandler : TranslationHandler {
    override fun translateDescription(
        textToTranslate: String,
        progress: (Boolean) -> Unit,
        translatedText: (String) -> Unit,
    ) {
        translatedText(textToTranslate)
    }

    override suspend fun translate(textToTranslate: String): String = textToTranslate
    override suspend fun translate(text: String, source: String, target: String): String = text
    override suspend fun detectLanguage(text: String): String? = null
    override fun clear() {}
}

class FakeDownloadStateInterface : DownloadStateInterface {
    override val downloadList: Flow<List<DownloadAndInstallState>> = flowOf(emptyList())
    override fun cancelDownload(id: String) {}
    override fun install(url: String): Flow<DownloadAndInstallStatus> = emptyFlow()
    override fun downloadAndInstall(url: String) {}
    override fun downloadThenInstall(url: String) {}

    val calls = mutableListOf<String>()
    var downloadedFiles = mutableSetOf<String>()
    override fun downloadAndInstallAppUpdate(url: String, targetVersion: String) {
        calls += "download:$url"
    }

    override fun installAppUpdate(url: String, targetVersion: String) {
        calls += "install:$url"
    }

    override fun cancelAppUpdate(url: String) {
        calls += "cancel:$url"
    }

    override fun hasDownloadedFile(url: String): Boolean = url in downloadedFiles
}

class FakeExceptionDao : ExceptionDao {
    val insertedExceptions = mutableListOf<ExceptionItem>()
    override fun getAllExceptions(): Flow<List<ExceptionItem>> = flowOf(insertedExceptions.toList())
    override fun getExceptionCount(): Flow<Int> = flowOf(insertedExceptions.size)
    override suspend fun insertException(model: ExceptionItem) {
        insertedExceptions += model
    }

    override suspend fun deleteException(model: ExceptionItem) {
        insertedExceptions -= model
    }

    override suspend fun deleteAll() {
        insertedExceptions.clear()
    }
}

class FixedClock(var instant: Instant) : Clock {
    override fun now(): Instant = instant
}
