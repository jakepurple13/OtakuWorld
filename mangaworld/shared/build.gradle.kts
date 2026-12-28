plugins {
    `otaku-multiplatform`
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.compose.compiler)
    id("kotlinx-serialization")
}

kotlin {
    jvmToolchain(21)

    android {
        namespace = "com.programmersbox.manga.shared"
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
            implementation(compose.uiUtil)
            implementation(compose.foundation)
            implementation(compose.material3AdaptiveNavigationSuite)
            implementation(commonLibs.material3.window.size)
            implementation(compose.components.resources)
            implementation(commonLibs.material.kolor)

            implementation(project.dependencies.platform(commonLibs.koin.bom))
            implementation(commonLibs.bundles.koinKmp)

            implementation(projects.favoritesdatabase)
            implementation(projects.datastore)
            implementation(projects.datastore.mangasettings)
            implementation(projects.kmpmodels)
            implementation(projects.mangaworld.pagetranslate)
            implementation(commonLibs.bundles.datastoreLibs)

            implementation(commonLibs.androidx.navigation3.runtime)
            implementation(commonLibs.multiplatform.lifecycle.runtime.compose)

            implementation(commonLibs.zoomableModifier)

            implementation(commonLibs.filekit.core)
            implementation(commonLibs.filekit.dialogs.compose)
        }

        androidMain.dependencies {
            implementation(androidLibs.panpf.zoomimage.compose.glide)
            implementation(androidLibs.telephoto.zoomable.image.glide)
            implementation(androidLibs.workRuntime)
        }

        jvmMain.dependencies {
            implementation(compose.desktop.currentOs)
            implementation(desktopLibs.kotlinx.coroutines.swing)
        }

        commonTest.dependencies {
            implementation(kotlin("test"))
        }

        jvmTest.dependencies {
            implementation(commonLibs.coroutinesTest)
            implementation(commonLibs.ktorMock)
            implementation(commonLibs.cmp.ui.test)
            // Dispatchers.Main on the Swing thread, like Compose UI tests (see SwingMainDispatcherFactory)
            implementation(projects.kmpuiviews.testing)
        }
    }
}