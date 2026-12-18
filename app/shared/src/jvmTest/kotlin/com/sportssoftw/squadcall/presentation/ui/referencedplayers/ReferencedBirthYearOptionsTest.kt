package com.sportssoftw.squadcall.presentation.ui.referencedplayers

import com.sportssoftw.squadcall.model.OpponentPlayer
import com.sportssoftw.squadcall.model.OpponentPlayerSummary
import kotlin.test.Test
import kotlin.test.assertEquals

class ReferencedBirthYearOptionsTest {

    private fun player(id: String, birthYear: Int?) = OpponentPlayerSummary(
        player = OpponentPlayer(id = id, opponentId = "adf", birthYear = birthYear),
        opponentName = "AD Fontelas",
        gamesSeen = 1
    )

    @Test
    fun `options are the birth years in the list, newest first, each once`() {
        val years = birthYearOptions(listOf(player("1", 2016), player("2", 2014), player("3", 2016), player("4", null)))
        assertEquals(listOf(2016, 2014), years)
    }

    @Test
    fun `when every player has the same year, that is the only option`() {
        assertEquals(listOf(2016), birthYearOptions(listOf(player("1", 2016), player("2", 2016))))
    }

    @Test
    fun `no players gives no options`() {
        assertEquals(emptyList(), birthYearOptions(emptyList()))
    }

    @Test
    fun `the year filter shows only when there are years to pick, or one is already picked`() {
        assertEquals(false, showsBirthYearFilter(years = emptyList(), selected = null))
        assertEquals(true, showsBirthYearFilter(years = listOf(2016), selected = null))
        // A picked year must stay clearable, even when the list is empty.
        assertEquals(true, showsBirthYearFilter(years = emptyList(), selected = 2016))
    }
}
