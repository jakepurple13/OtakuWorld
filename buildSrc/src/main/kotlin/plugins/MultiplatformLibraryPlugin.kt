package plugins

import AppInfo
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinDependencyHandler
import org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeSimulatorTest
import javax.inject.Inject

class MultiplatformLibraryPlugin : Plugin<Project> {

    override fun apply(target: Project) {
        target.pluginManager.apply("kotlin-multiplatform")
        target.pluginManager.apply(target.libs.plugins.android.kotlin.multiplatform.library.get().pluginId)

        val dependency = target.extensions.create(
            "otakuDependencies",
            DependencyHandling::class.java,
            target
        )

        target.setupKotlinCompileOptions()

        target.extensions
            .findByType(KotlinMultiplatformExtension::class.java)
            ?.apply { setup(dependency, AppInfo.includeIos(target)) }

        if (AppInfo.includeIos(target)) target.setupIosSimulatorDevice()
    }

    // `-Potaku.iosSimulatorDevice=<name or UDID>` picks the simulator tests run on. Without it,
    // Gradle picks one of the machine's simulators.
    private fun Project.setupIosSimulatorDevice() {
        val name = providers.gradleProperty("otaku.iosSimulatorDevice").orNull ?: return
        tasks.withType(KotlinNativeSimulatorTest::class.java).configureEach { device.set(name) }
    }

    @OptIn(ExperimentalKotlinGradlePluginApi::class)
    private fun KotlinMultiplatformExtension.setup(
        dependencyHandling: DependencyHandling,
        includeIos: Boolean,
    ) {
        jvmToolchain(21)

        (this as org.gradle.api.plugins.ExtensionAware)
            .extensions
            .configure(com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryExtension::class.java) {
                namespace = dependencyHandling.androidPackageName
                compileSdk(AppInfo::setCustomCompileSdkVersion)
                minSdk = AppInfo.minimumSdk

                lint {
                    checkReleaseBuilds = false
                }
            }

        if(includeIos) {
            val xcfName = "sharedKit"

            listOf(
                iosArm64(),
                iosSimulatorArm64()
            ).forEach { iosTarget ->
                iosTarget.binaries.framework {
                    baseName = xcfName
                    isStatic = true
                }
            }
        }

        jvm()

        applyDefaultHierarchyTemplate()
    }
}

abstract class DependencyHandling @Inject constructor(project: Project) {

    var androidPackageName: String = ""

    internal var commonDependencyBlock: KotlinDependencyHandler.() -> Unit = {}

    fun commonDependencies(block: KotlinDependencyHandler.() -> Unit) {
        commonDependencyBlock = block
    }

    internal var androidDependencyBlock: KotlinDependencyHandler.() -> Unit = {}

    fun androidDependencies(block: KotlinDependencyHandler.() -> Unit) {
        androidDependencyBlock = block
    }

}