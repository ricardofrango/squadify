package com.sportssoftw.squadcall.presentation

import com.sportssoftw.squadcall.data.remote.ApiException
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
import com.sportssoftw.squadcall.model.AddStaffToAgeGroupRequest
import com.sportssoftw.squadcall.model.AgeGroup
import com.sportssoftw.squadcall.model.AgeGroupDetails
import com.sportssoftw.squadcall.model.AgeGroupSeasonRecord
import com.sportssoftw.squadcall.model.AgeGroupStaffMember
import com.sportssoftw.squadcall.model.Club
import com.sportssoftw.squadcall.model.ClubStatus
import com.sportssoftw.squadcall.model.CreateAgeGroupsRequest
import com.sportssoftw.squadcall.model.FullStatsData
import com.sportssoftw.squadcall.model.Season
import com.sportssoftw.squadcall.model.SeasonType
import com.sportssoftw.squadcall.model.SportType
import com.sportssoftw.squadcall.model.UpdateAgeGroupRequest
import com.sportssoftw.squadcall.presentation.ui.agegroupdetails.AgeGroupDetailsUiState
import com.sportssoftw.squadcall.presentation.ui.agegroupdetails.AgeGroupDetailsViewModel
import com.sportssoftw.squadcall.presentation.ui.components.PasswordConfirmError
import java.lang.reflect.Proxy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

// "Leave this age group" on the age group's screen (the coach app's staff): shown only when the coach server says
// they may (canLeaveAgeGroup), confirmed with their password; a wrong one keeps the dialog open.
@OptIn(ExperimentalCoroutinesApi::class)
class LeaveAgeGroupTest {
    private val coach = AppFeatures(training = true, seasons = false, photos = true, clubMembers = false, spaces = true)

    private class FakeAgeGroups(private val canLeave: Boolean) : AgeGroupRepository {
        val leaves = mutableListOf<String>()
        override suspend fun getAgeGroupDetails(ageGroupId: String) = AgeGroupDetails(
            ageGroup = AgeGroup("ag1", "c1", "Povoense - Sub 11", "s1", 2015, 2015),
            club = Club(id = "c1", name = "Espaço de Ana", status = ClubStatus.ACTIVE, createdAt = kotlin.time.Instant.fromEpochMilliseconds(0), sport = SportType.FOOTBALL),
            season = Season(id = "s1", clubId = "c1", name = "26/27", type = SeasonType.EUROPEAN_YEAR, startDate = LocalDate(2026, 7, 1), endDate = LocalDate(2027, 6, 30), active = true),
            players = emptyList(), staff = emptyList(), teams = emptyList(), upcomingMatches = emptyList(), opponents = emptyList(),
            canAddStaff = false, canCreateTeam = false, canManageMatch = false, canAssignPlayersToAgeGroup = false,
            canLeaveAgeGroup = canLeave
        )
        override suspend fun leaveAgeGroup(ageGroupId: String, currentPassword: String) {
            leaves += currentPassword
            // The coach server's answer to a wrong current password (CurrentPasswordGuard).
            if (currentPassword != "right") throw ApiException(400, "AUTH_003", "Wrong password")
        }
        override suspend fun getAgeGroupHome(ageGroupId: String) = com.sportssoftw.squadcall.model.AgeGroupHome(emptyList())
        // The screen reads everything in one; only the details matter here, the rest is missing for the plan.
        override suspend fun getAgeGroupOverview(ageGroupId: String, withTraining: Boolean) = com.sportssoftw.squadcall.model.AgeGroupOverview(
            details = getAgeGroupDetails(ageGroupId),
            home = com.sportssoftw.squadcall.model.Section(com.sportssoftw.squadcall.model.AgeGroupHome(emptyList())),
            seasonRecord = com.sportssoftw.squadcall.model.Section(issue = com.sportssoftw.squadcall.model.SectionIssue.NOT_IN_PLAN),
            fullStats = com.sportssoftw.squadcall.model.Section(issue = com.sportssoftw.squadcall.model.SectionIssue.NOT_IN_PLAN),
            trainingPlans = if (withTraining) com.sportssoftw.squadcall.model.Section(issue = com.sportssoftw.squadcall.model.SectionIssue.NOT_IN_PLAN) else null,
            trainingSessions = if (withTraining) com.sportssoftw.squadcall.model.Section(issue = com.sportssoftw.squadcall.model.SectionIssue.NOT_IN_PLAN) else null
        )
        override suspend fun getAgeGroups(clubId: String): List<AgeGroup> = emptyList()
        override suspend fun getAgeGroupSeasonRecord(ageGroupId: String): AgeGroupSeasonRecord = error("not used")
        override suspend fun getAgeGroupFullStats(ageGroupId: String): FullStatsData = error("not used")
        override suspend fun updateAgeGroup(ageGroupId: String, request: UpdateAgeGroupRequest) = error("not used")
        override suspend fun uploadAgeGroupLogo(ageGroupId: String, bytes: ByteArray): String = error("not used")
        override suspend fun deleteAgeGroupLogo(ageGroupId: String) = error("not used")
        override suspend fun createAgeGroups(request: CreateAgeGroupsRequest): List<AgeGroup> = error("not used")
        override suspend fun deleteAgeGroup(ageGroupId: String) = error("not used")
        override suspend fun getAgeGroupStaff(ageGroupId: String): List<AgeGroupStaffMember> = error("not used")
        override suspend fun addStaffToAgeGroup(ageGroupId: String, request: AddStaffToAgeGroupRequest) = error("not used")
        override suspend fun removeStaffFromAgeGroup(ageGroupId: String, userId: String) = error("not used")
    }

    private object NoPreferences : UiPreferencesRepository {
        override fun get(key: String): String? = null
        override fun set(key: String, value: String) = Unit
    }

    // The screen's other sources (training, players, teams): not what's tested, and their failures stay in their cards.
    private inline fun <reified T : Any> unused(): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, _, _ -> error("not used") } as T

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
    fun wrongPasswordKeepsTheDialogRightOneLeaves() = runTest {
        val repo = FakeAgeGroups(canLeave = true)
        val vm = viewModel(repo)
        val left = mutableListOf<Unit>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.left.collect { left += it } }

        vm.onLeaveOpened()
        vm.onLeavePasswordChanged("wrong")
        vm.leaveAgeGroup("ag1")
        assertEquals(PasswordConfirmError.WRONG_PASSWORD, vm.leaveDialog.value?.error)
        assertTrue(left.isEmpty())

        vm.onLeavePasswordChanged("right")
        vm.leaveAgeGroup("ag1")
        assertNull(vm.leaveDialog.value)
        assertEquals(1, left.size)
        assertEquals(listOf("wrong", "right"), repo.leaves)
    }

    @Test
    fun leavingBeforeTheScreenCollectsIsStillDelivered() = runTest {
        // The screen isn't collecting (rotating) as the leave finishes: it still hears of it once it's back.
        val vm = viewModel(FakeAgeGroups(canLeave = true))
        vm.onLeaveOpened()
        vm.onLeavePasswordChanged("right")
        vm.leaveAgeGroup("ag1")
        assertNull(vm.leaveDialog.value)

        val left = mutableListOf<Unit>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.left.collect { left += it } }
        assertEquals(1, left.size)
    }

    @Test
    fun noLeaveWithoutTheFlag() = runTest {
        // The clubs server never sets it, nor the coach server for the space's owner.
        assertFalse((viewModel(FakeAgeGroups(canLeave = false)).state.value as AgeGroupDetailsUiState.Idle).canLeave)
        assertTrue((viewModel(FakeAgeGroups(canLeave = true)).state.value as AgeGroupDetailsUiState.Idle).canLeave)
    }
}
