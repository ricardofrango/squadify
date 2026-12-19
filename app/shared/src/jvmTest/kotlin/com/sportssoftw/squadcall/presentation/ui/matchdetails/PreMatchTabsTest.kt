package com.sportssoftw.squadcall.presentation.ui.matchdetails

import kotlin.test.Test
import kotlin.test.assertEquals

class PreMatchTabsTest {

    @Test
    fun phoneShowsDetailsAndCallUpThenOpponentForTheReportsReaders() {
        assertEquals(
            listOf(PreMatchTab.DETAILS, PreMatchTab.CALL_UP, PreMatchTab.WATCH),
            preMatchTabs(wide = false, canSeePlayersToWatch = true)
        )
    }

    @Test
    fun phoneHidesTheOpponentTabForWhoeverCannotSeeThePlayers() {
        assertEquals(
            listOf(PreMatchTab.DETAILS, PreMatchTab.CALL_UP),
            preMatchTabs(wide = false, canSeePlayersToWatch = false)
        )
    }

    @Test
    fun wideKeepsDetailsOnTheLeftSoTheRightHasCallUpAndOpponent() {
        assertEquals(
            listOf(PreMatchTab.CALL_UP, PreMatchTab.WATCH),
            preMatchTabs(wide = true, canSeePlayersToWatch = true)
        )
    }

    @Test
    fun wideWithoutTheOpponentLeavesOnlyTheCallUp() {
        assertEquals(listOf(PreMatchTab.CALL_UP), preMatchTabs(wide = true, canSeePlayersToWatch = false))
    }
}
