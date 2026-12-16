package com.sportssoftw.squadcall.presentation.ui.matchdetails

import com.sportssoftw.squadcall.model.MatchDetails

sealed class MatchDetailsUiState {
    data object Loading : MatchDetailsUiState()

    data class Error(val message: String) : MatchDetailsUiState()

    data class Idle(
        val details: MatchDetails,
        // A match edit or delete is in flight: the edit sheet's save shows it.
        val isUpdatingMatch: Boolean = false,
        // An optimistic write was rolled back -- shown as a transient message, not a full error state.
        val transientError: String? = null,
        // The server's refusal of the last goal or card edit, in words: the edit sheet shows it under the minute (not a popup).
        val editRefusal: String? = null
    ) : MatchDetailsUiState()
}

/** Ordering of a list of players (the game screen's call-up, the match record, rating players). Local screen state, not persisted. */
enum class CallUpSort { NAME, POSITION }

sealed class MatchDetailsNavEvent {
    /** The user tapped the bottom bar's start/enter button -- open the live match screen, keeping
     * this screen on the back stack so returning from it still shows the match details. */
    data class EnterLiveMatch(val matchId: String) : MatchDetailsNavEvent()

    /** Arrived here (or reloaded) to find the match is already LIVE/HALF_TIME -- this screen isn't
     * where a live match should be viewed, so hand off to the live match screen immediately,
     * replacing this entry on the back stack rather than stacking under it (see AppNavigation.kt). */
    data class RedirectToLiveMatch(val matchId: String) : MatchDetailsNavEvent()

    /** The match was just deleted -- nothing left to show here, so the screen navigates back. */
    data object MatchDeleted : MatchDetailsNavEvent()
}
