package com.sportssoftw.squadcall.coach.domain

import com.sportssoftw.squadcall.domain.repository.AgeGroupRepository
import com.sportssoftw.squadcall.domain.repository.ClubRepository
import com.sportssoftw.squadcall.domain.repository.MatchRepository
import com.sportssoftw.squadcall.domain.repository.TeamRepository
import com.sportssoftw.squadcall.domain.service.TransactionManager
import com.sportssoftw.squadcall.domain.usecase.PublicImageLinks
import com.sportssoftw.squadcall.model.AgeGroup
import com.sportssoftw.squadcall.model.Club
import com.sportssoftw.squadcall.model.ClubStatus
import com.sportssoftw.squadcall.model.Match
import com.sportssoftw.squadcall.model.PushLink
import com.sportssoftw.squadcall.model.SportType
import com.sportssoftw.squadcall.model.Team
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

// Our side's picture in a coach-server notification: the age group's crest, else the space's logo.
class CoachPushTeamLogoTest {
    private val ageGroups = mockk<AgeGroupRepository>()
    private val teams = mockk<TeamRepository>()
    private val matches = mockk<MatchRepository>()
    private val clubs = mockk<ClubRepository>()
    private val transactionManager = object : TransactionManager {
        override suspend fun <T> runInTransaction(block: suspend () -> T): T = block()
    }
    private val base = "https://api.example.com"
    private val lookup = CoachPushTeamLogo(ageGroups, teams, matches, clubs, transactionManager, PublicImageLinks(base, "secret"), base)

    private val crest = "/age-groups/ag-1/logo/11111111-1111-1111-1111-111111111111.png"
    private fun ageGroup(logoUrl: String?) = AgeGroup("ag-1", "s-1", "Povoense - Sub 11", "season-1", 2015, 2015, logoUrl = logoUrl)
    private fun space(logoUrl: String?) =
        Club("s-1", "Espaço de Ana", logoUrl = logoUrl, status = ClubStatus.ACTIVE, createdAt = Instant.fromEpochMilliseconds(0), sport = SportType.FOOTBALL)

    init {
        coEvery { ageGroups.getAgeGroupById("ag-1") } returns ageGroup(crest)
        coEvery { teams.getTeamById("t-1") } returns Team("t-1", "s-1", "ag-1", "season-1", "Sub 11 A", active = true)
        coEvery { matches.getMatchById("m-1") } returns Match("m-1", "s-1", "t-1", "o-1", dateTime = Instant.fromEpochMilliseconds(0))
        coEvery { clubs.getClubById("s-1") } returns space(null)
    }

    @Test
    fun crestOfTheLinksAgeGroup() = runBlocking {
        assertEquals("$base/v1/public$crest", lookup(PushLink("s-1", ageGroupId = "ag-1")))
    }

    @Test
    fun crestFoundThroughTheMatch() = runBlocking {
        // The live game's pushes carry only the space and the match.
        assertEquals("$base/v1/public$crest", lookup(PushLink("s-1", matchId = "m-1")))
    }

    @Test
    fun crestFoundThroughTheTeam() = runBlocking {
        assertEquals("$base/v1/public$crest", lookup(PushLink("s-1", teamId = "t-1")))
    }

    @Test
    fun spaceLogoWithoutACrest() = runBlocking {
        coEvery { ageGroups.getAgeGroupById("ag-1") } returns ageGroup(null)
        coEvery { clubs.getClubById("s-1") } returns space("/clubs/s-1/logo/22222222-2222-2222-2222-222222222222.png")
        assertEquals("$base/v1/public/clubs/s-1/logo/22222222-2222-2222-2222-222222222222.png", lookup(PushLink("s-1", matchId = "m-1")))
    }

    @Test
    fun nothingWithoutEither() = runBlocking {
        coEvery { ageGroups.getAgeGroupById("ag-1") } returns ageGroup(null)
        assertNull(lookup(PushLink("s-1", ageGroupId = "ag-1")))
    }
}
