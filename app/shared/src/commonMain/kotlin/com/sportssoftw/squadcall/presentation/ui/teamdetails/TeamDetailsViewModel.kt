package com.sportssoftw.squadcall.presentation.ui.teamdetails

import com.sportssoftw.squadcall.data.cache.ForceRefresh
import com.sportssoftw.squadcall.data.remote.isNotInPlan
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.CancellationException
import com.sportssoftw.squadcall.domain.config.AppFeatures

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sportssoftw.squadcall.domain.usecase.GetFullStatsUseCase
import com.sportssoftw.squadcall.domain.usecase.GetTeamDetailsUseCase
import com.sportssoftw.squadcall.domain.usecase.GetTeamOverviewUseCase
import com.sportssoftw.squadcall.domain.usecase.GetTeamSeasonRecordUseCase
import com.sportssoftw.squadcall.domain.repository.UiPreferencesRepository
import com.sportssoftw.squadcall.model.SquadSort
import com.sportssoftw.squadcall.model.StatsFilter
import com.sportssoftw.squadcall.model.TeamOverview
import com.sportssoftw.squadcall.presentation.errorMessage
import squadcall.app.shared.generated.resources.Res
import squadcall.app.shared.generated.resources.msg_failed_to_load_team
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class TeamDetailsViewModel(
    private val getTeamOverviewUseCase: GetTeamOverviewUseCase,
    private val getTeamDetailsUseCase: GetTeamDetailsUseCase,
    private val getTeamSeasonRecordUseCase: GetTeamSeasonRecordUseCase,
    private val getFullStatsUseCase: GetFullStatsUseCase,
    private val preferences: UiPreferencesRepository,
    private val features: AppFeatures
) : ViewModel() {

    // Always opens on Matches -- the most common reason to open a team. (Design 32f remembered the
    // last-used tab; the developer chose a fixed starting tab instead.) Only the sort is remembered.
    private val _tab = MutableStateFlow(TeamTab.MATCHES)
    val tab: StateFlow<TeamTab> = _tab.asStateFlow()

    private val _squadSort = MutableStateFlow(
        preferences.get(KEY_SORT)?.let { name -> SquadSort.entries.firstOrNull { it.name == name } } ?: SquadSort.APPS
    )
    val squadSort: StateFlow<SquadSort> = _squadSort.asStateFlow()

    fun onTabSelected(tab: TeamTab) {
        _tab.value = tab
    }

    fun onSquadSortSelected(sort: SquadSort) {
        _squadSort.value = sort
        preferences.set(KEY_SORT, sort.name)
    }

    private val _state = MutableStateFlow<TeamDetailsUiState>(TeamDetailsUiState.Loading)
    val state: StateFlow<TeamDetailsUiState> = _state.asStateFlow()

    // Pull-to-refresh: the screen stays while it reloads; a failure is a one-off message.
    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()
    private val _refreshFailed = MutableSharedFlow<Unit>()
    val refreshFailed: SharedFlow<Unit> = _refreshFailed.asSharedFlow()

    private val _record = MutableStateFlow<TeamRecordUiState>(TeamRecordUiState.Loading)
    val record: StateFlow<TeamRecordUiState> = _record.asStateFlow()

    /**
     * Opens the screen: one read of the details, the season record and Full stats (TECHNICAL_DECISIONS §94), instead
     * of three. A record the plan doesn't have shows its box, as before.
     */
    fun load(teamId: String, forceReload: Boolean = false) {
        if (!forceReload && _state.value is TeamDetailsUiState.Idle) return
        // What's loaded stays (the stats filter with it) until the fresh answer replaces it.
        if (_record.value !is TeamRecordUiState.Loaded) _record.value = TeamRecordUiState.Loading

        viewModelScope.launch {
            _state.update { TeamDetailsUiState.Loading }
            // The last overview the app kept shows at once (TECHNICAL_DECISIONS §95); the fresh read replaces it below.
            val stored = try {
                getTeamOverviewUseCase.stored(teamId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            if (stored != null) show(stored, refreshing = false)
            try {
                show(getTeamOverviewUseCase(teamId), refreshing = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Per AI_GUIDELINES "No Raw Exception Messages in UI" -- never surface e.message.
                val message = errorMessage(e, Res.string.msg_failed_to_load_team)
                // The stored copy stays on screen when the fresh read fails.
                if (stored == null) _state.update { TeamDetailsUiState.Error(message) }
            }
        }
    }

    /** Puts what the overview brought on the screen. [refreshing]: a pull-to-refresh, where a part that failed keeps what it showed. */
    private fun show(overview: TeamOverview, refreshing: Boolean) {
        val details = overview.details
        // Without club members (the coach app), a staff chip opens no member's page.
        _state.update { if (refreshing && it !is TeamDetailsUiState.Idle) it else TeamDetailsUiState.Idle(if (features.clubMembers) details else details.copy(canViewMembers = false)) }
        _record.update { teamRecordState(overview.seasonRecord, overview.fullStats.value, it, refreshing) }
    }

    /**
     * Pull-to-refresh: everything again with the screen left as it is (no full-screen spinner, no card
     * spinner). A failure keeps what's shown and says so once.
     */
    fun refresh(teamId: String) {
        if (_state.value !is TeamDetailsUiState.Idle || _isRefreshing.value) return
        viewModelScope.launch(ForceRefresh) {
            _isRefreshing.value = true
            try {
                show(getTeamOverviewUseCase(teamId), refreshing = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _refreshFailed.emit(Unit)
            } finally {
                _isRefreshing.value = false
            }
        }
    }

    /**
     * The match lists again, quietly (no spinner), on return to the app: they have no live socket, so a
     * game that started or finished meanwhile shows. A failure keeps what's shown.
     */
    fun refreshMatches(teamId: String) {
        if (_state.value !is TeamDetailsUiState.Idle) return
        viewModelScope.launch {
            val fresh = runCatching { getTeamDetailsUseCase(teamId) }.getOrNull() ?: return@launch
            _state.update { state ->
                (state as? TeamDetailsUiState.Idle)?.copy(
                    details = state.details.copy(
                        notPlayedMatches = fresh.notPlayedMatches,
                        upcomingMatches = fresh.upcomingMatches,
                        upcomingMatchScores = fresh.upcomingMatchScores,
                        recentResults = fresh.recentResults,
                        opponents = fresh.opponents
                    )
                ) ?: state
            }
        }
    }

    fun loadRecord(teamId: String) {
        val filter = (_record.value as? TeamRecordUiState.Loaded)?.filter ?: StatsFilter.ALL
        viewModelScope.launch {
            _record.update { TeamRecordUiState.Loading }
            try {
                _record.update { TeamRecordUiState.Loaded(getTeamSeasonRecordUseCase(teamId), filter) }
            } catch (e: Exception) {
                _record.update { if (e.isNotInPlan) TeamRecordUiState.NotInPlan else TeamRecordUiState.Error }
                return@launch
            }
            // Team leaders' ranking counts trainings too, so it comes from the Full stats data. The
            // rest of the card shows meanwhile; if it fails, the ranking is left out.
            val fullStats = runCatching { getFullStatsUseCase.team(teamId) }.getOrNull() ?: return@launch
            _record.update { (it as? TeamRecordUiState.Loaded)?.copy(fullStats = fullStats) ?: it }
        }
    }

    fun onFilterSelected(filter: StatsFilter) = _record.update {
        (it as? TeamRecordUiState.Loaded)?.copy(filter = filter) ?: it
    }

    private companion object {
        const val KEY_SORT = "team_details_squad_sort"
    }
}
