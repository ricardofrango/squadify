package com.sportssoftw.squadcall.presentation.ui.opponentplayer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sportssoftw.squadcall.domain.repository.OpponentPlayerRepository
import com.sportssoftw.squadcall.model.OpponentPlayerDetails
import com.sportssoftw.squadcall.presentation.ui.matchreport.OpponentPlayerSheet
import com.sportssoftw.squadcall.presentation.ui.matchreport.PlayerForm
import com.sportssoftw.squadcall.presentation.ui.matchreport.PlayerFormResult
import com.sportssoftw.squadcall.presentation.ui.matchreport.SheetError
import kotlin.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

sealed class OpponentPlayerDetailsUiState {
    data object Loading : OpponentPlayerDetailsUiState()
    data object Error : OpponentPlayerDetailsUiState()
    data class Idle(val details: OpponentPlayerDetails) : OpponentPlayerDetailsUiState()
}

/** The edit sheet, the delete confirmation and how the last delete went. */
data class PlayerDetailActions(
    val edit: OpponentPlayerSheet? = null,
    val confirmDelete: Boolean = false,
    val deleting: Boolean = false,
    val deleteFailed: Boolean = false,
    /** Set once the player is gone: the screen leaves. */
    val deleted: Boolean = false
)

/** An opponent's scouted player: its details, and edit and delete for those who may (the server says which). */
class OpponentPlayerDetailsViewModel(
    private val repository: OpponentPlayerRepository
) : ViewModel() {

    private val _state = MutableStateFlow<OpponentPlayerDetailsUiState>(OpponentPlayerDetailsUiState.Loading)
    val state: StateFlow<OpponentPlayerDetailsUiState> = _state.asStateFlow()

    private val _actions = MutableStateFlow(PlayerDetailActions())
    val actions: StateFlow<PlayerDetailActions> = _actions.asStateFlow()

    private var job: Job? = null

    /** Loads once; a load already running or already shown is not repeated. Error: [retry] loads again. */
    fun load(playerId: String) {
        if (job?.isActive == true || _state.value is OpponentPlayerDetailsUiState.Idle) return
        job = viewModelScope.launch {
            _state.value = try {
                OpponentPlayerDetailsUiState.Idle(repository.details(playerId))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                OpponentPlayerDetailsUiState.Error
            }
        }
    }

    fun retry(playerId: String) {
        _state.value = OpponentPlayerDetailsUiState.Loading
        load(playerId)
    }

    private fun idleDetails(): OpponentPlayerDetails? = (_state.value as? OpponentPlayerDetailsUiState.Idle)?.details

    /** Opens the edit form, pre-filled, when the caller may edit. */
    fun openEdit() {
        val details = idleDetails() ?: return
        if (!details.canEdit) return
        _actions.update { it.copy(edit = OpponentPlayerSheet(editing = details.summary.player, form = PlayerForm.from(details.summary.player))) }
    }

    fun closeEdit() = _actions.update { it.copy(edit = null) }

    fun onFormChanged(transform: (PlayerForm) -> PlayerForm) = _actions.update { a ->
        a.copy(edit = a.edit?.let { it.copy(form = transform(it.form), error = null) })
    }

    /** Saves the form: the player is changed everywhere it appears, and the details show the new values. */
    fun saveEdit() {
        val details = idleDetails() ?: return
        val sheet = _actions.value.edit ?: return
        if (!details.canEdit || sheet.saving) return
        val input = when (val result = sheet.form.toInput(currentYear())) {
            is PlayerFormResult.Invalid -> return _actions.update { it.copy(edit = sheet.copy(error = result.error)) }
            is PlayerFormResult.Valid -> result.input
        }
        _actions.update { it.copy(edit = sheet.copy(saving = true, error = null)) }
        viewModelScope.launch {
            try {
                val updated = repository.update(details.summary.player.id, input)
                _state.value = OpponentPlayerDetailsUiState.Idle(details.copy(summary = details.summary.copy(player = updated)))
                _actions.update { it.copy(edit = null) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _actions.update { a -> a.copy(edit = a.edit?.copy(saving = false, error = SheetError.FAILED)) }
            }
        }
    }

    fun openDelete() {
        if (idleDetails()?.canDelete != true) return
        _actions.update { it.copy(confirmDelete = true, deleteFailed = false) }
    }

    fun closeDelete() {
        if (_actions.value.deleting) return
        _actions.update { it.copy(confirmDelete = false, deleteFailed = false) }
    }

    /** Deletes the player for good; on success [PlayerDetailActions.deleted] is set and the screen leaves. */
    fun confirmDelete() {
        val details = idleDetails() ?: return
        if (!details.canDelete || _actions.value.deleting) return
        _actions.update { it.copy(deleting = true, deleteFailed = false) }
        viewModelScope.launch {
            try {
                repository.delete(details.summary.player.id)
                _actions.update { it.copy(deleting = false, confirmDelete = false, deleted = true) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _actions.update { it.copy(deleting = false, deleteFailed = true) }
            }
        }
    }

    private fun currentYear(): Int = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).year
}
