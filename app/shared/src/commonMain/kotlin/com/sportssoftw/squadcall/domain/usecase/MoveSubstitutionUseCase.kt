package com.sportssoftw.squadcall.domain.usecase

import com.sportssoftw.squadcall.domain.repository.MatchRepository
import com.sportssoftw.squadcall.model.MatchEventsState
import com.sportssoftw.squadcall.model.MoveSubstitutionRequest

class MoveSubstitutionUseCase(
    private val matchRepository: MatchRepository
) {
    suspend operator fun invoke(matchId: String, request: MoveSubstitutionRequest): MatchEventsState =
        matchRepository.moveSubstitution(matchId, request)
}
