package com.sportssoftw.squadcall.coach

import com.sportssoftw.squadcall.configureCors
import io.ktor.client.request.header
import io.ktor.client.request.options
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The coach web app's browser calls: its own origin may call the coach API, another may not. Android and iOS
 * send no Origin, so they're unaffected (TECHNICAL_DECISIONS, the coach web app).
 */
class CoachCorsTest {

    private val webApp = "https://stg-coach.squadcallapp.com"

    @Test
    fun theCoachWebAppMayCallEveryMethodItUses() = testApplication {
        application { configureCors(webApp) }
        listOf("GET", "POST", "PUT", "PATCH", "DELETE").forEach { method ->
            val response = client.options("/v1/spaces") {
                header(HttpHeaders.Origin, webApp)
                header(HttpHeaders.AccessControlRequestMethod, method)
                header(HttpHeaders.AccessControlRequestHeaders, "authorization,content-type")
            }
            assertEquals(HttpStatusCode.OK, response.status, method)
            assertEquals(webApp, response.headers[HttpHeaders.AccessControlAllowOrigin], method)
        }
    }

    @Test
    fun anotherOriginIsRefused() = testApplication {
        application { configureCors(webApp) }
        val response = client.options("/v1/spaces") {
            header(HttpHeaders.Origin, "https://elsewhere.test")
            header(HttpHeaders.AccessControlRequestMethod, "GET")
        }
        assertEquals(HttpStatusCode.Forbidden, response.status)
    }
}
