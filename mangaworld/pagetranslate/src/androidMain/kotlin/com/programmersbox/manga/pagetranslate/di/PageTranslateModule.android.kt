package com.programmersbox.manga.pagetranslate.di

import androidx.compose.ui.text.font.createFontFamilyResolver
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.Module
import org.koin.core.scope.Scope

internal actual fun Module.platformPageTranslate(available: Scope.() -> Boolean) =
    onnxPageTranslate(available) { createFontFamilyResolver(androidContext()) }
