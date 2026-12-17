package com.sportssoftw.squadcall.coach

import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.delete
import io.ktor.client.request.patch
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import org.junit.Test
import kotlin.test.assertEquals

/**
 * The opponent players routes are mounted on the coach server and sit behind sign-in: each one answers
 * 401 without a token rather than 404. The rules themselves are unit-tested in OpponentPlayerUseCasesTest.
 */
class CoachOpponentPlayerRoutesTest {

    @Test
    fun theScoutingListRoutesAreMountedBehindSignIn() = testApplication {
        application { module() }

        assertEquals(HttpStatusCode.Unauthorized, client.get("/v1/opponent-players?clubId=space-1").status)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/v1/opponent-players/p-1").status)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/v1/opponents/opp-1/players").status)
        assertEquals(HttpStatusCode.Unauthorized, client.post("/v1/matches/m-1/opponent-players") {
            contentType(ContentType.Application.Json)
            setBody("{}")
        }.status)
        assertEquals(HttpStatusCode.Unauthorized, client.delete("/v1/matches/m-1/opponent-players/p-1").status)
        assertEquals(HttpStatusCode.Unauthorized, client.patch("/v1/opponent-players/p-1") {
            contentType(ContentType.Application.Json)
            setBody("{}")
        }.status)
    }
}
