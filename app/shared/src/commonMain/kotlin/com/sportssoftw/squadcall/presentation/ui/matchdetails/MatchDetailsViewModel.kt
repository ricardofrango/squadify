package com.sportssoftw.squadcall.presentation.ui.matchdetails

import com.sportssoftw.squadcall.data.cache.ForceRefresh
import kotlinx.coroutines.CancellationException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sportssoftw.squadcall.domain.usecase.DeleteMatchUseCase
import com.sportssoftw.squadcall.domain.usecase.EditMatchEventUseCase
import com.sportssoftw.squadcall.domain.usecase.MoveSubstitutionUseCase
import com.sportssoftw.squadcall.data.remote.ApiException
import com.sportssoftw.squadcall.model.EditMatchEventRequest
import com.sportssoftw.squadcall.model.MoveSubstitutionRequest
import com.sportssoftw.squadcall.presentation.ui.components.editRefusalMessage
import com.sportssoftw.squadcall.presentation.ui.components.substitutionClashMessage
import com.sportssoftw.squadcall.domain.usecase.ViewMatchDetailsUseCase
import com.sportssoftw.squadcall.domain.usecase.UpdateMatchUseCase
import com.sportssoftw.squadcall.model.MatchStatus
import com.sportssoftw.squadcall.presentation.ui.livematch.EventFilter
import com.sportssoftw.squadcall.model.UpdateMatchRequest
import com.sportssoftw.squadcall.presentation.errorMessage
import squadcall.app.shared.generated.resources.Res
import squadcall.app.shared.generated.resources.edit_saved_not_refreshed_body
import org.jetbrains.compose.resources.getString
import com.sportssoftw.squadcall.model.MatchDetails
import com.sportssoftw.squadcall.presentation.ui.components.editFailureBody
import squadcall.app.shared.generated.resources.msg_failed_to_load_match
import squadcall.app.shared.generated.resources.msg_match_change_failed
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class MatchDetailsViewModel(
    private val getMatchDetailsUseCase: ViewMatchDetailsUseCase,
    private val updateMatchUseCase: UpdateMatchUseCase,
    private val deleteMatchUseCase: DeleteMatchUseCase,
    private val moveSubstitutionUseCase: MoveSubstitutionUseCase,
    private val editMatchEventUseCase: EditMatchEventUseCase
) : ViewModel() {

    private val _state = MutableStateFlow<MatchDetailsUiState>(MatchDetailsUiState.Loading)
    val state: StateFlow<MatchDetailsUiState> = _state.asStateFlow()

    private val _navEvent = MutableSharedFlow<MatchDetailsNavEvent>()
    val navEvent: SharedFlow<MatchDetailsNavEvent> = _navEvent.asSharedFlow()

    private var matchId: String = ""

    // The finished match's Events tab filter (TECHNICAL_DECISIONS §99): apart from the state, which a reload replaces.
    private val _eventFilter = MutableStateFlow(EventFilter())
    val eventFilter: StateFlow<EventFilter> = _eventFilter.asStateFlow()

    fun onEventFilterChange(filter: EventFilter) {
        _eventFilter.value = filter
    }

    // Pull-to-refresh: the screen stays while it reloads; a failure is a one-off message.
    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()
    private val _refreshFailed = MutableSharedFlow<Unit>()
    val refreshFailed: SharedFlow<Unit> = _refreshFailed.asSharedFlow()

    /**
     * Pull-to-refresh: the match again with the screen left as it is. If it has kicked off meanwhile,
     * on to the live game. A failure keeps what's shown.
     */
    fun refresh() {
        if (_state.value !is MatchDetailsUiState.Idle || _isRefreshing.value) return
        viewModelScope.launch(ForceRefresh) {
            _isRefreshing.value = true
            try {
                val details = getMatchDetailsUseCase(matchId)
                if (details.match.status == MatchStatus.LIVE || details.match.status == MatchStatus.HALF_TIME) {
                    _navEvent.emit(MatchDetailsNavEvent.RedirectToLiveMatch(matchId))
                } else {
                    _state.update { current ->
                        if (current is MatchDetailsUiState.Idle) MatchDetailsUiState.Idle(details = details) else current
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _refreshFailed.emit(Unit)
            } finally {
                _isRefreshing.value = false
            }
        }
    }

    fun load(matchId: String, forceReload: Boolean = false) {
        this.matchId = matchId
        if (!forceReload && _state.value is MatchDetailsUiState.Idle) return

        viewModelScope.launch {
            if (_state.value !is MatchDetailsUiState.Idle) _state.update { MatchDetailsUiState.Loading }
            try {
                val details = getMatchDetailsUseCase(matchId)
                if (details.match.status == MatchStatus.LIVE || details.match.status == MatchStatus.HALF_TIME) {
                    // This screen isn't where a live match should be viewed -- hand off immediately
                    // instead of rendering the (now stale-looking) details view.
                    _navEvent.emit(MatchDetailsNavEvent.RedirectToLiveMatch(matchId))
                    return@launch
                }
                _state.update { MatchDetailsUiState.Idle(details = details) }
            } catch (e: Exception) {
                val message = errorMessage(e, Res.string.msg_failed_to_load_match)
                _state.update { MatchDetailsUiState.Error(message) }
            }
        }
    }

    fun clearTransientError() = updateIdle { it.copy(transientError = null, editRefusal = null, editFailure = null, editSavedNotRefreshed = false) }

    fun onEditMatch(request: UpdateMatchRequest) {
        val current = idle() ?: return
        if (!current.details.canManageMatch) return
        viewModelScope.launch {
            _state.update { current.copy(isUpdatingMatch = true, transientError = null) }
            try {
                updateMatchUseCase(matchId, request)
                load(matchId, forceReload = true)
            } catch (e: Exception) {
                val message = errorMessage(e, Res.string.msg_match_change_failed)
                _state.update {
                    (it as? MatchDetailsUiState.Idle)?.copy(
                        isUpdatingMatch = false,
                        transientError = message
                    ) ?: it
                }
            }
        }
    }

    /**
     * After the game, moves a substitution to another minute (and half) from the Events tab (TECHNICAL_DECISIONS
     * §97). The server rebuilds the minutes and the stats, so the details are read again (events, timeline,
     * minutes, stats). A refusal is the transient error: the shared rule's reason when it's a clash.
     */
    fun onMoveSubstitution(outEventId: String, inEventId: String, minute: Int, period: Int) {
        val current = idle() ?: return
        if (!current.details.canManageLiveMatch) return
        _state.update { current.copy(isUpdatingMatch = true, transientError = null) }
        viewModelScope.launch {
            try {
                moveSubstitutionUseCase(matchId, MoveSubstitutionRequest(outEventId, inEventId, minute, period))
                val details = getMatchDetailsUseCase(matchId)
                _state.update { (it as? MatchDetailsUiState.Idle)?.copy(details = details, isUpdatingMatch = false) ?: it }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val clash = (e as? ApiException)?.substitutionClash
                val message = if (clash != null) {
                    val players = current.details.callUps.associate { it.callUp.playerId to it.player }
                    substitutionClashMessage(clash) { id -> players[id]?.let { "${it.firstName} ${it.lastName}" } ?: "-" }
                } else {
                    errorMessage(e, Res.string.msg_match_change_failed)
                }
                _state.update { (it as? MatchDetailsUiState.Idle)?.copy(isUpdatingMatch = false, transientError = message) ?: it }
            }
        }
    }

    /**
     * After the game, edits a goal or card in place from the Events tab (TECHNICAL_DECISIONS §101), for the staff who can
     * change the game's record (the same gate as [onMoveSubstitution], and never a game entered after it was played). The
     * server rebuilds the stats, so the details are read again. A refusal by its rule is [MatchDetailsUiState.Idle.editRefusal]
     * (the edit sheet shows why, under the minute); any other failure is [MatchDetailsUiState.Idle.editFailure] (its own popup). The save and the re-read are told apart: once the save went through, a failed re-read says it was saved but couldn't refresh.
     */
    fun onEditEvent(eventId: String, request: EditMatchEventRequest) {
        val current = idle() ?: return
        val details = current.details
        if (!details.canManageLiveMatch || details.match.enteredAfterGame || details.match.status != MatchStatus.FINISHED) return
        updateIdle { it.copy(isUpdatingMatch = true, transientError = null, editRefusal = null, editFailure = null, editSavedNotRefreshed = false) }
        viewModelScope.launch {
            try {
                editMatchEventUseCase(matchId, eventId, request)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val clash = (e as? ApiException)?.substitutionClash
                if (clash != null) {
                    val players = details.callUps.associate { it.callUp.playerId to it.player }
                    val message = editRefusalMessage(details.match, details.callUps.map { it.callUp }, details.events, eventId, request, clash) { id ->
                        players[id]?.let { "${it.firstName} ${it.lastName}" } ?: "-"
                    }
                    updateIdle { it.copy(isUpdatingMatch = false, editRefusal = message) }
                } else {
                    // The save may have gone through before its answer was lost: read the game again, quietly.
                    val message = getString(editFailureBody(e))
                    val fresh = refreshedDetails()
                    updateIdle { it.copy(details = fresh ?: it.details, isUpdatingMatch = false, editFailure = message) }
                }
                return@launch
            }
            // The edit is saved. A failed re-read must not claim otherwise: keep the rows and say it couldn't refresh.
            val fresh = refreshedDetails()
            if (fresh != null) {
                updateIdle { it.copy(details = fresh, isUpdatingMatch = false) }
            } else {
                val message = getString(Res.string.edit_saved_not_refreshed_body)
                updateIdle { it.copy(isUpdatingMatch = false, editFailure = message, editSavedNotRefreshed = true) }
            }
        }
    }

    private suspend fun refreshedDetails(): MatchDetails? = try {
        getMatchDetailsUseCase(matchId)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    /**
     * The bottom button just opens the live match screen -- starting the game, substitutions, events
     * etc. all live there. It does not change the match status.
     */
    fun onEnterLiveMatch() {
        viewModelScope.launch { _navEvent.emit(MatchDetailsNavEvent.EnterLiveMatch(matchId)) }
    }

    /** Permanently removes the match -- coach-only, same gate as [onEditMatch]. Not optimistic
     * (unlike the call-up/edit actions above): there's no sensible local state to show once the
     * match itself is gone, so this waits for the server before navigating away. */
    fun onDeleteMatch() {
        val current = idle() ?: return
        if (!current.details.canManageMatch) return
        viewModelScope.launch {
            _state.update { current.copy(isUpdatingMatch = true, transientError = null) }
            try {
                deleteMatchUseCase(matchId)
                _navEvent.emit(MatchDetailsNavEvent.MatchDeleted)
            } catch (e: Exception) {
                val message = errorMessage(e, Res.string.msg_match_change_failed)
                _state.update {
                    (it as? MatchDetailsUiState.Idle)?.copy(
                        isUpdatingMatch = false,
                        transientError = message
                    ) ?: it
                }
            }
        }
    }

    private fun idle() = _state.value as? MatchDetailsUiState.Idle

    private inline fun updateIdle(block: (MatchDetailsUiState.Idle) -> MatchDetailsUiState.Idle) {
        _state.update { if (it is MatchDetailsUiState.Idle) block(it) else it }
    }
}
