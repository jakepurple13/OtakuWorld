package com.programmersbox.kmpmodels

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.serialization.Serializable

/** What [KmpApiService.allList] holds compared to [KmpApiService.recent]. */
enum class SecondList { Popular, All, SameAsRecent }

interface KmpApiService {
    val baseUrl: String
    val websiteUrl: String get() = baseUrl
    val canScroll: Boolean get() = false
    val canScrollAll: Boolean get() = canScroll
    val canPlay: Boolean get() = true
    val canDownload: Boolean get() = true
    val canCast: Boolean get() = true
    val notWorking: Boolean get() = false
    val secondList: SecondList get() = SecondList.All
    fun getRecentFlow(page: Int = 1): Flow<List<KmpItemModel>> = flow { emit(recent(page)) }.dispatchIo()
    suspend fun recent(page: Int = 1): List<KmpItemModel> = emptyList()

    fun getListFlow(page: Int = 1): Flow<List<KmpItemModel>> = flow { emit(allList(page)) }.dispatchIo()
    suspend fun allList(page: Int = 1): List<KmpItemModel> = emptyList()

    fun getItemInfoFlow(model: KmpItemModel): Flow<Result<KmpInfoModel>> = flow {
        emit(
            try {
                Result.success(itemInfo(model))
            } catch (e: Exception) {
                e.printStackTrace()
                Result.failure(e)
            }
        )
    }
        .dispatchIo()

    suspend fun itemInfo(model: KmpItemModel): KmpInfoModel = error("Need to create an itemInfo")

    suspend fun search(searchText: CharSequence, page: Int = 1, list: List<KmpItemModel>): List<KmpItemModel> =
        list.filter { it.title.contains(searchText, true) }

    fun searchListFlow(searchText: CharSequence, page: Int = 1, list: List<KmpItemModel>): Flow<List<KmpItemModel>> =
        flow { emit(search(searchText, page, list)) }

    fun searchSourceList(searchText: CharSequence, page: Int = 1, list: List<KmpItemModel>): Flow<List<KmpItemModel>> = flow {
        if (searchText.isBlank()) throw Exception("No search necessary")
        emitAll(searchListFlow(searchText, page, list))
    }
        .dispatchIo()
        .catch {
            it.printStackTrace()
            emitAll(flow { emit(list.filter { s -> s.title.contains(searchText, true) }) })
        }

    fun getChapterInfoFlow(chapterModel: KmpChapterModel): Flow<List<KmpStorage>> = flow { emit(chapterInfo(chapterModel)) }
        .catch {
            it.printStackTrace()
            emit(emptyList())
        }
        .dispatchIo()

    suspend fun chapterInfo(chapterModel: KmpChapterModel): List<KmpStorage> = emptyList()

    /** Resolves a lazily-described stream into a playable one. Default: already resolved. */
    suspend fun resolve(storage: KmpStorage): KmpStorage = storage

    fun getSourceByUrlFlow(url: String): Flow<KmpItemModel> = flow { emit(sourceByUrl(url)) }
        .dispatchIo()
        .catch {
            it.printStackTrace()
            emit(KmpItemModel("", "", url, "", this@KmpApiService))
        }

    suspend fun sourceByUrl(url: String): KmpItemModel = error("Not setup")

    val serviceName: String get() = this::class.simpleName!!

    /** Human-readable name for display only. Never use as a key; use [serviceName] for lookups and persistence. */
    val displayName: String get() = serviceName

    /** Language code of the content (e.g. "en", "pt-BR", or "all" for multi-language); null when unknown. */
    val language: String? get() = null

    fun <T> Flow<List<T>>.dispatchIoAndCatchList() = this
        .dispatchIo()
        .catch {
            it.printStackTrace()
            emit(emptyList())
        }

    fun <T> Flow<T>.dispatchIo() = this.flowOn(Dispatchers.IO)
}

interface KmpApiServicesCatalog {
    fun createSources(): List<KmpApiService>
    val name: String
}

interface KmpExternalApiServicesCatalog : KmpApiServicesCatalog {
    suspend fun initialize()

    fun getSources(): List<KmpSourceInformation>
    override fun createSources(): List<KmpApiService> = getSources().map { it.apiService }

    val hasRemoteSources: Boolean
    suspend fun getRemoteSources(): List<KmpRemoteSources> = emptyList()

    fun shouldReload(packageName: String): Boolean = false
}

interface KmpExternalCustomApiServicesCatalog : KmpApiServicesCatalog {

    suspend fun initialize()

    fun getSources(): List<KmpSourceInformation>
    override fun createSources(): List<KmpApiService> = getSources().map { it.apiService }

    val hasRemoteSources: Boolean

    fun shouldReload(packageName: String): Boolean = false

    suspend fun getRemoteSources(customUrls: List<String>): List<KmpRemoteSources> = emptyList()

    suspend fun checkRepo(url: String): RepoCheck = try {
        getRemoteSources(listOf(url)).let { if (it.isEmpty()) RepoCheck.NotThisFormat else RepoCheck.Found("", it) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        RepoCheck.Failed(e.message ?: "Unknown error")
    }

    suspend fun install(remote: KmpRemoteSources): Boolean = false

    suspend fun uninstall(source: KmpSourceInformation): Boolean = false
}

@Serializable
data class KmpRemoteSources(
    val name: String,
    val packageName: String,
    val version: String,
    val iconUrl: String,
    val downloadLink: String,
    val sources: List<KmpSources>,
    val lang: String = "",
    val nsfw: Boolean = false,
)

@Serializable
data class KmpSources(
    val name: String,
    val baseUrl: String,
    val version: String,
)

@Serializable
data class KmpSourceInformation(
    val apiService: KmpApiService,
    val name: String,
    val icon: Int?,
    val packageName: String,
    val catalog: KmpApiServicesCatalog? = null,
    /** The installed version, from a catalog whose sources are not packages. Null when the app has to look it up. */
    val version: String? = null,
)

/** A source that exposes a settings screen (e.g. Mihon ConfigurableSource). */
interface KmpConfigurableApiService : KmpApiService

/** Placeholder for an installed extension that was not loaded (untrusted, unsupported, or failed). */
interface KmpUntrustedApiService : KmpApiService {
    val reason: String
    val canTrust: Boolean

    /** Asked before [trust]. Null when one tap is enough. */
    val trustQuestion: KmpTrustQuestion? get() = null

    /** True when nothing is wrong and [reason] is only shown until the extension is ready. */
    val isChecking: Boolean get() = false
    suspend fun trust()
}

data class KmpTrustQuestion(val title: String, val text: String)

/** Catalogs that an app registers natively (in-process) rather than through an extension APK. */
class NativeCatalogs(val catalogs: List<KmpExternalCustomApiServicesCatalog>)
