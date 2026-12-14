package com.sportssoftw.squadcall.coach

import com.sportssoftw.squadcall.coach.domain.PlanLimits
import com.sportssoftw.squadcall.model.AgeGroupDetails
import com.sportssoftw.squadcall.model.AgeGroupHome
import com.sportssoftw.squadcall.model.AgeGroupItemRequest
import com.sportssoftw.squadcall.model.AgeGroupOverview
import com.sportssoftw.squadcall.model.AgeGroupSeasonRecord
import com.sportssoftw.squadcall.model.FullStatsData
import com.sportssoftw.squadcall.model.SectionIssue
import com.sportssoftw.squadcall.model.SetUpSpaceRequest
import com.sportssoftw.squadcall.model.SpaceSetup
import com.sportssoftw.squadcall.model.TeamDetails
import com.sportssoftw.squadcall.model.TeamOverview
import com.sportssoftw.squadcall.model.TeamSeasonRecord
import com.sportssoftw.squadcall.model.SportType
import com.sportssoftw.squadcall.model.TrainingPlans
import com.sportssoftw.squadcall.model.TrainingSessions
import io.ktor.client.call.body
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

// The age group and team screens in one read (TECHNICAL_DECISIONS §94): the same parts its six routes give, and what the plan
// doesn't have comes back as a missing part with its reason, not as a refusal of the whole screen.
class CoachAgeGroupOverviewTest {

    @Test
    fun theOverviewHasTheSamePartsAsTheSeparateRoutes() = testApplication {
        application { module() }
        val api = jsonClient()
        val owner = api.signUp()
        val setup = api.post("/v1/space") {
            json(owner, SetUpSpaceRequest("Ana's team", SportType.FOOTBALL, AgeGroupItemRequest("Sub-12", 2015, 2015), "Sub-12 A"))
        }.body<SpaceSetup>()
        api.setPlan(setup.space.id, PlanLimits.PRO)
        val base = "/v1/age-groups/${setup.ageGroup.id}"

        val overview = api.get("$base/overview") { bearerAuth(owner) }.body<AgeGroupOverview>()

        assertEquals(api.get("$base/details") { bearerAuth(owner) }.body<AgeGroupDetails>(), overview.details)
        assertEquals(api.get("$base/home") { bearerAuth(owner) }.body<AgeGroupHome>(), overview.home.value)
        assertEquals(api.get("$base/season-record") { bearerAuth(owner) }.body<AgeGroupSeasonRecord>(), overview.seasonRecord.value)
        assertEquals(api.get("$base/full-stats") { bearerAuth(owner) }.body<FullStatsData>(), overview.fullStats.value)
        assertEquals(api.get("$base/training-plans") { bearerAuth(owner) }.body<TrainingPlans>(), overview.trainingPlans?.value)
        assertEquals(api.get("$base/training-sessions") { bearerAuth(owner) }.body<TrainingSessions>(), overview.trainingSessions?.value)
        assertNull(overview.home.issue)
    }

    @Test
    fun whatThePlanDoesNotHaveComesBackAsAMissingPartNotARefusal() = testApplication {
        application { module() }
        val api = jsonClient()
        val owner = api.signUp()
        // A new space is on Free: no stats, no training.
        val setup = api.post("/v1/space") {
            json(owner, SetUpSpaceRequest("Ana's team", SportType.FOOTBALL, AgeGroupItemRequest("Sub-12", 2015, 2015), "Sub-12 A"))
        }.body<SpaceSetup>()
        val base = "/v1/age-groups/${setup.ageGroup.id}"
        assertEquals(HttpStatusCode.Forbidden, api.get("$base/season-record") { bearerAuth(owner) }.status)

        val response = api.get("$base/overview") { bearerAuth(owner) }
        assertEquals(HttpStatusCode.OK, response.status)
        val overview = response.body<AgeGroupOverview>()

        assertNotNull(overview.details)
        assertNotNull(overview.home.value)
        assertEquals(SectionIssue.NOT_IN_PLAN, overview.seasonRecord.issue)
        assertNull(overview.seasonRecord.value)
        assertEquals(SectionIssue.NOT_IN_PLAN, overview.fullStats.issue)
        assertEquals(SectionIssue.NOT_IN_PLAN, overview.trainingPlans?.issue)
        assertEquals(SectionIssue.NOT_IN_PLAN, overview.trainingSessions?.issue)
    }

    @Test
    fun trainingIsLeftOutWhenTheAppDoesNotAskForIt() = testApplication {
        application { module() }
        val api = jsonClient()
        val owner = api.signUp()
        val setup = api.post("/v1/space") {
            json(owner, SetUpSpaceRequest("Ana's team", SportType.FOOTBALL, AgeGroupItemRequest("Sub-12", 2015, 2015), "Sub-12 A"))
        }.body<SpaceSetup>()
        api.setPlan(setup.space.id, PlanLimits.PRO)

        val overview = api.get("/v1/age-groups/${setup.ageGroup.id}/overview?training=false") { bearerAuth(owner) }.body<AgeGroupOverview>()

        assertNull(overview.trainingPlans)
        assertNull(overview.trainingSessions)
        assertNotNull(overview.seasonRecord.value)
    }

    @Test
    fun anOutsiderIsRefusedTheWholeOverview() = testApplication {
        application { module() }
        val api = jsonClient()
        val owner = api.signUp()
        val setup = api.post("/v1/space") {
            json(owner, SetUpSpaceRequest("Ana's team", SportType.FOOTBALL, AgeGroupItemRequest("Sub-12", 2015, 2015), "Sub-12 A"))
        }.body<SpaceSetup>()

        assertEquals(HttpStatusCode.Forbidden, api.get("/v1/age-groups/${setup.ageGroup.id}/overview") { bearerAuth(api.signUp()) }.status)
        assertEquals(HttpStatusCode.NotFound, api.get("/v1/age-groups/00000000-0000-0000-0000-000000000000/overview") { bearerAuth(owner) }.status)
    }

    @Test
    fun theTeamOverviewHasTheSamePartsAsTheSeparateRoutesAndTheFreePlanLeavesStatsOut() = testApplication {
        application { module() }
        val api = jsonClient()
        val owner = api.signUp()
        val setup = api.post("/v1/space") {
            json(owner, SetUpSpaceRequest("Ana's team", SportType.FOOTBALL, AgeGroupItemRequest("Sub-12", 2015, 2015), "Sub-12 A"))
        }.body<SpaceSetup>()
        val base = "/v1/teams/${setup.team.id}"

        // Free: the details, with the stats missing for the plan, not refused.
        val free = api.get("$base/overview") { bearerAuth(owner) }.body<TeamOverview>()
        assertEquals(api.get("$base/details") { bearerAuth(owner) }.body<TeamDetails>(), free.details)
        assertEquals(SectionIssue.NOT_IN_PLAN, free.seasonRecord.issue)
        assertEquals(SectionIssue.NOT_IN_PLAN, free.fullStats.issue)

        api.setPlan(setup.space.id, PlanLimits.PRO)
        val pro = api.get("$base/overview") { bearerAuth(owner) }.body<TeamOverview>()
        assertEquals(api.get("$base/season-record") { bearerAuth(owner) }.body<TeamSeasonRecord>(), pro.seasonRecord.value)
        assertEquals(api.get("$base/full-stats") { bearerAuth(owner) }.body<FullStatsData>(), pro.fullStats.value)

        assertEquals(HttpStatusCode.Forbidden, api.get("$base/overview") { bearerAuth(api.signUp()) }.status)
    }
}
