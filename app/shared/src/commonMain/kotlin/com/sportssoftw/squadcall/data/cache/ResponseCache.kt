package com.sportssoftw.squadcall.data.cache

import androidx.compose.ui.text.intl.Locale
import com.sportssoftw.squadcall.data.remote.handleResponse
import com.sportssoftw.squadcall.model.FeatureFlags
import com.sportssoftw.squadcall.domain.repository.SessionRepository
import io.ktor.client.HttpClient
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.url
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import io.ktor.util.AttributeKey
import kotlin.io.encoding.Base64
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Which period a read is kept for: the general one, or the shorter one for a game's status and results (TECHNICAL_DECISIONS §83). */
enum class CacheKind { GENERAL, MATCH }

/**
 * The marker a pull-to-refresh puts on the coroutine it starts (`launch(ForceRefresh)`): the reads under it go to the
 * server, and their answers are kept again. Coroutines launched from it inherit it.
 */
object ForceRefresh : AbstractCoroutineContextElement(Key) {
    object Key : CoroutineContext.Key<ForceRefresh>
}

/** Where the cache keeps its entries between runs (one text), or nothing for a memory-only cache (TECHNICAL_DECISIONS §95). */
interface CacheStorage {
    fun read(): String?
    fun write(text: String?)
}

/** What a read answered: a body (with its `ETag`, when the server sent one), or "not modified" for the stored one. */
sealed interface CacheFetch {
    class Body(val text: String, val etag: String?) : CacheFetch
    object NotModified : CacheFetch
}

@Serializable
private class StoredEntry(val key: String, val text: String, val storedAtMillis: Long, val etag: String? = null)

/**
 * The reads kept for the signed-in user (TECHNICAL_DECISIONS §83, §95). A key is the user (the `sub` claim of the access
 * token), the address and the app's language, so one user never gets another's answer. The periods come from the
 * server's feature flags; 0 turns caching off. Only successful answers are kept. Entries also go to [storage], so a
 * restarted app still has them: [stored] gives the last copy of a read whatever its age (up to [MAX_STORED_AGE_MILLIS]),
 * and a read past its period asks the server with the stored `ETag`, so an unchanged answer costs a 304.
 */
class ResponseCache(
    private val sessionRepository: SessionRepository,
    // The periods the server's feature flags give now (see FeatureFlagsStore).
    private val flags: () -> FeatureFlags,
    // The clock; a test moves it.
    private val now: () -> Long = { kotlin.time.Clock.System.now().toEpochMilliseconds() },
    private val storage: CacheStorage? = null
) {
    private val mutex = Mutex()
    private val entries = LinkedHashMap<String, StoredEntry>()
    private var restored = false

    /** The answer for [url] from [kind]'s period, or a fresh one from [fetch] (kept for next time). */
    suspend fun load(url: String, kind: CacheKind, fetch: suspend (etag: String?) -> CacheFetch): String {
        val seconds = periodOf(kind)
        val key = keyFor(url)
        if (seconds <= 0 || key == null) return (fetch(null) as? CacheFetch.Body)?.text ?: error("Not modified without a stored copy")
        val at = now()
        val forced = coroutineContext[ForceRefresh.Key] != null
        val known = mutex.withLock {
            restore()
            entries[key]?.takeIf { at - it.storedAtMillis < MAX_STORED_AGE_MILLIS }
        }
        if (!forced && known != null && at - known.storedAtMillis < seconds * 1000L) return known.text
        // A forced read goes to the server whole; a read past its period asks whether the stored copy is still right.
        val answer = fetch(if (forced) null else known?.etag)
        val text: String
        val etag: String?
        when (answer) {
            is CacheFetch.Body -> { text = answer.text; etag = answer.etag }
            CacheFetch.NotModified -> {
                val copy = known ?: error("Not modified without a stored copy")
                text = copy.text
                etag = copy.etag
            }
        }
        mutex.withLock {
            entries.remove(key)
            entries[key] = StoredEntry(key, text, at, etag)
            trim()
            persist()
        }
        return text
    }

    /** The last copy of [url]'s read, of any age up to a week, for showing at once while a fresh one is read. Null when there is none or caching is off. */
    suspend fun stored(url: String, kind: CacheKind): String? {
        if (periodOf(kind) <= 0) return null
        val key = keyFor(url) ?: return null
        val at = now()
        return mutex.withLock {
            restore()
            entries[key]?.takeIf { at - it.storedAtMillis < MAX_STORED_AGE_MILLIS }?.text
        }
    }

    /** Forgets every answer: after a change, a logout, or a login. */
    suspend fun clear() {
        mutex.withLock {
            entries.clear()
            restored = true
            storage?.write(null)
        }
    }

    /**
     * Forgets what a successful write to [path] may have changed. A training write forgets the training family
     * ([CacheScopes]); any other forgets everything, since a game, a player or a team feeds the records and Home.
     */
    suspend fun invalidateForWrite(path: String) {
        val scope = CacheScopes.trainingScopeOf(path) ?: return clear()
        mutex.withLock {
            restore()
            entries.keys.removeAll { CacheScopes.inTrainingFamily(it, scope) }
            persist()
        }
    }

    private fun periodOf(kind: CacheKind): Int = when (kind) {
        CacheKind.GENERAL -> flags().cacheSeconds
        CacheKind.MATCH -> flags().matchCacheSeconds
    }

    // Reads the stored entries once (the lock is held). A copy older than a week, or one that can't be read, is dropped.
    private fun restore() {
        if (restored) return
        restored = true
        val text = storage?.read() ?: return
        val at = now()
        try {
            cacheJson.decodeFromString(ListSerializer(StoredEntry.serializer()), text)
                .filter { at - it.storedAtMillis < MAX_STORED_AGE_MILLIS }
                .forEach { entries[it.key] = it }
        } catch (e: Exception) {
            storage.write(null)
        }
    }

    // The oldest answers go first, so the cache stays small, in count and in size (the lock is held).
    private fun trim() {
        var size = entries.values.sumOf { it.text.length }
        while (entries.size > MAX_ENTRIES || size > MAX_STORED_CHARS) {
            val oldest = entries.keys.firstOrNull() ?: break
            size -= entries.remove(oldest)?.text?.length ?: 0
        }
    }

    private fun persist() {
        val target = storage ?: return
        target.write(cacheJson.encodeToString(ListSerializer(StoredEntry.serializer()), entries.values.toList()))
    }

    /** The key for [url] for the signed-in user, or null when nobody is signed in (nothing is kept then). */
    private suspend fun keyFor(url: String): String? {
        val user = sessionRepository.getToken()?.let(::userIdOf) ?: return null
        return "$user|${Locale.current.language}|$url"
    }

    companion object {
        const val MAX_ENTRIES = 200
        // About 1.5 MB of text: the web app's localStorage holds a few MB for the whole site.
        const val MAX_STORED_CHARS = 1_500_000
        const val MAX_STORED_AGE_MILLIS = 7L * 24 * 60 * 60 * 1000
    }
}

/** What a training write can change (TECHNICAL_DECISIONS §95): the age group's reads, the sessions, exercises, training stats, players and Home. */
internal object CacheScopes {
    private val trainingWrite = Regex("""/age-groups/([^/]+)/(training-plans|training-sessions|exercises)(/.*)?$""")

    /** The age group a training write belongs to, or null for any other write (which clears everything). */
    fun trainingScopeOf(path: String): String? = trainingWrite.find(path)?.groupValues?.get(1)

    /** Whether the cached read at [key] (user|language|url) may show something that a training write in [ageGroupId] changed. */
    fun inTrainingFamily(key: String, ageGroupId: String): Boolean {
        val url = key.substringAfter('|').substringAfter('|')
        return "/age-groups/$ageGroupId/" in url ||
            url.substringBefore('?').endsWith("/spaces") || "/spaces/" in url ||
            "/training-sessions" in url || "/training-stats" in url || "/exercises" in url || "/players/" in url
    }
}

/** The key the authenticated client carries its cache under. */
val ResponseCacheKey = AttributeKey<ResponseCache>("ResponseCache")

// Read with the app's own settings (the client's JSON: unknown fields ignored, lenient).
@PublishedApi
internal val cacheJson = Json { ignoreUnknownKeys = true; isLenient = true }

/**
 * The answer for [url] (a GET, with [block]'s parameters), decoded as [T]. Kept under [kind]'s period when the client
 * has a cache (the authenticated one does), otherwise always from the server. A failed answer throws, as
 * `handleResponse` does. The key is the whole address, parameters included, so each page of a list has its own.
 */
suspend inline fun <reified T> HttpClient.cachedGet(
    url: String,
    kind: CacheKind = CacheKind.GENERAL,
    noinline block: HttpRequestBuilder.() -> Unit = {}
): T {
    val text = responseCacheOrNull()?.load(requestKeyOf(url, block), kind) { etag -> fetchConditional(url, etag, block) }
        ?: fetchText(url, block)
    return cacheJson.decodeFromString(text)
}

/**
 * The last copy of the read [cachedGet] makes for [url], of any age up to a week, decoded as [T]: what a screen shows at
 * once while it reads the fresh answer. Null when there is none, caching is off, or the copy can't be read now.
 */
suspend inline fun <reified T> HttpClient.storedGet(
    url: String,
    kind: CacheKind = CacheKind.GENERAL,
    noinline block: HttpRequestBuilder.() -> Unit = {}
): T? {
    val text = responseCacheOrNull()?.stored(requestKeyOf(url, block), kind) ?: return null
    return try {
        cacheJson.decodeFromString<T>(text)
    } catch (e: Exception) {
        null
    }
}

/** The full address of a request: the URL with the parameters [block] adds. */
@PublishedApi
internal fun requestKeyOf(address: String, block: HttpRequestBuilder.() -> Unit): String =
    HttpRequestBuilder().apply { url(address); block() }.url.build().toString()

/** Forgets the answers the client's cache holds, if it has one. */
suspend fun HttpClient.clearResponseCache() {
    responseCacheOrNull()?.clear()
}

/** The cache the client carries, or null for a client without one. */
fun HttpClient.responseCacheOrNull(): ResponseCache? =
    if (attributes.contains(ResponseCacheKey)) attributes[ResponseCacheKey] else null

/** The body of [url] as text, or the error `handleResponse` throws for a failed answer. */
suspend fun HttpClient.fetchText(url: String, block: HttpRequestBuilder.() -> Unit = {}): String {
    val response = get(url) { block() }
    if (!response.status.isSuccess()) response.handleResponse<String>()
    return response.bodyAsText()
}

/** A read that sends the stored `ETag` (when there is one): "not modified" (304) says the stored copy is still right. */
suspend fun HttpClient.fetchConditional(url: String, etag: String?, block: HttpRequestBuilder.() -> Unit = {}): CacheFetch {
    val response = get(url) {
        block()
        if (etag != null) header(HttpHeaders.IfNoneMatch, etag)
    }
    if (response.status == HttpStatusCode.NotModified && etag != null) return CacheFetch.NotModified
    if (!response.status.isSuccess()) response.handleResponse<String>()
    return CacheFetch.Body(response.bodyAsText(), response.headers[HttpHeaders.ETag])
}

/** The user id: the `sub` claim of the access token (a JWT). Null for anything that isn't one. */
internal fun userIdOf(token: String): String? = claimOf(token, "sub")

/** When the access token (a JWT) expires, in epoch milliseconds: its `exp` claim. Null for anything that isn't one. */
internal fun expiryMillisOf(token: String): Long? = claimOf(token, "exp")?.toLongOrNull()?.times(1000)

private fun claimOf(token: String, name: String): String? {
    val parts = token.split('.')
    if (parts.size != 3) return null
    return try {
        val payload = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL).decode(parts[1]).decodeToString()
        cacheJson.parseToJsonElement(payload).jsonObject[name]?.jsonPrimitive?.content
    } catch (e: IllegalArgumentException) {
        null
    }
}

/** Config for [ClearResponseCacheOnWrites]: the cache whose answers a successful write makes out of date. */
class ClearResponseCacheConfig {
    lateinit var cache: ResponseCache
}

/**
 * Forgets what the cache holds that a successful write (anything but a GET) may have changed, so a change shows at
 * once ([ResponseCache.invalidateForWrite]). The token refresh and the push token are writes too, but change no data a read shows, so they don't clear.
 */
val ClearResponseCacheOnWrites = createClientPlugin("ClearResponseCacheOnWrites", ::ClearResponseCacheConfig) {
    val cache = pluginConfig.cache
    onResponse { response ->
        val request = response.call.request
        val path = request.url.encodedPath
        // These writes change no data a read shows: the token refresh and the push token (sent at each start).
        val changesNothing = path.endsWith("/auth/refresh") || path.endsWith("/fcm-tokens")
        if (request.method != HttpMethod.Get && response.status.isSuccess() && !changesNothing) cache.invalidateForWrite(path)
    }
}
