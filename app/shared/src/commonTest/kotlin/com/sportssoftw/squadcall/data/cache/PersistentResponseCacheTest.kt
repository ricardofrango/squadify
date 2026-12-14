package com.sportssoftw.squadcall.data.cache

import com.sportssoftw.squadcall.data.remote.createAuthenticatedHttpClient
import com.sportssoftw.squadcall.domain.repository.SessionRepository
import com.sportssoftw.squadcall.domain.service.SessionEventBus
import com.sportssoftw.squadcall.model.FeatureFlags
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.post
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The cache that outlives the app (TECHNICAL_DECISIONS §95): entries stored and restored, a stored copy shown at once,
 * an unchanged answer costing a 304, and a write forgetting only what it can have changed.
 */
class PersistentResponseCacheTest {

    @Serializable
    private data class Thing(val name: String)

    private class Session(var current: String?) : SessionRepository {
        override fun saveToken(token: String) { current = token }
        override fun getToken(): String? = current
        override fun saveRefreshToken(token: String) {}
        override fun getRefreshToken(): String? = "refresh"
        override fun clearSession() { current = null }
    }

    private class MemoryStorage : CacheStorage {
        var text: String? = null
        override fun read() = text
        override fun write(text: String?) { this.text = text }
    }

    private class Clock { var millis = 1_000_000L }

    private val baseUrl = "https://example.test"
    private val ageGroup = "$baseUrl/age-groups/ag1/overview"
    private val team = "$baseUrl/teams/t1/overview"
    private val plans = "$baseUrl/age-groups/ag1/training-plans"

    private fun tokenFor(sub: String): String {
        val header = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode("""{"alg":"none"}""".encodeToByteArray())
        val payload = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode("""{"sub":"$sub"}""".encodeToByteArray())
        return "$header.$payload.sig"
    }

    /** One app run: a client and its cache over [storage], against a server whose answer is [serverVersion] (its ETag too). */
    private class Run(val client: HttpClient, val cache: ResponseCache, val requests: MutableList<Pair<String, String?>>)

    private var serverVersion = "v1"

    private fun run(storage: CacheStorage, clock: Clock, general: Int = 3600, match: Int = 60): Run {
        val requests = mutableListOf<Pair<String, String?>>()
        val engine = MockEngine { request ->
            requests += request.url.encodedPath to request.headers[HttpHeaders.IfNoneMatch]
            val etag = "W/\"$serverVersion\""
            if (request.headers[HttpHeaders.IfNoneMatch] == etag) {
                respond("", HttpStatusCode.NotModified, headersOf(HttpHeaders.ETag, etag))
            } else {
                respond(
                    """{"name":"$serverVersion"}""",
                    HttpStatusCode.OK,
                    headersOf(HttpHeaders.ContentType to listOf("application/json"), HttpHeaders.ETag to listOf(etag))
                )
            }
        }
        val publicClient = HttpClient(engine) { install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) } }
        val session = Session(tokenFor("user-1"))
        val cache = ResponseCache(session, { FeatureFlags(cacheSeconds = general, matchCacheSeconds = match) }, now = { clock.millis }, storage = storage)
        return Run(createAuthenticatedHttpClient(publicClient, baseUrl, session, SessionEventBus(), cache), cache, requests)
    }

    @Test
    fun aFreshAnswerSurvivesARestart() = runTest {
        val storage = MemoryStorage()
        val clock = Clock()
        run(storage, clock).client.cachedGet<Thing>(ageGroup, CacheKind.MATCH)
        val second = run(storage, clock)
        assertEquals("v1", second.client.cachedGet<Thing>(ageGroup, CacheKind.MATCH).name)
        assertEquals(0, second.requests.size)
    }

    @Test
    fun aStoredCopyIsGivenPastItsPeriodButNotWhenCachingIsOff() = runTest {
        val storage = MemoryStorage()
        val clock = Clock()
        val first = run(storage, clock)
        first.client.cachedGet<Thing>(ageGroup, CacheKind.MATCH)
        clock.millis += 3_600_000L
        assertEquals("v1", first.client.storedGet<Thing>(ageGroup, CacheKind.MATCH)?.name)
        assertNull(first.client.storedGet<Thing>(team, CacheKind.MATCH))
        assertNull(run(storage, clock, general = 0, match = 0).client.storedGet<Thing>(ageGroup, CacheKind.MATCH))
    }

    @Test
    fun aCopyOlderThanAWeekIsNotGiven() = runTest {
        val storage = MemoryStorage()
        val clock = Clock()
        run(storage, clock).client.cachedGet<Thing>(ageGroup, CacheKind.MATCH)
        clock.millis += 8L * 24 * 3_600_000
        assertNull(run(storage, clock).client.storedGet<Thing>(ageGroup, CacheKind.MATCH))
    }

    @Test
    fun anUnchangedAnswerPastItsPeriodCostsA304AndKeepsTheStoredBody() = runTest {
        val storage = MemoryStorage()
        val clock = Clock()
        val r = run(storage, clock)
        r.client.cachedGet<Thing>(ageGroup, CacheKind.MATCH)
        clock.millis += 61_000L
        assertEquals("v1", r.client.cachedGet<Thing>(ageGroup, CacheKind.MATCH).name)
        assertEquals(listOf("/age-groups/ag1/overview" to null, "/age-groups/ag1/overview" to "W/\"v1\""), r.requests)
        // The 304 started a new period: the next read is free.
        r.client.cachedGet<Thing>(ageGroup, CacheKind.MATCH)
        assertEquals(2, r.requests.size)
    }

    @Test
    fun aChangedAnswerReplacesTheStoredOne() = runTest {
        val clock = Clock()
        val r = run(MemoryStorage(), clock)
        r.client.cachedGet<Thing>(ageGroup, CacheKind.MATCH)
        serverVersion = "v2"
        clock.millis += 61_000L
        assertEquals("v2", r.client.cachedGet<Thing>(ageGroup, CacheKind.MATCH).name)
    }

    @Test
    fun aPullToRefreshAsksWithoutTheEtag() = runTest {
        val r = run(MemoryStorage(), Clock())
        r.client.cachedGet<Thing>(ageGroup, CacheKind.MATCH)
        withContext(ForceRefresh) { r.client.cachedGet<Thing>(ageGroup, CacheKind.MATCH) }
        assertEquals(null, r.requests.last().second)
    }

    @Test
    fun aTrainingWriteKeepsTheTeamsAndForgetsTheAgeGroupsReads() = runTest {
        val r = run(MemoryStorage(), Clock())
        r.client.cachedGet<Thing>(ageGroup, CacheKind.MATCH)
        r.client.cachedGet<Thing>(team, CacheKind.MATCH)
        r.client.post(plans) { }
        r.client.cachedGet<Thing>(team, CacheKind.MATCH)
        assertEquals(3, r.requests.size) // the team came from the cache
        r.client.cachedGet<Thing>(ageGroup, CacheKind.MATCH)
        assertEquals(4, r.requests.size) // the age group read again
    }

    @Test
    fun anyOtherWriteForgetsEverything() = runTest {
        val storage = MemoryStorage()
        val r = run(storage, Clock())
        r.client.cachedGet<Thing>(team, CacheKind.MATCH)
        r.client.post("$baseUrl/matches/m1/events") { }
        r.client.cachedGet<Thing>(team, CacheKind.MATCH)
        assertEquals(3, r.requests.size)
    }

    @Test
    fun thePushTokenWriteForgetsNothing() = runTest {
        val r = run(MemoryStorage(), Clock())
        r.client.cachedGet<Thing>(team, CacheKind.MATCH)
        r.client.post("$baseUrl/fcm-tokens") { }
        r.client.cachedGet<Thing>(team, CacheKind.MATCH)
        assertEquals(2, r.requests.size)
    }

    @Test
    fun clearingEmptiesTheStorageToo() = runTest {
        val storage = MemoryStorage()
        val r = run(storage, Clock())
        r.client.cachedGet<Thing>(team, CacheKind.MATCH)
        assertNotNull(storage.text)
        r.client.clearResponseCache()
        assertNull(storage.text)
    }

    @Test
    fun aStorageThatCannotBeReadIsStartedOver() = runTest {
        val storage = MemoryStorage().also { it.text = "not json" }
        val r = run(storage, Clock())
        assertEquals("v1", r.client.cachedGet<Thing>(team, CacheKind.MATCH).name)
        assertEquals(1, r.requests.size)
    }
}
