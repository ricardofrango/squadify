package com.sportssoftw.squadcall.domain.usecase

import com.sportssoftw.squadcall.domain.access.AccessPolicy
import com.sportssoftw.squadcall.domain.repository.AgeGroupRepository
import com.sportssoftw.squadcall.domain.repository.TrainingExerciseRepository
import com.sportssoftw.squadcall.domain.repository.TrainingSessionRepository
import com.sportssoftw.squadcall.domain.service.TransactionManager
import com.sportssoftw.squadcall.exception.NotFoundException
import com.sportssoftw.squadcall.exception.ValidationException
import com.sportssoftw.squadcall.model.AgeGroup
import com.sportssoftw.squadcall.model.ExerciseDiagram
import com.sportssoftw.squadcall.model.ExerciseExtras
import com.sportssoftw.squadcall.model.PLAYERS_NEEDED_MAX
import com.sportssoftw.squadcall.model.SaveExerciseRequest
import com.sportssoftw.squadcall.model.TrainingExercise
import com.sportssoftw.squadcall.model.exerciseTagsProblem
import com.sportssoftw.squadcall.model.problem
import kotlinx.serialization.json.Json
import kotlin.uuid.Uuid

/**
 * The exercise library of an age group and the exercises of a session (design 39f/h).
 * - The library is for the age group's staff (and coordinators), most used first.
 * - Creating and editing exercises, and setting a session's exercises, need `MANAGE_TRAINING`.
 * - An exercise needs a name; its duration, when given, is a positive number of minutes.
 * - Its players, space, drawing, tags, format and ages are optional, and checked when given. An edit
 *   without them (an app from before the exercise designer) keeps the stored ones.
 * - A session takes only its own age group's exercises, each once, and not while it's cancelled.
 */
class TrainingExercisesUseCase(
    private val ageGroupRepository: AgeGroupRepository,
    private val trainingSessionRepository: TrainingSessionRepository,
    private val trainingExerciseRepository: TrainingExerciseRepository,
    private val accessPolicy: AccessPolicy,
    private val transactionManager: TransactionManager
) {
    suspend fun library(userId: String, ageGroupId: String): List<TrainingExercise> = transactionManager.runInTransaction {
        val ageGroup = ageGroup(ageGroupId)
        accessPolicy.requireRateTraining(userId, ageGroup.scope, RATE_TRAINING_MESSAGE)
        accessPolicy.requireTrainingInPlan(ageGroup.clubId)
        trainingExerciseRepository.getByAgeGroup(ageGroupId).sortedWith(compareByDescending<TrainingExercise> { it.usedCount }.thenBy { it.name.lowercase() })
    }

    suspend fun create(userId: String, ageGroupId: String, request: SaveExerciseRequest): TrainingExercise = transactionManager.runInTransaction {
        val ageGroup = ageGroup(ageGroupId)
        accessPolicy.requireManageTraining(userId, ageGroup.scope, MANAGE_TRAINING_MESSAGE)
        accessPolicy.requireTrainingInPlan(ageGroup.clubId)
        trainingExerciseRepository.create(validated(request, existing = null).copy(id = Uuid.random().toString(), ageGroupId = ageGroupId))
    }

    suspend fun update(userId: String, exerciseId: String, request: SaveExerciseRequest): TrainingExercise = transactionManager.runInTransaction {
        val existing = trainingExerciseRepository.getById(exerciseId) ?: throw NotFoundException("Exercise not found")
        val ageGroup = ageGroup(existing.ageGroupId)
        accessPolicy.requireManageTraining(userId, ageGroup.scope, MANAGE_TRAINING_MESSAGE)
        accessPolicy.requireTrainingInPlan(ageGroup.clubId)
        val updated = validated(request, existing)
        trainingExerciseRepository.update(updated)
        updated
    }

    suspend fun setForSession(userId: String, sessionId: String, exerciseIds: List<String>): List<TrainingExercise> = transactionManager.runInTransaction {
        val stored = trainingSessionRepository.getById(sessionId) ?: throw NotFoundException("Training session not found")
        val ageGroup = ageGroup(stored.session.ageGroupId)
        accessPolicy.requireManageTraining(userId, ageGroup.scope, MANAGE_TRAINING_MESSAGE)
        accessPolicy.requireTrainingInPlan(ageGroup.clubId)
        if (stored.session.cancelled) throw ValidationException("A cancelled session can't be changed")
        if (exerciseIds.toSet().size != exerciseIds.size) throw ValidationException("An exercise can be in a session only once")
        val library = trainingExerciseRepository.getByAgeGroup(ageGroup.id).map { it.id }.toSet()
        if (!library.containsAll(exerciseIds)) throw ValidationException("Exercises must come from the age group's library")
        trainingExerciseRepository.setForSession(sessionId, exerciseIds)
        trainingExerciseRepository.getForSession(sessionId)
    }

    private suspend fun ageGroup(id: String): AgeGroup = ageGroupRepository.getAgeGroupById(id) ?: throw NotFoundException("Age group not found")

    private fun validated(request: SaveExerciseRequest, existing: TrainingExercise?): TrainingExercise {
        val name = request.name.cleaned() ?: throw ValidationException("An exercise needs a name")
        val duration = request.durationMinutes
        if (duration != null && duration <= 0) throw ValidationException("The duration must be a positive number of minutes")
        val exercise = (existing ?: TrainingExercise(id = "", ageGroupId = "", name = name)).copy(
            name = name,
            description = request.description.cleaned(),
            durationMinutes = duration,
            objectives = request.objectives.cleaned()
        )
        val extras = request.extras?.let(::validated) ?: return exercise
        return exercise.copy(
            playersNeeded = extras.playersNeeded,
            areaLengthM = extras.areaLengthM,
            areaWidthM = extras.areaWidthM,
            diagram = extras.diagram,
            tags = extras.tags,
            format = extras.format,
            ageFrom = extras.ageFrom,
            ageTo = extras.ageTo
        )
    }

    private fun validated(extras: ExerciseExtras): ExerciseExtras {
        val players = extras.playersNeeded.cleaned()
        if (players != null && players.length > PLAYERS_NEEDED_MAX) {
            throw ValidationException("The players needed can have at most $PLAYERS_NEEDED_MAX characters")
        }
        if ((extras.areaLengthM == null) != (extras.areaWidthM == null)) throw ValidationException("The space needs both its length and its width")
        if (extras.areaLengthM.isOutside(1..200) || extras.areaWidthM.isOutside(1..200)) {
            throw ValidationException("Each side of the space must be from 1 to 200 metres")
        }
        val format = extras.format.cleaned()
        if (format != null && format.length > MAX_FORMAT_LENGTH) throw ValidationException("The format can have at most $MAX_FORMAT_LENGTH characters")
        val ageFrom = extras.ageFrom
        val ageTo = extras.ageTo
        if (ageFrom.isOutside(3..99) || ageTo.isOutside(3..99)) throw ValidationException("The ages must be from 3 to 99")
        if (ageFrom != null && ageTo != null && ageFrom > ageTo) throw ValidationException("The youngest age can't be above the oldest")
        exerciseTagsProblem(extras.tags)?.let { throw ValidationException(it) }
        return extras.copy(playersNeeded = players, format = format, diagram = extras.diagram?.let(::validated))
    }

    private fun validated(diagram: ExerciseDiagram): ExerciseDiagram {
        diagram.problem()?.let { throw ValidationException(it) }
        val trimmed = diagram.copy(items = diagram.items.map { it.copy(label = it.label?.trim()) })
        // problem() limits how many items and steps there are, not how long an id or a label is.
        if (Json.encodeToString(ExerciseDiagram.serializer(), trimmed).encodeToByteArray().size > MAX_DIAGRAM_BYTES) {
            throw ValidationException("The drawing is too big")
        }
        return trimmed
    }

    private fun Int?.isOutside(range: IntRange): Boolean = this != null && this !in range

    private companion object {
        const val MAX_FORMAT_LENGTH = 20

        // The biggest drawing an app makes (40 items over 10 steps) is well under this.
        const val MAX_DIAGRAM_BYTES = 64 * 1024
    }
}
