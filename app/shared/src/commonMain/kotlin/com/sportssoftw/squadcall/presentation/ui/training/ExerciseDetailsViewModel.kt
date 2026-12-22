package com.sportssoftw.squadcall.presentation.ui.training

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sportssoftw.squadcall.domain.usecase.GetTrainingSessionUseCase
import com.sportssoftw.squadcall.domain.usecase.TrainingExercisesUseCase
import com.sportssoftw.squadcall.model.SportType
import com.sportssoftw.squadcall.model.TrainingExercise
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ExerciseDetailsUiState(
    val loading: Boolean = true,
    val loadFailed: Boolean = false,
    val exercise: TrainingExercise? = null,
    val sport: SportType = SportType.FOOTBALL,
    val ageGroupName: String = "",
    val canEdit: Boolean = false,
    // The step shown while not playing, from 0.
    val step: Int = 0,
    val playing: Boolean = false
)

/** One exercise: its drawing, which can be played, and its details. */
class ExerciseDetailsViewModel(
    private val getTrainingSessionUseCase: GetTrainingSessionUseCase,
    private val trainingExercisesUseCase: TrainingExercisesUseCase
) : ViewModel() {

    private val _state = MutableStateFlow(ExerciseDetailsUiState())
    val state: StateFlow<ExerciseDetailsUiState> = _state.asStateFlow()

    private var started = false

    /** [sessionId] is where it was opened from, which gives the age group; the exercise needn't be in it. */
    fun start(sessionId: String, exerciseId: String, force: Boolean = false) {
        if (!force && started) return
        started = true
        _state.value = ExerciseDetailsUiState()
        viewModelScope.launch {
            try {
                val session = getTrainingSessionUseCase(sessionId)
                // The library is for the staff only, but whoever sees the session sees its exercises.
                val exercise = session.exercises.firstOrNull { it.id == exerciseId }
                    ?: trainingExercisesUseCase.library(session.ageGroup.id).first { it.id == exerciseId }
                _state.value = ExerciseDetailsUiState(
                    loading = false,
                    exercise = exercise,
                    sport = session.sport,
                    ageGroupName = session.ageGroup.name,
                    canEdit = session.canEdit
                )
            } catch (e: Exception) {
                _state.value = ExerciseDetailsUiState(loading = false, loadFailed = true)
            }
        }
    }

    fun togglePlay() = _state.update { it.copy(playing = !it.playing && (it.exercise?.diagram?.steps?.size ?: 0) > 1) }

    /** Shows one step, stopping the animation. */
    fun goToStep(step: Int) = _state.update { it.copy(step = step, playing = false) }
}
