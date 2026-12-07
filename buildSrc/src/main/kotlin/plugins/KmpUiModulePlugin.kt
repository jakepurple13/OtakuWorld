package plugins

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.kotlin.dsl.getByType
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

/**
 * Shared setup for the modules split out of `:kmpuiviews`.
 * Apply it last, after `otaku-multiplatform`, `ksp`, `kotlinx-serialization`,
 * `composeMultiplatform` and `compose.compiler`.
 */
class KmpUiModulePlugin : Plugin<Project> {

    override fun apply(target: Project) {
        val commonLibs = target.extensions.getByType<VersionCatalogsExtension>().named("commonLibs")
        val isTesting = target.path == ":kmpuiviews:testing"

        target.extensions.getByType<KotlinMultiplatformExtension>().sourceSets.apply {
            getByName("commonMain").dependencies {
                api(target.project(":kmpuiviews"))
                implementation(commonLibs.findLibrary("compose-material3").get())
                implementation(commonLibs.findLibrary("material-icons-extended").get())
                implementation(commonLibs.findLibrary("runtime").get())
                implementation(commonLibs.findLibrary("ui").get())
                implementation(commonLibs.findLibrary("foundation").get())
                implementation(commonLibs.findLibrary("components-resources").get())
                implementation(commonLibs.findLibrary("lifecycle-viewmodel-compose").get())
                implementation(target.dependencies.platform(commonLibs.findLibrary("koin-bom").get()))
                implementation(commonLibs.findBundle("koinKmp").get())
            }

            getByName("commonTest").dependencies {
                if (!isTesting) implementation(target.project(":kmpuiviews:testing"))
                implementation(commonLibs.findLibrary("kotlin-test").get())
                implementation(commonLibs.findLibrary("coroutinesTest").get())
                implementation(commonLibs.findLibrary("turbine").get())
            }
        }

        if (target.providers.gradleProperty("otaku.showcase").orNull == "true" && System.getenv("CI") == null) {
            target.dependencies.add("kspJvm", target.project(":showcase:processor"))
        }
    }
}
