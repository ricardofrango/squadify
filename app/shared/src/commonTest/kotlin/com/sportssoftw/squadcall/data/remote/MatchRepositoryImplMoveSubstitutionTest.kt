package com.sportssoftw.squadcall.data.remote

import com.sportssoftw.squadcall.data.config.DefaultAppConfig
import com.sportssoftw.squadcall.domain.repository.SessionRepository
import com.sportssoftw.squadcall.model.MoveSubstitutionRequest
import com.sportssoftw.squadcall.model.SubstitutionClashKind
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull

class MatchRepositoryImplMoveSubstitutionTest {

    private object NoSession : SessionRepository {
        override fun saveToken(token: String) {}
        override fun getToken(): String? = "token"
        override fun saveRefreshToken(token: String) {}
        override fun getRefreshToken(): String? = "refresh"
        override fun clearSession() {}
    }

    private val json = headersOf(HttpHeaders.ContentType, "application/json")
    private val request = MoveSubstitutionRequest(outEventId = "out", inEventId = "in", minute = 30, period = 2)

    private fun repository(engine: MockEngine) = MatchRepositoryImpl(
        HttpClient(engine) { install(ContentNegotiation) { json() } },
        DefaultAppConfig("https://example.test/v1", isDebug = false),
        NoSession
    )

    @Test
    fun movingASubstitutionPatchesTheBodyAndReadsTheEventsState() = runTest {
        var method: HttpMethod? = null
        var path: String? = null
        var body: String? = null
        val engine = MockEngine { call ->
            method = call.method
            path = call.url.encodedPath
            body = call.body.toByteArray().decodeToString()
            respond("""{"events":[],"score":{"matchId":"m","ourScore":2,"opponentScore":1}}""", HttpStatusCode.OK, json)
        }

        val state = repository(engine).moveSubstitution("m", request)

        assertEquals(HttpMethod.Patch, method)
        assertEquals("/v1/matches/m/substitutions", path)
        assertEquals(true, body!!.contains("\"outEventId\":\"out\"") && body!!.contains("\"minute\":30") && body!!.contains("\"period\":2"))
        assertEquals(2, state.score.ourScore)
    }

    @Test
    fun aRefusedMoveCarriesItsClashOnTheApiException() = runTest {
        val engine = MockEngine {
            respond(
                """{"message":"no","code":"SUB_001","substitutionClash":{"kind":"OUT_PLAYER_NOT_ON_PITCH","playerId":"p1","minute":30,"period":2}}""",
                HttpStatusCode.BadRequest, json
            )
        }

        val e = assertFailsWith<ApiException> { repository(engine).moveSubstitution("m", request) }

        assertEquals("SUB_001", e.code)
        val clash = assertNotNull(e.substitutionClash)
        assertEquals(SubstitutionClashKind.OUT_PLAYER_NOT_ON_PITCH, clash.kind)
        assertEquals("p1", clash.playerId)
    }

    @Test
    fun aRefusedRemovalCarriesItsClashOnTheApiException() = runTest {
        var method: HttpMethod? = null
        var url: String? = null
        val engine = MockEngine { call ->
            method = call.method
            url = call.url.toString()
            respond(
                """{"message":"no","code":"SUB_001","substitutionClash":{"kind":"IN_PLAYER_ALREADY_ON_PITCH","playerId":"p1","eventId":"in2","minute":20,"period":1}}""",
                HttpStatusCode.BadRequest, json
            )
        }

        val e = assertFailsWith<ApiException> { repository(engine).deleteMatchEvent("m", "out") }

        assertEquals(HttpMethod.Delete, method)
        assertEquals("https://example.test/v1/matches/m/events/out?include=state", url)
        assertEquals("SUB_001", e.code)
        val clash = assertNotNull(e.substitutionClash)
        assertEquals(SubstitutionClashKind.IN_PLAYER_ALREADY_ON_PITCH, clash.kind)
        assertEquals(20, clash.minute)
    }
}
