plugins {
    `otaku-multiplatform`
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.compose.compiler)
    id("kotlinx-serialization")
}

kotlin {
    android {
        namespace = "com.programmersbox.novel.shared"
        androidResources {
            enable = true
        }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(libs.kotlinStLib)
            implementation(projects.kmpuiviews.shell)
            implementation(commonLibs.compose.material3)
            //implementation(compose.material3)
            implementation(compose.materialIconsExtended)
            implementation(compose.runtime)
            implementation(compose.ui)
            implementation(compose.foundation)
            implementation(compose.material3AdaptiveNavigationSuite)
            implementation(compose.components.resources)
            implementation(commonLibs.material.kolor)

            implementation(project.dependencies.platform(commonLibs.koin.bom))
            implementation(commonLibs.bundles.koinKmp)

            implementation(projects.favoritesdatabase)
            implementation(projects.datastore)
            implementation(projects.kmpmodels)
            implementation(projects.sourceUtilities.lnreader)
            implementation(commonLibs.bundles.datastoreLibs)
            implementation(commonLibs.ksoup)

            implementation(commonLibs.androidx.navigation3.runtime)
        }

        androidMain.dependencies {
            // How the reader decodes a chapter's images
            implementation(androidLibs.landscapist.bom)
            implementation(androidLibs.landscapistGlide)
            implementation(androidLibs.glide)
        }

        jvmMain.dependencies {
            implementation(compose.desktop.currentOs)
            implementation(desktopLibs.kotlinx.coroutines.swing)
        }

        jvmTest.dependencies {
            implementation(commonLibs.kotlin.test)
            implementation(commonLibs.coroutinesTest)
            implementation(commonLibs.cmp.ui.test)
            implementation(commonLibs.material3.window.size)
            // The version that runs, for ViewModelStore.put
            implementation(commonLibs.lifecycle.viewmodel.compose)
            // Dispatchers.Main on the Swing thread, like Compose UI tests (see SwingMainDispatcherFactory)
            implementation(projects.kmpuiviews.testing)
        }
    }
}