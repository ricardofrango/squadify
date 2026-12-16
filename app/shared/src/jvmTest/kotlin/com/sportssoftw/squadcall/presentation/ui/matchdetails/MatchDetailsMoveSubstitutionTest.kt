package com.sportssoftw.squadcall.presentation.ui.matchdetails

import com.sportssoftw.squadcall.data.remote.ApiException
import com.sportssoftw.squadcall.domain.repository.MatchRepository
import com.sportssoftw.squadcall.domain.service.SocketEvent
import com.sportssoftw.squadcall.domain.usecase.DeleteMatchUseCase
import com.sportssoftw.squadcall.domain.usecase.EditMatchEventUseCase
import com.sportssoftw.squadcall.domain.usecase.MoveSubstitutionUseCase
import com.sportssoftw.squadcall.domain.usecase.UpdateMatchUseCase
import com.sportssoftw.squadcall.domain.usecase.ViewMatchDetailsUseCase
import com.sportssoftw.squadcall.model.ClubMatchesUpdate
import com.sportssoftw.squadcall.model.CreateMatchEventRequest
import com.sportssoftw.squadcall.model.CreateMatchRequest
import com.sportssoftw.squadcall.model.EditMatchEventRequest
import com.sportssoftw.squadcall.model.EventType
import com.sportssoftw.squadcall.model.LiveMatchUpdate
import com.sportssoftw.squadcall.model.Match
import com.sportssoftw.squadcall.model.MatchDetails
import com.sportssoftw.squadcall.model.MatchEvent
import com.sportssoftw.squadcall.model.MatchEventAdded
import com.sportssoftw.squadcall.model.MatchEventsState
import com.sportssoftw.squadcall.model.MatchLineup
import com.sportssoftw.squadcall.model.MatchListStatus
import com.sportssoftw.squadcall.model.MatchReport
import com.sportssoftw.squadcall.model.MatchReportDetails
import com.sportssoftw.squadcall.model.MatchScore
import com.sportssoftw.squadcall.model.MatchStatus
import com.sportssoftw.squadcall.model.MatchesPage
import com.sportssoftw.squadcall.model.MoveSubstitutionRequest
import com.sportssoftw.squadcall.model.SaveMatchRecordRequest
import com.sportssoftw.squadcall.model.SaveMatchReportRequest
import com.sportssoftw.squadcall.model.SetMatchLineupRequest
import com.sportssoftw.squadcall.model.StartMatchRequest
import com.sportssoftw.squadcall.model.SubstitutionClash
import com.sportssoftw.squadcall.model.SubstitutionClashKind
import com.sportssoftw.squadcall.model.UpdateMatchRequest
import com.sportssoftw.squadcall.presentation.ui.livematch.EventFilter
import com.sportssoftw.squadcall.presentation.ui.livematch.EventFilterType
import org.jetbrains.compose.resources.getString
import squadcall.app.shared.generated.resources.Res
import squadcall.app.shared.generated.resources.edit_clash_scorer_is_assist
import squadcall.app.shared.generated.resources.edit_save_conflict_body
import squadcall.app.shared.generated.resources.edit_save_failed_body
import squadcall.app.shared.generated.resources.edit_saved_not_refreshed_body
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * Changing a substitution's minute after the game, from the finished match's Events tab (TECHNICAL_DECISIONS §97):
 * the server rebuilds the minutes and stats, so the details are read again; a refusal is the screen's transient error.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MatchDetailsMoveSubstitutionTest {

    private val subOut = MatchEvent("so", "m1", EventType.SUBSTITUTION_OUT, 10, "p7", period = 1, createdAt = Instant.fromEpochMilliseconds(10))
    private val subIn = MatchEvent("si", "m1", EventType.SUBSTITUTION_IN, 10, "p8", period = 1, createdAt = Instant.fromEpochMilliseconds(11))

    private class FakeServer(var details: MatchDetails) : MatchRepository {
        var detailReads = 0
        val movesSent = mutableListOf<MoveSubstitutionRequest>()
        var moveRefusal: Exception? = null

        // Set: reading the details fails (the connection drops after a save).
        var detailsFail: Exception? = null
        override suspend fun getMatchDetails(matchId: String): MatchDetails { detailReads++; detailsFail?.let { throw it }; return details }
        override suspend fun moveSubstitution(matchId: String, request: MoveSubstitutionRequest): MatchEventsState {
            movesSent += request
            moveRefusal?.let { throw it }
            details = details.copy(events = details.events.map {
                if (it.id == request.outEventId || it.id == request.inEventId) it.copy(minute = request.minute, period = request.period) else it
            })
            return MatchEventsState(details.events, details.score)
        }

        val editsSent = mutableListOf<Pair<String, EditMatchEventRequest>>()
        var editRefusal: Exception? = null
        override suspend fun editEvent(matchId: String, eventId: String, request: EditMatchEventRequest): MatchEventsState {
            editsSent += eventId to request
            editRefusal?.let { throw it }
            details = details.copy(events = details.events.map { if (it.id == eventId) it.copy(minute = request.minute, period = request.period) else it })
            return MatchEventsState(details.events, details.score)
        }

        override suspend fun createMatch(request: CreateMatchRequest): Match = error("unused")
        override suspend fun getMatchesPage(clubId: String, status: MatchListStatus, seasonId: String?, ageGroupId: String?, teamId: String?, offset: Int, limit: Int): MatchesPage = error("unused")
        override suspend fun updateMatch(matchId: String, request: UpdateMatchRequest) = error("unused")
        override suspend fun deleteMatch(matchId: String) = error("unused")
        override suspend fun updateMatchStatus(matchId: String, status: MatchStatus) = error("unused")
        override suspend fun startMatch(matchId: String, request: StartMatchRequest) = error("unused")
        override suspend fun setLineup(matchId: String, request: SetMatchLineupRequest): MatchLineup = error("unused")
        override suspend fun pauseMatch(matchId: String) = error("unused")
        override suspend fun takeOverLiveMatch(matchId: String) = error("unused")
        override suspend fun resumeMatch(matchId: String) = error("unused")
        override suspend fun setMatchMinute(matchId: String, minute: Int) = error("unused")
        override suspend fun manageCallUps(matchId: String, playerIds: List<String>) = error("unused")
        override suspend fun getMatchReport(matchId: String): MatchReportDetails = error("unused")
        override suspend fun saveMatchReport(matchId: String, request: SaveMatchReportRequest): MatchReport = error("unused")
        override suspend fun saveMatchRecord(matchId: String, request: SaveMatchRecordRequest): Match = error("unused")
        override suspend fun getMatchEvents(matchId: String): List<MatchEvent> = error("unused")
        override suspend fun getMatchScore(matchId: String): MatchScore = error("unused")
        override suspend fun addMatchEvent(matchId: String, request: CreateMatchEventRequest): MatchEvent = error("unused")
        override suspend fun addMatchEventWithState(matchId: String, request: CreateMatchEventRequest): MatchEventAdded = error("unused")
        override suspend fun deleteMatchEvent(matchId: String, eventId: String): MatchEventsState = error("unused")
        override fun observeLiveMatch(matchId: String): Flow<SocketEvent<LiveMatchUpdate>> = error("unused")
        override fun observeClubMatches(clubId: String): Flow<SocketEvent<ClubMatchesUpdate>> = error("unused")
    }

    private val server = FakeServer(
        previewFinishedDetails(canSeeRecord = true).let { it.copy(match = it.match.copy(id = "m1"), events = listOf(subOut, subIn)) }
    )
    private val viewModel = MatchDetailsViewModel(
        ViewMatchDetailsUseCase(server), UpdateMatchUseCase(server), DeleteMatchUseCase(server), MoveSubstitutionUseCase(server), EditMatchEventUseCase(server)
    )

    private val idle get() = viewModel.state.value as MatchDetailsUiState.Idle

    @BeforeTest fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @AfterTest fun tearDown() = Dispatchers.resetMain()

    @Test
    fun theEventsFilterIsKeptApartFromTheStateSoAReloadKeepsIt() = runTest {
        viewModel.load("m1")
        assertEquals(EventFilter(), viewModel.eventFilter.value)
        val filter = EventFilter(setOf(EventFilterType.SUBSTITUTIONS), playerId = "p7")
        viewModel.onEventFilterChange(filter)

        viewModel.load("m1", forceReload = true)
        viewModel.onMoveSubstitution("so", "si", 3, 1)

        assertEquals(filter, viewModel.eventFilter.value)
    }

    @Test
    fun aMoveAfterTheGameRefetchesTheDetails() = runTest {
        viewModel.load("m1")
        val readsBefore = server.detailReads

        viewModel.onMoveSubstitution("so", "si", 3, 1)

        assertEquals(listOf(MoveSubstitutionRequest("so", "si", 3, 1)), server.movesSent)
        // Read again: the minutes, the stats and the timeline come from the server's rebuild.
        assertEquals(readsBefore + 1, server.detailReads)
        assertEquals(listOf(3, 3), idle.details.events.filter { it.id == "so" || it.id == "si" }.map { it.minute })
        assertFalse(idle.isUpdatingMatch)
        assertEquals(null, idle.transientError)
    }

    @Test
    fun aRefusalSetsTheTransientError() = runTest {
        viewModel.load("m1")
        server.moveRefusal = ApiException(
            400, "SUB_001", "refused",
            substitutionClash = SubstitutionClash(SubstitutionClashKind.OUT_PLAYER_NOT_ON_PITCH, "p7", minute = 9, period = 1)
        )

        viewModel.onMoveSubstitution("so", "si", 2, 1)

        assertNotNull(idle.transientError)
        assertEquals(listOf(10, 10), idle.details.events.filter { it.id == "so" || it.id == "si" }.map { it.minute })
        assertFalse(idle.isUpdatingMatch)
    }

    // ---- Editing a goal or card after the game (TECHNICAL_DECISIONS §101) ----

    private val goal = MatchEvent("g1", "m1", EventType.GOAL, 12, "p7", period = 1, createdAt = Instant.fromEpochMilliseconds(12))
    private val request = EditMatchEventRequest(minute = 8, period = 1, playerId = "p7")

    private fun withGoal() {
        server.details = server.details.copy(events = listOf(goal, subOut, subIn))
    }

    @Test
    fun anEditAfterTheGameRefetchesTheDetails() = runTest {
        withGoal()
        viewModel.load("m1")
        val readsBefore = server.detailReads

        viewModel.onEditEvent("g1", request)

        assertEquals(listOf("g1" to request), server.editsSent)
        // Read again: the stats and the timeline come from the server's rebuild.
        assertEquals(readsBefore + 1, server.detailReads)
        assertEquals(8, idle.details.events.first { it.id == "g1" }.minute)
        assertFalse(idle.isUpdatingMatch)
        assertNull(idle.transientError)
        assertNull(idle.editRefusal)
    }

    @Test
    fun aRefusedEditIsTheSheetsReasonNotThePopup() = runTest {
        withGoal()
        viewModel.load("m1")
        server.editRefusal = ApiException(
            400, "SUB_001", "refused",
            substitutionClash = SubstitutionClash(SubstitutionClashKind.ASSIST_IS_SCORER, "p7", eventType = EventType.GOAL, minute = 8, period = 1)
        )

        viewModel.onEditEvent("g1", request)

        assertEquals(getString(Res.string.edit_clash_scorer_is_assist), idle.editRefusal)
        assertNull(idle.transientError)
        assertEquals(12, idle.details.events.first { it.id == "g1" }.minute)
        assertFalse(idle.isUpdatingMatch)

        // Dismissing clears it.
        viewModel.clearTransientError()
        assertNull(idle.editRefusal)
    }

    @Test
    fun aFailureThatIsNotTheRuleIsItsOwnPopup() = runTest {
        withGoal()
        viewModel.load("m1")
        server.editRefusal = IllegalStateException("offline")

        viewModel.onEditEvent("g1", request)

        assertEquals(getString(Res.string.edit_save_failed_body), idle.editFailure)
        assertNull(idle.transientError)
        assertNull(idle.editRefusal)
        assertFalse(idle.isUpdatingMatch)
    }

    @Test
    fun aGameThatChangedUnderTheEditIsSaidSo() = runTest {
        withGoal()
        viewModel.load("m1")
        server.editRefusal = ApiException(409, "CONFLICT", "changed")

        viewModel.onEditEvent("g1", request)

        assertEquals(getString(Res.string.edit_save_conflict_body), idle.editFailure)
    }

    @Test
    fun aSavedEditWhoseRereadFailsNeverSaysNothingWasChanged() = runTest {
        withGoal()
        viewModel.load("m1")
        server.detailsFail = IllegalStateException("offline")

        viewModel.onEditEvent("g1", request)

        // The save went through: the popup says so, not "Nothing was changed", and the sheet may close.
        assertEquals(1, server.editsSent.size)
        assertEquals(getString(Res.string.edit_saved_not_refreshed_body), idle.editFailure)
        assertTrue(idle.editSavedNotRefreshed)
        assertNull(idle.transientError)
        assertFalse(idle.isUpdatingMatch)

        viewModel.clearTransientError()
        assertNull(idle.editFailure)
        assertFalse(idle.editSavedNotRefreshed)
    }

    @Test
    fun aSavedEditWhoseAnswerWasLostReadsTheGameAgain() = runTest {
        withGoal()
        viewModel.load("m1")
        server.details = server.details.copy(events = server.details.events.map { if (it.id == "g1") it.copy(minute = 8) else it })
        server.editRefusal = IllegalStateException("connection reset")

        viewModel.onEditEvent("g1", request)

        assertEquals(8, idle.details.events.first { it.id == "g1" }.minute)
        assertEquals(getString(Res.string.edit_save_failed_body), idle.editFailure)
    }

    @Test
    fun anEditIsNotSentUnlessTheGameIsFinished() = runTest {
        withGoal()
        server.details = server.details.copy(match = server.details.match.copy(status = MatchStatus.SCHEDULED))
        viewModel.load("m1", forceReload = true)

        viewModel.onEditEvent("g1", request)

        assertEquals(0, server.editsSent.size)
        assertFalse(idle.isUpdatingMatch)
    }

    @Test
    fun anEditIsOnlySentForStaffAfterAGameFollowedLive() = runTest {
        // Staff, a game followed live: sent.
        withGoal()
        viewModel.load("m1")
        viewModel.onEditEvent("g1", request)
        assertEquals(1, server.editsSent.size)

        // Without the right to change the game: nothing is sent.
        server.details = server.details.copy(canManageLiveMatch = false)
        viewModel.load("m1", forceReload = true)
        viewModel.onEditEvent("g1", request)
        assertEquals(1, server.editsSent.size)

        // A game entered after it was played: nothing is sent.
        server.details = server.details.copy(canManageLiveMatch = true, match = server.details.match.copy(enteredAfterGame = true))
        viewModel.load("m1", forceReload = true)
        viewModel.onEditEvent("g1", request)
        assertEquals(1, server.editsSent.size)
        assertTrue(server.editsSent.all { it.first == "g1" })
    }
}
