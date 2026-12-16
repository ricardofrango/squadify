package com.sportssoftw.squadcall.presentation.ui.livematch

import kotlin.test.assertTrue
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds
import java.io.IOException
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flow
import com.sportssoftw.squadcall.domain.service.SocketEvent
import com.sportssoftw.squadcall.domain.repository.MatchRepository
import com.sportssoftw.squadcall.domain.usecase.UpdateMatchUseCase
import com.sportssoftw.squadcall.domain.usecase.AddMatchEventUseCase
import com.sportssoftw.squadcall.domain.usecase.DeleteMatchEventUseCase
import com.sportssoftw.squadcall.domain.usecase.GetMatchDetailsUseCase
import com.sportssoftw.squadcall.domain.usecase.GetMatchEventsUseCase
import com.sportssoftw.squadcall.domain.usecase.GetMatchScoreUseCase
import com.sportssoftw.squadcall.domain.usecase.ObserveLiveMatchUseCase
import com.sportssoftw.squadcall.domain.usecase.PauseMatchUseCase
import com.sportssoftw.squadcall.domain.usecase.ResumeMatchUseCase
import com.sportssoftw.squadcall.domain.usecase.SetMatchLineupUseCase
import com.sportssoftw.squadcall.domain.usecase.TakeOverLiveMatchUseCase
import com.sportssoftw.squadcall.domain.usecase.SetMatchMinuteUseCase
import com.sportssoftw.squadcall.domain.usecase.StartMatchUseCase
import com.sportssoftw.squadcall.domain.usecase.UpdateMatchStatusUseCase
import com.sportssoftw.squadcall.model.ClubMatchesUpdate
import com.sportssoftw.squadcall.model.CreateMatchEventRequest
import com.sportssoftw.squadcall.model.CreateMatchRequest
import com.sportssoftw.squadcall.model.EventType
import com.sportssoftw.squadcall.model.LiveMatchUpdate
import com.sportssoftw.squadcall.model.Match
import com.sportssoftw.squadcall.model.MatchDetails
import com.sportssoftw.squadcall.model.MatchEvent
import com.sportssoftw.squadcall.model.MatchEventAdded
import com.sportssoftw.squadcall.model.MatchEventsState
import com.sportssoftw.squadcall.model.MatchLineup
import com.sportssoftw.squadcall.model.MatchListStatus
import com.sportssoftw.squadcall.model.MatchesPage
import com.sportssoftw.squadcall.model.MatchReport
import com.sportssoftw.squadcall.model.MatchReportDetails
import com.sportssoftw.squadcall.model.MatchScore
import com.sportssoftw.squadcall.model.MatchStatus
import com.sportssoftw.squadcall.model.SaveMatchReportRequest
import com.sportssoftw.squadcall.model.SetMatchLineupRequest
import com.sportssoftw.squadcall.model.StartMatchRequest
import com.sportssoftw.squadcall.model.UpdateMatchRequest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import squadcall.app.shared.generated.resources.Res
import squadcall.app.shared.generated.resources.edit_clash_comes_on
import squadcall.app.shared.generated.resources.edit_clash_scorer_is_assist
import squadcall.app.shared.generated.resources.edit_not_allowed_body
import squadcall.app.shared.generated.resources.edit_save_conflict_body
import squadcall.app.shared.generated.resources.edit_save_failed_body
import squadcall.app.shared.generated.resources.msg_live_match_remove_event_refused
import squadcall.app.shared.generated.resources.msg_live_match_remove_refused
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

/**
 * The live console's quick actions in a row (the de-sync seen in a real game, 2026-10-24): a swap
 * or substitution made before the previous one's reply came back must not move the wrong players.
 * The fake server holds each reply until the test releases it. Also the live socket dropping, or the
 * app going to the background, while a phone only watches: it reconnects and catches up.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LiveMatchSyncTest {

    private val match = Match(
        id = "m1", clubId = "c1", teamId = "t1", opponentId = "o1", dateTime = Instant.fromEpochMilliseconds(0),
        status = MatchStatus.LIVE, kickoffAt = Instant.fromEpochMilliseconds(0)
    )
    // p1..p7 in slots 0..6, p8 and p9 on the bench.
    private val start = previewLiveDetails(match)
    private val startSlots = start.storedSlots()

    private class FakeServer(var details: MatchDetails) : MatchRepository {
        val socket = MutableSharedFlow<LiveMatchUpdate>()
        // Emitting drops the open socket, as a lost connection would.
        val drop = MutableSharedFlow<Unit>()
        var connections = 0
        // What another phone did meanwhile, as the server has it.
        var events = emptyList<MatchEvent>()
        var score = MatchScore("m1", 0, 0)
        val lineupsSent = mutableListOf<Map<Int, String>>()
        val eventsSent = mutableListOf<Pair<EventType, String?>>()
        // A reply is held while its gate is set; the test completes it (or fails it).
        var lineupGate: CompletableDeferred<Unit>? = null
        var eventGate: CompletableDeferred<Unit>? = null
        private var nextEventId = 0

        override suspend fun getMatchDetails(matchId: String) = details
        // How many times the events and the score were read on their own, to see a change doesn't need them.
        var reads = 0
        override suspend fun getMatchEvents(matchId: String): List<MatchEvent> { reads++; return events }
        override suspend fun getMatchScore(matchId: String): MatchScore { reads++; return score }
        override suspend fun setLineup(matchId: String, request: SetMatchLineupRequest): MatchLineup {
            lineupsSent += request.slots
            lineupGate?.await()
            details = details.withLineup(MatchLineup(request.formation, request.slots))
            return MatchLineup(request.formation, request.slots)
        }
        override suspend fun addMatchEvent(matchId: String, request: CreateMatchEventRequest): MatchEvent {
            eventsSent += request.type to request.playerId
            eventGate?.await()
            return MatchEvent("e${nextEventId++}", matchId, request.type, request.minute, request.playerId, createdAt = Instant.fromEpochMilliseconds(nextEventId.toLong()))
        }
        // The server's answer to a goal or card with the state asked for: the event, and the events and score after it.
        override suspend fun addMatchEventWithState(matchId: String, request: CreateMatchEventRequest): MatchEventAdded {
            val event = addMatchEvent(matchId, request)
            events = events + event
            if (request.type == EventType.GOAL) score = if (request.isOpponent) score.copy(opponentScore = score.opponentScore + 1) else score.copy(ourScore = score.ourScore + 1)
            return MatchEventAdded(event, events, score)
        }
        override fun observeLiveMatch(matchId: String): Flow<SocketEvent<LiveMatchUpdate>> = flow {
            connections++
            emit(SocketEvent.Open)
            merge(socket.map { SocketEvent.Message(it) }, drop.map { throw IOException("connection lost") }).collect { emit(it) }
        }

        override suspend fun createMatch(request: CreateMatchRequest): Match = error("unused")
        override suspend fun getMatchesPage(clubId: String, status: MatchListStatus, seasonId: String?, ageGroupId: String?, teamId: String?, offset: Int, limit: Int): MatchesPage = error("unused")
        override suspend fun updateMatch(matchId: String, request: UpdateMatchRequest) = error("unused")
        override suspend fun deleteMatch(matchId: String) = error("unused")
        override suspend fun updateMatchStatus(matchId: String, status: MatchStatus) = error("unused")
        // Every kickoff is refused, as the server does for a starting team it no longer has.
        override suspend fun startMatch(matchId: String, request: StartMatchRequest) = throw IllegalStateException("refused")
        override suspend fun pauseMatch(matchId: String) = error("unused")
        override suspend fun takeOverLiveMatch(matchId: String) {
            details = details.copy(match = details.match.copy(liveManagerUserId = "me"), liveManagedByOther = false, liveManagerName = null)
        }
        override suspend fun resumeMatch(matchId: String) = error("unused")
        override suspend fun setMatchMinute(matchId: String, minute: Int) = error("unused")
        override suspend fun manageCallUps(matchId: String, playerIds: List<String>) = error("unused")
        override suspend fun getMatchReport(matchId: String): MatchReportDetails = error("unused")
        override suspend fun saveMatchReport(matchId: String, request: SaveMatchReportRequest): MatchReport = error("unused")
        override suspend fun saveMatchRecord(matchId: String, request: com.sportssoftw.squadcall.model.SaveMatchRecordRequest): Match = error("unused")
        // Set: the next move is refused with it, as the server refuses a clash.
        var moveRefusal: Exception? = null
        val movesSent = mutableListOf<com.sportssoftw.squadcall.model.MoveSubstitutionRequest>()
        // Moves the substitution's two records and answers with the events and the score after it.
        override suspend fun moveSubstitution(matchId: String, request: com.sportssoftw.squadcall.model.MoveSubstitutionRequest): MatchEventsState {
            movesSent += request
            moveRefusal?.let { throw it }
            events = events.map {
                if (it.id == request.outEventId || it.id == request.inEventId) it.copy(minute = request.minute, period = request.period) else it
            }
            return MatchEventsState(events, score)
        }
        // Set: the next edit is refused with it, as the server refuses a goal or card edit that makes the game impossible.
        var editRefusal: Exception? = null
        var editAnswerLost: Exception? = null
        val editsSent = mutableListOf<Pair<String, com.sportssoftw.squadcall.model.EditMatchEventRequest>>()
        override suspend fun editEvent(matchId: String, eventId: String, request: com.sportssoftw.squadcall.model.EditMatchEventRequest): MatchEventsState {
            editsSent += eventId to request
            editRefusal?.let { throw it }
            events = events.map { if (it.id == eventId) it.copy(minute = request.minute, period = request.period, playerId = request.playerId ?: it.playerId) else it }
            // Set: the edit is saved but its answer never arrives (the connection drops after the write).
            editAnswerLost?.let { throw it }
            return MatchEventsState(events, score)
        }
        // Set: the next delete is refused with it, as the server refuses a removal that later substitutions need.
        var deleteRefusal: Exception? = null
        val deletesSent = mutableListOf<String>()
        // Like the server: a substitution record takes its pair with it (one call).
        override suspend fun deleteMatchEvent(matchId: String, eventId: String): MatchEventsState {
            deletesSent += eventId
            deleteRefusal?.let { throw it }
            val gone = events.first { it.id == eventId }
            val pair = com.sportssoftw.squadcall.model.substitutionPairs(events).firstOrNull { it.out.id == eventId || it.into.id == eventId }
            val goneIds = setOf(eventId) + listOfNotNull(pair?.out?.id, pair?.into?.id)
            events = events.filterNot { it.id in goneIds }
            if (gone.type == EventType.GOAL) score = if (gone.isOpponent) score.copy(opponentScore = score.opponentScore - 1) else score.copy(ourScore = score.ourScore - 1)
            return MatchEventsState(events, score)
        }
        override fun observeClubMatches(clubId: String): Flow<SocketEvent<ClubMatchesUpdate>> = error("unused")
    }

    private val server = FakeServer(start)
    private val viewModel = LiveMatchViewModel(
        GetMatchDetailsUseCase(server), GetMatchEventsUseCase(server), GetMatchScoreUseCase(server), StartMatchUseCase(server),
        UpdateMatchStatusUseCase(server), PauseMatchUseCase(server), ResumeMatchUseCase(server), SetMatchMinuteUseCase(server),
        AddMatchEventUseCase(server), DeleteMatchEventUseCase(server), ObserveLiveMatchUseCase(server), SetMatchLineupUseCase(server),
        TakeOverLiveMatchUseCase(server), UpdateMatchUseCase(server), com.sportssoftw.squadcall.domain.usecase.MoveSubstitutionUseCase(server),
        com.sportssoftw.squadcall.domain.usecase.EditMatchEventUseCase(server)
    )

    // The view model's own dispatcher: its clock moves only when a test advances it (the reconnect waits).
    private val main = UnconfinedTestDispatcher()

    @BeforeTest fun setUp() = Dispatchers.setMain(main)
    @AfterTest fun tearDown() = Dispatchers.resetMain()

    private val idle get() = viewModel.state.value as LiveMatchUiState.Idle
    private val shown get() = idle.details.storedSlots()
    private fun swap(a: Int, b: Int): Map<Int, String> = shown.swapped(a, b).also { viewModel.onSetLineup("2-3-1", it) }
    private fun echo(slots: Map<Int, String>) = LiveMatchUpdate(score = MatchScore("m1", 0, 0), lineup = MatchLineup("2-3-1", slots))

    @Test
    fun swapsMadeBeforeTheReplyAreSentInOrderTheLatestOnce() = runTest {
        viewModel.load("m1")
        server.lineupGate = CompletableDeferred()
        val first = swap(1, 2)
        swap(3, 4)
        val third = swap(5, 6)
        // Only the first is on its way; the screen shows the latest.
        assertEquals(listOf(first), server.lineupsSent)
        assertEquals(third, shown)

        server.lineupGate!!.complete(Unit)
        // The two made meanwhile go as one, the latest, after the first returns.
        assertEquals(listOf(first, third), server.lineupsSent)
        assertEquals(third, server.details.storedSlots())
    }

    @Test
    fun saveLeavesOnlyOnceThePendingLineupIsOnTheServer() = runTest {
        viewModel.load("m1")
        server.lineupGate = CompletableDeferred()
        val moved = swap(1, 2)
        var left = false
        viewModel.onSaveLineup { left = true }
        assertEquals(false, left)

        server.lineupGate!!.complete(Unit)
        assertEquals(true, left)
        assertEquals(moved, server.details.storedSlots())
    }

    @Test
    fun aRefusedSaveStaysWithTheError() = runTest {
        viewModel.load("m1")
        server.lineupGate = CompletableDeferred()
        swap(1, 2)
        var left = false
        viewModel.onSaveLineup { left = true }

        server.lineupGate!!.completeExceptionally(IllegalStateException("refused"))
        assertEquals(false, left)
    }

    @Test
    fun anOlderEchoDoesNotPutThePitchBack() = runTest {
        viewModel.load("m1")
        val first = swap(1, 2)
        server.lineupGate = CompletableDeferred()
        val second = swap(3, 4)
        // The first swap's echo arrives after the second swap was made.
        server.socket.emit(echo(first))
        assertEquals(second, shown)

        server.lineupGate!!.complete(Unit)
        server.socket.emit(echo(second))
        assertEquals(second, shown)
        // The next swap is worked out from the right pitch: p4 and p5 (slots 3 and 4 swapped) stay put.
        val third = swap(1, 6)
        assertEquals(listOf("p1", "p7", "p2", "p5", "p4", "p6", "p3"), (0..6).map { third.getValue(it) })

        // Once ours is back, another coach's change is taken in.
        server.socket.emit(echo(third))
        val elsewhere = third.swapped(0, 1)
        server.socket.emit(echo(elsewhere))
        assertEquals(elsewhere, shown)
    }

    // ---- The Events tab's filter lives with the game's state (TECHNICAL_DECISIONS §99) ----

    @Test
    fun theEventsFilterSurvivesTabsAndUpdatesAndStartsEmpty() = runTest {
        viewModel.load("m1")
        assertEquals(EventFilter(), idle.eventFilter)

        val filter = EventFilter(setOf(EventFilterType.SHOTS), FilterSide.OPPONENT)
        viewModel.onEventFilterChange(filter)
        viewModel.onTabSelected(LiveMatchTab.PITCH)
        viewModel.onTabSelected(LiveMatchTab.EVENTS)
        assertEquals(filter, idle.eventFilter)
        // A change coming in from another phone keeps it.
        server.socket.emit(echo(shown))
        assertEquals(filter, idle.eventFilter)
    }

    @Test
    fun loadingTheSameGameAgainKeepsTheFilterAndTabButAnotherGameStartsEmpty() = runTest {
        viewModel.load("m1")
        val filter = EventFilter(setOf(EventFilterType.CARDS))
        viewModel.onEventFilterChange(filter)
        viewModel.onTabSelected(LiveMatchTab.EVENTS)

        // The screen came back after a rotation.
        viewModel.load("m1")
        assertEquals(filter, idle.eventFilter)
        assertEquals(LiveMatchTab.EVENTS, idle.selectedTab)

        // Another game: the state is rebuilt empty.
        server.details = server.details.copy(match = server.details.match.copy(id = "m2"))
        viewModel.load("m2")
        assertEquals(EventFilter(), idle.eventFilter)
        assertEquals(LiveMatchTab.PITCH, idle.selectedTab)
    }

    // ---- A change answers with the events and the score: no reads after it (TECHNICAL_DECISIONS §94) ----

    @Test
    fun aGoalIsOneCallThatBringsTheEventAndTheScoreWithNoReadsAfterIt() = runTest {
        viewModel.load("m1")
        val readsBefore = server.reads

        viewModel.onLogGoal(minute = 7, isOpponent = false)
        viewModel.onLogGoal(minute = 9, isOpponent = true)

        assertEquals(MatchScore("m1", 1, 1), idle.score)
        assertEquals(listOf(7, 9), idle.events.map { it.minute })
        assertEquals(readsBefore, server.reads)
    }

    @Test
    fun aPlayersGoalAndItsDeletionTakeTheirEventsAndScoreFromTheAnswer() = runTest {
        viewModel.load("m1")
        val readsBefore = server.reads

        viewModel.onLogPlayerGoal(scorerId = "p9", assistPlayerId = null, minute = 12)
        assertEquals(MatchScore("m1", 1, 0), idle.score)
        val goal = idle.events.single()

        viewModel.onDeleteEvent(goal.id)
        assertEquals(MatchScore("m1", 0, 0), idle.score)
        assertEquals(emptyList(), idle.events)
        assertEquals(readsBefore, server.reads)
    }

    @Test
    fun aSubstitutionDoesNotWipeASwapMadeWhileItWasSending() = runTest {
        viewModel.load("m1")
        server.eventGate = CompletableDeferred()
        viewModel.onSubstitute(outPlayerId = "p7", inPlayerId = "p8", minute = 10)
        val swapped = swap(1, 2)

        server.eventGate!!.complete(Unit)
        // Both stand: the swap on the pitch, the substitution in the log.
        assertEquals(swapped, shown)
        assertEquals(listOf(EventType.SUBSTITUTION_OUT, EventType.SUBSTITUTION_IN), idle.events.map { it.type })
        assertEquals(false, idle.isSubmitting)
    }

    @Test
    fun aSwapThenASubstitutionReachTheServerInThatOrder() = runTest {
        viewModel.load("m1")
        server.lineupGate = CompletableDeferred()
        val swapped = swap(1, 2)
        viewModel.onSubstitute(outPlayerId = "p2", inPlayerId = "p8", minute = 10)
        // The substitution waits for the swap to be saved.
        assertEquals(emptyList<Pair<EventType, String?>>(), server.eventsSent)

        server.lineupGate!!.complete(Unit)
        assertEquals(listOf<Pair<EventType, String?>>(EventType.SUBSTITUTION_OUT to "p2", EventType.SUBSTITUTION_IN to "p8"), server.eventsSent)
        assertEquals(swapped, shown)
        // p8 comes on where p2 stood after the swap (slot 2).
        assertEquals("p8", idle.details.currentSlots(idle.events, (startSlots.values - "p2" + "p8").toSet())[2])
    }

    @Test
    fun twoSubstitutionsInARowAreNotInterleaved() = runTest {
        viewModel.load("m1")
        server.eventGate = CompletableDeferred()
        viewModel.onSubstitute(outPlayerId = "p6", inPlayerId = "p8", minute = 10)
        viewModel.onSubstitute(outPlayerId = "p7", inPlayerId = "p9", minute = 10)
        server.eventGate!!.complete(Unit)

        assertEquals(
            listOf<Pair<EventType, String?>>(EventType.SUBSTITUTION_OUT to "p6", EventType.SUBSTITUTION_IN to "p8", EventType.SUBSTITUTION_OUT to "p7", EventType.SUBSTITUTION_IN to "p9"),
            server.eventsSent
        )
        // Each player coming on takes the place of the one they replaced.
        val onPitch = (startSlots.values - "p6" - "p7" + "p8" + "p9").toSet()
        val slots = idle.details.currentSlots(idle.events, onPitch)
        assertEquals("p8", slots[5])
        assertEquals("p9", slots[6])
    }

    @Test
    fun aSwapAfterRollingSubstitutionsMovesOnlyTheTwo() = runTest {
        // The mix-up seen in a real game (2026-11-07): players going off and back on, then a swap that
        // moved a third player too, because the substitutions already in it were applied again.
        viewModel.load("m1")
        listOf("p1" to "p8", "p8" to "p9", "p2" to "p1", "p3" to "p8", "p8" to "p2", "p4" to "p3")
            .forEachIndexed { i, (out, into) -> viewModel.onSubstitute(outPlayerId = out, inPlayerId = into, minute = 10 + 2 * i) }
        val onPitch = setOf("p9", "p1", "p2", "p3", "p5", "p6", "p7")
        val before = idle.details.currentSlots(idle.events, onPitch)
        assertEquals(listOf("p9", "p1", "p2", "p3"), (0..3).map { before[it] })

        // p1 and p3 swap; p2 stays where it was.
        val swapped = before.swapped(1, 3)
        viewModel.onSetLineup("2-3-1", swapped)
        assertEquals(swapped, idle.details.currentSlots(idle.events, onPitch))
    }

    @Test
    fun anotherPhoneTakingTheGameOverMakesThisOneWatch() = runTest {
        viewModel.load("m1")
        assertEquals(false, idle.details.liveManagedByOther)

        // Someone else takes over: the socket brings the match with them managing it, and the details
        // (which say this phone only watches now) come again.
        server.details = server.details.copy(match = server.details.match.copy(liveManagerUserId = "other"), liveManagedByOther = true, liveManagerName = "Ana Silva")
        server.socket.emit(LiveMatchUpdate(score = MatchScore("m1", 0, 0), match = server.details.match))
        assertEquals(true, idle.details.liveManagedByOther)
        assertEquals("Ana Silva", idle.details.liveManagerName)

        // And taking it back.
        viewModel.onTakeOver()
        assertEquals(false, idle.details.liveManagedByOther)
        assertEquals("me", idle.details.match.liveManagerUserId)
    }

    @Test
    fun aRefusedSaveShowsTheServersPitchNotAnOldCopy() = runTest {
        viewModel.load("m1")
        val first = swap(1, 2)
        server.lineupGate = CompletableDeferred()
        swap(3, 4)
        swap(5, 6)
        server.lineupGate!!.completeExceptionally(IllegalStateException("refused"))

        // The server only has the first swap, and that's what the pitch shows now. (The error line's
        // text comes from compose resources, which a JVM unit test can't load.)
        assertEquals(first, shown)
    }

    @Test
    fun aRefusedKickOffReloadsTheTeamTheServerHas() = runTest {
        // Before kickoff, with the full team saved.
        server.details = previewLiveDetails(match.copy(status = MatchStatus.SCHEDULED, kickoffAt = null))
        viewModel.load("m1")
        assertEquals(startSlots, shown)

        // Another phone saves the call-up without p1, the goalkeeper: the server drops them from the
        // team, and nothing reaches this phone, which still shows the full team ready to kick off.
        server.details = server.details.copy(callUps = server.details.callUps.filterNot { it.callUp.playerId == "p1" })

        // The kickoff is refused, and the pitch comes again from the server: slot 0 is empty, so the
        // screen goes back to editing on its own, with the error shown.
        viewModel.onKickOff(halfLengthMinutes = 30)
        assertEquals(startSlots - 0, shown)
        assertNotNull(idle.error)
        assertFalse(idle.isSubmitting)
    }

    private val goalElsewhere =MatchEvent("e-other", "m1", EventType.GOAL, 12, "p3", createdAt = Instant.fromEpochMilliseconds(1))

    @Test
    fun aDroppedSocketReconnectsAndCatchesUpOnWhatItMissed() = runTest {
        viewModel.load("m1")
        assertEquals(1, server.connections)
        assertFalse(idle.reconnecting)

        // The socket drops; meanwhile the person running the game scores.
        server.drop.emit(Unit)
        assertTrue(idle.reconnecting)
        server.events = listOf(goalElsewhere)
        server.score = MatchScore("m1", 1, 0)

        // A second later it's back, and the goal it missed is shown.
        main.scheduler.advanceTimeBy(1.seconds)
        main.scheduler.runCurrent()
        assertEquals(2, server.connections)
        assertFalse(idle.reconnecting)
        assertEquals(listOf("e-other"), idle.events.map { it.id })
        assertEquals(1, idle.score.ourScore)

        // And it keeps following the game.
        server.socket.emit(LiveMatchUpdate(score = MatchScore("m1", 2, 0)))
        assertEquals(2, idle.score.ourScore)
    }

    @Test
    fun theSocketClosesInTheBackgroundAndCatchesUpOnReturn() = runTest {
        viewModel.load("m1")
        viewModel.onBackground()
        server.events = listOf(goalElsewhere)
        server.score = MatchScore("m1", 1, 0)

        viewModel.onForeground()
        assertEquals(2, server.connections)
        assertEquals(listOf("e-other"), idle.events.map { it.id })
        assertEquals(1, idle.score.ourScore)
    }

    @Test
    fun aCatchUpWaitsForALineupSaveAndDoesNotUndoIt() = runTest {
        viewModel.load("m1")
        server.lineupGate = CompletableDeferred()
        val swapped = swap(1, 2)
        server.drop.emit(Unit)
        main.scheduler.advanceTimeBy(1.seconds)
        main.scheduler.runCurrent()

        // Reconnected while the save is on its way: the pitch stays as the coach left it, and once
        // the save is in, the catch-up takes the server's pitch, which has it.
        assertEquals(swapped, shown)
        server.lineupGate!!.complete(Unit)
        assertEquals(swapped, shown)
        assertEquals(swapped, server.details.storedSlots())
    }

    // ---- Changing a substitution's minute (TECHNICAL_DECISIONS §97) ----

    private val subOut = MatchEvent("so", "m1", EventType.SUBSTITUTION_OUT, 10, "p7", period = 1, createdAt = Instant.fromEpochMilliseconds(10))
    private val subIn = MatchEvent("si", "m1", EventType.SUBSTITUTION_IN, 10, "p8", period = 1, createdAt = Instant.fromEpochMilliseconds(11))
    private val goalAt5 = MatchEvent("g5", "m1", EventType.GOAL, 5, "p3", period = 1, createdAt = Instant.fromEpochMilliseconds(5))

    @Test
    fun movingASubstitutionReplacesBothRowsFromTheAnswer() = runTest {
        server.events = listOf(goalAt5, subOut, subIn)
        server.score = MatchScore("m1", 1, 0)
        viewModel.load("m1")

        viewModel.onMoveSubstitution("so", "si", 3, 1)

        assertEquals(listOf(com.sportssoftw.squadcall.model.MoveSubstitutionRequest("so", "si", 3, 1)), server.movesSent)
        assertEquals(listOf("so", "si", "g5"), idle.events.map { it.id })
        assertEquals(listOf(3, 3, 5), idle.events.map { it.minute })
        assertEquals(MatchScore("m1", 1, 0), idle.score)
        assertFalse(idle.isSubmitting)
    }

    @Test
    fun aMovedSubstitutionFromTheSocketReplacesTheOldRows() = runTest {
        // Another phone moves the substitution: the socket brings each record at its new minute.
        server.events = listOf(goalAt5, subOut, subIn)
        viewModel.load("m1")

        server.socket.emit(LiveMatchUpdate(event = subOut.copy(minute = 3), score = MatchScore("m1", 1, 0)))
        server.socket.emit(LiveMatchUpdate(event = subIn.copy(minute = 3), score = MatchScore("m1", 1, 0)))

        // One row per record, at the new minute, in order.
        assertEquals(listOf("so", "si", "g5"), idle.events.map { it.id })
        assertEquals(listOf(3, 3, 5), idle.events.map { it.minute })
    }

    @Test
    fun aRefusedMoveShowsTheReasonAndKeepsTheRows() = runTest {
        server.events = listOf(goalAt5, subOut, subIn)
        viewModel.load("m1")
        server.moveRefusal = com.sportssoftw.squadcall.data.remote.ApiException(
            400, "SUB_001", "refused",
            substitutionClash = com.sportssoftw.squadcall.model.SubstitutionClash(
                com.sportssoftw.squadcall.model.SubstitutionClashKind.OUT_PLAYER_NOT_ON_PITCH, "p7", minute = 9, period = 1
            )
        )

        viewModel.onMoveSubstitution("so", "si", 2, 1)

        assertEquals(listOf(goalAt5, subOut, subIn).sortedBy { it.minute }, idle.events)
        val error = assertNotNull(idle.error)
        // The reason names the minute it's about.
        assertTrue("9'" in error, error)
        assertFalse(idle.isSubmitting)
    }

    @Test
    fun removingASubstitutionIsOneCallAndDropsBothRows() = runTest {
        server.events = listOf(goalAt5, subOut, subIn)
        server.score = MatchScore("m1", 1, 0)
        viewModel.load("m1")

        viewModel.onDeleteSubstitution("so", "si")

        assertEquals(listOf("so"), server.deletesSent)
        assertEquals(listOf("g5"), idle.events.map { it.id })
        assertEquals(MatchScore("m1", 1, 0), idle.score)
        assertNull(idle.error)
        assertFalse(idle.isSubmitting)
    }

    @Test
    fun aRefusedRemovalKeepsTheRowsAndSaysItIsTheRemovalThatIsRefused() = runTest {
        server.events = listOf(goalAt5, subOut, subIn)
        viewModel.load("m1")
        server.deleteRefusal = com.sportssoftw.squadcall.data.remote.ApiException(
            400, "SUB_001", "refused",
            substitutionClash = com.sportssoftw.squadcall.model.SubstitutionClash(
                com.sportssoftw.squadcall.model.SubstitutionClashKind.IN_PLAYER_ALREADY_ON_PITCH, "p8", minute = 20, period = 1
            )
        )

        viewModel.onDeleteSubstitution("so", "si")

        assertEquals(listOf(goalAt5, subOut, subIn).sortedBy { it.minute }, idle.events)
        val error = assertNotNull(idle.error)
        val prefix = org.jetbrains.compose.resources.getString(Res.string.msg_live_match_remove_refused, "")
        assertTrue(error.startsWith(prefix) && error.length > prefix.length, error)
        assertTrue("20'" in error, error)
        assertFalse(idle.isSubmitting)
    }

    @Test
    fun aRefusedEventRemovalShowsTheReasonToo() = runTest {
        server.events = listOf(goalAt5, subOut, subIn)
        viewModel.load("m1")
        server.deleteRefusal = com.sportssoftw.squadcall.data.remote.ApiException(
            400, "SUB_001", "refused",
            substitutionClash = com.sportssoftw.squadcall.model.SubstitutionClash(
                com.sportssoftw.squadcall.model.SubstitutionClashKind.IN_PLAYER_ALREADY_ON_PITCH, "p8", minute = 20, period = 1
            )
        )

        viewModel.onDeleteEvent("g5")

        assertEquals(3, idle.events.size)
        val prefix = org.jetbrains.compose.resources.getString(Res.string.msg_live_match_remove_event_refused, "")
        val error = assertNotNull(idle.error)
        assertTrue(error.startsWith(prefix) && error.length > prefix.length && "20'" in error, error)
    }

    @Test
    fun dismissingTheErrorClearsItAndANewActionDoesNotBringItBack() = runTest {
        server.events = listOf(goalAt5, subOut, subIn)
        viewModel.load("m1")
        server.deleteRefusal = com.sportssoftw.squadcall.data.remote.ApiException(
            400, "SUB_001", "refused",
            substitutionClash = com.sportssoftw.squadcall.model.SubstitutionClash(
                com.sportssoftw.squadcall.model.SubstitutionClashKind.IN_PLAYER_ALREADY_ON_PITCH, "p8", minute = 20, period = 1
            )
        )
        viewModel.onDeleteEvent("g5")
        assertNotNull(idle.error)

        viewModel.clearError()
        assertNull(idle.error)

        server.deleteRefusal = null
        viewModel.onDeleteEvent("g5")
        assertNull(idle.error)
    }

    // ---- Editing a goal or card in place (TECHNICAL_DECISIONS §101) ----

    private fun clash(kind: com.sportssoftw.squadcall.model.SubstitutionClashKind, player: String?, minute: Int? = null, type: EventType? = null) =
        com.sportssoftw.squadcall.data.remote.ApiException(
            400, "SUB_001", "refused",
            substitutionClash = com.sportssoftw.squadcall.model.SubstitutionClash(kind, player, eventType = type, minute = minute, period = 1)
        )

    @Test
    fun editingAGoalReplacesTheRowsFromTheAnswer() = runTest {
        server.events = listOf(goalAt5, subOut, subIn)
        server.score = MatchScore("m1", 1, 0)
        viewModel.load("m1")
        val request = com.sportssoftw.squadcall.model.EditMatchEventRequest(minute = 3, period = 1, playerId = "p4")

        viewModel.onEditEvent("g5", request)

        assertEquals(listOf("g5" to request), server.editsSent)
        assertEquals(listOf("g5", "so", "si"), idle.events.map { it.id })
        assertEquals(listOf(3, 10, 10), idle.events.map { it.minute })
        assertEquals("p4", idle.events.first().playerId)
        assertEquals(MatchScore("m1", 1, 0), idle.score)
        assertNull(idle.error)
        assertNull(idle.editRefusal)
        assertFalse(idle.isSubmitting)
    }

    @Test
    fun aRefusedEditKeepsTheRowsAndTheReasonIsForTheSheetNotThePopup() = runTest {
        server.events = listOf(goalAt5, subOut, subIn)
        viewModel.load("m1")
        server.editRefusal = clash(com.sportssoftw.squadcall.model.SubstitutionClashKind.ASSIST_IS_SCORER, "p4", type = EventType.GOAL)

        viewModel.onEditEvent("g5", com.sportssoftw.squadcall.model.EditMatchEventRequest(3, 1, playerId = "p4", assistPlayerId = "p4"))

        assertEquals(listOf(goalAt5, subOut, subIn).sortedBy { it.minute }, idle.events)
        assertEquals(org.jetbrains.compose.resources.getString(Res.string.edit_clash_scorer_is_assist), idle.editRefusal)
        assertNull(idle.error)
        assertFalse(idle.isSubmitting)
    }

    @Test
    fun aScorerNotOnThePitchIsExplainedByWhenTheyComeOn() = runTest {
        // Rafael (p8) comes on at 10': a goal at 3' can't be his, and the reason says when he does come on.
        server.events = listOf(goalAt5, subOut, subIn)
        viewModel.load("m1")
        server.editRefusal = clash(com.sportssoftw.squadcall.model.SubstitutionClashKind.EVENT_PLAYER_NOT_ON_PITCH, "p8", minute = 3, type = EventType.GOAL)

        viewModel.onEditEvent("g5", com.sportssoftw.squadcall.model.EditMatchEventRequest(3, 1, playerId = "p8"))

        assertEquals(org.jetbrains.compose.resources.getString(Res.string.edit_clash_comes_on, "Rafael Lopes", "10'"), idle.editRefusal)
    }

    @Test
    fun aFailureThatIsNotTheRuleIsItsOwnPopupAndLeavesNoReasonForTheSheet() = runTest {
        server.events = listOf(goalAt5, subOut, subIn)
        viewModel.load("m1")
        server.editRefusal = IllegalStateException("offline")

        viewModel.onEditEvent("g5", com.sportssoftw.squadcall.model.EditMatchEventRequest(3, 1, playerId = "p4"))

        assertEquals(org.jetbrains.compose.resources.getString(Res.string.edit_save_failed_body), idle.editFailure)
        assertNull(idle.error)
        assertNull(idle.editRefusal)
        assertEquals(listOf(goalAt5, subOut, subIn).sortedBy { it.minute }, idle.events)
    }

    @Test
    fun aSavedEditWhoseAnswerWasLostIsReadAgainAndNeverSaysNothingChanged() = runTest {
        server.events = listOf(goalAt5, subOut, subIn)
        viewModel.load("m1")
        server.editAnswerLost = IllegalStateException("connection reset")

        viewModel.onEditEvent("g5", com.sportssoftw.squadcall.model.EditMatchEventRequest(3, 1, playerId = "p4"))

        // The rows are the server's (the goal is at 3'), and the popup is not the "Nothing was changed" one.
        assertEquals(3, idle.events.first { it.id == "g5" }.minute)
        assertNotNull(idle.editFailure)
        assertEquals(org.jetbrains.compose.resources.getString(Res.string.edit_save_failed_body), idle.editFailure)
    }

    @Test
    fun aGameThatChangedUnderTheEditIsSaidSoNotCheckTheConnection() = runTest {
        server.events = listOf(goalAt5, subOut, subIn)
        viewModel.load("m1")
        server.editRefusal = com.sportssoftw.squadcall.data.remote.ApiException(409, "CONFLICT", "changed")

        viewModel.onEditEvent("g5", com.sportssoftw.squadcall.model.EditMatchEventRequest(3, 1, playerId = "p4"))

        assertEquals(org.jetbrains.compose.resources.getString(Res.string.edit_save_conflict_body), idle.editFailure)
        server.editRefusal = com.sportssoftw.squadcall.data.remote.ApiException(404, "NOT_FOUND", "gone")
        viewModel.onEditEvent("g5", com.sportssoftw.squadcall.model.EditMatchEventRequest(3, 1, playerId = "p4"))
        assertEquals(org.jetbrains.compose.resources.getString(Res.string.edit_save_conflict_body), idle.editFailure)
    }

    @Test
    fun anEditNotSentBecauseTheGameIsNotOursSaysSoAndSendsNothing() = runTest {
        server.events = listOf(goalAt5)
        server.details = start.copy(liveManagedByOther = true)
        viewModel.load("m1")

        viewModel.onEditEvent("g5", com.sportssoftw.squadcall.model.EditMatchEventRequest(3, 1, playerId = "p4"))

        assertEquals(0, server.editsSent.size)
        assertEquals(org.jetbrains.compose.resources.getString(Res.string.edit_not_allowed_body), idle.editFailure)
        assertFalse(idle.isSubmitting)
    }

    @Test
    fun theReasonGoesWithTheNextActionOrDismissingTheError() = runTest {
        server.events = listOf(goalAt5, subOut, subIn)
        viewModel.load("m1")
        server.editRefusal = clash(com.sportssoftw.squadcall.model.SubstitutionClashKind.ASSIST_IS_SCORER, "p4")
        viewModel.onEditEvent("g5", com.sportssoftw.squadcall.model.EditMatchEventRequest(3, 1, playerId = "p4"))
        assertNotNull(idle.editRefusal)

        viewModel.clearError()
        assertNull(idle.editRefusal)

        viewModel.onEditEvent("g5", com.sportssoftw.squadcall.model.EditMatchEventRequest(3, 1, playerId = "p4"))
        assertNotNull(idle.editRefusal)
        server.editRefusal = null
        viewModel.onEditEvent("g5", com.sportssoftw.squadcall.model.EditMatchEventRequest(4, 1, playerId = "p4"))
        assertNull(idle.editRefusal)
    }

    @Test
    fun anEditIsOnlySentWhileTheGameIsOnAndThisPhoneManagesIt() = runTest {
        server.events = listOf(goalAt5)
        val request = com.sportssoftw.squadcall.model.EditMatchEventRequest(3, 1, playerId = "p4")

        // Half time: allowed.
        server.details = start.copy(match = start.match.copy(status = MatchStatus.HALF_TIME))
        viewModel.load("m1")
        viewModel.onEditEvent("g5", request)
        assertEquals(1, server.editsSent.size)

        // Someone else manages the game: nothing is sent.
        server.details = start.copy(liveManagedByOther = true)
        viewModel.load("m1")
        viewModel.onEditEvent("g5", request)
        assertEquals(1, server.editsSent.size)

        // Without the right to manage it: nothing is sent.
        server.details = start.copy(canManageLiveMatch = false)
        viewModel.load("m1")
        viewModel.onEditEvent("g5", request)
        assertEquals(1, server.editsSent.size)

        // Not started: nothing is sent.
        server.details = start.copy(match = start.match.copy(status = MatchStatus.SCHEDULED))
        viewModel.load("m1")
        viewModel.onEditEvent("g5", request)
        assertEquals(1, server.editsSent.size)
    }
}
