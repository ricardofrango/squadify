package com.sportssoftw.squadcall.coach

import com.sportssoftw.squadcall.coach.domain.PlanLimits
import com.sportssoftw.squadcall.coach.domain.CoachSeasons
import com.sportssoftw.squadcall.model.AddPlayersToAgeGroupRequest
import com.sportssoftw.squadcall.model.AgeGroup
import com.sportssoftw.squadcall.model.ErrorResponse
import com.sportssoftw.squadcall.model.NewAgeGroup
import com.sportssoftw.squadcall.model.AddedAgeGroups
import com.sportssoftw.squadcall.model.AddAgeGroupsRequest
import com.sportssoftw.squadcall.model.AgeGroupDetails
import com.sportssoftw.squadcall.model.AgeGroupItemRequest
import com.sportssoftw.squadcall.model.CreateAgeGroupsRequest
import com.sportssoftw.squadcall.model.CreateMatchRequest
import com.sportssoftw.squadcall.model.CreateOpponentRequest
import com.sportssoftw.squadcall.model.MatchType
import com.sportssoftw.squadcall.model.MatchVenue
import com.sportssoftw.squadcall.model.Opponent
import com.sportssoftw.squadcall.model.CreatePlayer
import com.sportssoftw.squadcall.model.CreatePlayersRequest
import com.sportssoftw.squadcall.model.Player
import com.sportssoftw.squadcall.model.PlayerProfile
import com.sportssoftw.squadcall.model.SetUpSpaceRequest
import com.sportssoftw.squadcall.model.SpaceAgeGroups
import com.sportssoftw.squadcall.model.SpaceDetails
import com.sportssoftw.squadcall.model.SpaceSetup
import com.sportssoftw.squadcall.model.SportType
import io.ktor.client.call.body
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days

// The coach's space end to end, on the coach database: the first setup, the season picked by itself,
// the structure routes on the coach's policy, and someone from outside the space refused.
class CoachSpaceTest {

    @Test
    fun firstSetupThenTheStructure() = testApplication {
        application { module() }
        val api = jsonClient()
        val owner = api.signUp()

        assertTrue(api.get("/v1/spaces") { bearerAuth(owner) }.body<List<SpaceAgeGroups>>().isEmpty())

        val setUp = api.post("/v1/space") {
            json(owner, SetUpSpaceRequest("Ana's team", SportType.FOOTBALL, AgeGroupItemRequest("Sub-12", 2015, 2015, teamSize = 7), "Sub-12 A"))
        }
        assertEquals(HttpStatusCode.Created, setUp.status)
        val setup = setUp.body<SpaceSetup>()
        val (start, end) = CoachSeasons.datesAround(Clock.System.todayIn(TimeZone.UTC))
        assertEquals(start to end, setup.season.startDate to setup.season.endDate)
        assertEquals(7, setup.team.teamSize)
        val spaceId = setup.space.id
        // More than one age group: on Pro.
        api.setPlan(spaceId, PlanLimits.PRO)

        // One space of their own.
        assertEquals(
            HttpStatusCode.Conflict,
            api.post("/v1/space") { json(owner, SetUpSpaceRequest("Again", SportType.FOOTBALL, AgeGroupItemRequest("Sub-10", 2017, 2017), "A")) }.status
        )
        assertTrue(api.get("/v1/spaces") { bearerAuth(owner) }.body<List<SpaceAgeGroups>>().single().isOwner)

        // A second age group, with no season given: the current one.
        val created = api.post("/v1/age-groups") {
            json(owner, CreateAgeGroupsRequest(spaceId, items = listOf(AgeGroupItemRequest("Sub-14", 2013, 2013))))
        }
        assertEquals(HttpStatusCode.Created, created.status)
        assertEquals(setup.season.id, created.body<List<AgeGroup>>().single().seasonId)

        val details = api.get("/v1/age-groups/${setup.ageGroup.id}/details") { bearerAuth(owner) }.body<AgeGroupDetails>()
        assertTrue(details.canCreateTeam && details.canAddStaff && details.canAssignPlayersToAgeGroup)

        // A player, into the pool, and their profile (no parent accounts here).
        val player = api.post("/v1/players") {
            json(owner, CreatePlayersRequest(spaceId, listOf(CreatePlayer("Rui", "Costa", LocalDate(2015, 4, 2))), ageGroupId = setup.ageGroup.id))
        }.body<List<Player>>().single()
        assertEquals(
            HttpStatusCode.Created,
            api.post("/v1/age-groups/${setup.ageGroup.id}/players") { json(owner, AddPlayersToAgeGroupRequest(listOf(player.id))) }.status
        )
        assertEquals(0, api.get("/v1/players/${player.id}") { bearerAuth(owner) }.body<PlayerProfile>().guardiansLinked)

        // The coach app's way: created straight into the age group, born in its year or later only.
        val straightIn = api.post("/v1/players") {
            json(owner, CreatePlayersRequest(spaceId, listOf(CreatePlayer("Tiago", "Sousa", LocalDate(2016, 2, 3))), ageGroupId = setup.ageGroup.id, addToAgeGroup = true))
        }
        assertEquals(HttpStatusCode.Created, straightIn.status)
        val tiago = straightIn.body<List<Player>>().single()
        val tooOld = api.post("/v1/players") {
            json(owner, CreatePlayersRequest(spaceId, listOf(CreatePlayer("Old", "Er", LocalDate(2014, 12, 31))), ageGroupId = setup.ageGroup.id, addToAgeGroup = true))
        }
        assertEquals(HttpStatusCode.BadRequest, tooOld.status)
        val pool = api.get("/v1/age-groups/${setup.ageGroup.id}/details") { bearerAuth(owner) }.body<AgeGroupDetails>().players.map { it.id }
        assertEquals(setOf(player.id, tiago.id), pool.toSet())

        // Emails would be invites, which the coach product doesn't have.
        val withEmail = api.post("/v1/players") {
            json(owner, CreatePlayersRequest(spaceId, listOf(CreatePlayer("Rita", "Lopes", LocalDate(2015, 1, 9), email = "rita@example.com"))))
        }
        assertEquals(HttpStatusCode.BadRequest, withEmail.status)

        assertEquals(
            HttpStatusCode.Created,
            api.post("/v1/opponents?clubId=$spaceId") { json(owner, CreateOpponentRequest("Benfica")) }.status
        )
        // The space's details: its age groups with their teams, the season; the opponents counted on /spaces.
        val spaceDetails = api.get("/v1/spaces/$spaceId") { bearerAuth(owner) }.body<SpaceDetails>()
        assertTrue(spaceDetails.isOwner)
        assertEquals(setup.season.name, spaceDetails.seasonName)
        assertEquals(listOf("Sub-12 A"), spaceDetails.ageGroups.single { it.ageGroup.id == setup.ageGroup.id }.teams)
        assertEquals(1, api.get("/v1/spaces") { bearerAuth(owner) }.body<List<SpaceAgeGroups>>().single().opponents)

        assertEquals(HttpStatusCode.NoContent, api.delete("/v1/teams/${setup.team.id}") { bearerAuth(owner) }.status)

        // Someone outside the space sees and creates nothing in it.
        val outsider = api.signUp()
        assertEquals(HttpStatusCode.Forbidden, api.get("/v1/age-groups/${setup.ageGroup.id}/details") { bearerAuth(outsider) }.status)
        assertEquals(HttpStatusCode.Forbidden, api.get("/v1/age-groups?clubId=$spaceId") { bearerAuth(outsider) }.status)
        assertEquals(
            HttpStatusCode.Forbidden,
            api.post("/v1/age-groups") { json(outsider, CreateAgeGroupsRequest(spaceId, items = listOf(AgeGroupItemRequest("Sub-16", 2011, 2011)))) }.status
        )
        assertTrue(api.get("/v1/spaces") { bearerAuth(outsider) }.body<List<SpaceAgeGroups>>().isEmpty())
        assertEquals(HttpStatusCode.Forbidden, api.get("/v1/spaces/$spaceId") { bearerAuth(outsider) }.status)
    }

    @Test
    fun anUnknownSportSizeIsRefusedAndNothingIsCreated() = testApplication {
        application { module() }
        val api = jsonClient()
        val owner = api.signUp()
        val refused = api.post("/v1/space") {
            json(owner, SetUpSpaceRequest("Futsal", SportType.FUTSAL, AgeGroupItemRequest("Sub-12", 2015, 2015, teamSize = 7), "A"))
        }
        assertEquals(HttpStatusCode.BadRequest, refused.status)
        assertTrue(api.get("/v1/spaces") { bearerAuth(owner) }.body<List<SpaceAgeGroups>>().isEmpty())
    }

    @Test
    fun theWizardMakesTheSpaceAndNamesAgeGroupsAndTeamsAfterTheClub() = testApplication {
        application { module() }
        val api = jsonClient()
        val coach = api.signUp()

        // No space yet: the first age groups make it, with three teams.
        val first = api.post("/v1/space/age-groups") {
            json(coach, AddAgeGroupsRequest("Povoense", listOf(NewAgeGroup("Sub 11", 2016, 2016, teamSize = 7, teams = 3)), spaceName = "Espaço de Ana Coach", sport = SportType.FOOTBALL))
        }
        assertEquals(HttpStatusCode.Created, first.status)
        val added = first.body<AddedAgeGroups>()
        assertEquals("Espaço de Ana Coach", added.space.name)
        assertEquals(listOf("Povoense - Sub 11"), added.ageGroups.map { it.name })
        assertEquals(3, added.teams)
        val spaceId = added.space.id
        val details = api.get("/v1/spaces/$spaceId") { bearerAuth(coach) }.body<SpaceDetails>()
        assertEquals(listOf("A", "B", "C"), details.ageGroups.single().teams)

        // Free has one age group a season.
        val overFree = api.post("/v1/space/age-groups") { json(coach, AddAgeGroupsRequest("Povoense", listOf(NewAgeGroup("Sub 12", 2015, 2015)))) }
        assertEquals(HttpStatusCode.Forbidden, overFree.status)
        assertEquals("PLAN_001", overFree.body<ErrorResponse>().code)
        api.setPlan(spaceId, PlanLimits.PRO)

        // Another club may have the same birth years; the same club may not.
        assertEquals(
            HttpStatusCode.Created,
            api.post("/v1/space/age-groups") { json(coach, AddAgeGroupsRequest("CF Santa Iria", listOf(NewAgeGroup("Sub 11", 2016, 2016)))) }.status
        )
        assertEquals(
            HttpStatusCode.Conflict,
            api.post("/v1/space/age-groups") { json(coach, AddAgeGroupsRequest("povoense", listOf(NewAgeGroup("Sub 11", 2016, 2016)))) }.status
        )
        assertEquals(
            HttpStatusCode.BadRequest,
            api.post("/v1/space/age-groups") { json(coach, AddAgeGroupsRequest("Povoense - B", listOf(NewAgeGroup("Sub 13", 2014, 2014)))) }.status
        )
        assertEquals(2, api.get("/v1/spaces/$spaceId") { bearerAuth(coach) }.body<SpaceDetails>().ageGroups.size)
    }

    @Test
    fun spacesListEachAgeGroupsTeamsNextGameAndLock() = testApplication {
        application { module() }
        val api = jsonClient()
        val owner = api.signUp()
        val setup = api.post("/v1/space") {
            json(owner, SetUpSpaceRequest("Ana's team", SportType.FOOTBALL, AgeGroupItemRequest("Sub-12", 2015, 2015, teamSize = 7), "Sub-12 A"))
        }.body<SpaceSetup>()
        val opponent = api.post("/v1/opponents?clubId=${setup.space.id}") { json(owner, CreateOpponentRequest("Loures")) }.body<Opponent>()
        api.post("/v1/matches") {
            json(owner, CreateMatchRequest(setup.team.id, opponent.id, dateTime = Clock.System.now() + 3.days, type = MatchType.FRIENDLY, venue = MatchVenue.HOME))
        }

        val own = api.get("/v1/spaces") { bearerAuth(owner) }.body<List<SpaceAgeGroups>>().single()
        val item = own.items.single()
        assertEquals(listOf("Sub-12 A"), item.teams)
        assertEquals("Loures", item.nextMatch?.opponentName)
        assertEquals(false, item.locked)
        assertEquals(own.ageGroups.map { it.id }, own.items.map { it.ageGroup.id })
    }
}
