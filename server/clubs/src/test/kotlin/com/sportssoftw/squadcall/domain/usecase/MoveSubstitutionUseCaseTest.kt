package com.sportssoftw.squadcall.domain.usecase

import com.sportssoftw.squadcall.domain.access.ClubAccessPolicy
import com.sportssoftw.squadcall.domain.repository.AgeGroupRepository
import com.sportssoftw.squadcall.domain.repository.ClubPermissionRepository
import com.sportssoftw.squadcall.domain.repository.MatchEventRepository
import com.sportssoftw.squadcall.domain.repository.MatchPlayerStatsRepository
import com.sportssoftw.squadcall.domain.repository.MatchRepository
import com.sportssoftw.squadcall.domain.repository.PlayerRepository
import com.sportssoftw.squadcall.domain.repository.TeamRepository
import com.sportssoftw.squadcall.domain.repository.UserRepository
import com.sportssoftw.squadcall.domain.service.ClubMatchesBus
import com.sportssoftw.squadcall.domain.service.LiveMatchBus
import com.sportssoftw.squadcall.domain.service.TransactionManager
import com.sportssoftw.squadcall.exception.ConflictException
import com.sportssoftw.squadcall.exception.ForbiddenException
import com.sportssoftw.squadcall.exception.SubstitutionClashException
import com.sportssoftw.squadcall.exception.ValidationException
import com.sportssoftw.squadcall.model.AgeGroupRole
import com.sportssoftw.squadcall.model.CallUpStatus
import com.sportssoftw.squadcall.model.ClubMatchesUpdate
import com.sportssoftw.squadcall.model.ClubRole
import com.sportssoftw.squadcall.model.EventType
import com.sportssoftw.squadcall.model.LiveMatchUpdate
import com.sportssoftw.squadcall.model.Match
import com.sportssoftw.squadcall.model.MatchCallUp
import com.sportssoftw.squadcall.model.MatchCallUpWithPlayer
import com.sportssoftw.squadcall.model.MatchEvent
import com.sportssoftw.squadcall.model.MatchPlayerStats
import com.sportssoftw.squadcall.model.MatchScore
import com.sportssoftw.squadcall.model.MatchStatus
import com.sportssoftw.squadcall.model.MoveSubstitutionRequest
import com.sportssoftw.squadcall.model.Player
import com.sportssoftw.squadcall.model.SubstitutionClashKind
import com.sportssoftw.squadcall.model.Team
import com.sportssoftw.squadcall.model.User
import com.sportssoftw.squadcall.model.UserStatus
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class MoveSubstitutionUseCaseTest {

    private val matchRepository = mockk<MatchRepository>(relaxed = true)
    private val eventRepository = mockk<MatchEventRepository>(relaxed = true)
    private val statsRepository = mockk<MatchPlayerStatsRepository>(relaxed = true)
    private val teamRepository = mockk<TeamRepository>()
    private val playerRepository = mockk<PlayerRepository>()
    private val ageGroupRepository = mockk<AgeGroupRepository>()
    private val userRepository = mockk<UserRepository>()
    private val liveMatchBus = mockk<LiveMatchBus>(relaxed = true)
    private val clubMatchesBus = mockk<ClubMatchesBus>(relaxed = true)
    private val transactionManager = object : TransactionManager {
        override suspend fun <T> runInTransaction(block: suspend () -> T): T = block()
    }
    private val clubPermissionRepository = mockk<ClubPermissionRepository>(relaxed = true)
    init { coEvery { clubPermissionRepository.getOverride(any(), any()) } returns null }
    private val checkUserPermissionUseCase = CheckUserPermissionUseCase(
        userRepository, teamRepository, playerRepository, ageGroupRepository, transactionManager, clubPermissionRepository
    )
    private val now = Instant.fromEpochMilliseconds(100_000_000)
    private val useCase = MoveSubstitutionUseCase(
        matchRepository, eventRepository, statsRepository, liveMatchBus,
        ClubAccessPolicy(checkUserPermissionUseCase), clubMatchesBus, transactionManager, now = { now }
    )

    private val clubId = "club-1"
    private val matchId = "m-1"
    private val teamId = "t-1"
    private val ageGroupId = "ag-1"
    private val staff = "staff"
    private val score = MatchScore(matchId, 1, 0)

    // 25' halves; the first ended at 27', full time at 52'. A and K started, B was on the bench.
    private val finished = Match(
        matchId, clubId, teamId, "opp-1", dateTime = Instant.fromEpochMilliseconds(1), status = MatchStatus.FINISHED,
        halfLengthMinutes = 25, firstHalfEndMinute = 27, fullTimeMinute = 52,
        kickoffAt = Instant.fromEpochMilliseconds(1), secondHalfStartedAt = Instant.fromEpochMilliseconds(1_000)
    )

    // The repository's events: updateEvent writes into it, so a read after the move sees the move.
    private val stored = linkedMapOf<String, MatchEvent>()

    init {
        coEvery { userRepository.findById(any()) } answers {
            User(firstArg(), "s@t.com", firstName = "S", lastName = "T", status = UserStatus.ACTIVE, isPlatformAdmin = false, createdAt = Instant.fromEpochMilliseconds(0))
        }
        coEvery { userRepository.getUserRoleInClub(any(), clubId) } returns ClubRole.MEMBER
        coEvery { ageGroupRepository.getUserRoleInAgeGroup(any(), ageGroupId) } returns null
        coEvery { ageGroupRepository.getUserRoleInAgeGroup(staff, ageGroupId) } returns AgeGroupRole.STAFF
        coEvery { teamRepository.getTeamById(teamId) } returns Team(teamId, clubId, ageGroupId, "s-1", "Sub-11 A", "A", active = true)
        coEvery { matchRepository.getCallUpsForMatch(matchId) } returns listOf(callUp("a", true), callUp("k", true), callUp("b", false))
        coEvery { eventRepository.getScoreByMatch(matchId) } returns score
        coEvery { eventRepository.getEventsByMatch(matchId) } answers { stored.values.sortedBy { it.minute } }
        coEvery { eventRepository.updateEvent(any()) } answers {
            val event = firstArg<MatchEvent>()
            stored[event.id] = event
            true
        }
    }

    private fun callUp(playerId: String, starting: Boolean) = MatchCallUpWithPlayer(
        MatchCallUp("cu-$playerId", matchId, playerId, CallUpStatus.CALLED_UP, isStarting = starting),
        Player(playerId, clubId, playerId, "X", LocalDate(2015, 1, 1), active = true)
    )

    private fun event(
        id: String, type: EventType, playerId: String?, minute: Int, period: Int, createdAt: Long,
        opponent: Boolean = false, goalkeeper: String? = null
    ) = MatchEvent(
        id, matchId, type, minute, playerId = playerId, isOpponent = opponent,
        createdAt = Instant.fromEpochMilliseconds(createdAt), period = period, goalkeeperPlayerId = goalkeeper
    )

    private val subOut = event("out", EventType.SUBSTITUTION_OUT, "a", 30, 2, 2_000)
    private val subIn = event("in", EventType.SUBSTITUTION_IN, "b", 30, 2, 2_001)

    private fun stats(playerId: String, started: Boolean, minutes: Int, rating: Int? = null) =
        MatchPlayerStats(matchId, playerId, started, minutes, 0, 0, 0, 0, 0, rating)

    private fun given(match: Match, vararg events: MatchEvent, lines: List<MatchPlayerStats> = emptyList()) {
        coEvery { matchRepository.getMatchById(matchId) } returns match
        stored.clear()
        events.forEach { stored[it.id] = it }
        coEvery { statsRepository.getByMatch(matchId) } returns lines
    }

    private fun move(minute: Int, period: Int, out: String = "out", into: String = "in", user: String = staff) =
        runBlocking { useCase(user, matchId, MoveSubstitutionRequest(out, into, minute, period)) }

    @Test
    fun movesBothEventsToTheNewMinuteAndHalf() {
        given(finished, subOut, subIn, event("g", EventType.GOAL, "k", 40, 2, 3_000))
        val updated = mutableListOf<MatchEvent>()
        coEvery { eventRepository.updateEvent(capture(updated)) } returns true

        move(12, 1)

        assertEquals(setOf("out", "in"), updated.map { it.id }.toSet())
        assertEquals(2, updated.size)
        updated.forEach {
            assertEquals(12, it.minute)
            assertEquals(1, it.period)
        }
        assertEquals(subOut.createdAt, updated.single { it.id == "out" }.createdAt)
        assertEquals(subIn.createdAt, updated.single { it.id == "in" }.createdAt)
        coVerify(exactly = 0) { eventRepository.updateEvent(match { it.id == "g" }) }
    }

    @Test
    fun theAnswerIsTheEventsAfterTheMoveAndTheScore() {
        given(finished, subOut, subIn)

        val state = move(12, 1)

        assertEquals(score, state.score)
        assertEquals(listOf(12, 12), state.events.map { it.minute })
        assertEquals(listOf(1, 1), state.events.map { it.period })
    }

    @Test
    fun aRefusalChangesNothing() {
        given(finished, subOut, subIn, event("g", EventType.GOAL, "a", 28, 2, 1_500), lines = listOf(stats("a", true, 30)))

        val refused = assertFailsWith<SubstitutionClashException> { move(26, 2) }

        assertEquals(SubstitutionClashKind.EVENT_PLAYER_NOT_ON_PITCH, refused.clash.kind)
        assertEquals("SUB_001", refused.code)
        coVerify(exactly = 0) { eventRepository.updateEvent(any()) }
        coVerify(exactly = 0) { statsRepository.replaceForMatch(any(), any()) }
        coVerify(exactly = 0) { liveMatchBus.publish(any(), any()) }
        coVerify(exactly = 0) { clubMatchesBus.publish(any(), any()) }
    }

    @Test
    fun aFinishedGameRebuildsStatsKeepingStartedAndRating() {
        given(
            finished, subOut, subIn,
            lines = listOf(stats("a", true, 32, rating = 8), stats("k", true, 54, rating = 7), stats("b", false, 22))
        )
        val lines = slot<List<MatchPlayerStats>>()
        coEvery { statsRepository.replaceForMatch(matchId, capture(lines)) } returns Unit

        move(12, 1)

        val byPlayer = lines.captured.associateBy { it.playerId }
        assertEquals(12, byPlayer.getValue("a").minutesPlayed)
        assertEquals(8, byPlayer.getValue("a").rating)
        assertEquals(true, byPlayer.getValue("a").started)
        assertEquals(54, byPlayer.getValue("k").minutesPlayed)
        assertEquals(7, byPlayer.getValue("k").rating)
        assertEquals(true, byPlayer.getValue("k").started)
        // 27 - 12 in the first half, 52 - 25 in the second.
        assertEquals(42, byPlayer.getValue("b").minutesPlayed)
        assertFalse(byPlayer.getValue("b").started)
        assertNull(byPlayer.getValue("b").rating)
    }

    @Test
    fun aRebuildKeepsAStartedFlagThatDiffersFromTheCallUp() {
        // The stored line is the truth for "started" (e.g. a lineup corrected after the call-up).
        given(finished, subOut, subIn, lines = listOf(stats("a", false, 32, rating = 6), stats("k", true, 54), stats("b", true, 22)))
        val lines = slot<List<MatchPlayerStats>>()
        coEvery { statsRepository.replaceForMatch(matchId, capture(lines)) } returns Unit

        move(12, 1)

        val byPlayer = lines.captured.associateBy { it.playerId }
        assertFalse(byPlayer.getValue("a").started)
        assertEquals(true, byPlayer.getValue("b").started)
    }

    @Test
    fun aPlayerWithoutAStatsLineGetsOneFromTheCallUp() {
        given(finished, subOut, subIn, lines = listOf(stats("a", true, 32, rating = 8), stats("k", true, 54, rating = 7)))
        val lines = slot<List<MatchPlayerStats>>()
        coEvery { statsRepository.replaceForMatch(matchId, capture(lines)) } returns Unit

        move(12, 1)

        val b = lines.captured.single { it.playerId == "b" }
        assertFalse(b.started)
        assertNull(b.rating)
        assertEquals(42, b.minutesPlayed)
    }

    @Test
    fun aFinishedGameWithoutStatsRebuildsNothing() {
        given(finished.copy(fullTimeMinute = null), subOut, subIn)

        move(12, 1)

        coVerify(exactly = 2) { eventRepository.updateEvent(any()) }
        coVerify(exactly = 0) { statsRepository.replaceForMatch(any(), any()) }
    }

    @Test
    fun theGoalkeeperOnAnOpponentGoalStaysAsRecorded() {
        val kOut = event("out", EventType.SUBSTITUTION_OUT, "k", 45, 2, 2_000)
        val bIn = event("in", EventType.SUBSTITUTION_IN, "b", 45, 2, 2_001)
        val opponentGoal = event("og", EventType.GOAL, null, 40, 2, 1_800, opponent = true, goalkeeper = "k")
        given(finished, kOut, bIn, opponentGoal)

        move(35, 2)

        coVerify(exactly = 2) { eventRepository.updateEvent(any()) }
        coVerify(exactly = 0) { eventRepository.updateEvent(match { it.id == "og" }) }
        assertEquals("k", stored.getValue("og").goalkeeperPlayerId)
    }

    @Test
    fun bothMovedEventsArePublishedOnTheLiveSocket() {
        given(finished, subOut, subIn)
        val updates = mutableListOf<LiveMatchUpdate>()
        coEvery { liveMatchBus.publish(matchId, capture(updates)) } returns Unit
        val clubUpdates = mutableListOf<ClubMatchesUpdate>()
        coEvery { clubMatchesBus.publish(clubId, capture(clubUpdates)) } returns Unit

        move(12, 1)

        assertEquals(listOf("out", "in"), updates.map { it.event?.id })
        updates.forEach {
            assertEquals(12, it.event?.minute)
            assertEquals(1, it.event?.period)
            assertEquals(score, it.score)
        }
        assertEquals(listOf(ClubMatchesUpdate(score = score)), clubUpdates)
    }

    @Test
    fun duringTheGameOnlyTheLiveManagerMoves() {
        val live = finished.copy(
            status = MatchStatus.LIVE, fullTimeMinute = null, secondHalfStartedAt = now - 20.minutes, liveManagerUserId = "other"
        )
        given(live, subOut, subIn)

        assertFailsWith<ConflictException> { move(30, 2) }
        coVerify(exactly = 0) { eventRepository.updateEvent(any()) }
    }

    @Test
    fun withoutTheLiveGamePermissionItIsRefused() {
        given(finished, subOut, subIn)

        assertFailsWith<ForbiddenException> { move(12, 1, user = "member") }
        coVerify(exactly = 0) { eventRepository.updateEvent(any()) }
    }

    @Test
    fun aGameThatIsNotLiveOrFinishedIsRefused() {
        listOf(
            finished.copy(status = MatchStatus.SCHEDULED),
            finished.copy(status = MatchStatus.CANCELLED),
            finished.copy(enteredAfterGame = true)
        ).forEach { match ->
            given(match, subOut, subIn)
            assertFailsWith<ValidationException> { move(12, 1) }
        }
        coVerify(exactly = 0) { eventRepository.updateEvent(any()) }
    }

    @Test
    fun theLiveClockBoundsTheMinute() {
        val live = Match(
            matchId, clubId, teamId, "opp-1", dateTime = now - 40.minutes, status = MatchStatus.LIVE,
            halfLengthMinutes = 25, kickoffAt = now - 30.minutes, liveManagerUserId = staff
        )
        given(
            live,
            event("out", EventType.SUBSTITUTION_OUT, "a", 29, 1, 2_000),
            event("in", EventType.SUBSTITUTION_IN, "b", 29, 1, 2_001)
        )

        val refused = assertFailsWith<SubstitutionClashException> { move(31, 1) }
        assertEquals(SubstitutionClashKind.MINUTE_OUTSIDE_HALF, refused.clash.kind)
        coVerify(exactly = 0) { eventRepository.updateEvent(any()) }

        move(30, 1)
        assertEquals(30, stored.getValue("out").minute)
        assertEquals(30, stored.getValue("in").minute)
        // The live game has no stats lines yet.
        coVerify(exactly = 0) { statsRepository.replaceForMatch(any(), any()) }
    }

    @Test
    fun atHalfTimeTheLiveManagerMoves() {
        val halfTime = Match(
            matchId, clubId, teamId, "opp-1", dateTime = now - 40.minutes, status = MatchStatus.HALF_TIME,
            halfLengthMinutes = 25, firstHalfEndMinute = 27, kickoffAt = now - 30.minutes, liveManagerUserId = staff
        )
        given(
            halfTime,
            event("out", EventType.SUBSTITUTION_OUT, "a", 20, 1, 2_000),
            event("in", EventType.SUBSTITUTION_IN, "b", 20, 1, 2_001)
        )

        // At half time the first half ends at its stored end (27'), not at the clock, which reads ~30' here
        // (Review Focus 3): one minute past it is refused.
        val refused = assertFailsWith<SubstitutionClashException> { move(28, 1) }
        assertEquals(SubstitutionClashKind.MINUTE_OUTSIDE_HALF, refused.clash.kind)

        move(27, 1)

        assertEquals(27, stored.getValue("out").minute)
    }
}
