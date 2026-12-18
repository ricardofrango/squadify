package com.sportssoftw.squadcall.presentation.ui.referencedplayers

import com.sportssoftw.squadcall.model.OpponentPlayer
import com.sportssoftw.squadcall.model.OpponentPlayerAppearance
import com.sportssoftw.squadcall.model.OpponentPlayerSummary
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ReferencedPlayerGroupingTest {

    private fun summary(id: String, opponentId: String, opponentName: String, lastSeen: String?) = OpponentPlayerSummary(
        player = OpponentPlayer(id = id, opponentId = opponentId),
        opponentName = opponentName,
        gamesSeen = 1,
        lastSeen = lastSeen?.let { OpponentPlayerAppearance(matchId = "m$id", dateTime = Instant.parse(it), teamName = "A") }
    )

    @Test
    fun `clubs are ordered by their most recent sighting, newest first`() {
        val groups = groupReferencedPlayers(
            listOf(
                summary("1", "adf", "AD Fontelas", "2026-12-01T10:00:00Z"),
                summary("2", "sac", "Sacavenense", "2026-12-10T10:00:00Z")
            )
        )
        assertEquals(listOf("sac", "adf"), groups.map { it.opponentId })
    }

    @Test
    fun `players inside a club are newest first, unseen last, and each appears once`() {
        val groups = groupReferencedPlayers(
            listOf(
                summary("1", "adf", "AD Fontelas", "2026-12-01T10:00:00Z"),
                summary("2", "adf", "AD Fontelas", "2026-12-05T10:00:00Z"),
                summary("3", "adf", "AD Fontelas", null)
            )
        )
        assertEquals(listOf("2", "1", "3"), groups.single().players.map { it.player.id })
    }

    @Test
    fun `group keeps the club name, and an empty list gives no groups`() {
        val groups = groupReferencedPlayers(listOf(summary("1", "adf", "AD Fontelas", null)))
        assertEquals("AD Fontelas", groups.single().opponentName)
        assertTrue(groupReferencedPlayers(emptyList()).isEmpty())
    }
}
