package com.sportssoftw.squadcall.coach

import com.sportssoftw.squadcall.model.AgeGroup
import com.sportssoftw.squadcall.model.AgeGroupDetails
import com.sportssoftw.squadcall.model.AgeGroupItemRequest
import com.sportssoftw.squadcall.model.CreateAgeGroupsRequest
import com.sportssoftw.squadcall.model.LeaveAgeGroupRequest
import com.sportssoftw.squadcall.model.SetUpSpaceRequest
import com.sportssoftw.squadcall.model.SpaceAgeGroups
import com.sportssoftw.squadcall.model.SpacePlan
import com.sportssoftw.squadcall.model.SpaceSetup
import com.sportssoftw.squadcall.model.SportType
import com.sportssoftw.squadcall.model.StaffInvite
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

// Leaving one age group: the owner can't; a staff member leaves after their password and keeps the space's
// other age groups; off the last one they leave the space. Locked age groups can be left.
class CoachAgeGroupLeaveTest {

    private class Fixture(val api: HttpClient, val owner: String, val staff: String, val spaceId: String, val a: String, val b: String)

    // An owner with a PRO space of two age groups, and a staff member invited to both.
    private suspend fun ApplicationTestBuilder.fixture(): Fixture {
        val api = jsonClient()
        val owner = api.signUp()
        val setup = api.post("/v1/space") {
            json(owner, SetUpSpaceRequest("Leave age group", SportType.FOOTBALL, AgeGroupItemRequest("Sub-12", 2015, 2015, teamSize = 4), "Sub-12 A"))
        }.body<SpaceSetup>()
        val spaceId = setup.space.id
        api.setPlan(spaceId, SpacePlan("PRO"))
        val b = api.post("/v1/age-groups") {
            json(owner, CreateAgeGroupsRequest(spaceId, items = listOf(AgeGroupItemRequest("Sub-14", 2013, 2013))))
        }.body<List<AgeGroup>>().single()
        val staff = api.signUp()
        for (id in listOf(setup.ageGroup.id, b.id)) {
            val invite = api.post("/v1/age-groups/$id/invites") { bearerAuth(owner) }.body<StaffInvite>()
            assertEquals(HttpStatusCode.OK, api.post("/v1/invites/${invite.code}/accept") { bearerAuth(staff) }.status)
        }
        return Fixture(api, owner, staff, spaceId, setup.ageGroup.id, b.id)
    }

    private suspend fun Fixture.leave(token: String, ageGroupId: String, password: String = "password1") =
        api.post("/v1/age-groups/$ageGroupId/leave") { json(token, LeaveAgeGroupRequest(password)) }.status

    private suspend fun Fixture.listedAgeGroups(token: String): List<String>? =
        api.get("/v1/spaces") { bearerAuth(token) }.body<List<SpaceAgeGroups>>()
            .firstOrNull { it.space.id == spaceId }?.items?.map { it.ageGroup.id }

    @Test
    fun ownerCannotLeaveStaffCanAfterThePassword() = testApplication {
        application { module() }
        val f = fixture()

        assertEquals(HttpStatusCode.Forbidden, f.leave(f.owner, f.a))
        assertEquals(HttpStatusCode.BadRequest, f.leave(f.staff, f.a, "wrong-one"))
        assertEquals(HttpStatusCode.NoContent, f.leave(f.staff, f.a))
        assertEquals(listOf(f.b), f.listedAgeGroups(f.staff))
    }

    @Test
    fun leavingTheLastAgeGroupLeavesTheSpace() = testApplication {
        application { module() }
        val f = fixture()

        assertEquals(HttpStatusCode.NoContent, f.leave(f.staff, f.a))
        assertEquals(HttpStatusCode.NoContent, f.leave(f.staff, f.b))
        assertEquals(null, f.listedAgeGroups(f.staff))
    }

    @Test
    fun aLockedAgeGroupCanBeLeft() = testApplication {
        application { module() }
        val f = fixture()
        f.api.setPlan(f.spaceId, SpacePlan("FREE"))
        // Free has room for no staff: A is locked for the staff member before they leave it.
        val listed = f.api.get("/v1/spaces") { bearerAuth(f.staff) }.body<List<SpaceAgeGroups>>().first { it.space.id == f.spaceId }
        assertTrue(listed.items.first { it.ageGroup.id == f.a }.locked)

        assertEquals(HttpStatusCode.NoContent, f.leave(f.staff, f.a))
    }

    @Test
    fun onlyStaffMayLeave() = testApplication {
        application { module() }
        val f = fixture()

        assertTrue(f.api.get("/v1/age-groups/${f.a}/details") { bearerAuth(f.staff) }.body<AgeGroupDetails>().canLeaveAgeGroup)
        assertFalse(f.api.get("/v1/age-groups/${f.a}/details") { bearerAuth(f.owner) }.body<AgeGroupDetails>().canLeaveAgeGroup)
        assertEquals(HttpStatusCode.Forbidden, f.leave(f.api.signUp(), f.a))
        assertEquals(HttpStatusCode.NotFound, f.leave(f.staff, "00000000-0000-0000-0000-000000000000"))
    }
}
