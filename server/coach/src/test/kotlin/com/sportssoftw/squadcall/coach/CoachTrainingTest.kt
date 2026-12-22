package com.sportssoftw.squadcall.coach

import com.sportssoftw.squadcall.coach.domain.PlanLimits
import com.sportssoftw.squadcall.model.AddPlayersToAgeGroupRequest
import com.sportssoftw.squadcall.model.AgeGroupItemRequest
import com.sportssoftw.squadcall.model.AgeGroupTrainingStats
import com.sportssoftw.squadcall.model.CreatePlayer
import com.sportssoftw.squadcall.model.CreatePlayersRequest
import com.sportssoftw.squadcall.model.DeleteAccountRequest
import com.sportssoftw.squadcall.model.DiagramColor
import com.sportssoftw.squadcall.model.DiagramItem
import com.sportssoftw.squadcall.model.DiagramItemKind
import com.sportssoftw.squadcall.model.DiagramPitch
import com.sportssoftw.squadcall.model.DiagramPosition
import com.sportssoftw.squadcall.model.DiagramStep
import com.sportssoftw.squadcall.model.ErrorResponse
import com.sportssoftw.squadcall.model.ExerciseDiagram
import com.sportssoftw.squadcall.model.ExerciseExtras
import com.sportssoftw.squadcall.model.Player
import com.sportssoftw.squadcall.model.SaveExerciseRequest
import com.sportssoftw.squadcall.model.SaveTrainingPlanRequest
import com.sportssoftw.squadcall.model.SaveTrainingRatingsRequest
import com.sportssoftw.squadcall.model.SaveTrainingSessionRequest
import com.sportssoftw.squadcall.model.SetSessionExercisesRequest
import com.sportssoftw.squadcall.model.SetUpSpaceRequest
import com.sportssoftw.squadcall.model.SpaceSetup
import com.sportssoftw.squadcall.model.SportType
import com.sportssoftw.squadcall.model.StaffInvite
import com.sportssoftw.squadcall.model.TrainingExercise
import com.sportssoftw.squadcall.model.TrainingPlanLevel
import com.sportssoftw.squadcall.model.TrainingPlans
import com.sportssoftw.squadcall.model.TrainingRatingChange
import com.sportssoftw.squadcall.model.TrainingRatings
import com.sportssoftw.squadcall.model.TrainingSession
import com.sportssoftw.squadcall.model.TrainingSessionDetails
import com.sportssoftw.squadcall.model.TrainingSessions
import io.ktor.client.call.body
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.todayIn
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Clock

// Training on the coach server (REQUIREMENTS §5c: on Pro), the clubs server's use cases behind the coach's
// access policy: refused below Pro; on Pro the owner and the age group's staff plan, schedule, build
// sessions from the library, rate and see the stats; and deleting an account deals with the training rows.
class CoachTrainingTest {

    private suspend fun HttpResponse.isPlanLimit() =
        status == HttpStatusCode.Forbidden && body<ErrorResponse>().code == "PLAN_001"

    @Test
    fun trainingIsOnProForTheOwnerAndTheStaff() = testApplication {
        application { module() }
        val api = jsonClient()
        val ana = api.signUp()
        val setup = api.post("/v1/space") {
            json(ana, SetUpSpaceRequest("Ana's team", SportType.FOOTBALL, AgeGroupItemRequest("Sub-12", 2015, 2015), "Sub-12 A"))
        }.body<SpaceSetup>()
        val spaceId = setup.space.id
        val ageGroupId = setup.ageGroup.id
        val yesterday = Clock.System.todayIn(TimeZone.currentSystemDefault()).minus(DatePeriod(days = 1))
        val session = SaveTrainingSessionRequest(yesterday, LocalTime(18, 0), LocalTime(19, 30))

        // Below Pro: refused, reading and writing.
        api.setPlan(spaceId, PlanLimits.BASIC)
        assertTrue(api.get("/v1/age-groups/$ageGroupId/training-sessions") { bearerAuth(ana) }.isPlanLimit())
        assertTrue(api.post("/v1/age-groups/$ageGroupId/training-sessions") { json(ana, session) }.isPlanLimit())
        assertTrue(api.get("/v1/age-groups/$ageGroupId/training-plans") { bearerAuth(ana) }.isPlanLimit())

        // Pro: Bruno joins as staff; a player in the pool.
        api.setPlan(spaceId, PlanLimits.PRO)
        val bruno = api.signUp()
        val code = api.post("/v1/age-groups/$ageGroupId/invites") { bearerAuth(ana) }.body<StaffInvite>().code
        api.post("/v1/invites/$code/accept") { bearerAuth(bruno) }
        val player = api.post("/v1/players") {
            json(ana, CreatePlayersRequest(spaceId, listOf(CreatePlayer("Rui", "Costa", LocalDate(2015, 1, 1))), ageGroupId = ageGroupId))
        }.body<List<Player>>().single()
        api.post("/v1/age-groups/$ageGroupId/players") { json(ana, AddPlayersToAgeGroupRequest(listOf(player.id))) }

        // The owner schedules a session and builds it from the library.
        val created = api.post("/v1/age-groups/$ageGroupId/training-sessions") { json(ana, session) }
        assertEquals(HttpStatusCode.Created, created.status)
        val sessionId = created.body<TrainingSession>().id
        val exercise = api.post("/v1/age-groups/$ageGroupId/exercises") { json(ana, SaveExerciseRequest("Rondo", durationMinutes = 15)) }.body<TrainingExercise>()
        assertEquals(HttpStatusCode.OK, api.put("/v1/training-sessions/$sessionId/exercises") { json(ana, SetSessionExercisesRequest(listOf(exercise.id))) }.status)

        // Staff see it, may edit and rate, and plan the season.
        val sessions = api.get("/v1/age-groups/$ageGroupId/training-sessions") { bearerAuth(bruno) }.body<TrainingSessions>()
        assertEquals(listOf(1), sessions.sessions.map { it.exerciseCount })
        assertTrue(sessions.canEdit && sessions.canRate)
        val rated = api.put("/v1/training-sessions/$sessionId/ratings") {
            json(bruno, SaveTrainingRatingsRequest(listOf(TrainingRatingChange(player.id, 7.5))))
        }.body<TrainingRatings>()
        assertEquals(listOf(7.5), rated.ratings.map { it.rating })
        val stats = api.get("/v1/age-groups/$ageGroupId/training-stats") { bearerAuth(ana) }.body<AgeGroupTrainingStats>()
        assertEquals(listOf(sessionId), stats.sessions.map { it.id })
        assertEquals(
            HttpStatusCode.OK,
            api.put("/v1/age-groups/$ageGroupId/training-plans") {
                json(bruno, SaveTrainingPlanRequest(TrainingPlanLevel.SEASON, setup.season.startDate, objectives = listOf("Press high")))
            }.status
        )

        // Someone outside the space sees nothing.
        assertEquals(HttpStatusCode.Forbidden, api.get("/v1/age-groups/$ageGroupId/training-sessions") { bearerAuth(api.signUp()) }.status)

        // Bruno leaves: his rating and plan stay, under Ana.
        assertEquals(HttpStatusCode.NoContent, api.post("/v1/users/me/delete") { json(bruno, DeleteAccountRequest("password1")) }.status)
        assertEquals(listOf(7.5), api.get("/v1/training-sessions/$sessionId/ratings") { bearerAuth(ana) }.body<TrainingRatings>().ratings.map { it.rating })
        assertEquals(1, api.get("/v1/age-groups/$ageGroupId/training-plans") { bearerAuth(ana) }.body<TrainingPlans>().plans.size)

        // Ana's account goes with her space and its training.
        assertEquals(HttpStatusCode.NoContent, api.post("/v1/users/me/delete") { json(ana, DeleteAccountRequest("password1")) }.status)
    }

    @Test
    fun anExerciseKeepsItsDrawing() = testApplication {
        application { module() }
        val api = jsonClient()
        val ana = api.signUp()
        val setup = api.post("/v1/space") {
            json(ana, SetUpSpaceRequest("Ana's team", SportType.FUTSAL, AgeGroupItemRequest("Sub-12", 2015, 2015), "Sub-12 A"))
        }.body<SpaceSetup>()
        val ageGroupId = setup.ageGroup.id
        api.setPlan(setup.space.id, PlanLimits.PRO)
        val diagram = ExerciseDiagram(
            pitch = DiagramPitch.HALF,
            items = listOf(DiagramItem("a", DiagramItemKind.PLAYER, DiagramColor.RED, "7"), DiagramItem("b", DiagramItemKind.MINI_GOAL)),
            steps = listOf(
                DiagramStep(mapOf("a" to DiagramPosition(0.25f, 0.3f), "b" to DiagramPosition(0.6f, 0.7f, rotation = 90))),
                DiagramStep(mapOf("a" to DiagramPosition(0.4f, 0.5f), "b" to DiagramPosition(0.6f, 0.7f, rotation = 180)))
            )
        )
        val extras = ExerciseExtras("12", 30, 20, diagram, listOf("DEFENSIVE_TRANSITION", "DELAY"), "4v4", 10, 12)
        suspend fun library() = api.get("/v1/age-groups/$ageGroupId/exercises") { bearerAuth(ana) }.body<List<TrainingExercise>>()

        // The library gives back everything that was saved.
        val created = api.post("/v1/age-groups/$ageGroupId/exercises") { json(ana, SaveExerciseRequest("Rondo", extras = extras)) }
        assertEquals(HttpStatusCode.Created, created.status)
        val exercise = created.body<TrainingExercise>()
        val expected = TrainingExercise(
            exercise.id, ageGroupId, "Rondo",
            playersNeeded = "12", areaLengthM = 30, areaWidthM = 20, diagram = diagram,
            tags = listOf("DEFENSIVE_TRANSITION", "DELAY"), format = "4v4", ageFrom = 10, ageTo = 12
        )
        assertEquals(listOf(expected), library())

        // An app from before the designer edits the name: the rest stays.
        assertEquals(HttpStatusCode.OK, api.patch("/v1/exercises/${exercise.id}") { json(ana, SaveExerciseRequest("Rondo 2")) }.status)
        assertEquals(listOf(expected.copy(name = "Rondo 2")), library())

        // A broken drawing is refused and nothing is stored.
        val tooLong = diagram.copy(steps = List(11) { diagram.steps.first() })
        assertEquals(
            HttpStatusCode.BadRequest,
            api.post("/v1/age-groups/$ageGroupId/exercises") { json(ana, SaveExerciseRequest("Long", extras = ExerciseExtras(diagram = tooLong))) }.status
        )
        assertEquals(1, library().size)

        // A session says the space's sport and brings the exercise with its drawing.
        val today = Clock.System.todayIn(TimeZone.currentSystemDefault())
        val session = api.post("/v1/age-groups/$ageGroupId/training-sessions") {
            json(ana, SaveTrainingSessionRequest(today, LocalTime(18, 0), LocalTime(19, 30)))
        }.body<TrainingSession>()
        api.put("/v1/training-sessions/${session.id}/exercises") { json(ana, SetSessionExercisesRequest(listOf(exercise.id))) }
        val details = api.get("/v1/training-sessions/${session.id}") { bearerAuth(ana) }.body<TrainingSessionDetails>()
        assertEquals(SportType.FUTSAL, details.sport)
        assertEquals(diagram, details.exercises.single().diagram)
    }
}
