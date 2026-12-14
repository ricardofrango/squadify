package com.sportssoftw.squadcall.presentation.ui.agegroupdetails

import com.sportssoftw.squadcall.model.AgeGroupHome
import com.sportssoftw.squadcall.model.AgeGroupSeasonRecord
import com.sportssoftw.squadcall.model.Section
import com.sportssoftw.squadcall.model.SectionIssue
import com.sportssoftw.squadcall.model.StatsFilter
import com.sportssoftw.squadcall.model.TrainingPlans
import com.sportssoftw.squadcall.model.TrainingSessions

// What each part of the age group overview (TECHNICAL_DECISIONS §94) becomes on the screen: the same states the six
// separate reads gave, so a part that's missing for the plan or the role shows what it always did. With [refreshing]
// (a pull-to-refresh), a part that failed keeps what's shown, as the quiet reads did.

internal fun recordState(section: Section<AgeGroupSeasonRecord>, previous: AgeGroupRecordUiState, refreshing: Boolean): AgeGroupRecordUiState = when {
    section.value != null -> AgeGroupRecordUiState.Loaded(section.value!!, (previous as? AgeGroupRecordUiState.Loaded)?.filter ?: StatsFilter.ALL)
    section.issue == SectionIssue.NOT_IN_PLAN -> AgeGroupRecordUiState.NotInPlan
    refreshing && previous is AgeGroupRecordUiState.Loaded -> previous
    else -> AgeGroupRecordUiState.Error
}

internal fun openItemsState(section: Section<AgeGroupHome>, previous: AgeGroupOpenItemsUiState): AgeGroupOpenItemsUiState = when {
    section.value != null -> AgeGroupOpenItemsUiState.Loaded(section.value!!.alerts)
    previous is AgeGroupOpenItemsUiState.Loaded -> previous
    else -> AgeGroupOpenItemsUiState.Error
}

/** Plans the viewer can't read (a role, or a plan without training) leave the cards out ([AgeGroupPlansUiState.Hidden]). */
internal fun plansState(section: Section<TrainingPlans>): AgeGroupPlansUiState = when {
    section.value != null -> AgeGroupPlansUiState.Loaded(section.value!!)
    section.issue == SectionIssue.NOT_IN_PLAN || section.issue == SectionIssue.HIDDEN -> AgeGroupPlansUiState.Hidden
    else -> AgeGroupPlansUiState.Error
}

internal fun sessionsState(section: Section<TrainingSessions>, previous: AgeGroupSessionsUiState): AgeGroupSessionsUiState = when {
    section.value != null -> AgeGroupSessionsUiState.Loaded(section.value!!)
    section.issue == SectionIssue.NOT_IN_PLAN -> AgeGroupSessionsUiState.NotInPlan
    previous is AgeGroupSessionsUiState.Loaded -> previous
    else -> AgeGroupSessionsUiState.Error
}
