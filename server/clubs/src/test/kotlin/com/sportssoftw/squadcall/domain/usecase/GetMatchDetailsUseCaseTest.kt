package com.sportssoftw.squadcall.domain.usecase

import com.sportssoftw.squadcall.domain.access.ClubAccessPolicy
import com.sportssoftw.squadcall.domain.repository.AgeGroupRepository
import com.sportssoftw.squadcall.domain.repository.MatchEventRepository
import com.sportssoftw.squadcall.domain.repository.OpponentPlayerRepository
import com.sportssoftw.squadcall.domain.repository.MatchRepository
import com.sportssoftw.squadcall.domain.repository.MatchPlayerStatsRepository
import com.sportssoftw.squadcall.domain.repository.MatchReportRepository
import com.sportssoftw.squadcall.domain.repository.OpponentRepository
import com.sportssoftw.squadcall.domain.repository.PlayerRepository
import com.sportssoftw.squadcall.domain.repository.SeasonRepository
import com.sportssoftw.squadcall.domain.repository.TeamRepository
import com.sportssoftw.squadcall.domain.repository.UserRepository
import com.sportssoftw.squadcall.domain.repository.ClubPermissionRepository
import com.sportssoftw.squadcall.domain.repository.ClubRepository
import com.sportssoftw.squadcall.domain.service.TransactionManager
import com.sportssoftw.squadcall.exception.ForbiddenException
import com.sportssoftw.squadcall.model.AgeGroup
import com.sportssoftw.squadcall.model.CallUpStatus
import com.sportssoftw.squadcall.model.Club
import com.sportssoftw.squadcall.model.ClubRole
import com.sportssoftw.squadcall.model.ClubStatus
import com.sportssoftw.squadcall.model.Match
import com.sportssoftw.squadcall.model.OpponentPlayer
import com.sportssoftw.squadcall.model.MatchStatus
import com.sportssoftw.squadcall.model.MatchReportStatus
import com.sportssoftw.squadcall.model.MatchPlayerStats
import com.sportssoftw.squadcall.model.MatchReport
import com.sportssoftw.squadcall.model.MatchLineupChange
import com.sportssoftw.squadcall.model.MatchEvent
import com.sportssoftw.squadcall.model.EventType
import com.sportssoftw.squadcall.model.MatchCallUp
import com.sportssoftw.squadcall.model.MatchCallUpWithPlayer
import com.sportssoftw.squadcall.model.MatchScore
import com.sportssoftw.squadcall.model.Opponent
import com.sportssoftw.squadcall.model.Player
import com.sportssoftw.squadcall.model.Season
import com.sportssoftw.squadcall.model.SeasonType
import com.sportssoftw.squadcall.model.SportType
import com.sportssoftw.squadcall.model.Team
import com.sportssoftw.squadcall.model.AgeGroupRole
import com.sportssoftw.squadcall.model.User
import com.sportssoftw.squadcall.model.UserStatus
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

class GetMatchDetailsUseCaseTest {

    private val matchRepository = mockk<MatchRepository>()
    private val opponentRepository = mockk<OpponentRepository>()
    private val teamRepository = mockk<TeamRepository>()
    private val ageGroupRepository = mockk<AgeGroupRepository>()
    private val seasonRepository = mockk<SeasonRepository>()
    private val playerRepository = mockk<PlayerRepository>()
    private val matchEventRepository = mockk<MatchEventRepository>()
    private val userRepository = mockk<UserRepository>()
    private val transactionManager = object : TransactionManager {
        override suspend fun <T> runInTransaction(block: suspend () -> T): T = block()
    }
    private val clubPermissionRepository = mockk<ClubPermissionRepository>(relaxed = true)
    init { coEvery { clubPermissionRepository.getOverride(any(), any()) } returns null }
    private val checkUserPermissionUseCase = CheckUserPermissionUseCase(
        userRepository, teamRepository, playerRepository, ageGroupRepository, transactionManager, clubPermissionRepository
    )
    private val matchReportRepository = mockk<MatchReportRepository>()
    private val matchPlayerStatsRepository = mockk<MatchPlayerStatsRepository>()
    private val clubRepository = mockk<ClubRepository>()
    private val opponentPlayerRepository = mockk<OpponentPlayerRepository>(relaxed = true)
    private val playersToWatchReader = PlayersToWatchReader(
        opponentPlayerRepository, matchRepository, teamRepository,
        OpponentPlayerReader(opponentPlayerRepository, opponentRepository, matchRepository, teamRepository, matchEventRepository)
    )
    private val useCase = GetMatchDetailsUseCase(
        matchRepository, opponentRepository, teamRepository, ageGroupRepository, seasonRepository,
        playerRepository, matchEventRepository, matchReportRepository, matchPlayerStatsRepository, userRepository,
        ClubAccessPolicy(checkUserPermissionUseCase), transactionManager, clubRepository, playersToWatchReader
    )

    private val clubId = "club-1"
    private val matchId = "m-1"
    private val teamId = "t-1"
    private val ag1 = "ag-1"

    private val match = Match(matchId, clubId, teamId, "opp-1", "Field", Instant.fromEpochMilliseconds(1), notes = "n")
    private val team = Team(teamId, clubId, ag1, "s-1", "Sub-15 A", "A", true)
    private val ageGroup = AgeGroup(ag1, clubId, "Sub-15", "s-1", 2011, 2011)
    private val season = Season("s-1", clubId, "26/27", SeasonType.EUROPEAN_YEAR, LocalDate(2026, 7, 1), LocalDate(2027, 6, 30), true)
    private val opponent = Opponent("opp-1", clubId, "AD Fontelas", "AD Fontelas", null)

    private fun user(id: String) = User(id, "$id@t.com", firstName = "T", lastName = "U", status = UserStatus.ACTIVE, isPlatformAdmin = false, createdAt = Instant.fromEpochMilliseconds(0))
    private fun player(id: String) = Player(id, clubId, id, "P", LocalDate(2012, 1, 1), null, null, true)

    private fun baseStubs() {
        coEvery { clubRepository.getClubById(clubId) } returns Club(
            clubId, "CD Ribamar", status = ClubStatus.ACTIVE, createdAt = Instant.fromEpochMilliseconds(0), sport = SportType.FOOTBALL,
            logoUrl = "/clubs/club-1/logo/00000000-0000-0000-0000-000000000001.png"
        )
        coEvery { matchRepository.getMatchById(matchId) } returns match
        coEvery { opponentRepository.getOpponentById("opp-1") } returns opponent
        coEvery { teamRepository.getTeamById(teamId) } returns team
        coEvery { ageGroupRepository.getAgeGroupById(ag1) } returns ageGroup
        coEvery { seasonRepository.getSeasonById("s-1") } returns season
        coEvery { matchRepository.getCallUpsForMatch(matchId) } returns listOf(
            MatchCallUpWithPlayer(MatchCallUp("cu-1", matchId, "p-called", CallUpStatus.CALLED_UP), player("p-called"))
        )
        coEvery { playerRepository.getPlayersByAgeGroup(ag1) } returns listOf(player("p-called"), player("p-free"))
        coEvery { matchEventRepository.getScoreByMatch(matchId) } returns MatchScore(matchId, 2, 1)
        coEvery { matchEventRepository.getEventsByMatch(matchId) } returns events
        coEvery { matchRepository.getLineupChanges(matchId) } returns lineupChanges
    }

    // A finished match's events: our goal (assisted), theirs, a substitution and a booking.
    private val events = listOf(
        MatchEvent("g1", matchId, EventType.GOAL, 10, playerId = "p-called", createdAt = Instant.fromEpochMilliseconds(10), period = 1),
        MatchEvent("a1", matchId, EventType.ASSIST, 10, playerId = "p-free", createdAt = Instant.fromEpochMilliseconds(10), period = 1, relatedEventId = "g1"),
        MatchEvent("g2", matchId, EventType.GOAL, 20, isOpponent = true, createdAt = Instant.fromEpochMilliseconds(20), period = 1),
        MatchEvent("so", matchId, EventType.SUBSTITUTION_OUT, 30, playerId = "p-called", createdAt = Instant.fromEpochMilliseconds(30), period = 2),
        MatchEvent("y1", matchId, EventType.YELLOW_CARD, 40, playerId = "p-called", createdAt = Instant.fromEpochMilliseconds(40), period = 2)
    )
    private val lineupChanges = listOf(MatchLineupChange(0, 1, "4-4-2", mapOf(0 to "p-called"), Instant.fromEpochMilliseconds(1)))

    private fun stubCoachOf(id: String): User {
        val coach = user(id)
        coEvery { userRepository.findById(coach.id) } returns coach
        coEvery { userRepository.getUserRoleInClub(coach.id, clubId) } returns ClubRole.MEMBER
        coEvery { ageGroupRepository.getUserRoleInAgeGroup(coach.id, ag1) } returns AgeGroupRole.COACH
        return coach
    }

    @Test
    fun staffSeeAFinishedMatchsWholeRecord() = runBlocking {
        val coach = stubCoachOf("coach")
        baseStubs()
        coEvery { matchRepository.getMatchById(matchId) } returns match.copy(status = MatchStatus.FINISHED, fullTimeMinute = 90)
        coEvery { matchReportRepository.getByMatch(matchId) } returns
            MatchReport(matchId, updatedAt = Instant.fromEpochMilliseconds(5), updatedByUserId = "coach", completedAt = Instant.fromEpochMilliseconds(6))
        coEvery { matchPlayerStatsRepository.getByMatch(matchId) } returns listOf(MatchPlayerStats(matchId, "p-called", true, 30, 1, 0, 0, 1, 0, rating = 8))

        val d = useCase(coach.id, matchId)

        assertTrue(d.canSeeMatchRecord)
        assertEquals(events, d.events)
        assertEquals(8, d.playerStats.single().rating, "the report is completed, so its ratings count")
        assertEquals(lineupChanges, d.lineupChanges)
    }

    @Test
    fun aDraftReportsRatingsAreNotShownYet() = runBlocking {
        val coach = stubCoachOf("coach")
        baseStubs()
        coEvery { matchRepository.getMatchById(matchId) } returns match.copy(status = MatchStatus.FINISHED, fullTimeMinute = 90)
        coEvery { matchReportRepository.getByMatch(matchId) } returns MatchReport(matchId, updatedAt = Instant.fromEpochMilliseconds(5), updatedByUserId = "coach")
        coEvery { matchPlayerStatsRepository.getByMatch(matchId) } returns listOf(MatchPlayerStats(matchId, "p-called", true, 30, 1, 0, 0, 1, 0, rating = 8))

        assertEquals(null, useCase(coach.id, matchId).playerStats.single().rating)
    }

    @Test
    fun aMatchFinishedBeforeStoredStatsHasItsLinesWorkedOut() = runBlocking {
        val coach = stubCoachOf("coach")
        baseStubs()
        coEvery { matchRepository.getMatchById(matchId) } returns match.copy(status = MatchStatus.FINISHED, fullTimeMinute = 90)
        coEvery { matchReportRepository.getByMatch(matchId) } returns null
        coEvery { matchPlayerStatsRepository.getByMatch(matchId) } returns emptyList()

        val line = useCase(coach.id, matchId).playerStats.single()
        assertEquals("p-called", line.playerId)
        assertEquals(1, line.goals)
        assertEquals(1, line.yellowCards)
    }

    @Test
    fun aParentSeesOnlyTheGoalsAndTheirAssists() = runBlocking {
        val parent = user("parent")
        baseStubs()
        coEvery { matchRepository.getMatchById(matchId) } returns match.copy(status = MatchStatus.FINISHED)
        coEvery { userRepository.findById(parent.id) } returns parent
        coEvery { userRepository.getUserRoleInClub(parent.id, clubId) } returns null
        coEvery { ageGroupRepository.getUserRoleInAgeGroup(parent.id, ag1) } returns null
        coEvery { playerRepository.getPlayersByUser(parent.id) } returns listOf(player("p-called"))

        val d = useCase(parent.id, matchId)

        assertEquals(false, d.canSeeMatchRecord)
        assertEquals(listOf("g1", "a1", "g2"), d.events.map { it.id })
        assertTrue(d.playerStats.isEmpty())
        assertTrue(d.lineupChanges.isEmpty())
    }

    @Test
    fun noRecordBeforeFullTime() = runBlocking {
        val coach = stubCoachOf("coach")
        baseStubs()

        val d = useCase(coach.id, matchId)
        assertTrue(d.events.isEmpty())
        assertTrue(d.playerStats.isEmpty())
        assertTrue(d.lineupChanges.isEmpty())
    }

    @Test
    fun theDetailsCarryTheClubsSportForItsHalfLengthDefault() = runBlocking {
        val coach = user("coach")
        baseStubs()
        coEvery { userRepository.findById(coach.id) } returns coach
        coEvery { userRepository.getUserRoleInClub(coach.id, clubId) } returns ClubRole.MEMBER
        coEvery { ageGroupRepository.getUserRoleInAgeGroup(coach.id, ag1) } returns AgeGroupRole.COACH
        coEvery { clubRepository.getClubById(clubId) } returns Club(
            clubId, "CD Ribamar", status = ClubStatus.ACTIVE, createdAt = Instant.fromEpochMilliseconds(0), sport = SportType.FUTSAL
        )

        assertEquals(SportType.FUTSAL, useCase(coach.id, matchId).sport)
    }

    @Test
    fun coachSeesDetailsWithPoolMinusCalledUpAndCanManageEverything() = runBlocking {
        val coach = user("coach")
        baseStubs()
        coEvery { userRepository.findById(coach.id) } returns coach
        coEvery { userRepository.getUserRoleInClub(coach.id, clubId) } returns ClubRole.MEMBER
        coEvery { ageGroupRepository.getUserRoleInAgeGroup(coach.id, ag1) } returns AgeGroupRole.COACH

        val d = useCase(coach.id, matchId)

        assertEquals("Sub-15", d.ageGroup.name)
        assertEquals("26/27", d.season.name)
        assertEquals(listOf("p-called"), d.callUps.map { it.player.id })
        // Pool is the age group minus whoever is already called up.
        assertEquals(listOf("p-free"), d.poolPlayers.map { it.id })
        // A coach clears all three default thresholds (MANAGE_MATCH/MANAGE_CALL_UPS default to
        // Coach, MANAGE_LIVE_MATCH defaults to Staff, which Coach also satisfies).
        assertTrue(d.canManageMatch)
        assertTrue(d.canManageCallUps)
        assertTrue(d.canManageLiveMatch)
        assertEquals(MatchScore(matchId, 2, 1), d.score)
        // The club's logo, for the header next to the opponent's.
        assertEquals("/clubs/club-1/logo/00000000-0000-0000-0000-000000000001.png", d.clubLogoUrl)
    }

    @Test
    fun ageGroupStaffCanManageLiveMatchOnlyByDefault() = runBlocking {
        val staff = user("staff")
        baseStubs()
        coEvery { userRepository.findById(staff.id) } returns staff
        coEvery { userRepository.getUserRoleInClub(staff.id, clubId) } returns ClubRole.MEMBER
        coEvery { ageGroupRepository.getUserRoleInAgeGroup(staff.id, ag1) } returns AgeGroupRole.STAFF

        val d = useCase(staff.id, matchId)

        // By default, staff can run live-match ops but not edit the match's own record or manage
        // call-ups -- both of those stay coach-only by default (see ConfigurablePermission).
        assertFalse(d.canManageMatch)
        assertFalse(d.canManageCallUps)
        assertTrue(d.canManageLiveMatch)
    }

    @Test
    fun outsiderIsDenied() = runBlocking {
        val outsider = user("outsider")
        baseStubs()
        coEvery { userRepository.findById(outsider.id) } returns outsider
        coEvery { userRepository.getUserRoleInClub(outsider.id, clubId) } returns null
        coEvery { ageGroupRepository.getUserRoleInAgeGroup(outsider.id, ag1) } returns null
        coEvery { playerRepository.getPlayersByUser(outsider.id) } returns emptyList()

        assertFailsWith<ForbiddenException> { useCase(outsider.id, matchId) }
        Unit
    }

    private fun stubCoach(): User {
        val coach = user("coach")
        coEvery { userRepository.findById(coach.id) } returns coach
        coEvery { userRepository.getUserRoleInClub(coach.id, clubId) } returns ClubRole.MEMBER
        coEvery { ageGroupRepository.getUserRoleInAgeGroup(coach.id, ag1) } returns AgeGroupRole.COACH
        return coach
    }

    @Test
    fun aFinishedMatchCarriesTheReportSummaryForStaff() = runBlocking {
        val coach = stubCoach()
        baseStubs()
        coEvery { matchRepository.getMatchById(matchId) } returns match.copy(status = MatchStatus.FINISHED, fullTimeMinute = 90)
        val nuno = User("nuno", "n@t.com", firstName = "Nuno", lastName = "Ferreira", status = UserStatus.ACTIVE, isPlatformAdmin = false, createdAt = Instant.fromEpochMilliseconds(0))
        coEvery { userRepository.findById("nuno") } returns nuno
        coEvery { matchReportRepository.getByMatch(matchId) } returns
            MatchReport(matchId, tactic = "4-4-2", updatedAt = Instant.fromEpochMilliseconds(5), updatedByUserId = "nuno")
        coEvery { matchPlayerStatsRepository.getByMatch(matchId) } returns listOf(
            MatchPlayerStats(matchId, "p1", true, 90, 0, 0, 0, 0, 0, rating = 7),
            MatchPlayerStats(matchId, "p2", false, 0, 0, 0, 0, 0, 0)
        )

        val report = useCase(coach.id, matchId).report!!

        assertEquals(MatchReportStatus.DRAFT, report.status)
        assertEquals("Nuno Ferreira", report.updatedByName)
        assertEquals(1, report.ratedPlayers)
        assertEquals(2, report.ratablePlayers)
        assertTrue(report.canEdit)
    }

    @Test
    fun noReportSummaryBeforeFullTime() = runBlocking {
        val coach = stubCoach()
        baseStubs()

        assertEquals(null, useCase(coach.id, matchId).report)
    }

    @Test
    fun aParentGetsNoReportSummary() = runBlocking {
        val parent = user("parent")
        baseStubs()
        coEvery { matchRepository.getMatchById(matchId) } returns match.copy(status = MatchStatus.FINISHED)
        coEvery { userRepository.findById(parent.id) } returns parent
        coEvery { userRepository.getUserRoleInClub(parent.id, clubId) } returns null
        coEvery { ageGroupRepository.getUserRoleInAgeGroup(parent.id, ag1) } returns null
        coEvery { playerRepository.getPlayersByUser(parent.id) } returns listOf(player("p-called"))
        coEvery { playerRepository.getPlayersByAgeGroup(ag1) } returns listOf(player("p-called"), player("p-free"))

        assertEquals(null, useCase(parent.id, matchId).report)
    }

    // The pre-match list ("Jogadores a observar"): shown before kickoff to the report's readers only.
    @Test
    fun aCoachSeesThePlayersToWatchBeforeKickoff() = runBlocking {
        val coach = stubCoachOf("coach")
        baseStubs()
        coEvery { opponentPlayerRepository.getByOpponent("opp-1") } returns
            listOf(OpponentPlayer("op-1", "opp-1", shirtNumber = 7, name = "Rui", birthYear = 2011))
        coEvery { opponentPlayerRepository.matchIdsByPlayers(any()) } returns emptyMap()
        coEvery { matchRepository.getMatchesByOpponent("opp-1") } returns emptyList()
        coEvery { teamRepository.getTeamsByClub(clubId) } returns listOf(team)

        val d = useCase(coach.id, matchId)

        assertTrue(d.canSeePlayersToWatch)
        assertEquals(1, d.playersToWatchCount)
        assertEquals("op-1", d.playersToWatch.single().player.id)
    }

    @Test
    fun thePlayersToWatchSectionIsGoneAfterKickoff() = runBlocking {
        val coach = stubCoachOf("coach")
        baseStubs()
        coEvery { matchRepository.getMatchById(matchId) } returns match.copy(status = MatchStatus.LIVE, kickoffAt = Instant.fromEpochMilliseconds(2))
        coEvery { opponentPlayerRepository.getByOpponent("opp-1") } returns
            listOf(OpponentPlayer("op-1", "opp-1", shirtNumber = 7, name = "Rui", birthYear = 2011))

        val d = useCase(coach.id, matchId)

        assertFalse(d.canSeePlayersToWatch)
        assertEquals(0, d.playersToWatchCount)
        assertTrue(d.playersToWatch.isEmpty())
    }

    @Test
    fun thePlayersToWatchSectionIsHiddenFromPeopleWhoCannotReadTheReport() = runBlocking {
        val parent = user("parent")
        coEvery { userRepository.findById(parent.id) } returns parent
        coEvery { userRepository.getUserRoleInClub(parent.id, clubId) } returns ClubRole.MEMBER
        coEvery { ageGroupRepository.getUserRoleInAgeGroup(parent.id, ag1) } returns null
        // A parent of a player in the age group can open the game, but not its report.
        coEvery { playerRepository.getPlayersByUser(parent.id) } returns listOf(player("p-called"))
        baseStubs()
        coEvery { opponentPlayerRepository.getByOpponent("opp-1") } returns
            listOf(OpponentPlayer("op-1", "opp-1", shirtNumber = 7, name = "Rui", birthYear = 2011))

        val d = useCase(parent.id, matchId)

        assertFalse(d.canSeePlayersToWatch)
        assertTrue(d.playersToWatch.isEmpty())
    }
}
