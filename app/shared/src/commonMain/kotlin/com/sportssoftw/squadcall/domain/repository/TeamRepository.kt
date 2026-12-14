package com.sportssoftw.squadcall.domain.repository

import com.sportssoftw.squadcall.model.CreateTeamsRequest
import com.sportssoftw.squadcall.model.Team
import com.sportssoftw.squadcall.model.TeamDetails
import com.sportssoftw.squadcall.model.TeamOverview
import com.sportssoftw.squadcall.model.TeamSeasonRecord

interface TeamRepository {
    suspend fun getTeams(clubId: String): List<Team>
    suspend fun storedTeams(clubId: String): List<Team>? = null
    suspend fun getTeamDetails(teamId: String): TeamDetails
    /** The team screen's parts in one read (`/overview`): details, season record and Full stats; a part the plan doesn't give comes back missing, with why. */
    suspend fun getTeamOverview(teamId: String): TeamOverview
    /** The last copy of that read the app kept, of any age, to show at once while the fresh one is read; null when there is none (TECHNICAL_DECISIONS §95). */
    suspend fun storedTeamOverview(teamId: String): TeamOverview? = null
    suspend fun getTeamSeasonRecord(teamId: String): TeamSeasonRecord
    suspend fun getTeamFullStats(teamId: String): com.sportssoftw.squadcall.model.FullStatsData
    suspend fun createTeams(request: CreateTeamsRequest): List<Team>
    suspend fun updateTeam(teamId: String, request: com.sportssoftw.squadcall.model.UpdateTeamRequest)
    // Deletes the team and all its matches (`DELETE /teams/{id}`).
    suspend fun deleteTeam(teamId: String)
}
