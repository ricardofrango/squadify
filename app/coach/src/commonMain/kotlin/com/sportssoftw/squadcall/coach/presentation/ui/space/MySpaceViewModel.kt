package com.sportssoftw.squadcall.coach.presentation.ui.space

import com.sportssoftw.squadcall.data.cache.ForceRefresh
import com.sportssoftw.squadcall.presentation.refresh.RefreshFlag
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sportssoftw.squadcall.coach.domain.DeleteSpaceUseCase
import com.sportssoftw.squadcall.coach.domain.GetSpaceDetailsUseCase
import com.sportssoftw.squadcall.coach.domain.GetSpacesUseCase
import com.sportssoftw.squadcall.model.Club
import com.sportssoftw.squadcall.model.SpaceDetails
import com.sportssoftw.squadcall.model.SpacePlan
import com.sportssoftw.squadcall.presentation.ui.components.isSignedOutForWrongPasswords
import com.sportssoftw.squadcall.presentation.ui.components.isWrongCurrentPassword
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Why the space wasn't deleted, shown in its dialog. */
enum class DeleteSpaceError { WRONG_PASSWORD, FAILED }

/** The confirmation for deleting the space: the owner's password, while it's being deleted, and why it failed. */
data class DeleteSpaceDialog(
    val password: String = "",
    val isDeleting: Boolean = false,
    val error: DeleteSpaceError? = null
) {
    val canDelete: Boolean get() = password.isNotEmpty() && !isDeleting
}

sealed class MySpaceUiState {
    data object Loading : MySpaceUiState()
    data object Failed : MySpaceUiState()

    /**
     * The space, with its [plan] and [ageGroupsThisSeason] for the Plan card, and [ageGroupCount]: every age group
     * it has, what deleting it takes with it. [isOwner]: only the owner sees the plan and deletes it.
     */
    data class Loaded(
        val space: Club,
        val plan: SpacePlan,
        val ageGroupsThisSeason: Int = 0,
        val ageGroupCount: Int = 0,
        val isOwner: Boolean = true
    ) : MySpaceUiState()
}

/**
 * The settings of the space [details] describe: its plan, how many age groups it has this season (the owner's; staff
 * see 0, as on `/spaces`) and in all. The one `GET /v1/spaces/{id}` answer the screen already reads, so opening the
 * settings doesn't read every space and the plans again.
 */
internal fun mySpaceFrom(details: SpaceDetails): MySpaceUiState.Loaded = MySpaceUiState.Loaded(
    space = details.space,
    plan = details.plan,
    ageGroupsThisSeason = if (details.isOwner) details.seasonId?.let { season -> details.ageGroups.count { it.ageGroup.seasonId == season } } ?: 0 else 0,
    ageGroupCount = details.ageGroups.size,
    isOwner = details.isOwner
)

/**
 * A space's settings ("O meu espaço" › Definições): its name and sport, and for the owner its plan and deleting it.
 * [open] names the space (null: the owner's own).
 */
class MySpaceViewModel(
    private val getSpacesUseCase: GetSpacesUseCase,
    private val getSpaceDetailsUseCase: GetSpaceDetailsUseCase,
    private val deleteSpaceUseCase: DeleteSpaceUseCase
) : ViewModel() {
    private val _state = MutableStateFlow<MySpaceUiState>(MySpaceUiState.Loading)
    val state: StateFlow<MySpaceUiState> = _state.asStateFlow()

    // The space this screen is about: null is the owner's own.
    private var requestedSpaceId: String? = null

    // The delete-space confirmation, null while it's closed.
    private val _deleteDialog = MutableStateFlow<DeleteSpaceDialog?>(null)
    val deleteDialog: StateFlow<DeleteSpaceDialog?> = _deleteDialog.asStateFlow()

    // The space is gone: Home reloads and the stack goes back to it.
    private val _spaceDeleted = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val spaceDeleted: SharedFlow<Unit> = _spaceDeleted.asSharedFlow()

    /** Shows [spaceId] (null: the owner's own space). */
    fun open(spaceId: String?) {
        requestedSpaceId = spaceId
        load()
    }

    private val refreshFlag = RefreshFlag()

    /** Up while a pull-to-refresh reads the space again; the content stays on screen meanwhile. */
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

    private suspend fun reload(showLoading: Boolean) {
        if (showLoading) _state.value = MySpaceUiState.Loading
        _state.value = try {
            val id = requestedSpaceId
            if (id != null) {
                mySpaceFrom(getSpaceDetailsUseCase(id))
            } else {
                // The owner's own space, without its id: found among all the coach's spaces.
                getSpacesUseCase().firstOrNull { it.isOwner }
                    ?.let { MySpaceUiState.Loaded(it.space, it.plan, it.ageGroupsThisSeason, it.ageGroups.size, it.isOwner) }
                    ?: MySpaceUiState.Failed
            }
        } catch (e: Exception) {
            MySpaceUiState.Failed
        }
    }

    fun onDeleteSpaceOpened() {
        _deleteDialog.value = DeleteSpaceDialog()
    }

    fun onDeleteSpaceDismissed() {
        if (_deleteDialog.value?.isDeleting != true) _deleteDialog.value = null
    }

    fun onDeletePasswordChanged(password: String) = _deleteDialog.update { it?.copy(password = password, error = null) }

    /** Deletes the space after the owner's password; on success the dialog closes and [spaceDeleted] fires. */
    fun onDeleteSpaceConfirmed() {
        val loaded = _state.value as? MySpaceUiState.Loaded ?: return
        val dialog = _deleteDialog.value ?: return
        if (!dialog.canDelete || !loaded.isOwner) return
        viewModelScope.launch {
            _deleteDialog.update { it?.copy(isDeleting = true, error = null) }
            try {
                deleteSpaceUseCase(loaded.space.id, dialog.password)
                _deleteDialog.value = null
                _spaceDeleted.tryEmit(Unit)
            } catch (e: Exception) {
                val error = if (e.isWrongCurrentPassword() || e.isSignedOutForWrongPasswords()) DeleteSpaceError.WRONG_PASSWORD else DeleteSpaceError.FAILED
                _deleteDialog.update { it?.copy(isDeleting = false, error = error) }
            }
        }
    }
}
