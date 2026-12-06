package com.sportssoftw.squadcall.domain.usecase

import com.sportssoftw.squadcall.domain.access.AccessPolicy
import com.sportssoftw.squadcall.domain.access.scope
import com.sportssoftw.squadcall.domain.repository.ClubRepository
import com.sportssoftw.squadcall.domain.repository.MatchEventRepository
import com.sportssoftw.squadcall.domain.repository.MatchRepository
import com.sportssoftw.squadcall.domain.repository.OpponentRepository
import com.sportssoftw.squadcall.domain.service.ClubMatchesBus
import com.sportssoftw.squadcall.domain.service.LiveMatchBus
import com.sportssoftw.squadcall.domain.service.TransactionManager
import com.sportssoftw.squadcall.exception.ConflictException
import com.sportssoftw.squadcall.exception.ForbiddenException
import com.sportssoftw.squadcall.exception.NotFoundException
import com.sportssoftw.squadcall.exception.ValidationException
import com.sportssoftw.squadcall.model.ClubMatchesUpdate
import com.sportssoftw.squadcall.model.LiveMatchUpdate
import com.sportssoftw.squadcall.model.Match
import com.sportssoftw.squadcall.model.MatchLineup
import com.sportssoftw.squadcall.model.MatchStatus
import com.sportssoftw.squadcall.model.UpdateMatchRequest
import com.sportssoftw.squadcall.model.canChangeTeamSize
import com.sportssoftw.squadcall.model.defaultFormation
import com.sportssoftw.squadcall.model.formationText

/**
 * Partial update of a scheduled match's own data (opponent, kick-off, location, notes) -- not its
 * status or call-ups, which have their own use cases. Same gate as creating one: a club
 * admin/coordinator or a coach of the match's age group. A finished or cancelled match is a closed
 * record and can't be edited at all (type included).
 *
 * Its team size (how many a side) can change until kickoff. The pitch then goes back to the new
 * size's default formation, keeping the players whose position still exists.
 */
class UpdateMatchUseCase(
    private val matchRepository: MatchRepository,
    private val opponentRepository: OpponentRepository,
    private val accessPolicy: AccessPolicy,
    private val notifyMatchEventUseCase: NotifyMatchEventUseCase,
    private val clubMatchesBus: ClubMatchesBus,
    private val transactionManager: TransactionManager,
    private val clubRepository: ClubRepository,
    private val matchEventRepository: MatchEventRepository,
    private val liveMatchBus: LiveMatchBus
) {
    suspend operator fun invoke(
        userId: String,
        matchId: String,
        request: UpdateMatchRequest
    ): Boolean {
        var scheduleChanged = false
        var updated: Match? = null
        var resized: LiveMatchUpdate? = null

        val success = transactionManager.runInTransaction {
            val match = matchRepository.getMatchById(matchId) ?: throw NotFoundException("Match not found")

            accessPolicy.requireManageMatch(userId, match.scope, "Only admins, coordinators, or team coaches can edit a match")

            if (match.status == MatchStatus.FINISHED || match.status == MatchStatus.CANCELLED) {
                throw ConflictException("A finished or cancelled match can't be edited")
            }

            request.halves?.let { halves ->
                if (halves !in 1..2) throw ValidationException("A match is played in 1 or 2 halves")
                // The format drives the live console (half time or not), so it's fixed once play starts.
                if (halves != match.halves && match.status != MatchStatus.SCHEDULED) {
                    throw ConflictException("The number of halves can only be changed before kickoff")
                }
            }

            // Before kickoff only: the live clock and the game's record run on the length it was started with.
            request.halfLengthMinutes?.let { minutes ->
                requireHalfLengthMinutes(minutes)
                if (minutes != match.plannedHalfLengthMinutes && match.status != MatchStatus.SCHEDULED) {
                    throw ConflictException("The half length can only be changed before kickoff")
                }
            }

            val newTeamSize = request.teamSize?.let { size ->
                if (size == match.teamSize) return@let null
                // The live console was played with it, so it's fixed once play starts.
                if (!match.canChangeTeamSize) throw ConflictException("The team size can only be changed before kickoff")
                val club = clubRepository.getClubById(match.clubId) ?: throw NotFoundException("Club not found")
                requireMatchTeamSize(size, club)
                size
            }

            request.opponentId?.let { opponentId ->
                val opponent = opponentRepository.getOpponentById(opponentId)
                    ?: throw NotFoundException("Opponent not found")
                if (opponent.clubId != match.clubId) {
                    throw ForbiddenException("Opponent does not belong to this club")
                }
            }

            val merged = match.copy(
                opponentId = request.opponentId ?: match.opponentId,
                dateTime = request.dateTime ?: match.dateTime,
                // Null keeps it; blank clears it (a match moved to neutral ground has none).
                location = request.location.let { if (it != null) it.trim().ifBlank { null } else match.location },
                notes = request.notes ?: match.notes,
                type = request.type ?: match.type,
                halves = request.halves ?: match.halves,
                plannedHalfLengthMinutes = request.halfLengthMinutes ?: match.plannedHalfLengthMinutes,
                venue = request.venue ?: match.venue,
                teamSize = newTeamSize ?: match.teamSize
            )

            // Only the schedule-relevant fields warrant a "match updated" push -- a notes-only edit
            // isn't a schedule change (see TECHNICAL_DECISIONS.md's push-notifications section).
            scheduleChanged = merged.opponentId != match.opponentId ||
                merged.dateTime != match.dateTime ||
                merged.location != match.location

            updated = merged

            val saved = matchRepository.updateMatch(merged)
            // A new size has its own formation: the default one, with whoever stands in a position
            // that still exists.
            if (newTeamSize != null) {
                val slots = matchRepository.getCallUpsForMatch(matchId)
                    .mapNotNull { c -> c.callUp.pitchSlot?.takeIf { it < newTeamSize }?.let { it to c.callUp.playerId } }
                    .toMap()
                val lineup = MatchLineup(defaultFormation(newTeamSize).formationText(), slots)
                matchRepository.setLineup(matchId, lineup.formation, slots)
                updated = merged.copy(formation = lineup.formation)
                resized = LiveMatchUpdate(score = matchEventRepository.getScoreByMatch(matchId), match = updated, lineup = lineup)
            }
            saved
        }

        // Sent after the transaction commits -- a failed/slow push must never roll back the update.
        if (success) {
            if (scheduleChanged) {
                notifyMatchEventUseCase(matchId, MatchNotificationEvent.RESCHEDULED, causedBy = userId)
            }
            updated?.let { clubMatchesBus.publish(it.clubId, ClubMatchesUpdate(match = it)) }
            // Anyone placing the starters sees the new pitch at once.
            resized?.let { liveMatchBus.publish(matchId, it) }
        }
        return success
    }
}
