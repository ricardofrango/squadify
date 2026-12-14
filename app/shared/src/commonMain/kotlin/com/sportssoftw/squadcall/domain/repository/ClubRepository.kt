package com.sportssoftw.squadcall.domain.repository

import com.sportssoftw.squadcall.model.ClubMembersOverview
import com.sportssoftw.squadcall.model.ClubRole
import com.sportssoftw.squadcall.model.Paging
import com.sportssoftw.squadcall.model.AddClubMembersRequest
import com.sportssoftw.squadcall.model.Club
import com.sportssoftw.squadcall.model.ClubDetailsResponse
import com.sportssoftw.squadcall.model.ClubHome
import com.sportssoftw.squadcall.model.ClubMemberSummary
import com.sportssoftw.squadcall.model.ClubPermissionsResponse
import com.sportssoftw.squadcall.model.UpdateClubPermissionsRequest
import com.sportssoftw.squadcall.model.UpdateClubRequest

interface ClubRepository {
    suspend fun getClubs(): List<Club>
    // The last copy the app kept of the reads above and below (TECHNICAL_DECISIONS §95); null when there is none.
    suspend fun storedClubs(): List<Club>? = null
    suspend fun storedClubById(clubId: String): ClubDetailsResponse? = null
    suspend fun storedClubHome(clubId: String): ClubHome? = null
    suspend fun getClubById(clubId: String): ClubDetailsResponse
    suspend fun getClubHome(clubId: String): ClubHome
    suspend fun getClubMembers(clubId: String): List<ClubMemberSummary>
    suspend fun addClubMembers(clubId: String, request: AddClubMembersRequest)
    // One page of Club settings → Members ([role] and [query] narrow it on the server), or just
    // [userId] (Member details); the pending invites and role counts come whole.
    suspend fun getClubMembersPage(
        clubId: String,
        role: ClubRole?,
        query: String,
        userId: String?,
        offset: Int,
        limit: Int = Paging.PAGE_SIZE
    ): ClubMembersOverview
    suspend fun updateClubMemberRole(clubId: String, userId: String, role: ClubRole)
    suspend fun removeClubMember(clubId: String, userId: String)
    suspend fun resendClubInvite(clubId: String, inviteId: String)
    suspend fun cancelClubInvite(clubId: String, inviteId: String)
    suspend fun updateClub(clubId: String, request: UpdateClubRequest)
    /** Uploads [bytes] (PNG or JPEG) as the club's logo; returns the new logo path. */
    suspend fun uploadClubLogo(clubId: String, bytes: ByteArray): String
    suspend fun deleteClubLogo(clubId: String)
    suspend fun getClubPermissions(clubId: String): ClubPermissionsResponse
    suspend fun updateClubPermissions(clubId: String, request: UpdateClubPermissionsRequest)
}
