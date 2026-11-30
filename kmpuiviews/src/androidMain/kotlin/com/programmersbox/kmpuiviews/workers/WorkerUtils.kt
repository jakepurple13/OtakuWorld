package com.programmersbox.kmpuiviews.workers

import android.graphics.Bitmap
import com.programmersbox.kmpuiviews.telemetry.koinCrashReporter
import android.graphics.BitmapFactory
import androidx.work.CoroutineWorker
import androidx.work.ListenableWorker
import com.programmersbox.kmpuiviews.repository.WorkRunHistory
import kotlinx.coroutines.CancellationException
import org.koin.core.context.GlobalContext
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsBytes
import kotlinx.coroutines.withTimeout

fun <T> Result<T>.workerReturn() = fold(
    onSuccess = { ListenableWorker.Result.success() },
    onFailure = { ListenableWorker.Result.failure() }
)

/**
 * Records this run as failed in the work history. The worker's own [ListenableWorker.Result] is unchanged.
 * A history write never fails the worker.
 */
suspend fun CoroutineWorker.reportRunFailure(error: Throwable) {
    try {
        GlobalContext.get().get<WorkRunHistory>().reportFailure(
            workId = id.toString(),
            workerKey = this::class.java.name,
            message = error.message ?: error::class.simpleName ?: "Error",
            atMillis = System.currentTimeMillis(),
        )
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
    }
}

suspend fun HttpClient.getBitmapFromURL(strURL: String?, headers: Map<String, Any> = emptyMap()): Bitmap? {
    return runCatching {
        withTimeout(10000) {
            get(requireNotNull(strURL)) { headers.forEach { (key, value) -> header(key, value) } }
                .bodyAsBytes()
                .inputStream()
        }
    }
        .mapCatching { BitmapFactory.decodeStream(it) }
        .onFailure {
            koinCrashReporter().log("worker bitmap load failed")
            koinCrashReporter().recordException(it)
            it.printStackTrace()
        }
        .getOrNull()
}