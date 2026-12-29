plugins {
    id("kotlin-multiplatform")
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.compose.compiler)
}

compose.resources {
    packageOfResClass = "com.programmersbox.manga.ios"
    // The default only looks for the resources library in commonMain, and this module has only iosMain.
    generateResClass = always
}

otakuIosApp(framework = "MangaWorldKit", bundleId = "com.programmersbox.mangaworld.kit")

kotlin {
    sourceSets {
        iosMain.dependencies {
            implementation(projects.kmpuiviews.shell)
            implementation(projects.mangaworld.shared)
            implementation(projects.datastore)
            implementation(projects.datastore.mangasettings)
            implementation(projects.favoritesdatabase)
            implementation(projects.kmpmodels)
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.components.resources)

            implementation(project.dependencies.platform(commonLibs.koin.bom))
            implementation(commonLibs.bundles.koinKmp)
            implementation(commonLibs.bundles.datastoreLibs)
            implementation(commonLibs.androidx.navigation3.runtime)
        }

        iosTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}
