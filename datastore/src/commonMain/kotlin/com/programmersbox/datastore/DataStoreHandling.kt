package com.programmersbox.datastore

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

class DataStoreHandling {

    val currentService = DataStoreHandlerNullable(
        key = stringPreferencesKey("currentService"),
    )

    val shouldCheck = DataStoreHandler(
        key = booleanPreferencesKey("shouldCheckUpdate"),
        defaultValue = true
    )

    val historySave = DataStoreHandler(
        key = intPreferencesKey("history_save"),
        defaultValue = 50
    )

    @OptIn(ExperimentalTime::class)
    val updateCheckingStart = DataStoreHandler(
        key = longPreferencesKey("lastUpdateCheckStart"),
        defaultValue = Clock.System.now().toEpochMilliseconds()
    )

    @OptIn(ExperimentalTime::class)
    val updateCheckingEnd = DataStoreHandler(
        key = longPreferencesKey("lastUpdateCheckEnd"),
        defaultValue = Clock.System.now().toEpochMilliseconds()
    )

    val lastWorkRunPrune = DataStoreHandler(
        key = longPreferencesKey("lastWorkRunPrune"),
        defaultValue = 0L
    )

    val lastUpdateCheckReport = DataStoreHandler(
        key = stringPreferencesKey("lastUpdateCheckReport"),
        defaultValue = ""
    )

    /** Opt-out for usage analytics; only shown in builds with a telemetry backend. */
    val shareUsageAnalytics = DataStoreHandler(
        key = booleanPreferencesKey("shareUsageAnalytics"),
        defaultValue = true,
    )

    /** Opt-out for crash reports; Crashlytics applies a change on the next app start. */
    val sendCrashReports = DataStoreHandler(
        key = booleanPreferencesKey("sendCrashReports"),
        defaultValue = true,
    )

    val floatingNavigation = DataStoreHandler(
        key = booleanPreferencesKey("floatingNavigation"),
        defaultValue = true
    )

    val updateHourCheck = DataStoreHandler(
        key = longPreferencesKey("updateHourCheck"),
        defaultValue = 1
    )

    // Catch up deck: true makes swipe left delete, false (default) makes it skip.
    val catchUpSwipeDeletes = DataStoreHandler(
        key = booleanPreferencesKey("catchUpSwipeDeletes"),
        defaultValue = false
    )

    val hasGoneThroughOnboarding = DataStoreHandler(
        key = booleanPreferencesKey("hasGoneThroughOnboarding"),
        defaultValue = false
    )

    /** AnimeWorld TV: its setup has begun, and wasn't finished or skipped yet. Whatever a restore says then, the setup isn't over. */
    val tvSetupStarted = DataStoreHandler(
        key = booleanPreferencesKey(TV_SETUP_STARTED),
        defaultValue = false
    )

    /** AnimeWorld TV: both in one edit, so that the setup is either over or not. */
    suspend fun endTvSetup() {
        otakuDataStore.edit {
            it[hasGoneThroughOnboarding.key] = true
            it.remove(tvSetupStarted.key)
        }
    }

    val hasMigrated = DataStoreHandler(
        key = booleanPreferencesKey("hasMigrated"),
        defaultValue = false
    )

    val timeSpentDoing = DataStoreHandler(
        key = longPreferencesKey("timeSpentDoing"),
        defaultValue = 0
    )

    val jsExtensionUpdateMode = DataStoreHandler(
        key = intPreferencesKey("jsExtensionUpdateMode"),
        defaultValue = 1 // ExtensionUpdateMode.NOTIFY.ordinal
    )

    val dailyOverviewEnabled = DataStoreHandler(
        key = booleanPreferencesKey("dailyOverviewEnabled"),
        defaultValue = true
    )

    val dailyOverviewNotify = DataStoreHandler(
        key = booleanPreferencesKey("dailyOverviewNotify"),
        defaultValue = false
    )

    val dailyOverviewTime = DataStoreHandler(
        key = intPreferencesKey("dailyOverviewTime"),
        defaultValue = 480 // minutes of day
    )

    val dailyOverviewSkipQuiet = DataStoreHandler(
        key = booleanPreferencesKey("dailyOverviewSkipQuiet"),
        defaultValue = true
    )

    val novelChapterRecap = DataStoreHandler(
        key = booleanPreferencesKey("novelChapterRecap"),
        defaultValue = true
    )

    val dailyOverviewEngine = DataStoreHandler(
        key = stringPreferencesKey("dailyOverviewEngine"),
        defaultValue = "Automatic"
    )

    val aiEnabled = DataStoreHandler(
        key = booleanPreferencesKey("aiEnabled"),
        defaultValue = true
    )

    val aiEnginePreference = DataStoreHandler(
        key = stringPreferencesKey("aiEnginePreference"),
        defaultValue = "Automatic"
    )

    /** The picked model's name on Android. Empty means the first ready one. */
    val aiModel = DataStoreHandler(
        key = stringPreferencesKey(AI_MODEL),
        defaultValue = ""
    )

    /** File name of the user's own model. */
    val aiOwnModelFile = DataStoreHandler(
        key = stringPreferencesKey(AI_OWN_MODEL_FILE),
        defaultValue = ""
    )

    /** True once the model files from older versions were moved over and the Gemma ones deleted. Never set back. */
    val aiGemmaFilesDeleted = DataStoreHandler(
        key = booleanPreferencesKey(AI_GEMMA_FILES_DELETED),
        defaultValue = false
    )

    /** The model desktop AI runs through Ollama. Separate from translation's model. */
    val aiOllamaModel = DataStoreHandler(
        key = stringPreferencesKey("aiOllamaModel"),
        defaultValue = ""
    )

    /** Names of AI features the user turned off. Stored as the off set so new features start on. */
    val aiDisabledFeatures = DataStoreHandler(
        key = stringSetPreferencesKey("aiDisabledFeatures"),
        defaultValue = emptySet()
    )

    /** AI messages waiting to be shown, one JSON object each. */
    val aiNotices = DataStoreHandler(
        key = stringSetPreferencesKey("aiNotices"),
        defaultValue = emptySet()
    )

    val dailyOverviewCache = DataStoreHandler(
        key = stringPreferencesKey("dailyOverviewCache"),
        defaultValue = ""
    )

    val skippedUpdateVersion = DataStoreHandler(
        key = stringPreferencesKey("skippedUpdateVersion"),
        defaultValue = ""
    )

    val updateSnoozedUntil = DataStoreHandler(
        key = longPreferencesKey("updateSnoozedUntil"),
        defaultValue = 0L
    )

    /** -1 means unset (fresh install). */
    val lastSeenVersionCode = DataStoreHandler(
        key = longPreferencesKey("lastSeenVersionCode"),
        defaultValue = -1L
    )

    /** AnimeWorld TV: whether the next episode plays by itself after this one. */
    val autoplayNextEpisode = DataStoreHandler(
        key = booleanPreferencesKey("autoplayNextEpisode"),
        defaultValue = true
    )

    /** AnimeWorld TV: the drive that downloads go to, by its UUID. Empty for the TV's own storage. */
    val tvDownloadDrive = DataStoreHandler(
        key = stringPreferencesKey(TV_DOWNLOAD_DRIVE),
        defaultValue = ""
    )

    companion object {
        private const val TV_DOWNLOAD_DRIVE = "tvDownloadDrive"

        /** AnimeWorld TV: how it looks. The values are in its module. */
        const val TV_THEME_COLOR = "tvThemeColor"
        const val TV_CUSTOM_COLOR = "tvCustomColor"
        const val TV_CARD_SIZE = "tvCardSize"
        const val TV_SETUP_STARTED = "tvSetupStarted"
        private const val AI_MODEL = "aiModel"
        private const val AI_OWN_MODEL_FILE = "aiOwnModelFile"
        private const val AI_GEMMA_FILES_DELETED = "aiGemmaFilesDeleted"

        /** Settings about the model files, drives and screen of this device. They mean nothing on another one, so backups skip them. */
        val deviceOnlyKeys = setOf(
            AI_MODEL, AI_OWN_MODEL_FILE, AI_GEMMA_FILES_DELETED, TV_DOWNLOAD_DRIVE,
            TV_THEME_COLOR, TV_CUSTOM_COLOR, TV_CARD_SIZE, TV_SETUP_STARTED,
        )
    }
}
