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
import com.sportssoftw.squadcall.model.MoveSubstitutionRequest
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

// Moving a logged substitution's minute through PATCH /v1/matches/{id}/substitutions, shared with the
// clubs server: allowed moves answer with the events after them; a move that would make the game
// impossible answers 400 SUB_001 with the clash.
class CoachSubstitutionMoveTest {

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

    private suspend fun HttpClient.log(game: LiveGame, type: EventType, playerId: String, minute: Int): MatchEvent {
        val response = post("/v1/matches/${game.matchId}/events") { json(game.owner, CreateMatchEventRequest(type, minute, playerId = playerId)) }
        assertEquals(HttpStatusCode.Created, response.status, response.bodyAsText())
        return response.body<MatchEvent>()
    }

    @Test
    fun aSubstitutionsMinuteIsChangedOverHttp() = testApplication {
        application { module() }
        val api = jsonClient()
        val game = api.liveGame()
        val out = api.log(game, EventType.SUBSTITUTION_OUT, game.a, 5)
        val into = api.log(game, EventType.SUBSTITUTION_IN, game.b, 5)

        val response = api.patch("/v1/matches/${game.matchId}/substitutions") {
            json(game.owner, MoveSubstitutionRequest(out.id, into.id, minute = 0, period = 1))
        }

        assertEquals(HttpStatusCode.OK, response.status, response.bodyAsText())
        val state = response.body<MatchEventsState>()
        listOf(out.id, into.id).forEach { id ->
            val moved = state.events.single { it.id == id }
            assertEquals(0, moved.minute)
            assertEquals(1, moved.period)
        }
        // Saved: the events list reads the same.
        val listed = api.get("/v1/matches/${game.matchId}/events") { bearerAuth(game.owner) }.body<List<MatchEvent>>()
        assertEquals(listOf(0, 0), listed.filter { it.id == out.id || it.id == into.id }.map { it.minute })
    }

    @Test
    fun aRefusedMoveAnswers400WithTheClash() = testApplication {
        application { module() }
        val api = jsonClient()
        val game = api.liveGame()
        api.log(game, EventType.SUBSTITUTION_OUT, game.a, 5)
        api.log(game, EventType.SUBSTITUTION_IN, game.b, 5)
        val bOut = api.log(game, EventType.SUBSTITUTION_OUT, game.b, 8)
        val cIn = api.log(game, EventType.SUBSTITUTION_IN, game.c, 8)

        // B can't go off at 4': B only comes on at 5'.
        val response = api.patch("/v1/matches/${game.matchId}/substitutions") {
            json(game.owner, MoveSubstitutionRequest(bOut.id, cIn.id, minute = 4, period = 1))
        }

        assertEquals(HttpStatusCode.BadRequest, response.status)
        val error = response.body<ErrorResponse>()
        assertEquals("SUB_001", error.code)
        assertEquals(SubstitutionClashKind.OUT_PLAYER_NOT_ON_PITCH, error.substitutionClash?.kind)
        // Nothing moved.
        val listed = api.get("/v1/matches/${game.matchId}/events") { bearerAuth(game.owner) }.body<List<MatchEvent>>()
        assertEquals(8, listed.single { it.id == bOut.id }.minute)
        assertEquals(8, listed.single { it.id == cIn.id }.minute)
    }

    // Removing a substitution through DELETE /v1/matches/{id}/events/{eventId}: one call takes both
    // records, and a removal that later substitutions depend on answers 400 SUB_001 and deletes nothing.
    private suspend fun HttpClient.chain(game: LiveGame): List<MatchEvent> = listOf(
        // A->B 2', B->C 4', D->B 6'
        log(game, EventType.SUBSTITUTION_OUT, game.a, 2), log(game, EventType.SUBSTITUTION_IN, game.b, 2),
        log(game, EventType.SUBSTITUTION_OUT, game.b, 4), log(game, EventType.SUBSTITUTION_IN, game.c, 4),
        log(game, EventType.SUBSTITUTION_OUT, game.k, 6), log(game, EventType.SUBSTITUTION_IN, game.b, 6)
    )

    @Test
    fun removingASubstitutionThatLaterOnesDependOnAnswers400AndDeletesNothing() = testApplication {
        application { module() }
        val api = jsonClient()
        val game = api.liveGame()
        val events = api.chain(game)

        val response = api.delete("/v1/matches/${game.matchId}/events/${events[2].id}?include=state") { bearerAuth(game.owner) }

        assertEquals(HttpStatusCode.BadRequest, response.status)
        val error = response.body<ErrorResponse>()
        assertEquals("SUB_001", error.code)
        assertEquals(SubstitutionClashKind.IN_PLAYER_ALREADY_ON_PITCH, error.substitutionClash?.kind)
        assertEquals(events[5].id, error.substitutionClash?.eventId)
        val listed = api.get("/v1/matches/${game.matchId}/events") { bearerAuth(game.owner) }.body<List<MatchEvent>>()
        assertEquals(events.map { it.id }.toSet(), listed.map { it.id }.toSet())
    }

    @Test
    fun oneDeleteRemovesBothRecordsOfAValidSubstitution() = testApplication {
        application { module() }
        val api = jsonClient()
        val game = api.liveGame()
        val events = api.chain(game)

        // The last substitution (D->B), through its IN record.
        val response = api.delete("/v1/matches/${game.matchId}/events/${events[5].id}") { bearerAuth(game.owner) }

        assertEquals(HttpStatusCode.NoContent, response.status, response.bodyAsText())
        val listed = api.get("/v1/matches/${game.matchId}/events") { bearerAuth(game.owner) }.body<List<MatchEvent>>()
        assertEquals(events.take(4).map { it.id }.toSet(), listed.map { it.id }.toSet())
    }
}
