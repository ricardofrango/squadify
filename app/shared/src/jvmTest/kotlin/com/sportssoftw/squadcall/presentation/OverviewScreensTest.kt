package com.sportssoftw.squadcall.presentation

import com.sportssoftw.squadcall.model.AgeGroupHome
import com.sportssoftw.squadcall.model.AgeGroupSeasonRecord
import com.sportssoftw.squadcall.model.Section
import com.sportssoftw.squadcall.model.SectionIssue
import com.sportssoftw.squadcall.model.TrainingPlans
import com.sportssoftw.squadcall.model.TrainingSessions
import com.sportssoftw.squadcall.presentation.ui.agegroupdetails.AgeGroupOpenItemsUiState
import com.sportssoftw.squadcall.presentation.ui.agegroupdetails.AgeGroupPlansUiState
import com.sportssoftw.squadcall.presentation.ui.agegroupdetails.AgeGroupRecordUiState
import com.sportssoftw.squadcall.presentation.ui.agegroupdetails.AgeGroupSessionsUiState
import com.sportssoftw.squadcall.presentation.ui.agegroupdetails.openItemsState
import com.sportssoftw.squadcall.presentation.ui.agegroupdetails.plansState
import com.sportssoftw.squadcall.presentation.ui.agegroupdetails.recordState
import com.sportssoftw.squadcall.presentation.ui.agegroupdetails.sessionsState
import com.sportssoftw.squadcall.presentation.ui.teamdetails.TeamRecordUiState
import com.sportssoftw.squadcall.presentation.ui.teamdetails.teamRecordState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

// What each part of an overview (TECHNICAL_DECISIONS §94) becomes on the screen: the states the separate reads gave.
class OverviewScreensTest {
    private val none = Section<AgeGroupSeasonRecord>(issue = SectionIssue.NOT_IN_PLAN)

    @Test
    fun aRecordTheFreePlanDoesNotHaveShowsThePlansBoxAndAFailedOneAnError() {
        assertEquals(AgeGroupRecordUiState.NotInPlan, recordState(none, AgeGroupRecordUiState.Loading, refreshing = false))
        assertEquals(AgeGroupRecordUiState.Error, recordState(Section(issue = SectionIssue.FAILED), AgeGroupRecordUiState.Loading, refreshing = false))
    }

    @Test
    fun aRefreshThatFailsKeepsTheRecordItShowed() {
        val shown = AgeGroupRecordUiState.Loaded(AgeGroupSeasonRecord("ag1", emptyList(), emptyList(), false))
        assertSame(shown, recordState(Section(issue = SectionIssue.FAILED), shown, refreshing = true))
        // The plan's answer is not a failure: it wins even on a refresh.
        assertEquals(AgeGroupRecordUiState.NotInPlan, recordState(none, shown, refreshing = true))
    }

    @Test
    fun plansHideForARoleOrAPlanWithoutThemAndErrorOnlyOnAFailedRead() {
        assertEquals(AgeGroupPlansUiState.Hidden, plansState(Section<TrainingPlans>(issue = SectionIssue.HIDDEN)))
        assertEquals(AgeGroupPlansUiState.Hidden, plansState(Section<TrainingPlans>(issue = SectionIssue.NOT_IN_PLAN)))
        assertEquals(AgeGroupPlansUiState.Error, plansState(Section<TrainingPlans>(issue = SectionIssue.FAILED)))
    }

    @Test
    fun sessionsShowThePlansBoxOrKeepWhatWasShownWhenTheReadFails() {
        assertEquals(AgeGroupSessionsUiState.NotInPlan, sessionsState(Section<TrainingSessions>(issue = SectionIssue.NOT_IN_PLAN), AgeGroupSessionsUiState.Loading))
        assertEquals(AgeGroupSessionsUiState.Error, sessionsState(Section<TrainingSessions>(issue = SectionIssue.FAILED), AgeGroupSessionsUiState.Loading))
    }

    @Test
    fun homeKeepsItsItemsWhenALaterReadFailsButErrorsBeforeTheFirstLoad() {
        val loaded = AgeGroupOpenItemsUiState.Loaded(emptyList())
        assertSame(loaded, openItemsState(Section<AgeGroupHome>(issue = SectionIssue.FAILED), loaded))
        assertEquals(AgeGroupOpenItemsUiState.Error, openItemsState(Section<AgeGroupHome>(issue = SectionIssue.FAILED), AgeGroupOpenItemsUiState.Loading))
    }

    @Test
    fun theTeamRecordFollowsTheSameRules() {
        assertEquals(TeamRecordUiState.NotInPlan, teamRecordState(Section(issue = SectionIssue.NOT_IN_PLAN), null, TeamRecordUiState.Loading, refreshing = false))
        assertEquals(TeamRecordUiState.Error, teamRecordState(Section(issue = SectionIssue.FAILED), null, TeamRecordUiState.Loading, refreshing = false))
    }
}
