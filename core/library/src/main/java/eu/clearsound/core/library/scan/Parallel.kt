package eu.clearsound.core.library.scan

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** Storage answers several requests at once, but a scan must not slow down the phone. */
private const val MAX_AT_ONCE = 4

/** Like map, with a few items at a time. Keeps the order. */
internal suspend fun <T, R> List<T>.mapParallel(transform: suspend (T) -> R): List<R> = coroutineScope {
    val permits = Semaphore(MAX_AT_ONCE)
    map { async { permits.withPermit { transform(it) } } }.awaitAll()
}
