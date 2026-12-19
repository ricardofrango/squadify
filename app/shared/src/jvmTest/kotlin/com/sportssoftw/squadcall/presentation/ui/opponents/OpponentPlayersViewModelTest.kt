package com.sportssoftw.squadcall.presentation.ui.opponents

import com.sportssoftw.squadcall.domain.repository.OpponentPlayerRepository
import com.sportssoftw.squadcall.model.OpponentPlayerFilterOptions
import com.sportssoftw.squadcall.model.LinkOpponentPlayerRequest
import com.sportssoftw.squadcall.model.OpponentPlayer
import com.sportssoftw.squadcall.model.OpponentPlayerDetails
import com.sportssoftw.squadcall.model.OpponentPlayerInput
import com.sportssoftw.squadcall.model.OpponentPlayerSummary
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

class OpponentPlayersViewModelTest {

    private class FakePlayers : OpponentPlayerRepository {
        override suspend fun filterOptions(clubId: String): OpponentPlayerFilterOptions = error("unused")
        var players: List<OpponentPlayerSummary> = emptyList()
        var fails = false
        val requested = mutableListOf<String>()

        override suspend fun suggestions(opponentId: String, matchId: String?, query: String?): List<OpponentPlayerSummary> {
            requested += opponentId
            if (fails) throw IllegalStateException("offline")
            return players
        }

        override suspend fun linkToMatch(matchId: String, request: LinkOpponentPlayerRequest): OpponentPlayerSummary = error("unused")
        override suspend fun unlinkFromMatch(matchId: String, playerId: String): Unit = error("unused")
        override suspend fun details(playerId: String): OpponentPlayerDetails = error("unused")
        override suspend fun update(playerId: String, input: OpponentPlayerInput): OpponentPlayer = error("unused")
        override suspend fun page(
            clubId: String, opponentId: String?, position: com.sportssoftw.squadcall.model.OpponentPlayerPosition?,
            birthYear: Int?, ratingAbove: Int?, query: String?, offset: Int, limit: Int
        ): com.sportssoftw.squadcall.model.OpponentPlayerPage = error("unused")
        override suspend fun delete(playerId: String): Unit = error("unused")
    }

    private val players = FakePlayers()
    private val ricardo = OpponentPlayerSummary(
        player = OpponentPlayer(id = "p1", opponentId = "o1", shirtNumber = 10, name = "Ricardo"),
        opponentName = "AD Fontelas",
        gamesSeen = 1
    )

    @BeforeTest fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }
    @AfterTest fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `the referenced players are listed`() {
        players.players = listOf(ricardo)
        val vm = OpponentPlayersViewModel(players)

        vm.load("o1")

        assertEquals(listOf(ricardo), assertIs<OpponentPlayersUiState.Idle>(vm.state.value).players)
    }

    @Test
    fun `a failed load is an error, and retry loads again`() {
        players.fails = true
        val vm = OpponentPlayersViewModel(players)

        vm.load("o1")
        assertIs<OpponentPlayersUiState.Error>(vm.state.value)

        players.fails = false
        players.players = listOf(ricardo)
        vm.retry()

        assertEquals(listOf(ricardo), assertIs<OpponentPlayersUiState.Idle>(vm.state.value).players)
        assertEquals(listOf("o1", "o1"), players.requested)
    }

    @Test
    fun `the same opponent is not loaded again, a forced load is`() {
        players.players = listOf(ricardo)
        val vm = OpponentPlayersViewModel(players)

        vm.load("o1")
        vm.load("o1")
        assertEquals(listOf("o1"), players.requested)

        vm.load("o1", force = true)
        assertEquals(listOf("o1", "o1"), players.requested)
    }

    @Test
    fun `an empty list is shown as empty, not as an error`() {
        val vm = OpponentPlayersViewModel(players)

        vm.load("o1")

        assertEquals(emptyList(), assertIs<OpponentPlayersUiState.Idle>(vm.state.value).players)
    }
}
