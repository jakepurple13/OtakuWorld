package com.programmersbox.datastore

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.datastore.core.DataStore
import androidx.datastore.core.IOException
import androidx.datastore.core.okio.OkioSerializer
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.BufferedSink
import okio.BufferedSource

interface GenericSerializer<MessageType> : OkioSerializer<MessageType> {

    /**
     * Call MessageType::parseFrom here!
     */
    val parseFrom: (input: BufferedSource) -> MessageType

    override suspend fun readFrom(source: BufferedSource): MessageType {
        return withContext(Dispatchers.IO) {
            try {
                return@withContext parseFrom(source)
            } catch (exception: IOException) {
                throw Exception(exception.message ?: "Serialization Exception")
            }
        }
    }

    override suspend fun writeTo(t: MessageType, sink: BufferedSink) {
        withContext(Dispatchers.IO) { sink.write(encode(t)) }
    }

    fun encode(t: MessageType): ByteArray
}

class SettingsSerializer : GenericSerializer<Settings> {
    override val defaultValue: Settings
        get() = Settings(
            batteryPercent = 20,
            historySave = 50,
            shareChapter = true,
            showAll = true,
            shouldCheckUpdate = true,
            themeSetting = SystemThemeMode.FollowSystem,
            showListDetail = true,
            showDownload = true,
            amoledMode = false,
            usePalette = true,
            showBlur = true,
            showExpressiveness = true,
            notifyOnReboot = true,
            hasMigrated = false,
            multipleActions = MiddleMultipleActions(
                startAction = MiddleNavigationAction.Favorites,
                endAction = MiddleNavigationAction.Notifications,
            ),
            mediaCheckerSettings = defaultMediaCheckerSettings,
            colorBlindnessType = ColorBlindnessType.None,
            detailsChapterSwipeBehavior = defaultDetailsChapterSwipeBehavior,
            useProgressive = true,
            blurType = BlurType.Regular,
            liquidGlassBlurAmount = 10f,
            liquidGlassRefractionHeight = 10f,
            liquidGlassRefractionAmount = 10f,
            liquidGlassDepthEffect = true,
            liquidGlassChromaticAberration = true,
            blurKind = BlurKind.Haze
        )

    override val parseFrom: (input: BufferedSource) -> Settings get() = Settings.ADAPTER::decode

    override fun encode(t: Settings): ByteArray = t.encode()

    companion object {
        val defaultMediaCheckerSettings = MediaCheckerSettings(
            shouldRun = true,
            networkType = MediaCheckerNetworkType.Connected,
            requiresCharging = false,
            requiresBatteryNotLow = false,
            interval = 1,
        )

        val defaultDetailsChapterSwipeBehavior = DetailsChapterSwipeBehaviorHandle(
            detailsChapterSwipeBehaviorEndToStart = DetailsChapterSwipeBehavior.Read,
            detailsChapterSwipeBehaviorStartToEnd = DetailsChapterSwipeBehavior.MarkAsRead,
        )
    }
}

class NewSettingsHandling(
    val preferences: DataStore<Settings>,
) {
    private val all: Flow<Settings> get() = preferences.data

    @Composable
    fun rememberSystemThemeMode() = preferences.rememberPreference(
        key = { it.themeSetting },
        update = { copy(themeSetting = it) },
        defaultValue = SystemThemeMode.FollowSystem
    )

    val batteryPercent = ProtoStoreHandler(
        preferences = preferences,
        key = { it.batteryPercent },
        update = { copy(batteryPercent = it) },
        defaultValue = 20
    )

    val notifyOnReboot = ProtoStoreHandler(
        preferences = preferences,
        key = { it.notifyOnReboot },
        update = { copy(notifyOnReboot = it) },
        defaultValue = true
    )

    val detailsErrorAutoSearch = ProtoStoreHandler(
        preferences = preferences,
        key = { it.detailsErrorAutoSearch },
        update = { copy(detailsErrorAutoSearch = it) },
        defaultValue = false
    )

    @Composable
    fun rememberShareChapter() = preferences.rememberPreference(
        key = { it.shareChapter },
        update = { copy(shareChapter = it) },
        defaultValue = true
    )

    val notificationSortBy = ProtoStoreHandler(
        preferences = preferences,
        key = { it.notificationSortBy },
        update = { copy(notificationSortBy = it) },
        defaultValue = NotificationSortBy.Date
    )

    @Composable
    fun rememberShowListDetail() = preferences.rememberPreference(
        key = { it.showListDetail },
        update = { copy(showListDetail = it) },
        defaultValue = true
    )

    val customUrls = all.map { it.customUrls }

    suspend fun addCustomUrl(url: String) = preferences.updateData {
        it.copy(customUrls = it.customUrls + url)
    }

    suspend fun removeCustomUrl(url: String) = preferences.updateData {
        val l = it.customUrls.toMutableList()
        l.remove(url)
        it.copy(customUrls = l)
    }

    val trustedMihonExtensions = all.map { it.trustedMihonExtensions }

    suspend fun addTrustedMihonExtension(id: String) = preferences.updateData {
        if (id in it.trustedMihonExtensions) it else it.copy(trustedMihonExtensions = it.trustedMihonExtensions + id)
    }

    val trustedAniyomiExtensions = all.map { it.trustedAniyomiExtensions }

    suspend fun addTrustedAniyomiExtension(id: String) = preferences.updateData {
        if (id in it.trustedAniyomiExtensions) it else it.copy(trustedAniyomiExtensions = it.trustedAniyomiExtensions + id)
    }

    val trustedCloudstreamRepos = all.map { it.trustedCloudstreamRepos }

    suspend fun addTrustedCloudstreamRepo(url: String) = preferences.updateData {
        if (url in it.trustedCloudstreamRepos) it else it.copy(trustedCloudstreamRepos = it.trustedCloudstreamRepos + url)
    }

    val trustedLnReaderRepos = all.map { it.trustedLnReaderRepos }

    suspend fun addTrustedLnReaderRepo(key: String) = preferences.updateData {
        if (key in it.trustedLnReaderRepos) it else it.copy(trustedLnReaderRepos = it.trustedLnReaderRepos + key)
    }

    val globalSearchLanguages = all.map { it.globalSearchLanguages }

    suspend fun setGlobalSearchLanguages(languages: List<String>) = preferences.updateData {
        it.copy(globalSearchLanguages = languages)
    }

    val globalSearchLanguageOverrides = all.map { it.globalSearchLanguageOverrides }

    /** A null [override] removes it, so the extension goes back to the default languages. */
    suspend fun setGlobalSearchLanguageOverride(packageName: String, override: GlobalSearchLanguageOverride?) =
        preferences.updateData {
            it.copy(
                globalSearchLanguageOverrides = if (override == null) {
                    it.globalSearchLanguageOverrides - packageName
                } else {
                    it.globalSearchLanguageOverrides + (packageName to override)
                }
            )
        }

    val sourceLanguageOrder = all.map { it.sourceLanguageOrder }

    suspend fun setSourceLanguageOrder(languages: List<String>) = preferences.updateData {
        it.copy(sourceLanguageOrder = languages)
    }

    val sourceLanguageOrderOverrides = all.map { it.sourceLanguageOrderOverrides }

    /** A null [order] removes it, so the extension goes back to the default order. */
    suspend fun setSourceLanguageOrderOverride(packageName: String, order: SourceLanguageOrder?) =
        preferences.updateData {
            it.copy(
                sourceLanguageOrderOverrides = if (order == null) {
                    it.sourceLanguageOrderOverrides - packageName
                } else {
                    it.sourceLanguageOrderOverrides + (packageName to order)
                }
            )
        }

    val translationTargetLanguage = ProtoStoreHandler(
        preferences = preferences,
        key = { it.translationTargetLanguage.ifBlank { "en" } },
        update = { copy(translationTargetLanguage = it) },
        defaultValue = "en"
    )

    val chapterLanguageMode = ProtoStoreHandler(
        preferences = preferences,
        key = { it.chapterLanguageMode },
        update = { copy(chapterLanguageMode = it) },
        defaultValue = ChapterLanguageMode.HoldToPick
    )

    val translationLastUsed = ProtoStoreHandler(
        preferences = preferences,
        key = { it.translationLastUsed },
        update = { copy(translationLastUsed = it) },
        defaultValue = emptyMap()
    )

    val markReadOnDownload = ProtoStoreHandler(
        preferences = preferences,
        key = { it.markReadOnDownload },
        update = { copy(markReadOnDownload = it) },
        defaultValue = false
    )

    @Composable
    fun rememberShowDownload() = preferences.rememberPreference(
        key = { it.showDownload },
        update = { copy(showDownload = it) },
        defaultValue = false
    )

    @Composable
    fun rememberIsAmoledMode() = preferences.rememberPreference(
        key = { it.amoledMode },
        update = { copy(amoledMode = it) },
        defaultValue = true
    )

    @Composable
    fun rememberUsePalette() = preferences.rememberPreference(
        key = { it.usePalette },
        update = { copy(usePalette = it) },
        defaultValue = true
    )

    @Composable
    fun rememberShowBlur() = preferences.rememberPreference(
        key = { it.showBlur },
        update = { copy(showBlur = it) },
        defaultValue = true
    )

    @Composable
    fun rememberFavoritesGridView() = preferences.rememberPreference(
        key = { it.favoritesGridView },
        update = { copy(favoritesGridView = it) },
        defaultValue = false
    )

    @Composable
    fun rememberFavoritesOpenLibrary() = preferences.rememberPreference(
        key = { it.favoritesOpenLibrary },
        update = { copy(favoritesOpenLibrary = it) },
        defaultValue = false
    )

    @Composable
    fun rememberGridChoice() = preferences.rememberPreference(
        key = { it.gridChoice },
        update = { copy(gridChoice = it) },
        defaultValue = GridChoice.FullAdaptive
    )

    @Composable
    fun rememberThemeColor() = preferences.rememberPreference(
        key = { it.themeColor },
        update = { copy(themeColor = it) },
        defaultValue = ThemeColor.Dynamic
    )

    @Composable
    fun rememberScreensaverType() = preferences.rememberPreference(
        key = { it.screensaverType },
        update = { copy(screensaverType = it) },
        defaultValue = ScreensaverType.Dashboard
    )

    @Composable
    fun rememberShowExpressiveness() = preferences.rememberPreference(
        key = { it.showExpressiveness },
        update = { copy(showExpressiveness = it) },
        defaultValue = true
    )

    @Composable
    fun rememberMiddleNavigationAction() = preferences.rememberPreference(
        key = { it.middleNavigationAction.orFavorites() },
        update = { copy(middleNavigationAction = it) },
        defaultValue = MiddleNavigationAction.Favorites,
    )

    @Composable
    fun rememberMiddleMultipleActions() = preferences.rememberPreference(
        key = { it.multipleActions?.withoutAll() },
        update = { copy(multipleActions = it) },
        defaultValue = MiddleMultipleActions(
            startAction = MiddleNavigationAction.Favorites,
            endAction = MiddleNavigationAction.Notifications
        )
    )

    @Composable
    fun rememberColorBlindType() = preferences.rememberPreference(
        key = { it.colorBlindnessType },
        update = { copy(colorBlindnessType = it) },
        defaultValue = ColorBlindnessType.None
    )

    @Composable
    fun rememberColorVisionStrength() = preferences.rememberPreference(
        key = { it.colorVisionStrength ?: COLOR_VISION_STRENGTH_DEFAULT },
        update = { copy(colorVisionStrength = it) },
        defaultValue = COLOR_VISION_STRENGTH_DEFAULT
    )

    @Composable
    fun rememberColorVisionMode() = preferences.rememberPreference(
        key = { it.colorVisionMode },
        update = { copy(colorVisionMode = it) },
        defaultValue = ColorVisionMode.Correct
    )

    val hasMigrated = ProtoStoreHandler(
        preferences = preferences,
        key = { it.hasMigrated },
        update = { copy(hasMigrated = it) },
        defaultValue = false
    )

    val mediaCheckerSettings = ProtoStoreHandler(
        preferences = preferences,
        key = { it.mediaCheckerSettings ?: SettingsSerializer.defaultMediaCheckerSettings },
        update = { copy(mediaCheckerSettings = it) },
        defaultValue = SettingsSerializer.defaultMediaCheckerSettings
    )

    val detailsChapterSwipeBehavior = ProtoStoreHandler(
        preferences = preferences,
        key = { it.detailsChapterSwipeBehavior ?: SettingsSerializer.defaultDetailsChapterSwipeBehavior },
        update = { copy(detailsChapterSwipeBehavior = it) },
        defaultValue = SettingsSerializer.defaultDetailsChapterSwipeBehavior
    )

    @Composable
    fun rememberUseProgressive() = preferences.rememberPreference(
        key = { it.useProgressive ?: true },
        update = { copy(useProgressive = it) },
        defaultValue = true
    )

    @Composable
    fun rememberBlurType() = preferences.rememberPreference(
        key = { it.blurType ?: BlurType.Regular },
        update = { copy(blurType = it) },
        defaultValue = BlurType.Regular
    )

    @Composable
    fun rememberLiquidGlassBlurAmount() = preferences.rememberPreference(
        key = { it.liquidGlassBlurAmount ?: 10f },
        update = { copy(liquidGlassBlurAmount = it) },
        defaultValue = 10f
    )

    @Composable
    fun rememberLiquidGlassRefractionHeight() = preferences.rememberPreference(
        key = { it.liquidGlassRefractionHeight ?: 10f },
        update = { copy(liquidGlassRefractionHeight = it) },
        defaultValue = 10f
    )

    @Composable
    fun rememberLiquidGlassRefractionAmount() = preferences.rememberPreference(
        key = { it.liquidGlassRefractionAmount ?: 10f },
        update = { copy(liquidGlassRefractionAmount = it) },
        defaultValue = 10f
    )

    @Composable
    fun rememberLiquidGlassDepthEffect() = preferences.rememberPreference(
        key = { it.liquidGlassDepthEffect ?: true },
        update = { copy(liquidGlassDepthEffect = it) },
        defaultValue = true
    )

    @Composable
    fun rememberLiquidGlassChromaticAberration() = preferences.rememberPreference(
        key = { it.liquidGlassChromaticAberration ?: true },
        update = { copy(liquidGlassChromaticAberration = it) },
        defaultValue = true
    )

    @Composable
    fun rememberBlurKind() = preferences.rememberPreference(
        key = { it.blurKind ?: BlurKind.Haze },
        update = { copy(blurKind = it) },
        defaultValue = BlurKind.Haze
    )

    @Composable
    fun rememberNativeBlurProgressive() = preferences.rememberPreference(
        key = { it.nativeBlurProgressive ?: NATIVE_BLUR_PROGRESSIVE_DEFAULT },
        update = { copy(nativeBlurProgressive = it) },
        defaultValue = NATIVE_BLUR_PROGRESSIVE_DEFAULT
    )

    @Composable
    fun rememberNativeBlurRadius() = preferences.rememberPreference(
        key = { it.nativeBlurRadius ?: NATIVE_BLUR_RADIUS_DEFAULT },
        update = { copy(nativeBlurRadius = it) },
        defaultValue = NATIVE_BLUR_RADIUS_DEFAULT
    )

    @Composable
    fun rememberNativeBlurFade() = preferences.rememberPreference(
        key = { it.nativeBlurFade ?: NATIVE_BLUR_FADE_DEFAULT },
        update = { copy(nativeBlurFade = it) },
        defaultValue = NATIVE_BLUR_FADE_DEFAULT
    )

    @Composable
    fun rememberNativeBlurTint() = preferences.rememberPreference(
        key = { it.nativeBlurTint ?: NATIVE_BLUR_TINT_DEFAULT },
        update = { copy(nativeBlurTint = it) },
        defaultValue = NATIVE_BLUR_TINT_DEFAULT
    )

    companion object {
        const val NATIVE_BLUR_PROGRESSIVE_DEFAULT = true
        const val NATIVE_BLUR_RADIUS_DEFAULT = 24f
        const val NATIVE_BLUR_FADE_DEFAULT = 0.5f
        const val NATIVE_BLUR_TINT_DEFAULT = 0.35f
        const val COLOR_VISION_STRENGTH_DEFAULT = 0.7f
    }
}

@Composable
fun <T, DS, MessageType> DS.rememberPreference(
    key: (MessageType) -> T,
    update: MessageType.(T) -> MessageType,
    defaultValue: T,
): MutableState<T> where DS : DataStore<MessageType> {
    val coroutineScope = rememberCoroutineScope()
    val state by remember { data.map(key) }.collectAsStateWithLifecycle(initialValue = defaultValue)

    return remember(state) {
        object : MutableState<T> {
            override var value: T
                get() = state
                set(value) {
                    coroutineScope.launch {
                        updateData { it.update(value) }
                    }
                }

            override fun component1() = value
            override fun component2(): (T) -> Unit = { value = it }
        }
    }
}

class ProtoStoreHandler<T, DS, MessageType>(
    private val preferences: DS,
    private val key: (MessageType) -> T,
    private val update: MessageType.(T) -> MessageType,
    private val defaultValue: T,
) where DS : DataStore<MessageType> {

    fun asFlow() = preferences.data.map { key(it) }

    suspend fun get() = asFlow().firstOrNull() ?: defaultValue

    suspend fun set(value: T) {
        preferences.updateData { it.update(value) }
    }

    @Composable
    fun rememberPreference(): MutableState<T> {
        val coroutineScope = rememberCoroutineScope()
        val state by remember { preferences.data.map(key) }
            .collectAsStateWithLifecycle(initialValue = defaultValue)

        return remember(state) {
            object : MutableState<T> {
                override var value: T
                    get() = state
                    set(value) {
                        coroutineScope.launch {
                            this@ProtoStoreHandler.set(value)
                        }
                    }

                override fun component1() = value
                override fun component2(): (T) -> Unit = { value = it }
            }
        }
    }
}