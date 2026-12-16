package com.sportssoftw.squadcall.coach

import com.sportssoftw.squadcall.coach.domain.PlanLimits
import com.sportssoftw.squadcall.model.AddPlayersToAgeGroupRequest
import com.sportssoftw.squadcall.model.AgeGroupItemRequest
import com.sportssoftw.squadcall.model.CreateMatchEventRequest
import com.sportssoftw.squadcall.model.CreateMatchRequest
import com.sportssoftw.squadcall.model.CreateOpponentRequest
import com.sportssoftw.squadcall.model.CreatePlayer
import com.sportssoftw.squadcall.model.CreatePlayersRequest
import com.sportssoftw.squadcall.model.ErrorResponse
import com.sportssoftw.squadcall.model.EventType
import com.sportssoftw.squadcall.model.ManageCallUpRequest
import com.sportssoftw.squadcall.model.Match
import com.sportssoftw.squadcall.model.MatchEvent
import com.sportssoftw.squadcall.model.MatchEventsState
import com.sportssoftw.squadcall.model.MatchType
import com.sportssoftw.squadcall.model.MatchVenue
import com.sportssoftw.squadcall.model.EditMatchEventRequest
import com.sportssoftw.squadcall.model.Opponent
import com.sportssoftw.squadcall.model.Player
import com.sportssoftw.squadcall.model.SetMatchMinuteRequest
import com.sportssoftw.squadcall.model.SetUpSpaceRequest
import com.sportssoftw.squadcall.model.SpaceSetup
import com.sportssoftw.squadcall.model.SportType
import com.sportssoftw.squadcall.model.StartMatchRequest
import com.sportssoftw.squadcall.model.SubstitutionClashKind
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import kotlinx.datetime.LocalDate
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.time.Clock

// Editing a logged goal through PATCH /v1/matches/{id}/events/{eventId}, shared with the clubs server: an
// allowed edit answers with the events after it (the assist follows); one that would make the game
// impossible answers 400 SUB_001 with the clash and changes nothing.
class CoachEditMatchEventTest {

    /** A live 4-a-side game, its clock at 10': A, K and two more started; B and C are on the bench. */
    private class LiveGame(val owner: String, val matchId: String, val a: String, val k: String, val b: String, val c: String)

    private suspend fun HttpClient.liveGame(): LiveGame {
        val owner = signUp()
        val setup = post("/v1/space") {
            json(owner, SetUpSpaceRequest("Ana's team", SportType.FOOTBALL, AgeGroupItemRequest("Sub-12", 2015, 2015, teamSize = 4), "Sub-12 A"))
        }.body<SpaceSetup>()
        val spaceId = setup.space.id
        setPlan(spaceId, PlanLimits.PRO)
        val ids = post("/v1/players") {
            json(owner, CreatePlayersRequest(spaceId, (1..6).map { CreatePlayer("Player", "$it", LocalDate(2015, 1, it)) }, ageGroupId = setup.ageGroup.id))
        }.body<List<Player>>().map { it.id }
        post("/v1/age-groups/${setup.ageGroup.id}/players") { json(owner, AddPlayersToAgeGroupRequest(ids)) }
        val opponent = post("/v1/opponents?clubId=$spaceId") { json(owner, CreateOpponentRequest("Benfica")) }.body<Opponent>()
        val match = post("/v1/matches") {
            json(owner, CreateMatchRequest(setup.team.id, opponent.id, dateTime = Clock.System.now(), type = MatchType.FRIENDLY, venue = MatchVenue.HOME))
        }.body<Match>()
        assertEquals(HttpStatusCode.OK, post("/v1/matches/${match.id}/call-up") { json(owner, ManageCallUpRequest(ids)) }.status)
        val starters = ids.take(4)
        assertEquals(HttpStatusCode.NoContent, post("/v1/matches/${match.id}/start") { json(owner, StartMatchRequest(starters, halfLengthMinutes = 20)) }.status)
        // The clock at 10', so the minutes below are inside the half being played.
        assertEquals(HttpStatusCode.NoContent, patch("/v1/matches/${match.id}/minute") { json(owner, SetMatchMinuteRequest(10)) }.status)
        return LiveGame(owner, match.id, a = ids[0], k = ids[1], b = ids[4], c = ids[5])
    }

    private suspend fun HttpClient.log(game: LiveGame, type: EventType, playerId: String, minute: Int, assistPlayerId: String? = null): MatchEvent {
        val response = post("/v1/matches/${game.matchId}/events") { json(game.owner, CreateMatchEventRequest(type, minute, playerId = playerId, assistPlayerId = assistPlayerId)) }
        assertEquals(HttpStatusCode.Created, response.status, response.bodyAsText())
        return response.body<MatchEvent>()
    }

    @Test
    fun aGoalIsEditedOverHttpAndItsAssistFollows() = testApplication {
        application { module() }
        val api = jsonClient()
        val game = api.liveGame()
        val goal = api.log(game, EventType.GOAL, game.a, 5, assistPlayerId = game.k)

        val response = api.patch("/v1/matches/${game.matchId}/events/${goal.id}") {
            json(game.owner, EditMatchEventRequest(minute = 8, period = 1, playerId = game.k, assistPlayerId = game.a))
        }

        assertEquals(HttpStatusCode.OK, response.status, response.bodyAsText())
        val state = response.body<MatchEventsState>()
        val edited = state.events.single { it.id == goal.id }
        assertEquals(listOf(8, game.k), listOf(edited.minute, edited.playerId))
        val assist = state.events.single { it.type == EventType.ASSIST }
        assertEquals(listOf(8, game.a, goal.id), listOf(assist.minute, assist.playerId, assist.relatedEventId))
        assertEquals(1, state.score.ourScore)
        // Saved: the events list reads the same.
        val listed = api.get("/v1/matches/${game.matchId}/events") { bearerAuth(game.owner) }.body<List<MatchEvent>>()
        assertEquals(8, listed.single { it.id == goal.id }.minute)
        assertEquals(game.a, listed.single { it.type == EventType.ASSIST }.playerId)
    }

    @Test
    fun aRefusedEditAnswers400WithTheClashAndChangesNothing() = testApplication {
        application { module() }
        val api = jsonClient()
        val game = api.liveGame()
        api.log(game, EventType.SUBSTITUTION_OUT, game.a, 5)
        api.log(game, EventType.SUBSTITUTION_IN, game.b, 5)
        val goal = api.log(game, EventType.GOAL, game.k, 8)

        // A went off at 5': A can't score at 8'.
        val response = api.patch("/v1/matches/${game.matchId}/events/${goal.id}") {
            json(game.owner, EditMatchEventRequest(minute = 8, period = 1, playerId = game.a))
        }

        assertEquals(HttpStatusCode.BadRequest, response.status)
        val error = response.body<ErrorResponse>()
        assertEquals("SUB_001", error.code)
        assertEquals(SubstitutionClashKind.EVENT_PLAYER_NOT_ON_PITCH, error.substitutionClash?.kind)
        assertEquals(game.a, error.substitutionClash?.playerId)
        val listed = api.get("/v1/matches/${game.matchId}/events") { bearerAuth(game.owner) }.body<List<MatchEvent>>()
        assertEquals(game.k, listed.single { it.id == goal.id }.playerId)
    }
}
