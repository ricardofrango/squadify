package com.sportssoftw.squadcall.coach

import com.sportssoftw.squadcall.model.AddPlayersToAgeGroupRequest
import com.sportssoftw.squadcall.model.AgeGroupItemRequest
import com.sportssoftw.squadcall.model.CreateMatchRequest
import com.sportssoftw.squadcall.model.CreateOpponentRequest
import com.sportssoftw.squadcall.model.CreatePlayer
import com.sportssoftw.squadcall.model.CreatePlayersRequest
import com.sportssoftw.squadcall.model.ManageCallUpRequest
import com.sportssoftw.squadcall.model.Match
import com.sportssoftw.squadcall.model.MatchDetails
import com.sportssoftw.squadcall.model.MatchType
import com.sportssoftw.squadcall.model.MatchVenue
import com.sportssoftw.squadcall.model.Opponent
import com.sportssoftw.squadcall.model.Player
import com.sportssoftw.squadcall.model.SetMatchLineupRequest
import com.sportssoftw.squadcall.model.SetUpSpaceRequest
import com.sportssoftw.squadcall.model.SpaceSetup
import com.sportssoftw.squadcall.model.SportType
import com.sportssoftw.squadcall.model.formationText
import com.sportssoftw.squadcall.model.matchFormation
import io.ktor.client.call.body
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import kotlinx.datetime.LocalDate
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Clock

// Saving the call-up without a starter drops that player's row, and the row is what holds the pitch
// slot, so the starter also leaves the starting team.
class CoachCallUpStarterTest {

    @Test
    fun aStarterLeftOutOfTheCallUpLeavesTheStartingTeam() = testApplication {
        application { module() }
        val api = jsonClient()
        val owner = api.signUp()

        val setup = api.post("/v1/space") {
            json(owner, SetUpSpaceRequest("Ana's team", SportType.FOOTBALL, AgeGroupItemRequest("Sub-12", 2015, 2015, teamSize = 4), "Sub-12 A"))
        }.body<SpaceSetup>()
        val spaceId = setup.space.id
        val players = api.post("/v1/players") {
            json(owner, CreatePlayersRequest(spaceId, (1..5).map { CreatePlayer("Player", "$it", LocalDate(2015, 1, it)) }, ageGroupId = setup.ageGroup.id))
        }.body<List<Player>>()
        val ids = players.map { it.id }
        api.post("/v1/age-groups/${setup.ageGroup.id}/players") { json(owner, AddPlayersToAgeGroupRequest(ids)) }
        val opponent = api.post("/v1/opponents?clubId=$spaceId") { json(owner, CreateOpponentRequest("Benfica")) }.body<Opponent>()
        val match = api.post("/v1/matches") {
            json(owner, CreateMatchRequest(setup.team.id, opponent.id, dateTime = Clock.System.now(), type = MatchType.FRIENDLY, venue = MatchVenue.HOME))
        }.body<Match>()

        assertEquals(HttpStatusCode.OK, api.post("/v1/matches/${match.id}/call-up") { json(owner, ManageCallUpRequest(ids)) }.status)
        val lineup = SetMatchLineupRequest(matchFormation(null, 4).formationText(), mapOf(0 to ids[0], 1 to ids[1], 2 to ids[2], 3 to ids[3]))
        assertEquals(HttpStatusCode.OK, api.put("/v1/matches/${match.id}/lineup") { json(owner, lineup) }.status)

        val before = api.get("/v1/matches/${match.id}") { bearerAuth(owner) }.body<MatchDetails>()
        assertEquals(setOf(0, 1, 2, 3), before.callUps.mapNotNull { it.callUp.pitchSlot }.toSet())

        val keep = listOf(ids[0], ids[2], ids[3], ids[4])
        assertEquals(HttpStatusCode.OK, api.post("/v1/matches/${match.id}/call-up") { json(owner, ManageCallUpRequest(keep)) }.status)

        val after = api.get("/v1/matches/${match.id}") { bearerAuth(owner) }.body<MatchDetails>()
        assertEquals(false, after.callUps.any { it.callUp.playerId == ids[1] })
        assertEquals(setOf(0, 2, 3), after.callUps.mapNotNull { it.callUp.pitchSlot }.toSet())
        assertNull(after.callUps.single { it.callUp.playerId == ids[4] }.callUp.pitchSlot)
    }
}
