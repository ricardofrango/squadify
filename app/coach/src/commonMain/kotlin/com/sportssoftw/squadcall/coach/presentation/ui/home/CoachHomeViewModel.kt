package com.sportssoftw.squadcall.coach.presentation.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sportssoftw.squadcall.coach.domain.GetSpacesUseCase
import com.sportssoftw.squadcall.data.cache.ForceRefresh
import com.sportssoftw.squadcall.model.SpaceAgeGroups
import com.sportssoftw.squadcall.presentation.refresh.RefreshFlag
import com.sportssoftw.squadcall.domain.usecase.GetCurrentUserUseCase
import com.sportssoftw.squadcall.domain.usecase.LeaveAgeGroupUseCase
import com.sportssoftw.squadcall.domain.usecase.LogoutUseCase
import com.sportssoftw.squadcall.presentation.ui.components.PasswordConfirmError
import com.sportssoftw.squadcall.presentation.ui.components.isSignedOutForWrongPasswords
import com.sportssoftw.squadcall.presentation.ui.components.isWrongCurrentPassword
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class CoachHomeViewModel(
    private val getSpacesUseCase: GetSpacesUseCase,
    private val getCurrentUserUseCase: GetCurrentUserUseCase,
    private val logoutUseCase: LogoutUseCase,
    private val leaveAgeGroupUseCase: LeaveAgeGroupUseCase
) : ViewModel() {
    private val _state = MutableStateFlow<CoachHomeUiState>(CoachHomeUiState.Loading)
    val state: StateFlow<CoachHomeUiState> = _state.asStateFlow()

    private val _navigationEvent = MutableSharedFlow<CoachHomeNavigationEvent>()
    val navigationEvent: SharedFlow<CoachHomeNavigationEvent> = _navigationEvent.asSharedFlow()

    // The password step for leaving a shared age group, null while it's closed.
    private val _leaveDialog = MutableStateFlow<LeaveAgeGroupDialog?>(null)
    val leaveDialog: StateFlow<LeaveAgeGroupDialog?> = _leaveDialog.asStateFlow()

    // The age groups marked "New" (just created or joined), and the last spaces read, to mark them again.
    private var newAgeGroupIds: Set<String> = emptySet()
    private var spaces: List<SpaceAgeGroups>? = null

    init {
        load()
    }

    private val refreshFlag = RefreshFlag()

    /** Up while a pull-to-refresh reads the spaces again; the content stays on screen meanwhile. */
    val isRefreshing: StateFlow<Boolean> = refreshFlag.running

    fun load() {
        viewModelScope.launch { reload(showLoading = true) }
    }

    /** Reloads without a loading state: after a change made under another screen. */
    fun reloadKeepingContent() {
        viewModelScope.launch { reload(showLoading = false) }
    }

    /** A pull-to-refresh: the server, not the cache, and the content stays on screen. */
    fun refreshContent() {
        viewModelScope.launch(ForceRefresh) { refreshFlag.during { reload(showLoading = false) } }
    }

    /** Marks [ids] "New" on their cards (age groups just created or joined). */
    fun showNewAgeGroups(ids: Collection<String>) {
        val marked = ids.toSet()
        if (marked == newAgeGroupIds) return
        newAgeGroupIds = marked
        val loaded = _state.value as? CoachHomeUiState.Loaded ?: return
        spaces?.let { _state.value = loaded.copy(sections = homeSections(it, newAgeGroupIds)) }
    }

    private suspend fun reload(showLoading: Boolean) {
        var showedStored = false
        if (showLoading) {
            _state.value = CoachHomeUiState.Loading
            // The last Home the app kept shows at once (TECHNICAL_DECISIONS §95); the fresh read replaces it below.
            val stored = try {
                getSpacesUseCase.stored()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            if (stored != null) {
                spaces = stored
                showedStored = true
                _state.value = CoachHomeUiState.Loaded(homeSections(stored, newAgeGroupIds), stored.firstOrNull { it.isOwner }, null)
            }
        }
        val loaded = try {
            val fetched = getSpacesUseCase().also { spaces = it }
            // The coach themselves, for the welcome and the menu; best effort.
            val user = try {
                getCurrentUserUseCase().let { HomeUser(it.firstName, "${it.firstName} ${it.lastName}".trim(), it.email) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            CoachHomeUiState.Loaded(homeSections(fetched, newAgeGroupIds), fetched.firstOrNull { it.isOwner }, user)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        // A failed pull-to-refresh keeps the content on screen.
        _state.value = homeStateAfterReload(_state.value, loaded, keepContent = !showLoading || showedStored)
    }

    fun onLeaveAgeGroupOpened(ageGroupId: String) {
        _leaveDialog.value = LeaveAgeGroupDialog(ageGroupId)
    }

    fun onLeaveAgeGroupDismissed() {
        if (_leaveDialog.value?.isLeaving != true) _leaveDialog.value = null
    }

    fun onLeavePasswordChanged(password: String) = _leaveDialog.update { it?.copy(password = password, error = null) }

    /**
     * Leaves [ageGroupId] after the coach's [password]; the server decides whether they may. On success the dialog
     * closes and Home reloads without it; otherwise the dialog says why.
     */
    fun leaveAgeGroup(ageGroupId: String, password: String) {
        val dialog = _leaveDialog.value ?: return
        if (dialog.isLeaving || password.isEmpty()) return
        viewModelScope.launch {
            _leaveDialog.update { it?.copy(isLeaving = true, error = null) }
            try {
                leaveAgeGroupUseCase(ageGroupId, password)
                _leaveDialog.value = null
                reload(showLoading = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val error = if (e.isWrongCurrentPassword() || e.isSignedOutForWrongPasswords()) PasswordConfirmError.WRONG_PASSWORD else PasswordConfirmError.FAILED
                _leaveDialog.update { it?.copy(isLeaving = false, error = error) }
            }
        }
    }

    fun onSignOutClicked() {
        viewModelScope.launch {
            logoutUseCase()
            _navigationEvent.emit(CoachHomeNavigationEvent.NavigateToLogin)
        }
    }
}
