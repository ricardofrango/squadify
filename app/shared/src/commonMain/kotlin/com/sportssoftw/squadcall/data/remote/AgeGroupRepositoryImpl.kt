package com.sportssoftw.squadcall.data.remote

import com.sportssoftw.squadcall.data.cache.cachedGet
import com.sportssoftw.squadcall.data.cache.storedGet
import com.sportssoftw.squadcall.data.cache.CacheKind
import com.sportssoftw.squadcall.domain.config.AppConfig
import com.sportssoftw.squadcall.domain.repository.AgeGroupRepository
import com.sportssoftw.squadcall.model.AddStaffToAgeGroupRequest
import com.sportssoftw.squadcall.model.AgeGroup
import com.sportssoftw.squadcall.model.AgeGroupDetails
import com.sportssoftw.squadcall.model.AgeGroupOverview
import com.sportssoftw.squadcall.model.AgeGroupSeasonRecord
import com.sportssoftw.squadcall.model.AgeGroupStaffMember
import com.sportssoftw.squadcall.model.CreateAgeGroupsRequest
import com.sportssoftw.squadcall.model.LeaveAgeGroupRequest
import com.sportssoftw.squadcall.model.LogoResponse
import com.sportssoftw.squadcall.model.UpdateAgeGroupRequest
import io.ktor.client.*
import io.ktor.client.request.*
import io.ktor.http.*
import io.ktor.http.content.ByteArrayContent

class AgeGroupRepositoryImpl(
    private val httpClient: HttpClient,
    private val appConfig: AppConfig
) : AgeGroupRepository {

    override suspend fun getAgeGroups(clubId: String): List<AgeGroup> =
        httpClient.cachedGet("${appConfig.baseUrl}/age-groups") {
            parameter("clubId", clubId)
        }

    override suspend fun storedAgeGroups(clubId: String): List<AgeGroup>? =
        httpClient.storedGet("${appConfig.baseUrl}/age-groups") { parameter("clubId", clubId) }

    override suspend fun createAgeGroups(request: CreateAgeGroupsRequest): List<AgeGroup> =
        httpClient.post("${appConfig.baseUrl}/age-groups") {
            contentType(ContentType.Application.Json)
            setBody(request)
        }.handleResponse()

    override suspend fun getAgeGroupSeasonRecord(ageGroupId: String): AgeGroupSeasonRecord =
        httpClient.cachedGet("${appConfig.baseUrl}/age-groups/$ageGroupId/season-record", CacheKind.MATCH)

    override suspend fun getAgeGroupFullStats(ageGroupId: String): com.sportssoftw.squadcall.model.FullStatsData =
        httpClient.cachedGet("${appConfig.baseUrl}/age-groups/$ageGroupId/full-stats", CacheKind.MATCH)

    override suspend fun getAgeGroupDetails(ageGroupId: String): AgeGroupDetails =
        httpClient.cachedGet("${appConfig.baseUrl}/age-groups/$ageGroupId/details", CacheKind.MATCH)

    private fun overviewUrl(ageGroupId: String, withTraining: Boolean) =
        "${appConfig.baseUrl}/age-groups/$ageGroupId/overview${if (withTraining) "" else "?training=false"}"

    override suspend fun getAgeGroupOverview(ageGroupId: String, withTraining: Boolean): AgeGroupOverview =
        httpClient.cachedGet(overviewUrl(ageGroupId, withTraining), CacheKind.MATCH)

    override suspend fun storedAgeGroupOverview(ageGroupId: String, withTraining: Boolean): AgeGroupOverview? =
        httpClient.storedGet(overviewUrl(ageGroupId, withTraining), CacheKind.MATCH)

    override suspend fun getAgeGroupHome(ageGroupId: String): com.sportssoftw.squadcall.model.AgeGroupHome =
        httpClient.cachedGet("${appConfig.baseUrl}/age-groups/$ageGroupId/home", CacheKind.MATCH)

    override suspend fun getAgeGroupStaff(ageGroupId: String): List<AgeGroupStaffMember> =
        httpClient.cachedGet("${appConfig.baseUrl}/age-groups/$ageGroupId/staff")

    override suspend fun addStaffToAgeGroup(ageGroupId: String, request: AddStaffToAgeGroupRequest) {
        httpClient.post("${appConfig.baseUrl}/age-groups/$ageGroupId/staff") {
            contentType(ContentType.Application.Json)
            setBody(request)
        }.handleResponse<Unit>()
    }

    override suspend fun removeStaffFromAgeGroup(ageGroupId: String, userId: String) {
        httpClient.delete("${appConfig.baseUrl}/age-groups/$ageGroupId/staff/$userId").handleResponse<Unit>()
    }

    override suspend fun leaveAgeGroup(ageGroupId: String, currentPassword: String) {
        httpClient.post("${appConfig.baseUrl}/age-groups/$ageGroupId/leave") {
            contentType(ContentType.Application.Json)
            setBody(LeaveAgeGroupRequest(currentPassword))
        }.handleResponse<Unit>()
    }

    override suspend fun deleteAgeGroup(ageGroupId: String) {
        httpClient.delete("${appConfig.baseUrl}/age-groups/$ageGroupId").handleResponse<Unit>()
    }

    override suspend fun updateAgeGroup(ageGroupId: String, request: UpdateAgeGroupRequest) {
        httpClient.patch("${appConfig.baseUrl}/age-groups/$ageGroupId") {
            contentType(ContentType.Application.Json)
            setBody(request)
        }.handleResponse<Unit>()
    }

    override suspend fun uploadAgeGroupLogo(ageGroupId: String, bytes: ByteArray): String =
        httpClient.put("${appConfig.baseUrl}/age-groups/$ageGroupId/logo") {
            setBody(ByteArrayContent(bytes, ContentType.Application.OctetStream))
        }.handleResponse<LogoResponse>().logoUrl

    override suspend fun deleteAgeGroupLogo(ageGroupId: String) {
        httpClient.delete("${appConfig.baseUrl}/age-groups/$ageGroupId/logo").handleResponse<Unit>()
    }
}
