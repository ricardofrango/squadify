package com.sportssoftw.squadcall.coach

import com.sportssoftw.squadcall.coach.domain.PlanLimits
import com.sportssoftw.squadcall.model.AddPlayersToAgeGroupRequest
import com.sportssoftw.squadcall.model.AgeGroupItemRequest
import com.sportssoftw.squadcall.model.CreateMatchEventRequest
import com.sportssoftw.squadcall.model.CreateMatchRequest
import com.sportssoftw.squadcall.model.CreateOpponentRequest
import com.sportssoftw.squadcall.model.CreatePlayer
import com.sportssoftw.squadcall.model.CreatePlayersRequest
import com.sportssoftw.squadcall.model.EventType
import com.sportssoftw.squadcall.model.FullStatsData
import com.sportssoftw.squadcall.model.ManageCallUpRequest
import com.sportssoftw.squadcall.model.MatchEvent
import com.sportssoftw.squadcall.model.MatchEventAdded
import com.sportssoftw.squadcall.model.MatchEventsState
import com.sportssoftw.squadcall.model.Match
import com.sportssoftw.squadcall.model.MatchScore
import com.sportssoftw.squadcall.model.MatchStatus
import com.sportssoftw.squadcall.model.MatchType
import com.sportssoftw.squadcall.model.MatchVenue
import com.sportssoftw.squadcall.model.Opponent
import com.sportssoftw.squadcall.model.Player
import com.sportssoftw.squadcall.model.SetUpSpaceRequest
import com.sportssoftw.squadcall.model.SpaceSetup
import com.sportssoftw.squadcall.model.SportType
import com.sportssoftw.squadcall.model.StartMatchRequest
import com.sportssoftw.squadcall.model.TeamSeasonRecord
import com.sportssoftw.squadcall.model.UpdateMatchStatusRequest
import io.ktor.client.call.body
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import kotlinx.datetime.LocalDate
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.time.Clock

// A game on the coach server, through the routes shared with the clubs server: scheduled, called up,
// kicked off, a goal, full time, then its season record and full stats. Someone from outside the space
// can't open it.
class CoachGameTest {

    @Test
    fun aGameFromSchedulingToStats() = testApplication {
        application { module() }
        val api = jsonClient()
        val owner = api.signUp()

        // 4-a-side, so four players make a line-up.
        val setup = api.post("/v1/space") {
            json(owner, SetUpSpaceRequest("Ana's team", SportType.FOOTBALL, AgeGroupItemRequest("Sub-12", 2015, 2015, teamSize = 4), "Sub-12 A"))
        }.body<SpaceSetup>()
        val spaceId = setup.space.id
        // More than one age group, staff or stats: on Pro.
        api.setPlan(spaceId, PlanLimits.PRO)
        val players = api.post("/v1/players") {
            json(owner, CreatePlayersRequest(spaceId, (1..4).map { CreatePlayer("Player", "$it", LocalDate(2015, 1, it)) }, ageGroupId = setup.ageGroup.id))
        }.body<List<Player>>()
        val ids = players.map { it.id }
        api.post("/v1/age-groups/${setup.ageGroup.id}/players") { json(owner, AddPlayersToAgeGroupRequest(ids)) }
        val opponent = api.post("/v1/opponents?clubId=$spaceId") { json(owner, CreateOpponentRequest("Benfica")) }.body<Opponent>()

        val scheduled = api.post("/v1/matches") {
            json(owner, CreateMatchRequest(setup.team.id, opponent.id, dateTime = Clock.System.now(), type = MatchType.FRIENDLY, venue = MatchVenue.HOME))
        }
        assertEquals(HttpStatusCode.Created, scheduled.status)
        val match = scheduled.body<Match>()

        assertEquals(HttpStatusCode.OK, api.post("/v1/matches/${match.id}/call-up") { json(owner, ManageCallUpRequest(ids)) }.status)
        assertEquals(
            HttpStatusCode.NoContent,
            api.post("/v1/matches/${match.id}/start") { json(owner, StartMatchRequest(ids, halfLengthMinutes = 20)) }.status
        )
        assertEquals(
            HttpStatusCode.Created,
            api.post("/v1/matches/${match.id}/events") { json(owner, CreateMatchEventRequest(EventType.GOAL, minute = 3, playerId = ids.first())) }.status
        )
        assertEquals(1, api.get("/v1/matches/${match.id}/events/score") { bearerAuth(owner) }.body<MatchScore>().ourScore)

        // With ?include=state a change answers with the events and the score after it (TECHNICAL_DECISIONS §94), so the
        // live screen doesn't read them again; without it, as before (an older app).
        val second = api.post("/v1/matches/${match.id}/events?include=state") {
            json(owner, CreateMatchEventRequest(EventType.GOAL, minute = 5, playerId = ids[1], assistPlayerId = ids[2]))
        }
        assertEquals(HttpStatusCode.Created, second.status)
        val added = second.body<MatchEventAdded>()
        assertEquals(2, added.score.ourScore)
        assertEquals(added.event.id, added.events.first { it.type == EventType.GOAL && it.minute == 5 }.id)
        // Both goals and the assist set up with the second, as the list gives them.
        assertEquals(api.get("/v1/matches/${match.id}/events") { bearerAuth(owner) }.body<List<MatchEvent>>().map { it.id }, added.events.map { it.id })
        assertEquals(3, added.events.size)

        val removed = api.delete("/v1/matches/${match.id}/events/${added.event.id}?include=state") { bearerAuth(owner) }
        assertEquals(HttpStatusCode.OK, removed.status)
        val afterRemoval = removed.body<MatchEventsState>()
        assertEquals(1, afterRemoval.score.ourScore)
        // The goal and its assist are gone together, the first goal stays.
        assertEquals(1, afterRemoval.events.size)
        assertEquals(1, api.get("/v1/matches/${match.id}/events/score") { bearerAuth(owner) }.body<MatchScore>().ourScore)

        // Deleting the other one without it: a bare 204 as always.
        assertEquals(HttpStatusCode.NoContent, api.delete("/v1/matches/${match.id}/events/${afterRemoval.events.single().id}") { bearerAuth(owner) }.status)
        assertEquals(0, api.get("/v1/matches/${match.id}/events/score") { bearerAuth(owner) }.body<MatchScore>().ourScore)
        assertEquals(
            HttpStatusCode.Created,
            api.post("/v1/matches/${match.id}/events") { json(owner, CreateMatchEventRequest(EventType.GOAL, minute = 3, playerId = ids.first())) }.status
        )
        assertEquals(
            HttpStatusCode.NoContent,
            api.patch("/v1/matches/${match.id}/status") { json(owner, UpdateMatchStatusRequest(MatchStatus.FINISHED)) }.status
        )

        assertEquals(match.id, api.get("/v1/matches?clubId=$spaceId") { bearerAuth(owner) }.body<List<Match>>().single().id)
        assertEquals(
            listOf(match.id),
            api.get("/v1/teams/${setup.team.id}/season-record") { bearerAuth(owner) }.body<TeamSeasonRecord>().matches.map { it.matchId }
        )
        // Full stats, with no trainings: the coach product has none.
        assertEquals(HttpStatusCode.OK, api.get("/v1/age-groups/${setup.ageGroup.id}/full-stats") { bearerAuth(owner) }.status)
        assertEquals(setup.ageGroup.id, api.get("/v1/teams/${setup.team.id}/full-stats") { bearerAuth(owner) }.body<FullStatsData>().ageGroupId)
        assertEquals(HttpStatusCode.OK, api.get("/v1/players/${ids.first()}/season-stats") { bearerAuth(owner) }.status)

        val outsider = api.signUp()
        assertEquals(HttpStatusCode.Forbidden, api.get("/v1/matches/${match.id}") { bearerAuth(outsider) }.status)
        assertEquals(HttpStatusCode.Forbidden, api.get("/v1/matches?clubId=$spaceId") { bearerAuth(outsider) }.status)
    }
}
