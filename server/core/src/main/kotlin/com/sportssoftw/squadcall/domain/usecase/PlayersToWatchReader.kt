package com.sportssoftw.squadcall.domain.usecase

import com.sportssoftw.squadcall.domain.repository.MatchRepository
import com.sportssoftw.squadcall.domain.repository.OpponentPlayerRepository
import com.sportssoftw.squadcall.domain.repository.TeamRepository
import com.sportssoftw.squadcall.model.AgeGroup
import com.sportssoftw.squadcall.model.Match
import com.sportssoftw.squadcall.model.OpponentPlayerSummary

/**
 * The pre-match list ("Jogadores a observar"): the opponent players to be aware of for [match], which is
 * played by [ageGroup]. A player qualifies when they were seen in a game of this age group, or their birth
 * year falls in the age group's years (startYear and endYear, either order). The most recently seen come
 * first. At most [LIMIT] are returned; [Result.count] is how many qualify in all.
 *
 * The reads are batched: the opponent's players, their game links, and the opponent's games, one query each.
 */
class PlayersToWatchReader(
    private val opponentPlayerRepository: OpponentPlayerRepository,
    private val matchRepository: MatchRepository,
    private val teamRepository: TeamRepository,
    private val reader: OpponentPlayerReader
) {
    class Result(val players: List<OpponentPlayerSummary>, val count: Int)

    suspend fun forMatch(match: Match, ageGroup: AgeGroup): Result {
        val opponentPlayers = opponentPlayerRepository.getByOpponent(match.opponentId)
        if (opponentPlayers.isEmpty()) return Result(emptyList(), 0)

        val linked = opponentPlayerRepository.matchIdsByPlayers(opponentPlayers.map { it.id })
        val games = matchRepository.getMatchesByOpponent(match.opponentId)
        val ageGroupOfTeam = teamRepository.getTeamsByClub(match.clubId).associate { it.id to it.ageGroupId }
        val gamesOfThisAgeGroup = games.filter { ageGroupOfTeam[it.teamId] == ageGroup.id }.map { it.id }.toSet()
        val dateOf = games.associate { it.id to it.dateTime }
        val oldest = minOf(ageGroup.startYear, ageGroup.endYear)
        val youngest = maxOf(ageGroup.startYear, ageGroup.endYear)

        val qualifying = opponentPlayers.mapNotNull { player ->
            val seen = linked[player.id].orEmpty()
            val seenHere = seen.any { it in gamesOfThisAgeGroup }
            val inYears = player.birthYear?.let { it in oldest..youngest } ?: false
            if (seenHere || inYears) player to seen.mapNotNull { dateOf[it] }.maxOrNull() else null
        }.sortedByDescending { (_, lastSeen) -> lastSeen?.toEpochMilliseconds() ?: Long.MIN_VALUE }

        return Result(
            players = reader.summaries(qualifying.take(LIMIT).map { it.first }),
            count = qualifying.size
        )
    }

    companion object {
        const val LIMIT = 5
    }
}
