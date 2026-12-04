package com.sportssoftw.squadcall.presentation

import com.sportssoftw.squadcall.model.MatchDetails
import com.sportssoftw.squadcall.model.MatchStatus
import com.sportssoftw.squadcall.presentation.ui.matchdetails.PreKickoffButton
import com.sportssoftw.squadcall.presentation.ui.matchdetails.PreKickoffSection
import com.sportssoftw.squadcall.presentation.ui.matchdetails.PreKickoffView
import com.sportssoftw.squadcall.presentation.ui.matchdetails.callUpClosed
import com.sportssoftw.squadcall.presentation.ui.matchdetails.preKickoffView
import com.sportssoftw.squadcall.presentation.ui.matchdetails.previewFinishedDetails
import com.sportssoftw.squadcall.presentation.ui.matchdetails.startingTeamComplete
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PreKickoffViewTest {
    private fun view(status: MatchStatus, callUp: Boolean, live: Boolean, closed: Boolean, team: Boolean) =
        preKickoffView(status, callUp, live, closed, team)

    private fun expected(section: PreKickoffSection, editable: Boolean, button: PreKickoffButton) =
        PreKickoffView(section, editable, button)

    @Test
    fun canCallUpWithNoCallUp() = assertEquals(
        expected(PreKickoffSection.NO_CALL_UP_YET, false, PreKickoffButton.CALL_UP),
        view(MatchStatus.SCHEDULED, true, true, false, false),
    )

    @Test
    fun canStartOnlyWithNoCallUp() = assertEquals(
        expected(PreKickoffSection.CALL_UP_NOT_MADE, false, PreKickoffButton.NONE),
        view(MatchStatus.SCHEDULED, false, true, false, false),
    )

    @Test
    fun viewOnlyWithNoCallUpSeesNothing() = assertEquals(
        expected(PreKickoffSection.NONE, false, PreKickoffButton.NONE),
        view(MatchStatus.SCHEDULED, false, false, false, false),
    )

    @Test
    fun viewOnlySeesAClosedCallUp() = assertEquals(
        expected(PreKickoffSection.PLAYERS, false, PreKickoffButton.NONE),
        view(MatchStatus.SCHEDULED, false, false, true, false),
    )

    @Test
    fun bothRightsClosedNoTeam() = assertEquals(
        expected(PreKickoffSection.PLAYERS, true, PreKickoffButton.SET_TEAM),
        view(MatchStatus.SCHEDULED, true, true, true, false),
    )

    @Test
    fun bothRightsTeamSaved() = assertEquals(
        expected(PreKickoffSection.PLAYERS, true, PreKickoffButton.VIEW_TEAM),
        view(MatchStatus.SCHEDULED, true, true, true, true),
    )

    @Test
    fun canCallUpOnlyClosed() = assertEquals(
        expected(PreKickoffSection.PLAYERS, true, PreKickoffButton.NONE),
        view(MatchStatus.SCHEDULED, true, false, true, true),
    )

    @Test
    fun liveGame() = assertEquals(
        expected(PreKickoffSection.PLAYERS, false, PreKickoffButton.ENTER_LIVE_MATCH),
        view(MatchStatus.LIVE, true, true, true, true),
    )

    @Test
    fun cancelledViewOnlyClosed() = assertEquals(
        expected(PreKickoffSection.PLAYERS, false, PreKickoffButton.NONE),
        view(MatchStatus.CANCELLED, false, false, true, false),
    )

    private val base = previewFinishedDetails(canSeeRecord = true)

    /** [base] as a 7-a-side game with [callUpCount] call-ups, [slots] of them placed (slot per call-up, in order). */
    private fun details(teamSize: Int, callUpCount: Int, slots: List<Int?> = emptyList()): MatchDetails {
        val template = base.callUps.first()
        val callUps = (0 until callUpCount).map { i ->
            template.copy(
                callUp = template.callUp.copy(playerId = "p$i", pitchSlot = slots.getOrNull(i)),
                player = template.player.copy(id = "p$i"),
            )
        }
        return base.copy(match = base.match.copy(teamSize = teamSize, status = MatchStatus.SCHEDULED), callUps = callUps)
    }

    @Test
    fun aCallUpUnderTheMinimumIsNotClosed() {
        assertFalse(details(7, 6).callUpClosed())
        assertTrue(details(7, 7).callUpClosed())
    }

    @Test
    fun aFullTeamIsComplete() {
        assertTrue(details(7, 9, (0..6).toList()).startingTeamComplete())
        assertFalse(details(7, 9, listOf(0, 1, 2, 3, 5, 6)).startingTeamComplete())
    }

    @Test
    fun slotsPastTheTeamSizeDontCount() {
        assertFalse(details(5, 6, listOf(0, 1, 2, 3, 5, 6)).startingTeamComplete())
    }
}
