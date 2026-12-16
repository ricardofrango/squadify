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
import com.sportssoftw.squadcall.model.EditMatchEventRequest
import com.sportssoftw.squadcall.model.LiveMatchUpdate
import com.sportssoftw.squadcall.model.MatchEventsState
import com.sportssoftw.squadcall.model.MatchStatus
import com.sportssoftw.squadcall.model.SubstitutionMoveCheck
import com.sportssoftw.squadcall.model.checkEventEdit
import com.sportssoftw.squadcall.model.elapsedMatchSeconds
import com.sportssoftw.squadcall.model.eventsAfterEdit
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * Edits a logged goal or card in place (minute, half, scorer, assist, goalkeeper, card colour: see
 * [EditMatchEventRequest]), during the game (LIVE, HALF_TIME: the live manager only) or after it (FINISHED,
 * not entered after the game). The shared rule ([checkEventEdit]) runs inside the save's transaction and
 * refuses an edit that would make the game impossible ([SubstitutionClashException]). Only the edited
 * record and, for our goal, its linked assist change: the assist follows the goal's minute and half and is
 * changed, created or removed with the assist choice; no other record is touched and the score never changes.
 * After full time the players' stats lines are rebuilt, each keeping its started and rating.
 */
class EditMatchEventUseCase(
    private val matchRepository: MatchRepository,
    private val matchEventRepository: MatchEventRepository,
    private val matchPlayerStatsRepository: MatchPlayerStatsRepository,
    private val liveMatchBus: LiveMatchBus,
    private val accessPolicy: AccessPolicy,
    private val clubMatchesBus: ClubMatchesBus,
    private val transactionManager: TransactionManager,
    private val now: () -> Instant = { Clock.System.now() }
) {
    suspend operator fun invoke(userId: String, matchId: String, eventId: String, request: EditMatchEventRequest): MatchEventsState =
        transactionManager.runInTransaction {
            val match = matchRepository.getMatchById(matchId) ?: throw NotFoundException("Match not found")
            accessPolicy.requireManageLiveMatch(userId, match.scope, "Insufficient permissions to change this match's events")
            when (match.status) {
                MatchStatus.LIVE, MatchStatus.HALF_TIME -> match.requireLiveManager(userId)
                MatchStatus.FINISHED -> if (match.enteredAfterGame) notEditable()
                else -> notEditable()
            }
            val liveMinute = if (match.status == MatchStatus.LIVE) elapsedMatchSeconds(match, now()) / 60 else null

            val callUps = matchRepository.getCallUpsForMatch(matchId).map { it.callUp }
            val before = matchEventRepository.getEventsByMatch(matchId)
            if (before.none { it.id == eventId }) throw NotFoundException("Event not found")
            val check = checkEventEdit(match, callUps, before, eventId, request, liveMinute)
            if (check is SubstitutionMoveCheck.Refused) throw SubstitutionClashException(check.clash)

            // What the edit changes, from the same function the rule judged: rewritten records, a created
            // assist, a removed assist. Every other record is left alone.
            val after = eventsAfterEdit(before, eventId, request, newAssistId = Uuid.random().toString())
            val beforeById = before.associateBy { it.id }
            val afterIds = after.map { it.id }.toSet()
            val changed = after.filter { beforeById[it.id] != null && beforeById[it.id] != it }
            val created = after.filter { it.id !in beforeById }
            val removed = before.filter { it.id !in afterIds }
            // An edit that changes nothing writes and publishes nothing (no stats rebuild either).
            if (changed.isEmpty() && created.isEmpty() && removed.isEmpty()) {
                return@runInTransaction MatchEventsState(before, matchEventRepository.getScoreByMatch(matchId))
            }
            changed.forEach { matchEventRepository.updateEvent(it) }
            created.forEach { matchEventRepository.addEvent(it) }
            removed.forEach { matchEventRepository.deleteEvent(it.id) }
            val saved = matchEventRepository.getEventsByMatch(matchId)

            // A match finished before post-match stats existed has none, and still gets none.
            if (match.status == MatchStatus.FINISHED && match.fullTimeMinute != null) {
                val previous = matchPlayerStatsRepository.getByMatch(matchId).associateBy { it.playerId }
                val counted = MatchPlayerStatsCalculator.calculate(match, callUps, saved)
                matchPlayerStatsRepository.replaceForMatch(matchId, counted.map { line ->
                    previous[line.playerId]?.let { was -> line.copy(started = was.started, rating = was.rating) } ?: line
                })
            }

            val score = matchEventRepository.getScoreByMatch(matchId)
            (changed + created).forEach { liveMatchBus.publish(matchId, LiveMatchUpdate(it, score)) }
            removed.forEach { liveMatchBus.publish(matchId, LiveMatchUpdate(score = score, deletedEventId = it.id)) }
            clubMatchesBus.publish(match.clubId, ClubMatchesUpdate(score = score))

            MatchEventsState(saved, score)
        }

    private fun notEditable(): Nothing =
        throw ValidationException("A goal or card can only be edited during the game or after it")
}
