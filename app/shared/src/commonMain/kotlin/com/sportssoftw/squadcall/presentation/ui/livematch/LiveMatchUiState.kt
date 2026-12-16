package com.sportssoftw.squadcall.presentation.ui.livematch

import com.sportssoftw.squadcall.model.MatchDetails
import com.sportssoftw.squadcall.model.MatchEvent
import com.sportssoftw.squadcall.model.MatchScore

enum class LiveMatchTab { PITCH, SQUAD, EVENTS }

/**
 * One [Idle] state covers every phase of the match (pre-kickoff, live, half-time, full-time) --
 * the screen branches on `details.match.status` to decide which layout to render, the same way
 * `ClubDetailsUiState.Idle` covers every tab. [events] / [score] are empty/zero before kickoff
 * (nothing to show yet) and kept live afterwards, both by the REST responses of the actions below and
 * by the WebSocket subscription (see LiveMatchViewModel).
 */
sealed class LiveMatchUiState {
    data object Loading : LiveMatchUiState()
    data class Error(val message: String) : LiveMatchUiState()

    data class Idle(
        val details: MatchDetails,
        val events: List<MatchEvent> = emptyList(),
        val score: MatchScore,
        val selectedTab: LiveMatchTab = LiveMatchTab.PITCH,
        // The Events tab's filter (TECHNICAL_DECISIONS §99): kept here so it survives switching tabs and rotating.
        val eventFilter: EventFilter = EventFilter(),
        // In-flight kickoff / half-time / full-time / substitution calls -- disables the triggering
        // control so a slow connection can't be double-tapped.
        val isSubmitting: Boolean = false,
        val error: String? = null,
        // The server's refusal of the last goal or card edit, in words: the edit sheet shows it under the minute (not a popup).
        val editRefusal: String? = null,
        // A goal or card edit that failed for another reason (the game changed, no connection): its own popup, "Couldn't save".
        val editFailure: String? = null,
        // The live socket is down and being reopened: what's shown may be behind.
        val reconnecting: Boolean = false
    ) : LiveMatchUiState()
}
