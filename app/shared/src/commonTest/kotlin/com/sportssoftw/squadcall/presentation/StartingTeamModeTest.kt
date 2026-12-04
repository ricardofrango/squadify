package com.sportssoftw.squadcall.presentation

import com.sportssoftw.squadcall.presentation.ui.livematch.StartingTeamMode
import com.sportssoftw.squadcall.presentation.ui.livematch.startingTeamMode
import kotlin.test.Test
import kotlin.test.assertEquals

/** Which mode the starting team screen shows: saved only for a complete team nobody asked to edit. */
class StartingTeamModeTest {
    @Test
    fun aCompleteTeamOpensSaved() = assertEquals(StartingTeamMode.SAVED, startingTeamMode(complete = true, editRequested = false))

    @Test
    fun editingStaysEditingWhenComplete() = assertEquals(StartingTeamMode.EDITING, startingTeamMode(complete = true, editRequested = true))

    // A player taken out of the call-up empties their position: the screen goes back to editing.
    @Test
    fun aTeamThatLosesAPlayerGoesBackToEditing() = assertEquals(StartingTeamMode.EDITING, startingTeamMode(complete = false, editRequested = false))
}
