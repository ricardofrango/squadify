package com.sportssoftw.squadcall.domain.usecase

import com.sportssoftw.squadcall.domain.access.ClubAccessPolicy
import com.sportssoftw.squadcall.domain.repository.AgeGroupRepository
import com.sportssoftw.squadcall.domain.repository.MatchEventRepository
import com.sportssoftw.squadcall.domain.repository.MatchRepository
import com.sportssoftw.squadcall.domain.repository.PlayerRepository
import com.sportssoftw.squadcall.domain.repository.TeamRepository
import com.sportssoftw.squadcall.domain.repository.UserRepository
import com.sportssoftw.squadcall.domain.repository.ClubPermissionRepository
import com.sportssoftw.squadcall.domain.service.ClubMatchesBus
import com.sportssoftw.squadcall.domain.service.LiveMatchBus
import com.sportssoftw.squadcall.domain.service.TransactionManager
import com.sportssoftw.squadcall.exception.ForbiddenException
import com.sportssoftw.squadcall.exception.NotFoundException
import com.sportssoftw.squadcall.exception.SubstitutionClashException
import com.sportssoftw.squadcall.model.CallUpStatus
import com.sportssoftw.squadcall.model.LiveMatchUpdate
import com.sportssoftw.squadcall.model.MatchCallUp
import com.sportssoftw.squadcall.model.MatchCallUpWithPlayer
import com.sportssoftw.squadcall.model.SubstitutionClashKind
import com.sportssoftw.squadcall.exception.ValidationException
import com.sportssoftw.squadcall.model.ClubMatchesUpdate
import com.sportssoftw.squadcall.model.ClubRole
import com.sportssoftw.squadcall.model.EventType
import com.sportssoftw.squadcall.model.Match
import com.sportssoftw.squadcall.model.MatchStatus
import com.sportssoftw.squadcall.model.MatchEvent
import com.sportssoftw.squadcall.model.MatchScore
import com.sportssoftw.squadcall.model.Team
import com.sportssoftw.squadcall.model.AgeGroupRole
import com.sportssoftw.squadcall.model.User
import com.sportssoftw.squadcall.model.UserStatus
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Instant

class DeleteMatchEventUseCaseTest {

    private val matchEventRepository = mockk<MatchEventRepository>()
    private val matchRepository = mockk<MatchRepository>()
    private val teamRepository = mockk<TeamRepository>()
    private val playerRepository = mockk<PlayerRepository>()
    private val ageGroupRepository = mockk<AgeGroupRepository>()
    private val userRepository = mockk<UserRepository>()
    private val liveMatchBus = mockk<LiveMatchBus>(relaxed = true)
    private val transactionManager = object : TransactionManager {
        override suspend fun <T> runInTransaction(block: suspend () -> T): T = block()
    }
    private val clubPermissionRepository = mockk<ClubPermissionRepository>(relaxed = true)
    init { coEvery { clubPermissionRepository.getOverride(any(), any()) } returns null }
    private val checkUserPermissionUseCase = CheckUserPermissionUseCase(
        userRepository, teamRepository, playerRepository, ageGroupRepository, transactionManager, clubPermissionRepository
    )
    private val clubMatchesBus = mockk<ClubMatchesBus>(relaxed = true)
    private val useCase = DeleteMatchEventUseCase(
        matchEventRepository, matchRepository, liveMatchBus, ClubAccessPolicy(checkUserPermissionUseCase), clubMatchesBus, transactionManager
    )

    private val clubId = "club-1"
    private val matchId = "m-1"
    private val teamId = "t-1"
    private val ag1 = "ag-1"
    private val eventId = "ev-1"
    private val match = Match(matchId, clubId, teamId, "opp-1", dateTime = Instant.fromEpochMilliseconds(1), status = MatchStatus.LIVE)
    private val event = MatchEvent(eventId, matchId, EventType.GOAL, minute = 10, playerId = "p1", createdAt = Instant.fromEpochMilliseconds(1))

    private fun coach() = User("coach", "coach@t.com", firstName = "T", lastName = "U", status = UserStatus.ACTIVE, isPlatformAdmin = false, createdAt = Instant.fromEpochMilliseconds(0))

    private fun stubCoachPermission(coach: User) {
        coEvery { matchEventRepository.getEventsByMatch(matchId) } returns listOf(event)
        coEvery { matchRepository.getCallUpsForMatch(matchId) } returns emptyList()
        coEvery { userRepository.findById(coach.id) } returns coach
        coEvery { userRepository.getUserRoleInClub(coach.id, clubId) } returns ClubRole.MEMBER
        coEvery { ageGroupRepository.getUserRoleInAgeGroup(coach.id, ag1) } returns AgeGroupRole.COACH
        coEvery { teamRepository.getTeamById(teamId) } returns Team(teamId, clubId, ag1, "s-1", "Sub-15 A", "A", active = true)
    }

    @Test
    fun coachDeletesAnEventAndScoreIsRebroadcast() = runBlocking {
        val coach = coach()
        coEvery { matchRepository.getMatchById(matchId) } returns match
        stubCoachPermission(coach)
        coEvery { matchEventRepository.getEventById(eventId) } returns event
        coEvery { matchEventRepository.deleteEvent(eventId) } returns true
        coEvery { matchEventRepository.getScoreByMatch(matchId) } returns MatchScore(matchId, 0, 0)

        val result = useCase(coach.id, matchId, eventId)

        assertEquals(true, result)
        coVerify { matchEventRepository.deleteEvent(eventId) }
        coVerify { clubMatchesBus.publish(clubId, ClubMatchesUpdate(score = MatchScore(matchId, 0, 0))) }
    }

    @Test
    fun rejectsAnEventThatBelongsToAnotherMatch() = runBlocking {
        val coach = coach()
        coEvery { matchRepository.getMatchById(matchId) } returns match
        stubCoachPermission(coach)
        coEvery { matchEventRepository.getEventById(eventId) } returns event.copy(matchId = "other-match")

        assertFailsWith<ValidationException> {
            useCase(coach.id, matchId, eventId)
        }
        Unit
    }

    @Test
    fun missingEventThrowsNotFound() = runBlocking {
        val coach = coach()
        coEvery { matchRepository.getMatchById(matchId) } returns match
        stubCoachPermission(coach)
        coEvery { matchEventRepository.getEventById(eventId) } returns null

        assertFailsWith<NotFoundException> {
            useCase(coach.id, matchId, eventId)
        }
        Unit
    }

    @Test
    fun plainMemberIsDenied() = runBlocking {
        val member = User("member", "member@t.com", firstName = "T", lastName = "U", status = UserStatus.ACTIVE, isPlatformAdmin = false, createdAt = Instant.fromEpochMilliseconds(0))
        coEvery { matchRepository.getMatchById(matchId) } returns match
        coEvery { userRepository.findById(member.id) } returns member
        coEvery { userRepository.getUserRoleInClub(member.id, clubId) } returns ClubRole.MEMBER
        coEvery { teamRepository.getTeamById(teamId) } returns Team(teamId, clubId, ag1, "s-1", "Sub-15 A", "A", active = true)
        coEvery { ageGroupRepository.getUserRoleInAgeGroup(member.id, ag1) } returns null
        coEvery { playerRepository.getPlayersByUser(member.id) } returns emptyList()

        assertFailsWith<ForbiddenException> {
            useCase(member.id, matchId, eventId)
        }
        Unit
    }

    @Test
    fun eventsOfAFinishedMatchCannotBeRemoved() = runBlocking {
        val coach = coach()
        coEvery { matchRepository.getMatchById(matchId) } returns match.copy(status = MatchStatus.FINISHED)
        stubCoachPermission(coach)

        assertFailsWith<ValidationException> { useCase(coach.id, matchId, eventId) }
        coVerify(exactly = 0) { matchEventRepository.deleteEvent(any()) }
        Unit
    }

    @Test
    fun deletingAGoalAlsoDeletesItsAssistFirst() = runBlocking {
        val coach = coach()
        coEvery { matchRepository.getMatchById(matchId) } returns match
        stubCoachPermission(coach)
        val assist = MatchEvent("ev-a", matchId, EventType.ASSIST, minute = 10, playerId = "p2", createdAt = Instant.fromEpochMilliseconds(1), relatedEventId = eventId)
        coEvery { matchEventRepository.getEventsByMatch(matchId) } returns listOf(event, assist)
        coEvery { matchEventRepository.getEventById(eventId) } returns event
        coEvery { matchEventRepository.deleteEvent(any()) } returns true
        coEvery { matchEventRepository.getScoreByMatch(matchId) } returns MatchScore(matchId, 0, 0)

        useCase(coach.id, matchId, eventId)

        coVerifyOrder {
            matchEventRepository.deleteEvent("ev-a")
            matchEventRepository.deleteEvent(eventId)
        }
    }

    // A and D start; A->B 10', B->C 15', D->B 20'.
    private fun at(n: Long) = Instant.fromEpochMilliseconds(n)
    private fun sub(type: EventType, id: String, player: String, minute: Int, at: Long) =
        MatchEvent(id, matchId, type, minute, player, createdAt = at(at), period = 1)
    private val abOut = sub(EventType.SUBSTITUTION_OUT, "ab-o", "a", 10, 1)
    private val abIn = sub(EventType.SUBSTITUTION_IN, "ab-i", "b", 10, 2)
    private val bcOut = sub(EventType.SUBSTITUTION_OUT, "bc-o", "b", 15, 3)
    private val bcIn = sub(EventType.SUBSTITUTION_IN, "bc-i", "c", 15, 4)
    private val dbOut = sub(EventType.SUBSTITUTION_OUT, "db-o", "d", 20, 5)
    private val dbIn = sub(EventType.SUBSTITUTION_IN, "db-i", "b", 20, 6)
    private val chain = listOf(abOut, abIn, bcOut, bcIn, dbOut, dbIn)

    private fun stubGame(coach: User, events: List<MatchEvent>) {
        coEvery { matchRepository.getMatchById(matchId) } returns match
        stubCoachPermission(coach)
        coEvery { matchEventRepository.getEventsByMatch(matchId) } returns events
        coEvery { matchRepository.getCallUpsForMatch(matchId) } returns listOf("a", "d", "b", "c").map {
            MatchCallUpWithPlayer(MatchCallUp("cu-$it", matchId, it, CallUpStatus.CALLED_UP, isStarting = it == "a" || it == "d"), mockk(relaxed = true))
        }
        events.forEach { e -> coEvery { matchEventRepository.getEventById(e.id) } returns e }
        coEvery { matchEventRepository.deleteEvent(any()) } returns true
        coEvery { matchEventRepository.getScoreByMatch(matchId) } returns MatchScore(matchId, 0, 0)
    }

    @Test
    fun aRemovalThatLaterSubstitutionsDependOnIsRefusedAndNothingIsDeleted() = runBlocking {
        val coach = coach()
        stubGame(coach, chain)

        val refusal = assertFailsWith<SubstitutionClashException> { useCase(coach.id, matchId, "bc-o") }

        assertEquals(SubstitutionClashKind.IN_PLAYER_ALREADY_ON_PITCH, refusal.clash.kind)
        assertEquals("db-i", refusal.clash.eventId)
        coVerify(exactly = 0) { matchEventRepository.deleteEvent(any()) }
        coVerify(exactly = 0) { liveMatchBus.publish(any(), any()) }
        coVerify(exactly = 0) { clubMatchesBus.publish(any(), any()) }
        Unit
    }

    @Test
    fun removingEitherRecordOfAValidSubstitutionRemovesBothAndPublishesBoth() = runBlocking {
        val coach = coach()
        stubGame(coach, chain)

        assertEquals(true, useCase(coach.id, matchId, "db-i"))

        coVerify(exactly = 1) { matchEventRepository.deleteEvent("db-o") }
        coVerify(exactly = 1) { matchEventRepository.deleteEvent("db-i") }
        coVerify(exactly = 2) { matchEventRepository.deleteEvent(any()) }
        val score = MatchScore(matchId, 0, 0)
        coVerify { liveMatchBus.publish(matchId, LiveMatchUpdate(score = score, deletedEventId = "db-o")) }
        coVerify { liveMatchBus.publish(matchId, LiveMatchUpdate(score = score, deletedEventId = "db-i")) }
        Unit
    }

    @Test
    fun aLoneSubstitutionRecordIsRemovedAlone() = runBlocking {
        val coach = coach()
        stubGame(coach, listOf(abOut))

        useCase(coach.id, matchId, "ab-o")

        coVerify(exactly = 1) { matchEventRepository.deleteEvent(any()) }
        coVerify { matchEventRepository.deleteEvent("ab-o") }
        Unit
    }

    @Test
    fun aGoalIsNeverRefusedAndStillTakesItsAssist() = runBlocking {
        val coach = coach()
        val goal = MatchEvent("g", matchId, EventType.GOAL, 12, "b", createdAt = at(7), period = 1)
        val assist = MatchEvent("g-a", matchId, EventType.ASSIST, 12, "c", createdAt = at(8), period = 1, relatedEventId = "g")
        stubGame(coach, chain + goal + assist)

        useCase(coach.id, matchId, "g")

        coVerify(exactly = 1) { matchEventRepository.deleteEvent("g") }
        coVerify(exactly = 1) { matchEventRepository.deleteEvent("g-a") }
        coVerify(exactly = 2) { matchEventRepository.deleteEvent(any()) }
        Unit
    }
}
