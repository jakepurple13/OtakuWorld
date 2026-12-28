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
    implementation(platform(commonLibs.koin.bom))

    implementation(androidLibs.androidx.compose.xr)
    implementation(androidLibs.androidx.scenecore)

    testImplementation(TestDeps.junit)
    testImplementation(commonLibs.coroutinesTest)
}
