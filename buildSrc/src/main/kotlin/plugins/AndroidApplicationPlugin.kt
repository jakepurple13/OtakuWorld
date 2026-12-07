package plugins

import AppInfo
import com.android.build.api.variant.BuildConfigField
import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import com.android.build.gradle.internal.dsl.BaseAppModuleExtension
import org.gradle.api.Project
import org.gradle.kotlin.dsl.apply
import org.gradle.kotlin.dsl.getByType

class AndroidApplicationPlugin : AndroidPluginBase<BaseAppModuleExtension>(BaseAppModuleExtension::class) {

    override fun Project.projectSetup() {
        pluginManager.apply("com.android.application")
        pluginManager.apply(EasyLauncherSetup::class)
        pluginManager.apply("com.google.gms.google-services")
        pluginManager.apply("com.google.firebase.crashlytics")
        pluginManager.apply(libs.plugins.compose.compiler.get().pluginId)
        useGoogleType()

        // Example sources only ship in debug and in the baseline profile plugin's generated build
        // types (nonMinified*/benchmark*), never in release.
        extensions.getByType<ApplicationAndroidComponentsExtension>().onVariants { variant ->
            val buildType = variant.buildType.orEmpty()
            val isProfileBuild = buildType.startsWith("nonMinified") || buildType.startsWith("benchmark")
            variant.buildConfigFields?.put(
                "SHOW_EXAMPLES",
                BuildConfigField("boolean", (buildType == "debug" || isProfileBuild).toString(), null)
            )
            variant.buildConfigFields?.put(
                "SKIP_ONBOARDING",
                BuildConfigField("boolean", isProfileBuild.toString(), null)
            )
        }
    }

    override fun BaseAppModuleExtension.androidConfig(project: Project) {
        buildFeatures.compose = true
        buildFeatures.buildConfig = true

        compileSdk(AppInfo::setCustomCompileSdkVersion)

        lint {
            checkReleaseBuilds = true
        }

        composeOptions {

        }

        buildTypes {
            ApplicationBuildTypes.Release.setup(this) {
                proguardFiles(
                    getDefaultProguardFile("proguard-android-optimize.txt"),
                    "proguard-rules.pro",
                )
            }
            ApplicationBuildTypes.Debug.setup(this) {
                applicationIdSuffix = ".debug"
            }
            ApplicationBuildTypes.Beta.setup(this) {
                applicationIdSuffix = ".beta"
            }
        }

        flavorDimensions.add(ProductFlavorTypes.dimension)
        productFlavors {
            ProductFlavorTypes.NoFirebase(this) {
                versionNameSuffix = "-noFirebase"
                applicationIdSuffix = ".noFirebase"
                isDefault = true
            }
            ProductFlavorTypes.Full(this)
        }
    }
}
