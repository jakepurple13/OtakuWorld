package com.programmersbox.animeworldtv

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.programmersbox.sharedcomponents.notifier.DefaultInAppNotifier
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module

/** For a page that gets everything else as parameters. */
@Composable
fun WithNotifier(notifier: InAppNotifier = DefaultInAppNotifier(), content: @Composable () -> Unit) {
    val koin = remember { koinApplication { modules(module { single { notifier } }) } }
    KoinIsolatedContext(koin, content = content)
}
