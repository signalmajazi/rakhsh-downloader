package ir.rakhsh.dl.engine

import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import okhttp3.Request
import okhttp3.Response

/**
 * Runs [request] and ties the socket to the calling coroutine.
 *
 * Cancelling the coroutine closes the connection right away instead of leaving a blocking
 * read to run out its timeout, and the cancelled call surfaces as a proper cancellation so
 * callers never mistake it for a network failure to retry.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal suspend fun <T> executeCancellable(
    clients: ClientHolder,
    request: Request,
    read: suspend (Response) -> T,
): T {
    val call = clients.get().newCall(request)
    val job = currentCoroutineContext()[Job]
    val handle = job?.invokeOnCompletion(onCancelling = true, invokeImmediately = true) { cause ->
        if (cause != null) call.cancel()
    }
    try {
        try {
            return call.execute().use { response -> read(response) }
        } catch (io: IOException) {
            if (job?.isActive == false) throw CancellationException("Download cancelled")
            throw io
        }
    } finally {
        handle?.dispose()
    }
}
