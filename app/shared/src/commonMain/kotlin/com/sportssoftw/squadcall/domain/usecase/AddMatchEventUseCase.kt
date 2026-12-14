package com.sportssoftw.squadcall.domain.usecase

import com.sportssoftw.squadcall.domain.repository.MatchRepository
import com.sportssoftw.squadcall.model.CreateMatchEventRequest

class AddMatchEventUseCase(
    private val matchRepository: MatchRepository
) {
    suspend operator fun invoke(matchId: String, request: CreateMatchEventRequest) =
        matchRepository.addMatchEvent(matchId, request)

    /** The event and the match's events and score after it, in one answer (a goal, a card: the score may change). */
    suspend fun withState(matchId: String, request: CreateMatchEventRequest) =
        matchRepository.addMatchEventWithState(matchId, request)
}
