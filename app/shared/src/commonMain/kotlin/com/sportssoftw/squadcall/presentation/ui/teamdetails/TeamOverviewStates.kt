package com.sportssoftw.squadcall.presentation.ui.teamdetails

import com.sportssoftw.squadcall.model.FullStatsData
import com.sportssoftw.squadcall.model.Section
import com.sportssoftw.squadcall.model.SectionIssue
import com.sportssoftw.squadcall.model.StatsFilter
import com.sportssoftw.squadcall.model.TeamSeasonRecord

/**
 * What the team overview's season record (TECHNICAL_DECISIONS §94) becomes on the screen: the same states the separate
 * reads gave. [fullStats] is the team leaders' ranking data; without it (not read, or the plan lacks it) the ranking is
 * left out. With [refreshing] (a pull-to-refresh), a record that failed keeps what's shown, with its last ranking data
 * when the new one is missing.
 */
internal fun teamRecordState(
    record: Section<TeamSeasonRecord>,
    fullStats: FullStatsData?,
    previous: TeamRecordUiState,
    refreshing: Boolean
): TeamRecordUiState {
    val earlier = previous as? TeamRecordUiState.Loaded
    return when {
        record.value != null -> TeamRecordUiState.Loaded(
            record.value!!, earlier?.filter ?: StatsFilter.ALL,
            fullStats = fullStats ?: if (refreshing) earlier?.fullStats else null
        )
        record.issue == SectionIssue.NOT_IN_PLAN -> TeamRecordUiState.NotInPlan
        refreshing && earlier != null -> earlier
        else -> TeamRecordUiState.Error
    }
}
