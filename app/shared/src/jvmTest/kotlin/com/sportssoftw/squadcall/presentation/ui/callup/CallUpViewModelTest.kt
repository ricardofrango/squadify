package com.sportssoftw.squadcall.presentation.ui.callup

import com.sportssoftw.squadcall.domain.repository.AgeGroupRepository
import com.sportssoftw.squadcall.domain.repository.MatchRepository
import com.sportssoftw.squadcall.domain.repository.TeamRepository
import com.sportssoftw.squadcall.domain.usecase.GetFullStatsUseCase
import com.sportssoftw.squadcall.domain.usecase.ManageCallUpsUseCase
import com.sportssoftw.squadcall.domain.usecase.ViewMatchDetailsUseCase
import com.sportssoftw.squadcall.model.AgeGroup
import com.sportssoftw.squadcall.model.CallUpStatus
import com.sportssoftw.squadcall.model.FullStatsData
import com.sportssoftw.squadcall.model.FullStatsTraining
import com.sportssoftw.squadcall.model.Match
import com.sportssoftw.squadcall.model.MatchCallUp
import com.sportssoftw.squadcall.model.MatchCallUpWithPlayer
import com.sportssoftw.squadcall.model.MatchDetails
import com.sportssoftw.squadcall.model.MatchScore
import com.sportssoftw.squadcall.model.MatchStatus
import com.sportssoftw.squadcall.model.Opponent
import com.sportssoftw.squadcall.model.Player
import com.sportssoftw.squadcall.model.PlayerPosition
import com.sportssoftw.squadcall.model.Season
import com.sportssoftw.squadcall.model.SeasonType
import com.sportssoftw.squadcall.model.Team
import com.sportssoftw.squadcall.model.TeamSeasonPlayer
import com.sportssoftw.squadcall.model.TrainingRating
import java.lang.reflect.Proxy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.todayIn
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

// The call-up screen: what opens ticked, the position filter never dropping a ticked player, the
// confirmation before a starter leaves, a failed save keeping the draft, and the rankings.
@OptIn(ExperimentalCoroutinesApi::class)
class CallUpViewModelTest {

    private val clock = object : Clock {
        override fun now() = Instant.parse("2026-12-04T12:00:00Z")
    }
    private val today = clock.todayIn(TimeZone.currentSystemDefault())

    private fun player(id: String, position: PlayerPosition) =
        Player(id, "c1", "Player", id, LocalDate(2013, 1, 1), active = true, position = position)

    // p1 goalkeeper, p2..p4 defenders, p5..p7 midfield, p8..p9 strikers.
    private val squad = listOf(
        player("p1", PlayerPosition.GOALKEEPER),
        player("p2", PlayerPosition.DEFENDER), player("p3", PlayerPosition.DEFENDER), player("p4", PlayerPosition.DEFENDER),
        player("p5", PlayerPosition.MIDFIELD), player("p6", PlayerPosition.MIDFIELD), player("p7", PlayerPosition.MIDFIELD),
        player("p8", PlayerPosition.STRIKER), player("p9", PlayerPosition.STRIKER)
    )

    /** A 7-a-side game with the first [calledUp] of the squad called up and the rest in the pool; [slots] player -> pitch slot. */
    private fun details(calledUp: Int, slots: Map<String, Int> = emptyMap()) = MatchDetails(
        match = Match(id = "m1", clubId = "c1", teamId = "t1", opponentId = "o1", dateTime = Instant.parse("2026-12-12T10:00:00Z"), status = MatchStatus.SCHEDULED, teamSize = 7),
        opponent = Opponent(id = "o1", clubId = "c1", name = "Benfica"),
        team = Team(id = "t1", clubId = "c1", ageGroupId = "ag1", seasonId = "s1", name = "Sub-13 A", active = true, teamSize = 7),
        ageGroup = AgeGroup(id = "ag1", clubId = "c1", name = "Sub-13", seasonId = "s1", startYear = 2013, endYear = 2013),
        season = Season("s1", "c1", "26/27", SeasonType.EUROPEAN_YEAR, LocalDate(2026, 7, 1), LocalDate(2027, 6, 30), true),
        callUps = squad.take(calledUp).mapIndexed { i, p ->
            MatchCallUpWithPlayer(MatchCallUp(id = "cu$i", matchId = "m1", playerId = p.id, status = CallUpStatus.CALLED_UP, pitchSlot = slots[p.id]), p)
        },
        poolPlayers = squad.drop(calledUp),
        canManageMatch = true,
        canManageCallUps = true,
        canManageLiveMatch = true,
        score = MatchScore("m1", 0, 0)
    )

    /** p1 rated 8 at a training 20 days before today; nothing else. */
    private fun stats() = FullStatsData(
        title = "Sub-13", ageGroupId = "ag1", seasonId = "s1", seasonName = "26/27",
        seasonStart = LocalDate(2026, 7, 1), seasonEnd = LocalDate(2027, 6, 30),
        teams = emptyList(), matches = emptyList(), lines = emptyList(),
        trainings = listOf(FullStatsTraining("tr1", today.minus(DatePeriod(days = 20)), listOf(TrainingRating("p1", 8.0)))),
        players = squad.map { TeamSeasonPlayer(it.id, "${it.firstName} ${it.lastName}", position = it.position) },
        canSeeRatings = true
    )

    private class FakeMatches(val details: MatchDetails) : MatchRepository by unusedMatches() {
        val sent = mutableListOf<List<String>>()
        var failSave = false
        override suspend fun getMatchDetails(matchId: String) = details
        override suspend fun getMatchDetailsKept(matchId: String) = details
        override suspend fun manageCallUps(matchId: String, playerIds: List<String>) {
            if (failSave) throw IllegalStateException("refused")
            sent += playerIds
        }
    }

    private class FakeAgeGroups(val stats: () -> FullStatsData) : AgeGroupRepository by unusedAgeGroups() {
        override suspend fun getAgeGroupFullStats(ageGroupId: String) = stats()
    }

    private lateinit var matches: FakeMatches

    private fun viewModel(details: MatchDetails, stats: () -> FullStatsData = ::stats): CallUpViewModel {
        matches = FakeMatches(details)
        return CallUpViewModel(
            ViewMatchDetailsUseCase(matches),
            ManageCallUpsUseCase(matches),
            GetFullStatsUseCase(unusedOf<TeamRepository>(), FakeAgeGroups(stats)),
            clock
        ).also { it.load("m1") }
    }

    private val CallUpViewModel.ready get() = state.value as CallUpUiState.Ready

    @BeforeTest fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @AfterTest fun tearDown() = Dispatchers.resetMain()

    @Test
    fun opensWithTheSavedCallUpTicked() = runTest {
        val vm = viewModel(details(calledUp = 6))
        assertEquals(setOf("p1", "p2", "p3", "p4", "p5", "p6"), vm.ready.selectedIds)
        assertFalse(vm.ready.canClose)
        assertFalse(vm.ready.hasChanges)
    }

    @Test
    fun aFilteredOutPlayerIsStillSaved() = runTest {
        val vm = viewModel(details(calledUp = 6))
        vm.onToggle("p7")
        vm.onToggle("p4")
        vm.onToggle("p4")
        vm.onPosition(PlayerPosition.GOALKEEPER)
        assertEquals(listOf("p1"), vm.ready.rows.map { it.player.id })
        assertEquals(7, vm.ready.count)
        assertTrue(vm.ready.hasChanges)

        vm.onClose()
        assertEquals(1, matches.sent.size)
        assertEquals(setOf("p1", "p2", "p3", "p4", "p5", "p6", "p7"), matches.sent.single().toSet())
    }

    @Test
    fun closingWithoutAStarterAsksFirst() = runTest {
        val vm = viewModel(details(calledUp = 8, slots = mapOf("p1" to 0, "p2" to 1)))
        val closed = mutableListOf<Unit>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.closed.collect { closed += it } }

        vm.onToggle("p1")
        vm.onClose()
        assertEquals(setOf("p1"), vm.ready.confirmLeaving)
        assertTrue(matches.sent.isEmpty())

        vm.onConfirmClose()
        assertEquals(setOf("p2", "p3", "p4", "p5", "p6", "p7", "p8"), matches.sent.single().toSet())
        assertEquals(1, closed.size)
    }

    @Test
    fun aFailedSaveKeepsTheDraft() = runTest {
        val vm = viewModel(details(calledUp = 6))
        matches.failSave = true
        val closed = mutableListOf<Unit>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.closed.collect { closed += it } }

        vm.onToggle("p8")
        vm.onClose()
        assertEquals(setOf("p1", "p2", "p3", "p4", "p5", "p6", "p8"), vm.ready.selectedIds)
        assertNotNull(vm.ready.error)
        assertFalse(vm.ready.isSaving)
        assertTrue(closed.isEmpty())
    }

    @Test
    fun withoutFullStatsTheCallUpStillWorks() = runTest {
        val vm = viewModel(details(calledUp = 7)) { throw IllegalStateException("not in plan") }
        assertNull(vm.ready.stats)
        assertFalse(vm.ready.showRankings)
        assertEquals(CallUpOrder(CallUpColumn.POSITION, false), vm.ready.order)
        assertTrue(vm.ready.canClose)
    }

    @Test
    fun rankingsFollowThePeriod() = runTest {
        val vm = viewModel(details(calledUp = 7))
        assertTrue(vm.ready.showRankings)
        assertEquals(CallUpPeriod.LAST_7_DAYS, vm.ready.period)
        assertNull(vm.ready.rows.first { it.player.id == "p1" }.ranking)

        vm.onPeriod(CallUpPeriod.LAST_MONTH)
        assertEquals(8.0, vm.ready.rows.first { it.player.id == "p1" }.ranking)
    }

    private companion object {
        // The repositories' other calls: not what's tested here.
        inline fun <reified T : Any> unusedOf(): T =
            Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, _, _ -> error("not used") } as T

        fun unusedMatches(): MatchRepository = unusedOf()
        fun unusedAgeGroups(): AgeGroupRepository = unusedOf()
    }
}
