package com.sportssoftw.squadcall.domain.usecase

import com.sportssoftw.squadcall.domain.repository.TeamRepository
import com.sportssoftw.squadcall.model.TeamOverview

/** The team screen's parts in one read (`GET /teams/{id}/overview`): details, season record and Full stats. */
class GetTeamOverviewUseCase(
    private val teamRepository: TeamRepository
) {
    suspend operator fun invoke(teamId: String): TeamOverview = teamRepository.getTeamOverview(teamId)
}
