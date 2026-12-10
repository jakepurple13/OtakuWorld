package com.programmersbox.manga.pagetranslate.di

import androidx.compose.ui.text.font.createFontFamilyResolver
import org.koin.core.module.Module
import org.koin.core.scope.Scope

// The resolver needs Compose's Skiko text implementation. The desktop app registers it when its
// application and windows start, and this single is first resolved by the reader, inside a window.
internal actual fun Module.platformPageTranslate(available: Scope.() -> Boolean, engineReady: suspend Scope.() -> Boolean) =
    onnxPageTranslate(available, engineReady) { createFontFamilyResolver() }
