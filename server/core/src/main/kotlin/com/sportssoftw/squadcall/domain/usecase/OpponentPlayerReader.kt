package com.sportssoftw.squadcall.domain.usecase

import com.sportssoftw.squadcall.domain.repository.MatchEventRepository
import com.sportssoftw.squadcall.domain.repository.MatchRepository
import com.sportssoftw.squadcall.domain.repository.OpponentPlayerRepository
import com.sportssoftw.squadcall.domain.repository.OpponentRepository
import com.sportssoftw.squadcall.domain.repository.TeamRepository
import com.sportssoftw.squadcall.model.MatchStatus
import com.sportssoftw.squadcall.model.Opponent
import com.sportssoftw.squadcall.model.OpponentPlayer
import com.sportssoftw.squadcall.model.OpponentPlayerAppearance
import com.sportssoftw.squadcall.model.OpponentPlayerSummary

/**
 * Turns opponent players into what the screens show: each one's opponent, how many games they were
 * seen in and the last of them. The games are read in batches (one query per table, however many
 * players), so a list of players costs the same few queries as one.
 */
class OpponentPlayerReader(
    private val opponentPlayerRepository: OpponentPlayerRepository,
    private val opponentRepository: OpponentRepository,
    private val matchRepository: MatchRepository,
    private val teamRepository: TeamRepository,
    private val matchEventRepository: MatchEventRepository
) {
    /** The summaries of [players], in the order given. */
    suspend fun summaries(players: List<OpponentPlayer>): List<OpponentPlayerSummary> {
        if (players.isEmpty()) return emptyList()
        val linked = opponentPlayerRepository.matchIdsByPlayers(players.map { it.id })
        val opponents = players.map { it.opponentId }.distinct().mapNotNull { opponentRepository.getOpponentById(it) }
        val games = gamesOf(opponents)
        return players.map { player ->
            val opponent = opponents.firstOrNull { it.id == player.opponentId }
            val seen = linked[player.id].orEmpty().mapNotNull { games[it] }.sortedByDescending { it.dateTime }
            OpponentPlayerSummary(
                player = player,
                opponentName = opponent?.name.orEmpty(),
                opponentShortName = opponent?.shortName,
                opponentLogoUrl = opponent?.logoUrl,
                gamesSeen = seen.size,
                lastSeen = seen.firstOrNull()
            )
        }
    }

    /** Every game [player] was seen in, newest first. */
    suspend fun appearances(player: OpponentPlayer): List<OpponentPlayerAppearance> {
        val linked = opponentPlayerRepository.matchIdsByPlayers(listOf(player.id))[player.id].orEmpty()
        val opponent = opponentRepository.getOpponentById(player.opponentId)
        val games = gamesOf(listOfNotNull(opponent))
        return linked.mapNotNull { games[it] }.sortedByDescending { it.dateTime }
    }

    /** Every game of these opponents, keyed by match id, as the appearance a player seen in it shows. */
    private suspend fun gamesOf(opponents: List<Opponent>): Map<String, OpponentPlayerAppearance> {
        if (opponents.isEmpty()) return emptyMap()
        val matches = opponents.flatMap { matchRepository.getMatchesByOpponent(it.id) }
        val teams = opponents.map { it.clubId }.distinct()
            .flatMap { teamRepository.getTeamsByClub(it) }
            .associateBy { it.id }
        val started = matches.filter { it.status in STARTED }.map { it.id }
        val scores = if (started.isEmpty()) emptyMap() else matchEventRepository.getScoresByMatches(started)
        return matches.associate { match ->
            val played = match.status in STARTED
            match.id to OpponentPlayerAppearance(
                matchId = match.id,
                dateTime = match.dateTime,
                teamName = teams[match.teamId]?.name.orEmpty(),
                matchType = match.type,
                ourScore = if (played) scores[match.id]?.ourScore ?: 0 else null,
                opponentScore = if (played) scores[match.id]?.opponentScore ?: 0 else null
            )
        }
    }

    private companion object {
        val STARTED = setOf(MatchStatus.LIVE, MatchStatus.HALF_TIME, MatchStatus.FINISHED)
    }
}
