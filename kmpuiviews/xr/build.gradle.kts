plugins {
    `otaku-library`
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "com.programmersbox.kmpuiviews.xr"
}

dependencies {
    api(projects.kmpuiviews)
    implementation(projects.kmpuiviews.designsystem)
    implementation(projects.kmpuiviews.feature.settings)
    implementation(platform(commonLibs.koin.bom))
    implementation(commonLibs.bundles.koinKmp)
    implementation(commonLibs.compose.material3)
    implementation(androidLibs.composeActivity)

    implementation(androidLibs.androidx.compose.xr)
    implementation(androidLibs.androidx.scenecore)

    testImplementation(TestDeps.junit)
    testImplementation(commonLibs.coroutinesTest)
}
