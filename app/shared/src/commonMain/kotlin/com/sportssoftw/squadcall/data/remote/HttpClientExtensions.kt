package com.sportssoftw.squadcall.data.remote

import com.sportssoftw.squadcall.model.ErrorResponse
import com.sportssoftw.squadcall.model.PLAN_LIMIT_CODE
import com.sportssoftw.squadcall.model.SubstitutionClash
import io.ktor.client.HttpClientConfig
import io.ktor.client.network.sockets.SocketTimeoutException
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.call.*
import io.ktor.client.plugins.HttpResponseValidator
import io.ktor.client.statement.*
import io.ktor.http.*

/**
 * Thrown by [handleResponse] for any non-2xx response, carrying the HTTP status and the server's
 * error [code] (see `TECHNICAL_DECISIONS.md` §4's exception-to-code table, e.g. "DATA_001" for a
 * conflict) so callers can branch on *what kind* of failure this was instead of pattern-matching the
 * message text. [message] is still the server's copy -- callers that only need to display *something*
 * generic can fall back to it, but per `AI_GUIDELINES.md` "No Raw Exception Messages in UI", screens
 * should prefer their own localized copy and reserve this for cases that need to key off [statusCode]
 * or [code] specifically (e.g. a 409 conflict getting special handling).
 */
class ApiException(
    val statusCode: Int,
    val code: String?,
    override val message: String,
    // For a batch request: which items the error is about (ErrorResponse.rows).
    val rows: List<Int>? = null,
    // For a refused substitution move: the clash the shared rule found (ErrorResponse.substitutionClash).
    val substitutionClash: SubstitutionClash? = null
) : Exception(message)

/** The server refused it as not on the space's plan (the coach server's Free plan, REQUIREMENTS §5c). */
val Throwable.isNotInPlan: Boolean get() = this is ApiException && statusCode == 403 && code == PLAN_LIMIT_CODE

suspend inline fun <reified T> HttpResponse.handleResponse(): T {
    if (status.isSuccess()) {
        return body()
    } else {
        val errorBody = try {
            body<ErrorResponse>()
        } catch (e: Exception) {
            null
        }

        throw ApiException(
            statusCode = status.value,
            code = errorBody?.code,
            message = errorBody?.message ?: "An unexpected error occurred (Status: ${status.value})",
            rows = errorBody?.rows,
            substitutionClash = errorBody?.substitutionClash
        )
    }
}

/**
 * A request that never got a response: no connection, the server down, or (on web) a request the
 * browser blocked. On web, Ktor's fetch engine reports this as a `kotlin.Error` ("Fail to fetch"), which
 * isn't an [Exception], so it slipped past every view model's `catch (e: Exception)` and crashed the
 * app. [mapNetworkErrors] turns it into this instead.
 */
class NetworkException(cause: Throwable) : Exception(cause.message ?: "Network request failed", cause)

/** Rethrows anything a request throws that isn't an [Exception] as a [NetworkException]. */
fun HttpClientConfig<*>.mapNetworkErrors(onUpdateRequired: () -> Unit = {}) {
    HttpResponseValidator {
        // The server refuses this build (426, TECHNICAL_DECISIONS §85): the update screen takes over.
        validateResponse { response ->
            if (response.status == HttpStatusCode.UpgradeRequired) onUpdateRequired()
        }
        handleResponseExceptionWithRequest { cause, _ ->
            if (cause !is Exception) throw NetworkException(cause)
        }
    }
}

/**
 * The request never reached the server, or got no answer: no network, an unknown host, a refused connection, a timeout
 * (Android's `IOException`s, the web's fetch failure as a [NetworkException], iOS's `DarwinHttpRequestException`). An
 * answer the app can't read, or any HTTP status, is not one: the server was reached.
 */
fun Throwable.isNoConnection(): Boolean {
    var cause: Throwable? = this
    var depth = 0
    while (cause != null && depth++ < 6) {
        if (cause is ApiException) return false
        if (cause is NetworkException || cause is kotlinx.io.IOException || cause is HttpRequestTimeoutException ||
            cause is SocketTimeoutException || cause is io.ktor.client.network.sockets.ConnectTimeoutException) return true
        // The platforms' own network errors that Ktor doesn't map to a common type.
        if (cause::class.simpleName in NETWORK_ERROR_NAMES) return true
        cause = cause.cause
    }
    return false
}

private val NETWORK_ERROR_NAMES = setOf("UnknownHostException", "UnresolvedAddressException", "ConnectException", "NoRouteToHostException", "DarwinHttpRequestException")

/**
 * The request got no answer in time. That says nothing about whether the server did the work: it may well have
 * finished it (TECHNICAL_DECISIONS §81, a long copy of an age group), so a screen shouldn't say it failed.
 */
fun Throwable.isNoAnswerInTime(): Boolean = this is HttpRequestTimeoutException || this is SocketTimeoutException
