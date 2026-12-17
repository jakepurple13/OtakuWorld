package com.programmersbox.kmpuiviews.di

import ca.gosyer.appdirs.AppDirs
import com.programmersbox.kmpuiviews.releasenotes.ReleaseNotesRepository
import com.programmersbox.kmpuiviews.repository.BackgroundWorkHandlerImpl
import com.programmersbox.kmpuiviews.repository.WorkRunHistory
import com.programmersbox.datastore.DataStoreSettings
import org.koin.dsl.koinApplication
import java.io.File
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertNotNull

class HeadlessKoinTest {

    @Test
    fun headlessScheduleProcessResolvesReleaseNotesTaskDependencies() {
        val appDirs = AppDirs { appName = "HeadlessKoinTest-${UUID.randomUUID()}"; appAuthor = "test" }
        // desktopSetup does this before the headless check, and WorkRunHistory needs it
        DataStoreSettings { File(appDirs.getUserDataDir(), it).absolutePath }
        val koin = koinApplication {
            modules(BackgroundWorkHandlerImpl.headlessModules(appDirs, kmpModule))
        }.koin
        assertNotNull(koin.get<ReleaseNotesRepository>())
        assertNotNull(koin.get<WorkRunHistory>())
        koin.close()
    }
}
