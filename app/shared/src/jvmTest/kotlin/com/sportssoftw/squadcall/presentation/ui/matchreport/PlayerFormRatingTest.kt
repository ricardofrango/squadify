package com.sportssoftw.squadcall.presentation.ui.matchreport

import com.sportssoftw.squadcall.model.OpponentPlayer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class PlayerFormRatingTest {

    @Test
    fun `a typed rating is saved with its decimal place`() {
        val result = assertIs<PlayerFormResult.Valid>(PlayerForm(name = "Rui", rating = "6,5").toInput(2026))
        assertEquals(6.5, result.input.rating)
    }

    @Test
    fun `a rating alone is a player with a field`() {
        val result = assertIs<PlayerFormResult.Valid>(PlayerForm(rating = "8").toInput(2026))
        assertEquals(8.0, result.input.rating)
    }

    @Test
    fun `a rating outside 0 to 10 is refused`() {
        val result = assertIs<PlayerFormResult.Invalid>(PlayerForm(name = "Rui", rating = "11").toInput(2026))
        assertEquals(SheetError.INVALID_RATING, result.error)
    }

    @Test
    fun `an empty rating is no rating`() {
        val result = assertIs<PlayerFormResult.Valid>(PlayerForm(name = "Rui").toInput(2026))
        assertEquals(null, result.input.rating)
    }

    @Test
    fun `editing shows the saved rating with one decimal place`() {
        val form = PlayerForm.from(OpponentPlayer(id = "p", opponentId = "o", name = "Rui", rating = 7.0))
        assertEquals("7.0", form.rating)
    }
}
