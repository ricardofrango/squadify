package com.sportssoftw.squadcall.data.remote

import com.sportssoftw.squadcall.domain.config.AppConfig
import com.sportssoftw.squadcall.domain.repository.OpponentPlayerRepository
import com.sportssoftw.squadcall.model.LinkOpponentPlayerRequest
import com.sportssoftw.squadcall.model.OpponentPlayer
import com.sportssoftw.squadcall.model.OpponentPlayerFilterOptions
import com.sportssoftw.squadcall.model.OpponentPlayerDetails
import com.sportssoftw.squadcall.model.OpponentPlayerInput
import com.sportssoftw.squadcall.model.OpponentPlayerPage
import com.sportssoftw.squadcall.model.OpponentPlayerPosition
import com.sportssoftw.squadcall.model.OpponentPlayerSummary
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType

class OpponentPlayerRepositoryImpl(
    private val httpClient: HttpClient,
    private val appConfig: AppConfig
) : OpponentPlayerRepository {

    override suspend fun filterOptions(clubId: String): OpponentPlayerFilterOptions =
        httpClient.get("${appConfig.baseUrl}/opponent-players/filters") {
            parameter("clubId", clubId)
        }.handleResponse()

    override suspend fun page(
        clubId: String,
        opponentId: String?,
        position: OpponentPlayerPosition?,
        birthYear: Int?,
        ratingAbove: Int?,
        query: String?,
        offset: Int,
        limit: Int
    ): OpponentPlayerPage = httpClient.get("${appConfig.baseUrl}/opponent-players") {
        parameter("clubId", clubId)
        opponentId?.let { parameter("opponentId", it) }
        position?.let { parameter("position", it.name) }
        birthYear?.let { parameter("birthYear", it) }
        ratingAbove?.let { parameter("ratingAbove", it) }
        query?.takeIf { it.isNotBlank() }?.let { parameter("q", it) }
        parameter("offset", offset)
        parameter("limit", limit)
    }.handleResponse()

    override suspend fun suggestions(opponentId: String, matchId: String?, query: String?): List<OpponentPlayerSummary> =
        httpClient.get("${appConfig.baseUrl}/opponents/$opponentId/players") {
            matchId?.let { parameter("matchId", it) }
            query?.takeIf { it.isNotBlank() }?.let { parameter("q", it) }
        }.handleResponse()

    override suspend fun linkToMatch(matchId: String, request: LinkOpponentPlayerRequest): OpponentPlayerSummary =
        httpClient.post("${appConfig.baseUrl}/matches/$matchId/opponent-players") {
            contentType(ContentType.Application.Json); setBody(request)
        }.handleResponse()

    override suspend fun unlinkFromMatch(matchId: String, playerId: String) {
        httpClient.delete("${appConfig.baseUrl}/matches/$matchId/opponent-players/$playerId").handleResponse<Unit>()
    }

    override suspend fun details(playerId: String): OpponentPlayerDetails =
        httpClient.get("${appConfig.baseUrl}/opponent-players/$playerId").handleResponse()

    override suspend fun update(playerId: String, input: OpponentPlayerInput): OpponentPlayer =
        httpClient.patch("${appConfig.baseUrl}/opponent-players/$playerId") {
            contentType(ContentType.Application.Json); setBody(input)
        }.handleResponse()

    override suspend fun delete(playerId: String) {
        httpClient.delete("${appConfig.baseUrl}/opponent-players/$playerId").handleResponse<Unit>()
    }
}
