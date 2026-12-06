package com.sportssoftw.squadcall.presentation.ui.matchdetails

import com.sportssoftw.squadcall.model.CallUpStatus
import com.sportssoftw.squadcall.model.MatchCallUp
import com.sportssoftw.squadcall.model.MatchCallUpWithPlayer
import com.sportssoftw.squadcall.model.Player
import com.sportssoftw.squadcall.model.PlayerPosition
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

// Before kickoff the game screen lists the closed call-up read-only: its players only, goalkeeper to
// striker. The rest of the pool is picked on the call-up screen, never here (spec 2026-12-04).
class MatchDetailsBodyTest {

    private fun player(id: String, name: String, position: PlayerPosition?) =
        Player(id, "c1", name, "Silva", LocalDate(2012, 1, 1), active = true, position = position)

    private fun calledUp(player: Player) =
        MatchCallUpWithPlayer(MatchCallUp(id = "cu-${player.id}", matchId = "m1", playerId = player.id, status = CallUpStatus.CALLED_UP), player)

    @Test
    fun aClosedCallUpShowsOnlyItsPlayers() {
        val striker = player("s", "Bruno", PlayerPosition.STRIKER)
        val keeper = player("g", "Rui", PlayerPosition.GOALKEEPER)
        val defender = player("d", "Gil", PlayerPosition.DEFENDER)
        val inPool = player("p", "Ana", PlayerPosition.GOALKEEPER)
        val details = previewFinishedDetails(canSeeRecord = true).copy(
            callUps = listOf(striker, keeper, defender).map(::calledUp),
            poolPlayers = listOf(inPool)
        )

        assertEquals(listOf("g", "d", "s"), calledUpForDisplay(details).map { it.id })
    }
}
