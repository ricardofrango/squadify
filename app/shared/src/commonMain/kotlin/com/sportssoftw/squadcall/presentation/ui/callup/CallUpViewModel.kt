package com.sportssoftw.squadcall.presentation.ui.callup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sportssoftw.squadcall.domain.usecase.GetFullStatsUseCase
import com.sportssoftw.squadcall.domain.usecase.ManageCallUpsUseCase
import com.sportssoftw.squadcall.domain.usecase.ViewMatchDetailsUseCase
import com.sportssoftw.squadcall.model.FullStatsData
import com.sportssoftw.squadcall.model.PlayerPosition
import com.sportssoftw.squadcall.presentation.errorMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import squadcall.app.shared.generated.resources.Res
import squadcall.app.shared.generated.resources.msg_callup_save_failed
import squadcall.app.shared.generated.resources.msg_failed_to_load_match
import kotlin.time.Clock

/**
 * The call-up screen: every player who can be called up in one table, the saved call-up ticked, with
 * each one's final ranking over a period (Full stats' own numbers) to help pick. Ticking is local;
 * "Close call-up" sends it (the server replaces the saved one), after asking first if it drops a
 * player from the saved starting team. [clock] gives today, for the periods.
 */
class CallUpViewModel(
    private val viewMatchDetailsUseCase: ViewMatchDetailsUseCase,
    private val manageCallUpsUseCase: ManageCallUpsUseCase,
    private val getFullStatsUseCase: GetFullStatsUseCase,
    private val clock: Clock = Clock.System
) : ViewModel() {

    private val _state = MutableStateFlow<CallUpUiState>(CallUpUiState.Loading)
    val state: StateFlow<CallUpUiState> = _state.asStateFlow()

    // Saved: the screen goes back to the game, which reloads.
    private val _closed = Channel<Unit>(Channel.BUFFERED)
    val closed: Flow<Unit> = _closed.receiveAsFlow()

    private var matchId: String = ""

    /**
     * The match first (without it there's nothing to call up from), then the age group's Full stats. The
     * stats failing, not being on the plan included, only leaves the rankings out.
     */
    fun load(matchId: String) {
        if (_state.value is CallUpUiState.Ready) return
        this.matchId = matchId
        viewModelScope.launch {
            _state.value = CallUpUiState.Loading
            val details = try {
                viewMatchDetailsUseCase(matchId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = CallUpUiState.Error(errorMessage(e, Res.string.msg_failed_to_load_match))
                return@launch
            }
            val stats: FullStatsData? = try {
                getFullStatsUseCase.ageGroup(details.ageGroup.id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            _state.value = CallUpUiState.Ready(
                details = details,
                stats = stats,
                period = CallUpPeriod.LAST_7_DAYS,
                customFrom = null,
                customTo = null,
                position = null,
                order = defaultCallUpOrder(showRankings = stats?.canSeeRatings == true),
                selectedIds = details.callUps.map { it.player.id }.toSet(),
                isSaving = false,
                error = null,
                confirmLeaving = null,
                today = clock.todayIn(TimeZone.currentSystemDefault())
            )
        }
    }

    /** Ticks or unticks a player; nothing is sent until the call-up is closed. */
    fun onToggle(playerId: String) = updateReady {
        if (it.isSaving) it
        else it.copy(selectedIds = if (playerId in it.selectedIds) it.selectedIds - playerId else it.selectedIds + playerId, error = null)
    }

    /** Sorts by the tapped header; the ranking only while it's shown. */
    fun onColumnTapped(column: CallUpColumn) = updateReady {
        if (column == CallUpColumn.RANKING && !it.showRankings) it else it.copy(order = it.order.tapped(column))
    }

    fun onPosition(position: PlayerPosition?) = updateReady { it.copy(position = position) }

    fun onPeriod(period: CallUpPeriod) = updateReady { it.copy(period = period) }

    fun onCustomRange(from: LocalDate, to: LocalDate) = updateReady { it.copy(period = CallUpPeriod.CUSTOM, customFrom = from, customTo = to) }

    /** Closes the call-up, first asking if it drops anyone from the saved starting team (their place empties). */
    fun onClose() {
        val current = ready() ?: return
        if (!current.canClose) return
        val leaving = startersLeaving(current.starterIds, current.selectedIds)
        if (leaving.isNotEmpty()) updateReady { it.copy(confirmLeaving = leaving) } else save()
    }

    fun onConfirmClose() {
        updateReady { it.copy(confirmLeaving = null) }
        save()
    }

    fun onDismissConfirm() = updateReady { it.copy(confirmLeaving = null) }

    /** Sends the ticked players. A failure keeps the draft on screen with the error, to try again. */
    private fun save() {
        val current = ready() ?: return
        if (!current.canClose) return
        _state.value = current.copy(isSaving = true, error = null)
        viewModelScope.launch {
            try {
                manageCallUpsUseCase(matchId, current.selectedIds.toList())
                _closed.send(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = errorMessage(e, Res.string.msg_callup_save_failed)
                updateReady { it.copy(isSaving = false, error = message) }
            }
        }
    }

    private fun ready() = _state.value as? CallUpUiState.Ready

    private inline fun updateReady(block: (CallUpUiState.Ready) -> CallUpUiState.Ready) {
        _state.update { if (it is CallUpUiState.Ready) block(it) else it }
    }
}
