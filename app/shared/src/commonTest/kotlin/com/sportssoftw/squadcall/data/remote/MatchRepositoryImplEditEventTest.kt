package com.sportssoftw.squadcall.data.remote

import com.sportssoftw.squadcall.data.config.DefaultAppConfig
import com.sportssoftw.squadcall.domain.repository.SessionRepository
import com.sportssoftw.squadcall.model.EditMatchEventRequest
import com.sportssoftw.squadcall.model.EventType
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
import kotlin.test.assertTrue

class MatchRepositoryImplEditEventTest {

    private object NoSession : SessionRepository {
        override fun saveToken(token: String) {}
        override fun getToken(): String? = "token"
        override fun saveRefreshToken(token: String) {}
        override fun getRefreshToken(): String? = "refresh"
        override fun clearSession() {}
    }

    private val json = headersOf(HttpHeaders.ContentType, "application/json")
    private val request = EditMatchEventRequest(minute = 30, period = 2, playerId = "p1", assistPlayerId = "p2", type = EventType.RED_CARD)

    private fun repository(engine: MockEngine) = MatchRepositoryImpl(
        HttpClient(engine) { install(ContentNegotiation) { json() } },
        DefaultAppConfig("https://example.test/v1", isDebug = false),
        NoSession
    )

    @Test
    fun editingAnEventPatchesItsRouteWithTheBodyAndReadsTheEventsState() = runTest {
        var method: HttpMethod? = null
        var path: String? = null
        var body: String? = null
        val engine = MockEngine { call ->
            method = call.method
            path = call.url.encodedPath
            body = call.body.toByteArray().decodeToString()
            respond("""{"events":[],"score":{"matchId":"m","ourScore":2,"opponentScore":1}}""", HttpStatusCode.OK, json)
        }

        val state = repository(engine).editEvent("m", "e1", request)

        assertEquals(HttpMethod.Patch, method)
        assertEquals("/v1/matches/m/events/e1", path)
        assertTrue("\"minute\":30" in body!! && "\"period\":2" in body!! && "\"playerId\":\"p1\"" in body!! && "\"assistPlayerId\":\"p2\"" in body!!, body)
        assertTrue("RED_CARD" in body!!, body)
        assertEquals(2, state.score.ourScore)
    }

    @Test
    fun aRefusedEditCarriesItsClashOnTheApiException() = runTest {
        val engine = MockEngine {
            respond(
                """{"message":"no","code":"SUB_001","substitutionClash":{"kind":"ASSIST_IS_SCORER","playerId":"p1","eventId":"e1","eventType":"GOAL","minute":30,"period":2}}""",
                HttpStatusCode.BadRequest, json
            )
        }

        val e = assertFailsWith<ApiException> { repository(engine).editEvent("m", "e1", request) }

        assertEquals("SUB_001", e.code)
        val clash = assertNotNull(e.substitutionClash)
        assertEquals(SubstitutionClashKind.ASSIST_IS_SCORER, clash.kind)
        assertEquals("p1", clash.playerId)
        assertEquals(EventType.GOAL, clash.eventType)
    }
}
