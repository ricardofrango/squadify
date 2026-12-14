package com.sportssoftw.squadcall.coach

import com.sportssoftw.squadcall.configureCompression
import com.sportssoftw.squadcall.configureEtags
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * A JSON answer carries an ETag, and sending it back gets a 304 with no body; a changed answer gets a new one
 * (TECHNICAL_DECISIONS §95). Images and other answers have none. It works together with gzip.
 */
class CoachEtagTest {

    private var version = "a"

    private fun ApplicationTestBuilder.server() {
        application {
            configureEtags()
            configureCompression()
            routing {
                get("/thing") { call.respondText("{\"name\":\"$version\",\"pad\":\"${"x".repeat(2048)}\"}", ContentType.Application.Json) }
                get("/logo.png") { call.respondBytes(ByteArray(64), ContentType.Image.PNG) }
            }
        }
    }

    @Test
    fun aJsonAnswerHasAnEtag() = testApplication {
        server()
        assertNotNull(client.get("/thing").headers[HttpHeaders.ETag])
    }

    @Test
    fun theSameEtagBackGetsA304WithNoBody() = testApplication {
        server()
        val etag = client.get("/thing").headers[HttpHeaders.ETag]!!
        val again = client.get("/thing") { header(HttpHeaders.IfNoneMatch, etag) }
        assertEquals(HttpStatusCode.NotModified, again.status)
        assertEquals("", again.bodyAsTextOrEmpty())
    }

    @Test
    fun aChangedAnswerGetsANewEtagAndTheBody() = testApplication {
        server()
        val etag = client.get("/thing").headers[HttpHeaders.ETag]!!
        version = "b"
        val again = client.get("/thing") { header(HttpHeaders.IfNoneMatch, etag) }
        assertEquals(HttpStatusCode.OK, again.status)
        assertNotEquals(etag, again.headers[HttpHeaders.ETag])
    }

    @Test
    fun theEtagIsTheSameWhetherOrNotTheAnswerIsGzipped() = testApplication {
        server()
        val plain = client.get("/thing").headers[HttpHeaders.ETag]
        val gzipped = client.get("/thing") { header(HttpHeaders.AcceptEncoding, "gzip") }
        assertEquals("gzip", gzipped.headers[HttpHeaders.ContentEncoding])
        assertEquals(plain, gzipped.headers[HttpHeaders.ETag])
    }

    @Test
    fun anImageHasNoEtag() = testApplication {
        server()
        assertNull(client.get("/logo.png").headers[HttpHeaders.ETag])
    }

    private suspend fun HttpResponse.bodyAsTextOrEmpty(): String =
        bodyAsText()
}
