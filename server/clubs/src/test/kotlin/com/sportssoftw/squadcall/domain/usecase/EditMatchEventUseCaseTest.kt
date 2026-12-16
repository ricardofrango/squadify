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
import com.sportssoftw.squadcall.exception.NotFoundException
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
import com.sportssoftw.squadcall.model.EditMatchEventRequest
import com.sportssoftw.squadcall.model.Player
import com.sportssoftw.squadcall.model.SubstitutionClashKind
import com.sportssoftw.squadcall.model.Team
import com.sportssoftw.squadcall.model.User
import com.sportssoftw.squadcall.model.UserStatus
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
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

class EditMatchEventUseCaseTest {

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
    private val useCase = EditMatchEventUseCase(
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
        coEvery { matchRepository.getCallUpsForMatch(matchId) } returns listOf(callUp("a", true), callUp("k", true), callUp("c", true), callUp("b", false))
        coEvery { eventRepository.getScoreByMatch(matchId) } returns score
        coEvery { eventRepository.getEventsByMatch(matchId) } answers { stored.values.sortedBy { it.minute } }
        coEvery { eventRepository.updateEvent(any()) } answers {
            val event = firstArg<MatchEvent>()
            stored[event.id] = event
            true
        }
        coEvery { eventRepository.addEvent(any()) } answers {
            val event = firstArg<MatchEvent>()
            stored[event.id] = event
            event
        }
        coEvery { eventRepository.deleteEvent(any()) } answers { stored.remove(firstArg<String>()) != null }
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

    // Ana (a) and Kai (k) started, Bea (b) came on for Ana at 30' of the second half; c, d were called up and didn't play.
    private val subOut = event("out", EventType.SUBSTITUTION_OUT, "a", 30, 2, 2_000)
    private val subIn = event("in", EventType.SUBSTITUTION_IN, "b", 30, 2, 2_001)
    private val goal = event("g", EventType.GOAL, "k", 12, 1, 3_000)
    private val assist = event("as", EventType.ASSIST, "a", 12, 1, 3_000).copy(relatedEventId = "g")
    private val other = event("o", EventType.YELLOW_CARD, "k", 40, 2, 4_000)

    private fun stats(playerId: String, started: Boolean, minutes: Int, rating: Int? = null) =
        MatchPlayerStats(matchId, playerId, started, minutes, 0, 0, 0, 0, 0, rating)

    private fun given(match: Match, vararg events: MatchEvent, lines: List<MatchPlayerStats> = emptyList()) {
        coEvery { matchRepository.getMatchById(matchId) } returns match
        stored.clear()
        events.forEach { stored[it.id] = it }
        coEvery { statsRepository.getByMatch(matchId) } returns lines
    }

    private fun edit(
        eventId: String, minute: Int, period: Int, scorer: String? = null, assist: String? = null,
        keeper: String? = null, type: EventType? = null, user: String = staff
    ) = runBlocking { useCase(user, matchId, eventId, EditMatchEventRequest(minute, period, scorer, assist, keeper, type)) }

    private fun live(secondHalf: Boolean = false) = Match(
        matchId, clubId, teamId, "opp-1", dateTime = now - 40.minutes, status = MatchStatus.LIVE,
        halfLengthMinutes = 25, kickoffAt = now - 30.minutes, liveManagerUserId = staff,
        secondHalfStartedAt = if (secondHalf) now - 10.minutes else null
    )

    @Test
    fun editsTheGoalsMinuteAndScorerAndItsAssistFollows() {
        given(finished, subOut, subIn, goal, assist, other)
        val updated = mutableListOf<MatchEvent>()
        coEvery { eventRepository.updateEvent(capture(updated)) } answers {
            stored[updated.last().id] = updated.last()
            true
        }

        val state = edit("g", 8, 1, scorer = "a", assist = "k")

        assertEquals(setOf("g", "as"), updated.map { it.id }.toSet())
        val g = updated.single { it.id == "g" }
        assertEquals(listOf(8, 1, "a"), listOf(g.minute, g.period, g.playerId))
        val a = updated.single { it.id == "as" }
        assertEquals(listOf(8, 1, "k", "g"), listOf(a.minute, a.period, a.playerId, a.relatedEventId))
        assertEquals(goal.createdAt, g.createdAt)
        assertEquals(assist.createdAt, a.createdAt)
        assertEquals(score, state.score)
        assertEquals(8, state.events.single { it.id == "g" }.minute)
    }

    @Test
    fun noOtherRecordIsTouched() {
        given(finished, subOut, subIn, goal, assist, other)

        edit("g", 8, 1, scorer = "k", assist = "a")

        coVerify(exactly = 0) { eventRepository.updateEvent(match { it.id in setOf("out", "in", "o") }) }
        coVerify(exactly = 0) { eventRepository.deleteEvent(any()) }
        coVerify(exactly = 0) { eventRepository.addEvent(any()) }
        assertEquals(other, stored.getValue("o"))
        assertEquals(subOut, stored.getValue("out"))
    }

    @Test
    fun anAssistIsCreatedWhenAGoalGetsOne() {
        given(finished, subOut, subIn, goal)
        val added = mutableListOf<MatchEvent>()
        coEvery { eventRepository.addEvent(capture(added)) } answers {
            stored[added.last().id] = added.last()
            added.last()
        }

        val state = edit("g", 12, 1, scorer = "k", assist = "a")

        val created = added.single()
        assertEquals(EventType.ASSIST, created.type)
        assertEquals(listOf("a", "g", 12, 1), listOf(created.playerId, created.relatedEventId, created.minute, created.period))
        assertEquals(goal.createdAt, created.createdAt)
        assertEquals(matchId, created.matchId)
        assertEquals(2, state.events.count { it.id == "g" || it.id == created.id })
        coVerify(exactly = 0) { eventRepository.updateEvent(any()) }
    }

    @Test
    fun anAssistIsChangedInPlaceWhenTheGiverChanges() {
        given(finished, subOut, subIn, goal, assist)
        val updated = mutableListOf<MatchEvent>()
        coEvery { eventRepository.updateEvent(capture(updated)) } answers {
            stored[updated.last().id] = updated.last()
            true
        }

        val state = edit("g", 12, 1, scorer = "k", assist = "c")

        assertEquals(listOf("as"), updated.map { it.id })
        assertEquals("c", state.events.single { it.id == "as" }.playerId)
        assertEquals(1, state.events.count { it.type == EventType.ASSIST })
        coVerify(exactly = 0) { eventRepository.addEvent(any()) }
        coVerify(exactly = 0) { eventRepository.deleteEvent(any()) }
    }

    @Test
    fun anAssistIsRemovedWhenTheChoiceIsNone() {
        given(finished, subOut, subIn, goal, assist)

        val state = edit("g", 12, 1, scorer = "k", assist = null)

        coVerify { eventRepository.deleteEvent("as") }
        assertEquals(listOf("g", "in", "out").sorted(), state.events.map { it.id }.sorted())
        coVerify(exactly = 0) { eventRepository.updateEvent(match { it.id == "as" }) }
    }

    @Test
    fun theScoreIsReadAfterTheWritesAndNeverWritten() {
        given(finished, subOut, subIn, goal)
        // The score the repository answers once the goal was rewritten.
        coEvery { eventRepository.getScoreByMatch(matchId) } answers { score.copy(ourScore = stored.getValue("g").minute) }

        val state = edit("g", 9, 1, scorer = "k")

        assertEquals(score.copy(ourScore = 9), state.score)
        coVerifyOrder {
            eventRepository.updateEvent(match { it.id == "g" })
            eventRepository.getScoreByMatch(matchId)
        }
    }

    @Test
    fun anEditThatChangesNothingWritesAndPublishesNothing() {
        given(finished, subOut, subIn, goal, assist, lines = listOf(stats("k", true, 52)))

        val state = edit("g", goal.minute, 1, scorer = "k", assist = "a")

        coVerify(exactly = 0) { eventRepository.updateEvent(any()) }
        coVerify(exactly = 0) { eventRepository.addEvent(any()) }
        coVerify(exactly = 0) { eventRepository.deleteEvent(any()) }
        coVerify(exactly = 0) { statsRepository.replaceForMatch(any(), any()) }
        coVerify(exactly = 0) { liveMatchBus.publish(any(), any()) }
        coVerify(exactly = 0) { clubMatchesBus.publish(any(), any()) }
        assertEquals(setOf("out", "in", "g", "as"), state.events.map { it.id }.toSet())
        assertEquals(score, state.score)
    }

    @Test
    fun aRecordWithoutAStoredHalfIsEditedAndGetsItsHalf() {
        // Logged before halves were recorded: its half is told from when it was created (first half: before the second began).
        val legacy = goal.copy(period = null)
        given(finished, subOut, subIn, legacy)

        val state = edit("g", 9, 1, scorer = "k")

        assertEquals(listOf(9, 1), state.events.single { it.id == "g" }.let { listOf(it.minute, it.period) })
        coVerify(exactly = 1) { eventRepository.updateEvent(match { it.id == "g" && it.period == 1 }) }
        // The same record sent unchanged (same minute) still writes: its half is filled in.
    }

    @Test
    fun everyChangedCreatedAndRemovedRecordIsPublished() {
        given(finished, subOut, subIn, goal, assist)
        val updates = mutableListOf<LiveMatchUpdate>()
        coEvery { liveMatchBus.publish(matchId, capture(updates)) } returns Unit
        val clubUpdates = mutableListOf<ClubMatchesUpdate>()
        coEvery { clubMatchesBus.publish(clubId, capture(clubUpdates)) } returns Unit

        edit("g", 9, 1, scorer = "k", assist = null)

        assertEquals(listOf("g"), updates.mapNotNull { it.event?.id })
        assertEquals(9, updates.single { it.event != null }.event?.minute)
        assertEquals("as", updates.single { it.deletedEventId != null }.deletedEventId)
        updates.forEach { assertEquals(score, it.score) }
        assertEquals(listOf(ClubMatchesUpdate(score = score)), clubUpdates)
    }

    @Test
    fun aCreatedAssistIsPublishedToo() {
        given(finished, subOut, subIn, goal)
        val updates = mutableListOf<LiveMatchUpdate>()
        coEvery { liveMatchBus.publish(matchId, capture(updates)) } returns Unit

        edit("g", 11, 1, scorer = "k", assist = "a")

        assertEquals(2, updates.size)
        assertEquals(setOf(EventType.GOAL, EventType.ASSIST), updates.map { it.event?.type }.toSet())
    }

    @Test
    fun aRefusalChangesNothing() {
        given(finished, subOut, subIn, goal, assist, lines = listOf(stats("a", true, 30)))

        // Ana went off at 30' of the second half; a goal at 40' of the second half can't be hers.
        val refused = assertFailsWith<SubstitutionClashException> { edit("g", 40, 2, scorer = "a", assist = null) }

        assertEquals(SubstitutionClashKind.EVENT_PLAYER_NOT_ON_PITCH, refused.clash.kind)
        assertEquals("SUB_001", refused.code)
        coVerify(exactly = 0) { eventRepository.updateEvent(any()) }
        coVerify(exactly = 0) { eventRepository.addEvent(any()) }
        coVerify(exactly = 0) { eventRepository.deleteEvent(any()) }
        coVerify(exactly = 0) { statsRepository.replaceForMatch(any(), any()) }
        coVerify(exactly = 0) { liveMatchBus.publish(any(), any()) }
        coVerify(exactly = 0) { clubMatchesBus.publish(any(), any()) }
        assertEquals(goal, stored.getValue("g"))
        assertEquals(assist, stored.getValue("as"))
    }

    @Test
    fun aRefusedAssistGiverRefusesTheWholeEdit() {
        given(finished, subOut, subIn, goal)

        val refused = assertFailsWith<SubstitutionClashException> { edit("g", 12, 1, scorer = "k", assist = "b") }

        assertEquals("b", refused.clash.playerId)
        assertEquals(EventType.ASSIST, refused.clash.eventType)
        coVerify(exactly = 0) { eventRepository.updateEvent(any()) }
        coVerify(exactly = 0) { eventRepository.addEvent(any()) }
    }

    @Test
    fun theOpponentGoalsGoalkeeperIsEdited() {
        val og = event("og", EventType.GOAL, null, 20, 1, 3_500, opponent = true, goalkeeper = "k")
        given(finished, subOut, subIn, og)

        val state = edit("og", 22, 1, keeper = "b")

        assertEquals("b", state.events.single { it.id == "og" }.goalkeeperPlayerId)
        assertEquals(22, state.events.single { it.id == "og" }.minute)
    }

    @Test
    fun aYellowCardTurnsRedAndTheStatsAreRebuilt() {
        given(
            finished, subOut, subIn, event("y", EventType.YELLOW_CARD, "k", 20, 1, 3_000),
            lines = listOf(stats("a", true, 32, rating = 8), stats("k", true, 54, rating = 7), stats("b", false, 22))
        )
        val lines = slot<List<MatchPlayerStats>>()
        coEvery { statsRepository.replaceForMatch(matchId, capture(lines)) } returns Unit

        val state = edit("y", 20, 1, scorer = "k", type = EventType.RED_CARD)

        // k has the yellow at 40' (other) not here; nothing later than 20' for k, so it is allowed.
        assertEquals(EventType.RED_CARD, state.events.single { it.id == "y" }.type)
        val byPlayer = lines.captured.associateBy { it.playerId }
        assertEquals(7, byPlayer.getValue("k").rating)
        assertEquals(true, byPlayer.getValue("k").started)
        assertEquals(8, byPlayer.getValue("a").rating)
    }

    @Test
    fun aFinishedGameWithoutStatsRebuildsNothing() {
        given(finished.copy(fullTimeMinute = null), subOut, subIn, goal)

        edit("g", 9, 1, scorer = "k")

        coVerify(exactly = 0) { statsRepository.replaceForMatch(any(), any()) }
    }

    @Test
    fun duringTheGameTheLiveClockBoundsTheMinute() {
        given(live(), goal)

        // The clock reads 30' of a 25' half: 30' is the last minute.
        val refused = assertFailsWith<SubstitutionClashException> { edit("g", 31, 1, scorer = "k") }
        assertEquals(SubstitutionClashKind.MINUTE_OUTSIDE_HALF, refused.clash.kind)
        coVerify(exactly = 0) { eventRepository.updateEvent(any()) }

        edit("g", 30, 1, scorer = "k")
        assertEquals(30, stored.getValue("g").minute)
        // The live game has no stats lines yet.
        coVerify(exactly = 0) { statsRepository.replaceForMatch(any(), any()) }
    }

    @Test
    fun atHalfTimeTheLiveManagerEdits() {
        val halfTime = live().copy(status = MatchStatus.HALF_TIME, firstHalfEndMinute = 27)
        given(halfTime, goal)

        assertFailsWith<SubstitutionClashException> { edit("g", 28, 1, scorer = "k") }
        edit("g", 27, 1, scorer = "k")
        assertEquals(27, stored.getValue("g").minute)
    }

    @Test
    fun duringTheGameOnlyTheLiveManagerEdits() {
        given(live().copy(liveManagerUserId = "other"), goal)

        assertFailsWith<ConflictException> { edit("g", 9, 1, scorer = "k") }
        coVerify(exactly = 0) { eventRepository.updateEvent(any()) }
    }

    @Test
    fun withoutTheLiveGamePermissionItIsRefused() {
        given(finished, goal)

        assertFailsWith<ForbiddenException> { edit("g", 9, 1, scorer = "k", user = "member") }
        coVerify(exactly = 0) { eventRepository.updateEvent(any()) }
    }

    @Test
    fun aGameThatIsNotLiveOrFinishedIsRefused() {
        listOf(
            finished.copy(status = MatchStatus.SCHEDULED),
            finished.copy(status = MatchStatus.CANCELLED),
            finished.copy(enteredAfterGame = true)
        ).forEach { match ->
            given(match, goal)
            assertFailsWith<ValidationException> { edit("g", 9, 1, scorer = "k") }
        }
        coVerify(exactly = 0) { eventRepository.updateEvent(any()) }
    }

    @Test
    fun anEventOfAnotherMatchOrNoneIsNotFound() {
        given(finished, goal)

        assertFailsWith<NotFoundException> { edit("nope", 9, 1) }
    }

    @Test
    fun anEventThatCannotBeEditedIsRefusedWithTheClash() {
        given(finished, subOut, subIn, goal)

        val refused = assertFailsWith<SubstitutionClashException> { edit("out", 9, 1, scorer = "a") }

        assertEquals(SubstitutionClashKind.EVENT_NOT_EDITABLE, refused.clash.kind)
        coVerify(exactly = 0) { eventRepository.updateEvent(any()) }
    }
}
