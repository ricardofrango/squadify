package com.sportssoftw.squadcall.domain.usecase

import com.sportssoftw.squadcall.domain.access.AccessPolicy
import com.sportssoftw.squadcall.domain.access.scope
import com.sportssoftw.squadcall.domain.repository.MatchEventRepository
import com.sportssoftw.squadcall.domain.repository.MatchPlayerStatsRepository
import com.sportssoftw.squadcall.domain.repository.MatchRepository
import com.sportssoftw.squadcall.domain.service.ClubMatchesBus
import com.sportssoftw.squadcall.domain.service.LiveMatchBus
import com.sportssoftw.squadcall.domain.service.TransactionManager
import com.sportssoftw.squadcall.domain.stats.MatchPlayerStatsCalculator
import com.sportssoftw.squadcall.exception.NotFoundException
import com.sportssoftw.squadcall.exception.SubstitutionClashException
import com.sportssoftw.squadcall.exception.ValidationException
import com.sportssoftw.squadcall.model.ClubMatchesUpdate
import com.sportssoftw.squadcall.model.LiveMatchUpdate
import com.sportssoftw.squadcall.model.MatchEventsState
import com.sportssoftw.squadcall.model.MatchStatus
import com.sportssoftw.squadcall.model.MoveSubstitutionRequest
import com.sportssoftw.squadcall.model.SubstitutionMoveCheck
import com.sportssoftw.squadcall.model.checkSubstitutionMove
import com.sportssoftw.squadcall.model.elapsedMatchSeconds
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * Moves a logged substitution (its SUBSTITUTION_OUT and SUBSTITUTION_IN, together) to another minute
 * and half, during the game (LIVE, HALF_TIME: the live manager only) or after it (FINISHED, not entered
 * after the game). The shared rule ([checkSubstitutionMove]) runs inside the save's transaction and
 * refuses a move that would make the game impossible ([SubstitutionClashException]); nothing else is
 * ever changed: goals, cards, the goalkeeper on the opponent's goals and saved arrangements stay as
 * recorded. After full time the players' stats lines are rebuilt, each keeping its started and rating.
 */
class MoveSubstitutionUseCase(
    private val matchRepository: MatchRepository,
    private val matchEventRepository: MatchEventRepository,
    private val matchPlayerStatsRepository: MatchPlayerStatsRepository,
    private val liveMatchBus: LiveMatchBus,
    private val accessPolicy: AccessPolicy,
    private val clubMatchesBus: ClubMatchesBus,
    private val transactionManager: TransactionManager,
    private val now: () -> Instant = { Clock.System.now() }
) {
    suspend operator fun invoke(userId: String, matchId: String, request: MoveSubstitutionRequest): MatchEventsState =
        transactionManager.runInTransaction {
            val match = matchRepository.getMatchById(matchId) ?: throw NotFoundException("Match not found")
            accessPolicy.requireManageLiveMatch(userId, match.scope, "Insufficient permissions to change this match's substitutions")
            when (match.status) {
                MatchStatus.LIVE, MatchStatus.HALF_TIME -> match.requireLiveManager(userId)
                MatchStatus.FINISHED -> if (match.enteredAfterGame) notEditable()
                else -> notEditable()
            }
            val liveMinute = if (match.status == MatchStatus.LIVE) elapsedMatchSeconds(match, now()) / 60 else null

            val callUps = matchRepository.getCallUpsForMatch(matchId).map { it.callUp }
            val events = matchEventRepository.getEventsByMatch(matchId)
            val check = checkSubstitutionMove(
                match, callUps, events, request.outEventId, request.inEventId, request.minute, request.period, liveMinute
            )
            if (check is SubstitutionMoveCheck.Refused) throw SubstitutionClashException(check.clash)

            // The rule only allows a real pair, so both records are there. They keep their createdAt.
            val movedOut = events.first { it.id == request.outEventId }.copy(minute = request.minute, period = request.period)
            val movedIn = events.first { it.id == request.inEventId }.copy(minute = request.minute, period = request.period)
            matchEventRepository.updateEvent(movedOut)
            matchEventRepository.updateEvent(movedIn)
            val after = matchEventRepository.getEventsByMatch(matchId)

            // A match finished before post-match stats existed has none, and still gets none.
            if (match.status == MatchStatus.FINISHED && match.fullTimeMinute != null) {
                val previous = matchPlayerStatsRepository.getByMatch(matchId).associateBy { it.playerId }
                val counted = MatchPlayerStatsCalculator.calculate(match, callUps, after)
                matchPlayerStatsRepository.replaceForMatch(matchId, counted.map { line ->
                    previous[line.playerId]?.let { before -> line.copy(started = before.started, rating = before.rating) } ?: line
                })
            }

            val score = matchEventRepository.getScoreByMatch(matchId)
            liveMatchBus.publish(matchId, LiveMatchUpdate(movedOut, score))
            liveMatchBus.publish(matchId, LiveMatchUpdate(movedIn, score))
            clubMatchesBus.publish(match.clubId, ClubMatchesUpdate(score = score))

            MatchEventsState(after, score)
        }

    private fun notEditable(): Nothing =
        throw ValidationException("A substitution's minute can only be changed during the game or after it")
}
