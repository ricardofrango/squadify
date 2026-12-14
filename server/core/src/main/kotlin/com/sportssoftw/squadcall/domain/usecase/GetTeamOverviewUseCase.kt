package com.sportssoftw.squadcall.domain.usecase

import com.sportssoftw.squadcall.model.TeamOverview

/**
 * The team screen in one read (`GET /teams/{id}/overview`, TECHNICAL_DECISIONS §94): the details, which refuse the
 * whole thing to someone who may not see the team, and the season record and Full stats, each as its own route gives
 * them ([overviewSection]: a part the plan doesn't have comes back missing, with its reason).
 */
class GetTeamOverviewUseCase(
    private val teamDetails: GetTeamDetailsUseCase,
    private val seasonRecord: GetTeamSeasonRecordUseCase,
    private val fullStats: GetFullStatsUseCase
) {
    suspend operator fun invoke(userId: String, teamId: String): TeamOverview = TeamOverview(
        details = teamDetails(userId, teamId),
        seasonRecord = overviewSection("season record") { seasonRecord(userId, teamId) },
        fullStats = overviewSection("full stats") { fullStats.team(userId, teamId) }
    )
}
