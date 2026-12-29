plugins {
    id("kotlin-multiplatform")
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.compose.compiler)
}

compose.resources {
    packageOfResClass = "com.programmersbox.novel.ios"
    // The default only looks for the resources library in commonMain, and this module has only iosMain.
    generateResClass = always
}

otakuIosApp(framework = "NovelWorldKit", bundleId = "com.programmersbox.novelworld.kit")

kotlin {
    sourceSets {
        iosMain.dependencies {
            implementation(projects.kmpuiviews.shell)
            implementation(projects.novelworld.shared)
            implementation(projects.favoritesdatabase)
            implementation(projects.kmpmodels)
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.components.resources)

            implementation(project.dependencies.platform(commonLibs.koin.bom))
            implementation(commonLibs.bundles.koinKmp)
        }

        iosTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}
