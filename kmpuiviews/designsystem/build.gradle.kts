plugins {
    `otaku-multiplatform`
    alias(libs.plugins.ksp)
    id("kotlinx-serialization")
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.compose.compiler)
    `otaku-kmpui-module`
}

otakuDependencies {
    androidPackageName = "com.programmersbox.kmpuiviews.designsystem"
}

kotlin {
    android {
        namespace = "com.programmersbox.kmpuiviews.designsystem"
    }

    sourceSets {
        commonMain {
            dependencies {
                implementation(projects.favoritesdatabase)
                implementation(commonLibs.bundles.datastoreLibs)
                implementation(commonLibs.material.kolor)
                implementation(commonLibs.kmpalette.core)
                implementation(commonLibs.dragselect)
                implementation(commonLibs.constraintlayout.compose.multiplatform)
                implementation(commonLibs.qrose)
                implementation(commonLibs.multiplatform.lifecycle.runtime.compose)
                implementation(commonLibs.cmp.navigationevent.compose)
                implementation(commonLibs.androidx.navigation3.runtime)
                implementation(commonLibs.material3.window.size)
            }
        }

        jvmTest {
            dependencies {
                implementation(commonLibs.cmp.ui.test)
                implementation(compose.desktop.currentOs)
            }
        }

        val skikoMain by creating {
            dependsOn(commonMain.get())
            jvmMain.get().dependsOn(this)
            iosMain.get().dependsOn(this)
        }
    }
}

ksp {
    arg("showcaseModuleId", "kmpuiviews-designsystem")
}
