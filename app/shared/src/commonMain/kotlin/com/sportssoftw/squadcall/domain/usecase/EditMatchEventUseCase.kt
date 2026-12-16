package com.sportssoftw.squadcall.domain.usecase

import com.sportssoftw.squadcall.domain.repository.MatchRepository
import com.sportssoftw.squadcall.model.EditMatchEventRequest
import com.sportssoftw.squadcall.model.MatchEventsState

/** Edits a logged goal or card in place (TECHNICAL_DECISIONS §100, §101); the answer is the match's events and score after it. */
class EditMatchEventUseCase(
    private val matchRepository: MatchRepository
) {
    suspend operator fun invoke(matchId: String, eventId: String, request: EditMatchEventRequest): MatchEventsState =
        matchRepository.editEvent(matchId, eventId, request)
}
