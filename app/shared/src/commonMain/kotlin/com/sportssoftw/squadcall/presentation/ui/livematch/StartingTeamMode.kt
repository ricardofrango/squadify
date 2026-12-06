package com.sportssoftw.squadcall.presentation.ui.livematch

/**
 * The starting team screen's two modes before kickoff: placing the players ([EDITING]), or the team
 * read-only with the half length and kick-off ([SAVED]).
 */
enum class StartingTeamMode { EDITING, SAVED }

/**
 * Saved only when every position is filled ([complete]) and the coach hasn't tapped Edit
 * ([editRequested]). A complete team that loses a player (taken out of the call-up, or emptied on
 * another phone) goes back to editing on its own.
 */
fun startingTeamMode(complete: Boolean, editRequested: Boolean): StartingTeamMode =
    if (complete && !editRequested) StartingTeamMode.SAVED else StartingTeamMode.EDITING
