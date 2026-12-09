package com.sportssoftw.squadcall.coach

import com.sportssoftw.squadcall.configureCompression
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Responses are gzipped when the app asks for it (its HTTP client does by itself) and they're worth it:
 * JSON of 1 KB or more. Small answers and images go out as they are (TECHNICAL_DECISIONS §94).
 */
class CoachCompressionTest {

    private fun ApplicationTestBuilder.server() {
        application {
            configureCompression()
            routing {
                get("/big") { call.respondText("{\"name\":\"${"a".repeat(4096)}\"}", ContentType.Application.Json) }
                get("/small") { call.respondText("{\"ok\":true}", ContentType.Application.Json) }
                get("/logo.png") { call.respondBytes(ByteArray(4096), ContentType.Image.PNG) }
            }
        }
    }

    @Test
    fun aLargeJsonResponseIsGzipped() = testApplication {
        server()
        val response = client.get("/big") { header(HttpHeaders.AcceptEncoding, "gzip") }
        assertEquals("gzip", response.headers[HttpHeaders.ContentEncoding])
    }

    @Test
    fun aSmallResponseIsSentAsItIs() = testApplication {
        server()
        val response = client.get("/small") { header(HttpHeaders.AcceptEncoding, "gzip") }
        assertNull(response.headers[HttpHeaders.ContentEncoding])
    }

    @Test
    fun anImageIsSentAsItIs() = testApplication {
        server()
        val response = client.get("/logo.png") { header(HttpHeaders.AcceptEncoding, "gzip") }
        assertNull(response.headers[HttpHeaders.ContentEncoding])
    }

    @Test
    fun aClientThatDoesNotAskGetsPlainJson() = testApplication {
        server()
        val response = client.get("/big")
        assertNull(response.headers[HttpHeaders.ContentEncoding])
    }
}
