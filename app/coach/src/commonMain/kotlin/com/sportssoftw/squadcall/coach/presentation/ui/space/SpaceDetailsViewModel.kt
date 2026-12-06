package com.sportssoftw.squadcall.coach.presentation.ui.space

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sportssoftw.squadcall.coach.domain.GetSpaceDetailsUseCase
import com.sportssoftw.squadcall.coach.presentation.ui.home.ageGroupNameOrder
import com.sportssoftw.squadcall.data.cache.ForceRefresh
import com.sportssoftw.squadcall.presentation.refresh.RefreshFlag
import com.sportssoftw.squadcall.model.SpaceAgeGroup
import com.sportssoftw.squadcall.model.SpaceDetails
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.coroutines.EmptyCoroutineContext

sealed class SpaceDetailsUiState {
    data object Loading : SpaceDetailsUiState()
    data object Failed : SpaceDetailsUiState()

    /** The owner's space, its age groups by name ([settingsAgeGroups]). */
    data class Loaded(val details: SpaceDetails) : SpaceDetailsUiState() {
        val ageGroups: List<SpaceAgeGroup> = settingsAgeGroups(details)
    }
}

/**
 * The space's age groups as "O meu espaço" › Definições lists them ("Escalões deste espaço"): by name, as Home sorts
 * them ([ageGroupNameOrder]: case-insensitive, "Sub 9" before "Sub 11").
 */
fun settingsAgeGroups(details: SpaceDetails): List<SpaceAgeGroup> =
    details.ageGroups.sortedWith(compareBy(ageGroupNameOrder()) { it.ageGroup.name })

/** The owner's space (the coach app's "O meu espaço"): its age groups, as `GET /v1/spaces/{id}` has them. */
class SpaceDetailsViewModel(
    private val getSpaceDetailsUseCase: GetSpaceDetailsUseCase
) : ViewModel() {
    private val _state = MutableStateFlow<SpaceDetailsUiState>(SpaceDetailsUiState.Loading)
    val state: StateFlow<SpaceDetailsUiState> = _state.asStateFlow()

    private var spaceId: String? = null

    private val refreshFlag = RefreshFlag()

    /** Up while a pull-to-refresh reloads the details; the content stays on screen meanwhile. */
    val isRefreshing: StateFlow<Boolean> = refreshFlag.running

    /** Loads [spaceId]'s details, once; [force] again (after a change, or to retry). A forced load reads the server. */
    fun load(spaceId: String, force: Boolean = false) {
        if (!force && this.spaceId == spaceId && _state.value is SpaceDetailsUiState.Loaded) return
        this.spaceId = spaceId
        viewModelScope.launch(if (force) ForceRefresh else EmptyCoroutineContext) { fetch(spaceId) }
    }

    /** A pull-to-refresh: the server, not the cache; the content stays on screen and the indicator shows. */
    fun refreshContent() {
        val id = spaceId ?: return
        viewModelScope.launch(ForceRefresh) { refreshFlag.during { fetch(id) } }
    }

    private suspend fun fetch(spaceId: String) {
        if (_state.value !is SpaceDetailsUiState.Loaded) _state.value = SpaceDetailsUiState.Loading
        _state.value = try {
            SpaceDetailsUiState.Loaded(getSpaceDetailsUseCase(spaceId))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (_state.value is SpaceDetailsUiState.Loaded) _state.value else SpaceDetailsUiState.Failed
        }
    }
}
