package com.sportssoftw.squadcall.coach

import com.sportssoftw.squadcall.coach.domain.PlanLimits
import com.sportssoftw.squadcall.model.AgeGroup
import com.sportssoftw.squadcall.model.AgeGroupDetails
import com.sportssoftw.squadcall.model.AgeGroupItemRequest
import com.sportssoftw.squadcall.model.CoachSpace
import com.sportssoftw.squadcall.model.CreateStaffInviteRequest
import com.sportssoftw.squadcall.model.CreateAgeGroupsRequest
import com.sportssoftw.squadcall.model.SetUpSpaceRequest
import com.sportssoftw.squadcall.model.SpaceAgeGroups
import com.sportssoftw.squadcall.model.SpaceSetup
import com.sportssoftw.squadcall.model.SportType
import com.sportssoftw.squadcall.model.StaffInvite
import com.sportssoftw.squadcall.model.StaffInvitesSummary
import io.ktor.client.call.body
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

// Staff on the coach server end to end: the owner shares a code for one age group, someone uses it
// and becomes staff there only, the code can't be used twice, and the owner can take them off. A coach
// owns one space at most and can be staff in any number of others.
class CoachStaffTest {

    @Test
    fun anInviteCodeBringsSomeoneOntoOneAgeGroup() = testApplication {
        application { module() }
        val api = jsonClient()
        val owner = api.signUp()
        val setup = api.post("/v1/space") {
            json(owner, SetUpSpaceRequest("Ana's team", SportType.FOOTBALL, AgeGroupItemRequest("Sub-12", 2015, 2015), "Sub-12 A"))
        }.body<SpaceSetup>()
        val spaceId = setup.space.id
        // Staff and more than one age group: on Pro.
        api.setPlan(spaceId, PlanLimits.PRO)
        val sub14 = api.post("/v1/age-groups") {
            json(owner, CreateAgeGroupsRequest(spaceId, items = listOf(AgeGroupItemRequest("Sub-14", 2013, 2013))))
        }.body<List<AgeGroup>>().single()

        val invite = api.post("/v1/age-groups/${setup.ageGroup.id}/invites") { bearerAuth(owner) }.body<StaffInvite>()
        assertTrue(Regex("[A-Z2-9]{3}-[A-Z2-9]{3}").matches(invite.code))
        assertEquals(listOf(invite.code), api.get("/v1/age-groups/${setup.ageGroup.id}/invites") { bearerAuth(owner) }.body<List<StaffInvite>>().map { it.code })

        // Typed in lower case without the dash still works.
        val joao = api.signUp()
        val joined = api.post("/v1/invites/${invite.code.replace("-", "").lowercase()}/accept") { bearerAuth(joao) }
        assertEquals(HttpStatusCode.OK, joined.status)
        assertFalse(joined.body<CoachSpace>().isOwner)
        assertTrue(api.get("/v1/age-groups/${setup.ageGroup.id}/invites") { bearerAuth(owner) }.body<List<StaffInvite>>().isEmpty())

        // João sees Sub-12 only, manages it, and can't create age groups or invite.
        assertEquals(listOf(setup.ageGroup.id), api.get("/v1/age-groups?clubId=$spaceId") { bearerAuth(joao) }.body<List<AgeGroup>>().map { it.id })
        val details = api.get("/v1/age-groups/${setup.ageGroup.id}/details") { bearerAuth(joao) }.body<AgeGroupDetails>()
        assertTrue(details.canCreateTeam && !details.canAddStaff)
        assertEquals(HttpStatusCode.Forbidden, api.get("/v1/age-groups/${sub14.id}/details") { bearerAuth(joao) }.status)
        assertEquals(
            HttpStatusCode.Forbidden,
            api.post("/v1/age-groups") { json(joao, CreateAgeGroupsRequest(spaceId, items = listOf(AgeGroupItemRequest("Sub-16", 2011, 2011)))) }.status
        )
        assertEquals(HttpStatusCode.Forbidden, api.post("/v1/age-groups/${setup.ageGroup.id}/invites") { bearerAuth(joao) }.status)

        // Single-use, and the owner doesn't need one.
        val other = api.signUp()
        assertEquals(HttpStatusCode.Conflict, api.post("/v1/invites/${invite.code}/accept") { bearerAuth(other) }.status)
        val second = api.post("/v1/age-groups/${sub14.id}/invites") { bearerAuth(owner) }.body<StaffInvite>()
        assertEquals(HttpStatusCode.Conflict, api.post("/v1/invites/${second.code}/accept") { bearerAuth(owner) }.status)

        // A second age group for João, then off both: out of the space.
        assertEquals(HttpStatusCode.OK, api.post("/v1/invites/${second.code}/accept") { bearerAuth(joao) }.status)
        val joaoId = api.get("/v1/age-groups/${sub14.id}/details") { bearerAuth(owner) }.body<AgeGroupDetails>().staff.single().userId
        assertEquals(HttpStatusCode.NoContent, api.delete("/v1/age-groups/${sub14.id}/staff/$joaoId") { bearerAuth(owner) }.status)
        assertEquals(listOf(spaceId), api.get("/v1/spaces") { bearerAuth(joao) }.body<List<SpaceAgeGroups>>().map { it.space.id })
        assertEquals(HttpStatusCode.NoContent, api.delete("/v1/age-groups/${setup.ageGroup.id}/staff/$joaoId") { bearerAuth(owner) }.status)
        assertTrue(api.get("/v1/spaces") { bearerAuth(joao) }.body<List<SpaceAgeGroups>>().isEmpty())
    }

    @Test
    fun theInvitesSummaryGivesTheCodesAndWhetherThePlanIsFullInOneRead() = testApplication {
        application { module() }
        val api = jsonClient()
        val owner = api.signUp()
        val setup = api.post("/v1/space") {
            json(owner, SetUpSpaceRequest("Ana's team", SportType.FOOTBALL, AgeGroupItemRequest("Sub-12", 2015, 2015), "Sub-12 A"))
        }.body<SpaceSetup>()
        val summary = "/v1/age-groups/${setup.ageGroup.id}/invites/summary"

        // Free: the owner alone fills the age group, so the plan is full and no code can be made.
        val free = api.get(summary) { bearerAuth(owner) }.body<StaffInvitesSummary>()
        assertEquals(PlanLimits.FREE, free.staffFullOnPlan)
        assertTrue(free.invites.isEmpty())

        // Pro: room, and the waiting code is in the same answer as in the list.
        api.setPlan(setup.space.id, PlanLimits.PRO)
        val invite = api.post("/v1/age-groups/${setup.ageGroup.id}/invites") { bearerAuth(owner) }.body<StaffInvite>()
        val pro = api.get(summary) { bearerAuth(owner) }.body<StaffInvitesSummary>()
        assertEquals(null, pro.staffFullOnPlan)
        assertEquals(listOf(invite.code), pro.invites.map { it.code })

        // Only who may manage staff reads it, as for the list.
        assertEquals(HttpStatusCode.Forbidden, api.get(summary) { bearerAuth(api.signUp()) }.status)
    }

    @Test
    fun theOwnerRevokesAnUnusedCode() = testApplication {
        application { module() }
        val api = jsonClient()
        val owner = api.signUp()
        val setup = api.post("/v1/space") {
            json(owner, SetUpSpaceRequest("Ana's team", SportType.FOOTBALL, AgeGroupItemRequest("Sub-12", 2015, 2015), "Sub-12 A"))
        }.body<SpaceSetup>()
        api.setPlan(setup.space.id, PlanLimits.PRO)
        val invite = api.post("/v1/age-groups/${setup.ageGroup.id}/invites") { bearerAuth(owner) }.body<StaffInvite>()

        assertEquals(HttpStatusCode.NoContent, api.delete("/v1/age-groups/${setup.ageGroup.id}/invites/${invite.code}") { bearerAuth(owner) }.status)
        assertEquals(HttpStatusCode.NotFound, api.post("/v1/invites/${invite.code}/accept") { bearerAuth(api.signUp()) }.status)
    }

    @Test
    fun anEmailedCodeNeedsAValidAddress() = testApplication {
        application { module() }
        val api = jsonClient()
        val owner = api.signUp()
        val setup = api.post("/v1/space") {
            json(owner, SetUpSpaceRequest("Ana's team", SportType.FOOTBALL, AgeGroupItemRequest("Sub-12", 2015, 2015), "Sub-12 A"))
        }.body<SpaceSetup>()
        api.setPlan(setup.space.id, PlanLimits.PRO)
        val invites = "/v1/age-groups/${setup.ageGroup.id}/invites"

        assertEquals(HttpStatusCode.BadRequest, api.post(invites) { json(owner, CreateStaffInviteRequest("not-an-email")) }.status)
        // A local server with no Resend key counts the email as sent (its code in the log); one that
        // doesn't go is withdrawn (EmailedStaffInvitesTest).
        val emailed = api.post(invites) { json(owner, CreateStaffInviteRequest("joao@example.com", "pt")) }
        assertEquals(HttpStatusCode.Created, emailed.status)
        assertEquals(listOf("joao@example.com"), api.get(invites) { bearerAuth(owner) }.body<List<StaffInvite>>().map { it.email })
        // An empty address is a code to share by hand.
        val shared = api.post(invites) { json(owner, CreateStaffInviteRequest("  ")) }
        assertEquals(HttpStatusCode.Created, shared.status)
        assertEquals(null, shared.body<StaffInvite>().email)
    }

    @Test
    fun aCoachOwnsOneSpaceAndIsStaffInOthers() = testApplication {
        application { module() }
        val api = jsonClient()
        suspend fun spaces(token: String) = api.get("/v1/spaces") { bearerAuth(token) }.body<List<SpaceAgeGroups>>()
        suspend fun setUp(token: String, name: String, ageGroup: String) = api.post("/v1/space") {
            json(token, SetUpSpaceRequest(name, SportType.FOOTBALL, AgeGroupItemRequest(ageGroup, 2015, 2015), "$ageGroup A"))
        }

        val ana = api.signUp()
        val anas = setUp(ana, "Ana's team", "Sub-12").body<SpaceSetup>()
        api.setPlan(anas.space.id, PlanLimits.PRO)
        val sub14 = api.post("/v1/age-groups") {
            json(ana, CreateAgeGroupsRequest(anas.space.id, items = listOf(AgeGroupItemRequest("Sub-14", 2013, 2013))))
        }.body<List<AgeGroup>>().single()
        val bruno = api.signUp()
        val brunos = setUp(bruno, "Bruno's team", "Sub-10").body<SpaceSetup>()
        assertTrue(spaces(api.signUp()).isEmpty())

        // Bruno, who owns a space, joins Ana's Sub-12 too, and sees only that one of hers.
        val invite = api.post("/v1/age-groups/${anas.ageGroup.id}/invites") { bearerAuth(ana) }.body<StaffInvite>()
        assertEquals(HttpStatusCode.OK, api.post("/v1/invites/${invite.code}/accept") { bearerAuth(bruno) }.status)
        assertEquals(
            listOf(Triple(brunos.space.id, true, listOf(brunos.ageGroup.id)), Triple(anas.space.id, false, listOf(anas.ageGroup.id))),
            spaces(bruno).map { Triple(it.space.id, it.isOwner, it.ageGroups.map { ageGroup -> ageGroup.id }) }
        )
        assertEquals(setOf(anas.ageGroup.id, sub14.id), spaces(ana).single().ageGroups.map { it.id }.toSet())

        // Carla joins first, then sets up her own space, listed first; a second is refused.
        val carla = api.signUp()
        val second = api.post("/v1/age-groups/${sub14.id}/invites") { bearerAuth(ana) }.body<StaffInvite>()
        assertEquals(HttpStatusCode.OK, api.post("/v1/invites/${second.code}/accept") { bearerAuth(carla) }.status)
        val carlas = setUp(carla, "Carla's team", "Sub-8")
        assertEquals(HttpStatusCode.Created, carlas.status)
        assertEquals(listOf(true, false), spaces(carla).map { it.isOwner })
        assertEquals(HttpStatusCode.Conflict, setUp(carla, "Again", "Sub-9").status)
    }
}
