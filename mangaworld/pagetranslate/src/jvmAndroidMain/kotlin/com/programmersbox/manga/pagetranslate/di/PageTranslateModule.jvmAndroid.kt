package com.programmersbox.manga.pagetranslate.di

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import com.programmersbox.manga.pagetranslate.letter.ComposeLetterer
import com.programmersbox.manga.pagetranslate.models.ModelStore
import com.programmersbox.manga.pagetranslate.onnx.OnnxReaderCheck
import com.programmersbox.manga.pagetranslate.onnx.OnnxSessions
import com.programmersbox.manga.pagetranslate.onnx.OnnxStageFactory
import com.programmersbox.manga.pagetranslate.readers.ReaderCheck
import com.programmersbox.manga.pagetranslate.stage.StageFactory
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import org.koin.core.module.Module
import org.koin.core.scope.Scope

// OkHttp, as the reader's Kamel config uses on Android: cancelling a load on Ktor's Android engine can crash.
internal actual fun pageTranslateHttpClient(): HttpClient = HttpClient(OkHttp)

/** ONNX stages over one app-lifetime [OnnxSessions], lettering with [fontResolver]. */
internal fun Module.onnxPageTranslate(
    available: Scope.() -> Boolean,
    engineReady: suspend Scope.() -> Boolean,
    fontResolver: Scope.() -> FontFamily.Resolver,
) {
    single { OnnxSessions(get<ModelStore>()::path) }
    single<StageFactory> {
        // Letterer sizes are image pixels: density 1 and font scale 1, so 1 sp == 1 px.
        OnnxStageFactory(get(), ComposeLetterer(fontResolver(), Density(1f)))
    }
    single<ReaderCheck> { OnnxReaderCheck(get<StageFactory>().letterer()) }
    controllerFactory(available, engineReady)
}
