package com.sportssoftw.squadcall.domain.access

import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.currentCoroutineContext

/**
 * What one request has already read for its access checks (who the caller is, their role, the space's
 * plan), so the several checks of one request share their lookups instead of each reading them again
 * (TECHNICAL_DECISIONS §94). The server puts one in a read-only request's coroutine context (a GET that
 * isn't a WebSocket); without one, [memoized] reads every time. A failed read isn't kept.
 */
class RequestMemo : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<RequestMemo>

    // Null is a value worth keeping (no role in that space), so it's boxed.
    private class Box(val value: Any?)

    private val values = ConcurrentHashMap<Any, Box>()

    @Suppress("UNCHECKED_CAST")
    suspend fun <T> getOrPut(key: Any, load: suspend () -> T): T {
        values[key]?.let { return it.value as T }
        val value = load()
        values.putIfAbsent(key, Box(value))
        return value
    }
}

/** [load]'s value, read once per request under [key] while the request has a [RequestMemo]. */
suspend fun <T> memoized(vararg key: Any?, load: suspend () -> T): T {
    val memo = currentCoroutineContext()[RequestMemo] ?: return load()
    return memo.getOrPut(key.toList(), load)
}
