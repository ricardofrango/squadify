package com.sportssoftw.squadcall.presentation.ui.creatematch

import com.sportssoftw.squadcall.model.MatchType
import com.sportssoftw.squadcall.model.SportType
import com.sportssoftw.squadcall.model.defaultHalfLengthMinutes
import com.sportssoftw.squadcall.model.MatchVenue
import com.sportssoftw.squadcall.model.Opponent
import com.sportssoftw.squadcall.model.Team
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

sealed class CreateMatchUiState {
    data object Loading : CreateMatchUiState()

    data class Error(val message: String) : CreateMatchUiState()

    /**
     * @param teamFixed true when the screen was opened from a team (Team Details) -- [teams] then
     *   holds only that team and the picker is replaced by a locked row. From an age group it holds
     *   all the age group's teams and the user must pick one.
     */
    data class Idle(
        val clubId: String,
        val clubName: String,
        // The concrete age group this screen is scoped to -- resolved whether the screen was opened
        // from an age group directly or from one of its teams (see CreateMatchViewModel.load). Passed
        // to the Opponents screen so a coach of specifically this age group can view/add opponents,
        // not just a club admin/coordinator.
        val ageGroupId: String,
        val ageGroupName: String,
        val seasonName: String,
        val teamFixed: Boolean,
        val teams: List<Team> = emptyList(),
        val selectedTeamId: String? = null,
        val opponents: List<Opponent> = emptyList(),
        val selectedOpponentId: String? = null,
        // No default: every new match has to be typified before it can be scheduled.
        val matchType: MatchType? = null,
        // Set when Schedule is tapped with no type picked -- paints the type rows red until one is.
        val matchTypeError: Boolean = false,
        // 2 halves unless switched to a single period (no half time).
        val halves: Int = 2,
        val sport: SportType = SportType.FOOTBALL,
        // The age group's birth year: its default half length follows from it (see defaultHalfLength).
        val ageGroupBirthYear: Int? = null,
        // The half length picked; null takes the default for the sport, the age group and the game's year.
        val halfLength: Int? = null,
        // The a-side counts the club's sport is played with, and the one picked: the selected team's
        // own (11 for a team without one) until changed -- a 9-a-side team can play a 7-a-side game.
        val teamSizeOptions: List<Int> = emptyList(),
        val teamSize: Int? = null,
        // Home, away or neutral -- no default, it has to be picked; it prefills [location].
        val venue: MatchVenue? = null,
        // Set when Schedule is tapped with no venue picked, like matchTypeError.
        val venueError: Boolean = false,
        // The club's ground (stadium location, else its address), for a home match's location.
        val clubLocation: String? = null,
        val date: LocalDate,
        val time: LocalTime,
        val location: String = "",
        val notes: String = "",
        val isSubmitting: Boolean = false,
        // Localized copy only, never a raw exception message (AI_GUIDELINES.md).
        val error: String? = null
    ) : CreateMatchUiState() {

        val selectedTeam: Team? get() = teams.find { it.id == selectedTeamId }

        val selectedOpponent: Opponent? get() = opponents.find { it.id == selectedOpponentId }

        val canSubmit: Boolean
            get() = selectedTeamId != null && selectedOpponentId != null && matchType != null && venue != null

        // The default half length: futsal 20; football by the age group's birth year in the game's year (30, 40 or 45).
        val defaultHalfLength: Int
            get() = ageGroupBirthYear?.let { defaultHalfLengthMinutes(sport, it, date.year) } ?: 30

        // True while the half length picked differs from the default (the form then offers a reset).
        val halfLengthChanged: Boolean
            get() = halfLength?.let { it != defaultHalfLength } ?: false
    }
}

sealed class CreateMatchNavigationEvent {
    data object NavigateBackWithMatchCreated : CreateMatchNavigationEvent()
}
