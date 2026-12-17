package com.sportssoftw.squadcall.presentation.ui.matchreport

import com.sportssoftw.squadcall.model.OpponentPlayer
import com.sportssoftw.squadcall.model.OpponentPlayerPosition
import com.sportssoftw.squadcall.model.OpponentPlayerSummary
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class OpponentPlayerSheetStateTest {

    private val year = 2026

    private fun player(id: String, shirt: Int? = null, name: String? = null) =
        OpponentPlayer(id = id, opponentId = "opp-1", shirtNumber = shirt, name = name)

    private fun summary(id: String, shirt: Int? = null, name: String? = null) =
        OpponentPlayerSummary(player = player(id, shirt, name), opponentName = "AD Fontelas", gamesSeen = 1)

    private fun validOf(form: PlayerForm) = assertIs<PlayerFormResult.Valid>(form.toInput(year)).input

    private fun errorOf(form: PlayerForm) = assertIs<PlayerFormResult.Invalid>(form.toInput(year)).error

    // ---- Form validation ----

    @Test
    fun `an empty form is refused`() {
        assertEquals(SheetError.NO_FIELDS, errorOf(PlayerForm()))
    }

    @Test
    fun `blank text in every field counts as empty`() {
        assertEquals(SheetError.NO_FIELDS, errorOf(PlayerForm(shirtNumber = "  ", birthYear = " ", name = "\t", notes = " ")))
    }

    @Test
    fun `one filled field is enough`() {
        val input = validOf(PlayerForm(name = "  Tiago  "))
        assertEquals("Tiago", input.name)
        assertNull(input.shirtNumber)
    }

    @Test
    fun `shirt numbers run from 1 to 99`() {
        assertEquals(1, validOf(PlayerForm(shirtNumber = "1")).shirtNumber)
        assertEquals(99, validOf(PlayerForm(shirtNumber = "99")).shirtNumber)
        assertEquals(SheetError.INVALID_NUMBER, errorOf(PlayerForm(shirtNumber = "0")))
        assertEquals(SheetError.INVALID_NUMBER, errorOf(PlayerForm(shirtNumber = "100")))
        assertEquals(SheetError.INVALID_NUMBER, errorOf(PlayerForm(shirtNumber = "dez")))
    }

    @Test
    fun `birth years run from 1900 to this year`() {
        assertEquals(1900, validOf(PlayerForm(birthYear = "1900")).birthYear)
        assertEquals(2026, validOf(PlayerForm(birthYear = "2026")).birthYear)
        assertEquals(SheetError.INVALID_YEAR, errorOf(PlayerForm(birthYear = "1899")))
        assertEquals(SheetError.INVALID_YEAR, errorOf(PlayerForm(birthYear = "2027")))
        assertEquals(SheetError.INVALID_YEAR, errorOf(PlayerForm(birthYear = "dois mil")))
    }

    @Test
    fun `a blank name and notes become null, and the position is kept`() {
        val input = validOf(PlayerForm(shirtNumber = "10", name = "  ", notes = "", position = OpponentPlayerPosition.MIDFIELD))
        assertNull(input.name)
        assertNull(input.notes)
        assertEquals(OpponentPlayerPosition.MIDFIELD, input.position)
    }

    @Test
    fun `a form made from a player gives the same fields back`() {
        val saved = OpponentPlayer(
            id = "p-1", opponentId = "opp-1", shirtNumber = 7, name = "Rui", birthYear = 2014,
            position = OpponentPlayerPosition.WINGER, notes = "Rápido"
        )
        val input = validOf(PlayerForm.from(saved))
        assertEquals(7, input.shirtNumber)
        assertEquals("Rui", input.name)
        assertEquals(2014, input.birthYear)
        assertEquals(OpponentPlayerPosition.WINGER, input.position)
        assertEquals("Rápido", input.notes)
    }

    // ---- The report's list ----

    @Test
    fun `a linked player joins the list in shirt-number order, without shirt numbers last`() {
        val list = listOf(summary("a", shirt = 9), summary("b", shirt = null))
        val result = list.withLinked(summary("c", shirt = 4))
        assertEquals(listOf("c", "a", "b"), result.map { it.player.id })
    }

    @Test
    fun `linking a player already on the list replaces it, not duplicates it`() {
        val list = listOf(summary("a", shirt = 9))
        val result = list.withLinked(summary("a", shirt = 9, name = "Novo"))
        assertEquals(1, result.size)
        assertEquals("Novo", result.single().player.name)
    }

    @Test
    fun `an edited player changes on the list and keeps its games seen`() {
        val list = listOf(summary("a", shirt = 9).copy(gamesSeen = 3))
        val result = list.replaced(player("a", shirt = 10, name = "Miguel"))
        assertEquals(10, result.single().player.shirtNumber)
        assertEquals("Miguel", result.single().player.name)
        assertEquals(3, result.single().gamesSeen)
    }

    @Test
    fun `taking a player off this game leaves the others`() {
        val list = listOf(summary("a", shirt = 1), summary("b", shirt = 2))
        assertEquals(listOf("b"), list.withoutPlayer("a").map { it.player.id })
    }
}
