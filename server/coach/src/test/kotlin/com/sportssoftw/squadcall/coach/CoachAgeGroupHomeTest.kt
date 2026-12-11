package com.sportssoftw.squadcall.coach

import com.sportssoftw.squadcall.coach.domain.PlanLimits
import com.sportssoftw.squadcall.model.AddAgeGroupsRequest
import com.sportssoftw.squadcall.model.AddPlayersToAgeGroupRequest
import com.sportssoftw.squadcall.model.AddedAgeGroups
import com.sportssoftw.squadcall.model.AgeGroupHome
import com.sportssoftw.squadcall.model.AgeGroupItemRequest
import com.sportssoftw.squadcall.model.ClubHomeAlertType
import com.sportssoftw.squadcall.model.CreateMatchRequest
import com.sportssoftw.squadcall.model.CreateOpponentRequest
import com.sportssoftw.squadcall.model.CreatePlayer
import com.sportssoftw.squadcall.model.CreatePlayersRequest
import com.sportssoftw.squadcall.model.ManageCallUpRequest
import com.sportssoftw.squadcall.model.Match
import com.sportssoftw.squadcall.model.MatchType
import com.sportssoftw.squadcall.model.MatchVenue
import com.sportssoftw.squadcall.model.NewAgeGroup
import com.sportssoftw.squadcall.model.Opponent
import com.sportssoftw.squadcall.model.Player
import com.sportssoftw.squadcall.model.SetUpSpaceRequest
import com.sportssoftw.squadcall.model.SpaceAgeGroups
import com.sportssoftw.squadcall.model.SpaceSetup
import com.sportssoftw.squadcall.model.SportType
import io.ktor.client.call.body
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import kotlinx.datetime.LocalDate
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days

// The age group Home's open items (GET /age-groups/{id}/home) and their count on the spaces list.
class CoachAgeGroupHomeTest {

    @Test
    fun aGameSoonWithNoCallUpIsOpenUntilTheCallUpIsSent() = testApplication {
        application { module() }
        val api = jsonClient()
        val owner = api.signUp()

        val setup = api.post("/v1/space") {
            json(owner, SetUpSpaceRequest("Ana's team", SportType.FOOTBALL, AgeGroupItemRequest("Sub-12", 2015, 2015, teamSize = 4), "Sub-12 A"))
        }.body<SpaceSetup>()
        val spaceId = setup.space.id
        val ageGroupId = setup.ageGroup.id
        val players = api.post("/v1/players") {
            json(owner, CreatePlayersRequest(spaceId, (1..4).map { CreatePlayer("Player", "$it", LocalDate(2015, 1, it)) }, ageGroupId = ageGroupId))
        }.body<List<Player>>()
        api.post("/v1/age-groups/$ageGroupId/players") { json(owner, AddPlayersToAgeGroupRequest(players.map { it.id })) }
        val opponent = api.post("/v1/opponents?clubId=$spaceId") { json(owner, CreateOpponentRequest("Benfica")) }.body<Opponent>()

        suspend fun home() = api.get("/v1/age-groups/$ageGroupId/home") { bearerAuth(owner) }.body<AgeGroupHome>()
        suspend fun listed() = api.get("/v1/spaces") { bearerAuth(owner) }.body<List<SpaceAgeGroups>>()
            .single { it.space.id == spaceId }.items.single { it.ageGroup.id == ageGroupId }.openItems

        assertEquals(emptyList(), home().alerts)
        assertEquals(0, listed())

        val match = api.post("/v1/matches") {
            json(owner, CreateMatchRequest(setup.team.id, opponent.id, dateTime = Clock.System.now().plus(2.days), type = MatchType.FRIENDLY, venue = MatchVenue.HOME))
        }.body<Match>()

        val open = home().alerts
        assertEquals(listOf(ClubHomeAlertType.CALLUPS_UNSENT), open.map { it.type })
        assertEquals(listOf(match.id), open.single().matches.map { it.matchId })
        // A space's owner coaches every age group: never a "needs a coach" item.
        assertEquals(false, open.any { it.type == ClubHomeAlertType.AGE_GROUP_NEEDS_COACH })
        assertEquals(1, listed())

        assertEquals(HttpStatusCode.OK, api.post("/v1/matches/${match.id}/call-up") { json(owner, ManageCallUpRequest(players.map { it.id })) }.status)
        assertEquals(emptyList(), home().alerts)
        assertEquals(0, listed())
    }

    @Test
    fun theSpacesListCountsEachAgeGroupsOwnItems() = testApplication {
        // The list reads the space's teams and games once for every age group (TECHNICAL_DECISIONS §94):
        // each still counts only its own.
        application { module() }
        val api = jsonClient()
        val owner = api.signUp()
        val setup = api.post("/v1/space") {
            json(owner, SetUpSpaceRequest("Ana's team", SportType.FOOTBALL, AgeGroupItemRequest("Sub-12", 2015, 2015, teamSize = 4), "Sub-12 A"))
        }.body<SpaceSetup>()
        val spaceId = setup.space.id
        api.setPlan(spaceId, PlanLimits.PRO)
        val sub14 = api.post("/v1/space/age-groups") { json(owner, AddAgeGroupsRequest("Povoense", listOf(NewAgeGroup("Sub 14", 2013, 2013)))) }
            .body<AddedAgeGroups>().ageGroups.single()
        val opponent = api.post("/v1/opponents?clubId=$spaceId") { json(owner, CreateOpponentRequest("Benfica")) }.body<Opponent>()
        api.post("/v1/matches") {
            json(owner, CreateMatchRequest(setup.team.id, opponent.id, dateTime = Clock.System.now().plus(2.days), type = MatchType.FRIENDLY, venue = MatchVenue.HOME))
        }

        val listed = api.get("/v1/spaces") { bearerAuth(owner) }.body<List<SpaceAgeGroups>>().single { it.space.id == spaceId }
        assertEquals(1, listed.items.single { it.ageGroup.id == setup.ageGroup.id }.openItems)
        assertEquals(0, listed.items.single { it.ageGroup.id == sub14.id }.openItems)
        assertEquals("Benfica", listed.items.single { it.ageGroup.id == setup.ageGroup.id }.nextMatch?.opponentName)
        assertEquals(null, listed.items.single { it.ageGroup.id == sub14.id }.nextMatch)
        assertEquals(1, listed.opponents)
    }

    @Test
    fun someoneOutsideTheSpaceCantSeeTheAgeGroupHome() = testApplication {
        application { module() }
        val api = jsonClient()
        val owner = api.signUp()
        val stranger = api.signUp()
        val setup = api.post("/v1/space") {
            json(owner, SetUpSpaceRequest("Ana's team", SportType.FOOTBALL, AgeGroupItemRequest("Sub-12", 2015, 2015, teamSize = 4), "Sub-12 A"))
        }.body<SpaceSetup>()

        assertEquals(HttpStatusCode.Forbidden, api.get("/v1/age-groups/${setup.ageGroup.id}/home") { bearerAuth(stranger) }.status)
    }
}
