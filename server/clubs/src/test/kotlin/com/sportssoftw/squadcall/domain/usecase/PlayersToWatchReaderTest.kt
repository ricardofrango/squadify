package com.sportssoftw.squadcall.domain.usecase

import com.sportssoftw.squadcall.domain.repository.MatchEventRepository
import com.sportssoftw.squadcall.domain.repository.MatchRepository
import com.sportssoftw.squadcall.domain.repository.OpponentPlayerRepository
import com.sportssoftw.squadcall.domain.repository.OpponentRepository
import com.sportssoftw.squadcall.domain.repository.TeamRepository
import com.sportssoftw.squadcall.model.AgeGroup
import com.sportssoftw.squadcall.model.Match
import com.sportssoftw.squadcall.model.MatchStatus
import com.sportssoftw.squadcall.model.Opponent
import com.sportssoftw.squadcall.model.OpponentPlayer
import com.sportssoftw.squadcall.model.Team
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

/**
 * The pre-match list: a player qualifies when seen in a game of this age group, or born in its years. Most
 * recently seen first, at most five shown, with the full count.
 */
class PlayersToWatchReaderTest {

    private val opponentPlayerRepository = mockk<OpponentPlayerRepository>()
    private val opponentRepository = mockk<OpponentRepository>()
    private val matchRepository = mockk<MatchRepository>()
    private val teamRepository = mockk<TeamRepository>()
    private val matchEventRepository = mockk<MatchEventRepository>(relaxed = true)
    private val reader = OpponentPlayerReader(opponentPlayerRepository, opponentRepository, matchRepository, teamRepository, matchEventRepository)
    private val playersToWatch = PlayersToWatchReader(opponentPlayerRepository, matchRepository, teamRepository, reader)

    private val clubId = "club-1"
    private val opponentId = "opp-1"
    private val ageGroup = AgeGroup("ag-1", clubId, "Sub-15", "s-1", startYear = 2011, endYear = 2011)
    private val upcoming = Match("m-now", clubId, "t-1", opponentId, dateTime = Instant.fromEpochMilliseconds(9_999), status = MatchStatus.SCHEDULED)

    init {
        coEvery { opponentRepository.getOpponentById(opponentId) } returns Opponent(opponentId, clubId, "AD Fontelas", shortName = "FON")
        coEvery { teamRepository.getTeamsByClub(clubId) } returns listOf(team("t-1", "ag-1"), team("t-2", "ag-2"))
        coEvery { matchEventRepository.getScoresByMatches(any()) } returns emptyMap()
    }

    private fun team(id: String, ageGroupId: String) = Team(id, clubId, ageGroupId, "s-1", "Team $id", "A", active = true)

    private fun game(id: String, teamId: String, at: Long) =
        Match(id, clubId, teamId, opponentId, dateTime = Instant.fromEpochMilliseconds(at), status = MatchStatus.FINISHED)

    private fun player(id: String, birthYear: Int?) = OpponentPlayer(id, opponentId, name = "P $id", birthYear = birthYear)

    /** Stubs the opponent's players, which of them were linked to which game, and the games themselves. */
    private fun stub(players: List<OpponentPlayer>, links: Map<String, List<String>>, games: List<Match>) {
        coEvery { opponentPlayerRepository.getByOpponent(opponentId) } returns players
        coEvery { opponentPlayerRepository.matchIdsByPlayers(any()) } returns links
        coEvery { matchRepository.getMatchesByOpponent(opponentId) } returns games
    }

    @Test
    fun aPlayerSeenInAGameOfThisAgeGroupQualifies() = runBlocking<Unit> {
        stub(listOf(player("p1", birthYear = null)), mapOf("p1" to listOf("g1")), listOf(game("g1", "t-1", 1_000)))

        val result = playersToWatch.forMatch(upcoming, ageGroup)

        assertEquals(listOf("p1"), result.players.map { it.player.id })
        assertEquals(1, result.count)
    }

    @Test
    fun aPlayerBornInTheAgeGroupsYearsQualifiesWithoutBeingSeen() = runBlocking<Unit> {
        stub(listOf(player("p2", birthYear = 2011)), emptyMap(), emptyList())

        val result = playersToWatch.forMatch(upcoming, ageGroup)

        assertEquals(listOf("p2"), result.players.map { it.player.id })
    }

    @Test
    fun aPlayerSeenOnlyInAnotherAgeGroupAndBornOutOfRangeDoesNotQualify() = runBlocking<Unit> {
        stub(
            listOf(player("p3", birthYear = 2009)),
            mapOf("p3" to listOf("g2")),
            listOf(game("g2", "t-2", 1_000))
        )

        val result = playersToWatch.forMatch(upcoming, ageGroup)

        assertEquals(emptyList(), result.players)
        assertEquals(0, result.count)
    }

    @Test
    fun aPlayerWithNoYearNotSeenHereDoesNotQualify() = runBlocking<Unit> {
        stub(listOf(player("p4", birthYear = null)), emptyMap(), emptyList())

        val result = playersToWatch.forMatch(upcoming, ageGroup)

        assertEquals(0, result.count)
    }

    @Test
    fun theMostRecentlySeenComeFirst() = runBlocking<Unit> {
        stub(
            listOf(player("older", birthYear = 2011), player("newer", birthYear = 2011)),
            mapOf("older" to listOf("g1"), "newer" to listOf("g2")),
            listOf(game("g1", "t-1", 5_000), game("g2", "t-1", 9_000))
        )

        val result = playersToWatch.forMatch(upcoming, ageGroup)

        assertEquals(listOf("newer", "older"), result.players.map { it.player.id })
    }

    @Test
    fun atMostFiveAreShownButTheCountIsAll() = runBlocking<Unit> {
        val players = (1..7).map { player("p$it", birthYear = 2011) }
        stub(players, emptyMap(), emptyList())

        val result = playersToWatch.forMatch(upcoming, ageGroup)

        assertEquals(5, result.players.size)
        assertEquals(7, result.count)
    }

    @Test
    fun anOpponentWithNoPlayersHasNone() = runBlocking<Unit> {
        stub(emptyList(), emptyMap(), emptyList())

        val result = playersToWatch.forMatch(upcoming, ageGroup)

        assertEquals(0, result.count)
    }
}
