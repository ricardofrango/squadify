package com.sportssoftw.squadcall.presentation.ui.referencedplayers

import com.sportssoftw.squadcall.domain.repository.OpponentPlayerRepository
import com.sportssoftw.squadcall.model.LinkOpponentPlayerRequest
import com.sportssoftw.squadcall.model.Opponent
import com.sportssoftw.squadcall.model.OpponentChoice
import com.sportssoftw.squadcall.model.OpponentPlayer
import com.sportssoftw.squadcall.model.OpponentPlayerDetails
import com.sportssoftw.squadcall.model.OpponentPlayerFilterOptions
import com.sportssoftw.squadcall.model.OpponentPlayerInput
import com.sportssoftw.squadcall.model.OpponentPlayerPage
import com.sportssoftw.squadcall.model.OpponentPlayerPosition
import com.sportssoftw.squadcall.model.OpponentPlayerSummary
import com.sportssoftw.squadcall.model.Paging
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

class ReferencedPlayersViewModelTest {

    /** Every player of the club, paged and filtered the way the server does; records each call. */
    private class FakePlayers(val all: List<OpponentPlayerSummary>) : OpponentPlayerRepository {
        var failNext = false
        val calls = mutableListOf<Call>()

        data class Call(val opponentId: String?, val position: OpponentPlayerPosition?, val birthYear: Int?, val ratingAbove: Int?, val query: String?, val offset: Int, val limit: Int)

        override suspend fun page(
            clubId: String,
            opponentId: String?,
            position: OpponentPlayerPosition?,
            birthYear: Int?,
            ratingAbove: Int?,
            query: String?,
            offset: Int,
            limit: Int
        ): OpponentPlayerPage {
            calls += Call(opponentId, position, birthYear, ratingAbove, query, offset, limit)
            if (failNext) {
                failNext = false
                throw IllegalStateException("offline")
            }
            val matching = all.filter { p ->
                (opponentId == null || p.player.opponentId == opponentId) &&
                    (position == null || p.player.position == position) &&
                    (birthYear == null || p.player.birthYear == birthYear) &&
                    (ratingAbove == null || (p.player.rating ?: -1.0) > ratingAbove)
            }
            return OpponentPlayerPage(matching.drop(offset).take(limit), total = matching.size)
        }

        // The chip choices cover every player of the club, not only the pages loaded so far.
        override suspend fun filterOptions(clubId: String): OpponentPlayerFilterOptions = OpponentPlayerFilterOptions(
            opponents = all.map { OpponentChoice(it.player.opponentId, it.opponentName) }.distinct().sortedBy { it.name },
            positions = all.mapNotNull { it.player.position }.distinct().sortedBy { it.ordinal },
            birthYears = all.mapNotNull { it.player.birthYear }.distinct().sortedDescending(),
            ratingAbove = all.mapNotNull { it.player.rating }.maxOrNull()?.let { high -> (0..9).filter { it < high } }.orEmpty()
        )

        override suspend fun suggestions(opponentId: String, matchId: String?, query: String?): List<OpponentPlayerSummary> = error("unused")
        override suspend fun linkToMatch(matchId: String, request: LinkOpponentPlayerRequest): OpponentPlayerSummary = error("unused")
        override suspend fun unlinkFromMatch(matchId: String, playerId: String): Unit = error("unused")
        override suspend fun details(playerId: String): OpponentPlayerDetails = error("unused")
        override suspend fun update(playerId: String, input: OpponentPlayerInput): OpponentPlayer = error("unused")
        override suspend fun delete(playerId: String): Unit = error("unused")
    }

    private val fontelas = Opponent("o1", "c1", "AD Fontelas", "AD Fontelas")
    private val bucelenses = Opponent("o2", "c1", "Bucelenses", "CB")

    private fun player(id: String, opponent: Opponent, position: OpponentPlayerPosition? = null, birthYear: Int? = null, rating: Double? = null) = OpponentPlayerSummary(
        player = OpponentPlayer(id = id, opponentId = opponent.id, shirtNumber = id.drop(1).toIntOrNull(), name = "P$id", birthYear = birthYear, position = position, rating = rating),
        opponentName = opponent.name,
        gamesSeen = 1
    )

    private fun many(count: Int) = (1..count).map { player("p$it", if (it % 2 == 0) fontelas else bucelenses) }

    @BeforeTest fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(players: FakePlayers) = ReferencedPlayersViewModel(players)

    @Test
    fun `the choices come from the whole club, not only the page loaded`() {
        // The first page is all Bucelenses; the only Fontelas player and the 2014 year are further down.
        val players = FakePlayers(
            (1..Paging.PAGE_SIZE).map { player("p$it", bucelenses, position = OpponentPlayerPosition.DEFENDER, birthYear = 2016) } +
                player("p-late", fontelas, position = OpponentPlayerPosition.STRIKER, birthYear = 2014)
        )
        val vm = viewModel(players)

        vm.load("c1")

        val options = vm.options.value
        assertEquals(listOf("AD Fontelas", "Bucelenses"), options.opponents.map { it.name })
        assertEquals(listOf(OpponentPlayerPosition.DEFENDER, OpponentPlayerPosition.STRIKER), options.positions)
        assertEquals(listOf(2016, 2014), options.birthYears)
    }

    @Test
    fun `the rating choices are the whole numbers below the highest rating, and a choice keeps the players above it`() {
        val players = FakePlayers(
            listOf(
                player("p1", fontelas, rating = 6.5),
                player("p2", fontelas, rating = 4.0),
                player("p3", bucelenses, rating = null)
            )
        )
        val vm = viewModel(players)
        vm.load("c1")

        assertEquals(listOf(0, 1, 2, 3, 4, 5, 6), vm.options.value.ratingAbove)

        vm.setRatingAbove(5)

        val idle = assertIs<ReferencedPlayersUiState.Idle>(vm.state.value)
        assertEquals(listOf("p1"), idle.players.map { it.player.id })
        assertEquals(5, players.calls.last().ratingAbove)
        assertEquals(5, vm.filters.value.ratingAbove)
    }

    @Test
    fun `the first page is listed with the total and whether more follow`() {
        val players = FakePlayers(many(Paging.PAGE_SIZE + 5))
        val vm = viewModel(players)

        vm.load("c1")

        val idle = assertIs<ReferencedPlayersUiState.Idle>(vm.state.value)
        assertEquals(Paging.PAGE_SIZE, idle.players.size)
        assertEquals(Paging.PAGE_SIZE + 5, idle.total)
        assertTrue(idle.hasMore)
    }

    @Test
    fun `the next page is appended once, without repeats, and hasMore clears at the end`() {
        val players = FakePlayers(many(Paging.PAGE_SIZE + 5))
        val vm = viewModel(players)
        vm.load("c1")

        vm.loadMore()

        val idle = assertIs<ReferencedPlayersUiState.Idle>(vm.state.value)
        assertEquals(Paging.PAGE_SIZE + 5, idle.players.size)
        assertEquals(idle.players.size, idle.players.map { it.player.id }.distinct().size)
        assertFalse(idle.hasMore)
        assertFalse(idle.loadingMore)
    }

    @Test
    fun `choosing a position reloads from the first page with that position`() {
        val players = FakePlayers(
            listOf(
                player("p1", bucelenses, OpponentPlayerPosition.STRIKER),
                player("p2", fontelas, OpponentPlayerPosition.GOALKEEPER),
                player("p3", fontelas, OpponentPlayerPosition.STRIKER)
            )
        )
        val vm = viewModel(players)
        vm.load("c1")

        vm.setPosition(OpponentPlayerPosition.STRIKER)

        val idle = assertIs<ReferencedPlayersUiState.Idle>(vm.state.value)
        assertEquals(listOf("p1", "p3"), idle.players.map { it.player.id })
        assertEquals(2, idle.total)
        assertEquals(OpponentPlayerPosition.STRIKER, players.calls.last().position)
        assertEquals(0, players.calls.last().offset)
    }

    @Test
    fun `choosing an opponent and a birth year narrows the list`() {
        val players = FakePlayers(
            listOf(
                player("p1", bucelenses, birthYear = 2016),
                player("p2", fontelas, birthYear = 2016),
                player("p3", fontelas, birthYear = 2017)
            )
        )
        val vm = viewModel(players)
        vm.load("c1")

        vm.setOpponent(OpponentChoice(fontelas.id, fontelas.name))
        vm.setBirthYear(2016)

        val idle = assertIs<ReferencedPlayersUiState.Idle>(vm.state.value)
        assertEquals(listOf("p2"), idle.players.map { it.player.id })
        assertEquals(fontelas.id, players.calls.last().opponentId)
        assertEquals(2016, players.calls.last().birthYear)
        assertTrue(vm.filters.value.active)
    }

    @Test
    fun `clearing the filters keeps the search text and drops the chips`() {
        val players = FakePlayers(listOf(player("p1", bucelenses, OpponentPlayerPosition.STRIKER), player("p2", fontelas)))
        val vm = viewModel(players)
        vm.load("c1")
        vm.onQueryChange("  p1 ")
        vm.setPosition(OpponentPlayerPosition.STRIKER)

        vm.clearFilters()

        assertEquals("  p1 ", vm.filters.value.query)
        assertNull(vm.filters.value.position)
        assertFalse(vm.filters.value.active)
        // The search goes to the server trimmed.
        assertEquals("p1", players.calls.first { it.query?.isNotEmpty() == true }.query)
    }

    @Test
    fun `a failed first load shows an error, and retry loads the list`() {
        val players = FakePlayers(many(3))
        players.failNext = true
        val vm = viewModel(players)

        vm.load("c1")
        assertIs<ReferencedPlayersUiState.Error>(vm.state.value)

        vm.retry()
        assertEquals(3, assertIs<ReferencedPlayersUiState.Idle>(vm.state.value).players.size)
    }

    @Test
    fun `a failed search keeps the list already on screen`() {
        val players = FakePlayers(many(3))
        val vm = viewModel(players)
        vm.load("c1")
        players.failNext = true

        vm.setPosition(OpponentPlayerPosition.WINGER)

        assertEquals(3, assertIs<ReferencedPlayersUiState.Idle>(vm.state.value).players.size)
    }

    @Test
    fun `the same club is not loaded again, a forced load is`() {
        val players = FakePlayers(many(2))
        val vm = viewModel(players)

        vm.load("c1")
        vm.load("c1")
        assertEquals(1, players.calls.size)

        vm.load("c1", force = true)
        assertEquals(2, players.calls.size)
    }

    @Test
    fun `an empty club is an empty list, not an error`() {
        val vm = viewModel(FakePlayers(emptyList()))

        vm.load("c1")

        val idle = assertIs<ReferencedPlayersUiState.Idle>(vm.state.value)
        assertTrue(idle.players.isEmpty())
        assertEquals(0, idle.total)
    }
}
