package com.sportssoftw.squadcall.coach.presentation.ui.home

import com.sportssoftw.squadcall.model.SpaceAgeGroups
import com.sportssoftw.squadcall.presentation.ui.components.PasswordConfirmError

/** A club a space's age groups play for: its name and the first crest found for it (the age group wizard's pick list). */
data class SpaceClub(val name: String, val logoUrl: String?)

/** The signed-in coach, for Home's welcome and side menu. */
data class HomeUser(val firstName: String, val fullName: String, val email: String)

sealed class CoachHomeUiState {
    data object Loading : CoachHomeUiState()
    data object Failed : CoachHomeUiState()

    /**
     * The coach's age groups in [sections], and their own space ([ownSpace], null until they create their
     * first age groups) for its screen. [user] is null when it couldn't be read.
     */
    data class Loaded(
        val sections: HomeSections,
        val ownSpace: SpaceAgeGroups?,
        val user: HomeUser?
    ) : CoachHomeUiState() {
        /** No space of their own and no age groups anywhere: the welcome. */
        val isNewcomer: Boolean get() = ownSpace == null && sections.own.isEmpty() && sections.shared.isEmpty()

        /** Their space exists and has no age groups: "Ainda sem escalões". */
        val ownerWithoutAgeGroups: Boolean get() = ownSpace != null && sections.own.isEmpty() && sections.shared.isEmpty()

        val showsFab: Boolean get() = !isNewcomer
    }
}

/**
 * What Home shows after a reload from [current]: [loaded] when the spaces were read. When they weren't, a reload
 * that keeps the content ([keepContent]: a pull-to-refresh, or after a change under another screen) leaves what
 * was on screen; a first load or Retry, or one with nothing to keep, shows the error.
 */
fun homeStateAfterReload(current: CoachHomeUiState, loaded: CoachHomeUiState.Loaded?, keepContent: Boolean): CoachHomeUiState =
    loaded ?: if (keepContent && current is CoachHomeUiState.Loaded) current else CoachHomeUiState.Failed

/**
 * The password step for leaving [ageGroupId], an age group shared with the coach: their password, while it's
 * being done, and why it failed.
 */
data class LeaveAgeGroupDialog(
    val ageGroupId: String,
    val password: String = "",
    val isLeaving: Boolean = false,
    val error: PasswordConfirmError? = null
) {
    val canLeave: Boolean get() = password.isNotEmpty() && !isLeaving
}

sealed class CoachHomeNavigationEvent {
    data object NavigateToLogin : CoachHomeNavigationEvent()
}
