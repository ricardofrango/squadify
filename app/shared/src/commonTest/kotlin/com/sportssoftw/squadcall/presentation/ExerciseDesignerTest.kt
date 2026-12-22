package com.sportssoftw.squadcall.presentation

import com.sportssoftw.squadcall.domain.repository.TrainingSessionRepository
import com.sportssoftw.squadcall.domain.usecase.GetTrainingSessionUseCase
import com.sportssoftw.squadcall.domain.usecase.TrainingExercisesUseCase
import com.sportssoftw.squadcall.model.AgeGroup
import com.sportssoftw.squadcall.model.AgeGroupTrainingStats
import com.sportssoftw.squadcall.model.CreateTrainingSessionsRequest
import com.sportssoftw.squadcall.model.DiagramItemKind
import com.sportssoftw.squadcall.model.DiagramPitch
import com.sportssoftw.squadcall.model.DiagramPosition
import com.sportssoftw.squadcall.model.ExerciseTag
import com.sportssoftw.squadcall.model.PlayerTrainingStats
import com.sportssoftw.squadcall.model.SaveExerciseRequest
import com.sportssoftw.squadcall.model.SaveTrainingSessionRequest
import com.sportssoftw.squadcall.model.Season
import com.sportssoftw.squadcall.model.SeasonType
import com.sportssoftw.squadcall.model.SportType
import com.sportssoftw.squadcall.model.TrainingExercise
import com.sportssoftw.squadcall.model.TrainingRatingChange
import com.sportssoftw.squadcall.model.TrainingRatings
import com.sportssoftw.squadcall.model.TrainingSession
import com.sportssoftw.squadcall.model.TrainingSessionDetails
import com.sportssoftw.squadcall.model.TrainingSessions
import com.sportssoftw.squadcall.model.TrainingSessionsPreview
import com.sportssoftw.squadcall.presentation.ui.training.designer.DesignerBoard
import com.sportssoftw.squadcall.presentation.ui.training.designer.DesignerPage
import com.sportssoftw.squadcall.presentation.ui.training.designer.ExerciseDesignerViewModel
import com.sportssoftw.squadcall.presentation.ui.training.designer.ExerciseForm
import com.sportssoftw.squadcall.presentation.ui.training.designer.freeSpot
import com.sportssoftw.squadcall.presentation.ui.training.designer.toForm
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

// The exercise designer: its form's rules, and what is saved.
class ExerciseDesignerTest {

    private class FakeSessions(val session: TrainingSessionDetails, val library: List<TrainingExercise>) : TrainingSessionRepository {
        val created = mutableListOf<SaveExerciseRequest>()
        val updated = mutableListOf<Pair<String, SaveExerciseRequest>>()
        val setForSession = mutableListOf<List<String>>()
        var addingFails = false

        override suspend fun getSession(sessionId: String) = session
        override suspend fun getLibrary(ageGroupId: String) = library
        override suspend fun createExercise(ageGroupId: String, request: SaveExerciseRequest): TrainingExercise {
            created += request
            return TrainingExercise("new", ageGroupId, request.name)
        }
        override suspend fun updateExercise(exerciseId: String, request: SaveExerciseRequest): TrainingExercise {
            updated += exerciseId to request
            return TrainingExercise(exerciseId, "ag", request.name)
        }
        override suspend fun setSessionExercises(sessionId: String, exerciseIds: List<String>): List<TrainingExercise> {
            if (addingFails) throw IllegalStateException("offline")
            setForSession += exerciseIds
            return emptyList()
        }

        override suspend fun getSessions(ageGroupId: String): TrainingSessions = error("unused")
        override suspend fun preview(ageGroupId: String, request: CreateTrainingSessionsRequest): TrainingSessionsPreview = error("unused")
        override suspend fun createInBulk(ageGroupId: String, request: CreateTrainingSessionsRequest): Int = error("unused")
        override suspend fun addSession(ageGroupId: String, request: SaveTrainingSessionRequest): TrainingSession = error("unused")
        override suspend fun updateSession(sessionId: String, request: SaveTrainingSessionRequest): TrainingSession = error("unused")
        override suspend fun cancelSession(sessionId: String): Unit = error("unused")
        override suspend fun restoreSession(sessionId: String): Unit = error("unused")
        override suspend fun deleteSession(sessionId: String): Unit = error("unused")
        override suspend fun getRatings(sessionId: String): TrainingRatings = error("unused")
        override suspend fun getAgeGroupTrainingStats(ageGroupId: String): AgeGroupTrainingStats = error("unused")
        override suspend fun getPlayerTrainingStats(playerId: String): PlayerTrainingStats = error("unused")
        override suspend fun saveRatings(sessionId: String, changes: List<TrainingRatingChange>): TrainingRatings = error("unused")
    }

    private val middle = DiagramPosition(0.5f, 0.5f)
    private val drawing = DesignerBoard.empty(DiagramPitch.HALF).add(DiagramItemKind.PLAYER, middle, id = "p").toDiagramOrNull()!!
    private val rondo = TrainingExercise("e1", "ag", "Rondo 4v1", durationMinutes = 15, diagram = drawing, tags = listOf("DELAY"))
    private val session = TrainingSessionDetails(
        session = TrainingSession("s1", "ag", LocalDate(2026, 10, 15), LocalTime(18, 30), LocalTime(20, 0)),
        ageGroup = AgeGroup("ag", "c1", "Sub-15", "season", 2012, 2012),
        clubName = "CD Ribamar",
        season = Season("season", "c1", "2026/27", SeasonType.EUROPEAN_YEAR, LocalDate(2026, 9, 1), LocalDate(2027, 6, 30), active = true),
        poolSize = 18,
        exercises = listOf(rondo),
        canEdit = true,
        canRate = true,
        sport = SportType.FUTSAL
    )
    private val sessions = FakeSessions(session, listOf(rondo))

    private fun designer(exerciseId: String? = null) =
        ExerciseDesignerViewModel(GetTrainingSessionUseCase(sessions), TrainingExercisesUseCase(sessions)).also { it.start("s1", exerciseId) }

    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    // ---- Saving ----

    @Test
    fun newExerciseIsCreatedAndAddedToTheSession() = runTest(UnconfinedTestDispatcher()) {
        val vm = designer()
        var done = 0
        backgroundScope.launch { vm.done.collect { done++ } }

        assertEquals(SportType.FUTSAL, vm.state.value.sport)
        vm.onBoard { it.add(DiagramItemKind.CONE, middle) }
        vm.next()
        assertEquals(DesignerPage.DETAILS, vm.state.value.page)
        vm.onFormChange(ExerciseForm(name = "Pressing"))
        vm.save()

        val request = sessions.created.single()
        assertEquals("Pressing", request.name)
        assertEquals(vm.state.value.board.diagram, assertNotNull(request.extras).diagram)
        assertEquals(listOf(listOf("e1", "new")), sessions.setForSession)
        assertEquals(1, done)
    }

    @Test
    fun savingAgainAfterAddingFailedDoesntCreateItTwice() {
        val vm = designer()
        vm.onFormChange(ExerciseForm(name = "Pressing"))
        sessions.addingFails = true
        vm.save()
        assertFalse(vm.state.value.saving)
        assertNotNull(vm.state.value.error)

        sessions.addingFails = false
        vm.onFormChange(ExerciseForm(name = "High press"))
        vm.save()
        assertEquals(1, sessions.created.size)
        assertEquals("new" to "High press", sessions.updated.single().let { (id, request) -> id to request.name })
        assertEquals(listOf(listOf("e1", "new")), sessions.setForSession)
    }

    @Test
    fun editingSendsTheExtrasAndStaysOutOfTheSession() {
        val vm = designer("e1")
        vm.onFormChange(vm.state.value.form.copy(playersNeeded = " 6 "))
        vm.save()

        val (id, request) = sessions.updated.single()
        assertEquals("e1", id)
        val extras = assertNotNull(request.extras)
        assertEquals("6", extras.playersNeeded)
        assertEquals(drawing, extras.diagram)
        assertEquals(listOf("DELAY"), extras.tags)
        assertTrue(sessions.created.isEmpty())
        assertTrue(sessions.setForSession.isEmpty())
    }

    @Test
    fun anEmptyBoardSavesWithoutADrawing() {
        val vm = designer()
        vm.next()
        vm.onFormChange(ExerciseForm(name = "Stretching"))
        vm.save()
        assertNull(assertNotNull(sessions.created.single().extras).diagram)
    }

    @Test
    fun unsavedChangesAreTracked() {
        val vm = designer("e1")
        assertFalse(vm.state.value.hasChanges)
        vm.onBoard { it.select("p") }
        assertFalse(vm.state.value.hasChanges)
        vm.onBoard { it.move("p", DiagramPosition(0.2f, 0.3f)) }
        assertTrue(vm.state.value.hasChanges)
        vm.onBoard { it.undo() }
        assertFalse(vm.state.value.hasChanges)
    }

    @Test
    fun editingStartsFromTheStoredDrawing() {
        val state = designer("e1").state.value
        assertEquals(drawing, state.board.diagram)
        assertEquals("Rondo 4v1", state.form.name)
        assertEquals(listOf("DELAY"), state.form.tags)
    }

    // ---- The form ----

    @Test
    fun anExerciseNeedsANameAndAPositiveDuration() {
        assertFalse(ExerciseForm(name = " ").valid)
        assertFalse(ExerciseForm(name = "Rondo", duration = "0").valid)
        assertTrue(ExerciseForm(name = "Rondo", duration = "").valid)
        assertTrue(ExerciseForm(name = "Rondo", duration = "15").valid)
    }

    @Test
    fun theRequestTrimsAndLeavesEmptyFieldsOut() {
        val request = ExerciseForm(name = " Rondo ", description = " ", duration = "15", objectives = "Body shape", format = " 4v4 ").toRequest(null)
        assertEquals("Rondo", request.name)
        assertNull(request.description)
        assertEquals(15, request.durationMinutes)
        assertEquals("Body shape", request.objectives)
        assertEquals("4v4", request.extras?.format)
        assertNull(request.extras?.ageFrom)
    }

    @Test
    fun onlyTheNameIsRequired() = assertTrue(ExerciseForm(name = "Rondo").valid)

    @Test
    fun aSpaceNeedsBothSides() {
        fun space(length: String, width: String) = ExerciseForm(name = "Rondo", areaLength = length, areaWidth = width).valid
        assertFalse(space("30", ""))
        assertFalse(space("", "20"))
        assertTrue(space("30", "20"))
        assertFalse(space("0", "20"))
        assertTrue(space("200", "200"))
        assertFalse(space("201", "20"))
    }

    @Test
    fun playersNeededIsAWholeNumberFrom1To99() {
        fun players(text: String) = ExerciseForm(name = "Rondo", playersNeeded = text).valid
        assertTrue(players(""))
        assertTrue(players("6"))
        assertTrue(players("99"))
        assertFalse(players("0"))
        assertFalse(players("100"))
        assertFalse(players("1x1 + GK"))
    }

    @Test
    fun savingAnInvalidFormShowsItsRulesAndSendsNothing() {
        val vm = designer(null)
        vm.onFormChange(vm.state.value.form.copy(name = "Rondo", playersNeeded = "1x1 + GK"))
        vm.save()
        assertTrue(vm.state.value.showRules)
        assertTrue(sessions.created.isEmpty())
    }

    @Test
    fun agesAreThreeToNinetyNineInOrder() {
        fun ages(from: String, to: String) = ExerciseForm(name = "Rondo", ageFrom = from, ageTo = to).valid
        assertTrue(ages("10", ""))
        assertTrue(ages("", "12"))
        assertTrue(ages("10", "10"))
        assertFalse(ages("12", "10"))
        assertFalse(ages("2", "10"))
        assertFalse(ages("10", "100"))
    }

    @Test
    fun theFormatHasAtMostTwentyCharacters() {
        assertTrue(ExerciseForm(name = "Rondo", format = "a".repeat(20)).valid)
        assertFalse(ExerciseForm(name = "Rondo", format = "a".repeat(21)).valid)
    }

    // ---- Tags ----

    @Test
    fun choosingADifficultyReplacesTheOther() {
        val hard = ExerciseForm().toggle(ExerciseTag.PASSING).toggle(ExerciseTag.EASY).toggle(ExerciseTag.HARD)
        assertEquals(listOf("PASSING", "HARD"), hard.tags)
        assertEquals(listOf("PASSING"), hard.toggle(ExerciseTag.HARD).tags)
    }

    @Test
    fun otherGroupsTakeSeveral() {
        val form = ExerciseForm().toggle(ExerciseTag.PASSING).toggle(ExerciseTag.SHOOTING)
        assertEquals(listOf("PASSING", "SHOOTING"), form.tags)
        assertEquals(listOf("SHOOTING"), form.toggle(ExerciseTag.PASSING).tags)
    }

    @Test
    fun tagsNotShownAreKeptOnSave() {
        val form = TrainingExercise("e", "ag", "Rondo", tags = listOf("DELAY", "FLYING_GOALKEEPER", "FROM_A_NEWER_APP")).toForm()
        assertEquals(listOf(ExerciseTag.DELAY), form.shownTags(SportType.FOOTBALL))
        assertEquals(
            listOf("DELAY", "FLYING_GOALKEEPER", "FROM_A_NEWER_APP", "BALANCE"),
            form.toggle(ExerciseTag.BALANCE).toRequest(null).extras?.tags
        )
        // Clearing a group leaves the ones that aren't shown too.
        assertEquals(
            listOf("DELAY", "FLYING_GOALKEEPER", "FROM_A_NEWER_APP"),
            form.toggle(ExerciseTag.SET_PIECES).clear(ExerciseTag.SET_PIECES.group, SportType.FOOTBALL).tags
        )
    }

    // ---- The board ----

    @Test
    fun itemsAddedWithATapDontCoverEachOther() {
        var board = DesignerBoard.empty()
        repeat(40) { board = board.add(DiagramItemKind.CONE, board.freeSpot()) }
        val places = board.diagram.steps.single().positions.values
        assertEquals(DiagramPosition(0.5f, 0.5f), places.first())
        assertEquals(40, places.toSet().size)
    }
}
