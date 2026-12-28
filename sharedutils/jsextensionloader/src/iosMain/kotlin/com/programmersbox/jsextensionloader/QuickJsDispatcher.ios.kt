package com.programmersbox.jsextensionloader

import kotlinx.coroutines.CloseableCoroutineDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.newSingleThreadContext

@OptIn(DelicateCoroutinesApi::class, ExperimentalCoroutinesApi::class)
actual fun singleThreadQuickJsDispatcher(name: String): CoroutineDispatcher = newSingleThreadContext(name)

// close() waits for the dispatcher's thread to stop, and JsExtension.close() calls this from that
// same thread, where waiting would never finish. So it closes from another one.
@OptIn(DelicateCoroutinesApi::class, ExperimentalCoroutinesApi::class)
actual fun closeQuickJsDispatcher(dispatcher: CoroutineDispatcher) {
    GlobalScope.launch(Dispatchers.Default) {
        (dispatcher as CloseableCoroutineDispatcher).close()
    }
}
