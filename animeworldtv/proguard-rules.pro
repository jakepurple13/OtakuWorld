# Rules for the release build. Libraries bring their own, and these come from modules of this repo:
#   source_utilities/aniyomi/consumer-rules.pro      what Aniyomi extensions call by name
#   source_utilities/cloudstream/consumer-rules.pro  what CloudStream plugins call by name
#   UIViews/consumer-rules.pro                       the names of exceptions and of navigation keys

# Classes that move go into a package of their own. Without a package, "a" of the app hides "a" of a
# CloudStream plugin, whose class loader asks the app first, and the error page can't tell a type.
-repackageclasses 'animeworldtv'

# ============================================================
# Extensions: loaded at runtime, so R8 doesn't see what they use
# ============================================================
# Extensions made for OtakuWorld implement and call these
-keep class com.programmersbox.kmpmodels.** { *; }
-keep class com.programmersbox.models.** { *; }
# They can also ask the app's running Koin for its Context, as the Aniyomi bridge does. Under other names they
# would find their own Koin, which nobody started, and their sources would be missing without a word.
-keep class org.koin.** { *; }
# The copies of CloudflareInterceptor in extensions call it
-keepclassmembers class androidx.core.content.ContextCompat {
    public static java.util.concurrent.Executor getMainExecutor(android.content.Context);
}
# Libraries that CloudStream plugins expect from the app, next to those in the module's own rules
-keep,allowoptimization class io.ktor.** { public protected *; }
-keep,allowoptimization class com.fleeksoft.ksoup.** { public protected *; }
-keep,allowoptimization class dev.whyoleg.cryptography.** { public protected *; }
-keep,allowoptimization class kotlinx.atomicfu.** { public protected *; }
-keep,allowoptimization class kotlinx.datetime.** { public protected *; }
-keep,allowoptimization class kotlinx.io.** { public protected *; }
# The module rules keep these, but not the names of other libraries' types in their methods
-keep,allowoptimization,includedescriptorclasses class androidx.appcompat.** { public protected *; }
-keep,allowoptimization,includedescriptorclasses class androidx.fragment.** { public protected *; }
-keep,allowoptimization,includedescriptorclasses class androidx.preference.** { public protected *; }
-keep,allowoptimization,includedescriptorclasses class com.google.android.material.** { public protected *; }
# AniyomiRuntime tells extensions' Injekt what there is by the type argument of these, which only kept classes have
-keep,allowobfuscation,allowshrinking class * extends uy.kohesive.injekt.api.FullTypeReference
# Kotlin finds its reflection with this name. CloudStream plugins read JSON with it.
-keep class kotlin.reflect.jvm.internal.ReflectionFactoryImpl { public <init>(); }

# ============================================================
# Read by reflection in the app
# ============================================================
# ExtensionPreferences finds this private field by its type. Without it a password would be shown.
-keepclassmembers,allowobfuscation class androidx.preference.EditTextPreference {
    androidx.preference.EditTextPreference$OnBindEditTextListener *;
}

# ============================================================
# Called by name from native code
# ============================================================
# LiteRT-LM ships no rules, and its native code calls these classes by name
-keep class com.google.ai.edge.litertlm.** { *; }
# Its library looks up these classes and their fields. OkHttp unpacks answers with it when an extension asks for zstd.
-keep class com.squareup.zstd.ZstdCompressor { *; }
-keep class com.squareup.zstd.ZstdDecompressor { *; }

# ============================================================
# Classes that libraries mention and Android doesn't have
# ============================================================
# ktor-jsoup is older than Ktor, and Ktor only looks for a debugger on a computer
-dontwarn io.ktor.utils.io.core.Input
-dontwarn java.lang.management.ManagementFactory
-dontwarn java.lang.management.RuntimeMXBean
