package com.sportssoftw.squadcall.domain.usecase

import com.sportssoftw.squadcall.domain.access.AccessPolicy
import com.sportssoftw.squadcall.domain.repository.AgeGroupRepository
import com.sportssoftw.squadcall.domain.repository.TrainingExerciseRepository
import com.sportssoftw.squadcall.domain.repository.TrainingSessionRepository
import com.sportssoftw.squadcall.domain.service.TransactionManager
import com.sportssoftw.squadcall.exception.ValidationException
import com.sportssoftw.squadcall.model.AgeGroup
import com.sportssoftw.squadcall.model.DiagramColor
import com.sportssoftw.squadcall.model.DiagramItem
import com.sportssoftw.squadcall.model.DiagramItemKind
import com.sportssoftw.squadcall.model.DiagramPitch
import com.sportssoftw.squadcall.model.DiagramPosition
import com.sportssoftw.squadcall.model.DiagramStep
import com.sportssoftw.squadcall.model.ExerciseDiagram
import com.sportssoftw.squadcall.model.ExerciseExtras
import com.sportssoftw.squadcall.model.SaveExerciseRequest
import com.sportssoftw.squadcall.model.TrainingExercise
import com.sportssoftw.squadcall.model.problem
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

// What an exercise can have besides its name: players, space, drawing, tags, format and ages.
class TrainingExercisesUseCaseTest {

    private val ageGroupRepository = mockk<AgeGroupRepository>()
    private val exerciseRepository = mockk<TrainingExerciseRepository>()
    private val transactionManager = object : TransactionManager {
        override suspend fun <T> runInTransaction(block: suspend () -> T): T = block()
    }
    private val exercises = TrainingExercisesUseCase(
        ageGroupRepository, mockk<TrainingSessionRepository>(), exerciseRepository, mockk<AccessPolicy>(relaxed = true), transactionManager
    )

    private val ageGroup = AgeGroup("ag-1", "club-1", "Sub-12", "s-1", 2015, 2015)
    private val diagram = ExerciseDiagram(
        pitch = DiagramPitch.HALF,
        items = listOf(
            DiagramItem("a", DiagramItemKind.PLAYER, DiagramColor.RED, "7"),
            DiagramItem("b", DiagramItemKind.BALL)
        ),
        steps = listOf(DiagramStep(mapOf("a" to DiagramPosition(0.2f, 0.3f), "b" to DiagramPosition(0.6f, 0.7f))))
    )
    private val stored = TrainingExercise(
        "e-1", ageGroup.id, "Rondo", usedCount = 3,
        playersNeeded = "12", areaLengthM = 30, areaWidthM = 20, diagram = diagram,
        tags = listOf("DEFENSIVE_TRANSITION", "DELAY"), format = "4v4", ageFrom = 10, ageTo = 12
    )

    init {
        coEvery { ageGroupRepository.getAgeGroupById(ageGroup.id) } returns ageGroup
        coEvery { exerciseRepository.getById(stored.id) } returns stored
        coEvery { exerciseRepository.create(any()) } answers { firstArg() }
        coEvery { exerciseRepository.update(any()) } returns true
    }

    private suspend fun create(extras: ExerciseExtras?) = exercises.create("u-1", ageGroup.id, SaveExerciseRequest("Rondo", extras = extras))

    private suspend fun update(extras: ExerciseExtras?) = exercises.update("u-1", stored.id, SaveExerciseRequest("Rondo 2", extras = extras))

    private suspend fun assertRefused(extras: ExerciseExtras) {
        assertFailsWith<ValidationException>("$extras") { create(extras) }
    }

    @Test
    fun createStoresTheExtras() = runBlocking<Unit> {
        val created = create(ExerciseExtras("12", 30, 20, diagram, listOf("DEFENSIVE_TRANSITION", "DELAY"), "4v4", 10, 12))
        assertEquals(stored.copy(id = created.id, usedCount = 0), created)
        coVerify(exactly = 1) { exerciseRepository.create(created) }
    }

    @Test
    fun editWithoutExtrasKeepsThemAsStored() = runBlocking<Unit> {
        update(extras = null)
        coVerify(exactly = 1) { exerciseRepository.update(stored.copy(name = "Rondo 2")) }
    }

    @Test
    fun editWithExtrasReplacesThemAll() = runBlocking<Unit> {
        update(ExerciseExtras(playersNeeded = "8"))
        coVerify(exactly = 1) {
            exerciseRepository.update(TrainingExercise(stored.id, ageGroup.id, "Rondo 2", usedCount = 3, playersNeeded = "8"))
        }
    }

    @Test
    fun keepsPlayersNeededAsTypedUpToThirtyCharacters() = runBlocking<Unit> {
        assertEquals("1x1 + GK", create(ExerciseExtras(playersNeeded = "  1x1 + GK ")).playersNeeded)
        assertEquals(null, create(ExerciseExtras(playersNeeded = "   ")).playersNeeded)
        assertRefused(ExerciseExtras(playersNeeded = "x".repeat(31)))
        assertEquals("x".repeat(30), create(ExerciseExtras(playersNeeded = "x".repeat(30))).playersNeeded)
    }

    @Test
    fun refusesHalfASpaceOrASideOutsideOneToTwoHundred() = runBlocking<Unit> {
        listOf(30 to null, null to 20, 0 to 20, 201 to 20, 20 to 0, 20 to 201).forEach { (length, width) ->
            assertRefused(ExerciseExtras(areaLengthM = length, areaWidthM = width))
        }
        val created = create(ExerciseExtras(areaLengthM = 1, areaWidthM = 200))
        assertEquals(1 to 200, created.areaLengthM to created.areaWidthM)
    }

    @Test
    fun anExerciseNeedsOnlyAName() = runBlocking<Unit> {
        val created = create(ExerciseExtras())
        assertEquals(TrainingExercise(created.id, ageGroup.id, "Rondo"), created)
        assertEquals(created.copy(id = ""), create(extras = null).copy(id = ""))
    }

    @Test
    fun refusesBrokenTags() = runBlocking<Unit> {
        assertRefused(ExerciseExtras(tags = listOf("NOPE")))
        assertRefused(ExerciseExtras(tags = listOf("EASY", "HARD")))
    }

    @Test
    fun trimsTheFormatAndRefusesOverTwentyCharacters() = runBlocking<Unit> {
        assertEquals("4v4", create(ExerciseExtras(format = " 4v4 ")).format)
        assertNull(create(ExerciseExtras(format = "  ")).format)
        assertEquals(20, create(ExerciseExtras(format = " " + "x".repeat(20))).format?.length)
        assertRefused(ExerciseExtras(format = "x".repeat(21)))
    }

    @Test
    fun refusesAgesOutsideThreeToNinetyNineOrTheWrongWayRound() = runBlocking<Unit> {
        assertRefused(ExerciseExtras(ageFrom = 2))
        assertRefused(ExerciseExtras(ageTo = 100))
        assertRefused(ExerciseExtras(ageFrom = 12, ageTo = 10))
        assertEquals(10, create(ExerciseExtras(ageFrom = 10)).ageFrom)
        assertEquals(10, create(ExerciseExtras(ageFrom = 10, ageTo = 10)).ageTo)
    }

    @Test
    fun refusesABrokenDiagram() = runBlocking<Unit> {
        val broken = diagram.copy(steps = listOf(DiagramStep(mapOf("a" to DiagramPosition(0.2f, 0.3f)))))
        val error = assertFailsWith<ValidationException> { create(ExerciseExtras(diagram = broken)) }
        assertEquals(broken.problem(), error.message)
        coVerify(exactly = 0) { exerciseRepository.create(any()) }
    }

    @Test
    fun trimsTheLabelsOfTheDrawing() = runBlocking<Unit> {
        val spaced = diagram.copy(items = diagram.items.map { it.copy(label = it.label?.let { label -> "  $label " }) })
        assertEquals(diagram, create(ExerciseExtras(diagram = spaced)).diagram)
    }

    @Test
    fun refusesADrawingTooBigToStore() = runBlocking<Unit> {
        // Its counts are fine; only the id is huge.
        val id = "a".repeat(70_000)
        val huge = ExerciseDiagram(
            pitch = DiagramPitch.FULL,
            items = listOf(DiagramItem(id, DiagramItemKind.BALL)),
            steps = listOf(DiagramStep(mapOf(id to DiagramPosition(0.5f, 0.5f))))
        )
        assertNull(huge.problem())
        assertRefused(ExerciseExtras(diagram = huge))
    }

    @Test
    fun theBiggestDrawingTheAppCanMakeIsStored() = runBlocking<Unit> {
        // 40 players with uuid ids and a label, turned, over 10 steps.
        val items = List(40) {
            DiagramItem("00000000-0000-0000-0000-${it.toString().padStart(12, '0')}", DiagramItemKind.PLAYER, DiagramColor.YELLOW, "GR1")
        }
        val biggest = ExerciseDiagram(
            pitch = DiagramPitch.FULL,
            items = items,
            steps = List(10) { DiagramStep(items.associate { it.id to DiagramPosition(0.12345678f, 0.87654321f, 359) }) }
        )
        assertEquals(biggest, create(ExerciseExtras(diagram = biggest)).diagram)
    }
}
