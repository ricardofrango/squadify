package com.sportssoftw.squadcall.presentation

import com.sportssoftw.squadcall.domain.config.AppFeatures
import com.sportssoftw.squadcall.domain.repository.AgeGroupRepository
import com.sportssoftw.squadcall.domain.usecase.DeleteAgeGroupLogoUseCase
import com.sportssoftw.squadcall.domain.usecase.DeleteAgeGroupUseCase
import com.sportssoftw.squadcall.domain.usecase.GetAgeGroupDetailsUseCase
import com.sportssoftw.squadcall.domain.usecase.GetAgeGroupsUseCase
import com.sportssoftw.squadcall.domain.usecase.UpdateAgeGroupUseCase
import com.sportssoftw.squadcall.domain.usecase.UploadAgeGroupLogoUseCase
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
import com.sportssoftw.squadcall.presentation.ui.editagegroup.EditAgeGroupUiState
import com.sportssoftw.squadcall.presentation.ui.editagegroup.EditAgeGroupViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

// The crest on Edit age group (the coach app, TECHNICAL_DECISIONS §57): saved with the form, on its own if
// it's the only change; a failed upload still saves the fields.
@OptIn(ExperimentalCoroutinesApi::class)
class EditAgeGroupCrestTest {
    private val coach = AppFeatures(training = true, seasons = false, photos = true, clubMembers = false, spaces = true)
    private val clubs = AppFeatures(training = true, seasons = true, photos = true, clubMembers = true)
    private val crestPath = "/age-groups/ag1/logo/a.png"

    private class FakeAgeGroups(var crest: String?) : AgeGroupRepository {
        val updates = mutableListOf<UpdateAgeGroupRequest>()
        val uploads = mutableListOf<ByteArray>()
        var deletes = 0
        var failUpload = false
        override suspend fun getAgeGroupDetails(ageGroupId: String) = AgeGroupDetails(
            ageGroup = AgeGroup("ag1", "c1", "Povoense - Sub 11", "s1", 2015, 2015, logoUrl = crest),
            club = Club(id = "c1", name = "Espaço de Ana", status = ClubStatus.ACTIVE, createdAt = kotlin.time.Instant.fromEpochMilliseconds(0), sport = SportType.FOOTBALL),
            season = Season(id = "s1", clubId = "c1", name = "26/27", type = SeasonType.EUROPEAN_YEAR, startDate = LocalDate(2026, 7, 1), endDate = LocalDate(2027, 6, 30), active = true),
            players = emptyList(), staff = emptyList(), teams = emptyList(), upcomingMatches = emptyList(), opponents = emptyList(),
            canAddStaff = true, canCreateTeam = true, canManageMatch = true, canAssignPlayersToAgeGroup = true, canEditAgeGroup = true
        )
        override suspend fun getAgeGroupHome(ageGroupId: String) = com.sportssoftw.squadcall.model.AgeGroupHome(emptyList())
        override suspend fun getAgeGroupOverview(ageGroupId: String, withTraining: Boolean): com.sportssoftw.squadcall.model.AgeGroupOverview = error("not used")
        override suspend fun getAgeGroups(clubId: String): List<AgeGroup> = emptyList()
        override suspend fun updateAgeGroup(ageGroupId: String, request: UpdateAgeGroupRequest) { updates += request }
        override suspend fun uploadAgeGroupLogo(ageGroupId: String, bytes: ByteArray): String {
            if (failUpload) throw IllegalStateException("storage down")
            uploads += bytes
            return "/age-groups/ag1/logo/new.png"
        }
        override suspend fun leaveAgeGroup(ageGroupId: String, currentPassword: String) = error("not used")
        override suspend fun deleteAgeGroupLogo(ageGroupId: String) { deletes++ }
        override suspend fun createAgeGroups(request: CreateAgeGroupsRequest): List<AgeGroup> = error("not used")
        override suspend fun deleteAgeGroup(ageGroupId: String) = error("not used")
        override suspend fun getAgeGroupSeasonRecord(ageGroupId: String): AgeGroupSeasonRecord = error("not used")
        override suspend fun getAgeGroupFullStats(ageGroupId: String): FullStatsData = error("not used")
        override suspend fun getAgeGroupStaff(ageGroupId: String): List<AgeGroupStaffMember> = error("not used")
        override suspend fun addStaffToAgeGroup(ageGroupId: String, request: AddStaffToAgeGroupRequest) = error("not used")
        override suspend fun removeStaffFromAgeGroup(ageGroupId: String, userId: String) = error("not used")
    }

    private fun viewModel(repo: AgeGroupRepository, features: AppFeatures = coach) = EditAgeGroupViewModel(
        GetAgeGroupDetailsUseCase(repo), GetAgeGroupsUseCase(repo), UpdateAgeGroupUseCase(repo), DeleteAgeGroupUseCase(repo),
        UploadAgeGroupLogoUseCase(repo), DeleteAgeGroupLogoUseCase(repo), features
    ).also { it.load("ag1") }

    private val EditAgeGroupViewModel.idle get() = state.value as EditAgeGroupUiState.Idle

    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun onlyACrestChangeSavesWithoutUpdatingFields() = runTest {
        val repo = FakeAgeGroups(crest = null)
        val vm = viewModel(repo)
        val picked = byteArrayOf(1, 2, 3)
        vm.onCrestPicked(picked)
        assertTrue(vm.idle.canSave)
        val saved = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.saved.first() }
        vm.save("ag1")
        assertEquals(1, repo.uploads.size)
        assertContentEquals(picked, repo.uploads.single())
        assertTrue(repo.updates.isEmpty())
        assertTrue(saved.isCompleted)
    }

    @Test
    fun removingTheCrestDeletesIt() = runTest {
        val repo = FakeAgeGroups(crest = crestPath)
        val vm = viewModel(repo)
        assertEquals(crestPath, vm.idle.crest.shownUrl)
        vm.onRemoveCrest()
        vm.save("ag1")
        assertEquals(1, repo.deletes)
        assertTrue(repo.uploads.isEmpty())
    }

    @Test
    fun fieldsAndCrestBothSave() = runTest {
        val repo = FakeAgeGroups(crest = null)
        val vm = viewModel(repo)
        vm.updateForm { it.copy(name = "Povoense - Sub 12") }
        vm.onCrestPicked(byteArrayOf(9))
        vm.save("ag1")
        assertEquals("Povoense - Sub 12", repo.updates.single().name)
        assertEquals(1, repo.uploads.size)
    }

    @Test
    fun aFailedUploadStillSavesTheFields() = runTest {
        val repo = FakeAgeGroups(crest = null).apply { failUpload = true }
        val vm = viewModel(repo)
        vm.updateForm { it.copy(name = "Povoense - Sub 12") }
        vm.onCrestPicked(byteArrayOf(9))
        val saved = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.saved.first() }
        vm.save("ag1")
        assertEquals(1, repo.updates.size)
        // The screen stays open to say so, with the crest still to save.
        assertTrue(vm.idle.crestSaveFailed)
        assertNotNull(vm.idle.submitError)
        assertFalse(saved.isCompleted)
        assertTrue(vm.idle.crest.changed)

        // Saving again sends only the crest.
        repo.failUpload = false
        vm.save("ag1")
        assertEquals(1, repo.updates.size)
        assertEquals(1, repo.uploads.size)
        assertTrue(saved.isCompleted)
    }

    @Test
    fun backAfterSavedFieldsReloadsWhatsBehind() = runTest {
        // A crest-only failure changed nothing behind: plain back.
        val crestOnly = viewModel(FakeAgeGroups(crest = null).apply { failUpload = true })
        crestOnly.onCrestPicked(byteArrayOf(9))
        crestOnly.save("ag1")
        assertFalse(crestOnly.idle.fieldsSaved)

        // The fields saved and the crest didn't: back must reload Age group details, even after a failed retry.
        val vm = viewModel(FakeAgeGroups(crest = null).apply { failUpload = true })
        vm.updateForm { it.copy(name = "Povoense - Sub 12") }
        vm.onCrestPicked(byteArrayOf(9))
        vm.save("ag1")
        assertTrue(vm.idle.fieldsSaved)
        vm.save("ag1")
        assertTrue(vm.idle.fieldsSaved)
    }

    @Test
    fun noCrestInTheClubsApp() = runTest {
        assertFalse(viewModel(FakeAgeGroups(crest = null), clubs).idle.showsCrest)
        assertTrue(viewModel(FakeAgeGroups(crest = null)).idle.showsCrest)
    }

    @Test
    fun tooBigIsRefused() = runTest {
        val vm = viewModel(FakeAgeGroups(crest = null))
        vm.onCrestPicked(ByteArray(5 * 1024 * 1024 + 1))
        assertFalse(vm.idle.crest.changed)
        assertNotNull(vm.idle.submitError)
    }
}
