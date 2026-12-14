package com.sportssoftw.squadcall.domain.repository

import com.sportssoftw.squadcall.model.AddStaffToAgeGroupRequest
import com.sportssoftw.squadcall.model.AgeGroup
import com.sportssoftw.squadcall.model.AgeGroupDetails
import com.sportssoftw.squadcall.model.AgeGroupOverview
import com.sportssoftw.squadcall.model.AgeGroupStaffMember
import com.sportssoftw.squadcall.model.CreateAgeGroupsRequest

interface AgeGroupRepository {
    suspend fun getAgeGroups(clubId: String): List<AgeGroup>
    suspend fun createAgeGroups(request: CreateAgeGroupsRequest): List<AgeGroup>
    suspend fun updateAgeGroup(ageGroupId: String, request: com.sportssoftw.squadcall.model.UpdateAgeGroupRequest)
    /** Deletes the age group for good, with its teams, games and training (and on the coach server its lone players). */
    suspend fun deleteAgeGroup(ageGroupId: String)
    suspend fun getAgeGroupDetails(ageGroupId: String): AgeGroupDetails
    /**
     * The age group screen's parts in one read (`/overview`): details, Home's open items, season record, Full stats and,
     * with [withTraining], the training plans and sessions. A part the plan or role doesn't give comes back missing, with why.
     */
    suspend fun getAgeGroupOverview(ageGroupId: String, withTraining: Boolean): AgeGroupOverview
    /** The last copy of that read the app kept, of any age, to show at once while the fresh one is read; null when there is none (TECHNICAL_DECISIONS §95). */
    suspend fun storedAgeGroups(clubId: String): List<AgeGroup>? = null
    suspend fun storedAgeGroupOverview(ageGroupId: String, withTraining: Boolean): AgeGroupOverview? = null
    /** The age group Home tab's open items, for what the signed-in user may act on (both servers). */
    suspend fun getAgeGroupHome(ageGroupId: String): com.sportssoftw.squadcall.model.AgeGroupHome
    suspend fun getAgeGroupSeasonRecord(ageGroupId: String): com.sportssoftw.squadcall.model.AgeGroupSeasonRecord
    suspend fun getAgeGroupFullStats(ageGroupId: String): com.sportssoftw.squadcall.model.FullStatsData
    suspend fun getAgeGroupStaff(ageGroupId: String): List<AgeGroupStaffMember>
    suspend fun addStaffToAgeGroup(ageGroupId: String, request: AddStaffToAgeGroupRequest)
    // The coach server only, for now (TECHNICAL_DECISIONS §72): the owner takes someone off the age group.
    suspend fun removeStaffFromAgeGroup(ageGroupId: String, userId: String)
    /** The coach server only: a staff member leaves this one age group, with their current password. */
    suspend fun leaveAgeGroup(ageGroupId: String, currentPassword: String)
    /** Uploads or replaces the age group's crest (the coach app); returns its path. */
    suspend fun uploadAgeGroupLogo(ageGroupId: String, bytes: ByteArray): String
    /** Removes the age group's crest; it shows initials again. */
    suspend fun deleteAgeGroupLogo(ageGroupId: String)
}
