plugins {
    `otaku-multiplatform`
    alias(libs.plugins.ksp)
    id("kotlinx-serialization")
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.compose.compiler)
    `otaku-kmpui-module`
}

otakuDependencies {
    androidPackageName = "com.programmersbox.kmpuiviews.feature.settings"
}

kotlin {
    android {
        namespace = "com.programmersbox.kmpuiviews.feature.settings"
    }

    sourceSets {
        commonMain {
            dependencies {
                api(projects.kmpuiviews.designsystem)
                implementation(projects.favoritesdatabase)
                implementation(projects.favoritesdatabase.supabaseIntegration)
                implementation(projects.sharedutils.kmpextensionloader)
                implementation(projects.sharedutils.jsextensionloader)
                implementation(projects.kmpmodels.extensioninterfaces)
                implementation(commonLibs.bundles.datastoreLibs)
                implementation(commonLibs.material3.window.size)
                implementation(commonLibs.material.kolor)
                implementation(commonLibs.filekit.dialogs.compose)
                implementation(commonLibs.reorderable)
                implementation(commonLibs.androidx.navigation3.runtime)
                implementation(commonLibs.cmp.navigationevent.compose)
                implementation(commonLibs.materialAdaptiveCmp)
                implementation(commonLibs.materialAdaptiveLayoutCmp)
                implementation(commonLibs.materialAdaptiveLayoutNavCmp)
                implementation(commonLibs.cmp.material3.adaptive.nav3)
            }
        }

        androidMain {
            dependencies {
                implementation(androidLibs.biometric)
            }
        }

        jvmTest {
            dependencies {
                implementation(commonLibs.ktorMock)
                implementation(commonLibs.koin.test)
                implementation(commonLibs.androidx.room.sqlite)
                implementation(commonLibs.cmp.ui.test)
                implementation(compose.desktop.currentOs)
            }
        }

        val usesJvmMain by creating {
            dependsOn(commonMain.get())
            androidMain.get().dependsOn(this)
            jvmMain.get().dependsOn(this)
        }
    }
}

ksp {
    arg("showcaseModuleId", "kmpuiviews-feature-settings")
}
