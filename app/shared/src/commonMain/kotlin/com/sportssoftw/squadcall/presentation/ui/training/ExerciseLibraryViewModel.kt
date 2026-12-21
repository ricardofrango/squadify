package com.sportssoftw.squadcall.presentation.ui.training

import com.sportssoftw.squadcall.presentation.refresh.RefreshFlag

import com.sportssoftw.squadcall.data.cache.ForceRefresh

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sportssoftw.squadcall.domain.usecase.GetTrainingSessionUseCase
import com.sportssoftw.squadcall.domain.usecase.TrainingExercisesUseCase
import com.sportssoftw.squadcall.model.ExerciseTag
import com.sportssoftw.squadcall.model.ExerciseTagGroup
import com.sportssoftw.squadcall.model.SportType
import com.sportssoftw.squadcall.model.TrainingExercise
import com.sportssoftw.squadcall.model.TrainingSessionDetails
import com.sportssoftw.squadcall.model.exerciseTagsFor
import com.sportssoftw.squadcall.presentation.errorMessage
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import squadcall.app.shared.generated.resources.Res
import squadcall.app.shared.generated.resources.msg_exercise_save_failed

/**
 * The library filtered by [query] on name, description and format, and by [tags], leaving out what the session
 * already has. An exercise needs any of the tags picked in a group, in every group that has one picked.
 */
internal fun filterLibrary(library: List<TrainingExercise>, query: String, inSession: Set<String>, tags: Set<ExerciseTag> = emptySet()): List<TrainingExercise> {
    val q = query.trim().lowercase()
    val groups = tags.groupBy({ it.group }, { it.name }).values
    return library.filter { exercise ->
        exercise.id !in inSession &&
            (q.isEmpty() || listOfNotNull(exercise.name, exercise.description, exercise.format).any { it.lowercase().contains(q) }) &&
            groups.all { picked -> picked.any { it in exercise.tags } }
    }
}

/** The tags to filter by: [sport]'s own that some exercise in the library has, by group, without the groups that have none. */
internal fun tagsInUse(library: List<TrainingExercise>, sport: SportType): Map<ExerciseTagGroup, List<ExerciseTag>> {
    val used = library.flatMapTo(mutableSetOf()) { it.tags }
    return exerciseTagsFor(sport).mapValues { (_, tags) -> tags.filter { it.name in used } }.filterValues { it.isNotEmpty() }
}

data class ExerciseLibraryUiState(
    val loading: Boolean = true,
    val loadFailed: Boolean = false,
    val session: TrainingSessionDetails? = null,
    val library: List<TrainingExercise> = emptyList(),
    val query: String = "",
    val filters: Set<ExerciseTag> = emptySet(),
    // Picked, in the order picked (they're added in that order).
    val selected: List<String> = emptyList(),
    val saving: Boolean = false,
    val error: String? = null
)

/** Add exercises to a session from its age group's library (design 39h). The designer creates and edits them. */
class ExerciseLibraryViewModel(
    private val getTrainingSessionUseCase: GetTrainingSessionUseCase,
    private val trainingExercisesUseCase: TrainingExercisesUseCase
) : ViewModel() {

    private val _state = MutableStateFlow(ExerciseLibraryUiState())
    val state: StateFlow<ExerciseLibraryUiState> = _state.asStateFlow()

    // The session got new exercises: go back to it.
    private val _done = MutableSharedFlow<Unit>()
    val done: SharedFlow<Unit> = _done.asSharedFlow()

    private var sessionId: String? = null

    private val refreshFlag = RefreshFlag()

    /** Up while a pull-to-refresh reads the library again; the rows stay on screen meanwhile. */
    val isRefreshing: StateFlow<Boolean> = refreshFlag.running

    fun start(sessionId: String, force: Boolean = false) {
        if (!force && this.sessionId != null) return
        this.sessionId = sessionId
        _state.update { it.copy(loading = true, loadFailed = false) }
        viewModelScope.launch { fetch(sessionId) }
    }

    /**
     * The designer saved an exercise: read the library and the session again. The rows stay, but nothing can
     * be added until it's done: the session may have a new exercise, which adding to the old list would drop.
     */
    fun reload() {
        val id = sessionId ?: return
        _state.update { it.copy(loading = true, loadFailed = false) }
        viewModelScope.launch {
            fetch(id)
            _state.update { if (it.loadFailed) it.copy(session = null) else it }
        }
    }

    /** A pull-to-refresh: the server, not the cache, for the session and the library. */
    fun refreshContent() {
        val id = sessionId ?: return
        viewModelScope.launch(ForceRefresh) { refreshFlag.during { fetch(id) } }
    }

    private suspend fun fetch(sessionId: String) {
        try {
            val session = getTrainingSessionUseCase(sessionId)
            val library = trainingExercisesUseCase.library(session.ageGroup.id)
            _state.update { it.copy(loading = false, session = session, library = library) }
        } catch (e: Exception) {
            _state.update { it.copy(loading = false, loadFailed = true) }
        }
    }

    fun onQueryChange(query: String) = _state.update { it.copy(query = query) }

    fun toggleFilter(tag: ExerciseTag) = _state.update {
        it.copy(filters = if (tag in it.filters) it.filters - tag else it.filters + tag)
    }

    fun clearFilters() = _state.update { it.copy(filters = emptySet()) }

    fun toggle(exerciseId: String) = _state.update {
        it.copy(selected = if (exerciseId in it.selected) it.selected - exerciseId else it.selected + exerciseId)
    }

    /** Adds the picked exercises after the session's own. */
    fun addSelected() {
        val s = _state.value
        if (s.selected.isEmpty() || s.loading || s.saving) return
        addToSession(s.selected)
    }

    private fun addToSession(ids: List<String>) {
        val sessionId = sessionId ?: return
        val current = _state.value.session?.exercises?.map { it.id }.orEmpty()
        viewModelScope.launch {
            _state.update { it.copy(saving = true, error = null) }
            try {
                trainingExercisesUseCase.setForSession(sessionId, current + ids.filter { it !in current })
                _done.emit(Unit)
            } catch (e: Exception) {
                val message = errorMessage(e, Res.string.msg_exercise_save_failed)
                _state.update { it.copy(saving = false, error = message) }
            }
        }
    }
}
