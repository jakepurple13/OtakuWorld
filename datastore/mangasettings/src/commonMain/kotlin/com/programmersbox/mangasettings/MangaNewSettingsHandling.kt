package com.programmersbox.mangasettings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.datastore.core.DataStore
import com.programmersbox.datastore.GenericSerializer
import com.programmersbox.datastore.ProtoStoreHandler
import com.programmersbox.datastore.mangasettings.ImageLoaderType
import com.programmersbox.datastore.mangasettings.MangaSettings
import com.programmersbox.datastore.mangasettings.PageIndicatorStyle
import com.programmersbox.datastore.mangasettings.ReaderBarLayout
import com.programmersbox.datastore.mangasettings.ReaderType
import com.programmersbox.datastore.rememberPreference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import okio.BufferedSource

/*val Context.mangaSettings: DataStore<MangaSettings> by dataStore(
    fileName = "MangaSettings",
    serializer = MangaSettingsSerializer
)*/

object MangaNewSettingsSerializer : GenericSerializer<MangaSettings> {
    override val defaultValue: MangaSettings
        get() = MangaSettings(
            pagePadding = 4,
            readerType = ReaderType.List,
            imageLoaderType = ImageLoaderType.Kamel,
            useFlipPager = false,
            allowUserDrawerGesture = false,
            useFloatingReaderBottomBar = false,
            hasMigrated = false,
            includeInsetsForReader = true
        )
    override val parseFrom: (input: BufferedSource) -> MangaSettings get() = MangaSettings.ADAPTER::decode
    override fun encode(t: MangaSettings): ByteArray = t.encode()
}

class MangaNewSettingsHandling(
    val preferences: DataStore<MangaSettings>,
) {
    private val all: Flow<MangaSettings> get() = preferences.data

    val pagePadding = SettingInfo(
        flow = all.map { it.pagePadding },
        updateValue = { copy(pagePadding = it) }
    )

    val readerWidthFraction = SettingInfo(
        flow = all.map { it.readerWidthFraction.takeIf { f -> f > 0f } ?: 1f },
        updateValue = { copy(readerWidthFraction = it) }
    )

    val readerType = SettingInfo(
        flow = all.map { it.readerType },
        updateValue = { copy(readerType = it) }
    )

    @Composable
    fun rememberReaderType() = preferences.rememberPreference(
        key = { it.readerType },
        update = { copy(readerType = it) },
        defaultValue = ReaderType.List
    )

    @Composable
    fun rememberImageLoaderType() = preferences.rememberPreference(
        key = { it.imageLoaderType },
        update = { copy(imageLoaderType = it) },
        defaultValue = ImageLoaderType.Kamel
    )

    @Composable
    fun rememberUserGestureEnabled() = preferences.rememberPreference(
        key = { it.allowUserDrawerGesture },
        update = { copy(allowUserDrawerGesture = it) },
        defaultValue = true
    )

    @Composable
    fun rememberUseFloatingReaderBottomBar() = preferences.rememberPreference(
        key = { it.useFloatingReaderBottomBar },
        update = { copy(useFloatingReaderBottomBar = it) },
        defaultValue = true
    )

    @Composable
    fun rememberPageIndicatorStyle() = preferences.rememberPreference(
        key = { it.pageIndicatorStyle },
        update = { copy(pageIndicatorStyle = it) },
        defaultValue = PageIndicatorStyle.Classic
    )

    @Composable
    fun rememberShowPageNumberInBar() = preferences.rememberPreference(
        key = { !it.hidePageNumberInBar },
        update = { copy(hidePageNumberInBar = !it) },
        defaultValue = true
    )

    fun readerBarLayout(device: ReaderBarDevice): Flow<ReaderBarLayout> =
        all.map { it.readerBarLayout(device) }

    @Composable
    fun rememberReaderBarLayout(device: ReaderBarDevice): State<ReaderBarLayout> =
        readerBarLayout(device).collectAsState(initial = defaultReaderBarLayout(device, hidePages = false))

    suspend fun updateReaderBarLayout(device: ReaderBarDevice, transform: (ReaderBarLayout) -> ReaderBarLayout) {
        preferences.updateData { settings ->
            val updated = transform(settings.readerBarLayout(device))
            when (device) {
                ReaderBarDevice.Phone -> settings.copy(phoneBar = updated)
                ReaderBarDevice.Tablet -> settings.copy(tabletBar = updated)
                ReaderBarDevice.Desktop -> settings.copy(desktopBar = updated)
            }
        }
    }

    val hasMigrated = ProtoStoreHandler(
        preferences = preferences,
        key = { it.hasMigrated },
        update = { copy(hasMigrated = it) },
        defaultValue = false
    )

    @Composable
    fun rememberIncludeInsetsForReader() = preferences.rememberPreference(
        key = { it.includeInsetsForReader },
        update = { copy(includeInsetsForReader = it) },
        defaultValue = true
    )

    inner class SettingInfo<T>(
        val flow: Flow<T>,
        private val updateValue: suspend MangaSettings.(T) -> MangaSettings,
    ) {
        suspend fun updateSetting(value: T) = preferences.updateData { it.updateValue(value) }
    }
}