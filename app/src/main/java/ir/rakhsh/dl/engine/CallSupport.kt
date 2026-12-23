package ir.rakhsh.dl.engine

import java.io.IOException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import okhttp3.Call
import okhttp3.Request
import okhttp3.Response

/**
 * Runs [request] and ties the socket to the calling coroutine.
 *
 * Cancelling the coroutine closes the connection right away instead of leaving a blocking
 * read to run out its timeout, and the cancelled call surfaces as a proper cancellation so
 * callers never mistake it for a network failure to retry.
 */
internal suspend fun <T> executeCancellable(
    clients: ClientHolder,
    request: Request,
    read: suspend (Response) -> T,
): T {
    val call = clients.get().newCall(request)
    return runCancellable(call) {
        call.execute().use { response -> read(response) }
    }
}

/**
 * Runs blocking [block] with [call] cancelled as soon as the calling coroutine is cancelled.
 *
 * A watcher child is cancelled together with the parent, and its finally block closes the
 * socket. This uses only stable coroutines APIs.
 */
internal suspend fun <T> runCancellable(call: Call, block: suspend () -> T): T = coroutineScope {
    currentCoroutineContext().ensureActive()
    val watcher = launch {
        try {
            awaitCancellation()
        } finally {
            call.cancel()
        }
    }
    try {
        try {
            block()
        } catch (io: IOException) {
            currentCoroutineContext().ensureActive()
            throw io
        }
    } finally {
        watcher.cancel()
    }
}
