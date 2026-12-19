package com.sportssoftw.squadcall.domain.usecase

import com.sportssoftw.squadcall.domain.access.ClubAccessPolicy
import com.sportssoftw.squadcall.domain.repository.AgeGroupRepository
import com.sportssoftw.squadcall.domain.repository.ClubPermissionRepository
import com.sportssoftw.squadcall.domain.repository.MatchEventRepository
import com.sportssoftw.squadcall.domain.repository.MatchRepository
import com.sportssoftw.squadcall.domain.repository.OpponentPlayerRepository
import com.sportssoftw.squadcall.domain.repository.OpponentRepository
import com.sportssoftw.squadcall.domain.repository.PlayerRepository
import com.sportssoftw.squadcall.domain.repository.TeamRepository
import com.sportssoftw.squadcall.domain.repository.UserRepository
import com.sportssoftw.squadcall.domain.service.TransactionManager
import com.sportssoftw.squadcall.exception.ForbiddenException
import com.sportssoftw.squadcall.exception.NotFoundException
import com.sportssoftw.squadcall.exception.ValidationException
import com.sportssoftw.squadcall.model.AgeGroupRole
import com.sportssoftw.squadcall.model.ClubRole
import com.sportssoftw.squadcall.model.LinkOpponentPlayerRequest
import com.sportssoftw.squadcall.model.Match
import com.sportssoftw.squadcall.model.MatchStatus
import com.sportssoftw.squadcall.model.Opponent
import com.sportssoftw.squadcall.model.OpponentChoice
import com.sportssoftw.squadcall.model.OpponentPlayer
import com.sportssoftw.squadcall.model.OpponentPlayerFilterOptions
import com.sportssoftw.squadcall.model.OpponentPlayerInput
import com.sportssoftw.squadcall.model.OpponentPlayerPosition
import com.sportssoftw.squadcall.model.Team
import com.sportssoftw.squadcall.model.User
import com.sportssoftw.squadcall.model.UserStatus
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.runBlocking
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Instant

/**
 * The opponent's scouting list: a game lists only players of its own opponent, a new player takes the
 * opponent from the game, the shirt number and birth year are checked, a game must have finished, the
 * report's edit gate decides, and unlinking leaves the player on the list.
 */
class OpponentPlayerUseCasesTest {

    private val matchRepository = mockk<MatchRepository>()
    private val opponentRepository = mockk<OpponentRepository>()
    private val opponentPlayerRepository = mockk<OpponentPlayerRepository>(relaxed = true)
    private val teamRepository = mockk<TeamRepository>()
    private val matchEventRepository = mockk<MatchEventRepository>(relaxed = true)
    private val userRepository = mockk<UserRepository>()
    private val playerRepository = mockk<PlayerRepository>()
    private val ageGroupRepository = mockk<AgeGroupRepository>()
    private val transactionManager = object : TransactionManager {
        override suspend fun <T> runInTransaction(block: suspend () -> T): T = block()
    }
    private val clubPermissionRepository = mockk<ClubPermissionRepository>(relaxed = true)
    init {
        coEvery { clubPermissionRepository.getOverride(any(), any()) } returns null
        coEvery { opponentPlayerRepository.matchIdsByPlayers(any()) } returns emptyMap()
        coEvery { opponentPlayerRepository.getByMatch(any()) } returns emptyList()
        coEvery { matchRepository.getMatchesByOpponent(any()) } returns emptyList()
        coEvery { teamRepository.getTeamsByClub(any()) } returns emptyList()
    }
    private val checkUserPermissionUseCase = CheckUserPermissionUseCase(
        userRepository, teamRepository, playerRepository, ageGroupRepository, transactionManager, clubPermissionRepository
    )
    private val accessPolicy = ClubAccessPolicy(checkUserPermissionUseCase)
    private val reader = OpponentPlayerReader(opponentPlayerRepository, opponentRepository, matchRepository, teamRepository, matchEventRepository)

    private val clubId = "club-1"
    private val matchId = "m-1"
    private val teamId = "t-1"
    private val ag1 = "ag-1"
    private val opponentId = "opp-1"
    private val finished = Match(matchId, clubId, teamId, opponentId, dateTime = Instant.fromEpochMilliseconds(1), status = MatchStatus.FINISHED)
    private val opponent = Opponent(opponentId, clubId, "AD Fontelas", shortName = "FON")

    private val linkUseCase = LinkOpponentPlayerUseCase(matchRepository, opponentPlayerRepository, reader, accessPolicy, transactionManager)
    private val unlinkUseCase = UnlinkOpponentPlayerUseCase(matchRepository, opponentPlayerRepository, accessPolicy, transactionManager)
    private val suggestionsUseCase = GetOpponentPlayerSuggestionsUseCase(
        matchRepository, opponentRepository, opponentPlayerRepository, reader, accessPolicy, transactionManager
    )
    private val deleteUseCase = DeleteOpponentPlayerUseCase(opponentRepository, opponentPlayerRepository, accessPolicy, transactionManager)
    private val filterOptionsUseCase = GetOpponentPlayerFilterOptionsUseCase(opponentPlayerRepository, accessPolicy, transactionManager)

    /** A user with a club role and a role in the match's age group, like SaveMatchReportUseCaseTest's. */
    private fun stubUser(clubRole: ClubRole, ageGroupRole: AgeGroupRole?): User {
        val user = User("u-${clubRole.name}-${ageGroupRole?.name}", "u@t.com", firstName = "T", lastName = "U", status = UserStatus.ACTIVE, isPlatformAdmin = false, createdAt = Instant.fromEpochMilliseconds(0))
        coEvery { userRepository.findById(user.id) } returns user
        coEvery { userRepository.getUserRoleInClub(user.id, clubId) } returns clubRole
        coEvery { ageGroupRepository.getUserRoleInAgeGroup(user.id, ag1) } returns ageGroupRole
        coEvery { teamRepository.getTeamById(teamId) } returns Team(teamId, clubId, ag1, "s-1", "Sub-15 A", "A", active = true)
        return user
    }

    private fun stubMatch(match: Match = finished) {
        coEvery { matchRepository.getMatchById(matchId) } returns match
        coEvery { opponentRepository.getOpponentById(opponentId) } returns opponent
    }

    private fun player(id: String, opponent: String = opponentId, shirt: Int? = null, name: String? = null) =
        OpponentPlayer(id = id, opponentId = opponent, shirtNumber = shirt, name = name)

    @Test
    fun theFilterChoicesAreTheSavedPlayersOfTheClub(): Unit = runBlocking<Unit> {
        val admin = stubUser(ClubRole.CLUB_ADMIN, null)
        val options = OpponentPlayerFilterOptions(
            opponents = listOf(OpponentChoice(opponentId, "AD Fontelas")),
            positions = listOf(OpponentPlayerPosition.GOALKEEPER),
            birthYears = listOf(2016)
        )
        coEvery { opponentPlayerRepository.filterOptionsForClub(clubId) } returns options

        assertEquals(options, filterOptionsUseCase(admin.id, clubId))
    }

    @Test
    fun aRatingIsZeroToTenWithOneDecimalPlace() {
        assertEquals(6.5, OpponentPlayerInput(rating = 6.5).checked(2026).rating)
        assertEquals(0.0, OpponentPlayerInput(rating = 0.0).checked(2026).rating)
        assertEquals(10.0, OpponentPlayerInput(rating = 10.0).checked(2026).rating)
        // A rating alone is a player with a field, so it is enough.
        assertEquals(7.0, OpponentPlayerInput(rating = 7.0).checked(2026).rating)
        assertFailsWith<ValidationException> { OpponentPlayerInput(rating = 10.1).checked(2026) }
        assertFailsWith<ValidationException> { OpponentPlayerInput(rating = -0.5).checked(2026) }
        assertFailsWith<ValidationException> { OpponentPlayerInput(rating = 6.25).checked(2026) }
        assertFailsWith<ValidationException> { OpponentPlayerInput(rating = Double.NaN).checked(2026) }
    }

    @Test
    fun aCoachListsAPlayerOfTheGamesOpponentInTheGame(): Unit = runBlocking<Unit> {
        val coach = stubUser(ClubRole.MEMBER, AgeGroupRole.COACH)
        stubMatch()
        coEvery { opponentPlayerRepository.getById("p-7") } returns player("p-7", shirt = 7, name = "Rui")

        val summary = linkUseCase(coach.id, matchId, LinkOpponentPlayerRequest(opponentPlayerId = "p-7"))

        assertEquals("p-7", summary.player.id)
        assertEquals("AD Fontelas", summary.opponentName)
        coVerify { opponentPlayerRepository.link(matchId, "p-7") }
    }

    @Test
    fun aPlayerOfAnotherOpponentIsRefused(): Unit = runBlocking<Unit> {
        val coach = stubUser(ClubRole.MEMBER, AgeGroupRole.COACH)
        stubMatch()
        coEvery { opponentPlayerRepository.getById("p-9") } returns player("p-9", opponent = "opp-2")

        assertFailsWith<ValidationException> { linkUseCase(coach.id, matchId, LinkOpponentPlayerRequest(opponentPlayerId = "p-9")) }
        coVerify(exactly = 0) { opponentPlayerRepository.link(any(), any()) }
    }

    @Test
    fun aNewPlayerIsCreatedUnderTheGamesOpponentNotTheOneSentAndIsTrimmed(): Unit = runBlocking<Unit> {
        val coach = stubUser(ClubRole.MEMBER, AgeGroupRole.COACH)
        stubMatch()
        val created = slot<OpponentPlayer>()
        coEvery { opponentPlayerRepository.create(capture(created), any()) } answers { firstArg() }

        linkUseCase(coach.id, matchId, LinkOpponentPlayerRequest(
            player = OpponentPlayerInput(shirtNumber = 10, name = "  Rui  ", position = OpponentPlayerPosition.WINGER, notes = "  ")
        ))

        assertEquals(opponentId, created.captured.opponentId)
        assertEquals("Rui", created.captured.name)
        assertEquals(10, created.captured.shirtNumber)
        assertEquals(null, created.captured.notes, "blank notes are stored as null")
        coVerify { opponentPlayerRepository.link(matchId, created.captured.id) }
    }

    @Test
    fun anEmptyNewPlayerIsRefused(): Unit = runBlocking<Unit> {
        val coach = stubUser(ClubRole.MEMBER, AgeGroupRole.COACH)
        stubMatch()

        assertFailsWith<ValidationException> {
            linkUseCase(coach.id, matchId, LinkOpponentPlayerRequest(player = OpponentPlayerInput(name = "   ", notes = "")))
        }
        coVerify(exactly = 0) { opponentPlayerRepository.create(any(), any()) }
    }

    @Test
    fun theShirtNumberAndBirthYearHaveLimits(): Unit = runBlocking<Unit> {
        val coach = stubUser(ClubRole.MEMBER, AgeGroupRole.COACH)
        stubMatch()
        val tooHigh = OpponentPlayerInput(shirtNumber = 100)
        val tooLow = OpponentPlayerInput(shirtNumber = 0)
        val tooEarly = OpponentPlayerInput(birthYear = 1899)
        val inTheFuture = OpponentPlayerInput(birthYear = 3000)

        for (bad in listOf(tooHigh, tooLow, tooEarly, inTheFuture)) {
            assertFailsWith<ValidationException> { linkUseCase(coach.id, matchId, LinkOpponentPlayerRequest(player = bad)) }
        }
        coVerify(exactly = 0) { opponentPlayerRepository.create(any(), any()) }
    }

    @Test
    fun aGameThatHasNotFinishedCannotListPlayers(): Unit = runBlocking<Unit> {
        val coach = stubUser(ClubRole.MEMBER, AgeGroupRole.COACH)
        stubMatch(finished.copy(status = MatchStatus.LIVE))

        assertFailsWith<ValidationException> { linkUseCase(coach.id, matchId, LinkOpponentPlayerRequest(opponentPlayerId = "p-7")) }
    }

    @Test
    fun aStaffMemberWhoCannotManageTheGameCannotListPlayers(): Unit = runBlocking<Unit> {
        val staff = stubUser(ClubRole.MEMBER, AgeGroupRole.STAFF)
        stubMatch()

        assertFailsWith<ForbiddenException> { linkUseCase(staff.id, matchId, LinkOpponentPlayerRequest(player = OpponentPlayerInput(name = "Rui"))) }
        coVerify(exactly = 0) { opponentPlayerRepository.create(any(), any()) }
    }

    @Test
    fun aMissingGameIsNotFound(): Unit = runBlocking<Unit> {
        val coach = stubUser(ClubRole.MEMBER, AgeGroupRole.COACH)
        coEvery { matchRepository.getMatchById(matchId) } returns null

        assertFailsWith<NotFoundException> { linkUseCase(coach.id, matchId, LinkOpponentPlayerRequest(opponentPlayerId = "p-7")) }
    }

    @Test
    fun unlinkingKeepsThePlayerOnTheOpponentsList(): Unit = runBlocking<Unit> {
        val coach = stubUser(ClubRole.MEMBER, AgeGroupRole.COACH)
        stubMatch()
        coEvery { opponentPlayerRepository.unlink(matchId, "p-7") } returns true

        unlinkUseCase(coach.id, matchId, "p-7")

        coVerify(exactly = 0) { opponentPlayerRepository.delete(any()) }
    }

    @Test
    fun unlinkingAPlayerNotInTheGameIsNotFound(): Unit = runBlocking<Unit> {
        val coach = stubUser(ClubRole.MEMBER, AgeGroupRole.COACH)
        stubMatch()
        coEvery { opponentPlayerRepository.unlink(matchId, "p-7") } returns false

        assertFailsWith<NotFoundException> { unlinkUseCase(coach.id, matchId, "p-7") }
    }

    @Test
    fun suggestionsMatchByNameOrShirtNumber(): Unit = runBlocking<Unit> {
        val coordinator = stubUser(ClubRole.COORDINATOR, null)
        coEvery { opponentRepository.getOpponentById(opponentId) } returns opponent
        coEvery { opponentPlayerRepository.getByOpponent(opponentId) } returns listOf(
            player("p-1", shirt = 7, name = "Rui Costa"),
            player("p-2", shirt = 9, name = "João")
        )

        val byName = suggestionsUseCase(coordinator.id, opponentId, null, "  joao ")
        val byNumber = suggestionsUseCase(coordinator.id, opponentId, null, "7")

        assertEquals(listOf("p-2"), byName.map { it.player.id }, "accents fold, so joao finds João")
        assertEquals(listOf("p-1"), byNumber.map { it.player.id })
    }

    @Test
    fun aPlainMemberCannotReadTheOpponentsPlayers(): Unit = runBlocking<Unit> {
        val member = stubUser(ClubRole.MEMBER, null)
        coEvery { opponentRepository.getOpponentById(opponentId) } returns opponent

        assertFailsWith<ForbiddenException> { suggestionsUseCase(member.id, opponentId, null, null) }
    }

    @Test
    fun onlyACoordinatorDeletesAnOpponentPlayer(): Unit = runBlocking<Unit> {
        val coach = stubUser(ClubRole.MEMBER, AgeGroupRole.COACH)
        coEvery { opponentPlayerRepository.getById("p-7") } returns player("p-7", shirt = 7)
        coEvery { opponentRepository.getOpponentById(opponentId) } returns opponent

        assertFailsWith<ForbiddenException> { deleteUseCase(coach.id, "p-7") }
        coVerify(exactly = 0) { opponentPlayerRepository.delete(any()) }
    }

    @Test
    fun theSummaryCountsTheGamesAPlayerWasSeenIn(): Unit = runBlocking<Unit> {
        val coach = stubUser(ClubRole.MEMBER, AgeGroupRole.COACH)
        stubMatch()
        val earlier = finished.copy(id = "m-0", dateTime = Instant.fromEpochMilliseconds(100))
        coEvery { opponentPlayerRepository.getById("p-7") } returns player("p-7", shirt = 7)
        coEvery { opponentPlayerRepository.matchIdsByPlayers(listOf("p-7")) } returns mapOf("p-7" to listOf("m-0", matchId))
        coEvery { matchRepository.getMatchesByOpponent(opponentId) } returns listOf(earlier, finished)
        coEvery { teamRepository.getTeamsByClub(clubId) } returns listOf(Team(teamId, clubId, ag1, "s-1", "Sub-15 A", "A", active = true))
        coEvery { matchEventRepository.getScoresByMatches(any()) } returns emptyMap()

        val summary = linkUseCase(coach.id, matchId, LinkOpponentPlayerRequest(opponentPlayerId = "p-7"))

        assertEquals(2, summary.gamesSeen)
        assertEquals("m-0", summary.lastSeen?.matchId, "the newest game (dated 100) is the last seen")
    }
}
