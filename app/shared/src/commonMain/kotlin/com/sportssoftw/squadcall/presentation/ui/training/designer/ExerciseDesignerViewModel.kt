package com.sportssoftw.squadcall.presentation.ui.training.designer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sportssoftw.squadcall.domain.usecase.GetTrainingSessionUseCase
import com.sportssoftw.squadcall.domain.usecase.TrainingExercisesUseCase
import com.sportssoftw.squadcall.model.ExerciseDiagram
import com.sportssoftw.squadcall.model.ExerciseExtras
import com.sportssoftw.squadcall.model.ExerciseTag
import com.sportssoftw.squadcall.model.ExerciseTagGroup
import com.sportssoftw.squadcall.model.SaveExerciseRequest
import com.sportssoftw.squadcall.model.SportType
import com.sportssoftw.squadcall.model.TrainingExercise
import com.sportssoftw.squadcall.model.TrainingSessionDetails
import com.sportssoftw.squadcall.model.exerciseTagOrNull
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

/** The most characters of an exercise's format ("4v4", "GR+3v2"). */
internal const val FORMAT_MAX = 20

/** The players needed: a whole number from 1 to this. */
internal const val PLAYERS_MAX = 99

/**
 * An exercise's details as typed; only the name is required. [tags] has every code the exercise is
 * stored with, also those this app doesn't show ([shownTags]), so saving never drops one.
 */
data class ExerciseForm(
    val name: String = "",
    val description: String = "",
    val duration: String = "",
    val objectives: String = "",
    val playersNeeded: String = "",
    val areaLength: String = "",
    val areaWidth: String = "",
    val format: String = "",
    val ageFrom: String = "",
    val ageTo: String = "",
    val tags: List<String> = emptyList()
) {
    val durationValid: Boolean get() = duration.isBlankOr { it > 0 }
    val playersValid: Boolean get() = playersNeeded.isBlank() || playersNeeded.trim().toIntOrNull()?.let { it in 1..PLAYERS_MAX } == true

    /** Both sides or neither. */
    val areaValid: Boolean
        get() = areaLength.isBlank() == areaWidth.isBlank() && areaLength.isBlankOr { it in AREA_SIDE } && areaWidth.isBlankOr { it in AREA_SIDE }
    val formatValid: Boolean get() = format.trim().length <= FORMAT_MAX
    val agesValid: Boolean
        get() = ageFrom.isBlankOr { it in AGES } && ageTo.isBlankOr { it in AGES } && (ageFrom.isBlank() || ageTo.isBlank() || ageFrom.number()!! <= ageTo.number()!!)
    val valid: Boolean get() = name.isNotBlank() && durationValid && playersValid && areaValid && formatValid && agesValid

    /** The chosen tags [sport] has, in the order they're offered. */
    fun shownTags(sport: SportType): List<ExerciseTag> = ExerciseTag.entries.filter { it.name in tags && sport in it.sports }

    /** Chooses [tag], or takes it off; in a single-choice group it replaces the other. */
    fun toggle(tag: ExerciseTag): ExerciseForm = copy(
        tags = when {
            tag.name in tags -> tags - tag.name
            tag.group.single -> tags.filter { exerciseTagOrNull(it)?.group != tag.group } + tag.name
            else -> tags + tag.name
        }
    )

    /** Takes off the group's tags that [sport] shows. */
    fun clear(group: ExerciseTagGroup, sport: SportType): ExerciseForm =
        copy(tags = tags - shownTags(sport).filter { it.group == group }.map { it.name }.toSet())

    fun toRequest(diagram: ExerciseDiagram?) = SaveExerciseRequest(
        name = name.trim(),
        description = description.trim().ifEmpty { null },
        durationMinutes = duration.number(),
        objectives = objectives.trim().ifEmpty { null },
        extras = ExerciseExtras(
            playersNeeded = playersNeeded.trim().ifEmpty { null },
            areaLengthM = areaLength.number(),
            areaWidthM = areaWidth.number(),
            diagram = diagram,
            tags = tags,
            format = format.trim().ifEmpty { null },
            ageFrom = ageFrom.number(),
            ageTo = ageTo.number()
        )
    )

    private companion object {
        val AREA_SIDE = 1..200
        val AGES = 3..99
        fun String.number(): Int? = trim().toIntOrNull()
        fun String.isBlankOr(rule: (Int) -> Boolean): Boolean = isBlank() || number()?.let(rule) == true
    }
}

internal fun TrainingExercise.toForm() = ExerciseForm(
    name = name,
    description = description.orEmpty(),
    duration = durationMinutes?.toString().orEmpty(),
    objectives = objectives.orEmpty(),
    playersNeeded = playersNeeded.orEmpty(),
    areaLength = areaLengthM?.toString().orEmpty(),
    areaWidth = areaWidthM?.toString().orEmpty(),
    format = format.orEmpty(),
    ageFrom = ageFrom?.toString().orEmpty(),
    ageTo = ageTo?.toString().orEmpty(),
    tags = tags
)

/** The designer's two steps: drawing the exercise, then its details. */
enum class DesignerPage { BOARD, DETAILS }

data class ExerciseDesignerUiState(
    val loading: Boolean = true,
    val loadFailed: Boolean = false,
    val sport: SportType = SportType.FOOTBALL,
    val ageGroupName: String = "",
    // The club the age group belongs to: its ad is the club's.
    val clubId: String? = null,
    // The exercise being edited; null for a new one.
    val editing: TrainingExercise? = null,
    val board: DesignerBoard = DesignerBoard.empty(),
    val form: ExerciseForm = ExerciseForm(),
    val page: DesignerPage = DesignerPage.BOARD,
    val playing: Boolean = false,
    val saving: Boolean = false,
    val showRules: Boolean = false,
    val error: String? = null
) {
    /** Something would be lost by leaving: the drawing or the details aren't what's stored. */
    val hasChanges: Boolean
        get() = board.toDiagramOrNull() != editing?.diagram || form != (editing?.toForm() ?: ExerciseForm())

    // Editing: Save waits for a change.
    val canSave: Boolean get() = !saving && (editing == null || hasChanges)
}

/**
 * Draws an exercise and fills in its details. A new one is saved to the age group's library and added to
 * the session; an edit changes it everywhere it's used.
 */
class ExerciseDesignerViewModel(
    private val getTrainingSessionUseCase: GetTrainingSessionUseCase,
    private val trainingExercisesUseCase: TrainingExercisesUseCase
) : ViewModel() {

    private val _state = MutableStateFlow(ExerciseDesignerUiState())
    val state: StateFlow<ExerciseDesignerUiState> = _state.asStateFlow()

    // Saved: go back.
    private val _done = MutableSharedFlow<Unit>()
    val done: SharedFlow<Unit> = _done.asSharedFlow()

    private var session: TrainingSessionDetails? = null
    private var started = false

    // Created, but adding it to the session failed: trying again must not create a second one.
    private var createdId: String? = null

    /** [exerciseId] null draws a new exercise for the session. */
    fun start(sessionId: String, exerciseId: String? = null, force: Boolean = false) {
        if (!force && started) return
        started = true
        _state.update { it.copy(loading = true, loadFailed = false) }
        viewModelScope.launch {
            try {
                val session = getTrainingSessionUseCase(sessionId)
                val editing = exerciseId?.let { id -> trainingExercisesUseCase.library(session.ageGroup.id).first { it.id == id } }
                this@ExerciseDesignerViewModel.session = session
                _state.value = ExerciseDesignerUiState(
                    loading = false,
                    sport = session.sport,
                    ageGroupName = session.ageGroup.name,
                    clubId = session.ageGroup.clubId,
                    editing = editing,
                    board = DesignerBoard.from(editing?.diagram),
                    form = editing?.toForm() ?: ExerciseForm()
                )
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, loadFailed = true) }
            }
        }
    }

    /** Anything done on the board stops the animation. */
    fun onBoard(transform: (DesignerBoard) -> DesignerBoard) = _state.update {
        if (it.saving) it else it.copy(board = transform(it.board), playing = false, error = null)
    }

    fun togglePlay() = _state.update { it.copy(playing = !it.playing && it.board.diagram.steps.size > 1) }

    fun next() = _state.update { it.copy(page = DesignerPage.DETAILS, board = it.board.select(null), playing = false) }

    /** From the details to the board. */
    fun back() = _state.update { if (it.saving) it else it.copy(page = DesignerPage.BOARD, error = null) }

    fun onFormChange(form: ExerciseForm) = _state.update { if (it.saving) it else it.copy(form = form, error = null) }

    fun save() {
        val s = _state.value
        val session = session ?: return
        if (!s.canSave) return
        // An invalid form shows its rules, on the fields, instead of saving.
        if (!s.form.valid) { _state.update { it.copy(showRules = true) }; return }
        val request = s.form.toRequest(s.board.toDiagramOrNull())
        _state.update { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            try {
                val existing = s.editing?.id ?: createdId
                if (existing != null) trainingExercisesUseCase.update(existing, request)
                else createdId = trainingExercisesUseCase.create(session.ageGroup.id, request).id
                if (s.editing == null) {
                    trainingExercisesUseCase.setForSession(session.session.id, session.exercises.map { it.id } + createdId!!)
                }
                _done.emit(Unit)
            } catch (e: Exception) {
                val message = errorMessage(e, Res.string.msg_exercise_save_failed)
                _state.update { it.copy(saving = false, error = message) }
            }
        }
    }
}
