package com.sportssoftw.squadcall.presentation

import com.sportssoftw.squadcall.domain.repository.TrainingSessionRepository
import com.sportssoftw.squadcall.domain.usecase.GetTrainingSessionUseCase
import com.sportssoftw.squadcall.domain.usecase.TrainingExercisesUseCase
import com.sportssoftw.squadcall.model.AgeGroup
import com.sportssoftw.squadcall.model.AgeGroupTrainingStats
import com.sportssoftw.squadcall.model.CreateTrainingSessionsRequest
import com.sportssoftw.squadcall.model.DiagramItemKind
import com.sportssoftw.squadcall.model.DiagramPosition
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
import com.sportssoftw.squadcall.presentation.ui.training.ExerciseDetailsViewModel
import com.sportssoftw.squadcall.presentation.ui.training.designer.DesignerBoard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

// One exercise's details: where it comes from, who can edit it, and its animation.
class ExerciseDetailsTest {

    // A null library is one the user may not read: the server keeps it to the staff.
    private class FakeSessions(val session: TrainingSessionDetails, val library: List<TrainingExercise>?) : TrainingSessionRepository {
        val librariesRead = mutableListOf<String>()

        override suspend fun getSession(sessionId: String) = session
        override suspend fun getLibrary(ageGroupId: String): List<TrainingExercise> {
            librariesRead += ageGroupId
            return library ?: throw IllegalStateException("not allowed")
        }

        override suspend fun createExercise(ageGroupId: String, request: SaveExerciseRequest): TrainingExercise = error("unused")
        override suspend fun updateExercise(exerciseId: String, request: SaveExerciseRequest): TrainingExercise = error("unused")
        override suspend fun setSessionExercises(sessionId: String, exerciseIds: List<String>): List<TrainingExercise> = error("unused")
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

    private val drawing = DesignerBoard.empty().add(DiagramItemKind.PLAYER, DiagramPosition(0.5f, 0.5f), id = "p").addStep().toDiagramOrNull()!!
    private val rondo = TrainingExercise("e1", "ag", "Rondo 4v1", diagram = drawing)
    private val session = TrainingSessionDetails(
        session = TrainingSession("s1", "ag", LocalDate(2026, 10, 15), LocalTime(18, 30), LocalTime(20, 0)),
        ageGroup = AgeGroup("ag", "c1", "Sub-15", "season", 2012, 2012),
        clubName = "CD Ribamar",
        season = Season("season", "c1", "2026/27", SeasonType.EUROPEAN_YEAR, LocalDate(2026, 9, 1), LocalDate(2027, 6, 30), active = true),
        poolSize = 18,
        canEdit = true,
        canRate = true,
        sport = SportType.FUTSAL
    )

    private fun details(sessions: FakeSessions, exerciseId: String = "e1") =
        ExerciseDetailsViewModel(GetTrainingSessionUseCase(sessions), TrainingExercisesUseCase(sessions)).also { it.start("s1", exerciseId) }

    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun loadsTheExerciseFromItsAgeGroupsLibrary() {
        val sessions = FakeSessions(session, listOf(TrainingExercise("e0", "ag", "Warm-up"), rondo))
        val state = details(sessions).state.value
        assertEquals(listOf("ag"), sessions.librariesRead)
        assertEquals(rondo, state.exercise)
        assertEquals(SportType.FUTSAL, state.sport)
        assertFalse(state.loading)
        assertFalse(state.loadFailed)
    }

    @Test
    fun oneOfTheSessionsExercisesOpensForWhoeverCantReadTheLibrary() {
        val state = details(FakeSessions(session.copy(exercises = listOf(rondo), canEdit = false, canRate = false), library = null)).state.value
        assertEquals(rondo, state.exercise)
        assertFalse(state.loadFailed)
    }

    @Test
    fun editIsOnlyForWhoeverCanManageTraining() {
        assertTrue(details(FakeSessions(session, listOf(rondo))).state.value.canEdit)
        assertFalse(details(FakeSessions(session.copy(canEdit = false), listOf(rondo))).state.value.canEdit)
    }

    @Test
    fun anExerciseThatIsGoneShowsTheLoadError() {
        val state = details(FakeSessions(session, listOf(rondo)), exerciseId = "gone").state.value
        assertTrue(state.loadFailed)
        assertFalse(state.loading)
        assertNull(state.exercise)
    }

    @Test
    fun choosingAStepStopsTheAnimation() {
        val vm = details(FakeSessions(session, listOf(rondo)))
        vm.togglePlay()
        assertTrue(vm.state.value.playing)
        vm.goToStep(1)
        assertFalse(vm.state.value.playing)
        assertEquals(1, vm.state.value.step)
    }
}
