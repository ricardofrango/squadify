package com.sportssoftw.squadcall

import com.sportssoftw.squadcall.exception.ConflictException
import com.sportssoftw.squadcall.exception.DatabaseException
import com.sportssoftw.squadcall.exception.ForbiddenException
import com.sportssoftw.squadcall.exception.IllegalIdFormatException
import com.sportssoftw.squadcall.exception.NotFoundException
import com.sportssoftw.squadcall.exception.PlanLimitException
import com.sportssoftw.squadcall.exception.SquadcallException
import com.sportssoftw.squadcall.exception.SubstitutionClashException
import com.sportssoftw.squadcall.exception.TooManyPasswordAttemptsException
import com.sportssoftw.squadcall.exception.UnauthorizedException
import com.sportssoftw.squadcall.exception.ValidationException
import com.sportssoftw.squadcall.exception.WrongPasswordException
import com.sportssoftw.squadcall.model.ErrorResponse
import com.sportssoftw.squadcall.model.SERVER_TIME_HEADER
import com.sportssoftw.squadcall.security.JwtTokens
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.KotlinxWebsocketSerializationConverter
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.createApplicationPlugin
import io.ktor.server.application.install
import io.ktor.server.application.log
import io.ktor.server.auth.Authentication
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.auth.jwt.jwt
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.application.call
import io.ktor.server.response.ApplicationSendPipeline
import io.ktor.util.pipeline.PipelinePhase
import io.ktor.server.request.httpMethod
import java.security.MessageDigest
import io.ktor.http.content.OutgoingContent
import io.ktor.server.plugins.compression.Compression
import io.ktor.server.plugins.compression.excludeContentType
import io.ktor.server.plugins.compression.gzip
import io.ktor.server.plugins.compression.minimumSize
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.cors.routing.CORS
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.ContentTransformationException
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.pingPeriod
import io.ktor.server.websocket.timeout
import com.sportssoftw.squadcall.presentation.AppMinimums
import com.sportssoftw.squadcall.presentation.AppVersionGate
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlin.time.Duration.Companion.seconds

/**
 * Everything both servers' APIs share (TECHNICAL_DECISIONS §72): sign-in with [tokens] as `auth-jwt`,
 * JSON bodies, WebSockets for the live game, the status code and [ErrorResponse] for each error, and
 * the server-time header. A server then adds CORS if it has a web client, and its routes.
 */
fun Application.installSquadcallApi(tokens: JwtTokens, realm: String, minimums: AppMinimums = AppMinimums()) {
    configureServerTime()
    configureEtags()
    configureCompression()
    install(AppVersionGate) { this.minimums = minimums }

    install(Authentication) {
        jwt("auth-jwt") {
            this.realm = realm
            verifier(tokens.verifier)
            validate { credential ->
                if (credential.payload.subject != null) {
                    JWTPrincipal(credential.payload)
                } else {
                    null
                }
            }
            challenge { _, _ ->
                call.respond(HttpStatusCode.Unauthorized, ErrorResponse("Token is invalid or expired", "AUTH_001"))
            }
        }
    }

    install(ContentNegotiation) {
        json(
            Json {
                // Compact: indentation only made every response bigger (TECHNICAL_DECISIONS §94).
                prettyPrint = false
                isLenient = true
                ignoreUnknownKeys = true
            }
        )
    }

    install(WebSockets) {
        pingPeriod = 15.seconds
        timeout = 15.seconds
        // The live-match socket (MatchRoutes.kt) is server-to-client broadcast only -- it never reads
        // `incoming` frames -- so there's no legitimate reason for a large inbound frame. Capped well
        // above any real LiveMatchUpdate payload (small JSON) but far below Long.MAX_VALUE, which let
        // a single oversized frame exhaust memory (see "issues to fix.md", "Unbounded WebSocket frame
        // size").
        maxFrameSize = 64 * 1024L
        masking = false
        contentConverter = KotlinxWebsocketSerializationConverter(Json)
    }

    install(StatusPages) {
        // Expected answers (403 for a plan, 404, a refused value...) are part of normal use and aren't logged;
        // only real failures are, with their stack trace (TECHNICAL_DECISIONS §94).
        exception<SquadcallException> { call, cause ->
            val status = when (cause) {
                is UnauthorizedException -> HttpStatusCode.Unauthorized
                is ForbiddenException -> HttpStatusCode.Forbidden
                is PlanLimitException -> HttpStatusCode.Forbidden
                is WrongPasswordException -> HttpStatusCode.BadRequest
                is TooManyPasswordAttemptsException -> HttpStatusCode.Forbidden
                is NotFoundException -> HttpStatusCode.NotFound
                is ConflictException -> HttpStatusCode.Conflict
                is ValidationException -> HttpStatusCode.BadRequest
                is SubstitutionClashException -> HttpStatusCode.BadRequest
                is IllegalIdFormatException -> HttpStatusCode.BadRequest
                is DatabaseException -> HttpStatusCode.InternalServerError
                else -> HttpStatusCode.BadRequest
            }
            if (status == HttpStatusCode.InternalServerError) call.application.log.error("Request failed", cause)
            call.respond(
                status,
                ErrorResponse(
                    cause.message, cause.code, (cause as? ConflictException)?.rows,
                    substitutionClash = (cause as? SubstitutionClashException)?.clash
                )
            )
        }
        exception<BadRequestException> { call, _ ->
            call.respond(HttpStatusCode.BadRequest, ErrorResponse("Invalid request body or parameters", "VAL_000"))
        }
        exception<ContentTransformationException> { call, _ ->
            call.respond(HttpStatusCode.BadRequest, ErrorResponse("Invalid request body content", "VAL_000"))
        }
        exception<SerializationException> { call, _ ->
            call.respond(HttpStatusCode.BadRequest, ErrorResponse("Invalid field values in request body", "VAL_000"))
        }
        exception<Throwable> { call, cause ->
            call.application.log.error("Unhandled error", cause)
            // Mask internal details for any other unhandled exceptions
            call.respond(
                HttpStatusCode.InternalServerError,
                ErrorResponse("An internal server error occurred", "-1")
            )
        }
    }
}

/**
 * gzip for responses of 1 KB and more, which the apps' HTTP clients (OkHttp, NSURLSession, the browser)
 * ask for and unpack by themselves: JSON shrinks to a fraction, so less data leaves Railway and less
 * goes over the phone's network (TECHNICAL_DECISIONS §94). Images are already compressed and skipped.
 */
fun Application.configureCompression() {
    install(Compression) {
        gzip {
            minimumSize(1024)
            excludeContentType(ContentType.Image.Any)
        }
    }
}

/**
 * An `ETag` on every JSON answer (a hash of its body), and a 304 for a GET that sends it back in `If-None-Match`
 * (TECHNICAL_DECISIONS §95). The server still reads the data to know; what a 304 saves is the body going out and the app
 * decoding it. Weak, since the same body may go out gzipped. It runs before the content encoding, so the hash is of the
 * body itself (Ktor's own ConditionalHeaders runs after it and can't see the bytes of a gzipped answer).
 */
fun Application.configureEtags() {
    sendPipeline.insertPhaseBefore(ApplicationSendPipeline.ContentEncoding, EtagPhase)
    sendPipeline.intercept(EtagPhase) { subject ->
        val content = subject as? OutgoingContent ?: return@intercept
        val json = content.contentType?.match(ContentType.Application.Json) == true
        val ok = (call.response.status() ?: HttpStatusCode.OK) == HttpStatusCode.OK
        if (call.request.httpMethod == HttpMethod.Get && ok && json && content is OutgoingContent.ByteArrayContent) {
            val hash = MessageDigest.getInstance("SHA-256").digest(content.bytes()).joinToString("") { "%02x".format(it) }.take(32)
            val etag = "W/\"$hash\""
            call.response.header(HttpHeaders.ETag, etag)
            val sent = call.request.headers[HttpHeaders.IfNoneMatch]?.split(',')?.map { it.trim().removePrefix("W/") }.orEmpty()
            if ("*" in sent || "\"$hash\"" in sent) {
                proceedWith(object : OutgoingContent.NoContent() {
                    override val status = HttpStatusCode.NotModified
                })
            }
        }
    }
}

private val EtagPhase = PipelinePhase("Etag")

/**
 * The web client's CORS rules, kept apart from the rest so a test can check them without a database.
 * Every method a repository uses has to be listed: a browser refuses anything else at the preflight
 * and the app only sees "Failed to fetch" (PUT was missing, so saving a match report, a training plan,
 * session ratings or exercises failed on web only).
 *
 * In dev ([allowAnyLocalhost]) the web app is also accepted from localhost on any port: the webpack
 * dev server moves to the next free port (8082, ...) when 8081 is taken, and the browser then sent an
 * origin the server refused.
 */
fun Application.configureCors(webAppBaseUrl: String, allowAnyLocalhost: Boolean = false) {
    install(CORS) {
        if (allowAnyLocalhost) {
            allowOrigins { origin -> LOCALHOST_ORIGIN.matches(origin) }
        }
        val webAppUri = java.net.URI(webAppBaseUrl)
        val webAppAuthority = webAppUri.authority
            ?: throw IllegalStateException(
                "WEBAPP_BASE_URL (\"${webAppBaseUrl}\") must be a full URL including a " +
                    "scheme, e.g. \"https://example.com\" -- CORS can't determine the allowed origin's " +
                    "host from a value with no scheme."
            )
        allowHost(webAppAuthority, schemes = listOf(webAppUri.scheme))
        allowMethod(HttpMethod.Get)
        allowMethod(HttpMethod.Post)
        allowMethod(HttpMethod.Put)
        allowMethod(HttpMethod.Patch)
        allowMethod(HttpMethod.Delete)
        allowHeader(HttpHeaders.Authorization)
        allowHeader(HttpHeaders.ContentType)
        allowNonSimpleContentTypes = true
        // The browser hides any other header from the app's code unless it's exposed.
        exposeHeader(SERVER_TIME_HEADER)
    }
}

/** Every response carries the server's time ([SERVER_TIME_HEADER]), for the app's estimate of its clock. */
fun Application.configureServerTime() {
    install(ServerTimePlugin)
}

private val ServerTimePlugin = createApplicationPlugin("ServerTime") {
    onCall { call -> call.response.header(SERVER_TIME_HEADER, kotlin.time.Clock.System.now().toEpochMilliseconds()) }
}

private val LOCALHOST_ORIGIN = Regex("""http://(localhost|127\.0\.0\.1)(:\d+)?""")
