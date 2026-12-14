package com.sportssoftw.squadcall.presentation

import com.sportssoftw.squadcall.domain.config.AppFeatures
import com.sportssoftw.squadcall.domain.repository.AgeGroupPlayerRepository
import com.sportssoftw.squadcall.domain.repository.AgeGroupRepository
import com.sportssoftw.squadcall.domain.repository.TeamRepository
import com.sportssoftw.squadcall.domain.repository.TrainingPlanRepository
import com.sportssoftw.squadcall.domain.repository.TrainingSessionRepository
import com.sportssoftw.squadcall.domain.repository.UiPreferencesRepository
import com.sportssoftw.squadcall.domain.usecase.GetAgeGroupDetailsUseCase
import com.sportssoftw.squadcall.domain.usecase.GetAgeGroupHomeUseCase
import com.sportssoftw.squadcall.domain.usecase.GetAgeGroupOverviewUseCase
import com.sportssoftw.squadcall.domain.usecase.GetAgeGroupSeasonRecordUseCase
import com.sportssoftw.squadcall.domain.usecase.GetFullStatsUseCase
import com.sportssoftw.squadcall.domain.usecase.GetTrainingPlansUseCase
import com.sportssoftw.squadcall.domain.usecase.GetTrainingSessionsUseCase
import com.sportssoftw.squadcall.domain.usecase.LeaveAgeGroupUseCase
import com.sportssoftw.squadcall.domain.usecase.RemovePlayerFromAgeGroupUseCase
import com.sportssoftw.squadcall.domain.usecase.RemoveStaffFromAgeGroupUseCase
import com.sportssoftw.squadcall.model.AgeGroup
import com.sportssoftw.squadcall.model.AgeGroupDetails
import com.sportssoftw.squadcall.model.AgeGroupHome
import com.sportssoftw.squadcall.model.AgeGroupOverview
import com.sportssoftw.squadcall.model.Section
import com.sportssoftw.squadcall.model.SectionIssue
import com.sportssoftw.squadcall.model.Club
import com.sportssoftw.squadcall.model.ClubHomeAlert
import com.sportssoftw.squadcall.model.ClubHomeAlertMatch
import com.sportssoftw.squadcall.model.ClubHomeAlertType
import com.sportssoftw.squadcall.model.ClubStatus
import com.sportssoftw.squadcall.model.Season
import com.sportssoftw.squadcall.model.SeasonType
import com.sportssoftw.squadcall.model.SportType
import com.sportssoftw.squadcall.presentation.ui.agegroupdetails.AgeGroupDetailsUiState
import com.sportssoftw.squadcall.presentation.ui.agegroupdetails.AgeGroupDetailsViewModel
import com.sportssoftw.squadcall.presentation.ui.agegroupdetails.AgeGroupOpenItemsUiState
import com.sportssoftw.squadcall.presentation.ui.agegroupdetails.AgeGroupTab
import com.sportssoftw.squadcall.presentation.ui.components.openItemsFor
import java.lang.reflect.Proxy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// The age group's Home tab: it's where the screen opens, with the server's open items; and the clubs app's
// age groups list counts the club Home's items per age group.
@OptIn(ExperimentalCoroutinesApi::class)
class AgeGroupHomeTest {
    private val coach = AppFeatures(training = true, seasons = false, photos = true, clubMembers = false, spaces = true)

    private val callUps = ClubHomeAlert(
        ClubHomeAlertType.CALLUPS_UNSENT, count = 2, date = LocalDate(2026, 12, 14),
        matches = listOf(ClubHomeAlertMatch("m1", "Sub-12 A", "Benfica", "ag1"), ClubHomeAlertMatch("m2", "Sub-14 A", "Porto", "ag2"))
    )
    private val report = ClubHomeAlert(ClubHomeAlertType.MATCH_REPORT_PENDING, count = 1, ageGroupId = "ag1", matchId = "m3")
    private val noCoach = ClubHomeAlert(ClubHomeAlertType.AGE_GROUP_NEEDS_COACH, count = 1, ageGroupId = "ag2")
    private val seasonPlan = ClubHomeAlert(ClubHomeAlertType.SEASON_PLAN_MISSING, count = 1, ageGroupId = "ag1")

    private inline fun <reified T : Any> unused(): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, _, _ -> error("not used") } as T

    private class FakeAgeGroups(
        private val home: AgeGroupHome,
        // What the app kept from an earlier run, and whether the fresh read fails (no connection).
        private val kept: AgeGroupHome? = null,
        private val freshFails: Boolean = false
    ) : AgeGroupRepository by unusedRepository() {
        override suspend fun getAgeGroupDetails(ageGroupId: String) = AgeGroupDetails(
            ageGroup = AgeGroup("ag1", "c1", "Sub-12", "s1", 2015, 2015),
            club = Club(id = "c1", name = "Espaço de Ana", status = ClubStatus.ACTIVE, createdAt = kotlin.time.Instant.fromEpochMilliseconds(0), sport = SportType.FOOTBALL),
            season = Season(id = "s1", clubId = "c1", name = "26/27", type = SeasonType.EUROPEAN_YEAR, startDate = LocalDate(2026, 7, 1), endDate = LocalDate(2027, 6, 30), active = true),
            players = emptyList(), staff = emptyList(), teams = emptyList(), upcomingMatches = emptyList(), opponents = emptyList(),
            canAddStaff = false, canCreateTeam = false, canManageMatch = false, canAssignPlayersToAgeGroup = false
        )
        override suspend fun getAgeGroupHome(ageGroupId: String) = home
        // The screen reads everything in one: the open items, and what the plan doesn't give (stats, training) missing.
        override suspend fun storedAgeGroupOverview(ageGroupId: String, withTraining: Boolean) = kept?.let { overview(it, withTraining) }
        override suspend fun getAgeGroupOverview(ageGroupId: String, withTraining: Boolean): AgeGroupOverview {
            if (freshFails) error("no connection")
            return overview(home, withTraining)
        }

        private suspend fun overview(home: AgeGroupHome, withTraining: Boolean) = AgeGroupOverview(
            details = getAgeGroupDetails("ag1"),
            home = Section(home),
            seasonRecord = Section(issue = SectionIssue.NOT_IN_PLAN),
            fullStats = Section(issue = SectionIssue.NOT_IN_PLAN),
            trainingPlans = if (withTraining) Section(issue = SectionIssue.NOT_IN_PLAN) else null,
            trainingSessions = if (withTraining) Section(issue = SectionIssue.NOT_IN_PLAN) else null
        )

        companion object {
            fun unusedRepository(): AgeGroupRepository =
                Proxy.newProxyInstance(AgeGroupRepository::class.java.classLoader, arrayOf(AgeGroupRepository::class.java)) { _, _, _ ->
                    error("not used")
                } as AgeGroupRepository
        }
    }

    private object NoPreferences : UiPreferencesRepository {
        override fun get(key: String): String? = null
        override fun set(key: String, value: String) = Unit
    }

    private fun viewModel(repo: AgeGroupRepository) = AgeGroupDetailsViewModel(
        GetAgeGroupOverviewUseCase(repo),
        GetAgeGroupDetailsUseCase(repo),
        GetAgeGroupHomeUseCase(repo),
        GetAgeGroupSeasonRecordUseCase(repo),
        GetTrainingPlansUseCase(unused<TrainingPlanRepository>()),
        GetTrainingSessionsUseCase(unused<TrainingSessionRepository>()),
        GetFullStatsUseCase(unused<TeamRepository>(), repo),
        RemovePlayerFromAgeGroupUseCase(unused<AgeGroupPlayerRepository>()),
        RemoveStaffFromAgeGroupUseCase(repo),
        LeaveAgeGroupUseCase(repo),
        NoPreferences,
        coach
    ).also { it.load("ag1") }

    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun itOpensOnHomeWithTheServersOpenItems() {
        val vm = viewModel(FakeAgeGroups(AgeGroupHome(listOf(callUps, report))))

        assertEquals(AgeGroupTab.HOME, vm.tab.value)
        assertEquals(AgeGroupTab.HOME, AgeGroupTab.entries.first())
        assertEquals(AgeGroupOpenItemsUiState.Loaded(listOf(callUps, report)), vm.openItems.value)
    }

    @Test
    fun theClubsListCountsEachAgeGroupsOwnItemsButNotPlans() {
        val alerts = listOf(callUps, report, noCoach, seasonPlan)

        // ag1: the call-up day (one of its games is ag1's) and the report; not the season plan.
        assertEquals(2, alerts.openItemsFor("ag1"))
        // ag2: the same call-up day and its missing coach.
        assertEquals(2, alerts.openItemsFor("ag2"))
        assertEquals(0, alerts.openItemsFor("ag3"))
    }

    @Test
    fun theKeptOverviewShowsAtOnceAndStaysWhenTheFreshReadFails() {
        val vm = viewModel(FakeAgeGroups(AgeGroupHome(listOf(report)), kept = AgeGroupHome(listOf(callUps)), freshFails = true))

        assertEquals(AgeGroupOpenItemsUiState.Loaded(listOf(callUps)), vm.openItems.value)
        assertTrue(vm.state.value is AgeGroupDetailsUiState.Idle)
    }

    @Test
    fun theFreshOverviewReplacesTheKeptOne() {
        val vm = viewModel(FakeAgeGroups(AgeGroupHome(listOf(report)), kept = AgeGroupHome(listOf(callUps))))

        assertEquals(AgeGroupOpenItemsUiState.Loaded(listOf(report)), vm.openItems.value)
    }

    @Test
    fun withNothingKeptAFailedReadIsAnError() {
        val vm = viewModel(FakeAgeGroups(AgeGroupHome(emptyList()), freshFails = true))

        assertTrue(vm.state.value is AgeGroupDetailsUiState.Error)
    }
}
