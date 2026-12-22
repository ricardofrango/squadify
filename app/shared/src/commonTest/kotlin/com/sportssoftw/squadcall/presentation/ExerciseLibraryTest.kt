package com.sportssoftw.squadcall.presentation

import com.sportssoftw.squadcall.domain.repository.TrainingSessionRepository
import com.sportssoftw.squadcall.domain.usecase.GetTrainingSessionUseCase
import com.sportssoftw.squadcall.domain.usecase.TrainingExercisesUseCase
import com.sportssoftw.squadcall.model.AgeGroup
import com.sportssoftw.squadcall.model.AgeGroupTrainingStats
import com.sportssoftw.squadcall.model.CreateTrainingSessionsRequest
import com.sportssoftw.squadcall.model.ExerciseTag
import com.sportssoftw.squadcall.model.ExerciseTagGroup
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
import com.sportssoftw.squadcall.presentation.ui.training.ExerciseLibraryViewModel
import com.sportssoftw.squadcall.presentation.ui.training.filterLibrary
import com.sportssoftw.squadcall.presentation.ui.training.tagsInUse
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

// The exercise library (design 39h): search, the filter by tags, and what's already in the session.
class ExerciseLibraryTest {

    private class FakeSessions(val session: TrainingSessionDetails, val library: List<TrainingExercise>) : TrainingSessionRepository {
        var added: List<String>? = null

        override suspend fun getSession(sessionId: String) = session
        override suspend fun getLibrary(ageGroupId: String) = library
        override suspend fun setSessionExercises(sessionId: String, exerciseIds: List<String>): List<TrainingExercise> {
            added = exerciseIds
            return emptyList()
        }

        override suspend fun createExercise(ageGroupId: String, request: SaveExerciseRequest): TrainingExercise = error("unused")
        override suspend fun updateExercise(exerciseId: String, request: SaveExerciseRequest): TrainingExercise = error("unused")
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

    private val rondo = TrainingExercise("e1", "ag", "Rondo 4v1", "Possession in a 10×10 square")
    private val sprints = TrainingExercise("e2", "ag", "Box to box sprints", "Recovery runs")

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

    private fun tagged(id: String, vararg tags: ExerciseTag) = TrainingExercise(id, "ag", id, tags = tags.map { it.name })

    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun searchMatchesNameOrDescriptionAndHidesTheSessionsOwn() {
        assertEquals(listOf(sprints), filterLibrary(listOf(rondo, sprints), "recovery", emptySet()))
        assertEquals(listOf(rondo), filterLibrary(listOf(rondo, sprints), "RONDO", emptySet()))
        assertEquals(listOf(sprints), filterLibrary(listOf(rondo, sprints), "", setOf("e1")))
    }

    @Test
    fun anyTagWithinAGroupAndEveryGroupAcross() {
        val delay = tagged("delay", ExerciseTag.DEFENSIVE_TRANSITION, ExerciseTag.DELAY)
        val balance = tagged("balance", ExerciseTag.DEFENSIVE_TRANSITION, ExerciseTag.BALANCE)
        val momentOnly = tagged("moment", ExerciseTag.DEFENSIVE_TRANSITION)
        val principleOnly = tagged("principle", ExerciseTag.DELAY)
        val filters = setOf(ExerciseTag.DEFENSIVE_TRANSITION, ExerciseTag.DELAY, ExerciseTag.BALANCE)
        assertEquals(listOf(delay, balance), filterLibrary(listOf(delay, balance, momentOnly, principleOnly, rondo), "", emptySet(), filters))
    }

    @Test
    fun noFiltersShowsUntaggedExercisesToo() {
        val passing = tagged("passing", ExerciseTag.PASSING)
        assertEquals(listOf(rondo, passing), filterLibrary(listOf(rondo, passing), "", emptySet(), emptySet()))
    }

    @Test
    fun theSearchFindsTheFormat() {
        val game = TrainingExercise("e3", "ag", "Small game", format = "4v4+2")
        assertEquals(listOf(game), filterLibrary(listOf(rondo, sprints, game), "4V4", emptySet()))
    }

    @Test
    fun onlyTagsInUseAreOffered() {
        val library = listOf(tagged("a", ExerciseTag.SHOOTING, ExerciseTag.PASSING, ExerciseTag.CROSSING), tagged("b", ExerciseTag.PASSING, ExerciseTag.EASY), rondo)
        // Crossing is football's alone, and nothing here has a physical quality.
        assertEquals(
            mapOf(
                ExerciseTagGroup.TECHNICAL to listOf(ExerciseTag.PASSING, ExerciseTag.SHOOTING),
                ExerciseTagGroup.DIFFICULTY to listOf(ExerciseTag.EASY)
            ),
            tagsInUse(library, SportType.FUTSAL)
        )
        assertEquals(emptyMap(), tagsInUse(listOf(rondo), SportType.FUTSAL))
    }

    @Test
    fun pickedExercisesStayPickedWhenAFilterHidesThem() {
        val passing = tagged("passing", ExerciseTag.PASSING)
        val sessions = FakeSessions(session, listOf(rondo, passing))
        val vm = ExerciseLibraryViewModel(GetTrainingSessionUseCase(sessions), TrainingExercisesUseCase(sessions)).also { it.start("s1") }
        vm.toggle("e1")
        vm.toggleFilter(ExerciseTag.PASSING)
        val state = vm.state.value
        assertEquals(listOf(passing), filterLibrary(state.library, state.query, emptySet(), state.filters))
        assertEquals(listOf("e1"), state.selected)

        vm.addSelected()
        assertEquals(listOf("e1"), sessions.added)

        vm.toggleFilter(ExerciseTag.PASSING)
        assertEquals(emptySet(), vm.state.value.filters)
        vm.toggleFilter(ExerciseTag.EASY)
        vm.clearFilters()
        assertEquals(emptySet(), vm.state.value.filters)
        assertEquals(listOf("e1"), vm.state.value.selected)
    }
}
