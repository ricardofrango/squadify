package com.sportssoftw.squadcall.presentation.ui.opponentplayer

import com.sportssoftw.squadcall.domain.repository.OpponentPlayerRepository
import com.sportssoftw.squadcall.model.OpponentPlayerFilterOptions
import com.sportssoftw.squadcall.model.LinkOpponentPlayerRequest
import com.sportssoftw.squadcall.model.OpponentPlayer
import com.sportssoftw.squadcall.model.OpponentPlayerDetails
import com.sportssoftw.squadcall.model.OpponentPlayerInput
import com.sportssoftw.squadcall.model.OpponentPlayerPosition
import com.sportssoftw.squadcall.model.OpponentPlayerSummary
import com.sportssoftw.squadcall.presentation.ui.matchreport.PlayerForm
import com.sportssoftw.squadcall.presentation.ui.matchreport.SheetError
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

class OpponentPlayerDetailsViewModelTest {

    private class FakePlayers : OpponentPlayerRepository {
        override suspend fun filterOptions(clubId: String): OpponentPlayerFilterOptions = error("unused")
        var result: Result<OpponentPlayerDetails> = Result.failure(IllegalStateException("not set"))
        val requested = mutableListOf<String>()
        var updateFails = false
        var deleteFails = false
        val updated = mutableListOf<OpponentPlayerInput>()
        val deleted = mutableListOf<String>()

        override suspend fun details(playerId: String): OpponentPlayerDetails {
            requested += playerId
            return result.getOrThrow()
        }

        override suspend fun update(playerId: String, input: OpponentPlayerInput): OpponentPlayer {
            if (updateFails) throw IllegalStateException("offline")
            updated += input
            return OpponentPlayer(id = playerId, opponentId = "o1", shirtNumber = input.shirtNumber, name = input.name, birthYear = input.birthYear, position = input.position, notes = input.notes)
        }

        override suspend fun page(
            clubId: String, opponentId: String?, position: com.sportssoftw.squadcall.model.OpponentPlayerPosition?,
            birthYear: Int?, ratingAbove: Int?, query: String?, offset: Int, limit: Int
        ): com.sportssoftw.squadcall.model.OpponentPlayerPage = error("unused")
        override suspend fun delete(playerId: String) {
            if (deleteFails) throw IllegalStateException("offline")
            deleted += playerId
        }

        override suspend fun suggestions(opponentId: String, matchId: String?, query: String?): List<OpponentPlayerSummary> = error("unused")
        override suspend fun linkToMatch(matchId: String, request: LinkOpponentPlayerRequest): OpponentPlayerSummary = error("unused")
        override suspend fun unlinkFromMatch(matchId: String, playerId: String): Unit = error("unused")
    }

    private val players = FakePlayers()

    private fun details(canEdit: Boolean = false, canDelete: Boolean = false) = OpponentPlayerDetails(
        summary = OpponentPlayerSummary(
            player = OpponentPlayer(id = "p1", opponentId = "o1", shirtNumber = 10, name = "Ricardo", position = OpponentPlayerPosition.WINGER),
            opponentName = "AD Fontelas",
            gamesSeen = 1
        ),
        appearances = emptyList(),
        canEdit = canEdit,
        canDelete = canDelete
    )

    @BeforeTest fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }
    @AfterTest fun tearDown() = Dispatchers.resetMain()

    /** A view-model with the player loaded. */
    private fun loaded(canEdit: Boolean = true, canDelete: Boolean = true): OpponentPlayerDetailsViewModel {
        players.result = Result.success(details(canEdit, canDelete))
        return OpponentPlayerDetailsViewModel(players).also { it.load("p1") }
    }

    @Test
    fun `a loaded player is shown`() {
        players.result = Result.success(details())
        val vm = OpponentPlayerDetailsViewModel(players)

        vm.load("p1")

        assertEquals(listOf("p1"), players.requested)
        assertEquals(details(), assertIs<OpponentPlayerDetailsUiState.Idle>(vm.state.value).details)
    }

    @Test
    fun `a failed load is an error, and retry loads again`() {
        val vm = OpponentPlayerDetailsViewModel(players)

        vm.load("p1")
        assertIs<OpponentPlayerDetailsUiState.Error>(vm.state.value)

        players.result = Result.success(details())
        vm.retry("p1")

        assertIs<OpponentPlayerDetailsUiState.Idle>(vm.state.value)
        assertEquals(listOf("p1", "p1"), players.requested)
    }

    @Test
    fun `a player already shown is not loaded again`() {
        val vm = loaded(canEdit = false)

        vm.load("p1")

        assertEquals(listOf("p1"), players.requested)
    }

    @Test
    fun `edit opens pre-filled only when the server allows it`() {
        val denied = loaded(canEdit = false)
        denied.openEdit()
        assertNull(denied.actions.value.edit)

        val allowed = loaded(canEdit = true)
        allowed.openEdit()
        val sheet = assertNotNull(allowed.actions.value.edit)
        assertEquals("Ricardo", sheet.form.name)
        assertEquals("10", sheet.form.shirtNumber)
    }

    @Test
    fun `an invalid edit is refused and not sent`() {
        val vm = loaded()
        vm.openEdit()
        vm.onFormChanged { it.copy(birthYear = "12") }

        vm.saveEdit()

        assertEquals(SheetError.INVALID_YEAR, assertNotNull(vm.actions.value.edit).error)
        assertTrue(players.updated.isEmpty())
    }

    @Test
    fun `a saved edit shows the new values and closes the sheet`() {
        val vm = loaded()
        vm.openEdit()
        vm.onFormChanged { PlayerForm(shirtNumber = "7", name = "Simão", birthYear = "2013", position = OpponentPlayerPosition.DEFENDER) }

        vm.saveEdit()

        assertNull(vm.actions.value.edit)
        val shown = assertIs<OpponentPlayerDetailsUiState.Idle>(vm.state.value).details.summary.player
        assertEquals("Simão", shown.name)
        assertEquals(7, shown.shirtNumber)
        assertEquals(OpponentPlayerPosition.DEFENDER, shown.position)
    }

    @Test
    fun `a failed edit keeps the sheet open with an error`() {
        players.updateFails = true
        val vm = loaded()
        vm.openEdit()

        vm.saveEdit()

        val sheet = assertNotNull(vm.actions.value.edit)
        assertEquals(SheetError.FAILED, sheet.error)
        assertFalse(sheet.saving)
    }

    @Test
    fun `delete asks first, and only the server's right opens it`() {
        loaded(canDelete = false).also { it.openDelete() }.also { assertFalse(it.actions.value.confirmDelete) }

        val vm = loaded(canDelete = true)
        vm.openDelete()
        assertTrue(vm.actions.value.confirmDelete)
        assertTrue(players.deleted.isEmpty())

        vm.closeDelete()
        assertFalse(vm.actions.value.confirmDelete)
        assertTrue(players.deleted.isEmpty())
    }

    @Test
    fun `a confirmed delete removes the player and marks the screen to leave`() {
        val vm = loaded()
        vm.openDelete()

        vm.confirmDelete()

        assertEquals(listOf("p1"), players.deleted)
        assertTrue(vm.actions.value.deleted)
        assertFalse(vm.actions.value.confirmDelete)
    }

    @Test
    fun `a failed delete stays on the screen and says so`() {
        players.deleteFails = true
        val vm = loaded()
        vm.openDelete()

        vm.confirmDelete()

        assertFalse(vm.actions.value.deleted)
        assertTrue(vm.actions.value.deleteFailed)
        assertTrue(vm.actions.value.confirmDelete)
    }
}
