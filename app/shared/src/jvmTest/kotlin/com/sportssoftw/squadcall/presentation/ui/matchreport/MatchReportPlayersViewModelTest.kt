package com.sportssoftw.squadcall.presentation.ui.matchreport

import com.sportssoftw.squadcall.domain.repository.MatchRepository
import com.sportssoftw.squadcall.domain.repository.OpponentPlayerRepository
import com.sportssoftw.squadcall.domain.repository.OpponentRepository
import com.sportssoftw.squadcall.domain.service.SocketEvent
import com.sportssoftw.squadcall.domain.usecase.GetMatchReportUseCase
import com.sportssoftw.squadcall.domain.usecase.SaveMatchReportUseCase
import com.sportssoftw.squadcall.model.OpponentPlayerFilterOptions
import com.sportssoftw.squadcall.model.ClubMatchesUpdate
import com.sportssoftw.squadcall.model.CreateMatchEventRequest
import com.sportssoftw.squadcall.model.CreateMatchRequest
import com.sportssoftw.squadcall.model.CreateOpponentRequest
import com.sportssoftw.squadcall.model.EditMatchEventRequest
import com.sportssoftw.squadcall.model.LinkOpponentPlayerRequest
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
import com.sportssoftw.squadcall.model.Opponent
import com.sportssoftw.squadcall.model.OpponentDetails
import com.sportssoftw.squadcall.model.OpponentList
import com.sportssoftw.squadcall.model.OpponentPlayer
import com.sportssoftw.squadcall.model.OpponentPlayerDetails
import com.sportssoftw.squadcall.model.OpponentPlayerInput
import com.sportssoftw.squadcall.model.OpponentPlayerPosition
import com.sportssoftw.squadcall.model.OpponentPlayerSummary
import com.sportssoftw.squadcall.model.Paging
import com.sportssoftw.squadcall.model.SaveMatchRecordRequest
import com.sportssoftw.squadcall.model.SaveMatchReportRequest
import com.sportssoftw.squadcall.model.SetMatchLineupRequest
import com.sportssoftw.squadcall.model.StartMatchRequest
import com.sportssoftw.squadcall.model.UpdateMatchRequest
import com.sportssoftw.squadcall.model.UpdateOpponentRequest
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

/** The report view-model's players flows: the game's players, the sheet, and taking a player off the game. */
class MatchReportPlayersViewModelTest {

    private class FakeOpponents : OpponentRepository {
        var details: OpponentDetails? = null
        override suspend fun getOpponents(clubId: String, ageGroupId: String?): List<Opponent> = error("unused")
        override suspend fun getOpponentList(clubId: String, ageGroupId: String?, query: String, offset: Int, limit: Int?): OpponentList = error("unused")
        override suspend fun getOpponentDetails(opponentId: String): OpponentDetails = details ?: error("no opponent")
        override suspend fun createOpponent(clubId: String, request: CreateOpponentRequest): Opponent = error("unused")
        override suspend fun updateOpponent(opponentId: String, request: UpdateOpponentRequest) = error("unused")
        override suspend fun deleteOpponent(opponentId: String) = error("unused")
        override suspend fun uploadOpponentLogo(opponentId: String, ageGroupId: String?, bytes: ByteArray): String = error("unused")
        override suspend fun deleteOpponentLogo(opponentId: String, ageGroupId: String?) = error("unused")
    }

    private class FakePlayers : OpponentPlayerRepository {
        override suspend fun filterOptions(clubId: String): OpponentPlayerFilterOptions = error("unused")
        val saved = mutableListOf<OpponentPlayerSummary>()
        val linked = mutableListOf<LinkOpponentPlayerRequest>()
        val unlinked = mutableListOf<String>()
        var unlinkFails = false
        override suspend fun suggestions(opponentId: String, matchId: String?, query: String?): List<OpponentPlayerSummary> = saved
        override suspend fun linkToMatch(matchId: String, request: LinkOpponentPlayerRequest): OpponentPlayerSummary {
            linked += request
            request.opponentPlayerId?.let { id -> return saved.first { it.player.id == id } }
            return OpponentPlayerSummary(
                player = OpponentPlayer(id = "new", opponentId = "o1", shirtNumber = request.player?.shirtNumber, name = request.player?.name),
                opponentName = "AD Fontelas",
                gamesSeen = 1
            )
        }
        override suspend fun unlinkFromMatch(matchId: String, playerId: String) {
            if (unlinkFails) throw IllegalStateException("offline")
            unlinked += playerId
        }
        override suspend fun details(playerId: String): OpponentPlayerDetails = error("unused")
        override suspend fun update(playerId: String, input: OpponentPlayerInput): OpponentPlayer = error("unused")
        override suspend fun page(
            clubId: String, opponentId: String?, position: com.sportssoftw.squadcall.model.OpponentPlayerPosition?,
            birthYear: Int?, ratingAbove: Int?, query: String?, offset: Int, limit: Int
        ): com.sportssoftw.squadcall.model.OpponentPlayerPage = error("unused")
        override suspend fun delete(playerId: String): Unit = error("unused")
    }

    private val players = FakePlayers()
    private val opponents = FakeOpponents()
    private val matches = FakeMatchRepository()

    private val ricardo = OpponentPlayerSummary(
        player = OpponentPlayer(id = "p1", opponentId = "o1", shirtNumber = 10, name = "Ricardo"),
        opponentName = "AD Fontelas",
        gamesSeen = 1
    )
    private val tiago = OpponentPlayerSummary(
        player = OpponentPlayer(id = "p2", opponentId = "o1", shirtNumber = 12, name = "Tiago", position = OpponentPlayerPosition.MIDFIELD),
        opponentName = "AD Fontelas",
        gamesSeen = 2
    )

    private val viewModel = MatchReportViewModel(
        GetMatchReportUseCase(matches), SaveMatchReportUseCase(matches), players, opponents
    )

    private val idle get() = viewModel.state.value as MatchReportUiState.Idle

    private fun report(canEdit: Boolean = true) = MatchReportDetails(
        match = Match("m1", "c1", "t1", "o1", dateTime = Instant.parse("2026-09-27T10:00:00Z"), status = MatchStatus.FINISHED, halfLengthMinutes = 35, fullTimeMinute = 70),
        teamName = "Sub-15 A",
        opponentName = "AD Fontelas",
        playerStats = emptyList(),
        canEdit = canEdit,
        opponentPlayers = listOf(ricardo, tiago)
    )

    @BeforeTest fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        matches.report = report()
        opponents.details = OpponentDetails(
            opponent = Opponent(id = "o1", clubId = "c1", name = "AD Fontelas", shortName = "ADF", logoUrl = "/opponents/o1/logo/x.png"),
            clubName = "Club", matches = emptyList(), scores = emptyList(), teams = emptyList(), seasons = emptyList()
        )
        players.saved.clear(); players.saved += listOf(ricardo, tiago)
    }

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    @Test
    fun loadingTheReportAlsoLoadsTheOpponentForItsLogo() = runTest {
        viewModel.load("m1", startEditing = false)
        assertEquals("ADF", idle.opponent?.shortName)
        assertEquals("/opponents/o1/logo/x.png", idle.opponent?.logoUrl)
    }

    @Test
    fun aFailedOpponentLoadLeavesTheReportWithoutALogo() = runTest {
        opponents.details = null
        viewModel.load("m1", startEditing = false)
        assertNull(idle.opponent)
        assertEquals(2, idle.details.opponentPlayers.size)
    }

    @Test
    fun removingAPlayerFromTheGameUnlinksOnlyThatPlayerAndDropsItsRow() = runTest {
        viewModel.load("m1", startEditing = false)
        viewModel.removePlayerFromGame("p1")
        assertEquals(listOf("p1"), players.unlinked)
        assertEquals(listOf("p2"), idle.details.opponentPlayers.map { it.player.id })
        assertNull(idle.saveErrorMessage)
    }

    @Test
    fun aFailedRemoveKeepsTheRowAndShowsTheError() = runTest {
        viewModel.load("m1", startEditing = false)
        players.unlinkFails = true
        viewModel.removePlayerFromGame("p1")
        assertEquals(2, idle.details.opponentPlayers.size)
        assertNotNull(idle.saveErrorMessage)
    }

    @Test
    fun tappingASavedPlayerAddsItToTheGameAndClosesTheSheet() = runTest {
        viewModel.load("m1", startEditing = false)
        viewModel.openAddPlayer()
        players.saved.clear(); players.saved += listOf(ricardo, tiago)
        viewModel.onLinkSavedPlayer("p2")
        assertEquals("p2", players.linked.single().opponentPlayerId)
        // The sheet stays open on the list; the player is now in the game and the spinner is done.
        assertNotNull(idle.playerSheet)
        assertNull(idle.playerSheet?.linkingId)
        assertTrue(idle.details.opponentPlayers.any { it.player.id == "p2" })
    }

    @Test
    fun aNewPlayerIsCreatedUnderTheGameAndLinkedToIt() = runTest {
        viewModel.load("m1", startEditing = false)
        viewModel.openAddPlayer()
        viewModel.onOpenNewPlayerForm()
        viewModel.onPlayerFormChanged { it.copy(name = "Ana", shirtNumber = "7") }
        viewModel.onSavePlayerForm()
        val sent = players.linked.single()
        assertNull(sent.opponentPlayerId)
        assertEquals("Ana", sent.player?.name)
        assertEquals(7, sent.player?.shirtNumber)
        // Back on the list, the new player is in the game.
        assertEquals(false, idle.playerSheet?.formOpen)
        assertTrue(idle.details.opponentPlayers.any { it.player.name == "Ana" })
    }

    @Test
    fun anEmptyFormSavesNothingAndSaysSo() = runTest {
        viewModel.load("m1", startEditing = false)
        viewModel.openAddPlayer()
        viewModel.onOpenNewPlayerForm()
        viewModel.onSavePlayerForm()
        assertTrue(players.linked.isEmpty())
        assertEquals(SheetError.NO_FIELDS, idle.playerSheet?.error)
    }

    @Test
    fun aReadOnlyReportCannotRemoveOrAddPlayers() = runTest {
        matches.report = report(canEdit = false)
        viewModel.load("m1", startEditing = false)
        viewModel.removePlayerFromGame("p1")
        viewModel.openAddPlayer()
        assertTrue(players.unlinked.isEmpty())
        assertNull(idle.playerSheet)
    }
}

private class FakeMatchRepository : MatchRepository {
    override suspend fun createMatch(request: CreateMatchRequest): Match = error("unused")
    override suspend fun getMatchesPage( clubId: String, status: MatchListStatus, seasonId: String?, ageGroupId: String?, teamId: String?, offset: Int, limit: Int): MatchesPage = error("unused")
    override suspend fun getMatchDetails(matchId: String): MatchDetails = error("unused")
    override suspend fun updateMatch(matchId: String, request: UpdateMatchRequest): Unit = error("unused")
    override suspend fun deleteMatch(matchId: String): Unit = error("unused")
    override suspend fun updateMatchStatus(matchId: String, status: MatchStatus): Unit = error("unused")
    override suspend fun startMatch(matchId: String, request: StartMatchRequest): Unit = error("unused")
    override suspend fun setLineup(matchId: String, request: SetMatchLineupRequest): MatchLineup = error("unused")
    override suspend fun pauseMatch(matchId: String): Unit = error("unused")
    override suspend fun takeOverLiveMatch(matchId: String): Unit = error("unused")
    override suspend fun resumeMatch(matchId: String): Unit = error("unused")
    override suspend fun setMatchMinute(matchId: String, minute: Int): Unit = error("unused")
    override suspend fun manageCallUps(matchId: String, playerIds: List<String>): Unit = error("unused")
    var report: MatchReportDetails? = null
    override suspend fun getMatchReport(matchId: String): MatchReportDetails = report ?: error("no report")
    override suspend fun saveMatchReport(matchId: String, request: SaveMatchReportRequest): MatchReport = error("unused")
    override suspend fun saveMatchRecord(matchId: String, request: SaveMatchRecordRequest): Match = error("unused")
    override suspend fun getMatchEvents(matchId: String): List<MatchEvent> = error("unused")
    override suspend fun getMatchScore(matchId: String): MatchScore = error("unused")
    override suspend fun addMatchEvent(matchId: String, request: CreateMatchEventRequest): MatchEvent = error("unused")
    override suspend fun addMatchEventWithState(matchId: String, request: CreateMatchEventRequest): MatchEventAdded = error("unused")
    override suspend fun deleteMatchEvent(matchId: String, eventId: String): MatchEventsState = error("unused")
    override suspend fun moveSubstitution(matchId: String, request: MoveSubstitutionRequest): MatchEventsState = error("unused")
    override suspend fun editEvent(matchId: String, eventId: String, request: EditMatchEventRequest): MatchEventsState = error("unused")
    override fun observeLiveMatch(matchId: String): Flow<SocketEvent<LiveMatchUpdate>> = error("unused")
    override fun observeClubMatches(clubId: String): Flow<SocketEvent<ClubMatchesUpdate>> = error("unused")
}
