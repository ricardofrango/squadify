package com.sportssoftw.squadcall.domain.usecase

import com.sportssoftw.squadcall.domain.access.ClubAccessPolicy
import com.sportssoftw.squadcall.domain.repository.AgeGroupRepository
import com.sportssoftw.squadcall.domain.repository.ClubPermissionRepository
import com.sportssoftw.squadcall.domain.repository.ClubRepository
import com.sportssoftw.squadcall.domain.repository.MatchEventRepository
import com.sportssoftw.squadcall.domain.repository.MatchRepository
import com.sportssoftw.squadcall.domain.repository.OpponentRepository
import com.sportssoftw.squadcall.domain.repository.PlayerRepository
import com.sportssoftw.squadcall.domain.repository.SeasonRepository
import com.sportssoftw.squadcall.domain.repository.TeamRepository
import com.sportssoftw.squadcall.domain.repository.UserRepository
import com.sportssoftw.squadcall.domain.service.TransactionManager
import com.sportssoftw.squadcall.exception.ForbiddenException
import com.sportssoftw.squadcall.exception.NotFoundException
import com.sportssoftw.squadcall.model.AgeGroup
import com.sportssoftw.squadcall.model.Club
import com.sportssoftw.squadcall.model.ClubRole
import com.sportssoftw.squadcall.model.ClubStatus
import com.sportssoftw.squadcall.model.Match
import com.sportssoftw.squadcall.model.MatchScore
import com.sportssoftw.squadcall.model.MatchStatus
import com.sportssoftw.squadcall.model.Opponent
import com.sportssoftw.squadcall.model.SportType
import com.sportssoftw.squadcall.model.Team
import com.sportssoftw.squadcall.model.User
import com.sportssoftw.squadcall.model.UserStatus
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

class GetOpponentDetailsUseCaseTest {

    private val opponentRepository = mockk<OpponentRepository>()
    private val clubRepository = mockk<ClubRepository>()
    private val matchRepository = mockk<MatchRepository>()
    private val matchEventRepository = mockk<MatchEventRepository>()
    private val teamRepository = mockk<TeamRepository>()
    private val seasonRepository = mockk<SeasonRepository>()
    private val ageGroupRepository = mockk<AgeGroupRepository>()
    private val playerRepository = mockk<PlayerRepository>()
    private val userRepository = mockk<UserRepository>()
    private val transactionManager = object : TransactionManager {
        override suspend fun <T> runInTransaction(block: suspend () -> T): T = block()
    }
    private val clubPermissionRepository = mockk<ClubPermissionRepository>(relaxed = true)
    init { coEvery { clubPermissionRepository.getOverride(any(), any()) } returns null }
    private val checkUserPermissionUseCase = CheckUserPermissionUseCase(
        userRepository, teamRepository, playerRepository, ageGroupRepository, transactionManager, clubPermissionRepository
    )
    private val useCase = GetOpponentDetailsUseCase(
        opponentRepository, clubRepository, matchRepository, matchEventRepository, teamRepository, ageGroupRepository, seasonRepository,
        ClubAccessPolicy(checkUserPermissionUseCase), transactionManager
    )

    private val clubId = "club-1"
    private val opponent = Opponent("o1", clubId, "AD Fontelas", "ADF", stadiumName = "Campo das Fontelas")
    private fun match(id: String, teamId: String, status: MatchStatus, at: Long) =
        Match(id, clubId, teamId, opponent.id, dateTime = Instant.fromEpochMilliseconds(at), status = status)
    private val finished = match("m1", "t1", MatchStatus.FINISHED, 1_000)
    private val live = match("m2", "t2", MatchStatus.LIVE, 2_000)
    private val upcoming = match("m3", "t1", MatchStatus.SCHEDULED, 3_000)

    private fun user(id: String) = User(id, "$id@t.com", firstName = "T", lastName = "U", status = UserStatus.ACTIVE, isPlatformAdmin = false, createdAt = Instant.fromEpochMilliseconds(0))

    init {
        coEvery { opponentRepository.getOpponentById(opponent.id) } returns opponent
        coEvery { clubRepository.getClubById(clubId) } returns Club(clubId, "CD Ribamar", status = ClubStatus.ACTIVE, createdAt = Instant.fromEpochMilliseconds(0), sport = SportType.FOOTBALL)
        coEvery { matchRepository.getMatchesByOpponent(opponent.id) } returns listOf(upcoming, live, finished)
        coEvery { matchEventRepository.getScoresByMatches(listOf("m2", "m1")) } returns mapOf(
            "m2" to MatchScore("m2", 2, 1),
            "m1" to MatchScore("m1", 3, 1)
        )
        coEvery { teamRepository.getTeamsByClub(clubId) } returns listOf(
            Team("t1", clubId, "ag1", "s1", "Sub-15 A", active = true),
            Team("t2", clubId, "ag2", "s1", "Sub-13 A", active = true),
            Team("t3", clubId, "ag3", "s1", "Sub-17 A", active = true)
        )
        coEvery { seasonRepository.getSeasonsByClub(clubId) } returns emptyList()
        coEvery { ageGroupRepository.getAgeGroupsByClub(clubId) } returns listOf(
            AgeGroup("ag1", clubId, "Povoense - Sub 15", "s1", 2011, 2011, logoUrl = "/age-groups/ag1/logo/a.png"),
            AgeGroup("ag2", clubId, "Povoense - Sub 13", "s1", 2013, 2013),
            AgeGroup("ag3", clubId, "Povoense - Sub 17", "s1", 2009, 2009, logoUrl = "/age-groups/ag3/logo/c.png")
        )
    }

    private fun asRole(role: ClubRole?): String {
        val u = user("u-$role")
        coEvery { userRepository.findById(u.id) } returns u
        coEvery { userRepository.getUserRoleInClub(u.id, clubId) } returns role
        return u.id
    }

    @Test
    fun aMemberSeesEveryMatchWithTheScoresOfThoseThatStartedButCannotEdit() = runBlocking<Unit> {
        val result = useCase(asRole(ClubRole.MEMBER), opponent.id)

        assertEquals("CD Ribamar", result.clubName)
        assertEquals(listOf("m3", "m2", "m1"), result.matches.map { it.id })
        assertEquals(setOf("m1", "m2"), result.scores.map { it.matchId }.toSet())
        // Only the teams of those matches.
        assertEquals(setOf("t1", "t2"), result.teams.map { it.id }.toSet())
        assertFalse(result.canEdit)
    }

    @Test
    fun ageGroupCrestsOfTheListedTeams() = runBlocking<Unit> {
        val result = useCase(asRole(ClubRole.MEMBER), opponent.id)

        // ag2 has no crest; ag3's team plays no game against them.
        assertEquals(mapOf("ag1" to "/age-groups/ag1/logo/a.png"), result.ageGroupLogoUrls)
    }

    @Test
    fun aCoordinatorCanEdit() = runBlocking<Unit> {
        assertTrue(useCase(asRole(ClubRole.COORDINATOR), opponent.id).canEdit)
    }

    @Test
    fun someoneOutsideTheClubIsDenied() = runBlocking<Unit> {
        assertFailsWith<ForbiddenException> { useCase(asRole(null), opponent.id) }
    }

    @Test
    fun anUnknownOpponentIsNotFound() = runBlocking<Unit> {
        coEvery { opponentRepository.getOpponentById("nope") } returns null
        assertFailsWith<NotFoundException> { useCase(asRole(ClubRole.MEMBER), "nope") }
    }
}
