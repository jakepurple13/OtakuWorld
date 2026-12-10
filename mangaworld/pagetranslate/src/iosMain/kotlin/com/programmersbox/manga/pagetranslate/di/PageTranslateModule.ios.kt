package com.programmersbox.manga.pagetranslate.di

import io.ktor.client.HttpClient
import org.koin.core.module.Module
import org.koin.core.scope.Scope

internal actual fun pageTranslateHttpClient(): HttpClient = HttpClient()

// No page-translation stages on iOS yet: no controller factory, so the reader shows no button.
internal actual fun Module.platformPageTranslate(available: Scope.() -> Boolean, engineReady: suspend Scope.() -> Boolean) = Unit
