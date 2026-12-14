package com.sportssoftw.squadcall.presentation.ui.agegroupdetails

import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import com.sportssoftw.squadcall.data.cache.ForceRefresh
import com.sportssoftw.squadcall.data.remote.isNotInPlan
import kotlinx.coroutines.CancellationException
import com.sportssoftw.squadcall.domain.config.AppFeatures

import com.sportssoftw.squadcall.domain.repository.UiPreferencesRepository
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sportssoftw.squadcall.domain.usecase.GetAgeGroupDetailsUseCase
import com.sportssoftw.squadcall.domain.usecase.GetAgeGroupOverviewUseCase
import com.sportssoftw.squadcall.model.AgeGroupOverview
import com.sportssoftw.squadcall.domain.usecase.GetAgeGroupHomeUseCase
import com.sportssoftw.squadcall.domain.usecase.GetAgeGroupSeasonRecordUseCase
import com.sportssoftw.squadcall.domain.usecase.GetTrainingPlansUseCase
import com.sportssoftw.squadcall.domain.usecase.GetTrainingSessionsUseCase
import com.sportssoftw.squadcall.domain.usecase.RemovePlayerFromAgeGroupUseCase
import com.sportssoftw.squadcall.domain.usecase.RemoveStaffFromAgeGroupUseCase
import com.sportssoftw.squadcall.domain.usecase.GetFullStatsUseCase
import com.sportssoftw.squadcall.domain.usecase.LeaveAgeGroupUseCase
import com.sportssoftw.squadcall.presentation.ui.components.PasswordConfirmError
import com.sportssoftw.squadcall.presentation.ui.components.isSignedOutForWrongPasswords
import com.sportssoftw.squadcall.presentation.ui.components.isWrongCurrentPassword
import com.sportssoftw.squadcall.model.FullStatsData
import com.sportssoftw.squadcall.data.remote.ApiException
import io.ktor.http.HttpStatusCode
import com.sportssoftw.squadcall.model.StatsFilter
import com.sportssoftw.squadcall.presentation.errorMessage
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import squadcall.app.shared.generated.resources.Res
import squadcall.app.shared.generated.resources.msg_failed_to_load_age_group
import squadcall.app.shared.generated.resources.msg_remove_player_failed
import squadcall.app.shared.generated.resources.msg_remove_staff_failed

class AgeGroupDetailsViewModel(
    private val getAgeGroupOverviewUseCase: GetAgeGroupOverviewUseCase,
    private val getAgeGroupDetailsUseCase: GetAgeGroupDetailsUseCase,
    private val getAgeGroupHomeUseCase: GetAgeGroupHomeUseCase,
    private val getAgeGroupSeasonRecordUseCase: GetAgeGroupSeasonRecordUseCase,
    private val getTrainingPlansUseCase: GetTrainingPlansUseCase,
    private val getTrainingSessionsUseCase: GetTrainingSessionsUseCase,
    private val getFullStatsUseCase: GetFullStatsUseCase,
    private val removePlayerFromAgeGroupUseCase: RemovePlayerFromAgeGroupUseCase,
    private val removeStaffFromAgeGroupUseCase: RemoveStaffFromAgeGroupUseCase,
    private val leaveAgeGroupUseCase: LeaveAgeGroupUseCase,
    private val preferences: UiPreferencesRepository,
    private val features: AppFeatures
) : ViewModel() {

    // Without training (AppFeatures): no Training tab and no training calls. The coach app has it, and its
    // server refuses it below Pro (the tab's plan box).
    val showsTraining: Boolean = features.training

    // One-off results of removing a player, for the snackbar.
    private val _playerRemoval = MutableSharedFlow<PlayerRemovalResult>()
    val playerRemoval: SharedFlow<PlayerRemovalResult> = _playerRemoval.asSharedFlow()

    // One-off results of taking someone off the staff (the coach app's owner), for the snackbar.
    private val _staffRemoval = MutableSharedFlow<StaffRemovalResult>()
    val staffRemoval: SharedFlow<StaffRemovalResult> = _staffRemoval.asSharedFlow()

    // Leaving this age group (the coach app's staff): the password step while it's open, then once it's done.
    private val _leaveDialog = MutableStateFlow<LeaveAgeGroupConfirmation?>(null)
    val leaveDialog: StateFlow<LeaveAgeGroupConfirmation?> = _leaveDialog.asStateFlow()
    // A channel, so a leave that finishes while the screen isn't collecting (rotating) is still delivered.
    private val _left = Channel<Unit>(Channel.BUFFERED)
    val left: Flow<Unit> = _left.receiveAsFlow()

    // The Stats tab's leaders card, from the Full stats data (games and trainings); null until loaded or on failure.
    private val _fullStats = MutableStateFlow<FullStatsData?>(null)
    val fullStats: StateFlow<FullStatsData?> = _fullStats.asStateFlow()

    private val _state = MutableStateFlow<AgeGroupDetailsUiState>(AgeGroupDetailsUiState.Loading)
    val state: StateFlow<AgeGroupDetailsUiState> = _state.asStateFlow()

    private val _plans = MutableStateFlow<AgeGroupPlansUiState>(AgeGroupPlansUiState.Loading)
    val plans: StateFlow<AgeGroupPlansUiState> = _plans.asStateFlow()

    private val _sessions = MutableStateFlow<AgeGroupSessionsUiState>(AgeGroupSessionsUiState.Loading)
    val sessions: StateFlow<AgeGroupSessionsUiState> = _sessions.asStateFlow()

    // Pull-to-refresh: the screen stays while it reloads; a failure is a one-off message.
    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()
    private val _refreshFailed = MutableSharedFlow<Unit>()
    val refreshFailed: SharedFlow<Unit> = _refreshFailed.asSharedFlow()

    private val _record = MutableStateFlow<AgeGroupRecordUiState>(AgeGroupRecordUiState.Loading)
    val record: StateFlow<AgeGroupRecordUiState> = _record.asStateFlow()

    // The Home tab's open items (call-ups, results, reports, ratings; on the clubs server also no coach).
    private val _openItems = MutableStateFlow<AgeGroupOpenItemsUiState>(AgeGroupOpenItemsUiState.Loading)
    val openItems: StateFlow<AgeGroupOpenItemsUiState> = _openItems.asStateFlow()

    // Always opens on Home: the teams and what's still open there.
    private val _tab = MutableStateFlow(AgeGroupTab.HOME)
    val tab: StateFlow<AgeGroupTab> = _tab.asStateFlow()

    // The Matches tab's team filter (null = all teams). Not remembered (33f).
    private val _matchesTeamId = MutableStateFlow<String?>(null)
    val matchesTeamId: StateFlow<String?> = _matchesTeamId.asStateFlow()

    // The Training tab's sessions as a list or a calendar: the last choice, remembered on the device.
    private val _sessionsCalendar = MutableStateFlow(preferences.get(KEY_SESSIONS_VIEW) == SESSIONS_CALENDAR)
    val sessionsCalendar: StateFlow<Boolean> = _sessionsCalendar.asStateFlow()

    /**
     * Opens the screen: one read of everything on it (TECHNICAL_DECISIONS §94), instead of six at once. The parts
     * the plan or the role doesn't give come back missing and show what each did before (a plan's box, no cards).
     */
    fun load(ageGroupId: String, forceReload: Boolean = false) {
        if (!forceReload && _state.value is AgeGroupDetailsUiState.Idle) return
        // What's loaded stays (the stats filter with it) until the fresh answer replaces it.
        if (_record.value !is AgeGroupRecordUiState.Loaded) _record.value = AgeGroupRecordUiState.Loading
        if (_openItems.value !is AgeGroupOpenItemsUiState.Loaded) _openItems.value = AgeGroupOpenItemsUiState.Loading
        if (features.training) {
            if (_plans.value !is AgeGroupPlansUiState.Loaded) _plans.value = AgeGroupPlansUiState.Loading
            if (_sessions.value !is AgeGroupSessionsUiState.Loaded) _sessions.value = AgeGroupSessionsUiState.Loading
        }
        viewModelScope.launch {
            _state.update { AgeGroupDetailsUiState.Loading }
            // The last overview the app kept shows at once (TECHNICAL_DECISIONS §95); the fresh read replaces it below.
            val stored = try {
                getAgeGroupOverviewUseCase.stored(ageGroupId, features.training)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            if (stored != null) show(stored, refreshing = false)
            try {
                show(getAgeGroupOverviewUseCase(ageGroupId, features.training), refreshing = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = errorMessage(e, Res.string.msg_failed_to_load_age_group)
                // The stored copy stays on screen when the fresh read fails.
                if (stored == null) _state.update { AgeGroupDetailsUiState.Error(message) }
            }
        }
    }

    /** Puts what the overview brought on the screen. [refreshing]: a pull-to-refresh, where a part that failed keeps what it showed. */
    private fun show(overview: AgeGroupOverview, refreshing: Boolean) {
        _state.update { if (refreshing && it !is AgeGroupDetailsUiState.Idle) it else overview.details.idleFor(features) }
        _record.update { recordState(overview.seasonRecord, it, refreshing) }
        // Failed or missing: the leaders card is left out (or keeps its last).
        overview.fullStats.value?.let { _fullStats.value = it }
        if (!refreshing && overview.fullStats.value == null) _fullStats.value = null
        _openItems.update { openItemsState(overview.home, it) }
        if (features.training) {
            overview.trainingPlans?.let { section -> _plans.value = plansState(section) }
            overview.trainingSessions?.let { section -> _sessions.update { sessionsState(section, it) } }
        }
    }

    /**
     * Pull-to-refresh: everything again with the screen left as it is (no full-screen spinner, no card
     * spinners). A failure keeps what's shown and says so once.
     */
    fun refresh(ageGroupId: String) {
        if (_state.value !is AgeGroupDetailsUiState.Idle || _isRefreshing.value) return
        viewModelScope.launch(ForceRefresh) {
            _isRefreshing.value = true
            try {
                show(getAgeGroupOverviewUseCase(ageGroupId, features.training), refreshing = true)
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
    fun refreshMatches(ageGroupId: String) {
        if (_state.value !is AgeGroupDetailsUiState.Idle) return
        viewModelScope.launch {
            val fresh = runCatching { getAgeGroupDetailsUseCase(ageGroupId) }.getOrNull() ?: return@launch
            _state.update { state ->
                (state as? AgeGroupDetailsUiState.Idle)?.copy(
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

    /**
     * The Home tab's open items. Quietly (no spinner) once loaded: on return to the screen, after closing
     * a call-up or a report, what's done drops off; a failure then keeps what's shown.
     */
    fun loadOpenItems(ageGroupId: String) {
        viewModelScope.launch {
            val loaded = _openItems.value is AgeGroupOpenItemsUiState.Loaded
            if (!loaded) _openItems.value = AgeGroupOpenItemsUiState.Loading
            try {
                _openItems.value = AgeGroupOpenItemsUiState.Loaded(getAgeGroupHomeUseCase(ageGroupId).alerts)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Checked again now: the overview's stored copy may have filled it while this read was failing.
                if (!loaded && _openItems.value !is AgeGroupOpenItemsUiState.Loaded) _openItems.value = AgeGroupOpenItemsUiState.Error
            }
        }
    }

    fun loadRecord(ageGroupId: String) {
        val filter = (_record.value as? AgeGroupRecordUiState.Loaded)?.filter ?: StatsFilter.ALL
        viewModelScope.launch {
            _record.update { AgeGroupRecordUiState.Loading }
            try {
                _record.update { AgeGroupRecordUiState.Loaded(getAgeGroupSeasonRecordUseCase(ageGroupId), filter) }
            } catch (e: Exception) {
                _record.update { if (e.isNotInPlan) AgeGroupRecordUiState.NotInPlan else AgeGroupRecordUiState.Error }
            }
        }
    }

    /**
     * The Training tab's plans; a 403 means the viewer doesn't see plans (or, on the coach server, the
     * space's plan has no training), so the cards are left out.
     */
    fun loadPlans(ageGroupId: String, context: CoroutineContext = EmptyCoroutineContext) {
        viewModelScope.launch(context) {
            if (_plans.value !is AgeGroupPlansUiState.Loaded) _plans.update { AgeGroupPlansUiState.Loading }
            _plans.update {
                try {
                    AgeGroupPlansUiState.Loaded(getTrainingPlansUseCase(ageGroupId))
                } catch (e: ApiException) {
                    if (e.statusCode == HttpStatusCode.Forbidden.value) AgeGroupPlansUiState.Hidden else AgeGroupPlansUiState.Error
                } catch (e: Exception) {
                    AgeGroupPlansUiState.Error
                }
            }
        }
    }

    fun loadSessions(ageGroupId: String, context: CoroutineContext = EmptyCoroutineContext) {
        viewModelScope.launch(context) {
            if (_sessions.value !is AgeGroupSessionsUiState.Loaded) _sessions.update { AgeGroupSessionsUiState.Loading }
            _sessions.update {
                try {
                    AgeGroupSessionsUiState.Loaded(getTrainingSessionsUseCase(ageGroupId))
                } catch (e: Exception) {
                    if (e.isNotInPlan) AgeGroupSessionsUiState.NotInPlan
                    else (it as? AgeGroupSessionsUiState.Loaded) ?: AgeGroupSessionsUiState.Error
                }
            }
        }
    }

    /**
     * Takes [playerId] out of this age group's pool (they stay in the club). The list drops them at
     * once; the season record and the leaders reload, since they're built from the pool.
     */
    fun removePlayer(ageGroupId: String, playerId: String) {
        val details = (_state.value as? AgeGroupDetailsUiState.Idle)?.details ?: return
        val player = details.players.firstOrNull { it.id == playerId } ?: return
        viewModelScope.launch {
            try {
                removePlayerFromAgeGroupUseCase(ageGroupId, playerId)
                _state.update { s -> (s as? AgeGroupDetailsUiState.Idle)?.let { it.copy(details = it.details.copy(players = it.details.players.filter { p -> p.id != playerId })) } ?: s }
                loadRecord(ageGroupId)
                _fullStats.value = runCatching { getFullStatsUseCase.ageGroup(ageGroupId) }.getOrNull()
                _playerRemoval.emit(PlayerRemovalResult.Removed("${player.firstName} ${player.lastName}", details.ageGroup.name))
            } catch (e: Exception) {
                _playerRemoval.emit(PlayerRemovalResult.Failed(errorMessage(e, Res.string.msg_remove_player_failed)))
            }
        }
    }

    /**
     * Takes [userId] off this age group's staff (the coach app's owner). The list drops them at once; off
     * their last age group, the server takes them out of the space too.
     */
    fun removeStaff(ageGroupId: String, userId: String) {
        val details = (_state.value as? AgeGroupDetailsUiState.Idle)?.details ?: return
        val member = details.staff.firstOrNull { it.userId == userId } ?: return
        viewModelScope.launch {
            try {
                removeStaffFromAgeGroupUseCase(ageGroupId, userId)
                _state.update { s -> (s as? AgeGroupDetailsUiState.Idle)?.let { it.copy(details = it.details.copy(staff = it.details.staff.filter { m -> m.userId != userId })) } ?: s }
                _staffRemoval.emit(StaffRemovalResult.Removed("${member.firstName} ${member.lastName}", details.ageGroup.name))
            } catch (e: Exception) {
                _staffRemoval.emit(StaffRemovalResult.Failed(errorMessage(e, Res.string.msg_remove_staff_failed)))
            }
        }
    }

    fun onLeaveOpened() {
        _leaveDialog.value = LeaveAgeGroupConfirmation()
    }

    fun onLeaveDismissed() {
        if (_leaveDialog.value?.isLeaving != true) _leaveDialog.value = null
    }

    fun onLeavePasswordChanged(password: String) = _leaveDialog.update { it?.copy(password = password, error = null) }

    /**
     * Leaves [ageGroupId] with the password typed in the open dialog; the coach server decides whether they may. Done,
     * the dialog closes and [left] says so; otherwise the dialog stays open and says why.
     */
    fun leaveAgeGroup(ageGroupId: String) {
        val dialog = _leaveDialog.value ?: return
        if (!dialog.canConfirm) return
        viewModelScope.launch {
            _leaveDialog.update { it?.copy(isLeaving = true, error = null) }
            try {
                leaveAgeGroupUseCase(ageGroupId, dialog.password)
                _leaveDialog.value = null
                _left.send(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val error = if (e.isWrongCurrentPassword() || e.isSignedOutForWrongPasswords()) PasswordConfirmError.WRONG_PASSWORD else PasswordConfirmError.FAILED
                _leaveDialog.update { it?.copy(isLeaving = false, error = error) }
            }
        }
    }

    fun onTabSelected(tab: AgeGroupTab) {
        _tab.value = tab
    }

    fun onFilterSelected(filter: StatsFilter) = _record.update {
        (it as? AgeGroupRecordUiState.Loaded)?.copy(filter = filter) ?: it
    }

    fun onMatchesTeamSelected(teamId: String?) {
        _matchesTeamId.value = teamId
    }

    fun onSessionsCalendar(calendar: Boolean) {
        _sessionsCalendar.value = calendar
        preferences.set(KEY_SESSIONS_VIEW, if (calendar) SESSIONS_CALENDAR else SESSIONS_LIST)
    }

    private companion object {
        const val KEY_SESSIONS_VIEW = "age_group_sessions_view"
        const val SESSIONS_CALENDAR = "calendar"
        const val SESSIONS_LIST = "list"
    }
}
