package com.sportssoftw.squadcall.presentation.ui.callup

import com.sportssoftw.squadcall.model.FullStatsData
import com.sportssoftw.squadcall.model.MatchDetails
import com.sportssoftw.squadcall.model.PlayerPosition
import com.sportssoftw.squadcall.presentation.ui.livematch.storedSlots
import kotlinx.datetime.LocalDate

sealed class CallUpUiState {
    data object Loading : CallUpUiState()

    data class Error(val message: String) : CallUpUiState()

    data class Ready(
        val details: MatchDetails,
        // The age group's Full stats, for the rankings; null when they can't be had (a plan without
        // Full stats, a failed read): the call-up still works, without rankings.
        val stats: FullStatsData?,
        val period: CallUpPeriod,
        val customFrom: LocalDate?,
        val customTo: LocalDate?,
        // The position filter; null = every player. It only hides rows: a hidden ticked player stays called up.
        val position: PlayerPosition?,
        val order: CallUpOrder,
        // The call-up on screen: a draft until it's closed. Starts as the saved one.
        val selectedIds: Set<String>,
        val isSaving: Boolean,
        // A failed save, shown over the footer; the draft stays to try again.
        val error: String?,
        // Starters about to leave with the call-up: the confirmation is open while set.
        val confirmLeaving: Set<String>?,
        val today: LocalDate
    ) : CallUpUiState() {
        /** The call-up as the server has it. */
        val savedIds: Set<String> get() = details.callUps.map { it.player.id }.toSet()

        /** Everyone who can be called up: the saved call-up and the rest of the pool. */
        val candidates get() = (details.callUps.map { it.player } + details.poolPlayers).distinctBy { it.id }

        /** The saved starting team: the called-up players with a place on the pitch. */
        val starterIds: Set<String> get() = details.storedSlots().values.toSet()

        /** The server decides: no ratings for this person, or no Full stats on the plan, means no ranking column. */
        val showRankings: Boolean get() = stats?.canSeeRatings == true

        /** The days the rankings cover; `null` ends are open (the whole season). */
        val range: Pair<LocalDate?, LocalDate?> get() = period.range(today, customFrom, customTo)

        val rows: List<CallUpTableRow>
            get() {
                val rankings = if (showRankings) stats!!.finalRankings(range.first, range.second) else emptyMap()
                return callUpRows(candidates, rankings, starterIds, position, order)
            }

        /** Everyone ticked, the ones the position filter hides too. */
        val count: Int get() = selectedIds.size

        /**
         * A call-up is closed once it has at least the game's team size, so it can only be closed from
         * there. Saving closes it: no draft is kept on the server yet (one is needed before parents see call-ups).
         */
        val canClose: Boolean get() = selectedIds.size >= details.match.teamSize && !isSaving

        /** The call-up on screen differs from the saved one: leaving asks before throwing it away. */
        val hasChanges: Boolean get() = selectedIds != savedIds
    }
}
