plugins {
    `otaku-multiplatform`
    alias(libs.plugins.ksp)
    id("kotlinx-serialization")
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.compose.compiler)
    `otaku-kmpui-module`
}

otakuDependencies {
    androidPackageName = "com.programmersbox.kmpuiviews.testing"
}

kotlin {
    android {
        namespace = "com.programmersbox.kmpuiviews.testing"
    }

    sourceSets {
        commonMain {
            dependencies {
                api(commonLibs.kotlin.test)
            }
        }

        jvmMain {
            dependencies {
                // Same libraries core's jvmTest uses; the fakes and every module's tests build on them
                api(commonLibs.ktorMock)
                api(commonLibs.turbine)
                api(commonLibs.koin.test)
                api(commonLibs.androidx.room.sqlite)
                api(project.dependencies.platform(commonLibs.supabase.bom))
                api(commonLibs.supabase.auth)
                api(commonLibs.zipline)
                api(commonLibs.cmp.ui.test)
                api(compose.desktop.currentOs)
                // SwingMainDispatcherFactory: Dispatchers.Main on the Swing thread in tests
                implementation(desktopLibs.kotlinx.coroutines.swing)
                api(projects.favoritesdatabase)
                api(projects.favoritesdatabase.supabaseIntegration)
                api(commonLibs.roomRuntime)
                api(commonLibs.bundles.datastoreLibs)
            }
        }
    }
}
