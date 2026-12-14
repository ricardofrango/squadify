package com.sportssoftw.squadcall.domain.usecase

import com.sportssoftw.squadcall.domain.repository.TeamRepository
import com.sportssoftw.squadcall.model.TeamOverview

/** The team screen's parts in one read (`GET /teams/{id}/overview`): details, season record and Full stats. */
class GetTeamOverviewUseCase(
    private val teamRepository: TeamRepository
) {
    suspend operator fun invoke(teamId: String): TeamOverview = teamRepository.getTeamOverview(teamId)

    /** The last overview the app kept for the team, to show while [invoke] reads the fresh one; null when there is none. */
    suspend fun stored(teamId: String): TeamOverview? = teamRepository.storedTeamOverview(teamId)
}
