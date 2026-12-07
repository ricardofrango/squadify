package com.sportssoftw.squadcall.presentation.ui.agegroupdetails

import com.sportssoftw.squadcall.domain.config.AppFeatures
import com.sportssoftw.squadcall.model.AgeGroupDetails
import com.sportssoftw.squadcall.model.AgeGroupSeasonRecord
import com.sportssoftw.squadcall.model.ClubHomeAlert
import com.sportssoftw.squadcall.model.StatsFilter
import com.sportssoftw.squadcall.model.TrainingPlans
import com.sportssoftw.squadcall.model.TrainingSessions
import com.sportssoftw.squadcall.presentation.ui.components.PasswordConfirmError

sealed class AgeGroupDetailsUiState {
    data object Loading : AgeGroupDetailsUiState()
    data class Idle(
        val details: AgeGroupDetails,
        // The coach app's owner: Invite staff in ⋮, and a remove button on each staff row.
        val invitesStaff: Boolean = false
    ) : AgeGroupDetailsUiState() {
        // The coach app's staff (not the space's owner): "Leave this age group" in ⋮. Only the coach server sets it.
        val canLeave: Boolean get() = details.canLeaveAgeGroup
    }
    data class Error(val message: String) : AgeGroupDetailsUiState()
}

/** The password step for leaving this age group, while it's open. */
data class LeaveAgeGroupConfirmation(
    val password: String = "",
    val isLeaving: Boolean = false,
    val error: PasswordConfirmError? = null
) {
    val canConfirm: Boolean get() = password.isNotEmpty() && !isLeaving
}

/**
 * The details as this app shows them. Without club members (the coach app), staff don't come from Add
 * staff and a staff name opens no member's page, so `canAddStaff` is turned off; whoever the server lets
 * manage staff (the space's owner) invites them with a code and removes them instead.
 */
fun AgeGroupDetails.idleFor(features: AppFeatures): AgeGroupDetailsUiState.Idle =
    if (features.clubMembers) AgeGroupDetailsUiState.Idle(this)
    else AgeGroupDetailsUiState.Idle(copy(canAddStaff = false), invitesStaff = canAddStaff)

/** What taking someone off the staff came to, for the snackbar. */
sealed class StaffRemovalResult {
    data class Removed(val name: String, val ageGroupName: String) : StaffRemovalResult()
    data class Failed(val message: String) : StaffRemovalResult()
}

/** What removing a player from the pool came to, for the snackbar. */
sealed class PlayerRemovalResult {
    data class Removed(val playerName: String, val ageGroupName: String) : PlayerRemovalResult()
    data class Failed(val message: String) : PlayerRemovalResult()
}

/**
 * Age Group Details' tabs (design 33, Training from design 40). It always opens on Home: the teams and
 * what's still open there (it replaced the Teams tab).
 */
enum class AgeGroupTab { HOME, STATS, MATCHES, TRAINING, MEMBERS }

/** The Home tab's open items; loads on its own, so a failure only hides that card. */
sealed class AgeGroupOpenItemsUiState {
    data object Loading : AgeGroupOpenItemsUiState()
    data object Error : AgeGroupOpenItemsUiState()
    data class Loaded(val items: List<ClubHomeAlert>) : AgeGroupOpenItemsUiState()
}

/**
 * The Training tab's plans (design 40a). [Hidden] when the viewer can't read them (players and
 * parents never see plans).
 */
sealed class AgeGroupPlansUiState {
    data object Loading : AgeGroupPlansUiState()
    data object Error : AgeGroupPlansUiState()
    data object Hidden : AgeGroupPlansUiState()
    data class Loaded(val plans: TrainingPlans) : AgeGroupPlansUiState()
}

/** The Training tab's sessions (design 39a), visible to players and parents too. */
sealed class AgeGroupSessionsUiState {
    data object Loading : AgeGroupSessionsUiState()
    data object Error : AgeGroupSessionsUiState()
    // The space's plan has no training (the coach server's answer): the tab shows the plan's box.
    data object NotInPlan : AgeGroupSessionsUiState()
    data class Loaded(val sessions: TrainingSessions) : AgeGroupSessionsUiState()
}

/** Every team's season record + the pool (Stats and Members tabs); loads on its own so errors stay local. */
sealed class AgeGroupRecordUiState {
    data object Loading : AgeGroupRecordUiState()
    data object Error : AgeGroupRecordUiState()
    // Not on the space's plan (the coach app's Free plan).
    data object NotInPlan : AgeGroupRecordUiState()
    data class Loaded(val record: AgeGroupSeasonRecord, val filter: StatsFilter = StatsFilter.ALL) : AgeGroupRecordUiState()
}
